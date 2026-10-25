package cn.yanxu.study

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyTimerService
import cn.yanxu.study.ui.StudyViewModel
import java.io.File
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*

/** Host kills this owned process after READY, then verifies the restored UI without instrumentation. */
class UiEntryProcessDeathDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    @Test(timeout=90000) fun seedOpenNotePageForRealProcessDeath() {
        DeviceGuard.requireOwnedEmulator()
        require(InstrumentationRegistry.getArguments().getString("processDeath")=="seed")
        val app=ApplicationProvider.getApplicationContext<YanXuApp>()
        runBlocking(Dispatchers.IO){
            if(StudyTimerService.task.value!=null || app.getSharedPreferences("study-timer",0).getString("task",null)!=null){
                app.startService(Intent(app,StudyTimerService::class.java).setAction("stop"))
                withTimeout(10000){while(StudyTimerService.task.value!=null || app.getSharedPreferences("study-timer",0).getString("task",null)!=null)delay(50)}
            }
            val frozen=app.repository.gson.fromJson(File(app.filesDir,"ui-entry-fixture-full.json").readText(),StudySnapshot::class.java)
            app.database.clearAllTables();app.database.withTransaction{copySnapshot(frozen,app.repository.dao)}
        }
        val scenario=ActivityScenario.launch<MainActivity>(Intent(app,MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK,"ui-entry-task"))
        rule.waitUntil(60000){rule.onAllNodesWithTag("destination:task/{id}").fetchSemanticsNodes().isNotEmpty()}
        rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasTestTag("entry:task/ui-entry-task/notes"))
        rule.onNodeWithTag("entry:task/ui-entry-task/notes").performClick()
        rule.waitUntil(15000){rule.onAllNodesWithText("错因 / 学习笔记").fetchSemanticsNodes().isNotEmpty()}
        val draft="进程重建草稿 α：核对边界"
        rule.onNodeWithText("错因 / 学习笔记").performTextReplacement(draft)
        lateinit var vm:StudyViewModel
        scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java];it.window.insetsController?.hide(android.view.WindowInsets.Type.ime())}
        rule.waitUntil(10000){runBlocking(Dispatchers.IO){app.repository.snapshot().record<String>("task-note-draft:ui-entry-task")==draft}}
        scenario.onActivity{vm.pauseTimer()}
        rule.waitUntil(10000){vm.timerTask.value==null}
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.executeShellCommand("input keyevent KEYCODE_HOME").use{android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use{input->input.readBytes()}}
        rule.waitUntil(10000){scenario.state==androidx.lifecycle.Lifecycle.State.CREATED}
        File(app.cacheDir,"ui-entry-process-ready.json").writeText(app.repository.gson.toJson(mapOf("pid" to android.os.Process.myPid(),"draft" to draft,"task" to "ui-entry-task")))
        println("UI_PROCESS_READY pid=${android.os.Process.myPid()} draftReadback=1/1 backgroundSavedState=1/1")
        Thread.sleep(60000)
        fail("Host must kill the owned process after READY; a timeout is not a pass")
    }
}
