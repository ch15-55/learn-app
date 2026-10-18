package cn.yanxu.study

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.After
import org.junit.Assume
import org.junit.Rule
import org.junit.Test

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
            app.database.clearAllTables()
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
        catch(e:Throwable){throw AssertionError(rule.onRoot().printToString(),e)}
        listOf("先找到舒服的学习节奏。","给大学课程留出时间。","做一次轻量摸底。 ").forEach{title->
            rule.waitUntil(30000){rule.onAllNodes(hasText("继续") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        rule.onNodeWithText("继续").performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()}
            rule.waitUntil(10000){rule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()}
        }
        rule.onNodeWithText("建立我的学习计划").performScrollTo().performClick()
        rule.waitUntil(30000){rule.onAllNodesWithText("把今天，学扎实。").fetchSemanticsNodes().isNotEmpty()}
        val task=runBlocking(Dispatchers.IO){ApplicationProvider.getApplicationContext<YanXuApp>().repository.snapshot().tasks.first{it.date==java.time.LocalDate.now().toString() && it.kind=="理解"}}
        scrollTo(task.title)
        rule.onNodeWithText(task.title).performClick()
        rule.mainClock.advanceTimeBy(1000);rule.waitForIdle()
        rule.onNodeWithText("开始专注").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick){it()}
        try {
            rule.waitUntil(10000){rule.onAllNodesWithText("暂停专注").fetchSemanticsNodes().isNotEmpty()}
        } catch(e: Throwable) {
            val fd=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /sdcard/yanxu-timer-failure.png")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use{it.readBytes()}
            throw AssertionError("Focus timer did not activate:\n"+rule.onRoot().printToString(),e)
        }
        rule.onNodeWithText("暂停专注").performSemanticsAction(SemanticsActions.OnClick){it()}
        rule.onNodeWithText("填写学习结果").performSemanticsAction(SemanticsActions.OnClick){it()}
        scrollTo("全部独立完成")
        rule.onNodeWithText("全部独立完成").performClick()
        scrollTo("补充纸质学习记录（可选）")
        rule.onNodeWithText("补充纸质学习记录（可选）").performClick()
        scrollTo("学习产出 / 无照片说明")
        rule.onNodeWithText("学习产出 / 无照片说明").performTextReplacement("Paper practice checked")
        scrollTo("提交本次学习")
        rule.onNodeWithText("提交本次学习").performClick()
        rule.onNodeWithText("本次最后完成的题号（未做填0）").performTextReplacement("1")
        rule.onNodeWithText("确认并完成").performClick()
        val review="下次复习：${java.time.LocalDate.now().plusDays(1)} · 根据本次表现调整"
        try {
            rule.waitUntil(15000){rule.onAllNodesWithText(review).fetchSemanticsNodes().isNotEmpty()}
        } catch(e: Throwable) {
            throw AssertionError("Learning result was not shown:\n"+rule.onRoot().printToString(),e)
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
        rule.onNodeWithText("知识树").performClick()
        rule.onNodeWithText("搜索知识点").assertExists()
        rule.onNodeWithText("搜索知识点").performTextReplacement("代数")
        rule.onNodeWithText("周安排").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("知识树").performClick()
        rule.onNode(hasSetTextAction() and hasText("代数")).assertExists()
        rule.onNodeWithText("复盘").performClick()
        rule.onNodeWithText("每日有效学习时间").assertExists()
        rule.onNodeWithText("计划").performClick()
        rule.onNode(hasSetTextAction() and hasText("代数")).assertExists()
        rule.onNodeWithText("复盘").performClick()
        rule.onNodeWithText("每日复盘").performScrollTo().performClick()
        rule.onNodeWithText("今天真正理解了什么？").performTextReplacement("一次独立练习")
        rule.onNodeWithText("学习报告").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("每日复盘").performScrollTo().performClick()
        rule.onNode(hasSetTextAction() and hasText("一次独立练习")).assertExists()
        rule.onNodeWithText("我的").performClick()
        scrollTo("深色")
        rule.onNodeWithText("深色").performClick()
        scrollTo("我的学习档案")
        rule.onNodeWithText("我的学习档案").assertExists()
    }
    private fun scrollTo(text: String) {
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
    }
}
