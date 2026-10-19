package cn.yanxu.study.engine

import cn.yanxu.study.data.CourseSchedule
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.record
import java.time.LocalDate
import kotlin.math.min

/**
 * C42：学期结束与假期作息。学期结束后旧课程不再占用假期；假期只按用户确认的每日上限，
 * 不默认全天可学；既有进度不重置。
 */
data class AcademicCalendar(
    val semesterEnd: String = "",
    val holidayStart: String = "",
    val holidayEnd: String = "",
    val holidayMinutes: Int = 120,
    val note: String = ""
)

fun StudySnapshot.academicCalendar(): AcademicCalendar? = record<AcademicCalendar>("academic-calendar")

fun StudySnapshot.inHoliday(date: LocalDate): Boolean {
    val c = academicCalendar() ?: return false
    if (c.holidayStart.isBlank() || c.holidayEnd.isBlank()) return false
    val start = runCatching { LocalDate.parse(c.holidayStart) }.getOrNull() ?: return false
    val end = runCatching { LocalDate.parse(c.holidayEnd) }.getOrNull() ?: return false
    return !date.isBefore(start) && !date.isAfter(end)
}

fun StudySnapshot.semesterEnded(date: LocalDate): Boolean {
    val end = academicCalendar()?.semesterEnd?.takeIf { it.isNotBlank() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
    return date.isAfter(end)
}

/** 课程在当天是否仍然占用：学期结束后，非单日课程不再生效。 */
fun StudySnapshot.courseActiveOn(course: CourseSchedule, date: LocalDate): Boolean {
    if (course.exactDate.isNotEmpty()) return course.exactDate == date.toString()
    if (semesterEnded(date)) return false
    return Planner.courseApplies(course, date, LocalDate.parse(profile.semesterStart))
}

fun holidayAdjustedMinutes(base: Int, holiday: Boolean, holidayMinutes: Int): Int =
    if (holiday) min(base, holidayMinutes).coerceAtLeast(15) else base

fun validateAcademicCalendar(semesterStart: String, calendar: AcademicCalendar): String? {
    val start = runCatching { LocalDate.parse(semesterStart) }.getOrNull() ?: return "学期开始日期无效"
    if (calendar.semesterEnd.isNotBlank()) {
        val end = runCatching { LocalDate.parse(calendar.semesterEnd) }.getOrNull() ?: return "学期结束日期格式无效"
        if (!end.isAfter(start)) return "学期结束要晚于学期开始"
    }
    if (calendar.holidayStart.isNotBlank() || calendar.holidayEnd.isNotBlank()) {
        val hs = runCatching { LocalDate.parse(calendar.holidayStart) }.getOrNull() ?: return "假期开始日期格式无效"
        val he = runCatching { LocalDate.parse(calendar.holidayEnd) }.getOrNull() ?: return "假期结束日期格式无效"
        if (he.isBefore(hs)) return "假期结束不能早于开始"
        if (calendar.holidayMinutes !in 30..480) return "假期每日上限请设在 30–480 分钟"
    }
    return null
}
