package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class WidgetTodayTest {
    private val node = SyllabusNode("n1", "math", "", "极限", "第一章", "", "", "", 0, "张宇·高等数学", "", 1)
    private fun task(id: String, date: String = "2026-10-19", status: String = "未开始", minutes: Int = 60) =
        LearningTask(id, "n1", date, "任务$id", minutes, status = status)
    private fun snapshot(tasks: List<LearningTask>, assignments: List<TaskAssignment> = emptyList(), versions: List<StudyPlanVersion> = emptyList()) =
        StudySnapshot(
            profiles = listOf(UserProfile()), subjects = listOf(Subject("math", "数学一", 135)),
            nodes = listOf(node), tasks = tasks, assignments = assignments, versions = versions
        )

    @Test fun `widget chooses the earliest task in the current plan`() {
        val s = snapshot(
            tasks = listOf(task("late"), task("early")),
            assignments = listOf(TaskAssignment("a1", "late", "2026-10-19", 900, 960), TaskAssignment("a2", "early", "2026-10-19", 540, 600))
        )
        val widget = s.widgetToday("2026-10-19", null, privacy = false)
        assertEquals("early", widget.taskId)
        assertTrue(widget.detail.contains("数学一"))
        assertTrue(widget.detail.contains("张宇"))
        assertEquals("进入专注 →", widget.action)
    }

    @Test fun `running timer wins and marks the action`() {
        val s = snapshot(
            tasks = listOf(task("a"), task("b")),
            assignments = listOf(TaskAssignment("a1", "a", "2026-10-19", 540, 600), TaskAssignment("a2", "b", "2026-10-19", 600, 660))
        )
        val widget = s.widgetToday("2026-10-19", "b", privacy = false)
        assertEquals("b", widget.taskId)
        assertTrue(widget.running)
        assertTrue(widget.detail.contains("计时中"))
        assertEquals("回到专注 →", widget.action)
    }

    @Test fun `privacy hides title and material but keeps the entry`() {
        val s = snapshot(tasks = listOf(task("a")))
        val widget = s.widgetToday("2026-10-19", null, privacy = true)
        assertEquals("学习安排", widget.title)
        assertFalse(widget.detail.contains("张宇"))
        assertEquals("a", widget.taskId)
    }

    @Test fun `unplanned tasks are not shown`() {
        val s = snapshot(
            tasks = listOf(task("hidden", date = "2027-06-01")),
            versions = listOf(StudyPlanVersion("task-identity:hidden", 1, 1, Gson().toJson(TaskIdentity("horizon"))))
        )
        val widget = s.widgetToday("2026-10-19", null, privacy = false)
        assertNull(widget.taskId)
        assertEquals("今天没有排上的任务", widget.title)
    }

    @Test fun `empty day does not invent content`() {
        val widget = StudySnapshot().widgetToday("2026-10-19", null, privacy = false)
        assertNull(widget.taskId)
        assertTrue(widget.detail.contains("不放未排进计划"))
    }
}
