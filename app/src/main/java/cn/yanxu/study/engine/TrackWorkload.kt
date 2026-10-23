package cn.yanxu.study.engine

import cn.yanxu.study.data.SyllabusNode
import kotlin.math.ceil

/**
 * 各学习线的**真实工作量模型**（估计值，不是实测时长）。
 *
 * 2026-10-22 排程均衡：现行模型把"一个学习单元"当成等长的一块，于是
 * 「线代整章只当一个小节、高数却按半讲细分」的粒度差被直接写进排程：
 * 剩下的分钟数不是真的，按剩余工作量分配也就无从谈起。
 *
 * 这里只做三件事，都只用**真实数据**：
 * 1. 从知识点自己的练习条目里数出题量（`[SyllabusNode.exercises]` 是教材里写的练习）；
 * 2. 把题量换算成分钟：动笔 + 对答案 + 订正，再加一段理解与例题；
 * 3. 把一个知识点切成若干个**能放进一个学习块**的步。
 *
 * 没有可数练习条目的知识点（教材只写了"独立实现"这类动作）按一轮纸书练习保守估计，
 * 并在 [Plan.estimated] 上标出来：不编造题量，也不假装是实测。
 */
object TrackWorkload {
    /** 理解与例题：通读讲义/教材这一段并过一遍例题。 */
    const val COMPREHEND_MINUTES = 45

    /** 纸书练习：每道题动笔并核对答案。 */
    const val PAPER_PER_ITEM = 8

    /** 订正：错题回看与重做。 */
    const val CORRECT_PER_ITEM = 4

    /** 每道练习的合计分钟（动笔 + 订正）。 */
    const val MINUTES_PER_ITEM = PAPER_PER_ITEM + CORRECT_PER_ITEM

    /** 定制五题小测（含逐项讲解）。 */
    const val QUIZ_MINUTES = 15

    /** 小测订正。 */
    const val QUIZ_CORRECT_MINUTES = 5

    /** 一个学习块承载的内容分钟上限：内容 + 小测与订正不超过一块。 */
    const val SESSION_CONTENT_MINUTES = 60

    /** 单个任务的最长分钟（与 [cn.yanxu.study.data.TaskLimits.MAX] 一致）。 */
    const val MAX_UNIT_MINUTES = 120

    /** 没有可数练习条目时，按一轮纸书练习保守估计。 */
    const val DEFAULT_PRACTICE_MINUTES = 30

    /** 一道练习条目的识别：数字 + 量词（个/道/次/组/段/题/式…）。 */
    private val itemPattern = Regex("(\\d+)\\s*(?:个|道|次|组|段|题|式|张|棵|幅|页)")

    /**
     * 一个知识点的步计划。
     *
     * @param sections 每个小节各有哪些步、每步多少**内容**分钟（不含小测与订正）
     * @param basis 估计依据，可以直接给用户看
     * @param estimated 是否用了保守默认（教材没有可数的练习条目）
     */
    data class Plan(
        val sections: List<List<Int>>,
        val basis: String,
        val estimated: Boolean
    ) {
        val contentMinutes: Int get() = sections.flatten().sum()
        val sessions: Int get() = sections.sumOf { it.size }
    }

    /** 教材练习条目里能数出的题量。数不出就是 0，不猜。 */
    fun exerciseItems(text: String): Int =
        itemPattern.findAll(text).mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }.sum()

    /**
     * 一个小节的纸书练习分钟：动笔加订正，不含理解与例题。
     *
     * 题量按小节均分，余数进位到每节，不编造题号。数不出题量时用一轮保守估计，
     * 并让调用方把这一步标成估计值。
     */
    fun sectionPracticeMinutes(node: SyllabusNode, sectionCount: Int): Int {
        val items = exerciseItems(node.exercises)
        if (items <= 0) return DEFAULT_PRACTICE_MINUTES
        val sections = sectionCount.coerceAtLeast(1)
        val perSection = ceil(items.toDouble() / sections).toInt()
        return perSection * MINUTES_PER_ITEM
    }

    /**
     * 一个学习块的**总**分钟：内容 + 定制五题小测 + 订正。
     *
     * 块长由内容决定，不由当天剩多少时间决定：时间不够就少排一块，
     * 不把同一小段灌成几小时。
     */
    fun blockMinutes(contentMinutes: Int): Int =
        (contentMinutes + QUIZ_MINUTES + QUIZ_CORRECT_MINUTES).coerceIn(1, MAX_UNIT_MINUTES)

    /**
     * 给一个知识点排步计划。
     *
     * @param sections 该知识点在书里的小节列表（真实目录）；没有目录时整个知识点当成一个主题。
     */
    fun planFor(node: SyllabusNode, sections: List<String>?): Plan {
        val items = exerciseItems(node.exercises)
        val practiceTotal = if (items > 0) items * MINUTES_PER_ITEM else DEFAULT_PRACTICE_MINUTES
        val estimated = items <= 0
        val basis = if (estimated)
            "教材这一节没有可数的练习条目，按一轮纸书练习约 $DEFAULT_PRACTICE_MINUTES 分钟估计，加理解与例题 $COMPREHEND_MINUTES 分钟"
        else
            "教材练习条目 $items 项，每项约 $MINUTES_PER_ITEM 分钟（动笔 ${PAPER_PER_ITEM} + 订正 ${CORRECT_PER_ITEM}），加理解与例题 $COMPREHEND_MINUTES 分钟"
        if (sections.isNullOrEmpty()) {
            // 整个知识点就是一个主题：按内容切成若干个能放进一块的步。
            val total = COMPREHEND_MINUTES + practiceTotal
            // 没有可数的练习条目时**不拆**：教材没给出题量，拆开只会把这一节
            // 变成几块没有实质内容的碎片，按一轮保守估计当成一个学习块更诚实。
            if (items <= 0) {
                return Plan(listOf(listOf(total.coerceAtMost(MAX_UNIT_MINUTES))), basis, estimated)
            }
            return Plan(listOf(splitIntoSessions(total)), basis, estimated)
        }
        // 有真实小节目录：每个小节一段理解与例题，练习条目按小节分摊。
        val perSectionItems = if (items > 0) ceil(items.toDouble() / sections.size).toInt() else 0
        val planned = sections.map { label ->
            val practice = if (perSectionItems > 0) perSectionItems * MINUTES_PER_ITEM else DEFAULT_PRACTICE_MINUTES
            // 讲次型的目录（"第N讲"）本身就是讲义 + 配套习题两段，
            // 教材里这一讲的练习条目就是那段习题的题量。
            val isLecture = node.id.startsWith("math-") && label.startsWith("第")
            val content = COMPREHEND_MINUTES + practice
            val twoPart = isLecture || (label.contains("讲解") && label.contains("习题"))
            when {
                // 标签本身写明了"讲解"与"习题"两段（讲次型目录同理）：
                // 那是教材真实结构，不是我们编出来的题量。先读完讲义，再做这一段的习题。
                twoPart -> splitIntoSessions(COMPREHEND_MINUTES) + splitIntoSessions(practice)
                // 没有可数的练习条目时不按题量拆：教材没给出题量，拆开只会把这一节
                // 变成几块没有实质内容的碎片。整节按一轮保守估计当成一个学习块，
                // 块长仍然不超过单任务上限。
                estimated -> listOf(content.coerceAtMost(MAX_UNIT_MINUTES - QUIZ_MINUTES - QUIZ_CORRECT_MINUTES))
                // 其余小节按内容量切成若干步：**内容不能因为块长上限被丢掉**。
                else -> splitIntoSessions(content)
            }
        }
        return Plan(planned, basis, estimated)
    }

    /** 把总内容分钟切成若干块，每块不超过 [SESSION_CONTENT_MINUTES]，最后一块可以短。 */
    fun splitIntoSessions(total: Int): List<Int> {
        if (total <= SESSION_CONTENT_MINUTES) return listOf(total.coerceAtLeast(1))
        val count = ceil(total.toDouble() / SESSION_CONTENT_MINUTES).toInt()
        val base = total / count
        val extra = total - base * count
        return (0 until count).map { base + if (it < extra) 1 else 0 }
    }
}
