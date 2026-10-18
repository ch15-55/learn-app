package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

/**
 * 题目身份与题库校验的独立测试。
 * stableKey 用来判断"是不是同一道题"：换选项顺序不算新题，改参数才算变式。
 */
class QuizIdentityTest {
    private val q=QuizQuestion("q1","题干：下列哪项成立？",listOf("甲","乙","丙","丁"),listOf(0),"甲正确。")

    @Test fun optionOrderDoesNotChangeQuestionIdentity() {
        val reshuffled=QuizQuestion("q1","题干：下列哪项成立？",listOf("丁","乙","甲","丙"),listOf(2),"甲正确。")
        assertEquals("换顺序仍是同一道题",q.stableKey(),reshuffled.stableKey())
    }

    @Test fun changedWordingOrAnswerContentIsANewVariant() {
        assertNotEquals(q.stableKey(),q.copy(prompt="题干：下列说法正确的是？").stableKey())
        assertNotEquals(q.stableKey(),q.copy(options=listOf("甲","乙","丙","戊")).stableKey())
        assertNotEquals(q.stableKey(),q.copy(answers=listOf(1)).stableKey())
    }

    @Test fun explanationAndIdDoNotAffectIdentity() {
        assertEquals(q.stableKey(),q.copy(id="other",explanation="不同解析").stableKey())
    }

    @Test fun multipleChoiceIsRecognisedByAnswerCount() {
        assertFalse(q.multiple)
        assertTrue(q.copy(answers=listOf(0,2)).multiple)
    }

    @Test fun appliedVariantsAreTaggedByConvention() {
        assertTrue(QuizQuestion("math-008-a1","题",listOf("a","b","c","d"),listOf(0),"解").isApplied())
        assertTrue(QuizQuestion("math-008:applied:1","题",listOf("a","b","c","d"),listOf(0),"解").isApplied())
        assertFalse(QuizQuestion("math-008-q1","题",listOf("a","b","c","d"),listOf(0),"解").isApplied())
    }

    @Test fun validationRejectsDuplicateOptionsAndOutOfRangeAnswers() {
        val duplicate=q.copy(options=listOf("甲","甲","丙","丁"))
        assertTrue(runCatching{duplicate.validate()}.isFailure)
        val outOfRange=q.copy(answers=listOf(4))
        assertTrue(runCatching{outOfRange.validate()}.isFailure)
        val tooFewOptions=q.copy(options=listOf("甲","乙","丙"))
        assertTrue(runCatching{tooFewOptions.validate()}.isFailure)
        q.validate()
    }

    @Test fun bankParsingRejectsWrongFormatOrUnsupportedVersion() {
        assertTrue(runCatching{QuizBank.parse("""{"format":"other","version":2,"nodes":{}}""")}.isFailure)
        assertTrue(runCatching{QuizBank.parse("""{"format":"yanxu-quiz-bank","version":99,"nodes":{}}""")}.isFailure)
    }

    @Test fun bankValidationRequiresAtLeastThreeSingleAndTwoMultiplePerNode() {
        fun node(vararg overrides:QuizQuestion)=listOf(
            QuizQuestion("n-q1","p",listOf("a","b","c","d"),listOf(0),"e"),
            QuizQuestion("n-q2","p",listOf("a","b","c","d"),listOf(0),"e"),
            QuizQuestion("n-q3","p",listOf("a","b","c","d"),listOf(0),"e"),
            QuizQuestion("n-q4","p",listOf("a","b","c","d"),listOf(0,1),"e"),
            QuizQuestion("n-q5","p",listOf("a","b","c","d"),listOf(0,1),"e")
        )+overrides
        QuizBank("yanxu-quiz-bank",2,mapOf("n" to node())).validate()
        // 多选不足两个即不合法。
        val short=node().filter{!it.multiple}.map{it.copy(answers=listOf(0))}
        assertTrue(runCatching{QuizBank("yanxu-quiz-bank",2,mapOf("n" to (short+node().filter{it.multiple}.take(1)))).validate()}.isFailure)
        // 重复题目ID即不合法。
        val dup=(node()+node().take(1))
        assertTrue(runCatching{QuizBank("yanxu-quiz-bank",2,mapOf("n" to dup)).validate()}.isFailure)
    }

    @Test fun resultScoringAndValidationAreStrict() {
        val questions=listOf(
            QuizQuestion("a","p",listOf("a","b","c","d"),listOf(0),"e"),
            QuizQuestion("b","p",listOf("a","b","c","d"),listOf(0),"e"),
            QuizQuestion("c","p",listOf("a","b","c","d"),listOf(0),"e"),
            QuizQuestion("d","p",listOf("a","b","c","d"),listOf(0,1),"e"),
            QuizQuestion("e","p",listOf("a","b","c","d"),listOf(0,1),"e"))
        val perfect=QuizResult(questions=questions,selections=questions.map{it.answers},independence=0,submittedAt=1)
        perfect.validate()
        assertEquals(5,perfect.correctCount)
        assertEquals(100,perfect.accuracy)
        // 多选少选不得分。
        val partial=perfect.copy(selections=perfect.selections.toMutableList().also{it[3]=listOf(0)})
        assertEquals(4,partial.correctCount)
        // 单选题不能提交两个选项。
        val invalid=perfect.copy(selections=perfect.selections.toMutableList().also{it[0]=listOf(0,1)})
        assertTrue(runCatching{invalid.validate()}.isFailure)
    }
}
