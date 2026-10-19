package cn.yanxu.study

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AppReliability1714DeviceTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private val day=LocalDate.now()
    private val task=LearningTask("reliability1714","cs-118",day.toString(),"时间修正测试",25)
    private lateinit var databaseName:String

    @Before fun setup()=runBlocking {
        Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
        databaseName="reliability1714-${UUID.randomUUID()}.db"
        db=Room.databaseBuilder(context,StudyDatabase::class.java,databaseName).build()
        repo=Repository(context,db);repo.initialize(false)
        val state=repo.snapshot()
        repo.saveProfile(state.profile.copy(onboarded=true,startDate=day.toString()),state.goal)
        repo.dao.putTasks(listOf(task,task.copy(id="other1714",nodeId="cs-119")));Unit
    }
    @After fun cleanup(){if(::db.isInitialized){db.close();context.deleteDatabase(databaseName)}}
    private fun sessions()=runBlocking{repo.dao.sessions().sortedBy{it.id}}

    @Test fun correctionReplacesOnlySelectedTaskAndDateAndDoesNotAccumulate()=runBlocking {
        repo.dao.putSessions(listOf(
            LearningSession("a",task.id,day.toString(),60,1),LearningSession("b",task.id,day.toString(),120,1),
            LearningSession("previous",task.id,day.minusDays(1).toString(),300,1),
            LearningSession("other","other1714",day.toString(),400,1)))
        repo.correctSessionTime(task.id,600,day)
        assertEquals(600L,sessions().filter{it.taskId==task.id && it.date==day.toString()}.sumOf{it.seconds})
        repo.correctSessionTime(task.id,900,day)
        assertEquals(900L,sessions().filter{it.taskId==task.id && it.date==day.toString()}.sumOf{it.seconds})
        assertEquals(300L,sessions().single{it.id=="previous"}.seconds)
        assertEquals(400L,sessions().single{it.id=="other"}.seconds)
        repo.correctSessionTime(task.id,0,day)
        assertEquals(0L,sessions().filter{it.taskId==task.id && it.date==day.toString()}.sumOf{it.seconds});Unit
    }

    @Test fun failureDuringReplacementRollsBackEarlierSessionClearing()=runBlocking {
        repo.dao.putSessions(listOf(LearningSession("original",task.id,day.toString(),600,1)))
        val before=sessions()
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_manual BEFORE INSERT ON LearningSession WHEN NEW.id LIKE 'manual:%' BEGIN SELECT RAISE(ABORT, 'injected write failure'); END")
        assertTrue(runCatching{repo.correctSessionTime(task.id,900,day)}.isFailure)
        assertEquals("不能在新值写入失败时留下已清零记录",before,sessions());Unit
    }

    @Test fun invalidCorrectionLeavesEveryOriginalRecordUnchanged()=runBlocking {
        repo.dao.putSessions(listOf(LearningSession("original",task.id,day.toString(),600,1)))
        val before=sessions()
        assertTrue(runCatching{repo.correctSessionTime(task.id,60,day.plusDays(1))}.isFailure)
        assertTrue(runCatching{repo.correctSessionTime(task.id,86401,day)}.isFailure)
        assertTrue(runCatching{repo.correctSessionTime("removed-task",60,day)}.isFailure)
        assertEquals(before,sessions());Unit
    }

    @Test fun missingAttachmentCannotDestroyPreviousBackup()=runBlocking {
        val destination=File(context.cacheDir,"kept-backup-${UUID.randomUUID()}.zip")
        val previous="previous backup bytes".toByteArray()
        destination.writeBytes(previous)
        try {
            repo.dao.putImages(listOf(EvidenceImage("missing",task.id,"missing-${UUID.randomUUID()}.jpg",1)))
            assertTrue(runCatching{BackupManager(repo).export(Uri.fromFile(destination))}.isFailure)
            assertArrayEquals(previous,destination.readBytes())
        } finally {destination.delete()};Unit
    }

    @Test fun verifiedFileBackupCanReplaceAndReadBack()=runBlocking {
        val destination=File(context.cacheDir,"new-backup-${UUID.randomUUID()}.zip")
        destination.writeText("old file")
        val manager=BackupManager(repo)
        try {
            manager.export(Uri.fromFile(destination),recordExport=false)
            val preview=manager.preview(Uri.fromFile(destination))
            try {assertTrue(preview.bundle.data.tasks.any{it.id==task.id})}
            finally {manager.discard(preview)}
        } finally {destination.delete()};Unit
    }
}
