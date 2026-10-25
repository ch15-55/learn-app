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

/** Owned synthetic archive; identical serialized inputs for the 27/28 screenshot comparison. */
class UiDensityDeviceTest {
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
        DeviceGuard.requireOwnedEmulator();stopTimer()
        val repo=app.repository
        val file=File(app.filesDir,"density-fixture-${if(empty)"empty" else "full"}.json")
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
        val topRoute=route in setOf("today","plan","review","me")
        rule.waitUntil(60000){
            rule.onAllNodesWithTag("destination:$route").fetchSemanticsNodes().isNotEmpty() &&
            (!topRoute || rule.onAllNodesWithTag("bottom-navigation").fetchSemanticsNodes().isNotEmpty())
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
    private fun entry(route:String){val m=hasTestTag("entry:$route");rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(m);rule.onNodeWithTag("entry:$route").performClick();waitPage(route)}
    private fun launch(task:String?=null,land:Boolean=false):ActivityScenario<MainActivity>{
        // 桌面卡片入口必须显式置空：Activity 上如果留着旧的 widgetTask intent，重建时会带着它去跳转。
        val intent=Intent(app,MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_WIDGET_TASK,"")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return ActivityScenario.launch<MainActivity>(intent).also{scenario->
            scenario.onActivity{it.requestedOrientation=if(land)ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}
            waitPage("today")
            if(task!=null){top("计划","plan");click(if(task=="density-normal")normal else issue);waitPage("task/{id}")}
            scenario.onActivity{ViewModelProvider(it)[StudyViewModel::class.java].pauseTimer()}
        }
    }
    private fun shot(name:String){
        rule.waitForIdle();SystemClock.sleep(1000);InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val file=File(app.cacheDir,"density-screenshots/$phase/$name.png");require(!file.exists()){file.name};file.parentFile!!.mkdirs()
        val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot();assertNotNull(bitmap)
        file.outputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))};bitmap.recycle()
        println("DENSITY_SHOT phase=$phase name=$name bytes=${file.length()}")
    }
    @Test fun captureThreePagesWithNormalAndExceptionalStates(){
        DeviceGuard.requireOwnedEmulator();var count=0
        // 同一相位要能重复采集：先清掉上一轮截图，否则文件名冲突会让采集假失败。
        File(app.cacheDir,"density-screenshots/$phase").deleteRecursively()
        try{
            for(mode in listOf(listOf(false,false,false),listOf(true,false,false),listOf(false,true,false),listOf(true,true,false),listOf(false,true,true),listOf(true,true,true))){
                val(dark,large,land)=mode;val key="${if(dark)"dark" else "light"}-${if(large)"large" else "normal"}-${if(land)"land" else "port"}"
                seed();runBlocking{app.settings.edit{it[stringPreferencesKey("theme")]=if(dark)"dark" else "light";it[booleanPreferencesKey("privacyMask")]=false;it[booleanPreferencesKey("roastNotifications")]=false}}
                shell("settings put system font_scale ${if(large)"1.6" else "1.0"}")
                launch(land=land).use{
                    shot("$key-today");count++
                    top("计划","plan");shot("$key-plan");count++
                    find(completed);shot("$key-plan-dates");count++
                }
                launch("density-normal",land).use{
                    shot("$key-task-normal");count++
                    if((!dark && !large && !land)||(dark && large && !land)){
                        if(!before)click("教材与材料详情")
                        shot("$key-material");count++
                    }
                }
                launch("density-issue",land).use{
                    shot("$key-task-issue");count++
                    if((!dark && !large && !land)||(dark && large && !land)){
                        if(!before)click("小测情况与处理说明")
                        shot("$key-issue-details");count++
                    }
                }
            }
            for(dark in listOf(false,true)){
                seed(true);runBlocking{app.settings.edit{it[stringPreferencesKey("theme")]=if(dark)"dark" else "light"}}
                shell("settings put system font_scale ${if(dark)"1.6" else "1.0"}")
                launch().use{top("计划","plan");rule.onNodeWithText("近 14 天还没有可显示的安排").assertIsDisplayed();shot("empty-${if(dark)"dark-large" else "light-normal"}-plan");count++}
            }
            assertEquals(36,count);println("DENSITY_SCREENSHOTS read=$count expected=36 missing=0 phase=$phase")
        }finally{shell("settings put system font_scale 1.0")}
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
}
