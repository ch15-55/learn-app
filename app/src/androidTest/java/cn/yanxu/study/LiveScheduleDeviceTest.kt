package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.LiveSchedule
import cn.yanxu.study.engine.QuizQuestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime

/** Own in-memory Room DB: never clear the installed application's learning database. */
class LiveScheduleDeviceTest {
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val now = LocalDateTime.of(2026, 10, 20, 19, 0)
    private val day = now.toLocalDate().toString()

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val context = ApplicationProvider.getApplicationContext<YanXuApp>()
        db = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        repo = Repository(context, db)
        repo.initialize(includePersonalSchedule = false)
        repo.dao.put(repo.snapshot().profile.copy(startDate = day, dailyMinutes = 180, onboarded = true))
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).flatMap { d -> listOf(
            StudyAvailability("$d-am", d, 540, 720), StudyAvailability("$d-pm", d, 1140, 1260)) })
    }

    @After fun close() { if (::db.isInitialized) db.close() }

    private suspend fun seed(id: String, date: String = day, node: String = "cpp-067"): LearningTask {
        val t = LearningTask(id, node, date, "实时调度合成任务", 30, customSource = "单元：$node#0")
        repo.dao.putTasks(listOf(t))
        repo.dao.putAssignments(listOf(TaskAssignment(id, id, date, 630, 660)))
        return t
    }

    @Test fun normalFoundationRefreshMovesTheSameTaskAndPreservesPaperDraftAndEvidence() = runBlocking(Dispatchers.IO) {
        val t = seed("live-a")
        val questions = (1..5).map { i -> QuizQuestion("live-q$i", "合成校验题$i", listOf("A", "B", "C", "D"), listOf(0), "合成验证", coversCurrent = true) }
        repo.bindTaskQuiz(t.id, questions, objective = "合成任务当前范围", assessmentId = "live-paper")
        val draft = QuizDraft(listOf(1, 0, 2, 0, 0), active = true, questions = questions)
        repo.putRecord("quiz-draft:${t.id}", draft)
        repo.dao.putSessions(listOf(LearningSession("saved-session", t.id, day, 60, 1)))
        repo.dao.putAttempts(listOf(PracticeAttempt("saved-attempt", t.id, t.nodeId, day, 60, 0, "知识点小测")))
        repo.putRecord(FoundationHorizon.RECORD, mapOf("source" to "test-only"))
        val before = repo.snapshot()
        repo.plan(now.toLocalDate(), now = now)
        val after = repo.snapshot()
        assertEquals(t, after.tasks.single())
        assertEquals(1140, after.assignments.single().startMinute)
        assertEquals(before.record<TaskQuizBinding>("task-quiz:${t.id}"), after.record<TaskQuizBinding>("task-quiz:${t.id}"))
        assertEquals(draft, after.record<QuizDraft>("quiz-draft:${t.id}"))
        assertEquals(before.attempts, after.attempts)
        assertEquals(before.sessions, after.sessions)
        assertFalse(repo.refreshLiveSchedule(now))
    }

    @Test fun movingSameNodeTasksForwardDoesNotOverwriteTheNextDaysRoomRow() = runBlocking(Dispatchers.IO) {
        val a = seed("live-a")
        val b = seed("live-b", "2026-10-21")
        repo.dao.clearAvailability()
        repo.dao.putAvailability(listOf(StudyAvailability("wed", 3, 540, 720), StudyAvailability("thu", 4, 540, 720)))
        assertTrue(repo.refreshLiveSchedule(now))
        val after = repo.snapshot()
        assertEquals("2026-10-21", after.tasks.first { it.id == a.id }.date)
        assertEquals("2026-10-22", after.tasks.first { it.id == b.id }.date)
        assertEquals(listOf(a.id), after.record<List<String>>("live-schedule-moved:$day"))
        assertEquals(2, after.tasks.size)
        assertEquals(2, after.assignments.size)
    }

    @Test fun legacyDailyRefreshAlsoPreservesTheExistingTaskInsteadOfGeneratingAReplacement() = runBlocking(Dispatchers.IO) {
        val t = seed("r6:$day:cpp-067:基础")
        repo.putRecord("task-identity:${t.id}", TaskIdentity("generated"))
        repo.plan(now.toLocalDate(), days = 1, now = now.plusMinutes(1))
        val after = repo.snapshot()
        assertEquals(t, after.tasks.first { it.id == t.id })
        assertEquals(1141, after.assignments.first { it.taskId == t.id }.startMinute)
    }

    @Test fun noCapacityKeepsOriginalRecordsInternallyAndCanRecoverWithoutNewTaskIds() = runBlocking(Dispatchers.IO) {
        val t = seed("live-a")
        repo.putRecord("task-note-draft:${t.id}", "原草稿")
        repo.dao.clearAvailability()
        assertTrue(repo.refreshLiveSchedule(now))
        val hidden = repo.snapshot()
        assertEquals(t, hidden.tasks.single())
        assertTrue(hidden.assignments.isEmpty())
        assertFalse(hidden.shownInCurrentPlan(t))
        assertEquals("原草稿", hidden.record<String>("task-note-draft:${t.id}"))
        assertTrue(hidden.pendingWork().isEmpty())
        assertFalse(repo.refreshLiveSchedule(now))
        repo.dao.putAvailability(listOf(StudyAvailability("today", 2, 1140, 1260)))
        assertTrue(repo.refreshLiveSchedule(now))
        val restored = repo.snapshot()
        assertEquals(t, restored.tasks.single())
        assertTrue(restored.shownInCurrentPlan(t))
        assertTrue(restored.record<List<String>>(LiveSchedule.UNPLACED).orEmpty().isEmpty())
    }
}
