package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import cn.yanxu.study.ui.RouteIds
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.junit.Assert.*
import org.junit.Test

class FoundationHorizonTest {
    private val day = LocalDate.of(2026, 10, 19)
    private val gson = Gson()

    private fun node(id: String, subject: String, parent: String, title: String, order: Int, prereq: String = "") =
        SyllabusNode(id, subject, parent, title, title, prereq, "理解${title}的适用条件", "配套基础练习", 4, "待核实教材", "", order)

    private fun windows(rest: Set<Int> = emptySet()) = (1..7).map { d ->
        if (d in rest) StudyAvailability("rest-$d", d, 0, 1440, true)
        else StudyAvailability("win-$d", d, 8 * 60, 22 * 60)
    }

    private fun snap(
        nodes: List<SyllabusNode>,
        minutes: Int = 25,
        tasks: List<LearningTask> = emptyList(),
        assignments: List<TaskAssignment> = emptyList(),
        versions: List<StudyPlanVersion> = emptyList(),
        courses: List<CourseSchedule> = emptyList(),
        subjects: List<Subject> = emptyList(),
        politics: String = "2027-07-01",
        exam: String = "2027-12-25",
        semester: String = "2026-09-07",
        availability: List<StudyAvailability> = windows(),
        mastery: List<MasteryRecord> = emptyList(),
        attempts: List<PracticeAttempt> = emptyList()
    ) = StudySnapshot(
        profiles = listOf(UserProfile(startDate = day.toString(), dailyMinutes = minutes, onboarded = true, semesterStart = semester, politicsStart = politics)),
        goals = listOf(ExamGoal(examDate = exam, provisional = true)),
        nodes = nodes, tasks = tasks, assignments = assignments, versions = versions, courses = courses, subjects = subjects,
        availability = availability, mastery = mastery, attempts = attempts
    ).pinAvoidCourses() // 2026-10-21 第零节：旧的课程避让回归，显式钉在「避开上课时间」模式。

    private fun pure(s: StudySnapshot): FoundationProjection {
        val mastery = s.mastery; val versions = s.versions; val tasks = s.tasks; val attempts = s.attempts
        val projected = FoundationHorizon.project(s, day)
        assertSame(mastery, s.mastery); assertSame(versions, s.versions); assertSame(tasks, s.tasks); assertSame(attempts, s.attempts)
        projected.tasks.forEach {
            assertFalse(it.id.contains(it.date))
            assertFalse(it.customSource.contains(it.date))
            assertTrue(it.note.isBlank())
            assertEquals(it.id, projected.assignments.first { a -> a.taskId == it.id }.id)
        }
        val keys = projected.tasks.map { Triple(it.date, it.nodeId, it.kind) }
        assertEquals(keys.size, keys.distinct().size)
        assertEquals(projected.tasks.size, projected.tasks.map { it.id }.distinct().size)
        projected.assignments.groupBy { it.date }.values.forEach { slots ->
            slots.sortedBy { it.startMinute }.zipWithNext().forEach { assertTrue(it.second.startMinute >= it.first.endMinute) }
        }
        projected.tasks.groupBy { it.date }.forEach { (date, rows) ->
            val kept = s.tasks.filter { it.date == date && it.status != "已延期" && !FoundationHorizon.replaces(s, it, day) }
            assertTrue(rows.sumOf { it.minutes } + kept.sumOf { it.minutes } <= Planner.suggestedMinutes(s, LocalDate.parse(date)))
        }
        return projected
    }

    @Test fun workBeyond84DaysIsNotTruncated() {
        // 400 个单元：近程生成器只看 84 天。全程必须把它们都排完，
        // 不能在第 84 天截断。排得更密时结束日可以落在 84 天以内。
        val nodes = (1..400).map { node("m-$it", "math", "custom:math", "高数单元$it", it) }
        val s = snap(nodes, politics = "2099-01-01")
        val p = pure(s)
        assertTrue(p.summary.blockers.joinToString(), p.summary.complete)
        val ids = (1..400).map { "m-$it#0" }.toSet()
        val foundationTasks = p.tasks.filter { FoundationHorizon.isFoundationRound(it.kind) }
        val placed = foundationTasks.map { FoundationHorizon.sourceField(it.customSource, "单元") }.toSet()
        assertEquals(ids, placed)
        assertEquals(p.summary.foundationEnd, foundationTasks.maxOf { it.date })
    }

    @Test fun coRound2RunsWhileNetStaysOnFoundation() {
        // 计网的内容比计组多得多：计组基础一结束就进二轮，计网还在基础阶段。
        val nodes = listOf(node("co-1", "cs", "custom:co", "计组概述", 1)) +
            (1..24).map { node("net-$it", "cs", "custom:net", "计网$it", 10 + it) }
        val p = pure(snap(nodes, minutes = 120, politics = "2099-01-01"))
        val coBase = p.tasks.filter { it.nodeId == "co-1" && it.kind == "基础" }
        val coRound = p.tasks.filter { it.nodeId == "co-1" && it.kind == "二轮" }
        val net = p.tasks.filter { it.nodeId.startsWith("net-") && FoundationHorizon.isFoundationRound(it.kind) }
        assertEquals(1, coBase.size)
        assertEquals(24, net.size)
        assertTrue(coRound.isNotEmpty())
        assertTrue(coRound.all { it.date > coBase.single().date })
        assertTrue(net.maxOf { it.date } >= coRound.minOf { it.date })
        coRound.forEach {
            assertTrue(it.customSource.contains("预计进入二轮"))
            assertTrue(it.customSource.contains("不预写会错的题号"))
        }
        assertEquals(1, p.summary.tracks.first { it.id == "co" }.actualRound)
        assertTrue(FoundationHorizon.parentProgress(p.summary, "408").let { it.first < it.second })
    }

    @Test fun finishedRoundTwoConsolidationCannotSwallowTheDayOrStarveAnotherTrack() {
        // 2026-10-23 审计：计组二轮排完之后，二轮巩固跟着"当天剩余容量"排，
        // 10-22 与 10-23 各生成一条 755 分钟的巩固——单任务上限是 120 分钟，它超了六倍，
        // 还把计网整天的基础挤没，24 节只排进 12 节。这条用例锁住两件事：
        // 1) 每条任务都不越过单任务上限，巩固块另有自己的上限；
        // 2) 计组进入巩固之后，计网的 24 节基础仍然全部排进计划，并且继续往后排。
        val nodes = listOf(node("co-1", "cs", "custom:co", "计组概述", 1)) +
            (1..24).map { node("net-$it", "cs", "custom:net", "计网$it", 10 + it) }
        val p = pure(snap(nodes, minutes = 120, politics = "2099-01-01"))
        val keeps = p.tasks.filter { it.kind == "二轮巩固" }
        assertTrue("这条夹具必须真的排到二轮巩固，否则没覆盖到抢占路径", keeps.isNotEmpty())
        keeps.forEach {
            assertTrue("巩固 ${it.id} 排了 ${it.minutes} 分钟，超过巩固块上限", it.minutes <= FoundationHorizon.MAX_KEEP_MINUTES)
        }
        p.tasks.forEach {
            assertTrue("任务 ${it.id} 排了 ${it.minutes} 分钟，超过单任务上限", it.minutes <= TrackWorkload.MAX_UNIT_MINUTES)
        }
        val netIds = (1..24).map { "net-$it#0" }.toSet()
        val netFoundation = p.tasks.filter { it.nodeId.startsWith("net-") && FoundationHorizon.isFoundationRound(it.kind) }
        assertEquals(netIds, netFoundation.map { FoundationHorizon.sourceField(it.customSource, "单元") }.toSet())
        // 巩固不能成为另一支基础学习的终点：计网基础要一直排到计组开始巩固之后。
        val coRound = p.tasks.filter { it.nodeId == "co-1" && it.kind == "二轮" }
        assertTrue(coRound.isNotEmpty())
        assertTrue(
            "计网基础结束于 ${netFoundation.maxOf { it.date }}，计组巩固从 ${keeps.minOf { it.date }} 就开始了",
            netFoundation.maxOf { it.date } > keeps.minOf { it.date }
        )
    }

    @Test fun calculusRound2DoesNotFinishMathParent() {
        val semester = day.minusWeeks(19).toString()
        val nodes = listOf(node("calc-1", "math", "custom:math", "极限", 1)) +
            (1..4).map { node("lin-$it", "math", "custom:linear", "行列式$it", 10 + it) }
        val s = snap(nodes, minutes = 90, semester = semester, politics = "2099-01-01")
        val p = pure(s)
        val gate = LocalDate.parse(semester).plusWeeks(20)
        val round = p.tasks.filter { it.nodeId == "calc-1" && it.kind == "二轮" }
        val linear = p.tasks.filter { it.nodeId.startsWith("lin-") && it.kind == "基础" }
        assertTrue(round.isNotEmpty())
        assertEquals(4, linear.size)
        assertTrue(round.any { LocalDate.parse(it.date).isBefore(gate) })
        // 新规则（2026-10-21）：线代不再等学期末才开放，从当前学习日就能排入。
        assertTrue("线代不应被推迟到学期末之后", linear.any { LocalDate.parse(it.date).isBefore(gate) })
        assertEquals("线代的开放日应是学习起点", day.toString(), FoundationHorizon.opensOn(s, "linear").toString())
        assertEquals(1, p.summary.tracks.first { it.id == "math" }.actualRound)
        assertEquals(0, p.summary.tracks.first { it.id == "linear" }.realDone)
        assertTrue(FoundationHorizon.parentProgress(p.summary, "数学").let { it.first < it.second })
    }

    @Test fun tracksCutOverIndependentlyAndTIsTheLatest() {
        val nodes = listOf(
            node("m-1", "math", "custom:math", "极限", 1),
            node("co-1", "cs", "custom:co", "计组", 2), node("co-2", "cs", "custom:co", "存储器", 3),
            node("cpp-1", "cpp", "cpp", "语法", 4), node("cpp-2", "cpp", "cpp", "分支", 5), node("cpp-3", "cpp", "cpp", "循环", 6)
        )
        val p = pure(snap(nodes, minutes = 200, politics = "2099-01-01"))
        // 新规则（2026-10-21）：C++ 融入 408，不再是独立主科，摘要里没有 cpp 这一行。
        assertTrue("C++ 不再是独立主科", p.summary.tracks.none { it.id == "cpp" })
        // 各主线的结束日各自独立，最晚的那条就是全程结束日。
        val ends = listOf("math", "co").map { id -> p.summary.tracks.first { row -> row.id == id }.projectedFoundationEnd }
        assertEquals(2, ends.distinct().size)
        assertEquals(ends.max(), p.summary.foundationEnd)
        // C++ 的去向只在内部留一条说明，不进前台缺口清单。
        assertTrue(p.audit.any { it.trackId == "cpp" && it.state == "已融入408" })
        assertTrue(p.summary.unfinished.none { it.startsWith("cpp-") })
        assertTrue(p.summary.complete)
    }

    @Test fun politicsStartsLateAndStaysInScope() {
        val start = day.plusDays(40)
        val nodes = listOf(node("m-1", "math", "custom:math", "极限", 1), node("politics-a", "politics", "politics", "马原", 2), node("politics-b", "politics", "politics", "政经", 3))
        val p = pure(snap(nodes, minutes = 90, politics = start.toString()))
        val politics = p.tasks.filter { it.nodeId.startsWith("politics") && it.kind == "基础" }
        assertEquals(2, politics.size)
        assertTrue(politics.all { !LocalDate.parse(it.date).isBefore(start) })
        assertFalse(LocalDate.parse(p.summary.foundationEnd).isBefore(start))
        val row = p.summary.tracks.first { it.id == "politics" }
        assertEquals(0, row.realDone)
        assertEquals(1, row.actualRound)
        assertFalse(row.status.contains("已完成"))
        assertTrue(p.summary.blockers.joinToString(), p.summary.complete)
    }

    @Test fun futureDependentIsPlannedButRealPrerequisiteStaysUnmet() {
        val nodes = listOf(node("b-1", "math", "custom:math", "后续", 1, "a-1"), node("a-1", "math", "custom:math", "前置", 2))
        val s = snap(nodes, minutes = 90, politics = "2099-01-01")
        val p = pure(s)
        val a = p.tasks.first { it.nodeId == "a-1" && it.kind == "基础" }
        val b = p.tasks.first { it.nodeId == "b-1" && it.kind == "基础" }
        // 前置必须先完成：要么在前一天，要么在同一天的前一块之后。
        // 同一天按先后排多块是允许的，后块以完成前块为条件，不绕过前置。
        val aEnd = p.assignments.first { it.taskId == a.id }.endMinute
        val bStart = p.assignments.first { it.taskId == b.id }.startMinute
        assertTrue("前置没有排在后面：$a -> $b", a.date < b.date || (a.date == b.date && bStart >= aEnd))
        assertTrue(FoundationHorizon.sourceField(b.customSource, "依赖").contains("a-1"))
        assertFalse(Planner.prerequisitesMet(nodes.first { it.id == "b-1" }, s.mastery))
    }

    @Test fun protectedWorkStaysAndOnlyUnstartedUnitsMove() {
        val nodes = (1..4).map { node("m-$it", "math", "custom:math", "单元$it", it) }
        val id = "h6:m-1#0"
        val task = LearningTask(id, "m-1", day.toString(), "已开始", 25, "基础", customSource = "轮次：基础\n单元：m-1#0\n学习线：math")
        val s = snap(nodes, tasks = listOf(task), assignments = listOf(TaskAssignment(id, id, day.toString(), 8 * 60, 8 * 60 + 25)),
            versions = listOf(StudyPlanVersion("task-identity:$id", 0, 6, gson.toJson(TaskIdentity("horizon", "m-1#0", 0)))),
            attempts = listOf(PracticeAttempt("att", id, "m-1", day.toString(), 80, 0, "知识点小测")), politics = "2099-01-01")
        assertFalse(FoundationHorizon.replaces(s, task, day))
        val p = pure(s)
        assertTrue(p.tasks.none { it.id == id || FoundationHorizon.sourceField(it.customSource, "单元") == "m-1#0" })
        assertEquals(setOf("m-2#0", "m-3#0", "m-4#0"), p.tasks.filter { it.kind == "基础" }.map { FoundationHorizon.sourceField(it.customSource, "单元") }.toSet())
    }

    @Test fun earlyFinishMovesThatLineToRound2WithoutDeletingOthers() {
        val nodes = listOf(node("co-1", "cs", "custom:co", "计组", 1), node("net-1", "cs", "custom:net", "计网", 2), node("net-2", "cs", "custom:net", "物理层", 3))
        val s = snap(nodes, minutes = 120, politics = "2099-01-01", versions = listOf(StudyPlanVersion("book-progress:co-1", 0, 6, gson.toJson(BookProgress("co-1", sectionIndex = 1, sectionFinished = true)))))
        val p = pure(s)
        assertTrue(p.tasks.none { it.nodeId == "co-1" && it.kind == "基础" })
        assertTrue(p.tasks.any { it.nodeId == "co-1" && it.kind == "二轮" })
        assertEquals(2, p.tasks.count { it.nodeId.startsWith("net-") && it.kind == "基础" })
        assertEquals(2, p.summary.tracks.first { it.id == "co" }.actualRound)
        assertEquals(1, p.summary.tracks.first { it.id == "net" }.actualRound)
    }

    @Test fun round2DoesNotStarveFoundationOrExceedBudget() {
        val nodes = listOf(node("co-1", "cs", "custom:co", "计组", 1)) + (1..24).map { node("net-$it", "cs", "custom:net", "计网$it", 10 + it) }
        val p = pure(snap(nodes, politics = "2099-01-01"))
        val coEnd = p.tasks.filter { it.nodeId == "co-1" && it.kind == "基础" }.maxOf { it.date }
        assertTrue(p.tasks.any { it.nodeId.startsWith("net-") && it.kind == "基础" && it.date > coEnd })
        assertTrue(p.tasks.any { it.nodeId == "co-1" && it.kind == "二轮" && it.date > coEnd })
    }

    @Test fun restDaysStayEmptyAndMoveTheEndLater() {
        // 工作量必须大到"少一天"能看得出来：12 个单元在 08:00–22:00 的窗口里两天就排完了，
        // 拿它测"休息日把结束日推后"等于什么都没测。这里给 60 个单元。
        val nodes = (1..60).map { node("m-$it", "math", "custom:math", "单元$it", it) }
        val open = pure(snap(nodes, politics = "2099-01-01"))
        assertTrue(
            "夹具要真的跨过一周：基础结束 ${open.summary.foundationEnd} 应当晚于起点 13 天",
            LocalDate.parse(open.summary.foundationEnd).isAfter(day.plusDays(13))
        )
        // 工作日休息：考研主线少一天，基础结束日必须推后。
        val restedWeekday = pure(snap(nodes, politics = "2099-01-01", availability = windows(setOf(day.dayOfWeek.value))))
        assertTrue(
            "工作日设为休息日后，那天不该有任务：${restedWeekday.tasks.filter { it.date == day.toString() }.map { it.id }}",
            restedWeekday.tasks.none { it.date == day.toString() }
        )
        assertTrue(
            "工作日设为休息日后，基础结束日应当推后：不休息 ${open.summary.foundationEnd}，休息 ${restedWeekday.summary.foundationEnd}",
            LocalDate.parse(restedWeekday.summary.foundationEnd).isAfter(LocalDate.parse(open.summary.foundationEnd))
        )
        // 周末休息：2026-10-23 起周末是拓展日，考研主线本来就不排在周末，
        // 所以把周日设成休息日**不应该**改变考研基础结束日——它只影响当天的拓展课。
        val firstSunday = day.plusDays(((7 - day.dayOfWeek.value) % 7).toLong())
        val restedSunday = pure(snap(nodes, politics = "2099-01-01", availability = windows(setOf(7))))
        assertTrue("夹具里要真的有周日：起点 $day 的下一个周日是 $firstSunday", firstSunday.isBefore(LocalDate.parse(open.summary.foundationEnd)))
        assertTrue("周日设为休息日后，那天不该有任何任务", restedSunday.tasks.none { it.date == firstSunday.toString() })
        assertEquals(
            "周末本来就不排考研主线，休息周日不改变基础结束日",
            open.summary.foundationEnd, restedSunday.summary.foundationEnd
        )
    }

    @Test fun aFullCourseDoesNotBecomeStudyTime() {
        val nodes = (1..8).map { node("m-$it", "math", "custom:math", "单元$it", it) }
        // 新规则下每天只排当天那一组分支，所以满课日要落在主线日上，
        // 才能看出"满课把结束日推后"这件事（满课日当天的可用空档为 0）。
        val blocked = day
        val course = CourseSchedule("lab", "实验", blocked.dayOfWeek.value, 8 * 60, 22 * 60, exactDate = blocked.toString())
        val plain = pure(snap(nodes, politics = "2099-01-01"))
        val crowded = pure(snap(nodes, politics = "2099-01-01", courses = listOf(course)))
        assertTrue(crowded.tasks.none { it.date == blocked.toString() })
        // 放不下的原因只进内部记录（audit），前台不展示缺口清单。
        assertTrue("满课日要记内部不可行原因", crowded.audit.any { it.id == "capacity:infeasible" && it.reason.contains(blocked.toString()) })
        assertTrue(LocalDate.parse(crowded.summary.foundationEnd).isAfter(LocalDate.parse(plain.summary.foundationEnd)))
    }

    @Test fun laterTimetableIsLabeledAsEstimate() {
        val semester = day.minusWeeks(19).toString()
        val nodes = (1..20).map { node("m-$it", "math", "custom:math", "单元$it", it) }
        val s = snap(nodes, semester = semester, politics = "2099-01-01")
        val p = pure(s)
        val gate = LocalDate.parse(semester).plusWeeks(20)
        assertTrue(p.tasks.any { LocalDate.parse(it.date).isBefore(gate) })
        assertTrue(p.tasks.any { !LocalDate.parse(it.date).isBefore(gate) })
        assertTrue(p.summary.capacityNote.contains("第20周") && p.summary.capacityNote.contains("预计") && p.summary.capacityNote.contains("没有提高"))
        p.tasks.forEach { t ->
            val label = FoundationHorizon.slotLabel(s, LocalDate.parse(t.date))
            assertEquals(if (LocalDate.parse(t.date).isBefore(gate)) "已确认" else "预计", label)
        }
    }

    @Test fun missingScopeDoesNotClaimComplete() {
        val nodes = listOf(node("m-1", "math", "custom:math", "极限", 1), node("custom-x", "cs", "custom:unclassified", "未归类知识点", 2), node("m-2", "math", "custom:math", "导数", 3, "missing-id"))
        val p = pure(snap(nodes, minutes = 90, politics = "2099-01-01"))
        assertFalse(p.summary.complete)
        assertTrue(p.summary.unfinished.any { it.contains("custom-x") })
        assertTrue(p.summary.unfinished.any { it.startsWith("m-2#") })
        assertTrue(p.summary.blockers.any { "未归" in it || "没有排进" in it })
        assertTrue(p.summary.blockers.any { "missing-id" in it })
        assertTrue(p.tasks.none { it.nodeId == "custom-x" })
        assertTrue(p.tasks.any { it.nodeId == "m-1" && it.kind == "基础" })
    }

    @Test fun shortExamShowsDelayWithoutCuttingScope() {
        val nodes = (1..15).map { node("m-$it", "math", "custom:math", "单元$it", it) }
        // 考期就在明天：基础要排到第 4 天，**必须**如实说会晚，
        // 并且不能靠删范围或提高每天时长来"赶上"。
        val p = pure(snap(nodes, exam = day.plusDays(1).toString(), politics = "2099-01-01"))
        assertTrue(p.summary.examNote.contains("晚") && p.summary.examNote.contains("没有删减") && p.summary.examNote.contains("没有提高"))
        assertEquals(15, p.tasks.count { it.kind == "基础" })
        assertTrue(p.summary.examNote.contains("预计"))
    }

    @Test fun repeatProjectionKeepsIdentity() {
        val nodes = (1..6).map { node("m-$it", "math", "custom:math", "单元$it", it) }
        val s = snap(nodes, politics = "2099-01-01")
        val a = pure(s); val b = pure(s)
        assertEquals(a.tasks.map { it.id }, b.tasks.map { it.id })
        assertEquals(a.tasks.map { it.date }, b.tasks.map { it.date })
        assertEquals(a.tasks.map { it.kind }, b.tasks.map { it.kind })
        assertEquals(a.tasks.map { it.customSource }, b.tasks.map { it.customSource })
    }

    @Test fun manualDateMoveKeepsUnitAndSource() {
        val nodes = (1..3).map { node("m-$it", "math", "custom:math", "单元$it", it) }
        val first = pure(snap(nodes, politics = "2099-01-01")).tasks.first { it.kind == "基础" }
        val held = first.copy(date = day.plusDays(3).toString())
        val s = snap(nodes, politics = "2099-01-01", tasks = listOf(held), assignments = listOf(TaskAssignment(held.id, held.id, held.date, 8 * 60, 8 * 60 + held.minutes, true)),
            versions = listOf(StudyPlanVersion("task-identity:${held.id}", 0, 6, gson.toJson(TaskIdentity("horizon", FoundationHorizon.sourceField(held.customSource, "单元"), 0)))))
        assertFalse(FoundationHorizon.replaces(s, held, day))
        val again = pure(s)
        assertTrue(again.tasks.none { it.id == held.id })
        assertEquals(first.customSource, held.customSource)
        assertFalse(held.id.contains(held.date))
    }

    @Test fun contentChangeUpdatesScopeButKeepsUnitId() {
        val a = pure(snap(listOf(node("m-1", "math", "custom:math", "极限", 1)), politics = "2099-01-01")).tasks.first { it.kind == "基础" }
        val b = pure(snap(listOf(node("m-1", "math", "custom:math", "导数", 1)), politics = "2099-01-01")).tasks.first { it.kind == "基础" }
        assertEquals(a.id, b.id)
        assertNotEquals(a.customSource, b.customSource)
    }

    @Test fun finishedTaskWithoutBookmarkDoesNotCompleteTheNode() {
        val nodes = listOf(node("m-1", "math", "custom:math", "极限", 1), node("m-2", "math", "custom:math", "导数", 2))
        val done = LearningTask("old", "m-1", day.minusDays(1).toString(), "旧任务", 25, "理解", status = "已完成")
        val p = pure(snap(nodes, tasks = listOf(done), politics = "2099-01-01"))
        assertTrue(p.tasks.any { FoundationHorizon.sourceField(it.customSource, "单元") == "m-1#0" })
        assertEquals(0, p.summary.tracks.first { it.id == "math" }.realDone)
    }

    @Test fun exportAndFilterKeepRoundScopeAndDependencies() {
        val nodes = listOf(node("co-1", "cs", "custom:co", "计组", 1), node("net-1", "cs", "custom:net", "计网", 2), node("net-2", "cs", "custom:net", "物理层", 3))
        val s0 = snap(nodes, minutes = 120, politics = "2099-01-01")
        val p = pure(s0)
        val versions = p.tasks.map { StudyPlanVersion("task-identity:${it.id}", 0, 6, gson.toJson(TaskIdentity("horizon", FoundationHorizon.sourceField(it.customSource, "单元"), 1))) }
        val rows = FoundationHorizon.exportPlanTasks(s0.copy(tasks = p.tasks, assignments = p.assignments, versions = versions))
        assertEquals(p.tasks.size, rows.size())
        val required = setOf("id", "nodeId", "date", "title", "minutes", "startMinute", "difficulty", "source", "kind")
        rows.forEach { el ->
            val o = el.asJsonObject
            assertEquals(required, o.keySet())
            assertEquals(FoundationHorizon.sourceField(o["source"].asString, "轮次"), o["kind"].asString)
            assertTrue(o["source"].asString.contains("轮次："))
            assertTrue(o["source"].asString.contains("依赖："))
            assertTrue(o["source"].asString.contains("绑定：task-quiz:"))
        }
        assertEquals(3, rows.count { it.asJsonObject["source"].asString.contains("轮次：基础") })
        assertTrue(rows.any { it.asJsonObject["source"].asString.contains("轮次：二轮") })
        val month = p.tasks.first().date.take(7)
        assertEquals(p.tasks.filter { it.date.startsWith(month) }, FoundationHorizon.filterTasks(p.tasks, month, "全部", "全部"))
        assertEquals(p.tasks, FoundationHorizon.filterTasks(p.tasks, "全部", "全部", "全部"))
        assertTrue(FoundationHorizon.filterTasks(p.tasks, "全部", "net", "基础").all { it.kind == "基础" && it.nodeId.startsWith("net-") })
    }

    @Test fun nearTermGeneratorStillCapsAt84AndFullCatalogIsCovered() {
        val assets = File(requireNotNull(System.getProperty("yanxu.assets")))
        val nodes = JsonParser.parseString(File(assets, "curriculum.json").readText()).asJsonObject.getAsJsonArray("nodes").map { gson.fromJson(it, SyllabusNode::class.java) }
        val s = StudySnapshot(
            profiles = listOf(UserProfile(startDate = day.toString(), onboarded = true)),
            nodes = nodes, availability = windows(),
            versions = listOf(StudyPlanVersion(StudyProgram.ID, 0, Planner.RULE_VERSION, gson.toJson(StudyProgram(startDate = day.toString()))))
        )
        try {
            Planner.generate(s, day, 85); fail("近程生成器不应接受85天")
        } catch (_: IllegalArgumentException) {}
        val mastery = s.mastery; val versions = s.versions
        val full = FoundationHorizon.project(s, day)
        assertSame(mastery, s.mastery); assertSame(versions, s.versions)
        assertTrue(full.tasks.size > 84)
        assertTrue(full.summary.blockers.joinToString(" | ") + full.summary.unfinished.take(8), full.tasks.any { it.nodeId.startsWith("politics") && it.kind == "基础" })
        val politicsOpen = FoundationHorizon.opensOn(s, "politics")
        assertTrue(politicsOpen.isBefore(LocalDate.parse(s.profile.politicsStart)))
        assertTrue(full.tasks.all { it.date <= FoundationHorizon.ROUND_ONE_END })
        assertTrue(full.tasks.filter { it.nodeId.startsWith("politics") }.all { !LocalDate.parse(it.date).isBefore(politicsOpen) })
        assertTrue(full.tasks.count { it.nodeId == "cs-118" && FoundationHorizon.isFoundationRound(it.kind) } > OwnedBooks.sectionCount("cs-118"))
        assertFalse(full.summary.complete)
        val gate = FoundationHorizon.semesterEnd(s)
        listOf("linear", "probability", "ds", "os").forEach { track ->
            val rows = full.tasks.filter { FoundationHorizon.sourceField(it.customSource, "学习线") == track && it.kind == "基础" }
            assertTrue(track + full.summary.blockers.joinToString(), rows.isNotEmpty())
            // 新规则（2026-10-21）：这四支从学习起点就开放，不再等学期末（gate）才排。
            assertTrue("$track 不应等到学期末才排：${rows.map { it.date }.distinct()}", rows.any { LocalDate.parse(it.date).isBefore(gate) })
            assertTrue("$track 的任务不能早于学习起点", rows.all { !LocalDate.parse(it.date).isBefore(day) })
            assertEquals("$track 的开放日应是学习起点", day.toString(), FoundationHorizon.opensOn(s, track).toString())
        }
        full.tasks.groupBy { it.date }.forEach { (date, rows) ->
            assertTrue(rows.sumOf { it.minutes } <= Planner.suggestedMinutes(s, LocalDate.parse(date)))
        }
        val triples = full.tasks.map { Triple(it.date, it.nodeId, it.kind) }
        assertEquals(triples.size, triples.distinct().size)
        val foundationIds = full.tasks.filter { FoundationHorizon.isFoundationRound(it.kind) }.map { FoundationHorizon.sourceField(it.customSource, "单元") }.toSet()
        val uncovered = full.summary.unfinished.filter { it !in foundationIds && !it.startsWith("custom-") }
        if (full.summary.complete) assertTrue(full.summary.foundationEnd.isNotBlank()) else assertTrue(full.summary.unfinished.isNotEmpty())
        assertTrue(uncovered.joinToString(), uncovered.isEmpty() || !full.summary.complete)
        val early = full.summary.tracks.filter { row ->
            row.projectedFoundationEnd.isNotBlank() && row.projectedFoundationEnd < FoundationHorizon.ROUND_ONE_END &&
                full.audit.filter { it.trackId == row.id }.all { it.state in listOf("已安排", "已完成") }
        }
        assertTrue(early.joinToString { "${it.id}:${it.round2Placed}:${it.projectedFoundationEnd}" }, early.isNotEmpty() && early.all { it.round2Placed > 0 })
        assertTrue(full.summary.tracks.all { it.actualRound == 1 })
        val vocab = full.tasks.filter { FoundationHorizon.sourceField(it.customSource, "学习线") == "english-vocabulary" }
        val vocabDates = vocab.map { LocalDate.parse(it.date) }.distinct().sorted()
        assertTrue(vocab.size > 1)
        vocabDates.zipWithNext().forEach { (a, b) -> assertTrue("词汇 $a -> $b", ChronoUnit.DAYS.between(a, b) <= 30) }
        assertTrue(ChronoUnit.DAYS.between(vocabDates.last(), LocalDate.parse(full.tasks.maxOf { it.date })) <= 30)
        assertTrue(full.tasks.none { FoundationHorizon.sourceField(it.customSource, "学习线") == "english-vocabulary" && it.kind == "二轮" })
        val readingEnd = full.summary.tracks.single { it.id == "english-reading" }.projectedFoundationEnd
        val readingDates = full.tasks.filter { FoundationHorizon.sourceField(it.customSource, "学习线") == "english-reading" && it.date >= readingEnd }.map { LocalDate.parse(it.date) }.sorted()
        readingDates.zipWithNext().forEach { (a, b) -> assertTrue("阅读 $a -> $b", ChronoUnit.DAYS.between(a, b) <= 30) }
    }

    @Test fun hashInTaskIdRoundTripsThroughTheRoute() {
        val id = "h6:math-008#0"
        val encoded = RouteIds.encode(id)
        assertFalse(encoded.contains('#'))
        assertEquals(id, RouteIds.decode(encoded))
        assertEquals("task/$encoded", RouteIds.task(id))
        assertEquals("quiz/$encoded", RouteIds.quiz(id))
        assertEquals(id, RouteIds.decode(RouteIds.decode(encoded)))
    }

    @Test fun planIdErrorsDistinguishIllegalDuplicateAndAcceptHash() {
        assertNull(planTaskIdError("h6:math-008#0", false))
        assertEquals("任务ID冲突", planTaskIdError("h6:math-008#0", true))
        assertEquals("任务ID含有非法字符", planTaskIdError("h6:math 008", false))
    }

    @Test fun futureHoldDoesNotUnlockSuccessorEarly() {
        val nodes = listOf(node("b-1", "math", "custom:math", "后续", 2, "a-1"), node("a-1", "math", "custom:math", "前置", 1))
        val holdDay = day.plusDays(30)
        val held = LearningTask("protected-future", "a-1", holdDay.toString(), "保留的前置", 25, "基础", note = "先不要动")
        val slot = TaskAssignment(held.id, held.id, holdDay.toString(), 600, 625, manuallyMoved = true)
        val p = pure(snap(nodes, minutes = 90, politics = "2099-01-01", tasks = listOf(held), assignments = listOf(slot)))
        assertTrue(p.tasks.none { it.nodeId == "a-1" })
        assertTrue(p.tasks.filter { it.nodeId == "b-1" && it.kind == "基础" }.all { it.date >= holdDay.toString() })
        p.tasks.filter { it.nodeId == "b-1" && it.date == holdDay.toString() }.forEach { task ->
            assertTrue(p.assignments.first { it.taskId == task.id }.startMinute >= 625)
        }
        assertFalse(LocalDate.parse(p.summary.foundationEnd).isBefore(holdDay))
        // 2026-10-23：周末是拓展日，周末任务类型是「拓展」，不属于考研主线的二轮/巩固口径，
        // 因此这条只管考研主线自己——周末六门课各有自己的前置与模板时段。
        val mainline = p.tasks.filter { it.kind != "基础" && !it.nodeId.startsWith(WeekendCourses.NODE_PREFIX) }
        assertTrue("主线的非基础轮次不该排在保留日之前：${mainline.map { "${it.date} ${it.kind} ${it.nodeId}" }.take(5)}", mainline.all { it.date >= holdDay.toString() })
    }

    @Test fun finishedStepKeepsANewStepAndTheSectionCursor() {
        val nodes = listOf(node("m-1", "math", "custom:math", "极限", 1))
        val first = pure(snap(nodes, politics = "2099-01-01")).tasks.first { it.kind == "基础" }
        assertEquals("h6:m-1#0", first.id)
        fun progress(next: String) = StudyPlanVersion(
            "book-progress:m-1", 0, 6,
            gson.toJson(BookProgress("m-1", sectionIndex = 0, sectionFinished = false, nextExercise = next, locatorSection = 0))
        )
        val done1 = first.copy(status = "已完成")
        val s1 = snap(nodes, politics = "2099-01-01", tasks = listOf(done1), versions = listOf(progress("3")))
        assertEquals(0, FoundationHorizon.completedSections(s1, "m-1"))
        // 续排的下一步仍然是**基础**（首块或续块）：同一天同一知识点不能有两条同类型任务，
        // 所以当天下面已经有同知识点的基础任务时，新排的那条走"基础续"。
        val second = FoundationHorizon.project(s1, day.plusDays(1)).tasks
            .first { FoundationHorizon.isFoundationRound(it.kind) }
        assertEquals("h6:m-1#0#1", second.id)
        assertTrue(second.customSource, second.customSource.contains("第3题"))
        assertEquals(0, FoundationHorizon.completedSections(s1, "m-1"))
        val done2 = second.copy(status = "已完成")
        val s2 = snap(nodes, politics = "2099-01-01", tasks = listOf(done1, done2), versions = listOf(progress("6")))
        val third = FoundationHorizon.project(s2, day.plusDays(2)).tasks
            .first { FoundationHorizon.isFoundationRound(it.kind) }
        assertEquals("h6:m-1#0#2", third.id)
        assertTrue(third.customSource.contains("第6题"))
        assertTrue(listOf(done1.id, done2.id).all { id -> third.id != id })
        assertFalse(s2.progress("m-1").sectionFinished)
        assertEquals(0, s2.progress("m-1").sectionIndex)
    }

    @Test fun enabledPoliticsWithoutNodesIsNotComplete() {
        val nodes = listOf(
            node("m-1", "math", "custom:math", "极限", 1),
            node("lin-1", "math", "custom:linear", "行列式", 2),
            node("prob-1", "math", "custom:probability", "概率", 3)
        )
        val subjects = listOf(Subject("math", "数学", 135), Subject("politics", "政治", 70))
        val open = pure(snap(nodes, subjects = subjects, politics = "2099-01-01"))
        assertFalse(open.summary.complete)
        val text = open.summary.blockers.joinToString() + open.summary.unfinished.joinToString()
        assertTrue(text, text.contains("politics") || text.contains("政治"))
        val closed = pure(snap(
            nodes, subjects = subjects, politics = "2099-01-01",
            versions = listOf(StudyPlanVersion("track-closed:politics", 0, 6, "closed"))
        ))
        assertTrue(closed.summary.blockers.joinToString(), closed.summary.complete)
        assertTrue(closed.summary.blockers.none { "政治知识点没有形成" in it })
    }

    @Test fun vocabularySampleDoesNotFinishTheTrack() {
        val p = pure(snap(listOf(node("english-129", "english", "english", "词汇", 1)), politics = "2099-01-01"))
        assertFalse(p.summary.complete)
        assertTrue(p.summary.unfinished.any { "english-vocabulary" in it })
        assertEquals(1, p.summary.tracks.first { it.id == "english-vocabulary" }.actualRound)
        assertTrue(p.tasks.none { it.nodeId == "english-129" && it.kind == "二轮" })
        assertTrue(p.summary.examNote.contains("当前计划") && p.summary.examNote.contains(FoundationHorizon.ROUND_ONE_END))
        val vocab = p.tasks.filter { FoundationHorizon.sourceField(it.customSource, "学习线") == "english-vocabulary" }
        assertTrue(vocab.size > 1)
        val dates = vocab.map { LocalDate.parse(it.date) }.distinct().sorted()
        dates.zipWithNext().forEach { (a, b) -> assertTrue("$a -> $b", ChronoUnit.DAYS.between(a, b) <= 10) }
        assertTrue(vocab.any { it.kind == "复习" && it.customSource.contains("不把它们记成已经背完") })
        assertTrue(ChronoUnit.DAYS.between(dates.last(), LocalDate.parse(p.tasks.maxOf { it.date })) <= 14)
    }

    @Test fun finishedReadingDoesNotLeaveAMonthGap() {
        val nodes = listOf(node("english-130", "english", "english", "阅读", 1)) +
            (1..24).map { node("m-$it", "math", "custom:math", "高数$it", 10 + it) }
        val versions = listOf(StudyPlanVersion("book-progress:english-130", 0, 6, gson.toJson(BookProgress("english-130", sectionIndex = 1, sectionFinished = true))))
        val p = pure(snap(nodes, minutes = 40, politics = "2099-01-01", versions = versions))
        val dates = p.tasks.filter { FoundationHorizon.sourceField(it.customSource, "学习线") == "english-reading" }.map { LocalDate.parse(it.date) }.sorted()
        assertTrue(dates.joinToString(), dates.size >= 2)
        dates.zipWithNext().forEach { (a, b) ->
            val gap = ChronoUnit.DAYS.between(a, b)
            assertTrue("$a -> $b = $gap", gap <= 30)
        }
        assertTrue(p.tasks.all { it.date <= FoundationHorizon.ROUND_ONE_END })
    }

    @Test fun earlyTracksEachGetAFirstRoundWhileLaterFoundationContinues() {
        val nodes = listOf(node("m-1", "math", "custom:math", "极限", 1), node("co-1", "cs", "custom:co", "计组", 2)) +
            (1..8).map { node("net-$it", "cs", "custom:net", "计网$it", 10 + it) }
        val p = pure(snap(nodes, politics = "2099-01-01"))
        val early = p.summary.tracks.filter { row ->
            row.projectedFoundationEnd.isNotBlank() && row.projectedFoundationEnd < FoundationHorizon.ROUND_ONE_END &&
                p.audit.filter { it.trackId == row.id }.all { it.state in listOf("已安排", "已完成") }
        }
        assertTrue(early.map { it.id }.toString(), early.map { it.id }.containsAll(listOf("math", "co")))
        assertTrue(early.joinToString { "${it.id}:${it.round2Placed}" }, early.all { it.round2Placed > 0 })
        assertTrue(p.tasks.any { it.kind == "二轮" })
        assertTrue(p.summary.tracks.all { it.actualRound == 1 })
        val netStill = p.tasks.filter { it.nodeId.startsWith("net-") && it.kind == "基础" }
        assertTrue(netStill.size > 1)
        assertTrue(p.tasks.all { it.date <= FoundationHorizon.ROUND_ONE_END })
    }

    @Test fun planExportDropsHiddenForecastsAndKeepsFinishedRows() {
        val visible = LearningTask("h6:m-1#0", "m-1", "2027-03-31", "可见", 25, "基础", customSource = "轮次：基础\n单元：m-1#0")
        val hidden = LearningTask("h6:m-2#0", "m-2", "2027-04-02", "保留", 25, "基础", note = "已有笔记须保留", customSource = "轮次：基础\n单元：m-2#0")
        val done = LearningTask("h6:m-3#0", "m-3", "2027-04-03", "已学", 25, "基础", status = "已完成", customSource = "轮次：基础\n单元：m-3#0")
        fun ident(id: String) = StudyPlanVersion("task-identity:$id", 0, 6, gson.toJson(TaskIdentity("horizon", id.removePrefix("h6:"), 0)))
        val s = snap(listOf(node("m-1", "math", "custom:math", "极限", 1)), politics = "2099-01-01", tasks = listOf(visible, hidden, done), versions = listOf(ident(visible.id), ident(hidden.id), ident(done.id)))
        val ids = FoundationHorizon.exportPlanTasks(s).map { it.asJsonObject["id"].asString }
        assertTrue(visible.id in ids)
        assertFalse(hidden.id in ids)
        assertTrue(done.id in ids)
        assertFalse(s.shownInCurrentPlan(hidden))
        assertTrue(s.shownInCurrentPlan(done))
        assertTrue(s.replannable(visible, day))
        assertFalse(s.replannable(hidden, day))
    }

    @Test fun tomorrowReplanKeepsTodaysOtherTaskAndContinuesTheFinishedOne() {
        val nodes = listOf(node("a-1", "math", "custom:math", "甲", 1), node("a-2", "math", "custom:math", "甲二", 2), node("b-1", "cs", "custom:co", "乙", 3))
        val first = FoundationHorizon.project(snap(nodes, minutes = 180, politics = "2099-01-01"), day)
        val todayTasks = first.tasks.filter { it.date == day.toString() }
        // 新规则（2026-10-21）：数学日只排数学支，408 的内容排到 408 日，不在同一天混排。
        assertEquals(listOf("a-1", "a-2"), todayTasks.map { it.nodeId }.distinct().sorted())
        assertTrue(first.tasks.none { it.date == day.toString() && it.nodeId == "b-1" })
        assertTrue(first.tasks.any { it.date == day.plusDays(1).toString() && it.nodeId == "b-1" })
        val finished = todayTasks.first { it.nodeId == "a-1" }
        val other = todayTasks.first { it.id != finished.id }
        fun ident(t: LearningTask) = StudyPlanVersion(
            "task-identity:${t.id}", 0, 6,
            gson.toJson(TaskIdentity("horizon", FoundationHorizon.sourceField(t.customSource, "单元").ifBlank { t.id.removePrefix("h6:") }, 0))
        )
        val kept = todayTasks.map { if (it.id == finished.id) it.copy(status = "等待复习") else it }
        val s = snap(
            nodes, minutes = 180, politics = "2099-01-01",
            tasks = kept,
            assignments = first.assignments.filter { a -> a.taskId in kept.map { it.id } },
            versions = kept.map { ident(it) }
        )
        val next = FoundationHorizon.project(s, day.plusDays(1))
        // 今天保留的两条都不再被重排成新的一份。
        assertTrue(next.tasks.none { it.id == other.id })
        assertTrue(next.tasks.none { it.id == finished.id })
        val protectedIds = kept.map { it.id }.toSet()
        assertTrue(next.tasks.none { it.id in protectedIds })
        // 基础被占住之后，这条学习线要继续往后走（进入二轮巩固），不能停摆。
        assertTrue("保留之后这条学习线仍要继续推进", next.tasks.any { it.nodeId == "a-1" || it.nodeId == "a-2" })
    }

    @Test fun round2SchedulesSectionPaperWorkInsteadOfOneCappedHour() {
        val paper = node("calc-paper", "math", "custom:math", "极限", 1).copy(exercises = "完成6道计算题")
        val p = pure(snap(listOf(paper), minutes = 180, politics = "2099-01-01"))
        val round = p.tasks.filter { it.nodeId == "calc-paper" && it.kind == "二轮" }.sortedBy { it.date }
        assertEquals(listOf("h6:calc-paper#r2", "h6:calc-paper#r2#0#1"), round.map { it.id })
        assertTrue(round.all { it.minutes == 36 + TrackWorkload.QUIZ_MINUTES + TrackWorkload.QUIZ_CORRECT_MINUTES })
        assertTrue(round[0].date <= round[1].date)
        assertTrue(round.all { it.customSource.contains("完成6道计算题") })
        assertTrue(round.all { it.customSource.contains("预计进入二轮") })
        assertTrue(round.all { it.customSource.contains("不预写会错的题号") })
        assertEquals(6 * TrackWorkload.MINUTES_PER_ITEM, TrackWorkload.sectionPracticeMinutes(paper, 1))
    }

    @Test fun probeProjectionAgreesWithFullProjection() {
        // 2026-10-23：`Repository.planFoundation` 事务里投影两次，预检那份只用来判断
        // 「会不会一条任务都排不出来」。probeOnly 提前收工省掉白跑的全程，
        // 但判定口径必须和全程一模一样：非空时两边都非空，空计划时两边都空。
        val busy = snap(listOf(node("m-1", "math", "custom:math", "高数单元", 1)), minutes = 120, politics = "2099-01-01")
        val full = FoundationHorizon.project(busy, day)
        val probe = FoundationHorizon.project(busy, day, probeOnly = true)
        assertFalse(full.tasks.isEmpty())
        assertFalse(probe.tasks.isEmpty())
        assertTrue("预检只跑到第一条就该停：${probe.tasks.size} vs ${full.tasks.size}", probe.tasks.size < full.tasks.size)
        assertTrue(probe.tasks.toSet().all { it in full.tasks.toSet() })

        // 空计划分支要把 summary 与 audit 写回记录，所以它必须跑完整程且与全程逐字段一致。
        val nothing = snap(emptyList(), minutes = 120, politics = "2099-01-01")
        val emptyFull = FoundationHorizon.project(nothing, day)
        val emptyProbe = FoundationHorizon.project(nothing, day, probeOnly = true)
        assertTrue(emptyFull.tasks.isEmpty())
        assertTrue(emptyProbe.tasks.isEmpty())
        assertFalse(emptyFull.summary.complete)
        assertEquals(emptyFull.summary, emptyProbe.summary)
        assertEquals(emptyFull.audit, emptyProbe.audit)
    }
}
