package cn.yanxu.study

import android.os.SystemClock
import androidx.room.Room
import androidx.room.withTransaction
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.ui.settings
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Same serialized archive and fixed business clock on both APKs; no UI polling. */
@RunWith(AndroidJUnit4::class)
class StartupWritePerformanceDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val fullReads = AtomicInteger()
    private val idReads = AtomicInteger()
    private val writes = AtomicInteger()
    private val fixture get() = File(app.filesDir, "startup-write-fixed-225.json")
    private val now = LocalDateTime.of(2026, 10, 24, 10, 0)
    private fun database() = Room.databaseBuilder(app, StudyDatabase::class.java, "startup-performance.db")
        .setQueryCallback({ sql, _ ->
            if (sql.startsWith("SELECT * FROM StudyPlanVersion ORDER")) fullReads.incrementAndGet()
            if (sql.startsWith("SELECT * FROM StudyPlanVersion WHERE id")) idReads.incrementAndGet()
            if ((sql.startsWith("INSERT") || sql.startsWith("UPDATE")) && sql.contains("StudyPlanVersion")) writes.incrementAndGet()
        }, Executor { it.run() }).build()

    @Test fun fixedArchiveStagesAndRecordBatches() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val db = database()
        val repo = Repository(app, db)
        try {
            repo.dao.versions()
            assertTrue("Query callback must observe the full-table positive control", fullReads.get()>0)
            fullReads.set(0)
            if (!fixture.exists()) {
                db.clearAllTables()
                repo.initialize()
                val s = repo.snapshot()
                val start = LocalDate.of(2026, 10, 22)
                repo.saveProfile(s.profile.copy(startDate=start.toString(), onboarded=true, semesterStart="2026-09-07", politicsStart="2099-01-01"), s.goal)
                repo.saveProgram(StudyProgram(startDate=start.toString()).copy(enabled=true, initialMinutes=120, ceilingMinutes=120), replan=false)
                repo.dao.clearAvailability()
                repo.dao.putAvailability(AvailabilityTemplate.defaults())
                repo.planFoundation(start, start.minusDays(1).atTime(8, 0))
                val archive = repo.snapshot()
                // Keep a real, complete undo rather than a padding row or an empty backup.
                repo.putRecord("replan-undo", ReplanBackup(start.toString(), archive.tasks, archive.assignments, archive.tasks.map { it.id }))
                fixture.writeText(repo.gson.toJson(repo.snapshot()))
            }
            val bytes = fixture.readBytes()
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val frozen = repo.gson.fromJson(String(bytes, Charsets.UTF_8), StudySnapshot::class.java)
            println("FIXED_ARCHIVE sha256=$hash bytes=${bytes.size} tasks=${frozen.tasks.size} rows=${frozen.versions.size} textBytes=${frozen.versions.sumOf { (it.description+it.undoJson).toByteArray().size }} undoBytes=${frozen.versions.single { it.id=="replan-undo" }.description.toByteArray().size}")
            val rounds = InstrumentationRegistry.getArguments().getString("rounds")?.toInt() ?: 3
            repeat(rounds) { i ->
                restore(repo, frozen)
                fullReads.set(0); idReads.set(0); writes.set(0)
                val init = timed { repo.initialize() }
                val rollover = timed { repo.rollOverdue(now=now, reschedule=true) { _, _ -> false } }
                val plan = timed { repo.plan(now.toLocalDate(), now=now) }
                val snap = timed { repo.snapshot() }
                println("FIXED_STAGE round=${i+1} initMs=$init rolloverMs=$rollover planMs=$plan snapshotMs=$snap fullReads=${fullReads.get()} idReads=${idReads.get()} versionWrites=${writes.get()}")
                assertEquals(frozen.versions.single { it.id=="replan-undo" }.undoJson, repo.dao.versions().single { it.id=="replan-undo" }.undoJson)
            }
            for (n in listOf(100, 500, 1000)) {
                restore(repo, frozen)
                repeat(n) { repo.dao.putVersions(listOf(StudyPlanVersion("perf:$it", 7, 3, "{\"value\":1}", "preserved-undo"))) }
                val tableBytes=repo.dao.versions().sumOf { (it.description+it.undoJson).toByteArray().size }
                fullReads.set(0); idReads.set(0); writes.set(0)
                val elapsed = timed { repeat(n) { repo.putRecord("perf:$it", mapOf("value" to 2)) } }
                val retainedBytes=frozen.versions.sumOf { (it.description+it.undoJson).toByteArray().size }
                println("RECORD_BATCH count=$n elapsedMs=$elapsed fullReads=${fullReads.get()} idReads=${idReads.get()} versionWrites=${writes.get()} initialTableTextBytes=$tableBytes fullReadRetainedTextLowerBound=${fullReads.get().toLong()*retainedBytes} targetReadTextBytes=${idReads.get()*25}")
                if(InstrumentationRegistry.getArguments().getString("indexedWrites")=="true") {
                    assertEquals(0, fullReads.get())
                    assertEquals(n, idReads.get())
                    assertEquals("preserved-undo", db.openHelper.readableDatabase.query("SELECT undoJson FROM StudyPlanVersion WHERE id = 'perf:0'").use { c -> c.moveToFirst(); c.getString(0) })
                }
                assertEquals(n, repo.dao.versions().count { it.id.startsWith("perf:") && it.description==repo.gson.toJson(mapOf("value" to 2)) })
            }
            db.openHelper.readableDatabase.query("EXPLAIN QUERY PLAN SELECT * FROM StudyPlanVersion WHERE id = 'replan-undo'").use { c ->
                while(c.moveToNext()) println("RECORD_PLAN ${c.getString(3)}")
            }
        } finally { db.close() }
    }

    @Test fun installedArchiveFingerprint() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val repo=app.repository
        val s=repo.snapshot()
        val bytes=repo.gson.toJson(s).toByteArray()
        val sha=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
        println("INSTALLED_ARCHIVE sha256=$sha bytes=${bytes.size} tasks=${s.tasks.size} rows=${s.versions.size} textBytes=${s.versions.sumOf{(it.description+it.undoJson).toByteArray().size}}")
    }

    @Test fun backgroundFlowUsesTheSameArchiveAndCoalescesUnchangedPolls() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.settings.edit { p ->
            p[booleanPreferencesKey("roast-rollover")]=true
            p[booleanPreferencesKey("roastNotifications")]=true
            p[intPreferencesKey("rolloverMinute")]=420
        }
        val db=database()
        val repo=Repository(app,db)
        try {
            val bytes=fixture.readBytes()
            val frozen=repo.gson.fromJson(String(bytes,Charsets.UTF_8),StudySnapshot::class.java)
            println("FLOW_ARCHIVE sha256=${MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){ "%02x".format(it) }} tasks=${frozen.tasks.size} rows=${frozen.versions.size}")
            val rounds=InstrumentationRegistry.getArguments().getString("rounds")?.toInt() ?: 3
            repeat(rounds) { round ->
                restore(repo,frozen)
                val captures=AtomicInteger()
                repo.scheduleRefresher.afterCapture={captures.incrementAndGet();Unit}
                fullReads.set(0);idReads.set(0)
                val init=timed {repo.initialize()}
                val screen=timed {repo.snapshot()}
                val work=timed {assertEquals(ScheduleRefreshResult.APPLIED,repo.refreshSchedule(now=now,clock={now}))}
                val reads=fullReads.get();val singles=idReads.get()
                val polls=(1..20).map { n -> timed {assertEquals(ScheduleRefreshResult.UNCHANGED,repo.refreshSchedule(now=now.plusSeconds(n.toLong()),clock={now.plusSeconds(n.toLong())}))} }
                assertEquals(1,captures.get())
                println("BACKGROUND_FLOW round=${round+1} libraryReadyWorkMs=${init+screen} backgroundMs=$work mainFullReads=$reads mainIdReads=$singles unchangedPolls=${polls.size} pollMaxMs=${polls.maxOrNull()} projections=${captures.get()}")
            }
        } finally {repo.scheduleRefresher.afterCapture=null;db.close()}
    }

    private suspend fun timed(block: suspend () -> Unit): Long {
        val start=SystemClock.elapsedRealtime(); block(); return SystemClock.elapsedRealtime()-start
    }

    private suspend fun restore(repo: Repository, s: StudySnapshot) {
        repo.db.clearAllTables()
        repo.db.withTransaction {
            s.profiles.forEach { repo.dao.put(it) }; s.goals.forEach { repo.dao.put(it) }
            repo.dao.putSubjects(s.subjects); repo.dao.putNodes(s.nodes)
            repo.dao.putTasks(s.tasks); repo.dao.putAssignments(s.assignments)
            repo.dao.putSessions(s.sessions); repo.dao.putImages(s.images)
            repo.dao.putAttempts(s.attempts); repo.dao.putWrong(s.wrong)
            repo.dao.putReviews(s.reviews); repo.dao.putMastery(s.mastery)
            repo.dao.putCourses(s.courses); repo.dao.putAvailability(s.availability)
            repo.dao.putReflections(s.reflections); repo.dao.putExams(s.exams); repo.dao.putVersions(s.versions)
        }
    }
}
