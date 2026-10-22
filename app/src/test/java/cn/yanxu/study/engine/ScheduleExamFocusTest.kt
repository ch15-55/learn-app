package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 2026-10-21 第零节：默认按「每天没有课」全力考研的排程模式。
 *
 * 本文件用真实 [Planner]、[LiveSchedule]、[ReminderPolicy] 与 [StudySnapshot.courseConflict]，
 * 不复刻实现逻辑、不使用 mock、不在 emulator 上跑。每条用例都显式写明当前用的是哪种模式：
 * 新口径（忽略课程）与旧口径（避开上课时间）各有断言，不把课程碰撞断言一律改成通过。
 *
 * 覆盖点：
 * - 打开时：原上课时段里的合法任务能真正落盘，容量与同窗口空课表场景一致；
 * - 打开时：个人挡期、休息日、可用时间窗口照旧生效，课程数据一条不少；
 * - 关闭时：原课表避让与课前课后 15 分钟缓冲恢复；
 * - 两种模式共用同一份持久化记录，重复刷新不抖动。
 */
class ScheduleExamFocusTest {

    private val today = LocalDate.of(2026, 10, 21)
    private val tomorrow get() = today.plusDays(1)
    private val reflowAt8 = LocalDateTime.of(2026, 10, 21, 8, 0)
    private val reflowAt10 = LocalDateTime.of(2026, 10, 21, 10, 0)
    private val gson = com.google.gson.Gson()

    private fun mathNode(id: String, number: Int) =
        SyllabusNode(id, "math", "", "高数题", "章节", "", "目标", "练习", 5, "教材", "陷阱", number)
    private fun englishNode(id: String) =
        SyllabusNode(id, "english", "", "阅读", "章节", "", "目标", "练习", 5, "教材", "陷阱", 0)

    /** 周一至周日各 540–900 一个整段窗口；[availability] 可以替换。 */
    private fun snapshot(
        ignoreCourses: Boolean? = null,
        courses: List<CourseSchedule> = emptyList(),
        availability: List<StudyAvailability> = (1..7).map { StudyAvailability("w$it", it, 540, 900) },
        tasks: List<LearningTask> = emptyList(),
        assignments: List<TaskAssignment> = emptyList(),
        nodes: List<SyllabusNode> = emptyList()
    ): StudySnapshot {
        val versions = buildList {
            add(StudyPlanVersion(IntensiveSchedule.DAY_KIND_RECORD, 0, Planner.RULE_VERSION,
                gson.toJson(mapOf(today.toString() to "math"))))
            if (ignoreCourses != null) add(StudyPlanVersion(ExamFocusMode.RECORD, 0, Planner.RULE_VERSION,
                gson.toJson(ExamFocus(ignoreCourses))))
            tasks.forEach { add(StudyPlanVersion("task-identity:${it.id}", 0, Planner.RULE_VERSION, gson.toJson(TaskIdentity("generated")))) }
        }
        return StudySnapshot(
            profiles = listOf(UserProfile(startDate = today.toString(), dailyMinutes = 180, onboarded = true)),
            tasks = tasks, assignments = assignments, nodes = nodes,
            courses = courses, availability = availability, versions = versions
        )
    }

    private fun classOn(day: LocalDate, start: Int, end: Int, name: String = "高数") =
        CourseSchedule("c-$name", name, day.dayOfWeek.value, start, end, 1, 30, 0, "", "大学课程")

    private fun blockOn(day: LocalDate, start: Int, end: Int) =
        CourseSchedule("block:1", "临时有事", day.dayOfWeek.value, start, end, 1, 60, 0,
            day.toString(), "临时挡期 · 去医院")

    // ---------- 模式本身 ----------

    /** 没有记录时就是新口径：不是新增一个默认关闭的开关。 */
    @Test fun absentRecordMeansIgnoreCourses() {
        assertTrue("默认必须是忽略课程占用", ExamFocusMode.ignoresCourses(snapshot()))
        assertTrue(ExamFocusMode.DEFAULT_IGNORE_COURSES)
    }

    /** 显式切回避让后读回同一份记录，不会被默认值覆盖，也不会被重启改回。 */
    @Test fun explicitAvoidModeSurvivesRepeatedReads() {
        val s = snapshot(ignoreCourses = false)
        repeat(3) { assertFalse("第 $it 次读取仍应避让", ExamFocusMode.ignoresCourses(s)) }
        // 记录按 id 覆盖写入：改成忽略课程后，同一份快照里不再有旧的避让记录。
        val switched = s.copy(versions = s.versions.filterNot { it.id == ExamFocusMode.RECORD } +
            StudyPlanVersion(ExamFocusMode.RECORD, 1, Planner.RULE_VERSION, gson.toJson(ExamFocus(true))))
        assertTrue("显式切换后应读到新口径", ExamFocusMode.ignoresCourses(switched))
    }

    // ---------- 容量与空档 ----------

    /** 打开时：原上课时段可排，容量与同窗口空课表场景一致。 */
    @Test fun ignoreModeCapacityMatchesTheSameWindowWithoutAnyCourse() {
        val course = classOn(today, 600, 700)
        val ignoring = snapshot(courses = listOf(course))
        val empty = snapshot()
        assertEquals("忽略课程时容量应与同窗口空课表一致",
            IntensiveSchedule.grossCapacityMinutes(empty, today),
            IntensiveSchedule.grossCapacityMinutes(ignoring, today))
        val slots = Planner.freeSlots(ignoring, today)
        assertTrue("课程时段 600–700 应可用，实际=$slots", slots.any { it.start <= 600 && it.end >= 700 })
    }

    /** 关闭时：原课表避让与课前课后 15 分钟缓冲恢复。 */
    @Test fun avoidModeKeepsCourseAndBufferBlocked() {
        val course = classOn(today, 600, 700)
        val avoiding = snapshot(ignoreCourses = false, courses = listOf(course))
        assertFalse(ExamFocusMode.ignoresCourses(avoiding))
        assertEquals("课程前后 15 分钟都应挡", listOf(MinuteSlot(540, 585), MinuteSlot(715, 900)),
            Planner.freeSlots(avoiding, today))
    }

    /** 打开时：个人挡期不是课程，继续挡；不会因为和课程写在同一张表里就一起失效。 */
    @Test fun personalBlockedPeriodStillBlocksInIgnoreMode() {
        val course = classOn(today, 540, 600)
        val block = blockOn(today, 660, 720)
        val s = snapshot(ignoreCourses = true, courses = listOf(course, block))
        assertTrue("挡期两种模式下都必须占用", ExamFocusMode.occupies(s, block))
        assertFalse("学校课程在忽略模式下不占用", ExamFocusMode.occupies(s, course))
        // 课程完全不挡（540 起可用），只有挡期连同前后 15 分钟被扣掉。
        assertEquals(listOf(MinuteSlot(540, 645), MinuteSlot(735, 900)), Planner.freeSlots(s, today))
    }

    /** 休息日与可用时间窗口照旧生效：「没有课」不等于 24 小时学习。 */
    @Test fun restDaysAndAvailabilityWindowsStillApplyInIgnoreMode() {
        val tuesday = today.plusDays((2 - today.dayOfWeek.value + 7) % 7L)
        val s = snapshot(ignoreCourses = true,
            availability = (1..7).map { if (it == 2) StudyAvailability("rest", it, 0, 0, rest = true) else StudyAvailability("w$it", it, 540, 900) })
        assertTrue("休息日必须返回空档", Planner.freeSlots(s, tuesday).isEmpty())
        assertEquals("普通日仍只给真实窗口内的分钟", 360, IntensiveSchedule.grossCapacityMinutes(s, today))
    }

    // ---------- 实时顺延 ----------

    /** 打开时：上课时段的合法任务真正落盘在当天（原失败场景在新口径下必须有落点）。 */
    @Test fun reflowKeepsALegalTaskInsideTheCourseWindowWhenIgnoringCourses() {
        val course = classOn(today, 540, 780)
        val task = LearningTask("ign-math", "math-008", today.toString(), "合成高数", 120, "理解")
        val s = snapshot(ignoreCourses = true, courses = listOf(course),
            tasks = listOf(task), assignments = listOf(TaskAssignment("ign-a", task.id, today.toString(), 540, 600)),
            nodes = listOf(mathNode("math-008", 8)))
        val r = LiveSchedule.reflow(s, reflowAt10)!!
        val a = r.assignments.firstOrNull { it.taskId == task.id }
        assertNotNull("忽略课程时这项合法任务应当落盘", a)
        assertEquals("必须落在当天而不是被课程推到以后", today.toString(), a!!.date)
        assertTrue("应落在真实可用窗口 540–900 内，实际=${a.startMinute}-${a.endMinute}",
            a.startMinute >= 540 && a.endMinute <= 900)
        assertTrue("应落在原课程时段 540–780 内，实际=${a.startMinute}-${a.endMinute}",
            a.startMinute >= 540 && a.endMinute <= 780)
    }

    /** 关闭时：同一夹具回到原课表避让，当天放不下就顺延，不是被"顺手排进去"。 */
    @Test fun avoidModeReflowDefersTheSameTaskOutOfTheCourseDay() {
        val course = classOn(today, 540, 780)
        val task = LearningTask("avoid-math", "math-008", today.toString(), "合成高数", 120, "理解")
        val s = snapshot(ignoreCourses = false, courses = listOf(course),
            tasks = listOf(task), assignments = listOf(TaskAssignment("avoid-a", task.id, today.toString(), 540, 600)),
            nodes = listOf(mathNode("math-008", 8)))
        val r = LiveSchedule.reflow(s, reflowAt10)!!
        val a = r.assignments.firstOrNull { it.taskId == task.id }
        assertNotNull("避让模式下应顺延到后面某一天，而不是丢掉", a)
        assertTrue("120 分钟放不进避让后的 795–900，应顺延而不是越窗或硬塞",
            a!!.date != today.toString())
        assertFalse("任务不应被记成未放入", r.unplaced.contains(task.id))
    }

    /** 重复刷新不抖动：已经排好的任务不会因为再刷新一次就被挪走。 */
    @Test fun repeatedReflowInIgnoreModeIsStable() {
        val course = classOn(today, 600, 660)
        val math = LearningTask("stable-math", "math-008", today.toString(), "合成高数", 60, "理解")
        val english = LearningTask("stable-eng", "english-129", today.toString(), "合成英语", 30, "理解")
        val base = snapshot(ignoreCourses = true, courses = listOf(course),
            tasks = listOf(math, english), nodes = listOf(mathNode("math-008", 8), englishNode("english-129")),
            assignments = listOf(TaskAssignment("sm", math.id, today.toString(), 540, 600),
                TaskAssignment("se", english.id, today.toString(), 1140, 1170)))
        val first = LiveSchedule.reflow(base, reflowAt10)!!
        val applied = base.copy(
            tasks = base.tasks.filterNot { it.id == math.id || it.id == english.id } + first.tasks,
            assignments = base.assignments.filterNot { it.taskId == math.id || it.taskId == english.id } + first.assignments)
        assertEquals("落盘后的时段应与第一次一致",
            first.assignments.map { it.taskId to (it.date to it.startMinute to it.endMinute) }.toSet(),
            applied.assignments.map { it.taskId to (it.date to it.startMinute to it.endMinute) }.toSet())
        val second = LiveSchedule.reflow(applied, reflowAt10)
        if (second != null) {
            assertEquals("重复刷新不应改变任务集合", first.tasks.map { it.id }.toSet(), second.tasks.map { it.id }.toSet())
            assertEquals("重复刷新不应改变时段",
                first.assignments.map { it.taskId to (it.date to it.startMinute to it.endMinute) }.toSet(),
                second.assignments.map { it.taskId to (it.date to it.startMinute to it.endMinute) }.toSet())
        }
    }

    // ---------- 其它共用入口 ----------

    /** 课程提醒不再把提醒时间顶开；静默时段仍然顶。 */
    @Test fun reminderFollowsTheSameMode() {
        val course = classOn(today, 19 * 60, 20 * 60)
        val now = LocalDateTime.of(2026, 10, 21, 18, 0)
        val ignoring = snapshot(ignoreCourses = true, courses = listOf(course)).planReminder(now, 19)
        val avoiding = snapshot(ignoreCourses = false, courses = listOf(course)).planReminder(now, 19)
        assertEquals("忽略课程时提醒应保持在设定时间", LocalDateTime.of(2026, 10, 21, 19, 0), ignoring.at)
        assertTrue("避让模式下提醒应被课程顶开", avoiding.at.isAfter(ignoring.at))
        assertFalse("忽略课程时不应报告因上课顺延", ignoring.reason.contains("上课"))
        val quiet = snapshot(ignoreCourses = true, courses = listOf(course)).planReminder(now, 23)
        assertTrue("静默时段两种模式都仍然顺延", quiet.at.hour == 7)
    }

    /** 课程冲突判定与排程同一口径：忽略课程时不再把已排时段挡回来。 */
    @Test fun courseConflictFollowsTheSameMode() {
        val started = LearningTask("cc-math", "math-008", today.toString(), "合成高数", 30, "理解", steps = 1)
        val slot = TaskAssignment("cc-a", started.id, today.toString(), 610, 640)
        val course = CourseSchedule("cc", "高数", today.dayOfWeek.value, 600, 700, 1, 30, 0, today.toString(), "大学课程")
        val base = snapshot(tasks = listOf(started), assignments = listOf(slot), nodes = listOf(mathNode("math-008", 8)))
        assertFalse("忽略课程时不应判为冲突", base.copy(courses = listOf(course)).courseConflict(course, today = today))
        val avoiding = base.copy(versions = base.versions + StudyPlanVersion(
            ExamFocusMode.RECORD, 0, Planner.RULE_VERSION, gson.toJson(ExamFocus(false))))
        assertTrue("避让模式下原碰撞断言仍应成立", avoiding.copy(courses = listOf(course)).courseConflict(course, today = today))
    }

    /** 换两门课的手工重排共用同一模式。 */
    @Test fun manualSwapFollowsTheSameMode() {
        val course = CourseSchedule("swap-c", "高数", today.dayOfWeek.value, 480, 540, 1, 30)
        val a = LearningTask("swap-a", "math-008", today.toString(), "甲", 60, "理解")
        val b = LearningTask("swap-b", "math-009", tomorrow.toString(), "乙", 60, "理解")
        val base = snapshot(ignoreCourses = true, courses = listOf(course),
            tasks = listOf(a, b), nodes = listOf(mathNode("math-008", 8), mathNode("math-009", 9)),
            assignments = listOf(TaskAssignment("swap-aa", a.id, today.toString(), 540, 600),
                TaskAssignment("swap-bb", b.id, tomorrow.toString(), 540, 600)))
        val plan = base.checkSwap(a, b, today)
        assertTrue("忽略课程时不该再被课程挡回：${plan.reason}", plan.ok)
        val avoiding = base.copy(versions = base.versions.filterNot { it.id == ExamFocusMode.RECORD } +
            StudyPlanVersion(ExamFocusMode.RECORD, 0, Planner.RULE_VERSION, gson.toJson(ExamFocus(false))))
        assertTrue("避让模式下原来的课程冲突判定仍应挡住", !avoiding.checkSwap(a, b, today).ok)
    }

    /** 课程数据原样保留、可查看：不删除、不清空、不改原始导入。 */
    @Test fun courseRowsAreNeverRewrittenByTheMode() {
        val courses = listOf(classOn(today, 600, 700), blockOn(today, 660, 720))
        val ignoring = snapshot(ignoreCourses = true, courses = courses)
        val avoiding = snapshot(ignoreCourses = false, courses = courses)
        assertEquals("两种模式下读到的课表逐项相同", avoiding.courses, ignoring.courses)
        assertEquals("忽略课程也不删除任何一条", courses.size, ignoring.courses.size)
        assertEquals("原始导入字段不变", courses, ignoring.courses)
    }
}
