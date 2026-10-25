package cn.yanxu.study

import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.ui.StudyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.After
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue

class NavigationTest {
    @get:Rule val rule=createEmptyComposeRule()
    private var activity: ActivityScenario<MainActivity>?=null
    @Before fun freshEmulatorSession() {
        Assume.assumeTrue("UI reset is restricted to emulators",android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
        val app=ApplicationProvider.getApplicationContext<YanXuApp>()
        // 全新安装会弹系统通知授权，挡住 Compose 断言；测试环境先直接授权。
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        runBlocking(Dispatchers.IO){
            DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
            if(cn.yanxu.study.ui.StudyTimerService.task.value!=null || app.getSharedPreferences("study-timer",0).getString("task",null)!=null) {
                app.startService(android.content.Intent(app,cn.yanxu.study.ui.StudyTimerService::class.java).setAction("stop"))
                kotlinx.coroutines.withTimeout(10000){while(cn.yanxu.study.ui.StudyTimerService.task.value!=null || app.getSharedPreferences("study-timer",0).getString("task",null)!=null)kotlinx.coroutines.delay(50)}
            }
            app.database.clearAllTables()
            app.getSharedPreferences("study-timer", 0).edit().clear().commit()
            app.repository.initialize(includePersonalSchedule=false)
            app.repository.dao.putAvailability((1..7).map{cn.yanxu.study.data.StudyAvailability("nav-$it",it,0,1440)})
        }
        activity=ActivityScenario.launch(MainActivity::class.java)
    }
    @After fun closeActivity(){activity?.close()}
    @Test fun onboardingTimerNavigationAndTheme() {
        rule.waitUntil(30000){rule.onAllNodesWithText("研序 / YANXU").fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("研序 / YANXU").assertExists()
        rule.onNodeWithText("让准备，有序发生。").assertExists()
        rule.onNodeWithText("开始学习日期 YYYY-MM-DD").performTextReplacement(java.time.LocalDate.now().toString())
        rule.waitUntil(30000){rule.onAllNodes(hasText("继续") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("继续").performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()}
        try {rule.waitUntil(10000){rule.onAllNodesWithText("从你真正掌握的地方开始。").fetchSemanticsNodes().isNotEmpty()}}
        catch(e:Throwable){throw AssertionError(dumpRoots(),e)}
        listOf("先找到舒服的学习节奏。","给大学课程留出时间。","做一次轻量摸底。 ").forEach{title->
            rule.waitUntil(30000){rule.onAllNodes(hasText("继续") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("继续").performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()}
            rule.waitUntil(10000){rule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()}
        }
        // 输入夹具后显式收起IME，避免不同模拟器的实体键盘设置遮住真实触摸位置。
        activity?.onActivity { host ->
            host.currentFocus?.clearFocus()
            host.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .hideSoftInputFromWindow(host.window.decorView.windowToken, 0)
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) rule.waitUntil(5000) {
            var hidden = false
            activity?.onActivity { hidden = it.window.decorView.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) != true }
            hidden
        }
        rule.onNodeWithText("建立我的学习计划").performScrollTo().performClick()
        // 直接调用全程排程大约 56 秒。这里推进 Compose 时钟，让按钮里的协程真正开始，
        // 再等界面出现今日。120 秒仍没有就失败，并带上界面状态和库里的入学、任务数。
        // 两倍字号/横屏首页会隐藏宣传标题；AI入口在两种首页布局中都保留。
        val todayShown = waitForText("AI 助手", 120000)
        if (!todayShown) throw AssertionError("建立计划后 120 秒内没有回到今日。${planState()}\n"+dumpRoots())
        // 首页焦点卡不是数据库里的第一条。按与首页相同的当前计划、未完成、最早开始时间取任务。
        val task=runBlocking(Dispatchers.IO){ApplicationProvider.getApplicationContext<YanXuApp>().repository.snapshot().focusedTodayTask()}
        val heading=cn.yanxu.study.engine.StudyMaterials.focusHeading(task.customSource,task.title).first
        rule.onAllNodesWithText(heading).onFirst().performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(1000);rule.waitForIdle()
        // 同步修正（2.0.5）：F09 统一入口后，进入今天可执行任务即自动开始计时，
        // 任务页不再出现“开始专注”按钮；计时已激活的断言由下方“暂停专注”等待保留。
        try {
            rule.waitUntil(10000){rule.onAllNodesWithText("暂停专注").fetchSemanticsNodes().isNotEmpty()}
        } catch(e: Throwable) {
            val fd=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /sdcard/yanxu-timer-failure.png")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use{it.readBytes()}
            throw AssertionError("Focus timer did not activate:\n"+dumpRoots(),e)
        }
        rule.onNodeWithText("暂停专注").performSemanticsAction(SemanticsActions.OnClick){it()}
        rule.onNodeWithText("填结果").performSemanticsAction(SemanticsActions.OnClick){it()}
        scrollTo("全部独立完成")
        rule.onNodeWithText("全部独立完成").performClick()
        scrollTo("补充纸质学习记录（可选）")
        rule.onNodeWithText("补充纸质学习记录（可选）").performClick()
        scrollTo("学习产出 / 无照片说明")
        rule.onNodeWithText("学习产出 / 无照片说明").performTextReplacement("Paper practice checked")
        scrollTo("提交本次学习")
        rule.onNodeWithText("提交本次学习").performClick()
        rule.onNodeWithText("本次最后完成的题号（未做填0）").performTextReplacement("1")
        // 纸书任务还需要真实书签位置；不填会被产品正确拒绝，不能把拒绝当成通过。
        rule.onNodeWithText("下次接着读的章节 / 页码 / 段句").performTextReplacement("1.2 p22")
        rule.onNodeWithText("确认并完成").performClick()
        try {
            rule.waitUntil(60000){rule.onAllNodesWithText("学习已记录", substring = true).fetchSemanticsNodes().isNotEmpty()}
            val saved=runBlocking(Dispatchers.IO){ApplicationProvider.getApplicationContext<YanXuApp>().repository.snapshot()}
            assertTrue("完成后任务状态应记录为已完成或等待复习",saved.tasks.first{it.id==task.id}.status in setOf("已完成","等待复习"))
            assertTrue("完成应写入复习安排",saved.reviews.any{it.nodeId==task.nodeId && it.dueDate==java.time.LocalDate.now().plusDays(1).toString()})
        } catch(e: Throwable) {
            throw AssertionError("Learning result was not shown:\n"+dumpRoots(),e)
        }
        rule.onNodeWithContentDescription("返回").performClick()
        scrollTo("已完成")
        rule.onNodeWithText("已完成").performClick()
        rule.waitForIdle()
        scrollTo(task.title)
        rule.onNodeWithText(task.title).assertExists()
        scrollTo("未完成")
        rule.onNodeWithText("未完成").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(task.title).assertDoesNotExist()
        rule.onNodeWithText("全部").performClick()
        rule.onNodeWithText("计划",useUnmergedTree=false).performClick()
        openEntry("plan/manage");openEntry("plan/knowledge")
        rule.onNodeWithText("搜索知识点").assertExists()
        rule.onNodeWithText("搜索知识点").performTextReplacement("代数")
        goBack();goBack()
        openEntry("plan/manage");openEntry("plan/knowledge")
        rule.onNode(hasSetTextAction() and hasText("代数")).assertExists()
        goBack();goBack()
        rule.onNodeWithText("复盘").performClick();openEntry("review/report")
        scrollTo("每日有效学习时间")
        rule.onNodeWithText("每日有效学习时间").assertExists()
        goBack();rule.onNodeWithText("计划").performClick()
        openEntry("plan/manage");openEntry("plan/knowledge")
        rule.onNode(hasSetTextAction() and hasText("代数")).assertExists()
        goBack();goBack();rule.onNodeWithText("复盘").performClick()
        openEntry("review/daily")
        scrollTo("今天真正理解了什么？")
        rule.onNodeWithText("今天真正理解了什么？").performTextReplacement("一次独立练习")
        goBack();openEntry("review/report");goBack();openEntry("review/daily")
        scrollTo("今天真正理解了什么？")
        rule.onNode(hasSetTextAction() and hasText("一次独立练习")).assertExists()
        goBack();rule.onNodeWithText("我的").performClick();openEntry("me/theme")
        scrollTo("深色");rule.onNodeWithText("深色").performClick()
        goBack();rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasTestTag("entry:me/profile"));rule.onNodeWithTag("entry:me/profile").assertExists()
    }
    private fun goBack(){rule.onNodeWithContentDescription("返回").performClick();rule.waitForIdle()}
    private fun openEntry(route:String) {
        val target=hasTestTag("entry:$route")
        rule.waitUntil(15000){rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().indices.reversed().any{i->runCatching{rule.onAllNodes(hasScrollToIndexAction())[i].performScrollToNode(target)}.isSuccess} || rule.onAllNodes(target).fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithTag("entry:$route").performClick();rule.waitForIdle()
    }
    private fun waitForText(text: String, timeoutMs: Long): Boolean {
        val started = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - started < timeoutMs) {
            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
            if (runCatching { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)) return true
            Thread.sleep(500)
        }
        return false
    }

    private fun planState(): String {
        val ui = StringBuilder()
        activity?.onActivity { host ->
            val vm = ViewModelProvider(host)[StudyViewModel::class.java]
            val snapshot = vm.state.value
            ui.append("busy=${vm.busy.value} message=${vm.message.value} uiOnboarded=${snapshot?.profile?.onboarded} uiTasks=${snapshot?.tasks?.size}")
        }
        val db = runBlocking(Dispatchers.IO) {
            val snapshot = ApplicationProvider.getApplicationContext<YanXuApp>().repository.snapshot()
            "dbOnboarded=${snapshot.profile.onboarded} dbTasks=${snapshot.tasks.size} horizon=${snapshot.versions.any { it.id == FoundationHorizon.RECORD }}"
        }
        return "$ui $db"
    }

    private fun scrollTo(text: String) {
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
    }

    /** 页面含 Dialog 时会有多个 root；失败信息要把每个都打印出来，不能因 onRoot 歧义掩盖真实断言。 */
    private fun dumpRoots(): String {
        val roots=rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        return (0 until roots.size).joinToString("\n---\n"){i->rule.onAllNodes(isRoot())[i].printToString(Int.MAX_VALUE)}
    }
}
