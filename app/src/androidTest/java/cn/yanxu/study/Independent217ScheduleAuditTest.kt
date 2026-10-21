package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import com.google.gson.GsonBuilder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** Independent, opt-in-device audit. Uses only an isolated Room database and synthetic records. */
class Independent217ScheduleAuditTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: StudyDatabase
    private lateinit var repo: Repository
    private val day = LocalDate.of(2026, 10, 21)

    @Before fun setup() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        database = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        repo = Repository(context, database)
        repo.initialize(true)
        repo.dao.put(repo.snapshot().profile.copy(onboarded = true, startDate = day.toString()))
    }
    @After fun close() { if (::database.isInitialized) database.close() }
    private fun evidence(name: String, values: Map<String, Any?>) {
        File(context.getExternalFilesDir(null), "independent217-$name.json").writeText(
            GsonBuilder().setPrettyPrinting().create().toJson(values))
    }
    private suspend fun syntheticWindows(todayStart: Int, todayEnd: Int) {
        repo.dao.clearCourses()
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { d ->
            if (d == day.dayOfWeek.value) StudyAvailability("audit-$d", d, todayStart, todayEnd)
            else StudyAvailability("audit-$d", d, 480, 900)
        })
    }
    private fun rows(s: StudySnapshot) = s.tasks.map { t ->
        val a = s.assignments.firstOrNull { it.taskId == t.id }
        val n = s.nodes.first { it.id == t.nodeId }
        mapOf("id" to t.id, "date" to t.date, "node" to t.nodeId,
            "track" to IntensiveSchedule.trackOf(n), "minutes" to t.minutes,
            "start" to a?.startMinute, "end" to a?.endMinute, "status" to t.status,
            "material" to t.customSource)
    }
    private suspend fun seedOverdueMathAndEnglish(mathMinutes: Int = 90) {
        val ds = day.toString()
        val tasks = listOf(
            LearningTask("r7:$ds:math-008:理解", "math-008", ds, "合成高数续学", mathMinutes, "理解"),
            LearningTask("r7:$ds:english-134:理解", "english-134", ds, "合成英语阅读", 30, "理解"))
        repo.dao.putTasks(tasks)
        repo.dao.putAssignments(listOf(
            TaskAssignment("audit-math", tasks[0].id, ds, 600, 600+mathMinutes),
            TaskAssignment("audit-english", tasks[1].id, ds, 1170, 1200)))
        tasks.forEach { repo.putRecord("task-identity:${it.id}", TaskIdentity("generated")) }
        repo.putRecord(IntensiveSchedule.DAY_KIND_RECORD,
            mapOf(ds to "math", day.plusDays(1).toString() to "cs", day.plusDays(2).toString() to "math"))
    }

    @Test fun freshRepositoryPlanCoversRequiredTracksAndHasLegalSlots() = runBlocking {
        repo.plan(day, 2, now = day.atTime(8, 0))
        val s = repo.snapshot()
        val result = (0..1).map { offset ->
            val date = day.plusDays(offset.toLong())
            val tasks = s.tasks.filter { it.date == date.toString() && it.status != "已延期" }
            val minutes = tasks.groupBy { IntensiveSchedule.trackOf(s.nodes.first { n -> n.id == it.nodeId }) }
                .mapValues { (_, ts) -> ts.sumOf { it.minutes } }
            mapOf("date" to date.toString(), "kind" to IntensiveSchedule.dayKind(s, date).code,
                "minutes" to minutes, "total" to tasks.sumOf { it.minutes })
        }
        evidence("fresh-plan", mapOf("days" to result, "tasks" to rows(s), "courses" to s.courses.size))
        (0..1).forEach { offset ->
            val date = day.plusDays(offset.toLong())
            val tasks = s.tasks.filter { it.date == date.toString() && it.status != "已延期" }
            assertTrue("Daily English minimum", tasks.filter { s.nodes.first { n -> n.id == it.nodeId }.subjectId == "english" }.sumOf { it.minutes } >= 30)
            val tracks = tasks.map { IntensiveSchedule.trackOf(s.nodes.first { n -> n.id == it.nodeId }) }.toSet()
            assertTrue("Every branch must be present", tracks.containsAll(IntensiveSchedule.tracksOf(IntensiveSchedule.dayKind(s, date))))
        }
        s.assignments.forEach { a ->
            val t = s.tasks.first { it.id == a.taskId }
            assertEquals(t.minutes, a.endMinute-a.startMinute)
            val isolated = s.copy(tasks = s.tasks.filterNot { it.id == t.id }, assignments = s.assignments.filterNot { it.taskId == t.id })
            assertTrue("Assignment must fit actual free window", Planner.freeSlots(isolated, LocalDate.parse(a.date)).any { a.startMinute >= it.start && a.endMinute <= it.end })
        }
    }

    @Test fun exactlyThirtyFreeMinutesStillAllowsThirtyMinutesOfEnglish() = runBlocking {
        syntheticWindows(1140, 1170)
        val s = repo.snapshot()
        val capacity = IntensiveSchedule.grossCapacityMinutes(s, day, 1140)
        val target = IntensiveSchedule.targetMinutes(s, day, 1140)
        repo.plan(day, 1, now = day.atTime(19, 0))
        val after = repo.snapshot()
        val english = after.tasks.filter { it.date == day.toString() && after.nodes.first { n -> n.id == it.nodeId }.subjectId == "english" }.sumOf { it.minutes }
        evidence("thirty-minute-boundary", mapOf("capacity" to capacity, "target" to target, "english" to english, "tasks" to rows(after)))
        assertEquals(30, capacity)
        assertTrue("30 legal minutes must not be reduced below the English minimum: target=$target, English=$english", english >= 30)
    }

    @Test fun liveReflowDoesNotMixMathIntoPersisted408Day() = runBlocking {
        syntheticWindows(480, 900)
        seedOverdueMathAndEnglish(60)
        repo.refreshLiveSchedule(day.atTime(23, 0))
        val s = repo.snapshot()
        val illegal = s.tasks.filter { t ->
            val track = IntensiveSchedule.trackOf(s.nodes.first { it.id == t.nodeId })
            t.date > day.toString() && track in IntensiveSchedule.MATH_TRACKS &&
                IntensiveSchedule.dayKind(s, LocalDate.parse(t.date)) == IntensiveSchedule.DayKind.CS &&
                s.assignments.any { it.taskId == t.id }
        }
        evidence("cross-day-kind", mapOf("tasks" to rows(s), "wrongDayIds" to illegal.map { it.id }, "overrides" to IntensiveSchedule.dayKindOverrides(s)))
        assertTrue("Reflow moved generated mathematics into a persisted 408 day: ${illegal.map { it.id }}", illegal.isEmpty())
    }

    @Test fun reflowReservesAvailableEveningForEnglishBeforeMovingItAway() = runBlocking {
        syntheticWindows(1140, 1200)
        seedOverdueMathAndEnglish()
        repo.refreshLiveSchedule(day.atTime(19, 0))
        val s = repo.snapshot()
        val english = s.tasks.filter { it.date == day.toString() && s.nodes.first { n -> n.id == it.nodeId }.subjectId == "english" && s.assignments.any { a -> a.taskId == it.id } }.sumOf { it.minutes }
        evidence("evening-english", mapOf("legalMinutesAt19" to 60, "englishToday" to english, "tasks" to rows(s), "unplaced" to s.record<List<String>>(LiveSchedule.UNPLACED)))
        assertTrue("60 legal evening minutes were left without English although a 30-minute reading task exists", english >= 30)
    }

    @Test fun reflowActuallyUsesCurrentMorningWindowRatherThanNextMorning() = runBlocking {
        syntheticWindows(540, 720)
        val ds = day.toString()
        val t = LearningTask("r7:$ds:math-008:理解", "math-008", ds, "合成未安排高数", 30, "理解")
        repo.dao.putTasks(listOf(t))
        repo.putRecord("task-identity:${t.id}", TaskIdentity("generated"))
        repo.refreshLiveSchedule(day.atTime(10, 0))
        val s = repo.snapshot()
        val a = s.assignments.singleOrNull { it.taskId == t.id }
        evidence("current-window", mapOf("tasks" to rows(s)))
        assertNotNull(a)
        assertEquals(ds, a!!.date)
        assertTrue(a.startMinute >= 600 && a.endMinute <= 720)
    }

    @Test fun equal408WeightsShouldNotGiveCoTripleTheNetworkTime() {
        val allocation = IntensiveSchedule.allocate(315, IntensiveSchedule.DayKind.CS)
        val co = allocation.minutes.getValue("co")
        val net = allocation.minutes.getValue("net")
        evidence("allocation-weights", mapOf("target" to 315, "minutes" to allocation.minutes,
            "coAndNetWeight" to "both 2.5", "difference" to kotlin.math.abs(co-net)))
        assertTrue("Identical declared weights produced co=$co and net=$net minutes", kotlin.math.abs(co-net) <= 5)
    }

    @Test fun normalReplanPreservesCompletedEvidenceAndTimerIndependentData() = runBlocking {
        syntheticWindows(480, 900)
        val t = LearningTask("audit-completed", "math-008", day.toString(), "合成已完成", 30, "理解", "已完成")
        val attempt = PracticeAttempt("audit-attempt", t.id, t.nodeId, day.toString(), 80, 0, "基础", "保留的真实格式证据")
        repo.dao.putTasks(listOf(t))
        repo.dao.putAttempts(listOf(attempt))
        repo.plan(day, 2, recalculate = true, now = day.atTime(8, 0))
        val s = repo.snapshot()
        evidence("completed-preserved", mapOf("completed" to s.tasks.firstOrNull { it.id == t.id }, "attempt" to s.attempts.firstOrNull { it.id == attempt.id }))
        assertEquals(t, s.tasks.firstOrNull { it.id == t.id })
        assertEquals(attempt, s.attempts.firstOrNull { it.id == attempt.id })
    }
}
