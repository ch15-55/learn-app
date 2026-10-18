package cn.yanxu.study

import android.content.Intent
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyTimerService
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

/** Explicit two-stage emulator-only test; the host reboots between stages. */
class RebootTimerDeviceTest {
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private val stage get()=InstrumentationRegistry.getArguments().getString("rebootTimer")
    private val receipt get()=File(app.getExternalFilesDir(null),"reboot-timer-seed.json")
    @Test fun seedRunningTimer()=runBlocking{
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish") && stage=="seed")
        val repo=app.repository;repo.initialize()
        val t=LearningTask("reboot-timer","math-008",LocalDate.now().toString(),"重启计时验证",25,"重启验证")
        repo.dao.putTasks(listOf(t))
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            scenario.onActivity{androidx.core.content.ContextCompat.startForegroundService(it,Intent(it,StudyTimerService::class.java).putExtra("task",t.id))}
            val deadline=System.currentTimeMillis()+15000
            while(repo.snapshot().sessions.filter{it.taskId==t.id}.sumOf{it.seconds}<5 && System.currentTimeMillis()<deadline)Thread.sleep(200)
            val s=repo.snapshot().sessions.filter{it.taskId==t.id}
            assertTrue(s.sumOf{it.seconds}>=5)
            receipt.writeText(repo.gson.toJson(s))
            assertTrue(app.getSharedPreferences("study-timer",0).contains("boot"))
        }
    }
    @Test fun verifyAfterRealEmulatorReboot()=runBlocking{
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish") && stage=="verify")
        val repo=app.repository
        val old=repo.gson.fromJson(receipt.readText(),Array<LearningSession>::class.java).toList()
        val savedBoot=app.getSharedPreferences("study-timer",0).getInt("boot",-2)
        val boot=android.provider.Settings.Global.getInt(app.contentResolver,android.provider.Settings.Global.BOOT_COUNT,-1)
        assertNotEquals(savedBoot,boot)
        ActivityScenario.launch(MainActivity::class.java).use{
            val deadline=System.currentTimeMillis()+15000
            while(app.getSharedPreferences("study-timer",0).contains("task") && System.currentTimeMillis()<deadline)Thread.sleep(100)
            assertFalse(app.getSharedPreferences("study-timer",0).contains("task"))
            assertNull(StudyTimerService.task.value)
            val actual=repo.snapshot().sessions.filter{s->s.taskId=="reboot-timer"}
            assertEquals(old.map{s->s.id}.toSet(),actual.map{s->s.id}.toSet())
            assertEquals(old.sumOf{s->s.seconds},actual.sumOf{s->s.seconds})
        }
    }
}
