package cn.yanxu.study.engine

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class TaskQuizTest {
    private val assets=File(requireNotNull(System.getProperty("yanxu.assets")))
    private fun bank()=QuizBank.parse(File(assets,"task_quizzes.json").readText())
    @Test fun everyCurriculumNodeHasFiveOriginalQuestionsWithSingleAndMultipleChoice() {
        val expected=JsonParser.parseString(File(assets,"curriculum.json").readText()).asJsonObject.getAsJsonArray("nodes").map{it.asJsonObject["id"].asString}.toSet()
        val bank=bank()
        assertEquals(150,bank.nodes.size);assertEquals(expected,bank.nodes.keys)
        assertEquals(1650,bank.nodes.values.sumOf{it.size})
        bank.nodes.forEach { (id,pool)->
            assertEquals(11,pool.size)
            val questions=bank.questions(id,123)
            assertEquals(3,questions.count{!it.multiple});assertEquals(2,questions.count{it.multiple})
            assertTrue(questions.all{it.id.startsWith(id) && it.explanation.isNotBlank()})
            val perfect=QuizResult(questions=questions,selections=questions.map{it.answers},independence=0,submittedAt=1)
            perfect.validate();assertEquals(100,perfect.accuracy)
        }
    }
    @Test fun multipleChoiceRequiresExactSelectionAndRejectsPartialOrExtraAnswers() {
        val question=bank().questions("math-001").first{it.multiple}
        assertTrue(question.correct(question.answers.toSet()))
        assertFalse(question.correct(setOf(question.answers.first())))
        assertFalse(question.correct(question.options.indices.toSet()))
        assertFalse(question.correct(emptySet()))
    }
    @Test fun scoreUsesFiveEqualQuestionsAndKeepsTheSubmittedAnswerSnapshot() {
        val questions=bank().questions("cpp-068")
        val selections=questions.mapIndexed { i,q->if(i==0)listOf(q.options.indices.first{it !in q.answers}) else q.answers}
        val result=QuizResult(questions=questions,selections=selections,independence=1,submittedAt=1)
        result.validate();assertEquals(4,result.correctCount);assertEquals(80,result.accuracy)
        val restored=com.google.gson.Gson().fromJson(com.google.gson.Gson().toJson(result),QuizResult::class.java)
        restored.validate();assertEquals(result,restored)
    }
    @Test(expected=IllegalArgumentException::class) fun incompleteQuizCannotBeSubmitted() {
        val questions=bank().questions("math-001")
        QuizResult(questions=questions,selections=listOf(emptyList<Int>())+questions.drop(1).map{it.answers},independence=0,submittedAt=1).validate()
    }
    @Test fun arithmeticAndProgrammingGoldenAnswersRemainCorrect() {
        val values=bank().questions("math-001").flatMap{q->q.answers.map{q.options[it]}}.toSet()
        assertTrue("|x−2|<3的解集是(−1,5)" in values)
        val cpp=bank().questions("cpp-068").flatMap{q->q.answers.map{q.options[it]}}.toSet()
        assertTrue("整数表达式5/2的值为2" in cpp)
        assertTrue("C++有符号整数溢出是未定义行为" in cpp)
    }
}
