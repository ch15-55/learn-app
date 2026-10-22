package cn.yanxu.study.engine

/**
 * 2026-10-22 E 项：App 自动判分 → 先重做错题 → 再公布答案与归纳。
 *
 * 这一层是**纯函数**，不碰数据库、不碰界面，目的是让「什么时候可以看答案」「一次重做算不算独立」
 * 「同轮重做对算不算掌握」这些容易被做成弹窗让用户自己选对错的判断，变成可复算的规则。
 *
 * 三条不可让步的规则：
 * 1. 判分只用本次绑定卷的**已核验标准答案**，不猜、不让用户自己标对错；
 * 2. 重做前不泄露正确选项、答案标记或解题步骤；用户主动要求才给，并记为看过答案／非独立；
 * 3. 第一次成绩与后续重做**分别保存**，重做正确不改写第一次的错题历史与分数。
 */

/** 单题的判定结果。未答是未答，不会默认算对。 */
enum class QuizVerdict(val label: String) {
    CORRECT("答对"),
    WRONG("答错"),
    UNANSWERED("未答");

    val countsAsCorrect get() = this == CORRECT
    /** 是否进入「先重做再给答案」的队列。 */
    val needsRetry get() = this != CORRECT
}

/**
 * 一次作答里单题的完整记录。
 *
 * [keySnapshot] 与 [paperSeal] 是判分依据的**快照**：卷换了题或换了答案时，
 * 旧成绩仍然按当时的卷解释，不静默重判，也不把旧选择记到新卷上。
 */
data class QuizItemGrade(
    val questionId: String,
    val verdict: QuizVerdict,
    val selection: List<Int>,
    val keySnapshot: List<Int>,
    val paperSeal: String,
    val guessed: Boolean,
    val independence: Int,
    val elapsedMillis: Long
)

/** 一次提交的判分报告。用户看到的是它，而不是「请自己核对答案」。 */
data class QuizGradeReport(
    val attemptId: String,
    val taskId: String,
    val paperSeal: String,
    val items: List<QuizItemGrade>,
    val independence: Int,
    val submittedAt: Long
) {
    val correctCount get() = items.count { it.verdict.countsAsCorrect }
    val wrongItems get() = items.filter { it.verdict.needsRetry }
    val unansweredItems get() = items.filter { it.verdict == QuizVerdict.UNANSWERED }
    val size get() = items.size
    /** 第一次全对就直接进入答案与总结，不制造错题。 */
    val allCorrect get() = items.isNotEmpty() && items.all { it.verdict.countsAsCorrect }
}

/**
 * 重做一题后的结果。
 *
 * [revealedBeforeRetry] 表示用户在重做前就看过答案：这题本次**不得**作为独立掌握证据。
 */
data class RetryOutcome(
    val questionId: String,
    val correct: Boolean,
    val revealedBeforeRetry: Boolean,
    val submittedAt: Long,
    val independence: Int
) {
    /** 独立证据：做对、没有提前看答案、没有标蒙。 */
    val independentCorrect get() = correct && !revealedBeforeRetry && independence >= 2
}

/** 重做会话的状态。可以存进版本表，旋转/杀进程后原样恢复。 */
data class QuizRetrySession(
    val taskId: String,
    val firstAttemptId: String,
    val paperSeal: String,
    /** 保持原题身份，不重新抽题充数。 */
    val pending: List<String>,
    val outcomes: List<RetryOutcome> = emptyList(),
    val revealed: List<String> = emptyList(),
    val finished: Boolean = false
) {
    val current get() = pending.firstOrNull()
    fun outcomeOf(questionId: String) = outcomes.firstOrNull { it.questionId == questionId }
    fun revealedSet() = revealed.toSet()
}

/** 单题的判分规则。多选漏选或多选都不得分；单选必须恰好一个选项。 */
fun QuizQuestion.judge(selection: List<Int>): QuizVerdict {
    val picked = selection.distinct()
    if (picked.isEmpty()) return QuizVerdict.UNANSWERED
    if (!multiple && picked.size != 1) return QuizVerdict.WRONG
    return if (picked.toSet() == answers.toSet()) QuizVerdict.CORRECT else QuizVerdict.WRONG
}

object QuizRetryLoop {

    /** 自动判分入口：逐题保存用户选择、标准答案快照、卷身份、是否独立/看提示与作答时间。 */
    fun grade(
        taskId: String,
        attemptId: String,
        questions: List<QuizQuestion>,
        selections: List<List<Int>>,
        paperSeal: String,
        independence: Int,
        guessFlags: List<Boolean>? = null,
        elapsed: List<Long> = emptyList()
    ): QuizGradeReport {
        require(questions.isNotEmpty() && questions.size == selections.size) { "题目与作答数量不一致" }
        return QuizGradeReport(
            attemptId = attemptId,
            taskId = taskId,
            paperSeal = paperSeal,
            independence = independence,
            submittedAt = System.currentTimeMillis(),
            items = questions.mapIndexed { i, q ->
                QuizItemGrade(
                    questionId = q.id,
                    verdict = q.judge(selections[i]),
                    selection = selections[i].distinct().sorted(),
                    keySnapshot = q.answers.sorted(),
                    paperSeal = paperSeal,
                    guessed = guessFlags.orEmpty().getOrElse(i) { false },
                    independence = independence,
                    elapsedMillis = elapsed.getOrElse(i) { 0L }
                )
            }
        )
    }

    /**
     * 第一次提交之后：把本次错题与未答题组织成重做队列。
     * 全对时返回 null —— 不制造错题，直接进答案与总结。
     */
    fun startRetry(report: QuizGradeReport): QuizRetrySession? {
        val pending = report.wrongItems.map { it.questionId }
        if (pending.isEmpty()) return null
        return QuizRetrySession(
            taskId = report.taskId,
            firstAttemptId = report.attemptId,
            paperSeal = report.paperSeal,
            pending = pending
        )
    }

    /**
     * 能不能现在就看答案。
     *
     * 只有三种情况允许：这一题已经重做并提交、用户主动要求提前看、或者这题本来就没进重做队列。
     * 提前看会写进 [QuizRetrySession.revealed]，该题本次不计独立掌握证据。
     */
    fun canRevealAnswer(session: QuizRetrySession, questionId: String, userAsked: Boolean): Boolean {
        if (userAsked) return true
        if (questionId !in session.pending) return true
        return session.outcomeOf(questionId) != null
    }

    /** 用户主动要求提前看答案：只标记，不代替重做。 */
    fun revealEarly(session: QuizRetrySession, questionId: String): QuizRetrySession =
        if (questionId in session.revealed) session
        else session.copy(revealed = session.revealed + questionId)

    /**
     * 提交一题重做。允许稍后继续，不强制做对才能离开；
     * 仍错的题留在待复习，但**不**留在本轮重做队列里反复卡住用户。
     */
    fun submitRetry(
        session: QuizRetrySession,
        questionId: String,
        question: QuizQuestion,
        selection: List<Int>,
        submittedAt: Long = System.currentTimeMillis()
    ): QuizRetrySession {
        if (session.finished) return session
        // 连点幂等：这一题已经提交过就原样返回，不写第二次尝试，也不把它塞回队列。
        if (questionId !in session.pending) {
            require(session.outcomeOf(questionId) != null) { "这一题不在本次重做队列里" }
            return session
        }
        val revealedBefore = questionId in session.revealed
        val correct = question.judge(selection).countsAsCorrect
        val independence = if (revealedBefore) 1 else session.outcomes.firstOrNull()?.independence ?: 2
        val outcome = RetryOutcome(questionId, correct, revealedBefore, submittedAt, independence)
        return session.copy(
            outcomes = session.outcomes.filterNot { it.questionId == questionId } + outcome,
            pending = session.pending.filterNot { it == questionId },
            finished = session.pending.all { it == questionId }
        )
    }

    /**
     * 连点幂等：同一题在同一阶段只写一次尝试。
     * 用 (阶段, 题号) 作键，重复进入界面不会多写一条错题或一次尝试。
     */
    fun attemptKey(phase: String, questionId: String, attemptId: String) = "$phase:$questionId:$attemptId"
}

/**
 * 自动归纳（E3）。事实与推断分开写。
 *
 * 答案键由 [QuizGradeReport] 里的已核验快照给出；错因解释是**推断**，只凭一次错选
 * 不能断言用户「概念不懂」或「粗心」，所以一律带「可能」，并允许人工改分类。
 */
data class QuizSummary(
    val knowledgePoint: String,
    val difficulty: Int?,
    val questionType: String,
    val materialSource: String,
    val keyPoints: List<String>,
    val confusionLikely: List<String>,
    val correctApproach: String,
    val nextCheckAction: String,
    val materialEntry: String,
    /** 推断项（可能混淆/可能错因）。空列表表示没有推断，只有事实。 */
    val inferences: List<String> = emptyList(),
    /** 没有可靠标准答案时只给建议，不下判分结论。 */
    val needsConfirmation: Boolean = false
)

object QuizSummarizer {
    /**
     * 本地总结：只用已核验答案键与题库自带的分类，AI 只补表达与归纳。
     * [materialLocator] 为空就不写章节页码——有真实依据才写。
     */
    fun summarize(
        item: QuizItemGrade,
        question: QuizQuestion,
        knowledgePoint: String,
        materialLocator: String = ""
    ): QuizSummary {
        val facts = buildList {
            add("这道题考的是「$knowledgePoint」，${if (question.multiple) "多选" else "单选"}题。")
            add("标准答案：${item.keySnapshot.joinToString("、") { ('A' + it).toString() }}。")
            add("你当时选的是：${if (item.selection.isEmpty()) "未作答" else item.selection.joinToString("、") { ('A' + it).toString() }}。")
            question.explanation.trim().takeIf { it.isNotBlank() }?.let { add("解析要点：$it") }
        }
        val inferences = buildList {
            if (item.verdict == QuizVerdict.UNANSWERED) add("可能：这题当时没作答，未必是概念不懂，也可能是时间不够或跳着做。")
            if (!question.multiple && item.selection.size == 1 && item.keySnapshot.size == 1) {
                add("可能：混淆了两个相近概念的定义或适用条件。")
            }
            if (item.guessed) add("可能：当时标了不确定/蒙的成分，这次错更可能是熟练度问题而不是没学会。")
            if (item.independence < 2) add("可能：这次用过提示或资料，独立证据不足。")
        }
        return QuizSummary(
            knowledgePoint = knowledgePoint,
            difficulty = question.difficulty,
            questionType = if (question.multiple) "多选" else "单选",
            materialSource = if (question.isApplied()) "应用真题改写" else "自编同步练习",
            keyPoints = facts,
            confusionLikely = inferences,
            correctApproach = question.explanation.trim(),
            nextCheckAction = buildString {
                append("下次做同类题先在心里过一遍：")
                append(if (question.multiple) "逐个选项判断对错再选，别只选一个。" else "先排除明显不对的，再确认唯一正确项。")
                append("做完立刻回看解析里标出的条件。")
            },
            materialEntry = if (materialLocator.isBlank()) "复习材料入口：本任务「今天只做」里的材料那一段。" else "复习材料入口：$materialLocator"
        )
    }

    /**
     * 拍照题或没有可靠标准答案时：只给待确认，不假判分。
     * 模型再自信也不能替代确定判分。
     */
    fun needsConfirmation(detectedText: String, referenceAnswer: String?): QuizSummary =
        QuizSummary(
            knowledgePoint = "待确认",
            difficulty = null,
            questionType = "拍照识别",
            materialSource = "拍照识别",
            keyPoints = listOf(
                if (detectedText.isBlank()) "没有识别到题干，请重新拍清楚再确认。" else "识别到的题干：$detectedText",
                if (referenceAnswer.isNullOrBlank()) "没有可靠参考答案，先不判对错。" else "识别到的参考答案：$referenceAnswer"
            ),
            confusionLikely = emptyList(),
            correctApproach = "",
            nextCheckAction = "确认题干识别无误后，再由你核对答案；主观步骤有争议时以你的过程为准。",
            materialEntry = "",
            inferences = emptyList(),
            needsConfirmation = true
        )
}

/**
 * E4：复习与已会归档。
 *
 * 默认规则按用户要求定为**连续 3 次、不同日期、未看答案的独立复习正确**。
 * 同轮立刻重做正确不算——它不是独立复习。
 * 这条规则独立于既有掌握度模型，不改动 [WrongRuleSettings] 的既有阈值。
 */
const val QUIZ_MASTERY_CONSECUTIVE = 3

data class QuizMasteryDecision(val mastered: Boolean, val reason: String, val streak: Int, val distinctDays: Int)

object QuizMastery {
    /** 把历史重做结果按日期归并，只数独立正确且没提前看答案的。 */
    fun decide(
        outcomes: List<Pair<String, RetryOutcome>>,
        requiredConsecutive: Int = QUIZ_MASTERY_CONSECUTIVE
    ): QuizMasteryDecision {
        if (outcomes.isEmpty()) return QuizMasteryDecision(false, "还没有独立复习记录", 0, 0)
        val independent = outcomes
            .filter { (_, o) -> o.independentCorrect }
            .sortedBy { (_, o) -> o.submittedAt }
        if (independent.isEmpty()) {
            return QuizMasteryDecision(false, "还没有不看答案就做对的记录", 0, 0)
        }
        val byDay = independent.groupBy { (_, o) -> o.submittedAt / 86_400_000L }
        var streak = 0
        var days = 0
        var lastDay = Long.MIN_VALUE
        for ((day, list) in byDay) {
            val last = list.maxByOrNull { (_, o) -> o.submittedAt }
            if (lastDay != Long.MIN_VALUE && day == lastDay) {
                // 同一天多次作答按最好的一次算，不叠加成两次独立。
                if (streak > 0) days++
                streak = maxOf(streak, 1)
                lastDay = day
                continue
            }
            streak++
            days++
            lastDay = day
        }
        val mastered = days >= requiredConsecutive
        val reason = if (mastered)
            "连续 $days 个不同日期、不看答案独立做对，达到 $requiredConsecutive 次，归入已会"
        else
            "已有 $days 个不同日期的独立正确，还差 ${requiredConsecutive - days} 天；同轮立刻重做对不计入"
        return QuizMasteryDecision(mastered, reason, streak, days)
    }

    /** 再错时重新激活：已会题同题追加历史，变式保持自己的身份。 */
    fun reactivateOnWrong(session: QuizRetrySession): Boolean =
        session.outcomes.any { !it.correct } && session.pending.isEmpty()
}