package cn.yanxu.study.data

import cn.yanxu.study.engine.QuizQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 只测草稿身份。已提交成绩不经过这个函数，所以这里没有改写作答记录的入口。 */
class QuizDraftRefreshTest {
    private fun question(id: String, answers: List<Int>, prompt: String = "题干$id", options: List<String> = listOf("0", "1", "2", "4")) =
        QuizQuestion(id, prompt, options, answers, "解析", applied = false, coversCurrent = true, difficulty = 2)

    private fun paper(answers: List<Int>, options: List<String> = listOf("0", "1", "2", "4")) =
        List(5) { question("q$it", answers, options = options) }

    @Test fun answerKeyChangeKeepsTheSelection() {
        val draft = QuizDraft(selections = listOf(2, 1, 0, 2, 1), active = true, questions = paper(listOf(1)))
        val out = refreshedDraft(draft, paper(listOf(2)))
        assertTrue(out.active)
        assertEquals(listOf(2, 1, 0, 2, 1), out.selections)
        assertEquals(listOf(2), out.questions.first().answers)
        assertNull(out.invalidatedReason)
    }

    @Test fun optionChangeInvalidatesAndSaysSo() {
        val draft = QuizDraft(selections = listOf(1, 1, 1, 1, 1), active = true, questions = paper(listOf(1)))
        val out = refreshedDraft(draft, paper(listOf(1), options = listOf("a", "b", "c", "d")))
        assertFalse(out.active)
        assertEquals(List(5) { 0 }, out.selections)
        assertTrue(out.invalidatedReason!!.contains("换了题或换了选项顺序"))
    }

    @Test fun identicalPaperIsLeftAlone() {
        val questions = paper(listOf(2))
        val draft = QuizDraft(selections = listOf(2, 2, 2, 2, 2), active = true, questions = questions)
        assertEquals(draft, refreshedDraft(draft, questions))
    }
}
