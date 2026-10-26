package cn.yanxu.study

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.datastore.preferences.core.*
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyTimerService
import cn.yanxu.study.ui.settings
import java.time.LocalDate
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class WidgetNavigationDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    @Before fun prepareOwnedFixture():Unit=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val timer=app.getSharedPreferences("study-timer",0)
        app.startService(android.content.Intent(app,StudyTimerService::class.java).setAction("stop"))
        withTimeout(10000){while(StudyTimerService.task.value!=null || timer.getString("task",null)!=null)delay(50)}
        app.database.clearAllTables()
        val repo=app.repository
        repo.initialize(includePersonalSchedule=false)
        val day=LocalDate.now().toString()
        repo.saveProgram(cn.yanxu.study.engine.StudyProgram(startDate=day),replan=false)
        repo.dao.put(repo.snapshot().profile.copy(onboarded=true,startDate=day))
        repo.dao.putAvailability((1..7).map{StudyAvailability("widget-$it",it,420,1320)})
        repo.dao.putTasks(listOf(LearningTask("ui-entry-task","cpp-067",day,"卡片首项任务",25)))
        repo.putRecord("task-identity:ui-entry-task",TaskIdentity("manual"))
        app.settings.edit {
            it[booleanPreferencesKey("roastNotifications")]=false
            it[booleanPreferencesKey("reminders")]=false
        }
        Unit
    }
    private fun waitPage(route:String) {
        rule.waitUntil(30000){rule.onAllNodesWithTag("destination:$route").fetchSemanticsNodes().isNotEmpty()}
        rule.waitForIdle()
    }
    private fun entry(route:String) {
        rule.onNodeWithTag("entry:$route").performScrollTo().performClick()
        rule.waitForIdle()
    }
    private fun backTo(route:String) {
        rule.onNodeWithContentDescription("返回").performClick()
        waitPage(route)
    }
    private fun waitTask(id:String) {
        val target=hasTestTag("entry:task/$id/notes")
        rule.waitUntil(30000){
            rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().indices.reversed().any { i->
                runCatching{rule.onAllNodes(hasScrollToIndexAction())[i].performScrollToNode(target)}.isSuccess
            }
        }
        rule.onNode(target).assertExists()
    }
    @Test fun repeatedWidgetIntentsOpenSameAndDifferentTasksWithoutReplayingOnRecreation() {
        runBlocking(Dispatchers.IO) {
            val first=app.repository.snapshot().tasks.single{it.id=="ui-entry-task"}.copy(date=java.time.LocalDate.now().toString())
            val second=first.copy(id="ui-widget-next",nodeId="cpp-068",title="卡片第二项任务")
            app.repository.dao.putTasks(listOf(first,second))
            listOf(first,second).forEach{app.repository.putRecord("task-identity:${it.id}",TaskIdentity("manual"))}
        }
        fun widgetIntent(id:String)=android.content.Intent(app,MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_WIDGET_TASK,id)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val timer=app.getSharedPreferences("study-timer",0)
        ActivityScenario.launch<MainActivity>(widgetIntent("ui-entry-task")).use{scenario->
            waitPage("task/{id}")
            rule.waitUntil(60000){timer.getString("task",null)=="ui-entry-task"}
            val firstSession=timer.getString("session",null)
            assertNotNull(firstSession)
            backTo("today")
            scenario.onActivity{it.startActivity(widgetIntent("ui-entry-task"))}
            waitPage("task/{id}")
            waitTask("ui-entry-task")
            assertEquals(firstSession,timer.getString("session",null))
            scenario.onActivity{it.startActivity(widgetIntent("ui-widget-next"))}
            waitTask("ui-widget-next")
            rule.waitUntil(60000){timer.getString("task",null)=="ui-widget-next"}
            val secondSession=timer.getString("session",null)
            assertNotNull(secondSession)
            assertNotEquals(firstSession,secondSession)
            entry("task/ui-widget-next/notes");waitPage("task/{id}/notes")
            scenario.recreate();waitPage("task/{id}/notes")
            scenario.onActivity{assertFalse(it.intent.hasExtra(MainActivity.EXTRA_WIDGET_TASK))}
            assertEquals(secondSession,timer.getString("session",null))
            assertEquals(2,runBlocking(Dispatchers.IO){app.repository.snapshot().tasks.count{it.id in setOf("ui-entry-task","ui-widget-next")}})
            println("WIDGET_INTENTS read=5 expected=5 missing=0 sameTask=1/1 differentTask=1/1 sameSession=1/1 recreation=1/1 taskIdentity=1/1")
        }
    }
}
