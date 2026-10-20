package cn.yanxu.study

import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

/** D01 回归：旧版把整段会话写进单行、行过大时全库快照不可读；升级后必须拆分迁移并完整读回。 */
class ChatSplitMigrationTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    @Before fun setup() = runBlocking(Dispatchers.IO) {
        assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.database.clearAllTables(); app.repository.initialize(false)
    }
    @After fun cleanup() = runBlocking(Dispatchers.IO) { app.database.clearAllTables() }
    @Test fun legacyOversizedSessionIsSplitAndReadableAfterUpgrade() = runBlocking(Dispatchers.IO) {
        val repo = app.repository
        val session = repo.newChatSession()
        val messages = (0 until 140).map { i -> ChatMessage("legacy-$i", if (i % 2 == 0) ChatMessage.USER else ChatMessage.ASSISTANT, "旧".repeat(6000)) }
        // 直接按旧格式写一行超大记录，模拟升级前的数据库；不走新的分消息保存。
        val legacyJson = repo.gson.toJson(session.copy(messages = messages))
        repo.dao.putVersions(listOf(StudyPlanVersion("chat-session:${session.id}", System.currentTimeMillis(), 0, legacyJson)))
        // 升级：initialize 拆分迁移，之后全库快照与会话读取都要恢复。
        repo.initialize(false)
        val restored = repo.snapshot().chatSession(session.id)!!
        assertEquals(140, restored.messages.size)
        assertTrue("消息内容必须完整保留", restored.messages.all { it.text.length == 6000 })
        assertEquals("未发送的草稿不能丢", session.draft, restored.draft)
        // 重复迁移幂等：再次 initialize 不丢消息、不复制行。
        repo.initialize(false)
        assertEquals(140, repo.snapshot().chatSession(session.id)!!.messages.size)
    }
}
