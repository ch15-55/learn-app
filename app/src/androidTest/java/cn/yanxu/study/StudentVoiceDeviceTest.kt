package cn.yanxu.study

import android.app.NotificationManager
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.TaskRolloverWorker
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate
import java.util.UUID

class StudentVoiceDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private var originalPreferences:String?=null
    @Before fun emulatorOnly() {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        if(Build.VERSION.SDK_INT>=33)InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS").close()
        originalPreferences=runBlocking{app.repository.exportPreferences()}
        app.getSharedPreferences("motivation-history",0).edit().clear().commit()
    }
    @After fun restorePreferences(){originalPreferences?.let{runBlocking{app.repository.restorePreferences(it)}}}
    @Test fun twoHundredLinesNeverRepeatEvenAfterReopeningTheLibrary() {
        val name="test-voice-${UUID.randomUUID()}"
        try {
            var library=MotivationLibrary(app,name)
            Voice.entries.forEach{voice->
                assertEquals(100,library.size(voice));val seen=mutableSetOf<String>()
                repeat(100){
                    val line=library.next(voice)!!;assertTrue(seen.add(line.text))
                    library=MotivationLibrary(app,name)
                    assertEquals(line,library.current(voice))
                }
                assertNull(library.next(voice));assertEquals(0,library.current(voice)!!.remaining)
            }
        } finally {app.deleteSharedPreferences(name)}
    }
    @Test fun tapChangesBothVoicesAndNotificationOpensTheRoastScreen() {
        runBlocking(Dispatchers.IO) {
            DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
            app.database.clearAllTables();app.repository.initialize()
            val s=app.repository.snapshot();app.repository.saveProfile(s.profile.copy(startDate=LocalDate.now().toString(),onboarded=true),s.goal)
            app.repository.plan(LocalDate.now())
        }
        fun capture(name:String) {
            rule.waitForIdle();android.os.SystemClock.sleep(700)
            val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
            File(app.getExternalFilesDir(null),"$name.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(30000){rule.onAllNodesWithText("把今天，学扎实。").fetchSemanticsNodes().isNotEmpty()}
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("今日进度",substring=true))
            rule.onNodeWithText("今日进度",substring=true).performClick()
            val seen=mutableSetOf<String>()
            Voice.entries.forEach{voice->
                rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(voice.label))
                rule.onNodeWithText(voice.label).performClick()
                repeat(4) {
                    val before=app.repository.motivation.current(voice)!!.text
                    rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(before))
                    rule.onNodeWithText(before).performClick()
                    rule.waitUntil(5000){app.repository.motivation.current(voice)!!.text!=before}
                    assertTrue(seen.add(app.repository.motivation.current(voice)!!.text))
                }
                capture("voice-${voice.name.lowercase()}")
            }
            val line=app.repository.motivation.next(Voice.ROAST)!!.text
            assertTrue(TaskRolloverWorker.deliver(app,line,3))
            rule.waitUntil(10000){app.getSystemService(NotificationManager::class.java).activeNotifications.any{n->n.id==2}}
            val notification=app.getSystemService(NotificationManager::class.java).activeNotifications.single{n->n.id==2}.notification
            assertEquals(line,notification.extras.getString("android.text"))
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cmd statusbar expand-notifications").close()
            android.os.SystemClock.sleep(1000);capture("voice-notification")
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cmd statusbar collapse").close()
            notification.contentIntent.send()
            rule.waitUntil(10000){rule.onAllNodesWithText(line).fetchSemanticsNodes().isNotEmpty()}
        }
    }
}
