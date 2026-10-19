package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class ReadingEvidenceTest {
    @Test fun `every existing reading question has support and wrong-option notes`() {
        val questions = ReadingQuiz.questions("english-135", 3) + ReadingQuiz.questions("english-136", 4)
        questions.forEach { q ->
            val evidence = ReadingEvidenceBank.forQuestion(q)
            assertNotNull("缺少证据：${q.id}", evidence)
            evidence!!
            assertTrue("支持句为空：${q.id}", evidence.support.isNotBlank())
            q.options.indices.filter { it !in q.answers }.forEach { i ->
                assertTrue("错项 ${q.id}#$i 没有差异说明", evidence.optionNotes.containsKey(i))
            }
        }
    }

    @Test fun `evidence is not attached to unrelated questions`() {
        val q = QuizQuestion("math:1", "求极限", listOf("0", "1"), listOf(1), "看定义。")
        assertNull(ReadingEvidenceBank.forQuestion(q))
    }

    @Test fun `support sentence is quoted from the passage`() {
        val q = ReadingQuiz.questions("english-135", 3).first()
        val evidence = ReadingEvidenceBank.forQuestion(q)!!
        assertTrue(q.prompt.contains(evidence.support.substring(0, 20)))
    }
}
