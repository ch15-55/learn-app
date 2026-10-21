package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ReminderPolicyTest {
    private val semester = "2026-09-07"
    private val profile = UserProfile(semesterStart = semester)
    private val node = SyllabusNode("n1", "math", "", "极限", "", "", "", "", 0, "", "", 1)

    // 2026-10-21 第零节：本文件是**旧的课程避让回归**，显式钉在「避开上课时间」模式下继续验证。
    private fun snapshot(
        courses: List<CourseSchedule> = emptyList(),
        tasks: List<LearningTask> = emptyList(),
        reviews: List<ReviewSchedule> = emptyList(),
        versions: List<StudyPlanVersion> = emptyList()
    ) = StudySnapshot(profiles = listOf(profile), nodes = listOf(node), tasks = tasks, courses = courses, reviews = reviews, versions = versions).pinAvoidCourses()

    @Test fun `reminder moves to next day after preferred time`() {
        val plan = snapshot().planReminder(LocalDateTime.parse("2026-10-19T20:00"), 19)
        assertEquals(LocalDateTime.parse("2026-10-20T19:00"), plan.at)
        assertFalse(plan.hasContent)
    }

    @Test fun `reminder avoids a real course and buffer`() {
        // 2026-10-19 是周一。
        val course = CourseSchedule("c1", "高数", 1, 19 * 60, 20 * 60, 1, 16)
        val plan = snapshot(courses = listOf(course)).planReminder(LocalDateTime.parse("2026-10-19T18:00"), 19)
        assertEquals(LocalDateTime.parse("2026-10-19T20:15"), plan.at)
        assertTrue(plan.shifted)
        assertTrue(plan.reason.contains("上课"))
    }

    @Test fun `quiet hours push to morning`() {
        val plan = snapshot().planReminder(LocalDateTime.parse("2026-10-19T21:00"), 23)
        assertEquals(LocalDateTime.parse("2026-10-20T07:00"), plan.at)
        assertTrue(plan.shifted)
    }

    @Test fun `message only counts current plan tasks and due reviews`() {
        val task = LearningTask("t1", "n1", "2026-10-20", "任务", 60, status = "未开始")
        val hidden = LearningTask("t2", "n1", "2027-06-01", "计划外", 60, status = "未开始")
        val plan = snapshot(
            tasks = listOf(task, hidden),
            reviews = listOf(ReviewSchedule("n1", "2026-10-19")),
            versions = listOf(StudyPlanVersion("task-identity:t2", 1, 1, Gson().toJson(TaskIdentity("horizon"))))
        ).planReminder(LocalDateTime.parse("2026-10-19T20:00"), 19)
        assertEquals(1, plan.tasks)
        assertEquals(1, plan.due)
        assertTrue(plan.message().contains("1 项学习安排"))
        assertTrue(plan.message().contains("1 个知识点"))
        assertFalse(plan.message().contains("计划外"))
    }
}
