package cn.yanxu.study.engine

import cn.yanxu.study.data.CourseSchedule
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SemesterSwitchTest {
    @Test fun `new semester must be a later monday`() {
        val today = LocalDate.parse("2026-10-19")
        assertNull(validateSemesterSwitch("2026-09-07", "2027-02-22", today))
        assertNotNull(validateSemesterSwitch("2026-09-07", "2027-02-23", today))
        assertNotNull(validateSemesterSwitch("2026-09-07", "2026-09-07", today))
        assertNotNull(validateSemesterSwitch("2026-09-07", "2029-01-01", today))
    }

    @Test fun `preview counts regular and one-off courses`() {
        val courses = listOf(
            CourseSchedule("a", "课", 1, 480, 600),
            CourseSchedule("b", "补课", 2, 480, 600, exactDate = "2027-02-23")
        )
        val p = semesterSwitchPreview(courses, "2026-09-07", "2027-02-22")
        assertEquals(1, p.regularCourses)
        assertEquals(1, p.exactCourses)
    }

    @Test fun `backup retains old and new start`() {
        val backup = SemesterSwitchBackup("2026-09-07", "2027-02-22", emptyList())
        assertEquals("2026-09-07", backup.oldStart)
        assertEquals("2027-02-22", backup.newStart)
    }
}
