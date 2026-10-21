package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * C28：课表感知提醒。只决定“下一次大致什么时候提醒”，避开真实课程和静默时段；
 * 不承诺系统准时送达，也不展示未排进当前计划的内容。
 */
data class ReminderPlan(
    val at: LocalDateTime,
    val reason: String,
    val tasks: Int,
    val due: Int,
    val shifted: Boolean
) {
    val hasContent get() = tasks > 0 || due > 0
    fun message(): String = when {
        tasks > 0 && due > 0 -> "今天有 $tasks 项学习安排、$due 个知识点待复习，按自己的节奏开始。"
        tasks > 0 -> "今天有 $tasks 项学习安排，按自己的节奏开始。"
        due > 0 -> "有 $due 个知识点到期复习，花几分钟回看就够。"
        else -> ""
    }
}

fun StudySnapshot.planReminder(
    now: LocalDateTime,
    preferredHour: Int,
    quietStartMinute: Int = 22 * 60 + 30,
    quietEndMinute: Int = 7 * 60
): ReminderPlan {
    val today = now.toLocalDate()
    var day = today
    var candidate = LocalDateTime.of(day, LocalTime.of(preferredHour.coerceIn(0, 23), 0))
    if (!candidate.isAfter(now)) {
        day = day.plusDays(1)
        candidate = LocalDateTime.of(day, LocalTime.of(preferredHour.coerceIn(0, 23), 0))
    }
    var shifted = false
    fun quiet(minute: Int) = minute >= quietStartMinute || minute < quietEndMinute
    if (quiet(candidate.hour * 60 + candidate.minute)) {
        day = if (candidate.hour * 60 + candidate.minute >= quietStartMinute) day.plusDays(1) else day
        candidate = LocalDateTime.of(day, LocalTime.of(quietEndMinute / 60, quietEndMinute % 60))
        shifted = true
    }
    // 课程前后 15 分钟与提醒窗口冲突时，顺延到这门课结束后；最多看 14 天。
    // 第零节：按「每天没有课」的口径，提醒不再被课程顶开；静默时段和真实任务占用照旧。
    repeat(if (ExamFocusMode.ignoresCourses(this)) 0 else 14) {
        val date = candidate.toLocalDate()
        val minute = candidate.hour * 60 + candidate.minute
        val courses = courses.filter { courseActiveOn(it, date) }
        val blocker = courses.firstOrNull { minute >= it.startMinute - 15 && minute < it.endMinute + 15 }
        if (blocker == null) return@repeat
        shifted = true
        val after = blocker.endMinute + 15
        candidate = if (quiet(after) || after >= 24 * 60) {
            LocalDateTime.of(date.plusDays(1), LocalTime.of(quietEndMinute / 60, quietEndMinute % 60))
        } else LocalDateTime.of(date, LocalTime.of(after / 60, after % 60))
    }
    val targetDate = candidate.toLocalDate()
    val dayText = targetDate.toString()
    val tasks = tasks.count {
        it.date == dayText && it.status !in listOf("已完成", "等待复习", "已延期") && shownInCurrentPlan(it)
    }
    val due = reviews.count { it.dueDate <= dayText }
    val reason = when {
        shifted && ExamFocusMode.ignoresCourses(this) -> "避开了静默时段，顺延到 ${candidate.toLocalTime()}。系统后台限制可能让实际送达更晚。"
        shifted -> "避开了上课与静默时段，顺延到 ${candidate.toLocalTime()}。系统后台限制可能让实际送达更晚。"
        else -> "按你设置的时间提醒；系统后台限制可能让实际送达更晚。"
    }
    return ReminderPlan(candidate, reason, tasks, due, shifted)
}
