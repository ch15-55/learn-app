package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AcademicCalendarTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private val calendar = AcademicCalendar("2026-12-31", "2027-01-10", "2027-02-20", 120, "寒假")
    private val profile = UserProfile(startDate = "2026-09-01", semesterStart = "2026-09-01")
    private fun snapshot() = StudySnapshot(profiles = listOf(profile), versions = listOf(rec("academic-calendar", calendar)))

    @Test fun `holiday range and semester end are date based`() {
        val s = snapshot()
        assertFalse(s.inHoliday(LocalDate.parse("2027-01-09")))
        assertTrue(s.inHoliday(LocalDate.parse("2027-01-10")))
        assertFalse(s.semesterEnded(LocalDate.parse("2026-12-31")))
        assertTrue(s.semesterEnded(LocalDate.parse("2027-01-01")))
    }

    @Test fun `regular course stops after semester end but exact date still applies`() {
        val s = snapshot()
        val regular = CourseSchedule("c1", "数学", 5, 480, 600, firstWeek = 1, lastWeek = 30)
        val exact = CourseSchedule("c2", "补课", 5, 480, 600, exactDate = "2027-01-08")
        assertTrue(s.courseActiveOn(regular, LocalDate.parse("2026-12-25")))
        assertFalse(s.courseActiveOn(regular, LocalDate.parse("2027-01-08")))
        assertTrue(s.courseActiveOn(exact, LocalDate.parse("2027-01-08")))
        assertFalse(s.courseActiveOn(exact, LocalDate.parse("2027-01-09")))
    }

    @Test fun `holiday minutes cap not all-day`() {
        assertEquals(120, holidayAdjustedMinutes(300, true, 120))
        assertEquals(60, holidayAdjustedMinutes(60, true, 120))
        assertEquals(300, holidayAdjustedMinutes(300, false, 120))
        assertEquals(15, holidayAdjustedMinutes(10, true, 120))
    }

    @Test fun `calendar validation rejects reversed ranges and bad caps`() {
        assertNotNull(validateAcademicCalendar("2026-09-01", calendar.copy(semesterEnd = "2026-08-01")))
        assertNotNull(validateAcademicCalendar("2026-09-01", calendar.copy(holidayStart = "2027-02-01", holidayEnd = "2027-01-01")))
        assertNotNull(validateAcademicCalendar("2026-09-01", calendar.copy(holidayMinutes = 10)))
        assertNull(validateAcademicCalendar("2026-09-01", calendar))
    }
}
