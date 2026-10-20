package cn.yanxu.study

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

/** Run each stage explicitly on its corresponding installed APK. */
class UpgradeContinuityDeviceTest {
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private val seedFile get()=File(app.getExternalFilesDir(null),"upgrade-seed.json")
    @Test fun seedVersion150()=runBlocking {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish") && InstrumentationRegistry.getArguments().getString("upgradeStage")=="seed")
        DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
        app.database.clearAllTables()
        val repo=app.repository;repo.initialize()
        var s=repo.snapshot();repo.saveProfile(s.profile.copy(startDate=LocalDate.now().toString(),onboarded=true),s.goal.copy(school="升级保留测试"))
        repo.plan(LocalDate.now());s=repo.snapshot()
        val t=s.tasks.first{it.nodeId=="math-008" && it.date==LocalDate.now().toString()}
        repo.saveSession(t,"upgrade-session",300)
        val file=File(app.cacheDir,"upgrade-photo.jpg")
        val bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888)
        file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)};bitmap.recycle()
        repo.attach(t.id,Uri.fromFile(file),"升级前的纸质练习",false)
        repo.complete(t,40,1,"","基础","低分但已完成")
        val q=(1..5).map{QuizQuestion("upgrade-$it","1+1是多少？",listOf("1","2","3","4"),listOf(1),"两个一相加得到二。")}
        val result=QuizResult(questions=q,selections=q.mapIndexed{i,item->if(i<2)item.answers else listOf(0)},independence=1,submittedAt=System.currentTimeMillis())
        repo.dao.putAttempts(listOf(PracticeAttempt("quiz:${t.id}",t.id,t.nodeId,LocalDate.now().toString(),40,1,"知识点小测",QuizResult.PREFIX+repo.gson.toJson(result))))
        val date=LocalDate.now().plusDays(1)
        val slot=Planner.freeSlots(repo.snapshot(),date).first{it.duration>=15}
        val manual=LearningTask("upgrade-manual","cs-118",date.toString(),"王道第1章手动任务",15,"自定义",customSource="王道计网第1章第3题")
        repo.dao.putTasks(listOf(manual));repo.dao.putAssignments(listOf(TaskAssignment(manual.id,manual.id,manual.date,slot.start,slot.start+15,true)))
        seedFile.writeText(repo.gson.toJson(repo.snapshot()))
        assertEquals("需要巩固",repo.snapshot().tasks.first{it.id==t.id}.status)
    }
    @Test fun verifyVersion160()=runBlocking {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish") && InstrumentationRegistry.getArguments().getString("upgradeStage")=="verify")
        val repo=app.repository
        val old=repo.gson.fromJson(seedFile.readText(),StudySnapshot::class.java)
        repo.initialize();repo.plan(LocalDate.now())
        val s=repo.snapshot();val previous=old.tasks.first{it.status=="需要巩固"}
        val current=s.tasks.first{it.id==previous.id}
        assertEquals(previous.date,current.date);assertEquals(previous.minutes,current.minutes)
        assertTrue(current.finished());assertEquals(previous.note,current.note)
        assertEquals(old.goal,s.goal)
        assertEquals(old.sessions,s.sessions);assertEquals(old.images,s.images);assertEquals(old.attempts,s.attempts)
        s.images.forEach{assertTrue(File(repo.evidenceDir,it.fileName).isFile)}
        assertEquals(40,repo.quizResult(s.attempts.first{it.mode=="知识点小测"})!!.accuracy)
        assertEquals(old.tasks.first{it.id=="upgrade-manual"},s.tasks.first{it.id=="upgrade-manual"})
        assertEquals(old.assignments.first{it.taskId=="upgrade-manual"},s.assignments.first{it.taskId=="upgrade-manual"})
    }
}
