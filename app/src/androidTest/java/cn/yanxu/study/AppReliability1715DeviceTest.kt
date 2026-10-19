package cn.yanxu.study

import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** 事务和 FileProvider 协议。不是系统文件选择器里的手指操作。 */
@RunWith(AndroidJUnit4::class)
class AppReliability1715DeviceTest {
    private val context=ApplicationProvider.getApplicationContext<android.content.Context>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private lateinit var databaseName:String
    private val day=LocalDate.now()

    @Before fun setup()=runBlocking {
        assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
        databaseName="reliability1715-${UUID.randomUUID()}.db"
        db=Room.databaseBuilder(context,StudyDatabase::class.java,databaseName).build()
        repo=Repository(context,db)
        repo.initialize(false)
        val state=repo.snapshot()
        repo.saveProfile(state.profile.copy(onboarded=true,startDate=day.toString()),state.goal)
        Unit
    }

    private val started=System.currentTimeMillis()

    @After fun cleanup(){
        if(::db.isInitialized){db.close();context.deleteDatabase(databaseName)}
        File(context.filesDir,"exports").listFiles()?.filter{it.name.startsWith("probe1715-") || (isHeldExport(it) && it.lastModified()>=started-1000)}?.forEach{it.delete()}
    }

    private fun providerFile(name:String, bytes:ByteArray):Pair<File,Uri> {
        val file=File(context.filesDir,"exports/$name")
        file.parentFile!!.mkdirs()
        file.writeBytes(bytes)
        return file to FileProvider.getUriForFile(context,"${context.packageName}.files",file)
    }

    @Test fun occupiedProviderTargetIsNotTruncatedAndTheNewZipStaysInsideTheApp()=runBlocking {
        val previous="previous backup bytes".toByteArray()
        val (dest,uri)=providerFile("probe1715-kept-${UUID.randomUUID()}.zip",previous)
        val failure=runCatching{BackupManager(repo).export(uri)}.exceptionOrNull()
        assertNotNull(failure)
        val message=failure!!.message.orEmpty()
        assertTrue(message.contains("没有覆盖"))
        assertArrayEquals(previous,dest.readBytes())
        val heldName=Regex("「(yanxu-[^」]+)」").find(message)?.groupValues?.get(1)
        val held=File(context.filesDir,"exports/${heldName ?: ""}")
        assertTrue(held.isFile && held.length()>0 && isHeldExport(held))
    }

    @Test fun emptyProviderTargetReceivesTheZipAndDoesNotLeaveAnInternalCopy()=runBlocking {
        val (dest,uri)=providerFile("probe1715-empty-${UUID.randomUUID()}.zip",byteArrayOf())
        val before=File(context.filesDir,"exports").listFiles()?.count{isHeldExport(it)} ?: 0
        BackupManager(repo).export(uri,recordExport=false)
        val written=dest.readBytes()
        assertEquals('P'.code.toByte(),written[0])
        assertEquals('K'.code.toByte(),written[1])
        val after=File(context.filesDir,"exports").listFiles()?.count{isHeldExport(it)} ?: 0
        assertEquals(before,after)
    }

    @Test fun occupiedProgressTargetKeepsItsOldBytes()=runBlocking {
        val previous="{\"previous\":true}".toByteArray()
        val (dest,uri)=providerFile("probe1715-kept-${UUID.randomUUID()}.json",previous)
        val failure=runCatching{BackupManager(repo).exportProgress(uri)}.exceptionOrNull()
        assertNotNull(failure)
        assertArrayEquals(previous,dest.readBytes())
    }

    @Test fun secondScheduleRetryDoesNotChangeTasks()=runBlocking {
        repo.putRecord("schedule-retry",day.plusDays(1).toString())
        assertEquals("retried",repo.retryFailedSchedule(day))
        val after=repo.dao.tasks().map{Triple(it.id,it.date,it.minutes)}
        assertEquals("already-settled",repo.retryFailedSchedule(day))
        assertEquals(after,repo.dao.tasks().map{Triple(it.id,it.date,it.minutes)})
    }

    @Test fun correctThenUndoRestoresTheSingleCompletion()=runBlocking {
        val node=repo.dao.nodes().first{it.prerequisites.isBlank()}
        val task=LearningTask("deep1715-${UUID.randomUUID()}",node.id,day.toString(),"完成撤销",25)
        repo.dao.putTasks(listOf(task))
        repo.complete(task,40,1,"纸上做了","基础","笔记")
        val attempt=repo.dao.attempts().single{it.taskId==task.id}
        repo.correctCompletion(task.id,80,0,"基础","改成独立")
        assertEquals(80,repo.dao.attempts().single{it.id==attempt.id}.accuracy)
        assertEquals(1,repo.dao.attempts().count{it.taskId==task.id})
        repo.undoCompletion(task.id,"记错了")
        assertTrue(repo.dao.attempts().none{it.taskId==task.id})
        assertEquals("未开始",repo.dao.tasks().first{it.id==task.id}.status)
        assertTrue(repo.dao.mastery().none{it.nodeId==node.id})
        repo.complete(task,70,0,"纸上做了","基础","再记")
        assertEquals(1,repo.dao.attempts().count{it.taskId==task.id && it.mode=="基础"})
    }
}
