package cn.yanxu.study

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

/** Fixture uses APIs present in 1.6.0 so the same test APK can seed before upgrading. */
class Upgrade170DeviceTest {
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private val file get()=File(app.getExternalFilesDir(null),"upgrade-170.json")
    @Test fun seed160()=runBlocking{
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish") && InstrumentationRegistry.getArguments().getString("upgrade170")=="seed")
        DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
        app.database.clearAllTables();val repo=app.repository;repo.initialize()
        val s=repo.snapshot();repo.saveProfile(s.profile.copy(onboarded=true),s.goal.copy(school="1.7覆盖升级验证"))
        val today=LocalDate.now()
        val t=LearningTask("upgrade170","math-008",today.minusDays(1).toString(),"已完成的纸书练习",25,"升级",status="等待复习",steps=31,note="原笔记保留")
        repo.dao.putTasks(listOf(t));repo.saveSession(t,"upgrade170-session",600)
        repo.putRecord("book-progress:${t.nodeId}",BookProgress(t.nodeId,book="张宇基础30讲",edition="2027版",locator="第2讲第2段",nextExercise="8",completedUnits=2))
        repo.putRecord("confirmed-day:${t.date}",ConfirmedDay(t.date,listOf(t.id)))
        val source=File(app.cacheDir,"upgrade170.cpp").apply{writeText("int main(){return 0;}")}
        repo.attach(t.id,Uri.fromFile(source),"升级前代码",false,true);source.delete()
        val qs=(1..5).map{QuizQuestion("upgrade170-$it","2+3等于？",listOf("2","3","4","5"),listOf(3),"2与3相加为5。")}
        val q=QuizResult(questions=qs,selections=qs.map{it.answers},independence=0,submittedAt=System.currentTimeMillis())
        repo.dao.putAttempts(listOf(PracticeAttempt("upgrade170-attempt",t.id,t.nodeId,t.date,100,0,"知识点小测",QuizResult.PREFIX+repo.gson.toJson(q))))
        val manual=LearningTask("upgrade170-manual","cs-118",today.plusDays(1).toString(),"手动固定任务",15,"升级手动")
        repo.dao.putTasks(listOf(manual));repo.dao.putAssignments(listOf(TaskAssignment(manual.id,manual.id,manual.date,1140,1155,true)))
        file.writeText(repo.gson.toJson(repo.snapshot()))
        assertTrue(file.length()>0)
    }
    @Test fun verify170()=runBlocking{
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish") && InstrumentationRegistry.getArguments().getString("upgrade170")=="verify")
        val repo=app.repository;val old=repo.gson.fromJson(file.readText(),StudySnapshot::class.java)
        repo.initialize();repo.plan(LocalDate.now());val now=repo.snapshot()
        assertEquals(old.goal,now.goal)
        old.tasks.forEach{t->assertEquals(t,now.tasks.first{it.id==t.id})}
        assertEquals(old.sessions,now.sessions);assertEquals(old.images,now.images);assertEquals(old.attempts,now.attempts)
        assertEquals(old.progress("math-008"),now.progress("math-008"))
        assertEquals(old.assignments.first(),now.assignments.first{it.taskId=="upgrade170-manual"})
        now.images.forEach{assertTrue(File(repo.evidenceDir,it.fileName).readText().contains("main"))}
    }
}
