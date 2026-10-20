package cn.yanxu.study

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyViewModel
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** No real key, no network, no personal data. Compiled only into the audit harness. */
class Deep204ChatTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val stores = mutableListOf<ViewModelStore>()
    private fun main(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)
    private fun snapshot() = runBlocking(Dispatchers.IO) { repo.snapshot() }
    private fun await(check: () -> Boolean) {
        val end = System.currentTimeMillis() + 15000
        while (!check() && System.currentTimeMillis() < end) Thread.sleep(30)
        assertTrue("Expected state not reached", check())
    }
    @Before fun setup() = runBlocking(Dispatchers.IO) {
        assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.database.clearAllTables(); repo.initialize(false)
        val s = repo.snapshot(); repo.saveProfile(s.profile.copy(onboarded = true), s.goal)
        repo.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
        AiKeyStore(app).clear()
    }
    @After fun cleanup() { main { stores.forEach { it.clear() } }; AiKeyStore(app).clear() }
    private fun model(session: ChatSession, transport: AiTransport): StudyViewModel {
        lateinit var vm: StudyViewModel
        main {
            val store = ViewModelStore().also { stores += it }
            vm = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[StudyViewModel::class.java]
        }
        await { vm.state.value != null && !vm.busy.value }
        main {
            val field = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
            field.set(vm, lazy { DeepSeekService(transport, { "deep204-synthetic-key" }) })
            vm.chatSessions.value = listOf(session)
        }
        return vm
    }
    private class DeferredReply(private val code: Int = 200) : AiTransport {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
            calls.incrementAndGet(); entered.complete(Unit); release.await()
            return AiHttpResponse(code, if (code == 200) """{"choices":[{"message":{"content":"synthetic answer"},"finish_reason":"stop"}]}""" else """{"error":{"message":"synthetic failure"}}""")
        }
        fun waitEntered() = runBlocking { withTimeout(15000) { entered.await() } }
    }
    private fun draftDuringReply(code: Int) {
        val session = runBlocking(Dispatchers.IO) { repo.newChatSession() }
        val transport = DeferredReply(code)
        val vm = model(session, transport)
        main { vm.sendChat(session.id, "first question") }
        transport.waitEntered()
        val text = "下一问的草稿必须保留"
        main { vm.saveChatDraft(session.id, text) }
        transport.release.complete(Unit)
        await { !vm.chatBusy.value.contains(session.id) }
        Thread.sleep(650) // 等待原有的 400ms 草稿防抖也结束，再核对最终持久态。
        val saved = snapshot().chatSession(session.id)!!
        File(app.getExternalFilesDir(null), "deep204-draft-$code.json").writeText(repo.gson.toJson(mapOf("expectedDraft" to text, "actualDraft" to saved.draft, "memoryDraft" to vm.chatSessions.value.first { it.id == session.id }.draft, "messages" to saved.messages)))
        assertEquals("Reply completion must not overwrite the newer draft before debounce", text, saved.draft)
    }
    @Test fun successfulReplyPreservesNewerDraft() = draftDuringReply(200)
    @Test fun failedReplyPreservesNewerDraft() = draftDuringReply(500)
    @Test fun rapidDoubleSendCreatesOneRequestAndOneUserMessage() {
        val session = runBlocking(Dispatchers.IO) { repo.newChatSession() }
        val transport = DeferredReply()
        val vm = model(session, transport)
        val errors = mutableListOf<String>()
        main { vm.sendChat(session.id, "one"); vm.sendChat(session.id, "two", onError = { errors += it }) }
        transport.waitEntered(); transport.release.complete(Unit)
        await { !vm.chatBusy.value.contains(session.id) }
        assertEquals(1, transport.calls.get())
        assertEquals(1, snapshot().chatSession(session.id)!!.messages.count { it.role == ChatMessage.USER })
        assertEquals(1, errors.size)
    }
    @Test fun stopWhileWaitingPreservesUnsentDraft() {
        val session = runBlocking(Dispatchers.IO) { repo.newChatSession() }
        val transport = DeferredReply()
        val vm = model(session, transport)
        main { vm.sendChat(session.id, "one") }; transport.waitEntered()
        main { vm.saveChatDraft(session.id, "keep after stop"); vm.stopChat(session.id) }
        await { snapshot().chatSession(session.id)?.running == null && !vm.chatBusy.value.contains(session.id) }
        Thread.sleep(650)
        assertEquals("keep after stop", snapshot().chatSession(session.id)!!.draft)
    }
    @Test fun deletingWaitingConversationDoesNotResurrectIt() {
        val session = runBlocking(Dispatchers.IO) { repo.newChatSession() }
        val transport = DeferredReply()
        val vm = model(session, transport)
        main { vm.sendChat(session.id, "one") }; transport.waitEntered()
        main { vm.deleteChat(session.id) }
        await { snapshot().chatSession(session.id) == null }
        transport.release.complete(Unit); Thread.sleep(650)
        assertNull(snapshot().chatSession(session.id))
        assertFalse(vm.chatSessions.value.any { it.id == session.id })
    }
}
