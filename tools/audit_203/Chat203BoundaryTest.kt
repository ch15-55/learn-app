package cn.yanxu.study

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.*
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue

/** Synthetic fixtures only. The runner verifies the dedicated AVD and release hash. */
class Chat203BoundaryTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private fun snapshot() = runBlocking(Dispatchers.IO) { repo.snapshot() }
    @Before fun fixture() = runBlocking(Dispatchers.IO) {
        assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.database.clearAllTables()
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true), s.goal)
        repo.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
        AiKeyStore(app).clear()
        Unit
    }
    @After fun clearSyntheticKey() { AiKeyStore(app).clear() }
    private fun main(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)
    private fun waitFor(predicate: () -> Boolean) {
        val end = System.currentTimeMillis() + 12000
        while (!predicate() && System.currentTimeMillis() < end) Thread.sleep(80)
        assertTrue("Expected state not reached", predicate())
    }
    private fun capture(name: String) {
        val dir = app.getExternalFilesDir(null)!!
        val roots = rule.onAllNodes(isRoot())
        File(dir, "audit203-$name.txt").writeText(roots.fetchSemanticsNodes().indices.joinToString("\n") { roots[it].printToString() })
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        File(dir, "audit203-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }
    @Test fun homeExposesChatAndGlobalApiSettingsWithoutCreatingWrongQuestion() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(20000) { rule.onAllNodesWithText("AI 助手").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithText("AI 助手").onFirst().performClick()
            rule.waitUntil(12000) { rule.onAllNodesWithText("去设置").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("去设置").performClick()
            rule.waitUntil(12000) { rule.onAllNodesWithText("AI 与 DeepSeek").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("API Key", substring = false).assertExists()
            rule.onNode(hasSetTextAction()).assertExists()
            capture("global-ai-settings")
        }
    }
    @Test fun removeContextButtonActuallyRemovesMaterialBeforeSend() {
        val session = runBlocking(Dispatchers.IO) { repo.newChatSession(ChatContext("task", "source-task-203", "source material", "audit203-private-context")) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = StudyViewModel(app)
                activity.setContent { MaterialTheme { AiChatScreen(vm, initialSessionId = session.id, onBack = {}, onOpenSettings = {}) } }
            }
            rule.waitUntil(12000) { rule.onAllNodesWithText("移除").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("移除").performClick()
            rule.waitForIdle()
            capture("context-after-remove")
            assertNull("Remove passes material ID instead of session ID; unwanted context remains attached", snapshot().chatSession(session.id)!!.context)
        }
    }
    @Test fun savingEightyFirstMessageDoesNotSilentlyEraseHistory() = runBlocking(Dispatchers.IO) {
        val session = repo.newChatSession()
        val messages = (0..80).map { i -> ChatMessage("msg-$i", if (i % 2 == 0) ChatMessage.USER else ChatMessage.ASSISTANT, "audit203-message-$i") }
        repo.saveChatSession(session.copy(messages = messages))
        val saved = repo.snapshot().chatSession(session.id)!!
        assertTrue("Persistent history silently loses the oldest message at 81; request trimming must not delete local history", saved.messages.any { it.id == "msg-0" })
    }
    @Test fun retryOfEarlierFailureSendsItsOriginalQuestion() {
        val requests = ConcurrentLinkedQueue<String>()
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                requests.add(body.toString(Charsets.UTF_8))
                return AiHttpResponse(200, """{"choices":[{"message":{"content":"audit203 fake response"},"finish_reason":"stop"}],"model":"synthetic","usage":{"prompt_tokens":1,"completion_tokens":1}}""")
            }
        }
        val session = runBlocking(Dispatchers.IO) {
            val created = repo.newChatSession()
            created.copy(messages = listOf(
                ChatMessage("u-old", ChatMessage.USER, "audit203-original-question"),
                ChatMessage("a-failed", ChatMessage.ASSISTANT, "", ChatMessage.FAILED),
                ChatMessage("u-new", ChatMessage.USER, "audit203-later-question"),
                ChatMessage("a-new", ChatMessage.ASSISTANT, "later answer")
            )).also { repo.saveChatSession(it) }
        }
        lateinit var vm: StudyViewModel
        main {
            vm = StudyViewModel(app)
            val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
            delegate.set(vm, lazy { DeepSeekService(transport, { "audit203-dummy-not-a-real-key" }) })
            vm.chatSessions.value = listOf(session)
            vm.retryChat(session.id, "a-failed")
        }
        waitFor { requests.isNotEmpty() }
        waitFor { snapshot().chatSession(session.id)?.messages?.first { it.id == "a-failed" }?.status != ChatMessage.RUNNING }
        val messages = JsonParser.parseString(requests.single()).asJsonObject.getAsJsonArray("messages")
        val question = messages.last { it.asJsonObject["role"].asString == "user" }.asJsonObject["content"].asString
        assertEquals("Retry must not answer a later question then attach its response to the old one", "audit203-original-question", question)
    }
    @Test fun overLimitRejectedSendPreservesInputForEditing() {
        val session = runBlocking(Dispatchers.IO) { repo.newChatSession() }
        val text = "x".repeat(ChatLimits.MAX_MESSAGE_CHARS + 1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = StudyViewModel(app)
                activity.setContent { MaterialTheme { AiChatScreen(vm, initialSessionId = session.id, onBack = {}, onOpenSettings = {}) } }
            }
            rule.waitUntil(12000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            rule.onNode(hasSetTextAction()).performTextReplacement(text)
            rule.onNodeWithContentDescription("发送").performClick()
            rule.waitForIdle()
            capture("oversize-after-send")
            rule.onNode(hasSetTextAction() and hasText(text)).assertExists()
        }
    }
    @Test fun replacingKeyInvalidatesOldAuthenticationAndGenerationBadges() {
        runBlocking(Dispatchers.IO) {
            AiKeyStore(app).save("audit203-old-dummy-key")
            repo.putRecord("ai-last-connection", AiConnectionRecord(true, model = "synthetic"))
            repo.putRecord("ai-last-generation", AiGenerationRecord(true, "synthetic"))
        }
        var saved = false
        main {
            val vm = StudyViewModel(app)
            vm.saveAiKeyChecked("audit203-replacement-dummy-key") { error -> assertNull(error); saved = true }
        }
        waitFor { saved }
        assertFalse("New untested key inherits old key authentication success", snapshot().aiConnection()?.ok == true)
        assertFalse("New untested key inherits old key generation success", snapshot().aiGeneration()?.ok == true)
    }
}
