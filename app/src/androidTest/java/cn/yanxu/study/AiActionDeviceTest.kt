package cn.yanxu.study

import android.content.Context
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
import java.time.LocalDate

/**
 * F10 设备级：真实落盘、真实读回、真实撤回。
 * 用本地执行层直接喂受控调用，不连真实 DeepSeek（外部链路另记）。
 */
@RunWith(AndroidJUnit4::class)
class AiActionDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now()

    @Before fun setUp() = runBlocking {
        context.deleteDatabase("ai-action.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "ai-action.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("ai-action.db")
    }

    private fun args(json: String) = JsonParser.parseString(json).asJsonObject

    private fun call(tool: String, argJson: String = "{}", requestId: String = "req-${System.nanoTime()}") =
        AiActionCall(tool, requestId, args(argJson), """{"tool":"$tool","requestId":"$requestId","args":$argJson}""")

    private suspend fun seedCard(): ConceptCard {
        val now = System.currentTimeMillis()
        val card = ConceptCard("card-1", "Cache 旧标题", "旧解释", nodeId = "cs-101", createdAt = now, updatedAt = now)
        repo.putRecord("concept-card:card-1", card)
        return card
    }

    @Test fun noteTitleChangeLandsAndUndoes() = runBlocking {
        seedCard()
        val rec = repo.runAiAction(call("notes.update", """{"id":"card-1","title":"Cache"}"""), "s1", "m1")
        assertEquals(AiActionRecord.DONE, rec.status)
        assertTrue(rec.summary.contains("Cache"))
        val changed = repo.snapshot().conceptCards().single()
        assertEquals("Cache", changed.title)
        assertEquals("旧解释", changed.explanation)
        assertTrue("操作记录要能独立持久化", repo.snapshot().versions.any { it.id == "ai-action-index" })
        assertNotNull(repo.snapshot().aiAction(rec.id))

        val message = repo.undoAiAction(rec.id)
        assertTrue(message.contains("恢复"))
        assertEquals("Cache 旧标题", repo.snapshot().conceptCards().single().title)
    }

    @Test fun wrongClassificationSyncsPoolAndUndoes() = runBlocking {
        val task = LearningTask("t-wrong", "math-008", today.toString(), "错题任务", 30, "理解")
        repo.dao.putTasks(listOf(task))
        val added = repo.addWrongFromCapture(task, "把虚存映射当成 Cache 映射来判断命中率")
        val before = repo.snapshot()
        assertEquals("math-008", before.wrong.single().nodeId)

        val rec = repo.runAiAction(call("wrong.update",
            """{"id":"${added.wrongId}","nodeId":"cs-101","errorTypes":["概念不清"],"personalDifficulty":3,"reason":"分类改到 Cache"}"""),
            "s1", "m2")
        assertEquals(AiActionRecord.DONE, rec.status)
        val after = repo.snapshot()
        assertEquals("cs-101", after.wrong.single().nodeId)
        val meta = after.wrongMeta(added.wrongId)!!
        assertEquals(listOf("概念不清"), meta.errorTypes)
        assertEquals(3, meta.personalDifficulty)
        assertEquals("分类改动要同步到扩展记录", "cs-101", meta.nodeId)

        val message = repo.undoAiAction(rec.id)
        assertTrue(message.contains("恢复"))
        val restored = repo.snapshot()
        assertEquals("before=${rec.before}", "math-008", restored.wrong.single().nodeId)
        assertEquals("math-008", restored.wrongMeta(added.wrongId)!!.nodeId)
        assertEquals(0, restored.wrongMeta(added.wrongId)!!.personalDifficulty)
    }

    @Test fun replanWaitsForConfirmationThenUndoes() = runBlocking {
        repo.plan(today, days = 7, recalculate = true)
        val before = repo.snapshot().tasks.filter { it.date >= today.plusDays(1).toString() }
        assertTrue("需要先有真实预排任务", before.isNotEmpty())

        val preview = repo.runAiAction(call("task.replan", """{"from":"${today.plusDays(1)}","reason":"明天下午有课"}"""), "s1", "m3")
        assertEquals(AiActionRecord.PREVIEW, preview.status)
        assertTrue(preview.summary.contains("确认"))
        assertEquals("确认前不能改动任务", before.map { it.id }, repo.snapshot().tasks.filter { it.date >= today.plusDays(1).toString() }.map { it.id })

        val done = repo.confirmAiAction(preview.id)
        assertEquals(AiActionRecord.DONE, done.status)
        val stored = repo.snapshot().aiActions()
        assertEquals("确认后落库状态应为已完成", AiActionRecord.DONE, stored.single { it.id == done.id }.status)
        assertEquals("同一条记录不能留下两份状态", 1, stored.count { it.requestId == done.requestId })
        val message = repo.undoAiAction(done.id)
        assertTrue(message.contains("恢复"))
        assertEquals("撤回后回到重排前的任务集合", before.map { it.id }.toSet(), repo.snapshot().tasks.filter { it.date >= today.plusDays(1).toString() }.map { it.id }.toSet())
    }

    @Test fun sameRequestIdExecutesOnce() = runBlocking {
        seedCard()
        val c = call("notes.update", """{"id":"card-1","title":"只改一次"}""", requestId = "same-req")
        val first = repo.runAiAction(c, "s1", "m4")
        val second = repo.runAiAction(c, "s1", "m4")
        assertEquals(first.id, second.id)
        assertTrue(second.summary.contains("没有重复执行"))
        assertEquals(1, repo.snapshot().aiActions().count { it.requestId == first.requestId })
        // 第二次没有把标题改回旧值或另造记录。
        assertEquals("只改一次", repo.snapshot().conceptCards().single().title)
    }

    @Test fun invalidToolAndFieldWriteNothing() = runBlocking {
        seedCard()
        val before = repo.snapshot().conceptCards().single()
        val unknown = repo.runAiAction(call("sql.exec", """{"sql":"delete from ConceptCard"}"""), "s1", "m5")
        assertEquals(AiActionRecord.FAILED, unknown.status)
        val extraField = repo.runAiAction(call("notes.update", """{"id":"card-1","title":"X","deleteAll":true}"""), "s1", "m6")
        assertEquals(AiActionRecord.FAILED, extraField.status)
        assertEquals(before, repo.snapshot().conceptCards().single())
    }

    @Test fun cancellingPreviewChangesNothing() = runBlocking {
        seedCard()
        val preview = repo.runAiAction(call("notes.delete", """{"id":"card-1"}"""), "s1", "m7")
        assertEquals(AiActionRecord.PREVIEW, preview.status)
        val cancelled = repo.cancelAiAction(preview.id)
        assertEquals(AiActionRecord.CANCELLED, cancelled.status)
        assertNotNull(repo.snapshot().conceptCards().firstOrNull { it.id == "card-1" })
    }

    @Test fun analysisOnlyQueryDoesNotWriteBusinessData() = runBlocking {
        repo.plan(today, days = 3, recalculate = true)
        val before = repo.snapshot()
        val rec = repo.runAiAction(call("tasks.query", """{"from":"${today}","limit":5}"""), "s1", "m8")
        assertEquals(AiActionRecord.DONE, rec.status)
        val after = repo.snapshot()
        assertEquals(before.tasks.map { it.id to it.date }, after.tasks.map { it.id to it.date })
        assertEquals(before.assignments.size, after.assignments.size)
        assertEquals(1, after.aiActions().size)
    }

    @Test fun laterManualEditBlocksStaleUndo() = runBlocking {
        seedCard()
        val rec = repo.runAiAction(call("notes.update", """{"id":"card-1","title":"AI 改的标题"}"""), "s1", "m9")
        // 用户在等待期间又手动改了这张卡。
        val current = repo.snapshot().conceptCards().single()
        repo.putRecord("concept-card:card-1", current.copy(title = "我自己又改了一次", updatedAt = System.currentTimeMillis() + 1000))
        val error = runCatching { repo.undoAiAction(rec.id) }.exceptionOrNull()
        assertNotNull("后续编辑必须阻止旧快照覆盖", error)
        assertEquals("我自己又改了一次", repo.snapshot().conceptCards().single().title)
    }

    @Test fun longChineseEditStaysUndoableAfterDisplayTruncation() = runBlocking {
        seedCard()
        val longText = "缓存".repeat(20_000)
        val rec = repo.runAiAction(call("notes.update", """{"id":"card-1","explanation":"$longText"}"""), "s1", "m-long")
        assertEquals(rec.summary, AiActionRecord.DONE, rec.status)
        assertTrue(rec.undoable)
        assertTrue("展示可以截断", rec.truncated || rec.detail.contains("完整撤回依据"))
        assertTrue(repo.snapshot().undoBasisReady(rec.id))
        assertEquals(longText, repo.snapshot().conceptCards().single().explanation)
        val message = repo.undoAiAction(rec.id)
        assertTrue(message.contains("恢复"))
        assertEquals("旧解释", repo.snapshot().conceptCards().single().explanation)
        assertEquals(AiActionRecord.REVERTED, repo.snapshot().aiAction(rec.id)?.status)
    }

    @Test fun oversizedUndoBasisRefusesBeforeAnyWrite() = runBlocking {
        seedCard()
        val old = AiUndoBasis.hardCapBytes
        try {
            AiUndoBasis.hardCapBytes = 32
            val rec = repo.runAiAction(call("notes.update", """{"id":"card-1","title":"不该写上"}"""), "s1", "m-cap")
            assertEquals(AiActionRecord.FAILED, rec.status)
            assertTrue(rec.summary.contains("没有改动"))
            assertEquals("Cache 旧标题", repo.snapshot().conceptCards().single().title)
        } finally {
            AiUndoBasis.hardCapBytes = old
        }
    }

    @Test fun repeatedConfirmDoesNotRunTwice() = runBlocking {
        seedCard()
        val preview = repo.runAiAction(call("notes.delete", """{"id":"card-1"}"""), "s1", "m-confirm")
        assertEquals(AiActionRecord.PREVIEW, preview.status)
        val done = repo.confirmAiAction(preview.id)
        assertEquals(AiActionRecord.DONE, done.status)
        val again = repo.confirmAiAction(preview.id)
        assertTrue(again.summary.contains("不需要再次确认"))
        assertEquals(1, repo.snapshot().aiActions().count { it.id == preview.id })
        assertNull(repo.snapshot().conceptCards().firstOrNull { it.id == "card-1" })
    }

    @Test fun undoStillWorksAfterTheDatabaseIsReopened() = runBlocking {
        seedCard()
        val rec = repo.runAiAction(call("notes.update", """{"id":"card-1","title":"重启前"}"""), "s1", "m-restart")
        assertEquals(AiActionRecord.DONE, rec.status)
        db.close()
        val reopened = Room.databaseBuilder(context, StudyDatabase::class.java, "ai-action.db").build()
        db = reopened
        val again = Repository(context, reopened)
        val message = again.undoAiAction(rec.id)
        assertTrue(message.contains("恢复"))
        assertEquals("Cache 旧标题", again.snapshot().conceptCards().single().title)
    }

    @Test fun replanUndoNamesALaterHandEditAndDoesNotRestoreOverIt() = runBlocking {
        repo.plan(today, days = 3, recalculate = true)
        val from = today.plusDays(1).toString()
        val preview = repo.runAiAction(call("task.replan", """{"from":"$from","reason":"手改冲突"}"""), "s1", "m-replan-edit")
        assertEquals(AiActionRecord.PREVIEW, preview.status)
        val done = repo.confirmAiAction(preview.id)
        assertEquals(done.summary, AiActionRecord.DONE, done.status)
        assertTrue(done.undoable)
        val target = repo.snapshot().tasks.first { it.date >= from }
        val edited = "我后来手改的标题"
        repo.dao.putTasks(listOf(target.copy(title = edited)))
        val error = runCatching { repo.undoAiAction(done.id) }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error!!.message.orEmpty().contains(edited))
        assertEquals(edited, repo.snapshot().tasks.first { it.id == target.id }.title)
        assertEquals(AiActionRecord.DONE, repo.snapshot().aiAction(done.id)?.status)
    }
}
