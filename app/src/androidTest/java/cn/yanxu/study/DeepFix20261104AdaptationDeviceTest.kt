package cn.yanxu.study

import android.content.Intent
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * 2026-11-04（deepseek-fix，EV-06）：
 * 不把“首屏未显示下方内容”自动当阻断。真实任务页在 2× 字号、横屏、360×640dp 小屏下
 * 滚到“本步小测”后必须完整可见、不被底部操作栏遮住，并真实可点“填结果”。
 * 小屏首页滚到筛选行后必须可点。截图只作辅助，断言以语义树与真实点击为准。
 */
@RunWith(AndroidJUnit4::class)
class DeepFix20261104AdaptationDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var task: LearningTask

    @Before fun setUp() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        val repo = app.repository
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = LocalDate.now().toString()), s.goal)
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("df-$it", it, 0, 1440) })
        task = LearningTask("df:adapt:${LocalDate.now()}:math-008:理解", "math-008", LocalDate.now().toString(),
            "数列极限 · 理解", 30, "理解")
        repo.dao.putTasks(listOf(task))
        repo.bindScheduledQuizzes(listOf(task))
        assertEquals(5, taskQuiz(repo.snapshot(), task).questions.size)
    }

    @After fun restoreDevice() {
        scenario?.close()
        shell("settings put system font_scale 1.0")
        shell("settings put system user_rotation 0")
        shell("settings put system accelerometer_rotation 0")
        shell("wm size reset")
        shell("wm density reset")
    }

    private fun shell(cmd: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).close()
    }

    private fun openTask() {
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_WIDGET_TASK, task.id))
        rule.waitUntil(30000) { rule.onAllNodesWithText("本步动作").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun scrollTo(text: String) {
        rule.waitForIdle()
        rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(text))
        rule.waitForIdle()
        SystemClock.sleep(200)
    }

    private fun assertQuizReachable() {
        scrollTo("本步小测")
        val quiz = rule.onNodeWithText("本步小测")
        quiz.assertIsDisplayed()
        val quizBounds = quiz.fetchSemanticsNode().boundsInRoot
        val action = rule.onNodeWithTag("task-primary").fetchSemanticsNode().boundsInRoot
        assertTrue("本步小测不能被底部操作栏遮住：quiz=$quizBounds action=$action",
            quizBounds.bottom <= action.top + 1f)
        val fill = rule.onNodeWithText("填结果")
        fill.assertIsDisplayed()
        fill.performClick()
        rule.waitForIdle()
        capture("adaptation-${SystemClock.uptimeMillis()}")
    }

    private fun capture(name: String) {
        val dir = app.getExternalFilesDir(null)!!
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        if (bmp != null) {
            File(dir, "deepfix-$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
        File(dir, "deepfix-$name.txt").writeText(rule.onRoot().printToString(Int.MAX_VALUE))
    }

    @Test fun twoTimesFontScrollReachesQuizAndBottomAction() {
        shell("settings put system font_scale 2.0")
        SystemClock.sleep(800)
        openTask()
        rule.onNodeWithText("本步动作").assertExists()
        assertQuizReachable()
    }

    @Test fun landscapeScrollReachesQuizAfterRealRotation() {
        shell("settings put system accelerometer_rotation 0")
        shell("settings put system user_rotation 1")
        SystemClock.sleep(1200)
        openTask()
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        assertTrue("横屏应真实生效：${metrics.widthPixels}x${metrics.heightPixels}", metrics.widthPixels > metrics.heightPixels)
        val action = rule.onNodeWithText("本步动作").fetchSemanticsNode().boundsInRoot
        assertTrue("横屏首屏应看到本步动作", action.top >= 0 && action.bottom <= metrics.heightPixels)
        assertQuizReachable()
    }

    @Test fun smallScreenHomeFilterRowIsReachableAndClickable() {
        shell("wm size 720x1280")
        shell("wm density 320")
        SystemClock.sleep(800)
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        rule.waitUntil(30000) { rule.onAllNodesWithText("学习清单").fetchSemanticsNodes().isNotEmpty() }
        scrollTo("未完成")
        val chip = rule.onAllNodesWithText("未完成").filter(hasClickAction()).onFirst()
        chip.assertIsDisplayed()
        chip.performClick()
        rule.waitForIdle()
        rule.onNodeWithText("学习清单").assertExists()
        capture("adaptation-small-home")
    }
}
