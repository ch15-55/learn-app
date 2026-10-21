package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TaskSwapTest {
    private val today = LocalDate.parse("2026-10-19")
    private val math = SyllabusNode("m1", "math", "", "极限", "", "", "", "", 0, "", "", 1)
    private val cs = SyllabusNode("c1", "cs", "", "Cache", "", "", "", "", 0, "", "", 2)
    private val profile = UserProfile(dailyMinutes = 180)
    private fun task(id: String, nodeId: String, date: String, minutes: Int = 60, status: String = "未开始") =
        LearningTask(id, nodeId, date, "任务$id", minutes, status = status)
    private fun assign(id: String, taskId: String, date: String, start: Int, end: Int) =
        TaskAssignment(id, taskId, date, start, end)
    // 2026-10-21 第零节：本文件是**旧的课程避让回归**，显式钉在「避开上课时间」模式下继续验证。
    private fun snapshot(tasks: List<LearningTask>, assignments: List<TaskAssignment>, courses: List<CourseSchedule> = emptyList(), sessions: List<LearningSession> = emptyList()) =
        StudySnapshot(
            profiles = listOf(profile), nodes = listOf(math, cs), tasks = tasks,
            assignments = assignments, courses = courses, sessions = sessions
        ).pinAvoidCourses()

    @Test fun `two untouched tasks can swap days and times`() {
        val a = task("a", "m1", "2026-10-19")
        val b = task("b", "c1", "2026-10-20")
        val s = snapshot(listOf(a, b), listOf(assign("aa", "a", "2026-10-19", 480, 540), assign("bb", "b", "2026-10-20", 600, 660)))
        val check = s.checkSwap(a, b, today)
        assertTrue(check.ok)
        assertEquals("2026-10-20", check.plan!!.aDate)
        assertEquals("2026-10-19", check.plan!!.bDate)
        assertEquals(600, check.plan!!.aStart)
        assertEquals(480, check.plan!!.bStart)
        assertTrue(check.plan!!.explanation.contains("保留原 taskId"))
    }

    @Test fun `finished started or worked tasks cannot be swapped`() {
        val a = task("a", "m1", "2026-10-19")
        val done = task("b", "c1", "2026-10-20", status = "已完成")
        val assigns = listOf(assign("aa", "a", "2026-10-19", 480, 540), assign("bb", "b", "2026-10-20", 600, 660))
        assertFalse(snapshot(listOf(a, done), assigns).checkSwap(a, done, today).ok)
        val started = task("c", "c1", "2026-10-20", status = "学习中")
        assertFalse(snapshot(listOf(a, started), listOf(assign("aa", "a", "2026-10-19", 480, 540), assign("cc", "c", "2026-10-20", 600, 660))).checkSwap(a, started, today).ok)
        val worked = task("d", "c1", "2026-10-20")
        val withWork = snapshot(listOf(a, worked), listOf(assign("aa", "a", "2026-10-19", 480, 540), assign("dd", "d", "2026-10-20", 600, 660)), sessions = listOf(LearningSession("s1", "d", "2026-10-20", 60, 0)))
        assertFalse(withWork.checkSwap(a, worked, today).ok)
    }

    @Test fun `course conflict blocks the swap`() {
        val a = task("a", "m1", "2026-10-19")
        val b = task("b", "c1", "2026-10-20")
        val course = CourseSchedule("course", "高数", 1, 480, 540, 1, 16)
        val s = snapshot(listOf(a, b), listOf(assign("aa", "a", "2026-10-19", 480, 540), assign("bb", "b", "2026-10-20", 600, 660)), courses = listOf(course))
        val check = s.checkSwap(a, b, today)
        assertFalse(check.ok)
        assertTrue(check.reason.contains("课程"))
    }

    @Test fun `manual move is protected`() {
        val a = task("a", "m1", "2026-10-19")
        val b = task("b", "c1", "2026-10-20")
        val s = snapshot(listOf(a, b), listOf(assign("aa", "a", "2026-10-19", 480, 540).copy(manuallyMoved = true), assign("bb", "b", "2026-10-20", 600, 660)))
        assertFalse(s.checkSwap(a, b, today).ok)
        assertTrue(s.checkSwap(a, b, today).reason.contains("手动"))
    }
}
