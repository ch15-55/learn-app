package cn.yanxu.study

import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizQuestion
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.time.LocalDate

class Regression204QuizEvidenceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val id = "quiz-evidence-204"
    @Before fun setup() = runBlocking(Dispatchers.IO) {
        assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.database.clearAllTables()
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true), s.goal)
        repo.dao.putTasks(listOf(LearningTask(id, "cs-118", LocalDate.now().toString(), "合成辅助证据", 30)))
        repo.bindTaskQuiz(id, (0..4).map { QuizQuestion("evidence204-$it", "合成题 $it", listOf("正确", "错误甲", "错误乙", "错误丙"), listOf(0), "合成解释", coversCurrent = true) }, objective = "合成知识")
    }
    private suspend fun questions() = repo.questions(repo.snapshot(), repo.snapshot().tasks.first { it.id == id })
    private suspend fun begin() {
        repo.putRecord("quiz-draft:$id", QuizDraft(active = true, questions = questions()))
    }
    @Test fun noActiveQuizIsNotPenalizedForUsingTools() = runBlocking(Dispatchers.IO) {
        repo.recordActiveQuizAssistance("计算器")
        assertNull(repo.snapshot().record<QuizAssistance>("quiz-assistance:$id"))
        assertEquals(0, repo.saveQuiz(id, questions().map { it.answers }, 0).independence)
    }
    @Test fun assistanceKeepsScoreAndDoesNotContaminateNextAttempt() = runBlocking(Dispatchers.IO) {
        begin()
        repo.recordActiveQuizAssistance("计算器")
        val assisted = repo.saveQuiz(id, questions().map { it.answers }, 0)
        assertEquals(100, assisted.accuracy)
        assertEquals(1, assisted.independence)
        assertNull(repo.snapshot().record<QuizAssistance>("quiz-assistance:$id"))
        begin()
        assertEquals(0, repo.saveQuiz(id, questions().map { it.answers }, 0).independence)
    }
    @Test fun lateDraftSaveCannotEraseAssistance() = runBlocking(Dispatchers.IO) {
        begin()
        repo.recordActiveQuizAssistance("公式速查", id)
        begin() // 模拟尚未包含辅助标记的旧草稿迟到落盘。
        assertEquals(1, repo.saveQuiz(id, questions().map { it.answers }, 0).independence)
    }
    @Test fun assistanceForAnotherPaperDoesNotApply() = runBlocking(Dispatchers.IO) {
        begin()
        repo.putRecord("quiz-assistance:$id", QuizAssistance("different-paper", "计算器"))
        assertEquals(0, repo.saveQuiz(id, questions().map { it.answers }, 0).independence)
    }
}
