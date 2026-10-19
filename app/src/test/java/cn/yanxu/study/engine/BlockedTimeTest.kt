package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BlockedTimeTest {
    private val today = LocalDate.parse("2026-10-19")
    private val node = SyllabusNode("n1", "math", "", "极限", "", "", "", "", 0, "", "", 1)
    private fun task(id: String, status: String = "未开始") = LearningTask(id, "n1", "2026-10-20", "任务$id", 60, status = status)

    @Test fun `block validation rejects past too long and empty ranges`() {
        assertNotNull(validateBlockedPeriod("2026-10-18", 600, 700, today))
        assertNotNull(validateBlockedPeriod("2026-12-30", 600, 700, today))
        assertNotNull(validateBlockedPeriod("2026-10-20", 700, 700, today))
        assertNotNull(validateBlockedPeriod("2026-10-20", 700, 710, today))
        assertNull(validateBlockedPeriod("2026-10-20", 600, 720, today))
    }

    @Test fun `affected tasks overlap the blocked range and exclude finished`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            tasks = listOf(task("a"), task("b"), task("done", status = "已完成"), task("c")),
            assignments = listOf(
                TaskAssignment("1", "a", "2026-10-20", 540, 600),
                TaskAssignment("2", "b", "2026-10-20", 600, 660),
                TaskAssignment("3", "done", "2026-10-20", 620, 680),
                TaskAssignment("4", "c", "2026-10-21", 620, 680)
            )
        )
        val affected = s.blockAffected("2026-10-20", 600, 700)
        assertEquals(setOf("b"), affected.map { it.id }.toSet())
        assertTrue(s.blockAffected("2026-10-20", 700, 800).isEmpty())
    }

    @Test fun `blocked periods are read back from one-off courses`() {
        val course = CourseSchedule("block:1", "临时有事", 2, 840, 1020, 1, 60, 0, "2026-10-20", "临时挡期 · 去医院")
        val s = StudySnapshot(courses = listOf(course))
        val block = s.blockedPeriods().single()
        assertEquals("2026-10-20", block.date)
        assertTrue(block.label().contains("14:00"))
        assertTrue(block.label().contains("去医院"))
    }
}
