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

/**
 * 2026-11-02（A11/A12）：
 * - [independence] / [strictTimed] 是**可空**的：旧整卷记录里没有这两个字段，
 *   Gson 反序列化会得到 null，不能猜成 true 或 false。null = 未记录。
 * - [actualSeconds] 只写真实计时；没有实际计时就保持 0，不拿计划时长顶替。
 */
data class PaperExamSession(
    val taskId: String,
    val subject: String,
    val source: String,
    val year: Int,
    val totalMinutes: Int,
    val groups: List<PaperExamGroup>,
    val startedAt: Long = System.currentTimeMillis(),
    val status: String = "active",
    val finishedAt: Long = 0,
    /** 独立程度：0=全部独立完成，1=部分借助提示，2=看答案才完成，3=还没有学会。null=未记录。 */
    val independence: Int? = null,
    /** 是否严格限时。null=未记录。 */
    val strictTimed: Boolean? = null,
    /** 真实计时累计秒数；0 表示这次没有实际计时记录。 */
    val actualSeconds: Long = 0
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
        appendLine("独立程度：${independenceText()} · ${timedText()}")
        appendLine(if (actualSeconds > 0) "实际用时 ${actualSeconds / 60} 分钟" else "没有实际计时记录（不按计划时长顶替）")
        append("这是本次整卷的真实记录，不换算成考研预测分。")
    }

    fun independenceText(): String = independence?.let { PAPER_EXAM_INDEPENDENCE_LABELS.getOrNull(it) } ?: "未记录"
    fun timedText(): String = strictTimed?.let { if (it) "严格限时" else "未严格限时" } ?: "未记录"
}

fun StudySnapshot.paperExam(taskId: String): PaperExamSession? = record("paper-exam:$taskId")

/**
 * 2026-11-02（A11）：活动整卷不能只看指针。
 * 指针可能被通用完成流程清掉，但整卷会话本身仍是 active —— 这时不能再开第二份。
 */
fun StudySnapshot.activePaperExamTaskId(): String? {
    val pointed = record<String>("paper-exam-active")?.takeIf { id ->
        tasks.any { it.id == id && it.kind == "整卷" && !it.finished() }
    }
    if (pointed != null) return pointed
    return versions.asReversed()
        .filter { it.id.startsWith("paper-exam:") }
        .mapNotNull { record<PaperExamSession>(it.id) }
        .firstOrNull { it.status == "active" && tasks.any { t -> t.id == it.taskId && t.kind == "整卷" && !t.finished() } }
        ?.taskId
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

/** 整卷独立程度的口径，与任务完成表单一致。 */
val PAPER_EXAM_INDEPENDENCE_LABELS = listOf("全部独立完成", "部分借助提示", "看答案才完成", "还没有学会")

/**
 * 2026-11-02（A12）：改每组满分。
 * 新满分低于已记得分时，该组得分清零 —— 分数不再适配新满分，也不能留下越界分数。
 */
fun paperExamGroupWithMaximum(old: PaperExamGroup, maximum: Int): PaperExamGroup {
    require(maximum in 1..300) { "每组满分要在 1–300 之间" }
    return if (maximum < old.score) old.copy(maximum = maximum, score = 0) else old.copy(maximum = maximum)
}

/**
 * 2026-11-02（A12）：整卷实际用时（秒）。
 * 三个来源都是真实计时：已落库的学习会话、当前还没落盘的那段计时、逐组记录的用时。
 * 取最大值，避免同一段时间被重复累加；三者都是 0 时返回 0 ——
 * 这次没有实际计时，不能拿计划时长顶替。
 */
fun paperExamActualSeconds(savedSeconds: Long, liveSeconds: Long, groupSeconds: Long): Long =
    maxOf(savedSeconds, liveSeconds, groupSeconds)

/**
 * 2026-11-02（A11/A12）：整卷结束的统一结果。
 * 仓库层用它保证「任务状态、会话状态、考试记录」三者一致；
 * 会话已经结束时 [alreadyFinished]=true —— 重复提交是幂等的，不再写第二份考试记录。
 */
data class PaperExamFinish(
    val alreadyFinished: Boolean,
    val groups: List<PaperExamGroup> = emptyList(),
    val score: Float = 0f,
    val maximum: Int = 0,
    val minutes: Int = 0,
    val actualSeconds: Long = 0,
    val independence: Int = 0,
    val strictTimed: Boolean = true,
    val independent: Boolean = true,
    val lostReason: String = ""
)

/**
 * 2026-11-02（A11/A12）：把整卷结束要写的内容一次算清。
 * 每组得分与满分都来自用户如实填写；独立程度与限时状态由用户选择；
 * 实际用时只认真实计时，没有就是 0 分钟。
 */
fun paperExamFinish(
    session: PaperExamSession,
    scores: Map<Int, Int>,
    independence: Int,
    strictTimed: Boolean,
    savedSeconds: Long,
    liveSeconds: Long,
    reason: String
): PaperExamFinish {
    if (session.status != "active") return PaperExamFinish(alreadyFinished = true)
    require(independence in 0..3) { "请如实选择这次的独立程度" }
    val groups = session.groups.mapIndexed { index, group ->
        val score = scores[index] ?: group.score
        require(score in 0..group.maximum) { "题组「${group.name}」的得分超出满分" }
        group.copy(score = score)
    }
    val actualSeconds = paperExamActualSeconds(savedSeconds, liveSeconds, groups.sumOf { it.elapsedSeconds })
    val low = groups.filter { it.score < it.maximum }.joinToString("；") { "${it.name} ${it.score}/${it.maximum}" }
    val timingNote = if (actualSeconds <= 0L) "；本次没有实际计时记录，用时按 0 分钟记，不用计划时长顶替" else ""
    val lost = (reason.ifBlank { if (low.isBlank()) "本次题组均记满分" else "题组失分：$low" }) + timingNote
    return PaperExamFinish(
        alreadyFinished = false,
        groups = groups,
        score = groups.sumOf { it.score }.toFloat(),
        maximum = groups.sumOf { it.maximum },
        minutes = (actualSeconds / 60).toInt(),
        actualSeconds = actualSeconds,
        independence = independence,
        strictTimed = strictTimed,
        independent = independence == 0,
        lostReason = lost
    )
}

fun StudySnapshot.totalSelfScored(): Int = exams.count { it.category in setOf("章节测试", "专题测试", "普通练习") }
