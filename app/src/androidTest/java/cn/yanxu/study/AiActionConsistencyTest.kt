package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * A02/A03/A04：执行权、命名空间、预览一致性与“撤回具体这一条”。
 * 每个用例都真实落盘，不靠内存状态或全局“最后一次”槽位。
 */
@RunWith(AndroidJUnit4::class)
class AiActionConsistencyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now()

    @Before fun setUp() = runBlocking {
        context.deleteDatabase("ai-consistency.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "ai-consistency.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("c-$it", it, 0, 1440) })
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("ai-consistency.db")
    }

    private fun args(json: String) = JsonParser.parseString(json).asJsonObject
    private fun call(tool: String, argJson: String = "{}", requestId: String = "req-1") =
        AiActionCall(tool, requestId, args(argJson), """{"tool":"$tool","requestId":"$requestId","args":$argJson}""")

    private suspend fun seedCard(id: String = "card-1", title: String = "Cache 旧标题") {
        val now = System.currentTimeMillis()
        repo.putRecord("concept-card:$id", ConceptCard(id, title, "解释", nodeId = "cs-101", createdAt = now, updatedAt = now))
    }

    private suspend fun seedTask(id: String = "t-1", date: LocalDate = today, minutes: Int = 30): LearningTask {
        val task = LearningTask(id, "math-008", date.toString(), "数列极限", minutes, "理解")
        repo.dao.putTasks(listOf(task))
        repo.dao.putAssignments(listOf(TaskAssignment(id, id, date.toString(), 540, 540 + minutes, true)))
        return task
    }

    @Test fun sameShortRequestIdInTwoSessionsStaysSeparate() = runBlocking {
        seedCard()
        val first = call("notes.update", """{"id":"card-1","title":"会话一的标题"}""", "same")
        val second = call("notes.update", """{"id":"card-1","title":"会话二的标题"}""", "same")
        val a = repo.runAiAction(first, "session-a", "msg-1", 0)
        val b = repo.runAiAction(second, "session-b", "msg-1", 0)
        assertEquals(AiActionRecord.DONE, a.status)
        assertEquals(AiActionRecord.DONE, b.status)
        assertNotEquals("不同会话的同名短ID不能变成同一条记录", a.id, b.id)
        assertNotEquals(a.requestId, b.requestId)
        assertEquals("会话二的标题", repo.snapshot().conceptCards().single().title)
        // 撤回会话一不能撤掉会话二的结果。
        val error = runCatching { repo.undoAiAction(a.id) }.exceptionOrNull()
        assertNotNull("后续修改应阻止旧撤回", error)
        assertEquals("会话二的标题", repo.snapshot().conceptCards().single().title)
    }

    @Test fun concurrentSameRequestExecutesOnce() = runBlocking(Dispatchers.IO) {
        seedCard()
        val c = call("notes.update", """{"id":"card-1","title":"并发只改一次"}""", "race")
        val results = (1..4).map { async { repo.runAiAction(c, "s", "m", 0) } }.awaitAll()
        assertEquals("四条并发只应有一条真正执行",
            1, results.count { !it.summary.contains("没有重复执行") })
        assertEquals("并发后标题就是那一次的结果", "并发只改一次", repo.snapshot().conceptCards().single().title)
        assertEquals("同一个请求只留一条记录", 1, repo.snapshot().aiActions().size)
        assertEquals("记录共用同一个请求标识", 1, repo.snapshot().aiActions().map { it.requestId }.distinct().size)
    }

    @Test fun undoingTheFirstOfTwoMovesDoesNotTouchTheSecond() = runBlocking {
        val task = seedTask()
        val first = repo.runAiAction(call("task.move", """{"taskId":"t-1","date":"${today.plusDays(1)}"}""", "m1"), "s", "m")
        assertEquals(AiActionRecord.DONE, first.status)
        val second = repo.runAiAction(call("task.move", """{"taskId":"t-1","date":"${today.plusDays(2)}"}""", "m2"), "s", "m")
        assertEquals(AiActionRecord.DONE, second.status)
        assertEquals(today.plusDays(2).toString(), repo.snapshot().tasks.single { it.id == task.id }.date)

        // 撤回第一条：它已经不是当前状态，必须拒绝，而不是把第二次移动撤掉。
        val error = runCatching { repo.undoAiAction(first.id) }.exceptionOrNull()
        assertNotNull(error)
        assertEquals("第二次移动不能被第一条卡片撤掉", today.plusDays(2).toString(), repo.snapshot().tasks.single { it.id == task.id }.date)
        // 撤回第二条仍可用。
        val message = repo.undoAiAction(second.id)
        assertTrue(message.contains("恢复"))
        assertEquals(today.plusDays(1).toString(), repo.snapshot().tasks.single { it.id == task.id }.date)
    }

    @Test fun undoCreatedCardUsesItsOwnIdNotTheTitle() = runBlocking {
        seedCard("existing", "Cache")
        val created = repo.runAiAction(call("notes.create", """{"title":"Cache 新卡","explanation":"新"}""", "c1"), "s", "m")
        assertEquals(AiActionRecord.DONE, created.status)
        val createdId = created.entityIds.first()
        repo.undoAiAction(created.id)
        var cards = repo.snapshot().conceptCards()
        assertTrue("原有同名卡必须保留", cards.any { it.id == "existing" })
        assertFalse("撤回新建按本次ID删除，不按标题误删", cards.any { it.id == createdId })

        // 新建后又改过：撤回创建要被拒绝，不能连新改动一起删掉。
        val another = repo.runAiAction(call("notes.create", """{"title":"Cache 二卡"}""", "c2"), "s", "m")
        val anotherId = another.entityIds.first()
        repo.runAiAction(call("notes.update", """{"id":"$anotherId","title":"Cache 改名"}""", "c3"), "s", "m")
        assertNotNull(runCatching { repo.undoAiAction(another.id) }.exceptionOrNull())
        cards = repo.snapshot().conceptCards()
        assertTrue("被改过的新卡保留", cards.any { it.id == anotherId && it.title == "Cache 改名" })
    }

    @Test fun undoingAFieldChangeKeepsLaterEditsToOtherFields() = runBlocking {
        seedCard()
        val rec = repo.runAiAction(call("notes.update", """{"id":"card-1","title":"Cache 新标题"}""", "f1"), "s", "m")
        assertEquals(AiActionRecord.DONE, rec.status)
        // 用户在助手改完之后，又手动改了“解释”这个别的字段。
        val current = repo.snapshot().conceptCards().single()
        repo.putRecord("concept-card:card-1", current.copy(explanation = "用户后来写的新解释", updatedAt = System.currentTimeMillis() + 1000))
        val message = repo.undoAiAction(rec.id)
        assertTrue(message.contains("字段"))
        val restored = repo.snapshot().conceptCards().single()
        assertEquals("标题回到修改前", "Cache 旧标题", restored.title)
        assertEquals("用户后来改的解释必须保留", "用户后来写的新解释", restored.explanation)
    }

    @Test fun timeCorrectionOnOneDayDoesNotClearAnotherDay() = runBlocking {
        val task = seedTask()
        repo.dao.putSessions(listOf(
            LearningSession("s1", task.id, today.minusDays(1).toString(), 1200, 1),
            LearningSession("s2", task.id, today.toString(), 600, 2)
        ))
        val rec = repo.runAiAction(call("time.correct", """{"taskId":"t-1","date":"$today","minutes":90}""", "t1"), "s", "m")
        assertEquals(AiActionRecord.DONE, rec.status)
        assertEquals(90, repo.snapshot().sessions.filter { it.date == today.toString() }.sumOf { it.seconds } / 60)
        repo.undoAiAction(rec.id)
        val after = repo.snapshot().sessions
        assertEquals("撤回只恢复当天", 600, after.filter { it.date == today.toString() }.sumOf { it.seconds })
        assertEquals("前一天不能被清零", 1200, after.filter { it.date == today.minusDays(1).toString() }.sumOf { it.seconds })
    }

    @Test fun scoreCorrectionKeepsOriginalMode() = runBlocking {
        val task = seedTask()
        repo.dao.putMastery(listOf(MasteryRecord("math-007", state = 3, lastDate = today.toString())))
        repo.dao.putImages(listOf(EvidenceImage("img-${task.id}", task.id, "x.jpg", 1)))
        repo.complete(task, 60, 2, "", "计算题", "第一次完成")
        val rec = repo.runAiAction(call("score.correct", """{"taskId":"t-1","accuracy":80,"independence":1,"reason":"算错了两题"}""", "sc1"), "s", "m")
        assertEquals(AiActionRecord.DONE, rec.status)
        val attempt = repo.snapshot().attempts.single { it.taskId == task.id }
        assertEquals("不能把题型统一改成基础", "计算题", attempt.mode)
        assertEquals(80, attempt.accuracy)
        repo.undoAiAction(rec.id)
        val restored = repo.snapshot().attempts.single { it.taskId == task.id }
        assertEquals("撤回恢复更正前数值", 60, restored.accuracy)
        assertEquals("恢复后仍保留原题型", "计算题", restored.mode)
    }

    @Test fun stalePreviewIsNotExecutedAndRefreshesInstead() = runBlocking {
        val task = seedTask()
        val preview = repo.runAiAction(call("tasks.remove", """{"taskId":"t-1"}""", "rm1"), "s", "m")
        assertEquals(AiActionRecord.PREVIEW, preview.status)
        // 确认前用户又移动了这项任务。
        repo.runAiAction(call("task.move", """{"taskId":"t-1","date":"${today.plusDays(1)}"}""", "mv1"), "s", "m")
        val confirmed = repo.confirmAiAction(preview.id)
        assertEquals("过期预览不能直接执行", AiActionRecord.PREVIEW, confirmed.status)
        assertTrue(confirmed.summary.contains("变了"))
        assertTrue("任务仍在", repo.snapshot().tasks.any { it.id == task.id })
        assertEquals(today.plusDays(1).toString(), repo.snapshot().tasks.single { it.id == task.id }.date)
    }

    @Test fun replanHonoursTheRequestedEndDate() = runBlocking {
        repo.plan(today, days = 10, recalculate = true)
        val later = repo.snapshot().tasks.filter { it.date > today.plusDays(2).toString() }
        assertTrue("需要真实的后段预排", later.isNotEmpty())
        val beforeLater = later.map { it.id to it.date }.toSet()
        val preview = repo.runAiAction(call("task.replan", """{"from":"${today.plusDays(1)}","to":"${today.plusDays(2)}","reason":"这周有课"}""", "rp1"), "s", "m")
        assertEquals(AiActionRecord.PREVIEW, preview.status)
        val done = repo.confirmAiAction(preview.id)
        assertEquals(AiActionRecord.DONE, done.status)
        assertEquals("to 之后的排程不能被动", beforeLater, repo.snapshot().tasks.filter { it.date > today.plusDays(2).toString() }.map { it.id to it.date }.toSet())
    }

    @Test fun recordLogIsSplitAndBoundedButOldIdsStayReadable() = runBlocking {
        seedCard()
        var oldest = ""
        repeat(215) { i ->
            val rec = repo.runAiAction(call("notes.update", """{"id":"card-1","title":"标题$i"}""", "n$i"), "s", "m", i)
            if (i == 0) oldest = rec.id
        }
        val s = repo.snapshot()
        assertEquals("索引有界", 200, s.aiActionIndex().size)
        assertNull("2.0.6 的单行日志应已消失", s.record<List<AiActionRecord>>("ai-actions"))
        assertNotNull("超出索引的旧记录仍可按 id 读回，撤回依据不随列表裁掉", s.aiAction(oldest))
        val rowBytes = com.google.gson.Gson().toJson(s.aiAction(oldest)).toByteArray(Charsets.UTF_8).size
        assertTrue("单条记录仍有字节上界：$rowBytes", rowBytes <= 96 * 1024)
    }

    @Test fun legacySingleRowLogMigratesOnStartup() = runBlocking {
        seedCard()
        val legacy = listOf(AiActionRecord(
            id = "legacy-1", requestId = "legacy-req", tool = "notes.update", request = "{}",
            status = AiActionRecord.DONE, summary = "旧记录", detail = "旧详情", before = "{}",
            after = "{}", undoable = true, createdAt = 1
        ))
        repo.putRecord("ai-actions", legacy)
        repo.initialize(false)
        val s = repo.snapshot()
        assertNull("迁移后旧行删除", s.record<List<AiActionRecord>>("ai-actions"))
        assertEquals(1, s.aiActionIndex().size)
        assertEquals("旧记录可读", "旧记录", s.aiAction("legacy-1")!!.summary)
        assertTrue("旧记录的可撤回标记保留", s.aiAction("legacy-1")!!.undoable)
    }

    @Test fun deferredOperationIsMarkedNotUndoable() = runBlocking {
        repo.plan(today, days = 3, recalculate = true)
        val task = repo.snapshot().tasks.first { it.date == today.toString() }
        val rec = repo.runAiAction(call("task.defer", """{"taskId":"${task.id}"}""", "d1"), "s", "m")
        assertEquals(AiActionRecord.DONE, rec.status)
        assertFalse("延期会生成续学任务，不展示不可用的撤回", rec.undoable)
    }
}
