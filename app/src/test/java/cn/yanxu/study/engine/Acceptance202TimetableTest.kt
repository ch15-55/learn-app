package cn.yanxu.study.engine

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/** 独立验收 R06/R07/R08 的原始断言，保留为回归探针。 */
class Acceptance202TimetableTest {
    private val semester = LocalDate.of(2026, 10, 19)
    private fun calendar(start: String, end: String, extra: String = "") = """
        BEGIN:VCALENDAR
        VERSION:2.0
        BEGIN:VEVENT
        UID:audit202
        SUMMARY:Audit course
        DTSTART:$start
        DTEND:$end
        $extra
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()

    @Test fun utcCalendarIsConvertedOrExplicitlyRejected() {
        val parsed = TimetableParser.parse(calendar("20261019T003000Z", "20261019T020000Z"), semester)
        assertTrue("UTC must not silently become local 00:30; convert to Asia/Shanghai 08:30 or explicitly reject",
            parsed.courses.isEmpty() && parsed.unsupported.isNotEmpty() || parsed.courses.single().startMinute == 510)
    }

    @Test fun countWithTwoWeekdaysCountsOccurrencesInsteadOfWeeks() {
        val parsed = TimetableParser.parse(calendar("20261019T083000", "20261019T100000", "RRULE:FREQ=WEEKLY;BYDAY=MO,WE;COUNT=4"), semester)
        assertTrue("Four occurrences on Mon/Wed occupy two weeks, not four weeks", parsed.courses.all { it.lastWeek == 2 })
    }

    @Test fun excludedLessonIsNotSilentlyReintroduced() {
        val parsed = TimetableParser.parse(calendar("20261019T083000", "20261019T100000", "RRULE:FREQ=WEEKLY;COUNT=3\nEXDATE:20261026T083000"), semester)
        assertFalse("EXDATE excluded week 2 but parser still schedules its lesson without refusing it", parsed.courses.any { it.dayOfWeek == 1 && it.firstWeek <= 2 && it.lastWeek >= 2 })
    }

    @Test fun crossMidnightCalendarIsNotSilentlyChangedToSameDay() {
        val parsed = TimetableParser.parse(calendar("20261019T080000", "20261020T090000"), semester)
        assertTrue("A 25-hour event must not become a 1-hour class", parsed.courses.isEmpty() && parsed.unsupported.isNotEmpty())
    }

    @Test fun tzidIsAppliedAndUnknownZoneIsRejected() {
        val shanghai = TimetableParser.parse(calendar("20261019T083000", "20261019T100000").replace("DTSTART:", "DTSTART;TZID=Asia/Shanghai:").replace("DTEND:", "DTEND;TZID=Asia/Shanghai:"), semester)
        assertEquals(510, shanghai.courses.single().startMinute)
        val unknown = TimetableParser.parse(calendar("20261019T083000", "20261019T100000").replace("DTSTART:", "DTSTART;TZID=Not/AZone:"), semester)
        assertTrue(unknown.courses.isEmpty())
        assertTrue(unknown.unsupported.isNotEmpty())
    }
}
