package cn.yanxu.study

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import com.google.gson.GsonBuilder
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.UUID
import java.util.zip.ZipFile

/** Audit-only tests: use today's explicit date and an isolated synthetic database. */
class Comprehensive20261022DeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val day get() = LocalDate.now()

    @Before fun setup() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        db = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        repo = Repository(context, db)
        repo.initialize(true)
        repo.dao.put(repo.snapshot().profile.copy(onboarded = true, startDate = day.toString()))
    }
    @After fun close() { if (::db.isInitialized) db.close() }

    private fun evidence(name: String, data: Any) {
        File(context.getExternalFilesDir(null), "audit20261022-$name.json")
            .writeText(GsonBuilder().setPrettyPrinting().create().toJson(data))
    }

    private suspend fun windows(start: Int, end: Int) {
        repo.dao.clearCourses()
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("audit-window-$it", it, start, end) })
    }

    @Test fun todayAndTomorrowMeetEnglishAndAllAvailableBranches() = runBlocking {
        repo.plan(day, 2, now = day.atTime(8, 0))
        val s = repo.snapshot()
        val rows = (0..1).map { offset ->
            val date = day.plusDays(offset.toLong())
            val tasks = s.tasks.filter { it.date == date.toString() && it.status != "已延期" }
            val minutes = tasks.groupBy { t -> IntensiveSchedule.trackOf(s.nodes.first { it.id == t.nodeId }) }
                .mapValues { (_, ts) -> ts.sumOf { it.minutes } }
            mapOf("date" to date.toString(), "kind" to IntensiveSchedule.dayKind(s, date).code,
                "minutes" to minutes, "total" to tasks.sumOf { it.minutes })
        }
        evidence("current-plan", rows)
        (0..1).forEach { offset ->
            val date = day.plusDays(offset.toLong())
            val tasks = s.tasks.filter { it.date == date.toString() && it.status != "已延期" }
            val english = tasks.filter { t -> s.nodes.first { it.id == t.nodeId }.subjectId == "english" }.sumOf { it.minutes }
            assertTrue("Current-date English minimum: $date actual=$english", english >= 30)
            val expected = IntensiveSchedule.tracksOf(IntensiveSchedule.dayKind(s, date))
            val actual = tasks.map { t -> IntensiveSchedule.trackOf(s.nodes.first { it.id == t.nodeId }) }.toSet()
            assertTrue("Current-date branch coverage: $date expected=$expected actual=$actual", actual.containsAll(expected))
        }
    }

    @Test fun exactlyThirtyMinutesOnCurrentDateProducesThirtyEnglishMinutes() = runBlocking {
        windows(1140, 1170)
        repo.plan(day, 1, now = day.atTime(19, 0))
        val s = repo.snapshot()
        val tasks = s.tasks.filter { it.date == day.toString() && it.status != "已延期" }
        val english = tasks.filter { t -> s.nodes.first { it.id == t.nodeId }.subjectId == "english" }.sumOf { it.minutes }
        evidence("current-thirty", mapOf("date" to day.toString(), "english" to english, "tasks" to tasks))
        assertEquals("Current-date thirty-minute capacity must produce English", 30, english)
    }

    @Test fun futureEnglishDoesNotPushTodaysIndependentMathAway() = runBlocking {
        windows(1140, 1320)
        val math = LearningTask("audit-current-math", "math-008", day.toString(), "审计高数", 60, "理解")
        val english = LearningTask("audit-current-english", "english-129", day.toString(), "审计英语", 30, "理解")
        val future = LearningTask("audit-future-english", "english-129", day.plusDays(1).toString(), "审计未来英语", 30, "理解")
        repo.dao.putTasks(listOf(math, english, future))
        repo.dao.putAssignments(listOf(
            TaskAssignment("a-m", math.id, math.date, 600, 660),
            TaskAssignment("a-e", english.id, english.date, 660, 690),
            TaskAssignment("a-f", future.id, future.date, 1140, 1170)))
        listOf(math, english, future).forEach { repo.putRecord("task-identity:${it.id}", TaskIdentity("generated")) }
        repo.putRecord(IntensiveSchedule.DAY_KIND_RECORD,
            mapOf(day.toString() to "math", day.plusDays(1).toString() to "cs", day.plusDays(2).toString() to "math"))
        repo.refreshLiveSchedule(day.atTime(19, 0))
        val s = repo.snapshot()
        evidence("current-independent", mapOf("tasks" to s.tasks, "assignments" to s.assignments,
            "unplaced" to s.record<List<String>>(LiveSchedule.UNPLACED)))
        assertEquals("Today math must not be pushed by future English", day.toString(), s.assignments.first { it.taskId == math.id }.date)
        assertEquals(day.toString(), s.assignments.first { it.taskId == english.id }.date)
        assertEquals(day.plusDays(1).toString(), s.assignments.first { it.taskId == future.id }.date)
    }

    @Test fun packagedKnownAnswerKeysAgreeWithIndependentSolutions() {
        val bank = context.assets.open("task_quizzes.json").bufferedReader().use {
            Gson().fromJson(it, QuizBank::class.java)
        }
        val expected = mapOf("math-016-c3" to 2, "math-051-a3" to 1, "cs-128-a3" to 0)
        val rows = expected.map { (id, answer) ->
            val q = bank.nodes.values.flatten().first { it.id == id }
            mapOf("id" to id, "expectedIndex" to answer, "actualIndices" to q.answers,
                "expectedOption" to q.options[answer])
        }
        evidence("known-answer-keys", rows)
        val wrong = expected.filter { (id, answer) -> bank.nodes.values.flatten().first { it.id == id }.answers != listOf(answer) }
        assertTrue("Independently verified packaged answer keys disagree: $wrong", wrong.isEmpty())
    }

    @Test fun confirmedLargeReplanCanReallyBeUndone() = runBlocking {
        repo.plan(day, 7, recalculate = true, now = day.atTime(8, 0))
        val from = day.plusDays(1).toString()
        val before = repo.snapshot().tasks.filter { it.date >= from }.map { it.id }.toSet()
        assertTrue(before.isNotEmpty())
        val args = """{"from":"$from","reason":"合成审计：测试范围重排撤回"}"""
        val call = AiActionCall("task.replan", "audit-replan-${System.nanoTime()}",
            JsonParser.parseString(args).asJsonObject,
            """{"tool":"task.replan","requestId":"audit-replan","args":$args}""")
        val preview = repo.runAiAction(call, "audit-session", "audit-message")
        assertEquals(AiActionRecord.PREVIEW, preview.status)
        val done = repo.confirmAiAction(preview.id)
        val attempted = runCatching { repo.undoAiAction(done.id) }
        evidence("large-replan-undo", mapOf("beforeTaskCount" to before.size,
            "status" to done.status, "undoable" to done.undoable, "truncated" to done.truncated,
            "beforeBytes" to done.before.toByteArray().size, "afterBytes" to done.after.toByteArray().size,
            "detail" to done.detail, "undoSucceeded" to attempted.isSuccess,
            "undoError" to attempted.exceptionOrNull()?.message))
        assertTrue("Confirmed replan promises undo but cannot undo: ${attempted.exceptionOrNull()?.message}", attempted.isSuccess)
        assertEquals(before, repo.snapshot().tasks.filter { it.date >= from }.map { it.id }.toSet())
    }

    @Test fun aNewSafetyCopyMarksItsMissingAttachment() = runBlocking {
        val task = LearningTask("audit-safety-task", "math-008", day.toString(), "审计安全副本", 30, "理解")
        repo.dao.putTasks(listOf(task))
        val backup = BackupManager(repo)
        val file = File(context.cacheDir, "audit-safety-${UUID.randomUUID()}.zip")
        try {
            backup.export(Uri.fromFile(file))
            val ghost = "audit-never-created-${UUID.randomUUID()}.jpg"
            repo.dao.putImages(listOf(EvidenceImage("audit-ghost", task.id, ghost, System.currentTimeMillis(), "合成缺附件")))
            val before = context.filesDir.listFiles().orEmpty().map { it.name }.toSet()
            backup.restore(backup.preview(Uri.fromFile(file)))
            val created = context.filesDir.listFiles().orEmpty().filter {
                it.name.startsWith("before-restore-") && it.name.endsWith(".zip") && it.name !in before
            }
            assertEquals("This restore should make one uniquely identified safety copy", 1, created.size)
            val names = ZipFile(created.single()).use { z -> z.entries().asSequence().map { it.name }.toList() }
            evidence("unique-safety", mapOf("created" to created.map { it.name }, "entries" to names,
                "missingGhost" to ghost))
            assertTrue("The newly created safety copy must mark missing attachments", "safety-incomplete.json" in names)
        } finally { file.delete() }
    }
}
