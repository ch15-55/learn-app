package cn.yanxu.study

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.ui.StudyTimerService
import cn.yanxu.study.ui.StudyViewModel
import cn.yanxu.study.ui.TaskScreen
import cn.yanxu.study.ui.TodayScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import java.io.File
import java.time.LocalDate

/** Isolated synthetic screens; real touches and clipboard, no schedule/model/hardware claims. */
class UsabilityFlowDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    @get:Rule val testName = TestName()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private var activity: ActivityScenario<MainActivity>? = null
    private lateinit var vm: StudyViewModel
    private lateinit var snapshot: StudySnapshot
    private val taskId = "usability-current"
    private val title = "体验回归：当前唯一待办"
    private val teaching = "uint32_t mask = 1u << 3;\n先观察变量，再核对掩码与运算结果。\n这段示例应当支持长按选择和复制。"

    @Before fun seedOwnedScreen() {
        DeviceGuard.requireOwnedEmulator()
        app.stopService(Intent(app, StudyTimerService::class.java))
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        runBlocking(Dispatchers.IO) {
            app.database.clearAllTables()
            val repo = app.repository
            repo.initialize(includePersonalSchedule = false)
            val s = repo.snapshot()
            val today = LocalDate.now().toString()
            repo.saveProfile(s.profile.copy(startDate = today, onboarded = true), s.goal)
            repo.saveProgram(StudyProgram(enabled = false, startDate = today), replan = false)
            val task = LearningTask(taskId, "cs-118", today, title, 25, "理解",
                customSource = "今天只读：阅读一段可复制的示例\n教学正文：$teaching\n今天只做：核对结果并记录")
            repo.dao.putTasks(listOf(task))
            snapshot = repo.snapshot().copy(tasks = listOf(task), assignments = emptyList())
        }
        activity = ActivityScenario.launch(MainActivity::class.java)
        activity!!.onActivity { vm = ViewModelProvider(it)[StudyViewModel::class.java] }
    }

    @After fun captureAndClose() {
        activity?.let {
            val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            if (image != null) File(app.getExternalFilesDir(null), "usability-${testName.methodName}.png")
                .outputStream().use { stream -> image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream) }
            it.close()
            app.stopService(Intent(app, StudyTimerService::class.java))
        }
    }

    @Test fun resultShortcutShowsTheBeginningOfTheForm() {
        showTask()
        rule.onNodeWithText("填结果").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("记录练习结果").assertIsDisplayed()
        rule.onNodeWithText("全部独立完成").assertIsDisplayed()
    }

    @Test fun unfinishedFilterIncludesTheCurrentTask() {
        activity!!.onActivity { it.setContent { MaterialTheme {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) { TodayScreen(vm, snapshot, open = {}) }
        } } }
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("未完成"))
        rule.onNodeWithText("未完成").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("「未完成」筛选下没有任务").assertDoesNotExist()
        rule.onNodeWithText(title).assertIsDisplayed()
    }

    @Test fun teachingExampleCanBeSelectedAndCopied() {
        showTask()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        activity!!.onActivity { clipboard.setPrimaryClip(ClipData.newPlainText("fixture", "not-copied")) }
        rule.onNodeWithText(teaching).performScrollTo().performTouchInput { longClick(Offset(40f, 35f)) }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val now = SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_C, 0, KeyEvent.META_CTRL_ON))
        instrumentation.sendKeySync(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_C, 0, KeyEvent.META_CTRL_ON))
        rule.waitUntil(3000) { clipboard.primaryClip?.getItemAt(0)?.text?.toString() != "not-copied" }
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue("复制内容应来自教学正文", copied.isNotBlank() && copied in teaching)
    }

    private fun showTask() {
        activity!!.onActivity { it.setContent { MaterialTheme {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) { TaskScreen(vm, snapshot, taskId, back = {}) }
        } } }
    }
}
