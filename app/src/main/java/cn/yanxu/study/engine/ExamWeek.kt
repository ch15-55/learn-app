package cn.yanxu.study.engine

import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.finished
import cn.yanxu.study.data.record
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * C04：考试/实习周模式。期间调低新学目标，复习、错题和已保留任务不动；
 * 结束后 3 天逐步恢复，不把减掉的新学一次压满。
 */
data class ExamWeekMode(
    val startDate: String,
    val endDate: String,
    val note: String = "",
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun start(): LocalDate = LocalDate.parse(startDate)
    fun end(): LocalDate = LocalDate.parse(endDate)
}

fun validateExamWeek(start: String, end: String, today: LocalDate = LocalDate.now()): String? {
    val s = runCatching { LocalDate.parse(start) }.getOrNull() ?: return "开始日期格式无效"
    val e = runCatching { LocalDate.parse(end) }.getOrNull() ?: return "结束日期格式无效"
    if (e < s) return "结束日期不能早于开始日期"
    if (s < today) return "不能为已经过去的整段时间开启模式"
    if (e < today) return "不能为已经过去的整段时间开启模式"
    if (ChronoUnit.DAYS.between(s, e) > 60) return "一次最多处理 60 天"
    return null
}

fun StudySnapshot.examWeekMode(): ExamWeekMode? =
    record<ExamWeekMode>("exam-week-mode")?.takeIf { it.active }

/** 1.0 = 正常；期间 0.35；结束后第 1/2/3 天 0.6/0.8/1.0。 */
fun StudySnapshot.examFactor(date: LocalDate): Double = examFactorOf(examWeekMode(), date)

/**
 * 2026-11-02（A19）：按**指定模式**计算系数。
 * 预览正在确认的模式时必须用它，不能读快照里已保存的旧模式；
 * 否则首次开启或修改考试周时，预览显示的是旧系数。
 */
fun examFactorOf(mode: ExamWeekMode?, date: LocalDate): Double {
    if (mode == null || !mode.active) return 1.0
    val start = mode.start()
    val end = mode.end()
    return when {
        date < start -> 1.0
        !date.isAfter(end) -> 0.35
        date == end.plusDays(1) -> 0.6
        date == end.plusDays(2) -> 0.8
        else -> 1.0
    }
}

fun examAdjustedMinutes(target: Int, factor: Double, min: Int = 15): Int {
    if (factor >= 1.0) return target
    // 2026-11-02（A18）：用四舍五入而不是截断。0.35 在二进制里是 0.34999999999999997…，
    // 180×0.35 直接 toInt() 会得到 62 而不是 63 —— 减量被浮点误差多扣了一分钟。
    return Math.round(target * factor).toInt().coerceAtLeast(min).coerceAtMost(target)
}

data class ExamDayPreview(val date: String, val factor: Double, val newTasks: Int)

/** 预览整个模式覆盖的日期及恢复期；只统计未完成的新学任务。 */
fun StudySnapshot.examPreview(mode: ExamWeekMode): List<ExamDayPreview> {
    val start = mode.start()
    val end = mode.end().plusDays(3)
    val days = mutableListOf<ExamDayPreview>()
    var day = start
    while (!day.isAfter(end)) {
        // 2026-11-02（A19）：用正在预览的 mode 算系数，不读快照里已保存的旧模式。
        val factor = examFactorOf(mode, day)
        // 2026-10-22：基础有首块与续块两种任务类型，两类都算"未完成的新学任务"。
        val count = tasks.count { it.date == day.toString() && FoundationHorizon.isFoundationRound(it.kind) && !it.finished() }
        days += ExamDayPreview(day.toString(), factor, count)
        day = day.plusDays(1)
    }
    return days
}

fun factorLabel(factor: Double): String = when {
    factor >= 1.0 -> "正常"
    factor >= 0.8 -> "恢复 80%"
    factor >= 0.6 -> "恢复 60%"
    else -> "新学压到 35%"
}
