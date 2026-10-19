package cn.yanxu.study.engine

/**
 * C32：英语阅读错项证据对照。只复用现有自编语境的原文与选项，作答后才显示；
 * 证据不足明确标注，不要求用户手工挑句，也不在作答前泄露答案。
 */
data class ReadingEvidence(
    val support: String,
    val optionNotes: Map<Int, String>,
    val insufficient: Boolean = false
)

/** 用户对某条证据的本地纠正；只改展示，不改题库原文。 */
data class ReadingEvidenceCorrection(
    val questionId: String,
    val note: String,
    val at: Long = System.currentTimeMillis()
)

object ReadingEvidenceBank {
    private val library = "A college library extended its opening hours"
    private val researchers = "Researchers gave two groups the same vocabulary list"

    fun forQuestion(q: QuizQuestion): ReadingEvidence? {
        val passage = when {
            q.prompt.contains(library) -> "library"
            q.prompt.contains(researchers) -> "research"
            else -> return null
        }
        val index = q.id.substringAfterLast(':').toIntOrNull() ?: return null
        return if (q.id.contains(":context:")) context(passage, index) else reading(passage, index)
    }

    private fun e(support: String, vararg notes: Pair<Int, String>) =
        ReadingEvidence(support, notes.toMap())

    private fun reading(passage: String, i: Int): ReadingEvidence? = when (passage to i) {
        "library" to 1 -> e(
            "Interviews suggested that many students had moved their usual afternoon study sessions to the evening.",
            0 to "与原文的时段转移一致。",
            1 to "原文没有“只招新生”的信息。",
            2 to "“every student twice as long”是过度概括。",
            3 to "原文说学生把下午时段移走，不是取消下午开放。"
        )
        "library" to 2 -> e(
            "Total daily visits barely changed; the librarian warned that late-night visits alone could not show whether more students were studying.",
            0 to "晚间增加但全天几乎不变，支持“晚间多不等于全天多”。",
            1 to "原文没有说新时段对任何人无价值。",
            2 to "“all students”是过度概括。",
            3 to "与“barely changed”直接矛盾。"
        )
        "library" to 3 -> e(
            "The librarian warned that late-night visits alone could not show whether more students were studying.",
            0 to "warned 表明她对数字能证明什么持谨慎态度。",
            1 to "certain 与 warned 相反。",
            2 to "hostile 没有依据，她只是提醒证据边界。",
            3 to "uninterested 与她主动警告矛盾。"
        )
        "library" to 4 -> e(
            "The library extended its opening hours. Total daily visits barely changed.",
            0 to "原文直接陈述。",
            1 to "原文直接陈述。",
            2 to "原文说 barely changed，不是 doubled。",
            3 to "原文没有说取消访谈。"
        )
        "library" to 5 -> e(
            "Visits after nine doubled, but total daily visits barely changed; interviews suggested students moved existing sessions.",
            0 to "比较全天与晚间总量才能判断是否只是时段转移。",
            1 to "检查学生是否把原有学习时段搬到了晚上。",
            2 to "把每次访问都当不同人，无法解释全天总量不变。",
            3 to "访问量不能直接推出考试成绩。"
        )
        "research" to 1 -> e(
            "One group read each word five times in a single session. The other recalled the words without looking, then returned to them on three later days.",
            0 to "两组差别是练习方式与时间分布。",
            1 to "原文明确两组拿到同一词表。",
            2 to "最终测试语言未提。",
            3 to "两组都在一周后测试，差异不是周数。"
        )
        "research" to 2 -> e(
            "The second group remembered more. The small experiment did not prove that rereading was useless; it suggested a benefit from spaced retrieval under these conditions.",
            0 to "与原文的有限结论一致。",
            1 to "原文明确否认“重读永远无用”。",
            2 to "“all memory problems solved”是过度概括。",
            3 to "两组词表相同，不存在第二组更简单。"
        )
        "research" to 3 -> e(
            "The researchers stressed that the small experiment did not prove that rereading was useless; it suggested a benefit ... under these conditions.",
            0 to "stressed 引出对结论范围的限制。",
            1 to "不是完全否定已报告的结果。",
            2 to "原文与词典广告无关。",
            3 to "恰好相反，原文限制“适用于所有人”的推断。"
        )
        "research" to 4 -> e(
            "Both groups received the same vocabulary list. The second group returned to the words on later days.",
            0 to "原文直接陈述。",
            1 to "原文直接陈述。",
            2 to "把两组做法说反了。",
            3 to "一周后确实做了记忆测试。"
        )
        "research" to 5 -> e(
            "The small experiment ... under these conditions; it did not prove rereading was useless.",
            0 to "需要问结果能否推广到更大样本。",
            1 to "要区分主动提取与重复阅读。",
            2 to "把一项小实验当普遍规律，正是原文反对的。",
            3 to "忽略练习条件会误读结论。"
        )
        "library" to -1, "research" to -1 -> null
        else -> null
    }

    private fun context(passage: String, i: Int): ReadingEvidence? = when (passage to i) {
        "library" to 1 -> e(
            "The library extended its opening hours during the exam week.",
            0 to "opening hours 指开放时间，extended 是延长。",
            1 to "taller 指建筑更高，不是开放更久。",
            2 to "原文没有减少座位。",
            3 to "原文没有取消考试周。"
        )
        "library" to 2 -> e(
            "Total daily visits barely changed.",
            0 to "barely 表示几乎不，changed 变化很小。",
            1 to "doubled 与 barely changed 相反。",
            2 to "nobody 过于绝对。",
            3 to "原文没有说每次访问更久。"
        )
        "library" to 3 -> e(
            "Therefore, the librarian warned that late-night visits alone could not show whether more students were studying.",
            0 to "therefore 引出基于前文证据的结论。",
            1 to "不是无关例子。",
            2 to "不是某个人名。",
            3 to "不是与前面事实相反。"
        )
        "library" to 4 -> e(
            "usual afternoon study sessions; total daily visits barely changed.",
            0 to "usual sessions 是平常的学习时段。",
            1 to "barely changed 是几乎没变。",
            2 to "interviews 不是考试成绩。",
            3 to "doubled 是翻倍，不是减半。"
        )
        "library" to 5 -> e(
            "Students moved their usual afternoon study sessions to the evening; the library extended its opening hours.",
            0 to "原文明确提到时段转移。",
            1 to "原文明确提到开放时间延长。",
            2 to "与全天几乎不变矛盾。",
            3 to "原文没有说所有学生停止学习。"
        )
        "research" to 1 -> e(
            "The other recalled the words without looking.",
            0 to "recall 是不看材料主动回忆。",
            1 to "读五遍是另一组的做法。",
            2 to "原文没有抄进笔记本。",
            3 to "原文没有翻译成另一种语言。"
        )
        "research" to 2 -> e(
            "The other ... returned to them on three later days.",
            0 to "later days 指分散在不同日期继续练习。",
            1 to "不是一次连续三小时。",
            2 to "与一周后记得更多矛盾。",
            3 to "原文没有换词表。"
        )
        "research" to 3 -> e(
            "The researchers stressed that the small experiment did not prove that rereading was useless; it suggested a benefit ... under these conditions.",
            0 to "stressed 引出对结论范围的限制。",
            1 to "与“没有数据”相反。",
            2 to "与词典广告无关。",
            3 to "不是宣称适用于所有人。"
        )
        "research" to 4 -> e(
            "The second group remembered more. The small experiment did not prove that rereading was useless.",
            0 to "原文支持特定条件下的收益。",
            1 to "原文明确否认“重读永远无用”。",
            2 to "never 过于绝对。",
            3 to "原文没有说所有学习者同等提高。"
        )
        "research" to 5 -> e(
            "The small experiment ... under these conditions.",
            0 to "样本与任务类型会影响结论范围。",
            1 to "练习是间隔还是集中会影响结论。",
            2 to "研究者学校排名与结论无关。",
            3 to "词典页数与结论无关。"
        )
        else -> null
    }
}
