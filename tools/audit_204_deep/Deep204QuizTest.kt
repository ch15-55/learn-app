package cn.yanxu.study

import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizQuestion
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

class Deep204QuizTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val id = "deep204-quiz-a"
    @Before fun setup() = runBlocking(Dispatchers.IO) {
        assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.database.clearAllTables(); repo.initialize(false)
        val s = repo.snapshot(); repo.saveProfile(s.profile.copy(onboarded = true), s.goal)
        val q = (0..4).map { QuizQuestion("deep204-q$it", "合成题$it", listOf("正确", "错误甲", "错误乙", "错误丙"), listOf(0), "合成解释", coversCurrent = true) }
        for (taskId in listOf(id, "deep204-quiz-b")) {
            repo.dao.putTasks(listOf(LearningTask(taskId, "cs-118", LocalDate.now().toString(), taskId, 30, kind = "synthetic-$taskId")))
            repo.bindTaskQuiz(taskId, q, objective = "合成知识")
        }
    }
    private suspend fun questions(taskId: String) = repo.questions(repo.snapshot(), repo.snapshot().tasks.first { it.id == taskId })
    @Test fun staleOtherDraftDoesNotHideTheCurrentQuizFromToolEvidence() = runBlocking(Dispatchers.IO) {
        repo.putRecord("quiz-draft:$id", QuizDraft(active = true, questions = questions(id), selections = listOf(1,0,0,0,0)))
        delay(20)
        repo.putRecord("quiz-draft:deep204-quiz-b", QuizDraft(active = true, questions = questions("deep204-quiz-b").map { it.copy(prompt = "obsolete ${it.prompt}") }))
        repo.recordActiveQuizAssistance("计算器")
        val result = repo.saveQuiz(id, questions(id).map { it.answers }, 0)
        File(app.getExternalFilesDir(null), "deep204-stale-quiz.json").writeText(repo.gson.toJson(result))
        assertEquals("Stale unrelated draft must not cause active quiz evidence to be missed", 1, result.independence)
    }
    @Test fun invalidIndependenceIsNotConvertedToAValidResultByAssistance() = runBlocking(Dispatchers.IO) {
        repo.putRecord("quiz-draft:$id", QuizDraft(active = true, questions = questions(id)))
        repo.recordActiveQuizAssistance("计算器")
        val result = runCatching { repo.saveQuiz(id, questions(id).map { it.answers }, -1) }
        assertTrue("Invalid independence -1 must be rejected, not silently promoted to 1", result.isFailure)
    }
    @Test fun formulaLookupMarksOnlyItsExplicitTask() = runBlocking(Dispatchers.IO) {
        for (taskId in listOf(id, "deep204-quiz-b")) repo.putRecord("quiz-draft:$taskId", QuizDraft(active = true, questions = questions(taskId)))
        repo.recordFormulaLookup(id, "formula-reference")
        assertNotNull(repo.snapshot().record<QuizAssistance>("quiz-assistance:$id"))
        assertNull(repo.snapshot().record<QuizAssistance>("quiz-assistance:deep204-quiz-b"))
        assertEquals(1, repo.saveQuiz(id, questions(id).map { it.answers }, 0).independence)
        assertEquals(0, repo.saveQuiz("deep204-quiz-b", questions("deep204-quiz-b").map { it.answers }, 0).independence)
    }
}
