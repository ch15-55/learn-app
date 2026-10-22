package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizRetryLoop
import cn.yanxu.study.engine.WrongFilter
import cn.yanxu.study.engine.effectiveWrongEvent
import cn.yanxu.study.engine.wrongPool
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * E：小测自动判分写入现有错题本。第一次成绩和重做分开。
 * 同轮重做不计已会；已会要三个不同日期的独立正确。拍照缺答案时只标待确认。
 */
@RunWith(AndroidJUnit4::class)
class QuizRetryClosureTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.of(2026, 10, 22)
    private val taskId = "h6:math-016#0"

    @Before fun setUp() = runBlocking {
        context.deleteDatabase("quiz-closure.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "quiz-closure.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
        val task = LearningTask(taskId, "math-016", today.toString(), "中值定理", 30, "基础",
            customSource = "书籍：${cn.yanxu.study.engine.OwnedBooks.book("math-016")}\n单元：math-016#0")
        repo.dao.putTasks(listOf(task))
        repo.bindScheduledQuizzes(listOf(task))
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("quiz-closure.db")
    }

    private suspend fun questions() = repo.questions(repo.snapshot(), repo.snapshot().tasks.first { it.id == taskId })

    private suspend fun task() = repo.snapshot().tasks.first { it.id == taskId }

    @Test fun wrongAnswerEntersTheExistingBankAndRedoDoesNotRewriteTheFirstScore() = runBlocking {
        val questions = questions()
        val wrongIndex = questions.indexOfFirst { !it.multiple }
        val selections = questions.mapIndexed { i, q -> if (i == wrongIndex) listOf(q.options.indices.first { it !in q.answers }) else q.answers }
        val first = repo.saveQuiz(taskId, selections, 0)
        assertEquals(80, first.accuracy)
        val after = repo.snapshot()
        val row = after.wrong.single { it.nodeId == "math-016" && it.id.startsWith("quiz-wrong:") }
        assertTrue(after.wrongPool(WrongFilter(nodeIds = setOf("math-016"))).any { it.wrong.id == row.id })
        val firstAttempt = after.attempts.single { it.taskId == taskId && it.mode == "知识点小测" }
        assertEquals(80, firstAttempt.accuracy)
        val stableQuestion = questions[wrongIndex]
        val redo = repo.saveQuizRetry(taskId, stableQuestion.id, stableQuestion.answers, revealedBefore = false, date = "2026-10-22")
        assertTrue(redo.outcomeOf(stableQuestion.id)!!.correct)
        val read = repo.snapshot()
        assertEquals(80, read.attempts.single { it.id == firstAttempt.id }.accuracy)
        assertEquals(1, read.attempts.count { it.mode == "错题重做" })
        val events = read.wrongEvents(row.id)
        assertEquals("首次作答", events.first().note)
        assertFalse(events.first().correct)
        val retry = events.single { it.note == "同轮重做" }
        assertTrue(retry.correct)
        assertFalse(retry.sawAnswer)
        assertFalse(effectiveWrongEvent(retry, read.wrongRule()))
        assertFalse(read.wrong.first { it.id == row.id }.resolved)
    }

    @Test fun allCorrectDoesNotCreateAWrongRow() = runBlocking {
        val before = repo.snapshot().wrong.size
        val result = repo.saveQuiz(taskId, questions().map { it.answers }, 0)
        assertEquals(100, result.accuracy)
        assertEquals(before, repo.snapshot().wrong.size)
    }

    @Test fun unansweredIsStoredUnansweredAndDoesNotScore() = runBlocking {
        val questions = questions()
        val selections = questions.mapIndexed { i, q -> if (i == 0) emptyList() else q.answers }
        val result = repo.saveQuiz(taskId, selections, 0)
        assertEquals(80, result.accuracy)
        val events = repo.snapshot().wrong.filter { it.nodeId == "math-016" }.flatMap { repo.snapshot().wrongEvents(it.id) }
        assertTrue(events.any { it.note == "未答" && !it.correct })
    }

    @Test fun partialMultipleChoiceDoesNotScore() = runBlocking {
        val questions = questions()
        val multi = questions.first { it.multiple }
        val selections = questions.map { q ->
            if (q.id == multi.id) listOf(q.answers.first()) else q.answers
        }
        val result = repo.saveQuiz(taskId, selections, 0)
        assertEquals(80, result.accuracy)
        assertEquals(1, repo.snapshot().wrong.count { it.nodeId == "math-016" })
    }

    @Test fun doubleSubmitKeepsOneFirstAttemptAndOneRedo() = runBlocking {
        val questions = questions()
        val selections = questions.mapIndexed { i, q -> if (i == 0) listOf(q.options.indices.first { it !in q.answers }) else q.answers }
        val first = repo.saveQuiz(taskId, selections, 0)
        val again = repo.saveQuiz(taskId, selections, 0)
        assertEquals(first.submittedAt, again.submittedAt)
        assertEquals(1, repo.snapshot().attempts.count { it.taskId == taskId && it.mode == "知识点小测" })
        val q = questions[0]
        repo.saveQuizRetry(taskId, q.id, q.answers, false, at = 1, date = "2026-10-22")
        repo.saveQuizRetry(taskId, q.id, q.answers, false, at = 2, date = "2026-10-22")
        val read = repo.snapshot()
        assertEquals(1, read.attempts.count { it.mode == "错题重做" })
        val row = read.wrong.single { it.nodeId == "math-016" }
        assertEquals(1, read.wrongEvents(row.id).count { it.note == "同轮重做" })
    }

    @Test fun earlyRevealIsNotIndependentAndThreeDatesOfRealReviewArchive() = runBlocking {
        val questions = questions()
        val q = questions.first { !it.multiple }
        val selections = questions.map { item -> if (item.id == q.id) listOf(item.options.indices.first { it !in item.answers }) else item.answers }
        repo.saveQuiz(taskId, selections, 0)
        val row = repo.snapshot().wrong.single { it.nodeId == "math-016" }
        val origin = repo.snapshot().wrongEvents(row.id).maxOf { it.at }
        repo.saveQuizRetry(taskId, q.id, q.answers, revealedBefore = true, at = origin + 1_000, date = "2026-10-22")
        val revealed = repo.snapshot().wrongEvents(row.id).single { it.sawAnswer }
        assertFalse(effectiveWrongEvent(revealed, repo.snapshot().wrongRule()))
        repo.saveWrongRule(WrongRuleSettings(autoArchive = true, consecutive = 3, distinctDays = true))
        val day = 86_400_000L
        repo.recordWrongEvent(row.id, true, independence = 0, source = "objective", attemptKey = "rev:1", date = "2026-10-23", at = origin + day)
        repo.recordWrongEvent(row.id, true, independence = 0, source = "objective", attemptKey = "rev:2", date = "2026-10-24", at = origin + 2 * day)
        assertFalse(repo.snapshot().wrong.first { it.id == row.id }.resolved)
        val decision = repo.recordWrongEvent(row.id, true, independence = 0, source = "objective", attemptKey = "rev:3", date = "2026-10-25", at = origin + 3 * day)
        assertTrue(decision.archive)
        assertTrue(repo.snapshot().wrong.first { it.id == row.id }.resolved)
        val session = repo.snapshot().record<cn.yanxu.study.engine.QuizRetrySession>("quiz-retry:$taskId")
        assertNotNull(session)
        assertTrue(session!!.pending.isEmpty() || q.id !in session.pending)
        assertTrue(session.revealed.contains(q.id) || session.outcomeOf(q.id)?.revealedBeforeRetry == true)
    }

    @Test fun sameDayReviewsDoNotArchive() = runBlocking {
        val questions = questions()
        val q = questions.first { !it.multiple }
        repo.saveQuiz(taskId, questions.map { item -> if (item.id == q.id) listOf(item.options.indices.first { it !in item.answers }) else item.answers }, 0)
        val row = repo.snapshot().wrong.single { it.nodeId == "math-016" }
        val origin = repo.snapshot().wrongEvents(row.id).maxOf { it.at }
        repo.saveWrongRule(WrongRuleSettings(autoArchive = true, consecutive = 3, distinctDays = true))
        repeat(3) { i ->
            repo.recordWrongEvent(row.id, true, independence = 0, source = "objective", attemptKey = "same:$i", date = "2026-10-23", at = origin + 86_400_000L + i)
        }
        assertFalse(repo.snapshot().wrong.first { it.id == row.id }.resolved)
    }

    @Test fun photoWithoutAKeyStaysUnconfirmedAndWritesNoScore() = runBlocking {
        val attemptsBefore = repo.snapshot().attempts.size
        val missing = repo.addWrongFromCapture(task(), statement = "只拍到题干", correction = "")
        val meta = repo.snapshot().wrongMeta(missing.wrongId)!!
        assertTrue(meta.errorTypes.contains("待确认"))
        assertEquals(attemptsBefore, repo.snapshot().attempts.size)
        val held = repo.addWrongFromCapture(task(), statement = "题干清楚", correction = "参考答案是 A")
        val heldMeta = repo.snapshot().wrongMeta(held.wrongId)!!
        assertFalse(heldMeta.errorTypes.contains("待确认"))
        assertEquals(attemptsBefore, repo.snapshot().attempts.size)
        assertTrue(repo.snapshot().wrongEvents(held.wrongId).none { it.correct })
    }

    @Test fun redoStillWrongStaysUnresolved() = runBlocking {
        val questions = questions()
        val q = questions.first { !it.multiple }
        val wrongPick = listOf(q.options.indices.first { it !in q.answers })
        repo.saveQuiz(taskId, questions.map { item -> if (item.id == q.id) wrongPick else item.answers }, 0)
        val session = repo.saveQuizRetry(taskId, q.id, wrongPick, false, date = "2026-10-22")
        assertFalse(session.outcomeOf(q.id)!!.correct)
        assertFalse(repo.snapshot().wrong.single { it.nodeId == "math-016" }.resolved)
        assertEquals(80, repo.snapshot().attempts.single { it.mode == "知识点小测" }.accuracy)
    }
}
