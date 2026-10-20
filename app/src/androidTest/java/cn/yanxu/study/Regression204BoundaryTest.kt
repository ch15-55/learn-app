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
class Regression204BoundaryTest {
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
        File(dir, "audit204-$name.txt").writeText(roots.fetchSemanticsNodes().indices.joinToString("\n") { roots[it].printToString() })
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        File(dir, "audit204-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
        val session = runBlocking(Dispatchers.IO) { repo.newChatSession(ChatContext("task", "source-task-203", "source material", "audit204-private-context")) }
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
        val messages = (0..80).map { i -> ChatMessage("msg-$i", if (i % 2 == 0) ChatMessage.USER else ChatMessage.ASSISTANT, "audit204-message-$i") }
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
                ChatMessage("u-old", ChatMessage.USER, "audit204-original-question"),
                ChatMessage("a-failed", ChatMessage.ASSISTANT, "", ChatMessage.FAILED),
                ChatMessage("u-new", ChatMessage.USER, "audit204-later-question"),
                ChatMessage("a-new", ChatMessage.ASSISTANT, "later answer")
            )).also { repo.saveChatSession(it) }
        }
        lateinit var vm: StudyViewModel
        main {
            vm = StudyViewModel(app)
            val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
            delegate.set(vm, lazy { DeepSeekService(transport, { "audit204-dummy-not-a-real-key" }) })
            vm.chatSessions.value = listOf(session)
            vm.retryChat(session.id, "a-failed")
        }
        waitFor { requests.isNotEmpty() }
        waitFor { snapshot().chatSession(session.id)?.messages?.first { it.id == "a-failed" }?.status != ChatMessage.RUNNING }
        val final = snapshot().chatSession(session.id)!!
        assertEquals(4, final.messages.size)
        assertEquals("audit203 fake response", final.messages.first { it.id == "a-failed" }.text)
        assertEquals("later answer", final.messages.first { it.id == "a-new" }.text)
        val messages = JsonParser.parseString(requests.single()).asJsonObject.getAsJsonArray("messages")
        val question = messages.last { it.asJsonObject["role"].asString == "user" }.asJsonObject["content"].asString
        assertEquals("Retry must not answer a later question then attach its response to the old one", "audit204-original-question", question)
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
            AiKeyStore(app).save("audit204-old-dummy-key")
            repo.putRecord("ai-last-connection", AiConnectionRecord(true, model = "synthetic"))
            repo.putRecord("ai-last-generation", AiGenerationRecord(true, "synthetic"))
        }
        var saved = false
        main {
            val vm = StudyViewModel(app)
            vm.saveAiKeyChecked("audit204-replacement-dummy-key") { error -> assertNull(error); saved = true }
        }
        waitFor { saved }
        assertFalse("New untested key inherits old key authentication success", snapshot().aiConnection()?.ok == true)
        assertFalse("New untested key inherits old key generation success", snapshot().aiGeneration()?.ok == true)
    }

    private fun model(): StudyViewModel {
        lateinit var vm: StudyViewModel
        main { vm = StudyViewModel(app) }
        waitFor { vm.state.value != null && !vm.busy.value }
        return vm
    }
    private fun fake(vm: StudyViewModel, transport: AiTransport) = main {
        val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
        delegate.set(vm, lazy { DeepSeekService(transport, { "audit204-synthetic-key" }) })
    }
    @Test fun rejectedLongDraftSurvivesRepositoryRoundTrip() = runBlocking(Dispatchers.IO) {
        val session = repo.newChatSession()
        val text = "草".repeat(ChatLimits.MAX_MESSAGE_CHARS + 1)
        repo.saveChatSession(session.copy(draft = text, messages = listOf(ChatMessage("long-answer", ChatMessage.ASSISTANT, text))))
        val loaded = repo.snapshot().chatSession(session.id)!!
        assertEquals(text, loaded.draft)
        assertEquals(text, loaded.messages.single().text)
    }
    @Test fun capacityRefusalPreservesHistoryAndDraftWithoutAccepting() {
        val session = runBlocking(Dispatchers.IO) {
            repo.newChatSession().copy(draft = "keep draft", messages = (1..ChatLimits.MAX_MESSAGES).map {
                ChatMessage("limit-$it", ChatMessage.USER, "synthetic $it")
            }).also { repo.saveChatSession(it) }
        }
        val vm = model()
        var error = ""
        var accepted = false
        main {
            vm.chatSessions.value = listOf(session)
            vm.sendChat(session.id, session.draft, onAccepted = { accepted = true }, onError = { error = it })
        }
        assertTrue(error.contains("上限"))
        assertFalse(accepted)
        assertEquals(session.messages, snapshot().chatSession(session.id)!!.messages)
        assertEquals(session.draft, snapshot().chatSession(session.id)!!.draft)
    }
    @Test fun removedContextIsAbsentFromActualRequest() {
        val session = runBlocking(Dispatchers.IO) { repo.newChatSession(ChatContext("task", "source", "material", "must-not-send-private-material")) }
        val requests = ConcurrentLinkedQueue<String>()
        val vm = model()
        fake(vm, object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                requests.add(body.toString(Charsets.UTF_8))
                return AiHttpResponse(200, """{"choices":[{"message":{"content":"synthetic answer"},"finish_reason":"stop"}]}""")
            }
        })
        main { vm.chatSessions.value = listOf(session); vm.clearChatContext(session.id) }
        waitFor { snapshot().chatSession(session.id)?.context == null }
        var accepted = false
        main { vm.sendChat(session.id, "new question", onAccepted = { accepted = true }) }
        waitFor { requests.isNotEmpty() && accepted }
        assertFalse(requests.single().contains("must-not-send-private-material"))
        waitFor { snapshot().chatSession(session.id)?.messages?.lastOrNull()?.status == ChatMessage.DONE }
        assertNull(snapshot().chatSession(session.id)!!.context)
    }
    @Test fun removingKeyClearsVerificationAndCredentialIdentity() {
        val store = AiKeyStore(app)
        store.save("audit204-only-synthetic-key")
        val identity = store.credentialId()
        runBlocking(Dispatchers.IO) {
            repo.putRecord("ai-last-connection", AiConnectionRecord(true, credentialId = identity))
            repo.putRecord("ai-last-generation", AiGenerationRecord(true, credentialId = identity))
        }
        val vm = model()
        var done = false
        main { vm.removeAiKey { assertNull(it); done = true } }
        waitFor { done }
        assertFalse(store.hasKey())
        assertEquals("", store.credentialId())
        assertFalse(snapshot().aiConnection()!!.ok)
        assertFalse(snapshot().aiGeneration()!!.ok)
        assertFalse(vm.isCurrentAiCredential(identity))
    }
    @Test fun delayedOldConnectionCannotValidateReplacementKey() {
        val store = AiKeyStore(app)
        store.save("audit204-before-replacement")
        val oldIdentity = store.credentialId()
        val vm = model()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val returned = CompletableDeferred<Unit>()
        fake(vm, object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int) = error("No generation allowed")
            override suspend fun get(url: String, headers: Map<String, String>, timeoutMs: Int): AiHttpResponse {
                entered.complete(Unit); release.await(); returned.complete(Unit)
                return AiHttpResponse(200, """{"data":[{"id":"deepseek-flash"}]}""")
            }
        })
        main { vm.testAiConnection() }
        runBlocking { withTimeout(12000) { entered.await() } }
        var saved = false
        main { vm.saveAiKeyChecked("audit204-after-replacement") { assertNull(it); saved = true } }
        waitFor { saved }
        assertNotEquals(oldIdentity, store.credentialId())
        release.complete(Unit)
        runBlocking { withTimeout(12000) { returned.await() }; delay(500) }
        main { assertTrue(vm.aiTest.value is AiTestUiState.Idle) }
        assertFalse(snapshot().aiConnection()!!.ok)
        assertFalse(snapshot().aiGeneration()!!.ok)
    }
}
