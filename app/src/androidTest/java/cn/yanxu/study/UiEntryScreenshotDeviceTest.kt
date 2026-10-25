package cn.yanxu.study

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyViewModel
import cn.yanxu.study.ui.settings
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Real activity screenshots; frozen synthetic archives shared by before/after runs. */
class UiEntryScreenshotDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private val args=InstrumentationRegistry.getArguments()
    private val phase get()=args.getString("screenshotPhase") ?: "after"
    private val before get()=phase.startsWith("before")
    private fun shell(cmd:String)=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).let {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { s -> s.readBytes() }
    }
    private fun tap(text:String,substring:Boolean=false) {
        val m=hasText(text,substring=substring) and hasClickAction()
        rule.waitUntil(15000){
            rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().indices.reversed().any { i ->
                runCatching {rule.onAllNodes(hasScrollToIndexAction())[i].performScrollToNode(m)}.isSuccess
            } || rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
        }
        val n=rule.onAllNodes(m).onLast();runCatching {n.performScrollTo()};n.performClick();rule.waitForIdle()
    }
    private fun top(text:String) {
        repeat(6){
            if(rule.onAllNodesWithContentDescription("返回").fetchSemanticsNodes().isNotEmpty()){
                shell("input keyevent KEYCODE_BACK");rule.waitForIdle();return@repeat
            }
            val navigation=rule.onAllNodes(hasText(text) and hasClickAction())
            if(navigation.fetchSemanticsNodes().isNotEmpty()){
                navigation.onLast().assertIsDisplayed().performClick();rule.waitForIdle();return
            }
            shell("input keyevent KEYCODE_BACK");rule.waitForIdle()
        }
        error("top destination missing: $text")
    }
    private fun shot(name:String) {
        rule.waitForIdle()
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(300,5000)
        // Compose semantics can precede the surface frame returned by UiAutomation.
        // Allow the real renderer to present the settled page before capturing pixels.
        android.os.SystemClock.sleep(1000)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val file=File(app.cacheDir,"ui-entry-screenshots/$phase/$name.png")
        require(!file.exists()){ "retain existing screenshot $name" }
        file.parentFile!!.mkdirs()
        val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        assertNotNull(bitmap)
        file.outputStream().use {assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))};bitmap.recycle()
        println("UI_SCREENSHOT phase=$phase name=$name bytes=${file.length()}")
    }
    private fun seed(records:Boolean)=runBlocking(Dispatchers.IO) {
        val repo=app.repository
        val timer=app.getSharedPreferences("study-timer",0)
        if(timer.getString("task",null)!=null || cn.yanxu.study.ui.StudyTimerService.task.value!=null) {
            app.startService(android.content.Intent(app,cn.yanxu.study.ui.StudyTimerService::class.java).setAction("stop"))
            withTimeout(10000){while(timer.getString("task",null)!=null || cn.yanxu.study.ui.StudyTimerService.task.value!=null)delay(50)}
        }
        val file=File(app.filesDir,"ui-entry-fixture-${if(records)"full" else "empty"}.json")
        if(before && !file.exists()) {
            app.database.clearAllTables();repo.initialize(includePersonalSchedule=false)
            val s=repo.snapshot();val day=LocalDate.now().toString()
            repo.dao.put(s.profile.copy(onboarded=true,startDate=day))
            repo.dao.putAvailability((1..7).map {StudyAvailability("ui-$it",it,420,1320)})
            val task=LearningTask("ui-entry-task","cpp-067",day,"界面验收学习任务",25,note="合成学习记录，不含私人数据")
            repo.dao.putTasks(listOf(task));repo.putRecord("task-identity:${task.id}",TaskIdentity("manual"))
            if(records) {
                repo.dao.putSessions(listOf(LearningSession("ui-entry-session",task.id,day,120,7)))
                repo.dao.putAttempts(listOf(PracticeAttempt("ui-entry-attempt",task.id,task.nodeId,day,80,0)))
                repo.dao.putWrong(listOf(WrongQuestion("ui-entry-wrong",task.id,task.nodeId,null,"概念理解","合成错因：混淆条件","核对定义与条件后重新作答",day)))
                repo.dao.putReflections(listOf(DailyReflection(day,"合成理解记录","合成困难记录","明天核对条件")))
            }
            file.writeText(repo.gson.toJson(repo.snapshot()))
        }
        require(file.isFile){"before fixture missing"}
        val frozen=repo.gson.fromJson(file.readText(),StudySnapshot::class.java)
        app.database.clearAllTables();app.database.withTransaction {copySnapshot(frozen,repo.dao)}
    }
    @Test fun captureEveryRequestedPageAndDisplayMode() {
        DeviceGuard.requireOwnedEmulator()
        shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        var count=0
        try {
            val modes=buildList {
                for(records in listOf(false,true))for(dark in listOf(false,true))for(large in listOf(false,true))add(listOf(records,dark,large,false))
                for(dark in listOf(false,true))add(listOf(true,dark,true,true))
            }
            modes.forEach { (records,dark,large,landscape) ->
                seed(records)
                runBlocking {app.settings.edit {it[stringPreferencesKey("theme")]=if(dark)"dark" else "light";it[booleanPreferencesKey("roastNotifications")]=false}}
                shell("settings put system font_scale ${if(large)"1.6" else "1.0"}")
                val key="${if(records)"full" else "empty"}-${if(dark)"dark" else "light"}-${if(large)"large" else "normal"}-${if(landscape)"land" else "port"}"
                val intent=android.content.Intent(app,MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                    scenario.onActivity {it.requestedOrientation=if(landscape)ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}
                    rule.waitUntil(60000){rule.onAllNodesWithText("我的").fetchSemanticsNodes().isNotEmpty()}
                    top("今日")
                    rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(0)
                    rule.onAllNodesWithText("研序",substring=true).onFirst().assertIsDisplayed()
                    if(!before){
                        rule.onNodeWithTag("focus-task-title",useUnmergedTree=true).assertIsDisplayed()
                        rule.onNodeWithTag("focus-task-primary").assertIsDisplayed()
                    }
                    shot("$key-today");count++
                    top("计划");shot("$key-plan");count++
                    top("复盘");shot("$key-review");count++
                    top("我的");shot("$key-me");count++
                    tap("学习工具");shot("$key-hub");count++
                    top("我的");tap(if(before)"编辑目标与规划规则" else "目标与学习规则")
                    rule.waitUntil(15000){rule.onAllNodes(hasText("目标院校") and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()}
                    rule.onNode(hasText("目标院校") and hasSetTextAction()).assertIsDisplayed()
                    shot("$key-settings");count++
                    if(records && !large && !landscape){
                        rule.onNodeWithText("目标院校").performClick()
                        rule.waitUntil(5000){var shown=false;scenario.onActivity {shown=it.window.decorView.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime())==true};shown}
                        shot("$key-keyboard");count++
                        scenario.onActivity {it.window.insetsController?.hide(android.view.WindowInsets.Type.ime())}
                    }
                    top("复盘");tap("错题与复习")
                    if(records){
                        if(before){
                            // The old nested scrollers can leave this button below the landscape viewport.
                            // Open its real accessibility action so the baseline captures the detail itself.
                            val detail=hasText("原题/作答/订正") and hasClickAction()
                            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(detail)
                            rule.onNode(detail).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){assertTrue(it())}
                            rule.waitForIdle()
                        }
                        else {
                            tap("错题本")
                            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasTestTag("wrong-row:ui-entry-wrong"))
                            rule.onNodeWithTag("wrong-row:ui-entry-wrong").performClick()
                            tap("原题 / 我的作答 / 订正")
                        }
                    }
                    else if(!before)tap("错题本")
                    if(records){
                        rule.waitUntil(15000){rule.onAllNodesWithText("原题 / 我的作答 / 订正").fetchSemanticsNodes().any{!it.config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick)}}
                        rule.onAllNodesWithText("原题 / 我的作答 / 订正").onFirst().assertIsDisplayed()
                    }
                    shot("$key-${if(records)"wrong-detail" else "wrong-empty"}");count++
                }
            }
            assertEquals(72,count)
            println("UI_SCREENSHOT_COVERAGE read=$count expected=72 missing=0 phase=$phase")
        } finally {shell("settings put system font_scale 1.0")}
    }
    @Test fun captureAdditionalTaskLayouts() {
        DeviceGuard.requireOwnedEmulator();require(!before){"additional pages belong to the candidate"}
        shell("settings put secure show_ime_with_hard_keyboard 1")
        var count=0
        try {
            listOf(listOf(false,false,false),listOf(true,false,false),listOf(true,true,false),listOf(true,true,true)).forEach{(dark,large,landscape)->
                seed(true)
                runBlocking{app.settings.edit{it[stringPreferencesKey("theme")]=if(dark)"dark" else "light";it[booleanPreferencesKey("privacyMask")]=false;it[booleanPreferencesKey("roastNotifications")]=false}}
                shell("settings put system font_scale ${if(large)"1.6" else "1.0"}")
                val key="extra-${if(dark)"dark" else "light"}-${if(large)"large" else "normal"}-${if(landscape)"land" else "port"}"
                val intent=android.content.Intent(app,MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK,"ui-entry-task").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                ActivityScenario.launch<MainActivity>(intent).use{scenario->
                    scenario.onActivity{it.requestedOrientation=if(landscape)ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}
                    fun page(route:String){rule.waitUntil(60000){rule.onAllNodesWithTag("destination:$route").fetchSemanticsNodes().isNotEmpty()};rule.waitForIdle()}
                    fun entry(part:String){val tag="entry:task/ui-entry-task/$part";rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasTestTag(tag));rule.onNodeWithTag(tag).performClick();page("task/{id}/$part")}
                    fun back(){rule.onNodeWithContentDescription("返回").performClick();page("task/{id}")}
                    page("task/{id}");shot("$key-task");count++
                    entry("notes");shot("$key-notes");count++
                    if(!large && !landscape){
                        rule.onNodeWithText("错因 / 学习笔记").performClick()
                        rule.waitUntil(5000){var visible=false;scenario.onActivity{visible=it.window.decorView.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime())==true};visible}
                        shot("$key-note-keyboard");count++
                    }
                    back();entry("photos");shot("$key-photos");count++
                    back();entry("bookmarks");shot("$key-bookmarks");count++
                }
            }
            assertEquals(18,count);println("UI_EXTRA_SCREENSHOT_COVERAGE read=$count expected=18 missing=0 phase=$phase")
        } finally{shell("settings put system font_scale 1.0")}
    }
}
