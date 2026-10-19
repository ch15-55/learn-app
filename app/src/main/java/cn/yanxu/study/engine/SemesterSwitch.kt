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
    val at: Long = System.currentTimeMillis()
)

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
