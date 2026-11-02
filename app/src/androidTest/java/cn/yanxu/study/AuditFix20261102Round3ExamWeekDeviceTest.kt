package cn.yanxu.study

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 2026-11-02 第三轮（A18）：考试周减量的**真实 Room 排程读回**。
 *
 * JVM 规则回归（`AuditFix20261102Round3Test`）只能在内存里算；
 * 这一组用例走真实数据库：生成 → 落库 → 从 Room 读回 → 逐项核对
 * 任务身份、类型、分钟与时段，并核对减量后的新学额度与复习族是否被压缩。
 *
 * 覆盖三条路径：
 * - 近程生成（Planner.generate → GentlePlanner）；
 * - 全程生成（FoundationHorizon.project）；
 * - 实时顺延（LiveSchedule.reflow）。
 */
@RunWith(AndroidJUnit4::class)
class AuditFix20261102Round3ExamWeekDeviceTest {
    private fun trackOf(s: StudySnapshot, nodeId: String): String =
        s.nodes.firstOrNull { it.id == nodeId }?.let { IntensiveSchedule.trackOf(it) } ?: "?"

    /**
     * 清掉学习进度（书签、掌握度）。
     *
     * 设备上的库是共用的，别处用例留下的进度会让"这一支还剩多少内容"变少，
     * 那天就变成**内容受限**而不是**时间受限** —— 减量自然看不出来，
     * 断言就失去意义。这里把进度清到与规则层夹具一致。
     */
    private suspend fun resetLearningProgress(repo: Repository) {
        repo.dao.versions().filter { it.id.startsWith("book-progress:") }.forEach { repo.dao.deleteVersion(it.id) }
        repo.dao.mastery().forEach { repo.dao.deleteMastery(it.nodeId) }
    }

    private suspend fun clearPlan(repo: Repository) {
        repo.dao.assignments().forEach { repo.dao.deleteAssignment(it.taskId) }
        repo.dao.clearTasks()
    }

    @Test fun nearTermPlanRoundTripsThroughRoomAndKeepsTheExamAllowance() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        val repo = app.repository
        repo.initialize(includePersonalSchedule = false)
        // 学习方案记录：没有它 [Planner.generate] 会退回旧规划器，根本不认考试周减量。
        repo.saveProgram(cn.yanxu.study.engine.StudyProgram(startDate = LocalDate.now().toString()), replan = false)
        val today = LocalDate.now()
        repo.dao.put(repo.snapshot().profile.copy(onboarded = true, startDate = today.toString()))
        // 可用时段先清干净：数据库是共用的，别处留下的窗口会让“时段必须落在窗口内”这个判据失真。
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).flatMap { d ->
            listOf(
                StudyAvailability("dev-$d-a", d, 540, 720),
                StudyAvailability("dev-$d-b", d, 840, 1020),
                StudyAvailability("dev-$d-c", d, 1140, 1260)
            )
        })
        clearPlan(repo)
        resetLearningProgress(repo)

        // ---- 正常日：先排一份，作为"没有减量"的对照（**同一天**，才有可比性） ----
        // 考试周记录先清掉：数据库是共用的，别处用例留下的记录会让"正常日"也按减量排。
        repo.dao.deleteVersion("exam-week-mode")
        val normalDay = today
        val normalPlan = Planner.generate(repo.snapshot(), normalDay, 1)
        assertTrue("正常日必须真的排出任务", normalPlan.tasks.isNotEmpty())
        repo.dao.putTasks(normalPlan.tasks)
        repo.dao.putAssignments(normalPlan.assignments)
        normalPlan.tasks.forEach { repo.putRecord("task-identity:${it.id}", TaskIdentity("generated")) }
        val normalBack = repo.snapshot()
        val normalTasks = normalBack.tasks.filter { t -> normalPlan.tasks.any { it.id == t.id } }
        assertEquals("正常日的任务必须一条不少地读回", normalPlan.tasks.size, normalTasks.size)
        val normalNew = normalTasks
            .filter { ExamLoadPolicy.isNewLearningKind(it.kind) && trackOf(normalBack, it.nodeId) !in IntensiveSchedule.englishTracks() }
            .sumOf { it.minutes }

        // ---- 考试周：同一天再排一份 ----
        clearPlan(repo)
        repo.putRecord("exam-week-mode", ExamWeekMode(normalDay.toString(), normalDay.toString()))
        val genSnap = repo.snapshot()
        val examPlan = Planner.generate(genSnap, normalDay, 1)
        assertTrue("考试周必须真的排出任务", examPlan.tasks.isNotEmpty())
        repo.dao.putTasks(examPlan.tasks)
        repo.dao.putAssignments(examPlan.assignments)
        examPlan.tasks.forEach { repo.putRecord("task-identity:${it.id}", TaskIdentity("generated")) }

        val back = repo.snapshot()
        val backTasks = back.tasks.filter { t -> examPlan.tasks.any { it.id == t.id } }
        assertEquals("考试周的任务必须一条不少地读回", examPlan.tasks.size, backTasks.size)
        examPlan.tasks.forEach { t ->
            val b = backTasks.first { it.id == t.id }
            assertEquals("任务类型必须一致：${t.id}", t.kind, b.kind)
            assertEquals("任务分钟必须一致：${t.id}", t.minutes, b.minutes)
            assertEquals("任务日期必须一致：${t.id}", t.date, b.date)
            val a = examPlan.assignments.first { it.taskId == t.id }
            val ba = back.assignments.first { it.taskId == t.id }
            assertEquals("时段起点必须一致：${t.id}", a.startMinute, ba.startMinute)
            assertEquals("时段终点必须一致：${t.id}", a.endMinute, ba.endMinute)
            assertEquals("时段长度必须与分钟一致：${t.id}", b.minutes, ba.endMinute - ba.startMinute)
            assertTrue("时段必须落在可用窗口内：${t.id}", ba.startMinute >= 540 && ba.endMinute <= 1260)
        }
        val factor = back.examFactor(normalDay)
        assertEquals("考试周系数必须是 0.35", 0.35, factor, 0.0001)
        val allowed = examAdjustedMinutes(IntensiveSchedule.targetMinutes(back, normalDay), factor)
        val examNew = backTasks
            .filter { ExamLoadPolicy.isNewLearningKind(it.kind) && trackOf(back, it.nodeId) !in IntensiveSchedule.englishTracks() }
            .sumOf { it.minutes }
        assertTrue("考试周新学 $examNew 分钟不得超过额度 $allowed", examNew <= allowed)
        val detail = "normalNew=$normalNew examNew=$examNew allowed=$allowed factor=$factor " +
            "genFactor=${genSnap.examFactor(normalDay)} program=${StudyProgram.from(genSnap) != null} | " +
            "normal=" + normalTasks.map { "${it.kind}:${it.minutes}:${trackOf(back, it.nodeId)}" } +
            " exam=" + backTasks.map { "${it.kind}:${it.minutes}:${trackOf(back, it.nodeId)}" }
        assertTrue("考试周新学必须少于正常日：$detail", examNew < normalNew)
        println("A18_DEVICE_NEAR normalNew=$normalNew examNew=$examNew allowed=$allowed " +
            "tasks=${backTasks.size} kinds=" + backTasks.map { it.kind }.distinct())
    }

    @Test fun horizonPlanRoundTripsThroughRoomUnderExamWeek() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        val repo = app.repository
        repo.initialize(includePersonalSchedule = false)
        // 学习方案记录：没有它 [Planner.generate] 会退回旧规划器，根本不认考试周减量。
        repo.saveProgram(cn.yanxu.study.engine.StudyProgram(startDate = LocalDate.now().toString()), replan = false)
        val today = LocalDate.now()
        repo.dao.put(repo.snapshot().profile.copy(onboarded = true, startDate = today.toString()))
        // 可用时段先清干净：数据库是共用的，别处留下的窗口会让“时段必须落在窗口内”这个判据失真。
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).flatMap { d ->
            listOf(
                StudyAvailability("dev-$d-a", d, 540, 720),
                StudyAvailability("dev-$d-b", d, 840, 1020),
                StudyAvailability("dev-$d-c", d, 1140, 1260)
            )
        })
        clearPlan(repo)
        repo.putRecord("exam-week-mode", ExamWeekMode(today.toString(), today.plusDays(20).toString()))
        val s = repo.snapshot()
        val projection = FoundationHorizon.project(s, today)
        assertTrue("全程生成必须真的排出任务", projection.tasks.isNotEmpty())
        // 只落前几天的，够读回就行（全程有上百天，全落库太慢）。
        val window = projection.tasks.filter { it.date <= today.plusDays(6).toString() }
        assertTrue("前七天必须有任务", window.isNotEmpty())
        repo.dao.putTasks(window)
        repo.dao.putAssignments(projection.assignments.filter { a -> window.any { it.id == a.taskId } })
        window.forEach { repo.putRecord("task-identity:${it.id}", TaskIdentity("generated")) }

        val back = repo.snapshot()
        val backTasks = back.tasks.filter { t -> window.any { it.id == t.id } }
        assertEquals("全程任务必须一条不少地读回", window.size, backTasks.size)
        var checkedDays = 0
        backTasks.groupBy { it.date }.forEach { (date, tasks) ->
            val d = LocalDate.parse(date)
            val factor = back.examFactor(d)
            val allowed = examAdjustedMinutes(IntensiveSchedule.targetMinutes(back, d), factor)
            val actual = tasks
                .filter { ExamLoadPolicy.isNewLearningKind(it.kind) && trackOf(back, it.nodeId) !in IntensiveSchedule.englishTracks() }
                .sumOf { it.minutes }
            assertTrue("$date 新学 $actual 不得超过额度 $allowed", actual <= allowed)
            tasks.forEach { t ->
                val a = back.assignments.first { it.taskId == t.id }
                assertEquals("时段长度必须与分钟一致：${t.id}", t.minutes, a.endMinute - a.startMinute)
            }
            checkedDays++
        }
        assertTrue("必须真的核对了若干天", checkedDays >= 2)
        println("A18_DEVICE_HORIZON days=$checkedDays tasks=${backTasks.size}")
    }

    @Test fun liveReflowRoundTripsThroughRoomAndProtectsReviewFamily() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        val repo = app.repository
        repo.initialize(includePersonalSchedule = false)
        // 学习方案记录：没有它 [Planner.generate] 会退回旧规划器，根本不认考试周减量。
        repo.saveProgram(cn.yanxu.study.engine.StudyProgram(startDate = LocalDate.now().toString()), replan = false)
        val today = LocalDate.now()
        repo.dao.put(repo.snapshot().profile.copy(onboarded = true, startDate = today.toString()))
        // 可用时段先清干净：数据库是共用的，别处留下的窗口会让“时段必须落在窗口内”这个判据失真。
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).flatMap { d ->
            listOf(
                StudyAvailability("dev-$d-a", d, 540, 720),
                StudyAvailability("dev-$d-b", d, 840, 1020),
                StudyAvailability("dev-$d-c", d, 1140, 1260)
            )
        })
        clearPlan(repo)
        repo.putRecord("exam-week-mode", ExamWeekMode(today.toString(), today.toString()))
        val s = repo.snapshot()
        val mathNodes = s.nodes.filter { IntensiveSchedule.trackOf(it) == "math" }.take(2)
        assertTrue("必须有两个数学节点", mathNodes.size >= 2)
        val tasks = listOf(
            LearningTask("live-keep", mathNodes[0].id, today.toString(), "二轮巩固 · 数学", 90, "二轮巩固"),
            LearningTask("live-new", mathNodes[1].id, today.toString(), "基础 · 数学", 90, "基础")
        )
        repo.dao.putTasks(tasks)
        repo.dao.putAssignments(tasks.map { TaskAssignment("live-as-${it.id}", it.id, it.date, 600, 660) })
        tasks.forEach { repo.putRecord("task-identity:${it.id}", TaskIdentity("generated")) }

        // 从 Room 读回再算顺延：这是"真实排程读回"的关键一步。
        val back = repo.snapshot()
        val result = requireNotNull(LiveSchedule.reflow(back, LocalDateTime.of(today, LocalTime.of(19, 0))))
        repo.dao.putTasks(result.tasks)
        repo.dao.putAssignments(result.assignments)
        val after = repo.snapshot()
        val keep = after.tasks.first { it.id == "live-keep" }
        val newTask = after.tasks.first { it.id == "live-new" }
        assertEquals("二轮巩固不减量，必须留在当天", today.toString(), keep.date)
        assertTrue("普通新学必须被减量挤到后面的日子", newTask.date > today.toString())
        val slot = after.assignments.first { it.taskId == "live-keep" }
        assertEquals("时段长度必须与分钟一致", 90, slot.endMinute - slot.startMinute)
        assertTrue("时段必须落在晚上可用窗口内", slot.startMinute >= 1140 && slot.endMinute <= 1380)
        println("A18_DEVICE_LIVE keep=${keep.date}@${slot.startMinute}-${slot.endMinute} new=${newTask.date}")
    }
}
