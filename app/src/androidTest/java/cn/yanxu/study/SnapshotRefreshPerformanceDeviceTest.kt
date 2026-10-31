package cn.yanxu.study

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModelStore
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyViewModel
import cn.yanxu.study.ui.settings
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** 同 AVD/时钟/构建类型/操作；三个预热、十个正式样本。总读时长包含 Room 事务等待。 */
class SnapshotRefreshPerformanceDeviceTest {
    @Test fun writeCommittedDuringReadIsNotLostAndSaveCallbackWaitsForState()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val app=ApplicationProvider.getApplicationContext<YanXuApp>()
        val repo=app.repository
        app.database.clearAllTables();repo.initialize(false)
        repo.dao.put(repo.snapshot().profile.copy(onboarded=true))
        val store=ViewModelStore()
        val vm=withContext(Dispatchers.Main){StudyViewModel(app).also{store.put("race",it)}}
        val captured=CountDownLatch(1);val release=CountDownLatch(1)
        try {
            withTimeout(60_000){while(vm.state.value==null || vm.busy.value || vm.scheduleUpdating.value)delay(25)}
            delay(500)
            val first=AtomicBoolean(true)
            repo.snapshotReadObserver={if(first.compareAndSet(true,false)){captured.countDown();check(release.await(15,TimeUnit.SECONDS))}}
            val done=CompletableDeferred<String?>()
            withContext(Dispatchers.Main){vm.actResult({repo.putRecord("race-save",1)}){done.complete(it)}}
            assertTrue(captured.await(15,TimeUnit.SECONDS));assertFalse(done.isCompleted)
            repo.putRecord("race-save",2) // 快照已经读完、尚未发布时，模拟后台提交。
            repo.snapshotReadObserver=null;release.countDown()
            assertNull(withTimeout(15_000){done.await()})
            withTimeout(15_000){while(vm.state.value?.record<Int>("race-save")!=2)delay(25)}
            val second=CompletableDeferred<String?>()
            withContext(Dispatchers.Main){vm.actResult({repo.putRecord("race-save",3)}){second.complete(it)}}
            assertNull(withTimeout(15_000){second.await()});assertEquals(3,vm.state.value!!.record<Int>("race-save"))
        } finally {repo.snapshotReadObserver=null;release.countDown();withContext(Dispatchers.Main){store.clear()}}
    }

    @Test fun fixedSmallAndLongArchives() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val app=ApplicationProvider.getApplicationContext<YanXuApp>()
        val repo=app.repository
        val phase=InstrumentationRegistry.getArguments().getString("perfPhase") ?: "unspecified"
        app.settings.edit{it[booleanPreferencesKey("roast-rollover")]=false;it[booleanPreferencesKey("reminders")]=false}
        for(rows in listOf(20,3000)) {
            val archive=File(app.getExternalFilesDir(null),"reliability-20261031/perf-$rows.json")
            if(!archive.exists()) {
                app.database.clearAllTables();repo.initialize(false)
                val s=repo.snapshot()
                repo.dao.put(s.profile.copy(onboarded=true,startDate="2026-10-31"))
                repo.dao.putVersions((0 until rows).map{StudyPlanVersion("perf-archive:$it",1,1,"{\"text\":\"${"已保存的合成学习记录".repeat(100)}\"}")})
                archive.parentFile!!.mkdirs();archive.writeText(repo.gson.toJson(repo.snapshot()))
            }
            val frozen=repo.gson.fromJson(archive.readText(),StudySnapshot::class.java)
            app.database.clearAllTables()
            app.database.withTransaction {
                val d=repo.dao
                frozen.profiles.forEach{d.put(it)};frozen.goals.forEach{d.put(it)}
                d.putSubjects(frozen.subjects);d.putNodes(frozen.nodes);d.putTasks(frozen.tasks);d.putAssignments(frozen.assignments)
                d.putSessions(frozen.sessions);d.putImages(frozen.images);d.putAttempts(frozen.attempts);d.putWrong(frozen.wrong)
                d.putReviews(frozen.reviews);d.putMastery(frozen.mastery);d.putCourses(frozen.courses);d.putAvailability(frozen.availability)
                d.putReflections(frozen.reflections);d.putExams(frozen.exams);d.putVersions(frozen.versions)
            }
            val archiveSha=BackupLimits.sha256(archive)
            val store=ViewModelStore()
            val vm=withContext(Dispatchers.Main){StudyViewModel(app).also{store.put("perf",it)}}
            try {
                withTimeout(120_000){while(vm.state.value==null || vm.busy.value || vm.scheduleUpdating.value)delay(50)}
                delay(1500)
                val samples=mutableListOf<Map<String,Any>>()
                repeat(13){i->
                    val reads=ConcurrentLinkedQueue<Long>()
                    repo.snapshotReadObserver={reads.add(it)}
                    val start=System.nanoTime()
                    val done=CompletableDeferred<String?>()
                    withContext(Dispatchers.Main){vm.actResult({repo.putRecord("perf-save",i)}){done.complete(it)}}
                    assertNull(withTimeout(60_000){done.await()})
                    val saveMs=(System.nanoTime()-start)/1e6
                    delay(700) // 固定失效合并观察窗，不计入保存响应时长。
                    repo.snapshotReadObserver=null
                    assertEquals(i,vm.state.value!!.record<Int>("perf-save"))
                    val snapStart=System.nanoTime();val snap=repo.snapshot();val snapshotMs=(System.nanoTime()-snapStart)/1e6
                    assertEquals(rows,snap.versions.count{it.id.startsWith("perf-archive:")})
                    samples+=mapOf("sample" to i,"warmup" to (i<3),"saveToStateMs" to saveMs,"readsIn700ms" to reads.size,"readMs" to reads.map{it/1e6},"standaloneSnapshotMs" to snapshotMs)
                }
                val out=File(app.getExternalFilesDir(null),"reliability-20261031/perf-$phase-$rows-results.json")
                val buildType=if(app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)"debug" else "release"
                out.writeText(repo.gson.toJson(mapOf("phase" to phase,"buildType" to buildType,"sdk" to android.os.Build.VERSION.SDK_INT,"archiveSha256" to archiveSha,"archiveBytes" to archive.length(),"archiveRows" to rows,"warmup" to 3,"expected" to 10,"read" to samples.count{it["warmup"]==false},"omitted" to 0,"samples" to samples)))
                println("SNAPSHOT_PERF phase=$phase rows=$rows read=10 expected=10 omitted=0 file=${out.name} archiveSha256=$archiveSha")
            } finally {repo.snapshotReadObserver=null;withContext(Dispatchers.Main){store.clear()}}
        }
    }
}
