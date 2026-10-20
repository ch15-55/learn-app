package cn.yanxu.study

import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

class Deep204CapacityTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    @Before fun setup() = runBlocking(Dispatchers.IO) {
        assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.database.clearAllTables(); app.repository.initialize(false)
    }
    @After fun cleanup() = runBlocking(Dispatchers.IO) { app.database.clearAllTables() }
    @Test fun validLongConversationDoesNotMakeTheWholeDatabaseUnreadable() = runBlocking(Dispatchers.IO) {
        val repo = app.repository
        val session = repo.newChatSession()
        // 140 条，每条 6000 字，均远低于 2000 条及单条 12000 字的公开限制。
        val messages = (0 until 140).map { i -> ChatMessage("capacity-$i", if (i % 2 == 0) ChatMessage.USER else ChatMessage.ASSISTANT, "知".repeat(6000)) }
        val result = runCatching { repo.saveChatSession(session.copy(messages = messages)); repo.snapshot() }
        File(app.getExternalFilesDir(null), "deep204-capacity.json").writeText(repo.gson.toJson(mapOf("messages" to messages.size, "charsEach" to 6000, "saveAndReadOk" to result.isSuccess, "error" to result.exceptionOrNull()?.toString())))
        assertTrue("Valid conversation prevents even the global snapshot from loading: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(140, result.getOrThrow().chatSession(session.id)!!.messages.size)
    }
}
