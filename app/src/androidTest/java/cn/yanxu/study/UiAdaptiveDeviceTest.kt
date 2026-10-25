package cn.yanxu.study

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.datastore.preferences.core.*
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizQuestion
import cn.yanxu.study.ui.StudyViewModel
import cn.yanxu.study.ui.settings
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipFile
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Same synthetic bytes and controlled clock for baseline/candidate comparison. */
class UiAdaptiveDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private val args=InstrumentationRegistry.getArguments()
    private val phase get()=args.getString("densityPhase") ?: "after"
    private val before get()=phase.startsWith("before")
    private val normal="独立验证输入边界与两组测试"
    private val issue="核对编译运行与输入输出"
    private val completed="已完成：关系模型复习"
    private fun shell(cmd:String):String=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).let{
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use{s->String(s.readBytes())}
    }
    private fun stopTimer()=runBlocking(Dispatchers.IO){
        app.startService(Intent(app,cn.yanxu.study.ui.StudyTimerService::class.java).setAction("stop"))
        withTimeout(10000){while(cn.yanxu.study.ui.StudyTimerService.task.value!=null)delay(50)}
    }
    private fun seed(empty:Boolean=false)=runBlocking(Dispatchers.IO){
        DeviceGuard.requireOwnedEmulator();stopTimer();shell("su 0 date 102509302026.00")
        val repo=app.repository
        val file=File(app.filesDir,"adaptive-fixture-${if(empty)"empty" else "full"}.json")
        if(before && !file.exists()){
            app.database.clearAllTables();repo.initialize(includePersonalSchedule=false)
            val day=LocalDate.now();val tomorrow=day.plusDays(1).toString()
            repo.dao.put(repo.snapshot().profile.copy(onboarded=true,startDate=if(empty)day.plusDays(30).toString() else day.toString()))
            repo.dao.putAvailability((1..7).map{StudyAvailability("density-$it",it,420,1320)})
            if(!empty){
                val source="书籍：合成测试材料\n章节：输入边界\n今天只读：核对输入范围与边界条件\n今天只做：独立验证两组边界输入\n教学正文："+"材料正文必须可读，但不应挤占学习首屏。".repeat(16)
                val tasks=listOf(
                    LearningTask("density-normal","math-001",day.toString(),normal,25,customSource=source),
                    LearningTask("density-issue","cpp-067",day.toString(),issue,10,customSource=source),
                    LearningTask("density-long","cpp-069",day.toString(),"长标题：逐项核对边界、测试条件与异常输入，比较两种解法并记录实际依据，不让文字挡住进入详情的操作",30),
                    LearningTask("density-done","cs-081",tomorrow,completed,20,status="已完成",steps=31),
                    LearningTask("density-missing","cpp-068",tomorrow,"缺材料：核对真实学习范围",25),
                    LearningTask("density-outside","math-001",day.plusDays(14).toString(),"范围外任务不得混入近14天",25)
                )
                assertTrue("Every fixture node must exist",tasks.all{t->repo.snapshot().nodes.any{it.id==t.nodeId}})
                repo.dao.putTasks(tasks)
                repo.dao.putAssignments(tasks.mapIndexed{i,t->TaskAssignment(t.id,t.id,t.date,10+i*40,10+i*40+t.minutes,true)})
                tasks.forEach{repo.putRecord("task-identity:${it.id}",TaskIdentity("manual"))}
                repo.dao.putSessions(listOf(LearningSession("density-session","density-done",tomorrow,120,1)))
                repo.putRecord("task-note-draft:density-normal","进程恢复草稿 α：核对边界")
                repo.bindTaskQuiz("density-normal",(0..4).map{QuizQuestion("density-q$it","合成边界题 $it",listOf("正确边界","错误甲","错误乙","错误丙"),listOf(0),"合成边界解释",coversCurrent=true)},objective="输入边界")
                repo.putRecord("last-external-backup",0L)
            }
            file.writeText(repo.gson.toJson(repo.snapshot()))
        }
        require(file.isFile){"Capture the baseline first: ${file.name}"}
        val frozen=repo.gson.fromJson(file.readText(),StudySnapshot::class.java)
        app.database.clearAllTables();app.database.withTransaction{copySnapshot(frozen,repo.dao)}
    }
    private fun waitPage(route:String){
        // 顶层页面要等底部导航出现：那说明快照已加载、NavHost 已建立；只看 destination 标签会在加载态就放行。
        val destination=when {route=="today/more"->"today/more?date={date}";route.startsWith("task/")->route.replace(Regex("^task/[^/]+"),"task/{id}");else->route}
        val topRoute=route in setOf("today","plan","review","me")
        rule.waitUntil(60000){
            runCatching {
                rule.onAllNodesWithTag("destination:$destination").fetchSemanticsNodes().isNotEmpty() &&
                (!topRoute || rule.onAllNodesWithTag("bottom-navigation").fetchSemanticsNodes().isNotEmpty())
            }.getOrDefault(false)
        }
        rule.waitForIdle()
    }
    private fun top(label:String,route:String){
        val m=hasText(label) and hasAnyAncestor(hasTestTag("bottom-navigation"))
        rule.waitUntil(60000){rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()}
        rule.onNode(m).performClick();waitPage(route)
    }
    private fun find(text:String){
        rule.waitUntil(15000){rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().indices.reversed().any{i->runCatching{rule.onAllNodes(hasScrollToIndexAction())[i].performScrollToNode(hasText(text,substring=true))}.isSuccess} || rule.onAllNodesWithText(text,substring=true).fetchSemanticsNodes().isNotEmpty()}
    }
    private fun click(text:String){
        find(text)
        val m=hasText(text) and hasClickAction() and !hasSetTextAction()
        rule.waitUntil(15000){rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()}
        val n=rule.onNode(m);runCatching{n.performScrollTo()};n.assertIsDisplayed().performClick();rule.waitForIdle()
    }
    private fun entry(route:String){val m=hasTestTag("entry:$route");if(rule.onAllNodes(m).fetchSemanticsNodes().isEmpty())rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(m);runCatching{rule.onNodeWithTag("entry:$route").performScrollTo()};rule.onNodeWithTag("entry:$route").performClick();waitPage(route)}
    private fun launch(task:String?=null,land:Boolean=false):ActivityScenario<MainActivity>{
        // 桌面卡片入口必须显式置空：Activity 上如果留着旧的 widgetTask intent，重建时会带着它去跳转。
        val intent=Intent(app,MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_WIDGET_TASK,"")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return ActivityScenario.launch<MainActivity>(intent).also{scenario->
            scenario.onActivity{it.requestedOrientation=if(land)ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}
            waitPage("today")
            rule.waitUntil(180000){var ready=false;scenario.onActivity{activity->val vm=ViewModelProvider(activity)[StudyViewModel::class.java];ready=vm.state.value!=null && !vm.busy.value && !vm.scheduleUpdating.value};ready}
            rule.waitForIdle()
            if(task!=null){top("计划","plan");click(if(task=="density-normal")normal else issue);waitPage("task/{id}")}
            scenario.onActivity{ViewModelProvider(it)[StudyViewModel::class.java].pauseTimer()}
            rule.waitForIdle();SystemClock.sleep(500)
            rule.waitUntil(10000){cn.yanxu.study.ui.StudyTimerService.task.value==null}
        }
    }
    private fun assertPrimaryInset(scenario:ActivityScenario<MainActivity>) {
        rule.onNodeWithTag("task-primary").assertIsDisplayed()
        val bottom=rule.onNodeWithTag("task-primary").fetchSemanticsNode().boundsInRoot.bottom
        var safeBottom=0
        scenario.onActivity { activity->
            val decor=activity.window.decorView
            val inset=androidx.core.view.ViewCompat.getRootWindowInsets(decor)?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            safeBottom=decor.height-inset
        }
        assertTrue("Primary bottom=$bottom, safeBottom=$safeBottom",bottom<=safeBottom+1)
    }
    private fun shot(name:String){
        shell("su 0 date 102509302026.00");rule.waitForIdle();SystemClock.sleep(1000);InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val file=File(app.cacheDir,"adaptive-screenshots/$phase/$name.png");require(!file.exists()){file.name};file.parentFile!!.mkdirs()
        val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot();assertNotNull(bitmap)
        file.outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))};bitmap.recycle()
        println("DENSITY_SHOT phase=$phase name=$name bytes=${file.length()}")
    }
    @Test fun captureAdaptiveScreens() {
        val extrasOnly=args.getString("adaptiveScope")=="extras"
        DeviceGuard.requireOwnedEmulator();var count=if(extrasOnly)48 else 0
        val directory=File(app.cacheDir,"adaptive-screenshots/$phase")
        if(!extrasOnly && directory.exists())require(directory.deleteRecursively())
        if(extrasOnly)directory.listFiles()?.filter{it.name.startsWith("extra-") || it.name.startsWith("empty-") || it.name.startsWith("done-")}?.forEach{require(it.delete())}
        try {
            if(!extrasOnly)for(dark in listOf(false,true)) for(large in listOf(false,true)) for(land in listOf(false,true)) {
                val key="${if(dark)"dark" else "light"}-${if(large)"large" else "normal"}-${if(land)"land" else "port"}"
                seed();runBlocking{app.settings.edit{it[stringPreferencesKey("theme")]=if(dark)"dark" else "light";it[booleanPreferencesKey("privacyMask")]=false;it[booleanPreferencesKey("roastNotifications")]=false}}
                shell("settings put system font_scale ${if(large)"1.6" else "1.0"}")
                launch(land=land).use {
                    shot("$key-today");count++
                    if(!before && !large && !land){rule.onNodeWithTag("focus-task-title",useUnmergedTree=true).assertIsDisplayed();rule.onNodeWithText(issue,useUnmergedTree=true).assertIsDisplayed()}
                    entry("today/more");shot("$key-more");count++
                    shell("input keyevent KEYCODE_BACK");waitPage("today")
                    top("计划","plan")
                    if(!before && large && land){
                        rule.onNodeWithText(normal,useUnmergedTree=true).assertIsDisplayed()
                        val height=rule.onNodeWithTag("bottom-navigation").fetchSemanticsNode().boundsInRoot.height/app.resources.displayMetrics.density
                        assertTrue("Bottom navigation height=$height dp",height<=112f)
                    }
                    shot("$key-plan");count++
                    entry("plan/manage");shot("$key-manage");count++
                }
                launch("density-normal",land).use { scenario->if(!before)assertPrimaryInset(scenario);shot("$key-task-normal");count++ }
                launch("density-issue",land).use { scenario->if(!before)assertPrimaryInset(scenario);shot("$key-task-issue");count++ }
            }
            for(dark in listOf(false,true)) {
                seed();runBlocking{app.settings.edit{it[stringPreferencesKey("theme")]=if(dark)"dark" else "light"}}
                shell("settings put system font_scale ${if(dark)"1.6" else "1.0"}")
                launch().use { scenario->
                    top("计划","plan");click("长标题：逐项核对边界、测试条件与异常输入，比较两种解法并记录实际依据，不让文字挡住进入详情的操作");waitPage("task/{id}")
                    scenario.onActivity{ViewModelProvider(it)[StudyViewModel::class.java].pauseTimer()}
                    shot("extra-${if(dark)"dark-large" else "light-normal"}-long");count++
                }
                launch().use {
                    top("计划","plan");entry("plan/manage");find("全程计划")
                    shot("extra-${if(dark)"dark-large" else "light-normal"}-functions");count++
                }
                seed();launch().use { scenario->
                    scenario.onActivity{activity->val vm=ViewModelProvider(activity)[StudyViewModel::class.java];vm.enterTaskForStudy(vm.state.value!!.tasks.first{it.id=="density-normal"})}
                    rule.waitUntil(10000){cn.yanxu.study.ui.StudyTimerService.task.value=="density-normal"}
                    shot("extra-${if(dark)"dark-large" else "light-normal"}-timer");count++
                    top("计划","plan");click(normal);waitPage("task/{id}")
                    shot("extra-${if(dark)"dark-large" else "light-normal"}-task-timer");count++
                    scenario.onActivity{ViewModelProvider(it)[StudyViewModel::class.java].pauseTimer()}
                    click("学习笔记");waitPage("task/{id}/notes")
                    rule.onNode(hasSetTextAction()).performClick()
                    shot("extra-${if(dark)"dark-large" else "light-normal"}-keyboard");count++
                }
                seed(true);launch().use {
                    click("回到今天")
                    rule.onNodeWithText("给今天留一点余地").assertExists()
                    shot("empty-${if(dark)"dark-large" else "light-normal"}-today");count++
                    top("计划","plan");shot("empty-${if(dark)"dark-large" else "light-normal"}-plan");count++
                }
                seed();launch().use {
                    runBlocking{val repo=app.repository;val tasks=repo.snapshot().tasks.filter{it.date==LocalDate.now().toString()};repo.dao.putTasks(tasks.map{it.copy(status="已完成",steps=31)})}
                    rule.waitUntil(15000){rule.onAllNodesWithText("今天已完成").fetchSemanticsNodes().isNotEmpty()}
                    shot("done-${if(dark)"dark-large" else "light-normal"}-today");count++
                }
            }
            assertEquals(64,count);println("ADAPTIVE_SCREENSHOTS read=$count expected=64 missing=0 phase=$phase")
        } finally {shell("settings put system font_scale 1.0");stopTimer()}
    }
    @Test fun planRowsOpenExistingDetailsAndRetainState(){
        seed();launch().use{scenario->
            top("计划","plan")
            rule.onNodeWithText("范围外任务不得混入近14天").assertDoesNotExist()
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(0)
            rule.onAllNodesWithText("材料正文必须可读",substring=true).assertCountEquals(0)
            click(normal);waitPage("task/{id}")
            rule.onNodeWithText("本步动作").assertIsDisplayed()
            click("教材与材料详情");find("材料正文必须可读")
            scenario.recreate();waitPage("task/{id}");find("材料正文必须可读")
            shell("input keyevent KEYCODE_BACK");waitPage("plan");find(completed)
            rule.onAllNodesWithText("已完成",substring=true).onFirst().assertExists()
            val anchor=rule.onNodeWithText(completed,useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.top
            click(completed);waitPage("task/{id}");scenario.recreate();waitPage("task/{id}")
            shell("input keyevent KEYCODE_BACK");waitPage("plan")
            rule.onNodeWithText(completed,useUnmergedTree=true).assertIsDisplayed()
            assertEquals(anchor,rule.onNodeWithText(completed,useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.top,2f)
            println("DENSITY_NAV read=6 expected=6 missing=0")
        }
    }
    @Test fun exportEntryAndArchiveKeepLearningData(){
        seed();launch().use{
            rule.onAllNodesWithTag("entry:me/backup-export").assertCountEquals(0)
            top("我的","me");entry("me/backup-export");rule.onNodeWithText("导出完整 ZIP 备份").assertIsDisplayed()
            val repo=app.repository;val file=File(app.cacheDir,"density-export.zip")
            val original=runBlocking{repo.snapshot()};runBlocking{BackupManager(repo).export(Uri.fromFile(file))}
            ZipFile(file).use{zip->
                val bundle=repo.gson.fromJson(zip.getInputStream(zip.getEntry("data.json")).bufferedReader().readText(),BackupBundle::class.java)
                val protected=original.tasks.filter{it.id.startsWith("density-")}
                assertEquals(6,protected.size);assertEquals(protected,bundle.data.tasks.filter{it.id.startsWith("density-")})
                assertEquals(original.record<String>("task-note-draft:density-normal"),bundle.data.record<String>("task-note-draft:density-normal"))
                assertNotNull(zip.getEntry("checksums.json"));assertNotNull(zip.getEntry("preferences.json"))
            }
            assertTrue(runBlocking{repo.snapshot().record<Long>("last-external-backup") ?: 0L}>0)
            println("DENSITY_EXPORT tasks=6/6 note=1/1 zipEntries=3/3 missing=0")
            shell("input keyevent KEYCODE_BACK");waitPage("me");top("今日","today")
        }
    }
    @Test fun navigationMenusAndDraftsSurviveRecreation() {
        seed();launch().use { scenario->
            val initial=runBlocking{app.repository.snapshot()}
            for((label,route) in listOf("计划" to "plan","复盘" to "review","我的" to "me","今日" to "today")) {
                top(label,route);scenario.recreate();waitPage(route)
                assertNull(cn.yanxu.study.ui.StudyTimerService.task.value)
            }
            top("计划","plan");entry("plan/manage")
            for(route in listOf("me/program","plan/knowledge","plan/curriculum","plan/horizon")) {
                entry(route);scenario.recreate();waitPage(route)
                shell("input keyevent KEYCODE_BACK");waitPage("plan/manage");rule.onNodeWithTag("entry:$route").assertIsDisplayed()
            }
            val unchanged=runBlocking{app.repository.snapshot()}
            assertEquals(initial.tasks,unchanged.tasks);assertEquals(initial.assignments,unchanged.assignments)
            assertEquals(initial.attempts,unchanged.attempts);assertEquals(initial.sessions,unchanged.sessions)
            assertEquals(initial.versions,unchanged.versions)
            assertEquals("Navigation must not mutate the learning archive",initial,unchanged)
            assertNull(cn.yanxu.study.ui.StudyTimerService.task.value)
            shell("input keyevent KEYCODE_BACK");waitPage("plan");top("今日","today")
            rule.onNodeWithTag("focus-task-primary").performTouchInput{click()};waitPage("task/{id}")
            rule.waitUntil(10000){cn.yanxu.study.ui.StudyTimerService.task.value=="density-normal"}
            scenario.onActivity{ViewModelProvider(it)[StudyViewModel::class.java].pauseTimer()}
            shell("input keyevent KEYCODE_BACK");waitPage("today");top("计划","plan");click(normal);waitPage("task/{id}")
            rule.waitUntil(10000){cn.yanxu.study.ui.StudyTimerService.task.value=="density-normal"}
            scenario.onActivity{ViewModelProvider(it)[StudyViewModel::class.java].pauseTimer()}
            find("学习辅助 · 书签、AI 与工具");click("学习辅助 · 书签、AI 与工具")
            entry("task/density-normal/bookmarks");shell("input keyevent KEYCODE_BACK");waitPage("task/{id}")
            // Open the existing notes route through its existing task footer entry.
            find("学习笔记")
            click("学习笔记");waitPage("task/{id}/notes")
            val draft="本轮合成草稿：边界与恢复 α"
            rule.onNode(hasSetTextAction()).performTextReplacement(draft)
            rule.waitUntil(15000){runBlocking{app.repository.snapshot().record<String>("task-note-draft:density-normal")==draft}}
            scenario.recreate();waitPage("task/{id}/notes");rule.onNode(hasSetTextAction()).assertTextContains(draft)
            shell("input keyevent KEYCODE_BACK");rule.waitForIdle()
            if(rule.onAllNodesWithTag("destination:task/{id}/notes").fetchSemanticsNodes().isNotEmpty())shell("input keyevent KEYCODE_BACK")
            waitPage("task/{id}")
            assertEquals(draft,runBlocking{app.repository.snapshot().record<String>("task-note-draft:density-normal")})
            println("ADAPTIVE_NAV tabs=4 routes=4 draftRestored=true")
        }
    }

    @Test fun keyboardEvidenceWithVisibleIme() {
        DeviceGuard.requireOwnedEmulator()
        val original=shell("settings get secure show_ime_with_hard_keyboard").trim()
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            for(dark in listOf(false,true)) {
                seed();runBlocking{app.settings.edit{it[stringPreferencesKey("theme")]=if(dark)"dark" else "light"}}
                shell("settings put system font_scale ${if(dark)"1.6" else "1.0"}")
                launch("density-normal").use { scenario->
                    click("学习笔记");waitPage("task/{id}/notes")
                    rule.onNode(hasSetTextAction()).performClick()
                    scenario.onActivity { activity->
                        val view=activity.window.decorView.findFocus()
                        if(view!=null)(activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(view,android.view.inputmethod.InputMethodManager.SHOW_FORCED)
                    }
                    rule.waitUntil(15000){
                        var height=0f
                        scenario.onActivity{activity->height=(androidx.core.view.ViewCompat.getRootWindowInsets(activity.window.decorView)?.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime())?.bottom ?: 0)/activity.resources.displayMetrics.density}
                        height>=160f && shell("dumpsys input_method").contains("mInputShown=true")
                    }
                    val name="extra-${if(dark)"dark-large" else "light-normal"}-keyboard"
                    val file=File(app.cacheDir,"adaptive-screenshots/$phase/$name.png");if(file.exists())require(file.delete())
                    shot(name)
                }
            }
        } finally {
            if(original=="null")shell("settings delete secure show_ime_with_hard_keyboard") else shell("settings put secure show_ime_with_hard_keyboard $original")
            shell("settings put system font_scale 1.0");stopTimer()
        }
    }

}
