package cn.yanxu.study.engine

import cn.yanxu.study.data.CourseSchedule
import java.time.LocalDate

/** C42：新学期切换前的预览与旧课程备份；不重置进度，只改学期起点和未来课程占用。 */
data class SemesterSwitchPreview(
    val oldStart: String,
    val newStart: String,
    val regularCourses: Int,
    val exactCourses: Int
)

data class SemesterSwitchBackup(
    val oldStart: String,
    val newStart: String,
    val courses: List<CourseSchedule>,
    val at: Long = System.currentTimeMillis(),
    /** 切换前的学期日历；撤回时一并还原（2026-11-02 A23）。 */
    val calendar: AcademicCalendar? = null
)

/**
 * 2026-11-02（A23）：切换新学期后，旧的学期结束日不能继续限制新学期。
 * 结束日早于新学期开始时它已经作废（否则新学期一开学就被判成"学期已结束"，
 * 普通课程不再占用时间），此时清空；结束日还在新学期之后的保持不动。
 * 更早日期的历史不受影响：学期起点已更新，学期开始前的课程按周次本来就不生效。
 */
fun academicCalendarAfterSwitch(calendar: AcademicCalendar?, newStart: String): AcademicCalendar? {
    val c = calendar ?: return null
    if (c.semesterEnd.isBlank()) return c
    val newStartDate = runCatching { LocalDate.parse(newStart) }.getOrNull() ?: return c
    val endDate = runCatching { LocalDate.parse(c.semesterEnd) }.getOrNull() ?: return c
    if (!endDate.isBefore(newStartDate)) return c
    return c.copy(semesterEnd = "")
}

fun validateSemesterSwitch(oldStart: String, newStart: String, today: LocalDate = LocalDate.now()): String? {
    val old = runCatching { LocalDate.parse(oldStart) }.getOrNull() ?: return "原学期开始日期无效"
    val next = runCatching { LocalDate.parse(newStart) }.getOrNull() ?: return "新学期开始日期格式无效"
    if (next.dayOfWeek.value != 1) return "新学期第1周请填写周一"
    if (!next.isAfter(old)) return "新学期要晚于原学期"
    if (next.isAfter(today.plusYears(2))) return "新学期日期过远"
    return null
}

fun semesterSwitchPreview(courses: List<CourseSchedule>, oldStart: String, newStart: String): SemesterSwitchPreview =
    SemesterSwitchPreview(
        oldStart, newStart,
        regularCourses = courses.count { it.exactDate.isBlank() },
        exactCourses = courses.count { it.exactDate.isNotBlank() }
    )
