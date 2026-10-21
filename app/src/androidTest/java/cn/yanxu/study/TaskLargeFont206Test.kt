package cn.yanxu.study

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import android.content.res.Configuration
import androidx.compose.ui.test.*
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyViewModel
import cn.yanxu.study.ui.TaskScreen
import cn.yanxu.study.ui.yanxuColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * R02：2× 字号下真实任务页的布局。
 * 用 Product composable + 真实 fontScale 渲染，不缩小字号、不隐藏主操作。
 */
@RunWith(AndroidJUnit4::class)
class TaskLargeFont206Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var task: LearningTask
    private lateinit var snapshot: StudySnapshot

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
        snapshot = repo.snapshot()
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

    @Test fun taskPageAtTwoTimesFontKeepsActionAndContentReachable() {
        val vm = StudyViewModel(app)
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
                MaterialTheme(colorScheme = yanxuColorScheme(false)) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize()) {
                            TaskScreen(vm, snapshot, task.id, onOpenTask = {}, onAskAi = {}, back = {})
                        }
                    }
                }
            }
        }
        // 首屏先出现任务、本步动作和小测。
        rule.onNodeWithText("本步动作").assertExists()
        rule.onNodeWithText("本步小测").assertExists()
        // 主操作在 2× 字号下仍单行显示，高度足够触控。
        val fill = rule.onNodeWithText("填结果")
        fill.assertIsDisplayed()
        val h = fill.fetchSemanticsNode().boundsInRoot.height / rule.density.density
        assertTrue("填写结果按钮高度不足：${h}dp", h >= 44f)
        capture("task-font20")
    }

    /** 横屏（矮屏）走同一套紧凑规则：首屏先出现任务和本步动作，而不是大片留白。 */
    @Test fun landscapeTaskPageKeepsTaskAndActionOnFirstScreen() {
        val vm = StudyViewModel(app)
        rule.setContent {
            val base = LocalConfiguration.current
            val landscape = Configuration(base).apply {
                screenWidthDp = 914
                screenHeightDp = 411
                orientation = Configuration.ORIENTATION_LANDSCAPE
            }
            CompositionLocalProvider(LocalConfiguration provides landscape) {
                MaterialTheme(colorScheme = yanxuColorScheme(false)) {
                    Surface(Modifier.fillMaxSize()) {
                        androidx.compose.foundation.layout.Box(Modifier.width(914.dp).height(411.dp)) {
                            TaskScreen(vm, snapshot, task.id, onOpenTask = {}, onAskAi = {}, back = {})
                        }
                    }
                }
            }
        }
        val limit = 411 * rule.density.density
        val action = rule.onNodeWithText("本步动作").fetchSemanticsNode().boundsInRoot
        assertTrue("横屏首屏应看到本步动作：$action / 411dp", action.top >= 0 && action.bottom <= limit)
        val quiz = rule.onNodeWithText("本步小测").fetchSemanticsNode().boundsInRoot
        assertTrue("横屏首屏应看到本步小测：$quiz / 411dp", quiz.top < limit)
        rule.onNodeWithText("数列极限 · 理解").assertExists()
        capture("task-landscape")
    }
}
