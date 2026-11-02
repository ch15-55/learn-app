package cn.yanxu.study.engine

/**
 * 考试周减量的**唯一分类口径**（2026-11-02，A18 续修）。
 *
 * 合同：「期间调低**新学**目标，复习、错题和已保留任务不动」。
 *
 * 修复前，三条排程路径各写了一份"这是不是复习"的判断，都是靠漏项的字符串比较：
 *
 * - 实时顺延只认 `kind == "复习"`，"二轮"、"二轮巩固"这些实际复习类任务仍进减量预算；
 * - 近程生成只把"整支内容都学完了"的支列为受保护，**混合支**（支里还有新学、
 *   同时有到期复习或错题）整支打折，支里的复习被一起压缩；
 * - 全程生成第一次用系数缩了份额，余量二次分配又拿全部剩余分钟重分一遍，
 *   减掉的新学被自己填了回去。
 *
 * 现在三条路径共用这一份分类：先判**任务性质**，再判**这条任务是不是已经在做/被保留**。
 */
object ExamLoadPolicy {
    /**
     * 复习族：复习、回顾、二轮、二轮巩固、巩固。
     *
     * 这一族在考试周**不减量**：合同写的是"复习、错题和已保留任务不动"。
     */
    val REVIEW_KINDS: Set<String> = setOf("复习", "回顾", "二轮", "二轮巩固", "巩固")

    /**
     * 新学族：基础、基础续、理解、例题、练习、补基础。
     *
     * 这一族在考试周按系数缩减。拓展课（周末模板时段）与整卷不在这两类里，
     * 它们是模板时段/测评，不是"新学目标"，按不动处理。
     */
    val NEW_LEARNING_KINDS: Set<String> = setOf("基础", "基础续", "理解", "例题", "练习", "补基础")

    /** 错题类任务的类型（错题重做、错题订正）。 */
    const val WRONG_KIND: String = "错题"

    /** 这条任务类型是不是复习族。 */
    fun isReviewKind(kind: String): Boolean = kind in REVIEW_KINDS || kind == WRONG_KIND

    /** 这条任务类型是不是新学族。 */
    fun isNewLearningKind(kind: String): Boolean = kind in NEW_LEARNING_KINDS
}

/**
 * 一条任务在考试周里算哪一边。
 *
 * - [REDUCIBLE]：新学，按系数缩减。
 * - [PROTECTED]：不动（复习族、错题、已有作答/计时、用户手工建的、用户手动安排的保留时段）。
 */
enum class ExamLoad { REDUCIBLE, PROTECTED }

/**
 * 分类一条任务的考试周口径。
 *
 * @param kind 任务类型。
 * @param hasLearningRecord 已经有作答或计时记录 —— "已有任务"，合同里不动。
 * @param hasOpenWrong 这条任务上还挂着未订正的错题 —— 错题不动。
 * @param manualOrigin 用户自己建的任务 —— 不动。
 * @param reservedSlot 用户手动安排的时段（保留时段）—— 不动。
 */
fun examLoadOf(
    kind: String,
    hasLearningRecord: Boolean = false,
    hasOpenWrong: Boolean = false,
    manualOrigin: Boolean = false,
    reservedSlot: Boolean = false
): ExamLoad = when {
    ExamLoadPolicy.isReviewKind(kind) -> ExamLoad.PROTECTED
    hasOpenWrong -> ExamLoad.PROTECTED
    hasLearningRecord -> ExamLoad.PROTECTED
    manualOrigin -> ExamLoad.PROTECTED
    reservedSlot -> ExamLoad.PROTECTED
    ExamLoadPolicy.isNewLearningKind(kind) -> ExamLoad.REDUCIBLE
    // 分不出来的类型按"不动"处理：宁可少减一点，也不误减用户已经在做的内容。
    else -> ExamLoad.PROTECTED
}
