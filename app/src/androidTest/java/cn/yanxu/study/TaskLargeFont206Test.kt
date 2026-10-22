package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * R02：2× 字号下真实任务页的布局。
 *
 * 宿主是应用自己的 MainActivity，从桌面卡片入口打开刚写入的任务。
 * ui-test-manifest 的 ComponentActivity 在测试包进程里，release 上启动会跨进程失败，
 * 任务页根本没画出来；MainActivity 自己的 setContent 也不能再被测试规则覆盖。
 * 不缩小字号、不隐藏主操作。
 */
@RunWith(AndroidJUnit4::class)
class TaskLargeFont206Test {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var task: LearningTask

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        val repo = app.repository
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = LocalDate.now().toString()), s.goal)
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("lf-$it", it, 0, 1440) })
        task = LearningTask("r7:${LocalDate.now()}:math-008:理解", "math-008", LocalDate.now().toString(),
            "数列极限 · 理解", 30, "理解")
        repo.dao.putTasks(listOf(task))
        repo.bindScheduledQuizzes(listOf(task))
        assertEquals(5, taskQuiz(repo.snapshot(), task).questions.size)
    }

    @After fun restoreDevice() {
        shell("settings put system font_scale 1.0")
        shell("settings put system user_rotation 0")
        shell("settings put system accelerometer_rotation 0")
    }

    private fun shell(cmd: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).close()
    }

    private fun capture(name: String) {
        rule.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        android.os.SystemClock.sleep(300)
        val dir = app.getExternalFilesDir(null)!!
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        File(dir, "layout206-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        File(dir, "layout206-$name.txt").writeText(rule.onRoot().printToString(Int.MAX_VALUE))
    }

    private fun openTask() {
        val intent = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK, task.id)
        ActivityScenario.launch<MainActivity>(intent)
        rule.waitUntil(30000) { rule.onAllNodesWithText("本步动作").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun taskPageAtTwoTimesFontKeepsActionAndContentReachable() {
        shell("settings put system font_scale 2.0")
        android.os.SystemClock.sleep(800)
        openTask()
        rule.onNodeWithText("本步动作").assertExists()
        rule.onNodeWithText("本步小测").assertExists()
        val fill = rule.onNodeWithText("填结果")
        fill.assertIsDisplayed()
        val h = fill.fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue("填写结果按钮高度不足：${h}dp", h >= 44f)
        capture("task-font20")
    }

    /** 横屏走系统旋转，首屏先出现任务和本步动作。 */
    @Test fun landscapeTaskPageKeepsTaskAndActionOnFirstScreen() {
        shell("settings put system font_scale 1.0")
        shell("settings put system accelerometer_rotation 0")
        shell("settings put system user_rotation 1")
        android.os.SystemClock.sleep(1200)
        openTask()
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val limit = metrics.heightPixels.toFloat()
        val action = rule.onNodeWithText("本步动作").fetchSemanticsNode().boundsInRoot
        assertTrue("横屏首屏应看到本步动作：$action / ${metrics.heightPixels}px", action.top >= 0 && action.bottom <= limit)
        val quiz = rule.onNodeWithText("本步小测").fetchSemanticsNode().boundsInRoot
        assertTrue("横屏首屏应看到本步小测：$quiz / ${metrics.heightPixels}px", quiz.top < limit)
        rule.onNodeWithText("数列极限 · 理解").assertExists()
        capture("task-landscape")
    }
}
