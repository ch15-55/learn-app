package cn.yanxu.study

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * R09/F10：ZIP 导出→预览→恢复一次真实往返。
 * 会话草稿、概念卡、错题、助手操作记录（含撤回依据）都要按内容与引用恢复，而不是只数条数。
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripAiStateTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private lateinit var backups: BackupManager
    private val today: LocalDate = LocalDate.now()
    private lateinit var zip: File

    @Before fun setUp() = runBlocking {
        context.deleteDatabase("backup-ai.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "backup-ai.db").build()
        repo = Repository(context, db)
        backups = BackupManager(repo)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)

        val session = repo.newChatSession()
        val card = ConceptCard("card-rt", "Cache 直接映射", "行号取模映射到唯一行", nodeId = "cs-101",
            createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())
        repo.putRecord("concept-card:${card.id}", card)
        val task = LearningTask("t-rt", "math-008", today.toString(), "数列极限", 30, "理解")
        repo.dao.putTasks(listOf(task))
        repo.addWrongFromCapture(task, "把 Cache 映射算成组相联")
        repo.saveChatSession(session.copy(draft = "未发送的中文草稿「引号」\n第二行", context = ChatContext("task", "t-rt", "数列极限")))
        val args = JsonParser.parseString("""{"id":"card-rt","title":"Cache 直接映射·更正"}""").asJsonObject
        val call = AiActionCall("notes.update", "req-zip", args, """{"tool":"notes.update"}""")
        repo.runAiAction(call, session.id, "msg-zip")

        val files = File(context.filesDir, "chat-files").apply { mkdirs() }
        File(files, "zip-draft.png").writeBytes(ByteArray(512) { 3 })
        zip = File(context.cacheDir, "yanxu-roundtrip-${System.nanoTime()}.zip")
        backups.export(Uri.fromFile(zip), recordExport = true)
        assertTrue("导出文件应存在且非空", zip.isFile && zip.length() > 0)
    }

    @After fun tearDown() {
        runCatching { zip.delete() }
        if (::db.isInitialized) db.close()
        context.deleteDatabase("backup-ai.db")
    }

    @Test fun restoreBringsBackChatDraftNotesWrongAndAiActionUndo() = runBlocking {
        val preview = backups.preview(Uri.fromFile(zip))
        assertEquals("导出的概念卡应在恢复预览里", 1, preview.bundle.data.conceptCards().size)
        backups.discard(preview)
        // 恢复到全新空库，模拟换机/重装后的真实恢复。
        val db2 = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        val repo2 = Repository(context, db2)
        val manager2 = BackupManager(repo2)
        try {
            val preview2 = manager2.preview(Uri.fromFile(zip))
            manager2.restore(preview2)
            repo2.initialize(false)
            val s = repo2.snapshot()
            assertEquals("概念卡标题应按内容恢复", "Cache 直接映射·更正", s.conceptCards().single().title)
            assertEquals(1, s.wrong.size)
            assertTrue(s.wrong.single().reason.contains("Cache"))
            val session = s.chatSessions().single()
            assertEquals("未发送的中文草稿「引号」\n第二行", session.draft)
            assertEquals("t-rt", session.context?.id)
            val action = s.aiActions().single()
            assertEquals("notes.update", action.tool)
            assertEquals("恢复到新库后仍能看到这次修改", "Cache 直接映射·更正", s.conceptCards().single().title)
            assertTrue("撤回依据要随备份回来", action.after.contains("Cache 直接映射·更正"))
            // 恢复后的操作仍可撤回，说明记录不是只剩一条日志。
            val message = repo2.undoAiAction(action.id, "恢复后撤回")
            assertTrue(message.contains("恢复"))
            assertEquals("Cache 直接映射", repo2.snapshot().conceptCards().single().title)
        } finally {
            db2.close()
        }
    }
}
