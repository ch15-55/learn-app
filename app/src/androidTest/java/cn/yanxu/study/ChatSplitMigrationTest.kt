package cn.yanxu.study

import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

/**
 * D01/R05/R06 回归：旧版把整段会话写进单行、行过大时全库快照不可读；升级后必须拆分迁移并完整读回。
 * 断言用非空中文草稿、真实落盘附件和上下文，不用空串相等冒充“用户输入被保留”。
 */
class ChatSplitMigrationTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables(); app.repository.initialize(false)
    }
    @After fun cleanup() = runBlocking(Dispatchers.IO) { app.database.clearAllTables() }

    private fun draftText() = "草稿「引号」\n第二行带反斜杠\\与制表符\t结束"

    @Test fun legacyOversizedSessionIsSplitAndReadableAfterUpgrade() = runBlocking(Dispatchers.IO) {
        val repo = app.repository
        val session = repo.newChatSession()
        val messages = (0 until 140).map { i -> ChatMessage("legacy-$i", if (i % 2 == 0) ChatMessage.USER else ChatMessage.ASSISTANT, "旧".repeat(6000)) }
        // 附件真实落盘：迁移只搬元数据，不能让文件消失或改名字。
        val files = File(app.filesDir, "chat-files").apply { mkdirs() }
        val attachmentFile = File(files, "legacy-draft.png").apply { writeBytes(ByteArray(1024) { 7 }) }
        val attachment = ChatAttachment("att-1", attachmentFile.name, "image/png", 1024, "旧草稿附件")
        val context = ChatContext("task", "r6:2026-10-19:math-008:理解", "旧任务上下文", "只带这一段", sourceLabel = "任务")
        val legacyJson = repo.gson.toJson(session.copy(messages = messages, draft = draftText(), draftAttachments = listOf(attachment), context = context))
        // 直接按旧格式写一行超大记录，模拟升级前的数据库；不走新的分消息保存。
        repo.dao.putVersions(listOf(StudyPlanVersion("chat-session:${session.id}", System.currentTimeMillis(), 0, legacyJson)))
        // 旧行超过 CursorWindow，不能用 snapshot() 预读；迁移后的读回才是验收点。
        // 升级：initialize 拆分迁移，之后全库快照与会话读取都要恢复。
        repo.initialize(false)
        val restored = repo.snapshot().chatSession(session.id)!!
        assertEquals(140, restored.messages.size)
        assertTrue("消息内容必须完整保留", restored.messages.all { it.text.length == 6000 })
        assertEquals("消息顺序与身份不变", (0 until 140).map { "legacy-$it" }, restored.messages.map { it.id })
        assertEquals("非空草稿必须逐字保留（含引号、换行、反斜杠、制表符）", draftText(), restored.draft)
        assertEquals("草稿附件元数据不能丢", 1, restored.draftAttachments.size)
        assertEquals(attachment, restored.draftAttachments.first())
        assertTrue("附件文件仍在", attachmentFile.isFile && attachmentFile.length() == 1024L)
        assertEquals("上下文必须保留", context, restored.context)
        assertEquals("消息行数不能重复", 140, repo.dao.chatMessageIds(session.id).size)
        val sizes = repo.dao.versionSizes("chat-session:${session.id}%").associate { it.id to it.len }
        assertTrue("元数据行应缩小到可读范围", sizes.values.all { it < 4096 })

        // 重复迁移幂等：再次 initialize 不丢消息、不复制行。
        repo.initialize(false)
        val again = repo.snapshot().chatSession(session.id)!!
        assertEquals(140, again.messages.size)
        assertEquals(draftText(), again.draft)
        assertEquals(140, repo.dao.chatMessageIds(session.id).size)
    }

    @Test fun interruptedMigrationRestartsInsteadOfTruncating() = runBlocking(Dispatchers.IO) {
        val repo = app.repository
        val session = repo.newChatSession()
        // 与真实升级夹具同量级：140×6000 已超过单行阈值，且没有大到超出 CursorWindow 的可读范围。
        val messages = (0 until 140).map { i -> ChatMessage("big-$i", ChatMessage.USER, "长".repeat(6000)) }
        val json = repo.gson.toJson(session.copy(messages = messages, draft = "迁移前草稿"))
        repo.dao.putVersions(listOf(StudyPlanVersion("chat-session:${session.id}", System.currentTimeMillis(), 0, json)))
        // 模拟“消息行已写、元数据还没替换”的中断现场：旧行仍完整，迁移必须能重新跑完，而不是停在半截。
        repo.dao.putVersions(listOf(StudyPlanVersion("chat-msg:${session.id}:big-0", 1L, 6, repo.gson.toJson(ChatMessageRow(0, messages[0])))))
        repo.initialize(false)
        val restored = repo.snapshot().chatSession(session.id)!!
        assertEquals(140, restored.messages.size)
        assertEquals("迁移前草稿", restored.draft)
        assertEquals(140, repo.dao.chatMessageIds(session.id).size)
    }
}
