package cn.yanxu.study

import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.ExamWeekMode
import cn.yanxu.study.engine.IntensiveSchedule
import cn.yanxu.study.engine.StudyProgram
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic dates through the real Repository + Room paths; never a natural multi-day claim. */
@RunWith(AndroidJUnit4::class)
class CeFix20261103ScheduleDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val args get() = InstrumentationRegistry.getArguments()
    private val start = LocalDate.of(2026, 10, 12)
    private val exam = LocalDate.of(2026, 10, 19)
    private val lastExam = LocalDate.of(2026, 10, 23)
    private val end = LocalDate.of(2026, 10, 26)
    private val windows = listOf(480 to 720, 810 to 1050, 1140 to 1350)
    private val newKinds = setOf("基础", "基础续", "理解", "例题", "练习", "补基础")

    private data class Fixed(val task: LearningTask, val slot: TaskAssignment, val identity: TaskIdentity)
    private data class Links(
        val attempts: List<PracticeAttempt>, val sessions: List<LearningSession>,
        val wrong: List<WrongQuestion>, val drafts: Map<String, String>,
        val identities: Map<String, TaskIdentity>
    )

    // Independent arithmetic/contracts, not calls into the algorithm under test.
    private fun factor(day: LocalDate): Double = when {
        day >= exam && day <= lastExam -> 0.35
        day == lastExam.plusDays(1) -> 0.6
        day == lastExam.plusDays(2) -> 0.8
        else -> 1.0
    }
    private fun cap(day: LocalDate): Int = Math.round(620 * factor(day)).toInt()

    private fun isNew(s: StudySnapshot, t: LearningTask): Boolean =
        t.kind in newKinds && s.nodes.first { it.id == t.nodeId }.subjectId != "english" &&
            s.identity(t).origin != "manual" &&
            s.assignments.none { it.taskId == t.id && it.manuallyMoved } &&
            s.attempts.none { it.taskId == t.id } &&
            s.sessions.none { it.taskId == t.id && it.seconds > 0 } &&
            s.wrong.none { it.taskId == t.id && !it.resolved }

    private fun newMinutes(s: StudySnapshot, day: LocalDate): Int = s.tasks
        .filter { it.date == day.toString() && it.status != "已延期" && isNew(s, it) }.sumOf { it.minutes }

    private suspend fun base(repo: Repository) {
        repo.initialize(includePersonalSchedule = false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = start.toString(),
            semesterStart = "2026-09-07", politicsStart = "2099-01-01"),
            s.goal.copy(examDate = "2027-12-25", provisional = true))
        repo.saveProgram(StudyProgram(startDate = start.toString()).copy(enabled = true), replan = false)
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).flatMap { d -> windows.mapIndexed { i, w ->
            StudyAvailability("ce-s-w$d-$i", d, w.first, w.second)
        } })
        repo.putRecord("exam-week-mode", ExamWeekMode(exam.toString(), lastExam.toString()))
    }

    private suspend fun add(
        repo: Repository, id: String, node: String, day: LocalDate, minute: Int,
        minutes: Int, kind: String, origin: String = "manual", work: Boolean = false, wrong: Boolean = false
    ) {
        val task = LearningTask(id, node, day.toString(), "合成排程 $id", minutes, kind)
        repo.dao.putTasks(listOf(task))
        repo.dao.putAssignments(listOf(TaskAssignment(id, id, day.toString(), minute, minute + minutes)))
        repo.putRecord("task-identity:$id", TaskIdentity(origin, node, 1))
        if (work) {
            repo.dao.putAttempts(listOf(PracticeAttempt("ce-attempt:$id", id, node, day.toString(), 70, 1, "复习", "固定合成作答")))
            repo.dao.putSessions(listOf(LearningSession("ce-session:$id", id, day.toString(), 600, 1791763200000L)))
            repo.putRecord("task-note-draft:$id", "固定合成草稿:$id")
        }
        if (wrong) repo.dao.putWrong(listOf(WrongQuestion("ce-wrong:$id", id, node, null,
            "概念", "固定合成错因", "固定合成订正", day.toString())))
    }

    /** Save via the production move action, then freeze the actual Room result. */
    private suspend fun reserve(repo: Repository, id: String, node: String, day: LocalDate, minute: Int, minutes: Int): Fixed {
        add(repo, id, node, day, minute, minutes, "练习")
        val task = repo.snapshot().tasks.first { it.id == id }
        repo.moveTask(task, day, minute, minutes, task.title, "手工保留合成时段", "CE固定时段")
        val s = repo.snapshot()
        val slot = s.assignments.first { it.taskId == id }
        assertTrue("moveTask必须真的保存manuallyMoved: $id", slot.manuallyMoved)
        return Fixed(s.tasks.first { it.id == id }, slot, s.identity(task))
    }

    private fun links(s: StudySnapshot, ids: Set<String>): Links = Links(
        s.attempts.filter { it.taskId in ids }, s.sessions.filter { it.taskId in ids },
        s.wrong.filter { it.taskId in ids },
        ids.mapNotNull { id -> s.record<String>("task-note-draft:$id")?.let { id to it } }.toMap(),
        s.tasks.filter { it.id in ids }.associate { it.id to s.identity(it) }
    )

    private fun verifyLinks(s: StudySnapshot, before: Links) {
        before.attempts.forEach { assertEquals("原作答全部字段不变: ${it.id}", it, s.attempts.firstOrNull { a -> a.id == it.id }) }
        before.sessions.forEach { assertEquals("原计时全部字段不变: ${it.id}", it, s.sessions.firstOrNull { a -> a.id == it.id }) }
        before.wrong.forEach { assertEquals("原错题全部字段不变: ${it.id}", it, s.wrong.firstOrNull { a -> a.id == it.id }) }
        before.drafts.forEach { (id, value) -> assertEquals("原草稿不变: $id", value, s.record<String>("task-note-draft:$id")) }
        before.identities.forEach { (id, value) ->
            val task = s.tasks.firstOrNull { it.id == id }
            assertNotNull("受保护任务身份必须保留: $id", task)
            assertEquals("TaskIdentity不变: $id", value, s.identity(task!!))
        }
    }

    private fun verifyFixed(s: StudySnapshot, fixed: List<Fixed>) = fixed.forEach { f ->
        val t = s.tasks.firstOrNull { it.id == f.task.id }
        assertNotNull("保留任务不能删除: ${f.task.id}", t)
        assertEquals("保留任务日期不变: ${f.task.id}", f.task.date, t!!.date)
        assertEquals("保留任务分钟不变: ${f.task.id}", f.task.minutes, t.minutes)
        assertEquals("保留任务内容不变: ${f.task.id}", f.task.customSource, t.customSource)
        assertEquals("保留时段全部字段不变: ${f.task.id}", f.slot, s.assignments.firstOrNull { it.taskId == f.task.id })
        assertEquals("保留TaskIdentity不变", f.identity, s.identity(t))
    }

    private fun verifyDay(s: StudySnapshot, day: LocalDate, fixed: List<Fixed>, requireTasks: Boolean = true) {
        val tasks = s.tasks.filter { it.date == day.toString() && it.status != "已延期" }
        if (requireTasks) assertTrue("$day 必须有实际任务", tasks.isNotEmpty())
        val slots = tasks.map { t ->
            val a = s.assignments.singleOrNull { it.taskId == t.id }
            assertNotNull("每项active任务必须有唯一时段: ${t.id}", a)
            assertEquals("任务/时段日期一致: ${t.id}", t.date, a!!.date)
            assertEquals("时段长度=任务分钟: ${t.id}", t.minutes, a.endMinute - a.startMinute)
            assertTrue("时段在独立固定窗口内: ${t.id}", windows.any { a.startMinute >= it.first && a.endMinute <= it.second })
            a
        }.sortedBy { it.startMinute }
        slots.zipWithNext().forEach { (a, b) -> assertTrue("$day 不得重叠 ${a.taskId}/${b.taskId}", a.endMinute <= b.startMinute) }
        fixed.filter { it.task.date == day.toString() }.forEach { f ->
            slots.filter { it.taskId != f.task.id }.forEach { a ->
                assertTrue("其他任务必须避开固定slot: ${a.taskId}/${f.task.id}", a.endMinute <= f.slot.startMinute || a.startMinute >= f.slot.endMinute)
            }
        }
        assertTrue("$day 新学${newMinutes(s, day)}不得超过独立上界${cap(day)}", newMinutes(s, day) <= cap(day))
    }

    private fun dayJson(s: StudySnapshot, day: LocalDate): JSONObject = JSONObject()
        .put("date", day.toString()).put("independentFactor", factor(day)).put("independentNewCap", cap(day))
        .put("newMinutes", newMinutes(s, day))

    private fun snapshotJson(repo: Repository, s: StudySnapshot, stage: String, day: LocalDate): JSONObject {
        val tasks = JSONArray()
        s.tasks.sortedBy { it.id }.forEach { t ->
            val a = s.assignments.firstOrNull { it.taskId == t.id }
            tasks.put(JSONObject(repo.gson.toJson(t)).put("identity", JSONObject(repo.gson.toJson(s.identity(t))))
                .put("slot", if (a == null) JSONObject.NULL else JSONObject(repo.gson.toJson(a)))
                .put("countsAsReducibleNew", isNew(s, t)))
        }
        return dayJson(s, day).put("stage", stage).put("tasks", tasks)
            .put("attempts", JSONArray(repo.gson.toJson(s.attempts)))
            .put("sessions", JSONArray(repo.gson.toJson(s.sessions)))
            .put("wrong", JSONArray(repo.gson.toJson(s.wrong)))
            .put("drafts", JSONObject(repo.gson.toJson(s.tasks.mapNotNull { t ->
                s.record<String>("task-note-draft:${t.id}")?.let { t.id to it }
            }.toMap())))
    }

    /** Persist each full readback independently; retaining 30 full-horizon JSON trees risks a fixture OOM. */
    private fun recordStage(repo: Repository, s: StudySnapshot, stages: JSONArray, caseId: String, stage: String, day: LocalDate) {
        val relative = "$caseId.stages/${stages.length().toString().padStart(2, '0')}-$day-$stage.json"
        val file = File(app.filesDir, "ce-fix-20261103/${args.getString("runId")}/schedule/$relative")
        check(!file.exists()) { "不覆盖已有阶段: $file" }
        file.parentFile!!.mkdirs()
        file.writeText(snapshotJson(repo, s, stage, day).toString(2))
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        stages.put(dayJson(s, day).put("stage", stage).put("file", relative)
            .put("sha256", digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
            .put("taskCount", s.tasks.size).put("assignmentCount", s.assignments.size))
    }

    private suspend fun runCase(name: String, body: suspend (Repository, JSONArray, JSONObject) -> Unit) {
        DeviceGuard.requireOwnedEmulator()
        val runId = args.getString("runId").orEmpty()
        require(runId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "必须指定唯一安全runId" }
        val out = File(app.filesDir, "ce-fix-20261103/$runId/schedule/$name.json")
        require(!out.exists()) { "不覆盖已有结果: $out" }
        val dbName = "ce-fix-$runId-$name.db"
        require(!app.getDatabasePath(dbName).exists()) { "不覆盖已有数据库: $dbName" }
        val db = Room.databaseBuilder(app, StudyDatabase::class.java, dbName).build()
        val repo = Repository(app, db)
        val stages = JSONArray()
        val evidence = JSONObject().put("schemaVersion", 1).put("caseId", name).put("runId", runId)
            .put("ownedAvd", args.getString("ownedAvd")).put("sdk", Build.VERSION.SDK_INT)
            .put("model", Build.MODEL).put("fingerprint", Build.FINGERPRINT)
            .put("installedVersion", app.packageManager.getPackageInfo(app.packageName, 0).versionName)
            .put("database", dbName).put("syntheticDates", true)
            .put("inputs", JSONObject().put("start", start.toString()).put("examStart", exam.toString())
                .put("examEnd", lastExam.toString()).put("end", end.toString())
                .put("windows", JSONArray("[[480,720],[810,1050],[1140,1350]]"))
                .put("normalCap", 620).put("examCap", 217).put("recoveryCaps", JSONArray("[372,496,620]")))
            .put("stages", stages).put("passed", false)
        try {
            body(repo, stages, evidence)
            evidence.put("passed", true)
        } catch (t: Throwable) {
            evidence.put("errorType", t.javaClass.name).put("error", t.toString()).put("stack", t.stackTraceToString())
            runCatching {
                val day = if (stages.length() == 0) exam else LocalDate.parse(stages.getJSONObject(stages.length() - 1).getString("date"))
                recordStage(repo, repo.snapshot(), stages, name, "failure", day)
            }
            throw t
        } finally {
            out.parentFile!!.mkdirs()
            out.writeText(evidence.toString(2))
            println("CE_SCHEDULE case=$name passed=${evidence.getBoolean("passed")} path=${out.absolutePath} stages=${stages.length()}")
            db.close() // Keep the synthetic DB and JSON for independent readback; no cleanup on failure.
        }
    }

    private suspend fun dailyPath(horizon: Boolean) = runCase(if (horizon) "CE-S01" else "CE-S02") { repo, stages, evidence ->
        base(repo)
        val nodes = repo.dao.nodes()
        val simple = nodes.last { it.prerequisites.isBlank() }.id
        val other = nodes.first { it.prerequisites.isNotBlank() }.id
        val other2 = nodes.filter { it.prerequisites.isNotBlank() }[1].id
        val fixed = listOf(
            reserve(repo, "ce-fixed-today", other, start, 1140, 30),
            reserve(repo, "ce-fixed-future", other2, exam.plusDays(2), 1140, 90)
        )
        add(repo, "ce-review", simple, start, 1200, 30, "复习")
        repo.dao.putReviews(listOf(ReviewSchedule(simple, start.toString(), 2)))
        add(repo, "ce-wrong", other, exam, 810, 90, "错题", wrong = true)
        add(repo, "ce-work", other2, exam, 900, 60, "理解", origin = "generated", work = true)
        val baseline = links(repo.snapshot(), setOf("ce-work", "ce-wrong", "ce-review") + fixed.map { it.task.id })
        evidence.put("fixedBaseline", JSONArray(repo.gson.toJson(fixed))).put("linksBaseline", JSONObject(repo.gson.toJson(baseline)))
        recordStage(repo, repo.snapshot(), stages, evidence.getString("caseId"), "seed", start)
        if (horizon) {
            repo.planFoundation(start, LocalDateTime.of(start, LocalTime.of(8, 0)))
            val generated = repo.snapshot()
            recordStage(repo, generated, stages, evidence.getString("caseId"), "planFoundation", start)
            assertTrue("全程入口必须实际生成任务", generated.tasks.any { it.id !in (baseline.identities.keys) })
            verifyFixed(generated, fixed)
            (0L..14L).forEach { offset -> verifyDay(generated, start.plusDays(offset), fixed) }
        }
        // Completion stays on the real production path, not a DAO status edit.
        val review = repo.snapshot().tasks.first { it.id == "ce-review" }
        repo.complete(review, 80, 0, "合成补验无照片", "复习", "CE真实完成入口")
        for (offset in 0L..14L) {
            val day = start.plusDays(offset)
            val now = LocalDateTime.of(day, LocalTime.of(8, 0))
            val result = repo.refreshSchedule(now = now, rollover = true, includePlan = true, clock = { now })
            assertTrue("真实刷新不得STALE: $day", result != ScheduleRefreshResult.STALE)
            val first = repo.snapshot()
            recordStage(repo, first, stages, evidence.getString("caseId"), "refresh-first", day)
            verifyFixed(first, fixed)
            verifyLinks(first, baseline)
            verifyDay(first, day, fixed)
            val again = repo.refreshSchedule(now = now, rollover = true, includePlan = true, clock = { now })
            assertTrue("连续第二次不得STALE: $day", again != ScheduleRefreshResult.STALE)
            val second = repo.snapshot()
            recordStage(repo, second, stages, evidence.getString("caseId"), "refresh-second", day)
            assertEquals("$day 连续刷新任务完全幂等", first.tasks.sortedBy { it.id }, second.tasks.sortedBy { it.id })
            assertEquals("$day 连续刷新时段完全幂等", first.assignments.sortedBy { it.id }, second.assignments.sortedBy { it.id })
            verifyFixed(second, fixed)
            verifyLinks(second, baseline)
            verifyDay(second, day, fixed)
        }
        val final = repo.snapshot()
        assertTrue("真实完成作答必须跨日保留", final.attempts.any { it.taskId == "ce-review" })
        assertTrue("真实完成任务必须仍保留", final.tasks.first { it.id == "ce-review" }.finished())
        assertEquals(372, cap(lastExam.plusDays(1)))
        assertEquals(496, cap(lastExam.plusDays(2)))
        assertEquals(620, cap(lastExam.plusDays(3)))
        evidence.put("expectedDailyPairs", 15).put("observedDailyPairs", 15)
    }

    @Test fun horizonKeepsSavedSlotsAcrossAscendingDays() = runBlocking(Dispatchers.IO) { dailyPath(true) }
    @Test fun nearTermKeepsSavedSlotsAcrossAscendingDays() = runBlocking(Dispatchers.IO) { dailyPath(false) }

    @Test fun liveReflowPreservesSavedTodayAndFutureSlots() = runBlocking(Dispatchers.IO) {
        runCase("CE-S03") { repo, stages, evidence ->
            base(repo)
            repo.putRecord(IntensiveSchedule.DAY_KIND_RECORD, mapOf(exam.toString() to "cs"))
            val nodes = repo.dao.nodes().filter { it.subjectId == "cs" }.take(10)
            assertEquals("合成实时输入需要10个CS节点", 10, nodes.size)
            val n = nodes.map { it.id }
            val fixed = listOf(
                reserve(repo, "ce-live-fixed-today", n[3], exam, 1140, 90),
                reserve(repo, "ce-live-fixed-future", n[9], exam.plusDays(2), 1140, 90)
            )
            add(repo, "ce-live-review", n[0], exam, 810, 90, "复习")
            add(repo, "ce-live-wrong", n[1], exam, 900, 90, "错题", wrong = true)
            add(repo, "ce-live-work", n[2], exam, 990, 60, "基础", origin = "generated", work = true)
            add(repo, "ce-live-old", n[4], exam, 480, 60, "基础", origin = "generated")
            add(repo, "ce-live-new-1", n[5], exam, 540, 90, "基础", origin = "generated")
            add(repo, "ce-live-new-2", n[6], exam, 630, 90, "基础", origin = "generated")
            add(repo, "ce-live-new-3", n[7], exam, 720, 30, "基础", origin = "generated")
            add(repo, "ce-live-new-4", n[8], exam, 1230, 90, "基础", origin = "generated")
            val before = repo.snapshot()
            val ids = setOf("ce-live-review", "ce-live-wrong", "ce-live-work") + fixed.map { it.task.id }
            val baseline = links(before, ids)
            evidence.put("fixedBaseline", JSONArray(repo.gson.toJson(fixed))).put("linksBaseline", JSONObject(repo.gson.toJson(baseline)))
            recordStage(repo, before, stages, "CE-S03", "seed", exam)
            val now = LocalDateTime.of(exam, LocalTime.of(13, 30))
            assertTrue("实时入口必须实际重排", repo.refreshLiveSchedule(now))
            val first = repo.snapshot()
            recordStage(repo, first, stages, "CE-S03", "live-first", exam)
            verifyFixed(first, fixed)
            verifyLinks(first, baseline)
            ids.filterNot { it == "ce-live-fixed-future" }.forEach { id ->
                assertEquals("保护任务不得被新学挤走: $id", exam.toString(), first.tasks.first { it.id == id }.date)
            }
            (0L..4L).forEach { verifyDay(first, exam.plusDays(it), fixed, requireTasks = it == 0L) }
            assertTrue("必须有纯新学实际后移", first.tasks.any { it.id.startsWith("ce-live-new-") && it.date > exam.toString() })
            repo.refreshLiveSchedule(now)
            val second = repo.snapshot()
            recordStage(repo, second, stages, "CE-S03", "live-second", exam)
            assertEquals("实时连续刷新任务幂等", first.tasks.sortedBy { it.id }, second.tasks.sortedBy { it.id })
            assertEquals("实时连续刷新时段幂等", first.assignments.sortedBy { it.id }, second.assignments.sortedBy { it.id })
            verifyFixed(second, fixed)
            verifyLinks(second, baseline)
            (0L..4L).forEach { verifyDay(second, exam.plusDays(it), fixed, requireTasks = it == 0L) }
        }
    }
}
