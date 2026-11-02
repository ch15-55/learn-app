package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * F02：有效耗时校准。
 *
 * 只用真实 LearningSession 的秒数，按“任务-本地日期”合成一次样本；阅读/练习/订正用任务类型区分。
 * 用中位数和四分位范围降低单次异常值影响，样本不足如实说明，不拿一次吃力自动长期加码。
 */
data class TimeSample(val taskId: String, val date: String, val kind: String, val plannedMinutes: Int, val effectiveMinutes: Int)

data class KindCalibration(
    val kind: String,
    val samples: Int,
    val medianMinutes: Int,
    val lowMinutes: Int,
    val highMinutes: Int,
    val removedOutliers: Int,
    val suggestedMinutes: Int
) {
    val confident get() = samples >= 3
}

data class TimeCalibration(
    val kinds: List<KindCalibration>,
    val totalSamples: Int,
    val note: String
) {
    fun forKind(kind: String) = kinds.find { it.kind == kind }
}

fun StudySnapshot.timeSamples(): List<TimeSample> {
    val byDay = sessions.filter { it.seconds > 0 }.groupBy { it.taskId to it.date }
    return byDay.mapNotNull { (key, rows) ->
        val task = tasks.find { it.id == key.first } ?: return@mapNotNull null
        if (task.status == "已延期") return@mapNotNull null
        val minutes = (rows.sumOf { it.seconds } / 60).toInt()
        if (minutes <= 0) return@mapNotNull null
        TimeSample(task.id, key.second, task.kind, task.minutes, minutes)
    }
}

fun calibrate(samples: List<TimeSample>, kind: String): KindCalibration {
    val raw = samples.filter { it.kind == kind }
    // 异常值：超过计划 3 倍且超过 3 小时，或明显低于 1 分钟。只排除，不改写原始会话。
    val kept = raw.filter { it.effectiveMinutes in 1..(maxOf(it.plannedMinutes * 3, 180)) }
    val removed = raw.size - kept.size
    if (kept.isEmpty()) return KindCalibration(kind, 0, 0, 0, 0, removed, 0)
    val values = kept.map { it.effectiveMinutes }.sorted()
    val median = percentile(values, 0.5)
    val low = percentile(values, 0.25)
    val high = percentile(values, 0.75)
    val suggested = (median / 5.0).roundToInt() * 5
    return KindCalibration(kind, kept.size, median, low, high, removed, suggested.coerceIn(5, 180))
}

private fun percentile(sorted: List<Int>, p: Double): Int {
    if (sorted.isEmpty()) return 0
    val index = ((sorted.size - 1) * p).roundToInt().coerceIn(0, sorted.size - 1)
    return sorted[index]
}

fun StudySnapshot.timeCalibration(): TimeCalibration {
    val samples = timeSamples()
    val kinds = samples.map { it.kind }.distinct().sorted().map { calibrate(samples, it) }
    val note = when {
        samples.isEmpty() -> "还没有可校准的真实耗时样本。完成几次专注后会按实际有效时长估计，不按单次吃力加码。"
        samples.size < 3 -> "只有 ${samples.size} 个样本，暂不给出稳定估计；单次时长不会自动变成长期计划。"
        else -> "按中位数估计同类任务，四分位范围 ${kinds.joinToString("；") { "${it.kind} ${it.lowMinutes}–${it.highMinutes} 分钟" }}。异常值只排除在估计之外，原始计时记录不改。"
    }
    return TimeCalibration(kinds, samples.size, note)
}

/** C12 / F02：给某一类任务一个有依据的预计，不直接改每日预算。 */
fun StudySnapshot.estimateMinutes(kind: String, fallback: Int): String {
    val cal = timeCalibration().forKind(kind)
    return when {
        cal == null || cal.samples == 0 -> "还没有这类任务的真实耗时样本，先按 $fallback 分钟。"
        !cal.confident -> "这类任务只有 ${cal.samples} 个样本，先按原计划 $fallback 分钟，不急着改。"
        else -> "这类任务近几次有效中位数 ${cal.medianMinutes} 分钟（${cal.lowMinutes}–${cal.highMinutes} 分钟，${cal.samples} 个样本），可把估计调到 ${cal.suggestedMinutes} 分钟；只影响估计，不自动加码。"
    }
}

/**
 * C12：每周只给一个可选调整。依据来自真实完成、有效时长和困难记录；
 * 数据不足不下结论，不编趋势或目标分差。应用前必须由用户看到预览。
 */
data class WeeklySuggestion(
    val enoughData: Boolean,
    val headline: String,
    val basis: List<String>,
    val preview: String,
    val action: String,
    val suggestedDailyMinutes: Int
)

fun StudySnapshot.weeklySuggestion(today: LocalDate = LocalDate.now()): WeeklySuggestion {
    val from = today.minusDays(6).toString()
    val days = (0..6).map { today.minusDays(it.toLong()).toString() }
    val tasks = tasks.filter { it.date in from..today.toString() && it.status != "已延期" && shownInCurrentPlan(it) }
    val completed = tasks.count { it.finished() }
    val sessions = sessions.filter { it.date in from..today.toString() }
    val attempts = attempts.filter { it.date in from..today.toString() }
    val difficulties = versions.filter { it.id.startsWith("difficulty:") }.mapNotNull { record<DifficultyFeedback>(it.id) }
        .filter { it.date >= from }
    val activeDays = sessions.map { it.date }.distinct().size
    val effMin = sessions.sumOf { it.seconds } / 60
    val planned = tasks.sumOf { it.minutes }
    val hardDays = difficulties.count { it.level in setOf("吃力", "很难", "卡住") }
    val enough = tasks.size >= 3 && (activeDays >= 2 || attempts.size >= 3)
    val basis = mutableListOf<String>()
    basis += "本周已排 ${tasks.size} 项，完成 $completed 项；有效学习 $effMin 分钟，计划 $planned 分钟。"
    // 2026-11-02（A07）：建议只按**独立首测**计算。
    // 原来的过滤条件恒真，等于把重做、自评和完成副本一起平均；
    // 看答案后的高分重做会掩盖独立首测的低分，也会改变"优先补基础"的结论。
    val firstIds = this.attempts.firstObjectiveIds()
    val completionCopies = this.attempts.completionCopyIds()
    val accuracy = attempts.filter { it.id in firstIds && it.independence == 0 && it.id !in completionCopies }
        .map { it.accuracy }
    basis += "练习 ${attempts.size} 次，其中独立首测 ${accuracy.size} 次，平均 ${if (accuracy.isEmpty()) 0 else accuracy.average().toInt()} 分。"
    if (difficulties.isNotEmpty()) basis += "困难自评 ${difficulties.size} 次，其中 $hardDays 次标为吃力/卡住。"
    if (!enough) basis += "有效样本不足（至少需要 3 项安排和 2 天记录），本周不提出趋势性调整。"
    val completionRate = if (tasks.isEmpty()) 0.0 else completed.toDouble() / tasks.size
    val headline: String
    val action: String
    val suggested: Int
    // 每天的安排由当天真实可排空档决定（课表、挡期、正常作息先扣掉），没有"每天加/减几分钟"这回事。
    // 这里只给内容结构上的建议：哪些分支该收窄、哪些该补，不改每日预算数字。
    // 2026-11-02（A37）：可选动作只有**一个真实动作**——按当天真实空档重排未开始的任务。
    // 之前写的"上调 10 分钟""优先排错题"并没有对应实现，确认后却只调用普通重排；
    // 现在文案、预览和确认动作一致，不再承诺做不到的事。
    when {
        !enough -> { headline = "先积累几天记录，再看是否调整"; action = ""; suggested = profile.dailyMinutes }
        completionRate < 0.6 -> {
            headline = "完成率偏低，先收窄当天内容"
            action = "按当天真实空档重排未开始的任务；已完成记录、成绩、小测和真实计时不动"
            suggested = profile.dailyMinutes
        }
        accuracy.isNotEmpty() && accuracy.average() < 65 -> {
            headline = "先补错题和基础，不急着加新内容"
            action = "按当天真实空档重排未开始的任务；本次不改任务时长，也不保证错题或基础一定排在前面"
            suggested = profile.dailyMinutes
        }
        effMin > planned * 1.25 && planned > 0 -> {
            headline = "实际耗时高于估计，先校准预计时长"
            action = "按当天真实空档重排未开始的任务；本次不修改任务时长，耗时差异只作提示"
            suggested = profile.dailyMinutes
        }
        hardDays >= 2 -> {
            headline = "这周偏吃力，先稳住节奏"
            action = "按当天真实空档重排，休息不压缩；本次不改任务时长"
            suggested = profile.dailyMinutes
        }
        else -> {
            headline = "先保持当前节奏，不额外加码"
            action = "按当天真实空档重排未开始的任务；不加量，也不改已完成记录"
            suggested = profile.dailyMinutes
        }
    }
    val preview = if (!enough) "记录不足时不提出调整。" else
        "重排只按当天真实可排空档重新安排未开始的任务；已完成记录、真实计时、成绩与小测作答都不动；放不下的内容只在内部保留，不在前台显示缺口。"
    return WeeklySuggestion(enough, headline, basis, preview, action, suggested)
}

/** 只用于展示“这周哪天学了多久”，不与其他统计混用。 */
fun StudySnapshot.effectiveMinutes(date: String): Int = (sessions.filter { it.date == date }.sumOf { it.seconds } / 60).toInt()

fun StudySnapshot.daysSinceStart(today: LocalDate = LocalDate.now()): Long =
    ChronoUnit.DAYS.between(LocalDate.parse(profile.startDate), today).coerceAtLeast(0)
