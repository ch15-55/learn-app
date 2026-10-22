package cn.yanxu.study.engine

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class TaskQuizTest {
    private val assets=File(requireNotNull(System.getProperty("yanxu.assets")))
    private fun bank()=QuizBank.parse(File(assets,"task_quizzes.json").readText())
    @Test fun everyCurriculumNodeHasEnoughSingleAndMultipleChoice() {
        val expected=JsonParser.parseString(File(assets,"curriculum.json").readText()).asJsonObject.getAsJsonArray("nodes").map{it.asJsonObject["id"].asString}.toSet()
        val bank=bank()
        assertEquals(150,bank.nodes.size);assertEquals(expected,bank.nodes.keys)
        assertTrue("题库总量应≥1500",bank.nodes.values.sumOf{it.size}>=1500)
        bank.nodes.forEach { (id,pool)->
            assertTrue("$id 题量应≥10",pool.size>=10)
            assertTrue("$id 多选应≥2",pool.count{it.multiple}>=2)
            assertTrue("$id 单选应≥3",pool.count{!it.multiple}>=3)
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
    @Test fun unansweredStaysUnansweredAndDoesNotScore() {
        val questions=bank().questions("math-001")
        val result=QuizResult(questions=questions,selections=listOf(emptyList<Int>())+questions.drop(1).map{it.answers},independence=0,submittedAt=1)
        result.validate()
        assertFalse(questions[0].correct(result.selections[0].toSet()))
        assertEquals(4,result.correctCount)
        assertEquals(80,result.accuracy)
    }
    @Test fun arithmeticAndProgrammingGoldenAnswersRemainCorrect() {
        // 这些字符串来自已核验的 quiz-rework，不是旧合成题的「(1,4)」。查整卷，不看五题抽样。
        val values=bank().nodes.getValue("math-001").flatMap{q->q.answers.map{q.options[it]}}.toSet()
        assertTrue("0<a<4" in values)
        assertTrue("单点集 {m}，其中 m=(a+b)/2" in values)
        assertTrue("{x | −1≤x≤4}" in values)
        assertTrue("A∩B=[2,3]" in values)
        val cpp68=bank().nodes.getValue("cpp-068").flatMap{q->q.answers.map{q.options[it]}}.toSet()
        assertTrue("n * 2.0 / m 的值是 6.5，类型是 double" in cpp68)
        assertTrue("a / b * 2.0 的值为 2.0" in cpp68)
        val cpp72=bank().nodes.getValue("cpp-072").flatMap{q->q.answers.map{q.options[it]}}.toSet()
        assertTrue("数组名在多数表达式中退化为首元素指针" in cpp72)
    }
}
