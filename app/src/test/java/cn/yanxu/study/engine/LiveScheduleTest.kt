package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class LiveScheduleTest {
    @Test fun missedWeekendCoursesWaitForTheirNextWeekendDayEvenWithoutNodeMetadata() {
        listOf("mcu" to LocalDateTime.of(2026, 10, 24, 22, 30),
            "database" to LocalDateTime.of(2026, 10, 25, 22, 30)).forEach { (id, clock) ->
            val course = WeekendCourses.byId.getValue(id)
            val pending = task("h6:${course.nodeId}#0#0", course.minutes, clock.toLocalDate().toString(), node = course.nodeId)
            val state = snapshot(listOf(pending), listOf(slot(pending, 540)))
            val result = requireNotNull(LiveSchedule.reflow(state, clock))
            assertEquals(clock.toLocalDate().plusDays(7).toString(), result.tasks.single().date)
            assertEquals(pending.customSource, result.tasks.single().customSource)
        }
    }

    private val now = LocalDateTime.of(2026, 10, 20, 19, 0)
    private val today = now.toLocalDate().toString()
    private fun task(id: String, minutes: Int = 30, date: String = today, status: String = "未开始", node: String = id) =
        LearningTask(id, node, date, id, minutes, status = status, customSource = "单元：$node#0\n目标：同一小节")
    private fun slot(t: LearningTask, start: Int, manual: Boolean = false) =
        TaskAssignment(t.id, t.id, t.date, start, start + t.minutes, manual)
    // 2026-10-21 第零节：本文件是**旧的课程避让回归**，显式钉在「避开上课时间」模式下继续验证。
    private fun snapshot(tasks: List<LearningTask>, slots: List<TaskAssignment>, budget: Int = 180) = StudySnapshot(
        profiles = listOf(UserProfile(startDate = today, dailyMinutes = budget, onboarded = true)),
        tasks = tasks, assignments = slots,
        availability = (1..7).flatMap { d -> listOf(StudyAvailability("$d-am", d, 540, 720), StudyAvailability("$d-pm", d, 1140, 1260)) }
    ).pinAvoidCourses()
    private fun applied(s: StudySnapshot, r: LiveScheduleResult): StudySnapshot {
        val updates = r.tasks.associateBy { it.id }
        val changedIds = (r.tasks.map { it.id } + r.unplaced).toSet()
        return s.copy(tasks = s.tasks.map { updates[it.id] ?: it },
            assignments = s.assignments.filterNot { it.taskId in changedIds } + r.assignments,
            versions = s.versions.filterNot { it.id == LiveSchedule.UNPLACED } +
                StudyPlanVersion(LiveSchedule.UNPLACED, 0, 6, Gson().toJson(r.unplaced)))
    }

    @Test fun eveningOpeningMovesMorningTasksToNowWithBreaksAndKeepsContent() {
        val a = task("a").copy(steps = 1, note = "原笔记")
        val b = task("b")
        val s = snapshot(listOf(a, b), listOf(slot(a, 630), slot(b, 665)))
        val r = LiveSchedule.reflow(s, now)!!
        assertEquals(listOf(1140, 1175), r.assignments.map { it.startMinute })
        assertEquals(listOf(a, b), r.tasks)
        assertTrue(r.unplaced.isEmpty())
        assertNull("相同时间再次刷新不能继续移动", LiveSchedule.reflow(applied(s, r), now))
    }

    @Test fun classAndItsBufferAreRespected() {
        val t = task("a")
        val s = snapshot(listOf(t), listOf(slot(t, 630))).copy(courses = listOf(
            CourseSchedule("class", "课", 2, 1140, 1170, exactDate = today)))
        assertEquals(1185, LiveSchedule.reflow(s, now)!!.assignments.single().startMinute)
    }

    @Test fun overflowMovesToNextDayBeforeItsOriginalTasksWithoutLosingTaskIds() {
        val a = task("a", 90)
        val b = task("b", 60)
        val c = task("c", 30, now.toLocalDate().plusDays(1).toString())
        val s = snapshot(listOf(a, b, c), listOf(slot(a, 630), slot(b, 730), slot(c, 540)))
        val r = LiveSchedule.reflow(s, now)!!
        assertEquals(listOf(today, c.date, c.date), r.tasks.map { it.date })
        assertEquals(listOf(1140, 540, 605), r.assignments.map { it.startMinute })
        assertEquals(listOf("a", "b", "c"), r.tasks.map { it.id })
        assertEquals(b.customSource, r.tasks[1].customSource)
    }

    @Test fun completedAndRunningTaskStayPutEvenWhenTheirOriginalSlotsHavePassed() {
        val done = task("done", status = "已完成")
        val running = task("running", status = "学习中")
        val waiting = task("waiting")
        val s = snapshot(listOf(done, running, waiting), listOf(slot(done, 540), slot(running, 600), slot(waiting, 630)))
            .copy(sessions = listOf(LearningSession("session", "running", today, 10 * 60, 0)))
        val r = LiveSchedule.reflow(s, now, "running")!!
        assertEquals(listOf("waiting"), r.tasks.map { it.id })
        assertEquals(1165, r.assignments.single().startMinute)
        val after = applied(s, r)
        assertEquals(slot(running, 600), after.assignments.first { it.taskId == "running" })
        assertEquals(s.sessions, after.sessions)
        assertEquals(done, after.tasks.first { it.id == "done" })
    }

    @Test fun workFinishedBeforeNowDoesNotConsumeTheRestOfTodaysBudget() {
        val done = task("done", 60, status = "已完成")
        val waiting = task("waiting", 30)
        val s = snapshot(listOf(done, waiting), listOf(slot(done, 540), slot(waiting, 630)), budget = 60)
        val r = LiveSchedule.reflow(s, now)!!
        // 新规则：今天 90% 的分母只算"此刻之后"的容量。已经过去（含已完成）的工作
        // 不再重复占用今晚的额度，未完成的那条留在今天排。
        assertEquals(today, r.tasks.single().date)
        assertEquals(1140, r.assignments.single().startMinute)
    }

    @Test fun futureManualSlotIsReservedAndDoesNotMove() {
        val t = task("a", 60)
        val fixed = task("fixed", 60, now.toLocalDate().plusDays(1).toString())
        val s = snapshot(listOf(t, fixed), listOf(slot(t, 630), slot(fixed, 540, manual = true)))
            .copy(availability = listOf(StudyAvailability("wed", 3, 540, 720)))
        val r = LiveSchedule.reflow(s, now)!!
        assertEquals(605, r.assignments.single().startMinute)
        assertEquals(slot(fixed, 540, true), applied(s, r).assignments.first { it.taskId == "fixed" })
    }

    @Test fun restDayIsSkippedAndCurrentSecondIsNotScheduledInThePast() {
        val t = task("a")
        val s = snapshot(listOf(t), listOf(slot(t, 630)))
        assertEquals(1141, LiveSchedule.reflow(s, now.plusSeconds(1))!!.assignments.single().startMinute)
        val rest = s.copy(availability = s.availability + StudyAvailability("rest", 2, 0, 1440, true))
        assertEquals(now.toLocalDate().plusDays(1).toString(), LiveSchedule.reflow(rest, now)!!.tasks.single().date)
    }

    @Test fun validFutureSlotsDoNotTriggerAnUnnecessaryReplan() {
        val t = task("a")
        assertNull(LiveSchedule.reflow(snapshot(listOf(t), listOf(slot(t, 1200))), now))
        assertNull(LiveSchedule.reflow(snapshot(listOf(t), listOf(slot(t, 1140))), now))
    }

    @Test fun outOfCapacityWorkIsHiddenInternallyAndCanBeScheduledWhenCapacityReturns() {
        val t = task("a")
        val s = snapshot(listOf(t), listOf(slot(t, 630))).copy(availability = emptyList())
        val r = LiveSchedule.reflow(s, now)!!
        assertEquals(listOf("a"), r.unplaced)
        val hidden = applied(s, r)
        assertFalse(hidden.shownInCurrentPlan(t))
        assertNull(hidden.resumeCard(today, null))
        assertTrue(hidden.pendingWork().isEmpty())
        assertEquals(0, hidden.planReminder(now.minusHours(1), 19).tasks)
        val restored = hidden.copy(availability = snapshot(emptyList(), emptyList()).availability)
        val retry = LiveSchedule.reflow(restored, now)!!
        assertEquals(1140, retry.assignments.single().startMinute)
        assertTrue(applied(restored, retry).shownInCurrentPlan(t))
    }

    @Test fun movesRespectUniqueDayNodeKindWithoutOverwritingAnotherTask() {
        val a = task("a", 60, node = "same")
        val b = task("b", 60, now.toLocalDate().plusDays(1).toString(), node = "same")
        val s = snapshot(listOf(a, b), listOf(slot(a, 630), slot(b, 540)))
            .copy(availability = listOf(StudyAvailability("wed", 3, 540, 720), StudyAvailability("thu", 4, 540, 720)))
        val r = LiveSchedule.reflow(s, now)!!
        assertEquals(listOf("2026-10-21", "2026-10-22"), r.tasks.map { it.date })
        val rows = s.tasks.associateBy { it.id }.toMutableMap()
        r.tasks.filter { it.date != rows[it.id]!!.date }.sortedByDescending { it.date }.forEach { moved ->
            assertFalse(rows.values.any { it.id != moved.id && Triple(it.date, it.nodeId, it.kind) == Triple(moved.date, moved.nodeId, moved.kind) })
            rows[moved.id] = moved
        }
        assertEquals(2, rows.size)
    }

    @Test fun deadlineOverflowCannotOverwriteOriginalUniqueKeysOrLeakIntoCurrentPlan() {
        val clock = LocalDateTime.of(2027, 3, 30, 19, 0)
        val a = task("a", 60, "2027-03-30", node = "same")
        val b = task("b", 60, "2027-03-31", node = "same")
        val s = snapshot(listOf(a, b), listOf(slot(a, 630), slot(b, 540)))
            .copy(availability = listOf(StudyAvailability("wed", 3, 540, 600)),
                versions = listOf(StudyPlanVersion(FoundationHorizon.RECORD, 0, 6, "{}")))
        val r = LiveSchedule.reflow(s, clock)!!
        assertTrue(r.tasks.isEmpty())
        assertEquals(listOf("a", "b"), r.unplaced)
        val after = applied(s, r)
        assertEquals(s.tasks, after.tasks)
        assertTrue(after.tasks.none { after.shownInCurrentPlan(it) })
    }

    @Test fun quizDraftAndOtherLearningEvidenceAreNotPartOfTheReassignmentWrites() {
        val t = task("a", status = "学习中").copy(steps = 3, note = "笔记")
        val draft = StudyPlanVersion("quiz-draft:a", 1, 6, Gson().toJson(QuizDraft(listOf(1, 0, 2, 0, 0), active = true)))
        val binding = StudyPlanVersion("task-quiz:a", 2, 6, "{\"assessmentId\":\"same-paper\"}")
        val s = snapshot(listOf(t), listOf(slot(t, 630))).copy(versions = listOf(draft, binding))
        val r = LiveSchedule.reflow(s, now)!!
        val after = applied(s, r)
        assertEquals(t, r.tasks.single())
        assertEquals(draft, after.versions.first { it.id == draft.id })
        assertEquals(binding, after.versions.first { it.id == binding.id })
    }

    @Test fun carryingUnfinishedWorkDoesNotChangeTheNextDaysCapacityBasedTarget() {
        val tomorrow = now.toLocalDate().plusDays(1)
        val done = task("done", status = "已完成")
        val moved = task("moved", date = tomorrow.toString())
        val s = snapshot(listOf(done, moved), emptyList()).copy(versions = listOf(
            StudyPlanVersion("confirmed-day:$today", 0, 6, Gson().toJson(ConfirmedDay(today, listOf("done", "moved"))))))
        val program = StudyProgram(startDate = today)
        // 新规则没有"达标就加量"：第二天的目标只由当天的真实可排容量决定（09:00–12:00 与 19:00–21:00 共 300 分钟）。
        assertEquals(270, program.minutes(s, tomorrow, tomorrow))
        val honest = s.copy(versions = s.versions + StudyPlanVersion("live-schedule-moved:$today", 0, 6, "[\"moved\"]"))
        assertEquals(program.minutes(s, tomorrow, tomorrow), program.minutes(honest, tomorrow, tomorrow))
    }
}
