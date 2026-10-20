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

@RunWith(AndroidJUnit4::class)
class AiLocalDataDeviceTest {
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    @Before fun setup() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), StudyDatabase::class.java).build()
        repo = Repository(ApplicationProvider.getApplicationContext(), db)
        repo.initialize(false)
    }
    @After fun close() { if (::db.isInitialized) db.close() }
    private fun call(type: String, fields: String, id: String = "current", create: Boolean = false, tool: String = "data.update"): AiActionCall {
        val args = if (tool == "data.update") """{"type":"$type","id":"$id","create":$create,"fields":$fields}""" else """{"type":"$type","id":"$id"}"""
        val raw = """{"tool":"$tool","requestId":"r","args":$args}"""
        return AiActionCall(tool, "r", JsonParser.parseString(args).asJsonObject, raw)
    }
    private suspend fun preview(c: AiActionCall, msg: String = "m"): AiActionRecord = repo.runAiAction(c, "s", msg).also { assertEquals(it.summary, AiActionRecord.PREVIEW, it.status) }

    @Test fun profilePreviewConfirmationReadbackAndUndo() = runBlocking {
        val before = repo.snapshot().profile
        val p = preview(call("profile", """{"name":"改名","dailyMinutes":80}"""))
        assertEquals(before, repo.snapshot().profile)
        val undo = AiActionCall("undo.last", "undo", JsonParser.parseString("{}").asJsonObject, "{}")
        assertEquals(AiActionRecord.FAILED, repo.runAiAction(undo, "s", "readonly-undo", auth = AiAuth.readOnly("只看")).status)
        val r = repo.confirmAiAction(p.id)
        assertEquals(r.summary, AiActionRecord.DONE, r.status)
        assertEquals("改名", repo.snapshot().profile.name)
        assertEquals(80, repo.snapshot().profile.dailyMinutes)
        assertEquals(before.onboarded, repo.snapshot().profile.onboarded)
        repo.undoAiAction(r.id)
        assertEquals(before, repo.snapshot().profile)
    }
    @Test fun repeatedConfirmDoesNotDuplicateAndCancellationDoesNotWrite() = runBlocking {
        val p = preview(call("vocab", """{"word":"cache","sentence":"The cache stores data.","meaning":"缓存"}""", "v1", true))
        repo.confirmAiAction(p.id); repo.confirmAiAction(p.id)
        assertEquals(1, repo.snapshot().vocabEntries().size)
        val d = preview(call("vocab", "{}", "v1", tool = "data.delete"), "delete")
        repo.cancelAiAction(d.id)
        assertEquals(1, repo.snapshot().vocabEntries().size)
    }
    @Test fun deleteAndUndoPreserveOtherVocabularyRows() = runBlocking {
        listOf("v1", "v2").forEach { id -> repo.confirmAiAction(preview(call("vocab", """{"word":"$id","sentence":"An actual sentence.","meaning":"词义"}""", id, true), id).id) }
        val p = preview(call("vocab", "{}", "v1", tool = "data.delete"), "delete")
        val d = repo.confirmAiAction(p.id)
        assertEquals(listOf("v2"), repo.snapshot().vocabEntries().map { it.id })
        repo.undoAiAction(d.id)
        assertEquals(setOf("v1", "v2"), repo.snapshot().vocabEntries().map { it.id }.toSet())
    }
    @Test fun concurrentManualEditRequiresNewPreviewAndBlocksOldUndo() = runBlocking {
        val p = preview(call("profile", """{"name":"助手名字"}"""))
        repo.dao.put(repo.snapshot().profile.copy(name = "手动名字"))
        assertEquals(AiActionRecord.PREVIEW, repo.confirmAiAction(p.id).status)
        assertEquals("手动名字", repo.snapshot().profile.name)
        val r = repo.confirmAiAction(p.id)
        assertEquals(AiActionRecord.DONE, r.status)
        repo.dao.put(repo.snapshot().profile.copy(name = "后续新名字"))
        assertNotNull(runCatching { repo.undoAiAction(r.id) }.exceptionOrNull())
        assertEquals("后续新名字", repo.snapshot().profile.name)
    }
    @Test fun readOnlyAndInternalPayloadLeaveBusinessDataUnchanged() = runBlocking {
        val before = repo.snapshot().profile
        val c = call("profile", """{"name":"不允许"}""")
        val r = repo.runAiAction(c, "s", "readonly", auth = AiAuth.readOnly("只分析"))
        assertEquals(AiActionRecord.FAILED, r.status)
        assertEquals(before, repo.snapshot().profile)
        val bad = repo.runAiAction(call("profile", """{"onboarded":true}"""), "s", "bad")
        assertEquals(AiActionRecord.FAILED, bad.status)
        assertEquals(before, repo.snapshot().profile)
    }
    @Test fun filterRoundtripMatchesUiReaderAndDoesNotChangeMastery() = runBlocking {
        val before = repo.snapshot().mastery
        val node = repo.snapshot().nodes.first()
        val p = preview(call("filter", """{"name":"精准复习","nodeIds":["${node.id}"],"subjectIds":["${node.subjectId}"],"personalDifficulty":[3],"status":"unresolved"}""", "f1", true))
        val r = repo.confirmAiAction(p.id)
        assertEquals(AiActionRecord.DONE, r.status)
        val f = repo.snapshot().savedReviewFilters().single()
        assertEquals(listOf(node.id), f.nodeIds)
        assertEquals(listOf(3), f.personalDifficulty)
        assertEquals(before, repo.snapshot().mastery)
        repo.undoAiAction(r.id)
        assertTrue(repo.snapshot().savedReviewFilters().isEmpty())
    }
    @Test fun completeTocRoundtripDoesNotInventVerifiedPages() = runBlocking {
        val p = preview(call("booktoc", """{"book":"自有教材","edition":"2027","entries":[{"title":"第一章"}]}""", "自有教材|2027", true))
        val r = repo.confirmAiAction(p.id)
        assertEquals(r.summary, AiActionRecord.DONE, r.status)
        val toc = repo.snapshot().bookToc("自有教材", "2027")!!
        assertNull(toc.entries.single().page)
        assertFalse(toc.entries.single().pageVerified)
        repo.undoAiAction(r.id)
        assertNull(repo.snapshot().bookToc("自有教材", "2027"))
    }
    @Test fun newReflectionCanBeUndoneWithoutTouchingOtherDays() = runBlocking {
        repo.dao.putReflections(listOf(DailyReflection("2026-10-19", "原有", "", "")))
        val p = preview(call("reflection", """{"understanding":"今天完成了","energy":4}""", "2026-10-20", true))
        val r = repo.confirmAiAction(p.id)
        assertEquals(2, repo.snapshot().reflections.size)
        repo.undoAiAction(r.id)
        assertEquals(listOf("2026-10-19"), repo.snapshot().reflections.map { it.date })
    }
    @Test fun queryShowsOnlyEditableFieldsAndCatalog() = runBlocking {
        val c = call("profile", "{}", tool = "data.query")
        val r = repo.runAiAction(c, "s", "query", auth = AiAuth.readOnly("只看"))
        assertEquals(AiActionRecord.DONE, r.status)
        assertTrue(r.detail.contains("dailyMinutes"))
        assertFalse(r.detail.contains("onboarded"))
        val empty = AiActionCall("data.query", "catalog", JsonParser.parseString("{}").asJsonObject, "{}")
        assertTrue(repo.runAiAction(empty, "s", "catalog").detail.contains("availability"))
    }

    @Test fun personalSettingsAndGoalUseRealReadersAndUndo() = runBlocking {
        val original = repo.snapshot()
        val cases = listOf(
            "goal" to """{"school":"目标学校","math":140}""",
            "motivation" to """{"stuck":"ROAST"}""",
            "shortcuts" to """{"ids":["search","books"]}""",
            "wrongrule" to """{"autoArchive":true,"consecutive":4}"""
        )
        for ((type, fields) in cases) {
            val p = preview(call(type, fields), type)
            val r = repo.confirmAiAction(p.id)
            assertEquals(r.summary, AiActionRecord.DONE, r.status)
            when (type) {
                "goal" -> assertEquals("目标学校", repo.snapshot().goal.school)
                "motivation" -> assertEquals("ROAST", repo.snapshot().motivationPreferences().stuck)
                "shortcuts" -> assertEquals(listOf("search", "books"), repo.snapshot().homeShortcuts().ids)
                "wrongrule" -> assertTrue(repo.snapshot().wrongRule().active)
            }
            repo.undoAiAction(r.id)
        }
        assertEquals(original.goal, repo.snapshot().goal)
        assertEquals(original.motivationPreferences(), repo.snapshot().motivationPreferences())
        assertEquals(original.homeShortcuts(), repo.snapshot().homeShortcuts())
        assertEquals(original.wrongRule(), repo.snapshot().wrongRule())
    }

    @Test fun wrongTextEditPreservesOriginalEvidenceAndDoesNotArchive() = runBlocking {
        val day = java.time.LocalDate.now().toString()
        val node = repo.snapshot().nodes.first()
        val task = LearningTask("t1", node.id, day, "学习", 25)
        repo.dao.putTasks(listOf(task))
        val wrong = repo.addWrongFromCapture(task, "原始识别")
        val before = repo.snapshot().wrongMeta(wrong.wrongId)!!
        val p = preview(call("wrongcontent", """{"statement":"校正后的题干"}""", wrong.wrongId))
        val r = repo.confirmAiAction(p.id)
        assertEquals(AiActionRecord.DONE, r.status)
        val after = repo.snapshot().wrongMeta(wrong.wrongId)!!
        assertEquals(before.originalRecognition, after.originalRecognition)
        assertFalse(after.archived)
        assertEquals("校正后的题干", after.statement)
        assertTrue(repo.snapshot().wrongEvents(wrong.wrongId).isEmpty())
        repo.undoAiAction(r.id)
        assertEquals(before.statement, repo.snapshot().wrongMeta(wrong.wrongId)!!.statement)
    }

    @Test fun availabilityUsesDomainValidationAndNeverClaimsScheduleUndo() = runBlocking {
        val old = repo.snapshot().availability.first()
        val p = preview(call("availability", """{"startMinute":${old.startMinute + 5}}""", old.id))
        assertTrue(p.detail.contains("重排"))
        val r = repo.confirmAiAction(p.id)
        assertEquals(r.summary, AiActionRecord.DONE, r.status)
        assertEquals(old.startMinute + 5, repo.snapshot().availability.first { it.id == old.id }.startMinute)
        assertFalse(r.undoable)
        val before = repo.snapshot().availability
        val invalid = repo.runAiAction(call("availability", """{"startMinute":1400,"endMinute":600}""", old.id), "s", "bad-window")
        assertEquals(AiActionRecord.FAILED, invalid.status)
        assertEquals(before, repo.snapshot().availability)
    }

    @Test fun domainFailureRollsBackAndPersistsAFailureInsteadOfStayingSaving() = runBlocking {
        val s = repo.snapshot()
        val old = s.availability.first()
        var day = java.time.LocalDate.now()
        while (day.dayOfWeek.value != old.dayOfWeek) day = day.plusDays(1)
        val node = s.nodes.first()
        val task = LearningTask("protected", node.id, day.toString(), "已有记录", 20, status = "已完成")
        repo.dao.putTasks(listOf(task))
        repo.dao.putAssignments(listOf(TaskAssignment(task.id, task.id, task.date, old.startMinute, old.startMinute + 20, true)))
        val p = preview(call("availability", """{"startMinute":${old.startMinute + 30}}""", old.id))
        val r = repo.confirmAiAction(p.id)
        assertEquals(r.summary, AiActionRecord.FAILED, r.status)
        assertEquals(AiActionRecord.FAILED, repo.snapshot().aiAction(r.id)!!.status)
        assertEquals(s.availability, repo.snapshot().availability)
        assertEquals(task, repo.snapshot().tasks.single())
    }
}
