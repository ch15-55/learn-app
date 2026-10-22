package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

/**
 * 2026-10-22 E 项：自动判分 → 先重做错题 → 再公布答案 → 自动归纳 → 已会归档。
 *
 * 这些是**纯函数**用例，跑在 JVM 上，不需要设备。设备链路由日常线与中心后续补，
 * 本文件不替代设备验收，也不把「这里全绿」说成端到端通过。
 */
class QuizRetryLoopTest {

    private fun q(id: String, multiple: Boolean = false, difficulty: Int = 2) = QuizQuestion(
        id = id,
        prompt = "题干 $id",
        options = listOf("A 项", "B 项", "C 项", "D 项"),
        answers = if (multiple) listOf(0, 2) else listOf(1),
        explanation = "因为条件 $id 成立。",
        applied = false,
        coversCurrent = true,
        difficulty = difficulty
    )

    private fun paper() = listOf(q("q1"), q("q2"), q("q3", multiple = true), q("q4"), q("q5"))

    // ---------- E1 判分 ----------

    @Test
    fun singleAndMultipleAndUnansweredAreGraded() {
        val questions = paper()
        val report = QuizRetryLoop.grade(
            taskId = "t1", attemptId = "a1", questions = questions,
            selections = listOf(listOf(1), listOf(0), listOf(0, 2), listOf(1), emptyList()),
            paperSeal = "seal-1", independence = 3
        )
        assertEquals("答对 3 题：q2 错、q5 未答", 3, report.correctCount)
        assertEquals(QuizVerdict.CORRECT, report.items[0].verdict)
        assertEquals(QuizVerdict.WRONG, report.items[1].verdict)
        assertEquals(QuizVerdict.CORRECT, report.items[2].verdict)
        // 未答是未答，不能默认做对
        assertEquals(QuizVerdict.UNANSWERED, report.items[4].verdict)
        assertEquals("未答题不算答对", 3, report.correctCount)
        // 逐题保存用户选择、标准答案快照与卷身份
        assertEquals(listOf(1), report.items[0].keySnapshot)
        assertEquals("seal-1", report.items[0].paperSeal)
        assertEquals(listOf(1), report.items[3].selection)
    }

    @Test
    fun multiSelectMissingOrExtraIsWrong() {
        val multi = q("m1", multiple = true)
        assertEquals(QuizVerdict.WRONG, multi.judge(listOf(0)))          // 漏选
        assertEquals(QuizVerdict.WRONG, multi.judge(listOf(0, 1, 2)))  // 多选
        assertEquals(QuizVerdict.WRONG, multi.judge(listOf(0, 1)))
        assertEquals(QuizVerdict.CORRECT, multi.judge(listOf(2, 0)))    // 顺序无关
    }

    @Test
    fun singleSelectWithTwoChoicesIsWrong() {
        assertEquals(QuizVerdict.WRONG, q("s1").judge(listOf(0, 1)))
    }

    @Test
    fun allCorrectFirstTryDoesNotManufactureWrongItems() {
        val questions = paper()
        val report = QuizRetryLoop.grade(
            "t1", "a1", questions, questions.map { it.answers }, "seal-1", 3
        )
        assertTrue(report.allCorrect)
        assertTrue("第一次全对不该制造重做队列", QuizRetryLoop.startRetry(report) == null)
    }

    // ---------- E2 先重做再公布答案 ----------

    @Test
    fun wrongQuestionsBecomeRetryQueueKeepingOriginalIdentity() {
        val questions = paper()
        val report = QuizRetryLoop.grade(
            "t1", "a1", questions, listOf(listOf(1), listOf(0), listOf(0, 2), listOf(1), emptyList()), "seal-1", 3
        )
        val session = QuizRetryLoop.startRetry(report)!!
        assertEquals("重做队列就是本次错题与未答题，不重新抽题", listOf("q2", "q5"), session.pending)
        // 重做前不能看答案
        assertFalse("重做前不得公布答案", QuizRetryLoop.canRevealAnswer(session, "q2", userAsked = false))
        assertFalse("未答题同样不得提前公布", QuizRetryLoop.canRevealAnswer(session, "q5", userAsked = false))
        // 本来就答对的题不受限制
        assertTrue(QuizRetryLoop.canRevealAnswer(session, "q1", userAsked = false))
    }

    @Test
    fun answerAppearsOnlyAfterRetrySubmitted() {
        val questions = paper()
        val report = QuizRetryLoop.grade(
            "t1", "a1", questions, listOf(listOf(1), listOf(0), listOf(0, 2), listOf(1), emptyList()), "seal-1", 3
        )
        var session = QuizRetryLoop.startRetry(report)!!
        assertFalse(QuizRetryLoop.canRevealAnswer(session, "q2", userAsked = false))
        session = QuizRetryLoop.submitRetry(session, "q2", questions[1], listOf(1))
        assertTrue("重做提交后才能公布答案", QuizRetryLoop.canRevealAnswer(session, "q2", userAsked = false))
        assertTrue(session.outcomeOf("q2")!!.correct)
        assertEquals("本次错题历史不被改写", 3, report.correctCount)
        assertEquals(listOf("q5"), session.pending)
    }

    @Test
    fun earlyAnswerRequestMarksNonIndependent() {
        val questions = paper()
        val report = QuizRetryLoop.grade(
            "t1", "a1", questions, listOf(listOf(1), listOf(0), listOf(0, 2), listOf(1), emptyList()), "seal-1", 3
        )
        var session = QuizRetryLoop.startRetry(report)!!
        session = QuizRetryLoop.revealEarly(session, "q2")
        assertTrue("用户主动要求可以看答案", QuizRetryLoop.canRevealAnswer(session, "q2", userAsked = true))
        session = QuizRetryLoop.submitRetry(session, "q2", questions[1], listOf(1))
        val outcome = session.outcomeOf("q2")!!
        assertTrue("看过答案后即使做对也不算独立证据", outcome.correct)
        assertFalse(outcome.independentCorrect)
    }

    @Test
    fun retryStillWrongIsKeptForReviewButNotLooping() {
        val questions = paper()
        val report = QuizRetryLoop.grade(
            "t1", "a1", questions, listOf(listOf(1), listOf(0), listOf(0, 2), listOf(1), emptyList()), "seal-1", 3
        )
        var session = QuizRetryLoop.startRetry(report)!!
        session = QuizRetryLoop.submitRetry(session, "q2", questions[1], listOf(3))
        assertFalse(session.outcomeOf("q2")!!.correct)
        assertTrue("重做仍错也要给出答案", QuizRetryLoop.canRevealAnswer(session, "q2", userAsked = false))
        assertEquals("不强制重做对才离开", listOf("q5"), session.pending)
        assertFalse(session.finished)
    }

    @Test
    fun leavingAndReenteringWritesOnlyOneAttempt() {
        val questions = paper()
        val report = QuizRetryLoop.grade(
            "t1", "a1", questions, listOf(listOf(1), listOf(0), listOf(0, 2), listOf(1), emptyList()), "seal-1", 3
        )
        val session = QuizRetryLoop.startRetry(report)!!
        val once = QuizRetryLoop.submitRetry(session, "q2", questions[1], listOf(1))
        val again = QuizRetryLoop.submitRetry(once, "q2", questions[1], listOf(1))
        assertEquals("连点只写一次尝试", 1, again.outcomes.count { it.questionId == "q2" })
        assertEquals(once.outcomes, again.outcomes)
        assertEquals(once.pending, again.pending)
    }

    // ---------- E3 归纳 ----------

    @Test
    fun summarySeparatesFactsFromInferences() {
        val questions = paper()
        val report = QuizRetryLoop.grade(
            "t1", "a1", questions, listOf(listOf(1), listOf(0), listOf(0, 2), listOf(1), emptyList()), "seal-1", 2,
            guessFlags = listOf(false, true, false, false, false)
        )
        val wrong = report.items[1]
        val summary = QuizSummarizer.summarize(wrong, questions[1], "极限与连续")
        assertTrue(summary.keyPoints.all { it.isNotBlank() })
        assertTrue("推断必须标可能：${summary.confusionLikely}", summary.confusionLikely.all { it.startsWith("可能：") })
        assertTrue("标了蒙的成分要有对应推断", summary.confusionLikely.any { it.contains("熟练度") })
        assertEquals("多选/单选类型写对", "单选", summary.questionType)
        assertTrue("没有真实材料依据时不写页码", !summary.materialEntry.contains("P"))
    }

    @Test
    fun unansweredIsNotDiagnosedAsNotUnderstanding() {
        val questions = paper()
        val report = QuizRetryLoop.grade(
            "t1", "a1", questions, listOf(listOf(1), listOf(0), listOf(0, 2), listOf(1), emptyList()), "seal-1", 3
        )
        val summary = QuizSummarizer.summarize(report.items[4], questions[4], "阅读理解")
        assertTrue(summary.confusionLikely.any { it.contains("未必是概念不懂") })
    }

    @Test
    fun photoWithoutReliableAnswerIsNeverGraded() {
        val summary = QuizSummarizer.needsConfirmation("识别到的题干", referenceAnswer = null)
        assertTrue(summary.needsConfirmation)
        assertTrue(summary.keyPoints.any { it.contains("没有可靠参考答案") })
        assertEquals("待确认", summary.knowledgePoint)
    }

    // ---------- E4 已会归档 ----------

    private fun day(base: Int) = base * 86_400_000L

    @Test
    fun sameRoundRetryDoesNotCountAsMastery() {
        val session = QuizRetrySession(
            taskId = "t1", firstAttemptId = "a1", paperSeal = "s",
            pending = emptyList(),
            outcomes = listOf(RetryOutcome("q2", true, false, day(1), 3))
        )
        val decision = QuizMastery.decide(listOf("q2" to session.outcomes[0]))
        assertFalse("同轮立即重做正确不等于稳定掌握", decision.mastered)
        assertEquals(1, decision.distinctDays)
    }

    @Test
    fun consecutiveIndependentCorrectOnDistinctDaysArchives() {
        val outcomes = (1..3).map { i -> "q2" to RetryOutcome("q2", true, false, day(i), 3) }
        val decision = QuizMastery.decide(outcomes)
        assertTrue("连续 3 个不同日期独立正确应归入已会：${decision.reason}", decision.mastered)
        assertEquals(3, decision.distinctDays)
    }

    @Test
    fun wrongAgainReactivatesAndBlocksArchiving() {
        val outcomes = listOf(
            "q2" to RetryOutcome("q2", true, false, day(1), 3),
            "q2" to RetryOutcome("q2", true, false, day(2), 3),
            "q2" to RetryOutcome("q2", false, false, day(3), 3)
        )
        val decision = QuizMastery.decide(outcomes)
        assertFalse(decision.mastered)
        assertEquals(2, decision.distinctDays)
    }

    @Test
    fun peekingAtAnswerNeverCountsTowardMastery() {
        val outcomes = (1..5).map { i -> "q2" to RetryOutcome("q2", true, i % 2 == 0, day(i), 1) }
        val decision = QuizMastery.decide(outcomes)
        assertFalse("看过答案的做对不计独立掌握", decision.mastered)
    }
}