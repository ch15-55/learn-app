package cn.yanxu.study.engine

import cn.yanxu.study.data.*

/**
 * C37：纸质整卷计时复盘。复用真实试卷元数据，按题组轻记耗时/结果；
 * 主观题逐组标自评；整卷使用与任务相同的计时会话，不生成备用小测，也不预测考研成绩。
 */
data class PaperExamGroup(
    val name: String,
    val allottedMinutes: Int,
    val score: Int = 0,
    val maximum: Int = 10,
    val selfScored: Boolean = true,
    val elapsedSeconds: Long = 0
)

data class PaperExamSession(
    val taskId: String,
    val subject: String,
    val source: String,
    val year: Int,
    val totalMinutes: Int,
    val groups: List<PaperExamGroup>,
    val startedAt: Long = System.currentTimeMillis(),
    val status: String = "active",
    val finishedAt: Long = 0
) {
    val totalScore get() = groups.sumOf { it.score }
    val totalMaximum get() = groups.sumOf { it.maximum }
    val selfScoredGroups get() = groups.count { it.selfScored }
    fun validate() {
        require(taskId.isNotBlank() && subject.isNotBlank() && source.isNotBlank()) { "整卷信息不完整" }
        require(year in 1900..2100 && totalMinutes in 1..600) { "年份或总时长不合法" }
        require(groups.isNotEmpty() && groups.size <= 8) { "题组数量不合法" }
        groups.forEach {
            require(it.name.isNotBlank() && it.allottedMinutes in 1..600 && it.maximum in 1..300 && it.score in 0..it.maximum) {
                "题组「${it.name}」的时长或分数不合法"
            }
        }
        require(groups.sumOf { it.allottedMinutes } == totalMinutes) { "题组时长之和必须等于整卷总时长" }
    }

    fun summary(): String = buildString {
        appendLine("$subject · $source（$year）")
        appendLine("得分 $totalScore / $totalMaximum · 实际分题组记录；主观题 ${selfScoredGroups}/${groups.size} 组标为自评")
        groups.forEach { g ->
            appendLine("${g.name}：${g.score}/${g.maximum} · 用时 ${g.elapsedSeconds / 60} 分钟 · ${if (g.selfScored) "自评" else "客观"}")
        }
        append("这是本次整卷的真实记录，不换算成考研预测分。")
    }
}

fun StudySnapshot.paperExam(taskId: String): PaperExamSession? = record("paper-exam:$taskId")

fun StudySnapshot.activePaperExamTaskId(): String? = record<String>("paper-exam-active")?.takeIf { id ->
    tasks.any { it.id == id && it.kind == "整卷" && !it.finished() }
}

/** 题组默认按时长均分，允许用户在开始前调整。 */
fun defaultPaperGroups(totalMinutes: Int, count: Int, maxPerGroup: Int = 10): List<PaperExamGroup> {
    val n = count.coerceIn(1, 8)
    val base = totalMinutes / n
    val remainder = totalMinutes - base * n
    return (1..n).map { i ->
        PaperExamGroup("第${i}组", base + if (i <= remainder) 1 else 0, maximum = maxPerGroup)
    }
}

fun StudySnapshot.totalSelfScored(): Int = exams.count { it.category in setOf("章节测试", "专题测试", "普通练习") }
