package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate

/**
 * C56：临时有事挡期。用户圈定少量未来时间，先预览受影响任务，再局部挡期并重排；
 * 有事不算学习失败，不改计时、不把减掉的量堆到次日，放不下的内容仍按现有规则内部保留。
 */
data class BlockedPeriod(
    val id: String,
    val date: String,
    val startMinute: Int,
    val endMinute: Int,
    val note: String = ""
) {
    fun label(): String = "$date ${"%02d:%02d".format(startMinute / 60, startMinute % 60)}–${"%02d:%02d".format(endMinute / 60, endMinute % 60)}" +
        if (note.isBlank()) "" else " · $note"
}

fun validateBlockedPeriod(date: String, startMinute: Int, endMinute: Int, today: LocalDate = LocalDate.now()): String? {
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return "日期格式无效"
    if (day < today) return "不能给过去的日期挡期"
    if (day > today.plusDays(31)) return "一次最多处理未来 31 天"
    if (startMinute !in 0..1439 || endMinute !in 1..1440) return "时间请在 00:00–24:00"
    if (startMinute >= endMinute) return "结束时间要晚于开始时间"
    if (endMinute - startMinute < 15) return "挡期至少 15 分钟"
    return null
}

/** 受影响：这一天已经排了时段、尚未完成、且与挡期重叠的任务。 */
fun StudySnapshot.blockAffected(date: String, startMinute: Int, endMinute: Int): List<LearningTask> {
    val ids = assignments.filter { it.date == date && it.startMinute < endMinute && it.endMinute > startMinute }.map { it.taskId }.toSet()
    return tasks.filter { it.id in ids && !it.finished() && it.status != "已延期" }.sortedBy { t ->
        assignments.find { it.taskId == t.id }?.startMinute ?: 1440
    }
}

fun StudySnapshot.blockedPeriods(): List<BlockedPeriod> = courses.filter { it.category.startsWith("临时挡期") }.map {
    BlockedPeriod(it.id, it.exactDate, it.startMinute, it.endMinute, it.category.removePrefix("临时挡期").trim(' ', '·'))
}.sortedBy { it.date + it.startMinute.toString().padStart(4, '0') }
