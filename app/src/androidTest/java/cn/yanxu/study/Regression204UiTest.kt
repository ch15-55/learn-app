package cn.yanxu.study

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Dedicated synthetic AVD only; never accepts or captures a real API key. */
class Regression204UiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private fun shell(command: String) {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
    }
    @Before fun setup() = runBlocking(Dispatchers.IO) {
        assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        AiKeyStore(app).clear()
        app.database.clearAllTables()
        app.repository.initialize(false)
        val s = app.repository.snapshot()
        app.repository.saveProfile(s.profile.copy(onboarded = true), s.goal)
        app.repository.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false,"theme":"light"},"motivation":{"notification-asked":true}}""")
        shell("settings put system accelerometer_rotation 0")
        shell("settings put system user_rotation 0")
        shell("settings put system font_scale 1.0")
    }
    @After fun finish() {
        shell("settings put system font_scale 1.0")
        shell("settings put system user_rotation 0")
        AiKeyStore(app).clear()
    }
    private fun capture(name: String) {
        rule.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        android.os.SystemClock.sleep(350)
        val dir = app.getExternalFilesDir(null)!!
        val roots = rule.onAllNodes(isRoot())
        File(dir, "audit204-$name.txt").writeText(roots.fetchSemanticsNodes().indices.joinToString("\n") { roots[it].printToString() })
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        File(dir, "audit204-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }
    private fun settings(name: String) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = StudyViewModel(app)
                val s = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
                activity.setContent { MaterialTheme(colorScheme = yanxuColorScheme(false)) { Surface {
                    AiSettingsScreen(vm, s, onBack = {}, onOpenChat = {})
                } } }
            }
            rule.onNodeWithText("API Key").assertExists()
            rule.onNodeWithText("保存到本机").performScrollTo().assertIsDisplayed().assertIsEnabled()
            capture("$name-save")
            rule.onNodeWithText("测试连接").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
            rule.onNodeWithText("服务与验证详情").performScrollTo().performClick()
            rule.onNodeWithText("当前密钥尚未验证生成调用").performScrollTo().assertIsDisplayed()
            capture("$name-details")
        }
    }
    @Test fun normalSettingsHasConfigurationBeforeDetails() = settings("settings-normal")
    @Test fun largeFontSettingsKeepsSaveAndTestReachable() {
        shell("settings put system font_scale 2.0")
        settings("settings-font2")
    }
    @Test fun landscapeSettingsKeepsSaveAndTestReachable() {
        shell("settings put system user_rotation 1")
        settings("settings-landscape")
    }
    @Test fun chatEmptyStateAndDraftSurviveRecreation() {
        val session = runBlocking(Dispatchers.IO) { app.repository.newChatSession() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun show() = scenario.onActivity { activity ->
                val vm = StudyViewModel(app)
                activity.setContent { MaterialTheme(colorScheme = yanxuColorScheme(false)) { Surface {
                    AiChatScreen(vm, initialSessionId = session.id, onBack = {}, onOpenSettings = {})
                } } }
            }
            show()
            rule.waitUntil(15000) { rule.onAllNodesWithText("今天想弄懂什么？").fetchSemanticsNodes().isNotEmpty() }
            capture("chat-empty")
            rule.onNode(hasSetTextAction()).performTextReplacement("保留这份学习问题")
            rule.waitUntil(15000) { runBlocking(Dispatchers.IO) { app.repository.snapshot().chatSession(session.id)?.draft == "保留这份学习问题" } }
            scenario.recreate()
            show()
            rule.waitUntil(15000) { rule.onAllNodes(hasSetTextAction() and hasText("保留这份学习问题")).fetchSemanticsNodes().isNotEmpty() }
            capture("chat-restored-draft")
        }
    }
}
