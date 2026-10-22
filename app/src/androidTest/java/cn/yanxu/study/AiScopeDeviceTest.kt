package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * RAI01：局部保护必须在执行边界生效。
 *
 * 真实复现句：“把刚才解释为第二条合成解释的那张概念卡标题改成「…（已修订）」，第一条不要动。”
 * 旧实现把“不要动”当成整轮只读，合法更新被拒；新实现要能改第二张、第一张原样，
 * 并且模型误发针对第一张的写操作时也必须被本地拒绝。
 */
@RunWith(AndroidJUnit4::class)
class AiScopeDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now()
    private val session = "scope-session"
    private val c1 = "scope-c1"
    private val c2 = "scope-c2"
    private val vocabId = "scope-vocab"

    @Before fun setUp() = runBlocking<Unit> {
        context.deleteDatabase("ai-scope.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "ai-scope.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
        val now = System.currentTimeMillis()
        repo.putRecord("concept-card:$c1", ConceptCard(c1, "真实验收缓存概念卡", "第一条合成解释", "", "", "", now, now))
        repo.putRecord("concept-card:$c2", ConceptCard(c2, "真实验收缓存概念卡", "第二条合成解释", "", "", "", now, now))
        repo.putRecord("vocab-book", listOf(VocabEntry(vocabId, "acceptance-cache", "Synthetic cache example.", "缓存")))
        // 本会话上一轮的查询结果：保护对象要按真实查询身份解析，不是模型自觉。
        repo.saveAiRecord(AiActionRecord(
            id = "query-1", requestId = "q1", tool = "notes.query", request = "{}", status = AiActionRecord.DONE,
            summary = "查到 2 张概念卡", detail = "", entityIds = listOf(c2, c1), sessionId = session
        ))
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("ai-scope.db")
    }

    private fun args(json: String) = JsonParser.parseString(json).asJsonObject
    private fun call(tool: String, argJson: String = "{}", requestId: String = "req") =
        AiActionCall(tool, requestId, args(argJson), """{"tool":"$tool","requestId":"$requestId","args":$argJson}""")

    private suspend fun title(id: String) = repo.snapshot().conceptCards().firstOrNull { it.id == id }?.title
    private suspend fun explanation(id: String) = repo.snapshot().conceptCards().firstOrNull { it.id == id }?.explanation
    private suspend fun meaning() = repo.snapshot().vocabEntries().firstOrNull { it.id == vocabId }?.meaning

    @Test fun namedCardIsUpdatedAndProtectedCardStaysUntouched() = runBlocking {
        val auth = AiAuthPolicy.of("把刚才解释为第二条合成解释的那张概念卡标题改成「真实验收缓存概念卡（已修订）」，第一条不要动。")
        assertFalse("局部保护不能变成整轮只读", auth.readOnly)
        val ok = repo.runAiAction(call("notes.update", """{"id":"$c2","title":"真实验收缓存概念卡（已修订）"}""", "u1"), session, "m1", auth = auth)
        assertEquals(AiActionRecord.DONE, ok.status)
        assertEquals("真实验收缓存概念卡（已修订）", title(c2))
        assertEquals("真实验收缓存概念卡", title(c1))
        assertEquals("第一条合成解释", explanation(c1))
    }

    @Test fun forgedUpdateOnTheProtectedCardIsRejected() = runBlocking {
        val auth = AiAuthPolicy.of("把刚才解释为第二条合成解释的那张概念卡标题改成「真实验收缓存概念卡（已修订）」，第一条不要动。")
        val forged = repo.runAiAction(call("notes.update", """{"id":"$c1","title":"模型越权改标题"}""", "u2"), session, "m2", auth = auth)
        assertEquals(AiActionRecord.FAILED, forged.status)
        assertEquals(AiActionRejection.SCOPE_PROTECTED, forged.reason)
        assertEquals("真实验收缓存概念卡", title(c1))
        val forgedDelete = repo.runAiAction(call("notes.delete", """{"id":"$c1"}""", "u3"), session, "m3", auth = auth)
        assertEquals(AiActionRecord.FAILED, forgedDelete.status)
        assertNotNull(repo.snapshot().conceptCards().firstOrNull { it.id == c1 })
    }

    @Test fun protectedFieldCannotBeWrittenButAllowedFieldCan() = runBlocking {
        val auth = AiAuthPolicy.of("改第二张标题，解释不要动")
        assertFalse(auth.readOnly)
        val allowed = repo.runAiAction(call("notes.update", """{"id":"$c1","title":"只改标题"}""", "f1"), session, "m4", auth = auth)
        assertEquals(allowed.summary, AiActionRecord.DONE, allowed.status)
        assertEquals("只改标题", title(c1))
        assertEquals("第一条合成解释", explanation(c1))
        assertEquals("真实验收缓存概念卡", title(c2))
        val extra = repo.runAiAction(call("notes.update", """{"id":"$c1","title":"又改标题","explanation":"顺手改了解释"}""", "f2"), session, "m5", auth = auth)
        assertEquals(AiActionRecord.FAILED, extra.status)
        assertEquals(AiActionRejection.SCOPE_PROTECTED, extra.reason)
        assertEquals("只改标题", title(c1))
        assertEquals("第一条合成解释", explanation(c1))
    }

    @Test fun readOnlyRoundKeepsZeroWritesIncludingUndo() = runBlocking {
        val auth = AiAuthPolicy.of("只分析，不修改任何记录")
        assertTrue(auth.readOnly)
        val write = repo.runAiAction(call("notes.update", """{"id":"$c2","title":"不该被改"}""", "r1"), session, "m6", auth = auth)
        assertEquals(AiActionRecord.FAILED, write.status)
        assertEquals(AiActionRejection.NOT_AUTHORIZED, write.reason)
        assertEquals("真实验收缓存概念卡", title(c2))
        val undo = repo.runAiAction(call("undo.last", """{"id":"whatever"}""", "r2"), session, "m7", auth = auth)
        assertEquals(AiActionRecord.FAILED, undo.status)
        assertEquals(AiActionRejection.NOT_AUTHORIZED, undo.reason)
        assertEquals("真实验收缓存概念卡", title(c2))
    }

    @Test fun unresolvedProtectionBlocksTheRoundWithoutGuessing() = runBlocking {
        val auth = AiAuthPolicy.of("把标题改一下，刚才那张不要动")
        assertFalse(auth.readOnly)
        val write = repo.runAiAction(call("notes.update", """{"id":"$c2","title":"猜错了目标"}""", "u4"), session, "m8", auth = auth)
        assertEquals(AiActionRecord.FAILED, write.status)
        assertEquals(AiActionRejection.SCOPE_PROTECTED, write.reason)
        assertTrue("说不清保护对象时不能写入", write.detail.contains("无法确定"))
        assertEquals("真实验收缓存概念卡", title(c2))
    }

    @Test fun keepingTheRestUnchangedOnlyAllowsTheNamedField() = runBlocking {
        val auth = AiAuthPolicy.of("请把生词 acceptance-cache 的释义改成「高速缓存（验收修订）」，其它内容保持不变。")
        assertFalse(auth.readOnly)
        val ok = repo.runAiAction(
            call("data.update", """{"type":"vocab","id":"$vocabId","fields":{"meaning":"高速缓存（验收修订）"}}""", "v1"), session, "m9", auth = auth
        )
        assertEquals(AiActionRecord.PREVIEW, ok.status)
        assertEquals("确认前零写入", "缓存", meaning())
        val confirmed = repo.confirmAiAction(ok.id)
        assertEquals(AiActionRecord.DONE, confirmed.status)
        assertEquals("高速缓存（验收修订）", meaning())
        repo.undoAiAction(confirmed.id)
        assertEquals("撤回恢复原释义", "缓存", meaning())
        val extra = repo.runAiAction(
            call("data.update", """{"type":"vocab","id":"$vocabId","fields":{"meaning":"又改了","sentence":"顺手改了原句"}}""", "v2"), session, "m10", auth = auth
        )
        assertEquals(AiActionRecord.FAILED, extra.status)
        assertEquals(AiActionRejection.SCOPE_PROTECTED, extra.reason)
        assertEquals("缓存", meaning())
    }
}
