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
    val shifted: Boolean,
    val available: Boolean = true
) {
    val hasContent get() = tasks > 0 || due > 0
    fun message(): String = when {
        !available -> ""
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
    quietEndMinute: Int = 7 * 60,
    /** 2026-11-02（A16）：到点后多久之内仍算"今天这一次的提醒"。后台调度会晚几秒到几十分钟，不能因此跳到明天。 */
    dueGraceMinutes: Int = 30,
    /** 只排严格在下一次之后的提醒；worker 排下一次时用，避免原地打转。 */
    strictlyFuture: Boolean = false
): ReminderPlan {
    val today = now.toLocalDate()
    val hour = preferredHour.coerceIn(0, 23)
    val todayCandidate = LocalDateTime.of(today, LocalTime.of(hour, 0))
    val withinGrace = !todayCandidate.isAfter(now) && !todayCandidate.isBefore(now.minusMinutes(dueGraceMinutes.toLong()))
    val keepToday = if (strictlyFuture) todayCandidate.isAfter(now) else (todayCandidate.isAfter(now) || withinGrace)
    var day = if (keepToday) today else today.plusDays(1)
    var candidate = LocalDateTime.of(day, LocalTime.of(hour, 0))
    var shifted = false
    fun quiet(minute: Int) = minute >= quietStartMinute || minute < quietEndMinute
    if (quiet(candidate.hour * 60 + candidate.minute)) {
        day = if (candidate.hour * 60 + candidate.minute >= quietStartMinute) day.plusDays(1) else day
        candidate = LocalDateTime.of(day, LocalTime.of(quietEndMinute / 60, quietEndMinute % 60))
        shifted = true
    }
    // 课程前后 15 分钟与提醒窗口冲突时，顺延到这门课结束后；最多查 14 个日期。
    // 学校课程可忽略，个人挡期在两种模式下都继续占用。
    val occupied = courses.filter { ExamFocusMode.occupies(this, it) }
    val firstDate = candidate.toLocalDate()
    var available = false
    var personalShift = false
    for (offset in 0 until 14) {
        val date = firstDate.plusDays(offset.toLong())
        var minute = if (offset == 0) candidate.hour * 60 + candidate.minute else quietEndMinute
        for (course in occupied.filter { courseActiveOn(it, date) }.sortedBy { it.startMinute }) {
            if (minute >= course.startMinute - 15 && minute < course.endMinute + 15) {
                minute = course.endMinute + 15
                shifted = true
                personalShift = personalShift || ExamFocusMode.isPersonalBlock(course)
                if (quiet(minute) || minute >= 24 * 60) break
            }
        }
        if (!quiet(minute) && minute < 24 * 60) {
            candidate = LocalDateTime.of(date, LocalTime.of(minute / 60, minute % 60))
            available = true
            break
        }
        // 搜索耗尽时这只是下一次复查时间，不能把它当作已避开占用的提醒。
        candidate = LocalDateTime.of(date.plusDays(1), LocalTime.of(quietEndMinute / 60, quietEndMinute % 60))
    }
    val targetDate = candidate.toLocalDate()
    val dayText = targetDate.toString()
    val tasks = tasks.count {
        it.date == dayText && it.status !in listOf("已完成", "等待复习", "已延期") && shownInCurrentPlan(it)
    }
    val due = reviews.count { it.dueDate <= dayText }
    val reason = when {
        !available -> "未来14天未找到可用提醒时间，暂不发送提醒，将于 ${candidate.toLocalDate()} ${candidate.toLocalTime()} 再检查。"
        personalShift && ExamFocusMode.ignoresCourses(this) -> "避开了个人挡期与静默时段，顺延到 ${candidate.toLocalTime()}。系统后台限制可能让实际送达更晚。"
        personalShift -> "避开了上课、个人挡期与静默时段，顺延到 ${candidate.toLocalTime()}。系统后台限制可能让实际送达更晚。"
        shifted && ExamFocusMode.ignoresCourses(this) -> "避开了静默时段，顺延到 ${candidate.toLocalTime()}。系统后台限制可能让实际送达更晚。"
        shifted -> "避开了上课与静默时段，顺延到 ${candidate.toLocalTime()}。系统后台限制可能让实际送达更晚。"
        else -> "按你设置的时间提醒；系统后台限制可能让实际送达更晚。"
    }
    return ReminderPlan(candidate, reason, tasks, due, shifted, available)
}

/**
 * 2026-11-02（A17）：课表提醒的去重判据。
 *
 * 只有"登记的时刻相同 **且** 登记属于当前这一轮排队"才早退。
 * 之前只比时刻字符串：启动时 REPLACE 取消了已经排好的未来任务，登记却还在；
 * worker 算出同一个时刻就早退，于是未来任务被取消却没有重建 —— 当天的课表提醒静默丢失。
 *
 * @param registeredAt 上一次登记的时刻（分钟精度），null 表示这一轮还没登记过
 * @param registeredToken 登记时所属的排队轮次，null 表示没有有效登记
 * @param currentToken 当前排队轮次；队列被替换或取消时必须换一轮
 */
fun scheduleReminderAlreadyScheduled(
    registeredAt: String?,
    registeredToken: Int?,
    currentToken: Int,
    at: LocalDateTime
): Boolean =
    registeredAt != null &&
        registeredToken != null &&
        registeredAt == at.toString().take(16) &&
        registeredToken == currentToken
