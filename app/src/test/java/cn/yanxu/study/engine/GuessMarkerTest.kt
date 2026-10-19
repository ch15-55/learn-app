package cn.yanxu.study.engine

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class GuessMarkerTest {
    private fun question(id: String) = QuizQuestion(id, "题干$id", listOf("A", "B", "C", "D"), listOf(0), "解析", false)
    private fun result(flags: List<Boolean>?, independence: Int = 0) = QuizResult(
        questions = (1..5).map { question("q$it") },
        selections = List(5) { listOf(0) },
        independence = independence,
        submittedAt = 1,
        guessFlags = flags
    )

    @Test fun `guess flag changes evidence independence but not accuracy`() {
        val clean = result(null)
        val guessed = result(List(5) { it == 0 })
        assertEquals(clean.accuracy, guessed.accuracy)
        assertEquals(100, guessed.accuracy)
        assertEquals(1, guessed.guessCount)
        assertEquals(0, effectiveQuizIndependence(0, null))
        assertEquals(1, effectiveQuizIndependence(0, List(5) { it == 2 }))
        assertEquals(2, effectiveQuizIndependence(2, List(5) { true }))
        assertEquals(0, effectiveQuizIndependence(0, List(5) { false }))
    }

    @Test fun `result validates flag count`() {
        result(List(5) { false }).validate()
        val bad = runCatching { result(List(3) { false }).validate() }
        assertTrue(bad.isFailure)
    }

    @Test fun `old quiz json without flags still loads`() {
        val json = """{"version":1,"questions":[${(1..5).joinToString(",") { """{"id":"q$it","prompt":"题","options":["A","B","C","D"],"answers":[0],"explanation":"解析","applied":false}""" }}],"selections":[[0],[0],[0],[0],[0]],"independence":0,"submittedAt":1}"""
        val parsed = Gson().fromJson(json, QuizResult::class.java)
        assertNull(parsed.guessFlags)
        assertEquals(0, parsed.guessCount)
        parsed.validate()
    }

    @Test fun `guess flags survive json round trip`() {
        val saved = result(List(5) { it % 2 == 0 })
        val text = Gson().toJson(saved)
        val back = Gson().fromJson(text, QuizResult::class.java)
        assertEquals(listOf(true, false, true, false, true), back.guessFlags)
        assertEquals(3, back.guessCount)
    }
}
