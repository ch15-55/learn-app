package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.LiveSchedule
import cn.yanxu.study.engine.QuizQuestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

/** Own in-memory Room DB: never clear the installed application's learning database. */
class LiveScheduleDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val now = LocalDateTime.of(2026, 10, 20, 19, 0)
    private val day = now.toLocalDate().toString()

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val context = ApplicationProvider.getApplicationContext<YanXuApp>()
        db = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        repo = Repository(context, db)
        repo.initialize(includePersonalSchedule = false)
        repo.dao.put(repo.snapshot().profile.copy(startDate = day, dailyMinutes = 180, onboarded = true))
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).flatMap { d -> listOf(
            StudyAvailability("$d-am", d, 540, 720), StudyAvailability("$d-pm", d, 1140, 1260)) })
    }

    @After fun close() { if (::db.isInitialized) db.close() }

    private suspend fun seed(id: String, date: String = day, node: String = "cpp-067", startMinute: Int = 630): LearningTask {
        val t = LearningTask(id, node, date, "实时调度合成任务", 30, customSource = "单元：$node#0")
        repo.dao.putTasks(listOf(t))
        repo.dao.putAssignments(listOf(TaskAssignment(id, id, date, startMinute, startMinute + 30)))
        return t
    }

    @Test fun normalFoundationRefreshMovesTheSameTaskAndPreservesPaperDraftAndEvidence() = runBlocking(Dispatchers.IO) {
        val t = seed("live-a")
        val questions = (1..5).map { i -> QuizQuestion("live-q$i", "合成校验题$i", listOf("A", "B", "C", "D"), listOf(0), "合成验证", coversCurrent = true) }
        repo.bindTaskQuiz(t.id, questions, objective = "合成任务当前范围", assessmentId = "live-paper")
        val draft = QuizDraft(listOf(1, 0, 2, 0, 0), active = true, questions = questions)
        repo.putRecord("quiz-draft:${t.id}", draft)
        repo.dao.putSessions(listOf(LearningSession("saved-session", t.id, day, 60, 1)))
        repo.dao.putAttempts(listOf(PracticeAttempt("saved-attempt", t.id, t.nodeId, day, 60, 0, "知识点小测")))
        repo.putRecord(FoundationHorizon.RECORD, mapOf("source" to "test-only"))
        val before = repo.snapshot()
        repo.plan(now.toLocalDate(), now = now)
        val after = repo.snapshot()
        assertEquals(t, after.tasks.single())
        assertEquals(1140, after.assignments.single().startMinute)
        assertEquals(before.record<TaskQuizBinding>("task-quiz:${t.id}"), after.record<TaskQuizBinding>("task-quiz:${t.id}"))
        assertEquals(draft, after.record<QuizDraft>("quiz-draft:${t.id}"))
        assertEquals(before.attempts, after.attempts)
        assertEquals(before.sessions, after.sessions)
        assertFalse(repo.refreshLiveSchedule(now))
    }

    @Test fun movingSameNodeTasksForwardDoesNotOverwriteTheNextDaysRoomRow() = runBlocking(Dispatchers.IO) {
        val a = seed("live-a")
        val b = seed("live-b", "2026-10-21")
        repo.dao.clearAvailability()
        repo.dao.putAvailability(listOf(StudyAvailability("wed", 3, 540, 720), StudyAvailability("thu", 4, 540, 720)))
        assertTrue(repo.refreshLiveSchedule(now))
        val after = repo.snapshot()
        assertEquals("2026-10-21", after.tasks.first { it.id == a.id }.date)
        assertEquals("2026-10-22", after.tasks.first { it.id == b.id }.date)
        assertEquals(listOf(a.id), after.record<List<String>>("live-schedule-moved:$day"))
        assertEquals(2, after.tasks.size)
        assertEquals(2, after.assignments.size)
    }

    @Test fun legacyDailyRefreshAlsoPreservesTheExistingTaskInsteadOfGeneratingAReplacement() = runBlocking(Dispatchers.IO) {
        val t = seed("r6:$day:cpp-067:基础")
        repo.putRecord("task-identity:${t.id}", TaskIdentity("generated"))
        repo.plan(now.toLocalDate(), days = 1, now = now.plusMinutes(1))
        val after = repo.snapshot()
        assertEquals(t, after.tasks.first { it.id == t.id })
        assertEquals(1141, after.assignments.first { it.taskId == t.id }.startMinute)
    }

    @Test fun noCapacityKeepsOriginalRecordsInternallyAndCanRecoverWithoutNewTaskIds() = runBlocking(Dispatchers.IO) {
        val t = seed("live-a")
        repo.putRecord("task-note-draft:${t.id}", "原草稿")
        repo.dao.clearAvailability()
        assertTrue(repo.refreshLiveSchedule(now))
        val hidden = repo.snapshot()
        assertEquals(t, hidden.tasks.single())
        assertTrue(hidden.assignments.isEmpty())
        assertFalse(hidden.shownInCurrentPlan(t))
        assertEquals("原草稿", hidden.record<String>("task-note-draft:${t.id}"))
        assertTrue(hidden.pendingWork().isEmpty())
        // 放不下的内容只在内部登记（live-schedule-unplaced），
        // 不进当前计划、不进续学提示、不变成欠账。
        assertEquals(
            "放不下的任务应当只在内部登记",
            listOf(t.id),
            hidden.record<List<String>>(LiveSchedule.UNPLACED).orEmpty()
        )
        assertFalse(repo.refreshLiveSchedule(now))
        repo.dao.putAvailability(listOf(StudyAvailability("today", 2, 1140, 1260)))
        assertTrue(repo.refreshLiveSchedule(now))
        val restored = repo.snapshot()
        assertEquals(t, restored.tasks.single())
        assertTrue(restored.shownInCurrentPlan(t))
        assertTrue(restored.record<List<String>>(LiveSchedule.UNPLACED).orEmpty().isEmpty())
    }

    // ---------------------------------------------------------------- 真实入口

    /**
     * 用户直接提的要求：现在已经 19 点，未完成的 10:30 任务应移入此刻之后的合法空闲时段。
     *
     * 固定时钟 19:00，两条过去的时段（10:30 / 11:00）必须被排到 19:00 之后的合法窗口里，
     * 原学习顺序保留；同一时刻再刷新一次：不重复、不抖动、不改写数据库。
     */
    @Test fun nineteenHundredMovesPastSlotsIntoLaterLegalWindowsAndStaysStable() = runBlocking(Dispatchers.IO) {
        val a = seed("live-a", node = "cpp-067", startMinute = 630)   // 10:30
        val b = seed("live-b", node = "cs-081", startMinute = 660)     // 11:00
        assertTrue("19 点时 10:30 的未完成任务应该被顺延", repo.refreshLiveSchedule(now))
        val after = repo.snapshot()
        // 没有重生成任务：还是原来那两个 ID
        assertEquals(2, after.tasks.size)
        assertEquals(setOf(a.id, b.id), after.tasks.map { it.id }.toSet())
        assertEquals("同一任务不能有多条时段", after.assignments.size, after.assignments.map { it.taskId }.toSet().size)
        val slotA = after.assignments.first { it.taskId == a.id }
        val slotB = after.assignments.first { it.taskId == b.id }
        // 必须排到 19:00 之后的合法窗口里（不是留在 10:30 那个过去的时段）
        assertTrue("10:30 的任务没有排到 19 点之后：$slotA", slotA.startMinute >= 19 * 60)
        assertTrue("11:00 的任务没有排到 19 点之后：$slotB", slotB.startMinute >= 19 * 60)
        assertTrue("时段必须落在可用窗口内：$slotA", slotA.endMinute <= 21 * 60)
        // 原学习顺序保留：先排 10:30 的，再排 11:00 的
        assertTrue("顺延后顺序抖动：$slotA / $slotB", slotA.startMinute < slotB.startMinute)
        // 同一时刻再刷新：不重复、不抖动、不改写
        assertFalse("同一时刻重复刷新不应改写数据库", repo.refreshLiveSchedule(now))
        val again = repo.snapshot()
        assertEquals(2, again.tasks.size)
        assertEquals(2, again.assignments.size)
        assertEquals(slotA, again.assignments.first { it.taskId == a.id })
        assertEquals(slotB, again.assignments.first { it.taskId == b.id })
    }

    /**
     * 正在计时的任务不能被挪走：唯一计时会话保留、已学时长不被扣掉、
     * 不生成第二个任务，也不留下第二条时段（一个任务只能有一条时段）。
     */
    @Test fun runningTimerTaskIsNotMovedAndKeepsItsOnlyTimerSession() = runBlocking(Dispatchers.IO) {
        val t = seed("live-run", node = "cpp-067", startMinute = 630)
        // 另有一条同时需要顺延的任务：只有存在别的待排任务时，
        // 实时调度才会整体重排，正在计时的这块保留时间才会被重新写出来。
        seed("live-other", node = "cs-081", startMinute = 660)
        // 已学 10 分钟的真实计时会话
        repo.dao.putSessions(listOf(LearningSession("sess-run", "live-run", day, 600, 1)))
        // 唯一计时会话指向它（App 用这个 SharedPreferences 认当前在计时的任务）
        app.getSharedPreferences("study-timer", 0).edit().putString("task", "live-run").commit()
        try {
            assertTrue("有顺延需求时实时调度应当生效", repo.refreshLiveSchedule(now))
            val after = repo.snapshot()
            // 任务没被挪走：内容与日期都没变
            assertEquals(t, after.tasks.first { it.id == "live-run" })
            // 唯一计时会话与已学时长不变（不被重启、不被扣时）
            assertEquals(1, after.sessions.size)
            assertEquals(600L, after.sessions.first { it.id == "sess-run" }.seconds)
            assertEquals("live-run", app.getSharedPreferences("study-timer", 0).getString("task", null))
            // 一个任务只能有一条时段：原时段被保留，不新增第二条
            val slots = after.assignments.filter { it.taskId == "live-run" }
            assertEquals("正在计时的任务留下了重复时段：$slots", 1, slots.size)
            // 正在计时的任务**不挪走**：它原来的时段保持不变
            assertEquals("正在计时的任务被挪走了：${slots.single()}", 630, slots.single().startMinute)
            // 但它没学完的那段时间要留出来：已学 10 分钟，剩 20 分钟，从 19:00 起保留，
            // 其他任务不能挤进这一段。
            val other = after.assignments.first { it.taskId == "live-other" }
            assertTrue(
                "别的任务挤进了正在计时的保留块：$other / ${slots.single()}",
                other.startMinute >= 19 * 60 + 20
            )
        } finally {
            app.getSharedPreferences("study-timer", 0).edit().remove("task").commit()
        }
    }

    /**
     * 真实入口：离开页面 → 回到前台 → 看到更新，并读回同一个任务 ID。
     *
     * 走安装包里真正的 ON_START 路径（Root.kt: vm.reconcileSchedule() → Repository.plan），
     * 用真实 Activity 的生命周期切换触发，不绕过入口。
     *
     * 这里用安装 App 自己的库，但只写入本条用例自己的夹具行，
     * 结束时按 id 精确删除：不清库、不动别人的数据。
     */
    @Test fun returningToTheForegroundUpdatesThePlanAndKeepsTheSameTaskId() = runBlocking(Dispatchers.IO) {
        val appRepo = app.repository
        val today = java.time.LocalDate.now()
        val todayText = today.toString()
        val fixtureId = "e02-fg-$todayText"
        val availabilityId = "e02-fg-avail-$todayText"
        // 安装 App 自己的库里如果还没有知识点（前面清过库），先把课程范围初始化出来。
        if (appRepo.snapshot().nodes.isEmpty()) appRepo.initialize(false)
        val before = appRepo.snapshot()
        val wasOnboarded = before.profile.onboarded
        val clock = java.time.LocalDateTime.now()
        val minute = clock.hour * 60 + clock.minute
        val pastStart = (minute - 30).coerceAtLeast(0)
        // 夹具用库里真实存在的知识点（任务对知识点有外键），并挑一个今天还没有任务的，
        // 免得和真实任务撞上"同一天同知识点同类型"的唯一键。
        val fixtureNode = before.nodes.firstOrNull { n ->
            before.tasks.none { it.nodeId == n.id && it.date == todayText }
        }?.id ?: before.nodes.first().id
        // 夹具：一条过去的时段 + 一个覆盖今天剩余时间的可用窗口
        appRepo.dao.putAvailability(listOf(StudyAvailability(availabilityId, today.dayOfWeek.value, 0, 1440)))
        appRepo.dao.putTasks(listOf(LearningTask(fixtureId, fixtureNode, todayText, "实时顺延前台夹具", 30, "理解")))
        appRepo.dao.putAssignments(listOf(TaskAssignment(fixtureId, fixtureId, todayText, pastStart, pastStart + 30)))
        if (!wasOnboarded) appRepo.saveProfile(before.profile.copy(onboarded = true), before.goal)
        try {
            androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                // 先让 App 把快照加载出来（冷启动的第一个 ON_START 时快照还没就绪）
                delay(3000)
                // 离开页面
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                delay(1500)
                // 回到前台：ON_START 会触发 vm.reconcileSchedule()
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            }
            val resumedAt = android.os.SystemClock.elapsedRealtime()
            // 等前台校正把任务排到当前时刻之后
            // （活跃进程每 30 秒也会校正一次，这里给足这个窗口）
            var moved = false
            var movedAfterMs = -1L
            var tries = 0
            while (tries++ < 90) {
                val snap = appRepo.snapshot()
                val hit = snap.assignments.firstOrNull { it.taskId == fixtureId }
                val internal = snap.record<List<String>>(LiveSchedule.UNPLACED).orEmpty()
                if ((hit != null && hit.startMinute >= minute) || internal.contains(fixtureId)) {
                    moved = true
                    movedAfterMs = android.os.SystemClock.elapsedRealtime() - resumedAt
                    break
                }
                delay(500)
            }
            // 落盘：回到前台之后多久才看到更新（用来区分"前台 ON_START 立刻校正"
            // 和"活跃进程 30 秒周期校正"，两者不是一回事）。
            File(app.getExternalFilesDir(null), "e02-foreground-refresh.txt")
                .writeText("movedAfterMs=$movedAfterMs moved=$moved clock=$clock minute=$minute")
            // 读回同一个任务 ID
            val after = appRepo.snapshot()
            val task = after.tasks.firstOrNull { it.id == fixtureId }
            assertNotNull("回到前台后夹具任务不见了", task)
            assertEquals("回到前台后同一个任务变成了多条", 1, after.tasks.count { it.id == fixtureId })
            val slots = after.assignments.filter { it.taskId == fixtureId }
            assertEquals("同一个任务留下了重复时段：$slots", 1, slots.size)
            val internal = after.record<List<String>>(LiveSchedule.UNPLACED).orEmpty()
            assertTrue(
                "回到前台后任务既没有被排到当前时刻之后，也没有被内部登记为放不下：$slots / $internal",
                moved
            )
        } finally {
            appRepo.dao.deleteAssignment(fixtureId)
            appRepo.dao.deleteTask(fixtureId)
            appRepo.dao.deleteAvailability(availabilityId)
            if (!wasOnboarded) appRepo.saveProfile(appRepo.snapshot().profile.copy(onboarded = false), appRepo.snapshot().goal)
        }
    }
}
