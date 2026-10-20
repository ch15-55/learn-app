package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.examBaskets
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * F10 缺口领域：任务、任务笔记、课表、纸书自评、复习篮子、提醒、备份交接，以及 A06 只读授权。
 */
@RunWith(AndroidJUnit4::class)
class AiActionNewToolsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now()

    private class FakeSettings : AiSettingsBridge {
        var hour = 19
        var reminders = false
        var schedule = false
        var rollover = true
        override fun reminderHour() = hour
        override fun remindersEnabled() = reminders
        override fun scheduleReminders() = schedule
        override fun rolloverNotify() = rollover
        override suspend fun update(hour: Int?, reminders: Boolean?, schedule: Boolean?, rollover: Boolean?): String {
            if (hour != null) this.hour = hour
            if (reminders != null) this.reminders = reminders
            if (schedule != null) this.schedule = schedule
            if (rollover != null) this.rollover = rollover
            return "已更新提醒：每日提醒${if (this.reminders) "开" else "关"} ${this.hour} 点"
        }
    }

    @Before fun setUp() = runBlocking {
        context.deleteDatabase("ai-tools.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "ai-tools.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("n-$it", it, 0, 1440) })
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("ai-tools.db")
    }

    private fun args(json: String) = JsonParser.parseString(json).asJsonObject
    private fun call(tool: String, argJson: String = "{}", requestId: String = "req") =
        AiActionCall(tool, requestId, args(argJson), """{"tool":"$tool","requestId":"$requestId","args":$argJson}""")

    @Test fun readOnlyAuthorizationBlocksWritesButAllowsQueries() = runBlocking {
        val now = System.currentTimeMillis()
        repo.putRecord("concept-card:c1", ConceptCard("c1", "Cache", "解释", createdAt = now, updatedAt = now))
        val readOnly = AiAuthPolicy.of("只总结这份材料，别改任何东西", hasMaterials = true)
        val write = repo.runAiAction(call("notes.update", """{"id":"c1","title":"被材料诱导改名"}""", "w1"), "s", "m", auth = readOnly)
        assertEquals(AiActionRecord.FAILED, write.status)
        assertTrue(write.summary.contains("只要求分析"))
        assertEquals("Cache", repo.snapshot().conceptCards().single().title)
        val query = repo.runAiAction(call("notes.query", """{"query":"Cache"}""", "q1"), "s", "m", auth = readOnly)
        assertEquals(AiActionRecord.DONE, query.status)
    }

    @Test fun createTaskLandsWithAssignmentAndUndoes() = runBlocking {
        val rec = repo.runAiAction(call("tasks.create", """{"nodeId":"math-008","date":"${today.plusDays(1)}","minutes":30,"startMinute":600}""", "c1"), "s", "m")
        assertEquals(AiActionRecord.DONE, rec.status)
        assertTrue(rec.undoable)
        val taskId = rec.entityIds.first()
        val s = repo.snapshot()
        assertTrue(s.tasks.any { it.id == taskId && it.date == today.plusDays(1).toString() })
        assertTrue(s.assignments.any { it.taskId == taskId && it.startMinute == 600 })
        repo.undoAiAction(rec.id)
        assertFalse(repo.snapshot().tasks.any { it.id == taskId })
        assertFalse(repo.snapshot().assignments.any { it.taskId == taskId })
    }

    @Test fun removeTaskRequiresConfirmationAndRestoresOnUndo() = runBlocking {
        val rec = repo.runAiAction(call("tasks.create", """{"nodeId":"math-008","date":"${today.plusDays(1)}","minutes":25}""", "c2"), "s", "m")
        val taskId = rec.entityIds.first()
        val preview = repo.runAiAction(call("tasks.remove", """{"taskId":"$taskId"}""", "r1"), "s", "m")
        assertEquals(AiActionRecord.PREVIEW, preview.status)
        assertTrue(repo.snapshot().tasks.any { it.id == taskId })
        val done = repo.confirmAiAction(preview.id)
        assertEquals(AiActionRecord.DONE, done.status)
        assertFalse(repo.snapshot().tasks.any { it.id == taskId })
        repo.undoAiAction(done.id)
        assertTrue("撤回恢复任务与时段", repo.snapshot().tasks.any { it.id == taskId })
        assertTrue(repo.snapshot().assignments.any { it.taskId == taskId })
    }

    @Test fun taskNoteEditRespectsUnsavedDraft() = runBlocking {
        val rec = repo.runAiAction(call("tasks.create", """{"nodeId":"math-008","date":"${today.plusDays(1)}","minutes":25}""", "c3"), "s", "m")
        val taskId = rec.entityIds.first()
        repo.putRecord("task-note-draft:$taskId", "用户正在输入但还没保存")
        val blocked = repo.runAiAction(call("tasknotes.update", """{"taskId":"$taskId","note":"助手想覆盖"}""", "n1"), "s", "m")
        assertEquals(AiActionRecord.FAILED, blocked.status)
        assertTrue(blocked.summary.contains("草稿"))
        assertNotEquals("助手想覆盖", repo.snapshot().tasks.single { it.id == taskId }.note)

        repo.dao.deleteVersion("task-note-draft:$taskId")
        val ok = repo.runAiAction(call("tasknotes.update", """{"taskId":"$taskId","note":"整理后的笔记"}""", "n2"), "s", "m")
        assertEquals(AiActionRecord.DONE, ok.status)
        assertEquals("整理后的笔记", repo.snapshot().tasks.single { it.id == taskId }.note)
        repo.undoAiAction(ok.id)
        assertNotEquals("整理后的笔记", repo.snapshot().tasks.single { it.id == taskId }.note)
    }

    @Test fun courseAddUpdateAndRemoveAreRealAndUndoable() = runBlocking {
        val add = repo.runAiAction(call("timetable.add",
            """{"name":"数据结构","dayOfWeek":7,"startMinute":360,"endMinute":420,"firstWeek":1,"lastWeek":20}""", "a1"), "s", "m")
        assertEquals(AiActionRecord.DONE, add.status)
        val courseId = add.entityIds.first()
        assertTrue(repo.snapshot().courses.any { it.id == courseId && it.name == "数据结构" })
        val update = repo.runAiAction(call("timetable.update", """{"id":"$courseId","name":"数据结构（实验）","startMinute":370,"endMinute":430}""", "u1"), "s", "m")
        assertEquals(AiActionRecord.DONE, update.status)
        assertEquals("数据结构（实验）", repo.snapshot().courses.single { it.id == courseId }.name)
        val preview = repo.runAiAction(call("timetable.remove", """{"id":"$courseId"}""", "d1"), "s", "m")
        assertEquals(AiActionRecord.PREVIEW, preview.status)
        val removed = repo.confirmAiAction(preview.id)
        assertEquals(AiActionRecord.DONE, removed.status)
        assertFalse(repo.snapshot().courses.any { it.id == courseId })
        repo.undoAiAction(removed.id)
        assertTrue("撤回删除恢复课程", repo.snapshot().courses.any { it.id == courseId })
    }

    @Test fun paperResultBasketAndRemindersLandAndUndo() = runBlocking {
        val taskRec = repo.runAiAction(call("tasks.create", """{"nodeId":"math-008","date":"${today.plusDays(1)}","minutes":25}""", "c4"), "s", "m")
        val taskId = taskRec.entityIds.first()
        val paper = repo.runAiAction(call("paperresult.record", """{"taskId":"$taskId","number":3,"outcome":"对"}""", "p1"), "s", "m")
        assertEquals(AiActionRecord.DONE, paper.status)
        assertEquals("对", repo.snapshot().paperBatches(taskId).single().entries.single().outcome)
        assertTrue(repo.snapshot().paperBatches(taskId).single().entries.single().selfReport)
        repo.undoAiAction(paper.id)
        assertTrue(repo.snapshot().paperBatches(taskId).isEmpty())

        val wrong = repo.addWrongFromCapture(repo.snapshot().tasks.single { it.id == taskId }, "错了")
        val basket = repo.runAiAction(call("review.basket", """{"wrongId":"${wrong.wrongId}","add":true}""", "b1"), "s", "m")
        assertEquals(AiActionRecord.DONE, basket.status)
        assertTrue(repo.snapshot().examBaskets().any { it.wrongIds.contains(wrong.wrongId) })
        repo.undoAiAction(basket.id)
        assertFalse(repo.snapshot().examBaskets().any { it.wrongIds.contains(wrong.wrongId) })

        val settings = FakeSettings()
        val reminders = repo.runAiAction(call("reminders.update", """{"reminderHour":7,"remindersEnabled":true}""", "rm1"), "s", "m", settings = settings)
        assertEquals(AiActionRecord.DONE, reminders.status)
        assertEquals(7, settings.hour)
        assertTrue(settings.reminders)
        repo.undoAiAction(reminders.id, "撤回", settings)
        assertEquals("撤回要真的把提醒改回去，而不是只写一条记录", 19, settings.hour)
        assertFalse(settings.reminders)
        assertEquals(19, repo.snapshot().record<Int>("ai-reminder-hour"))
    }

    @Test fun backupPrepareIsAHandoffWithoutWritingData() = runBlocking {
        val before = repo.snapshot().tasks.size
        val rec = repo.runAiAction(call("backup.prepare", """{"mode":"export"}""", "bk1"), "s", "m")
        assertEquals(AiActionRecord.DONE, rec.status)
        assertTrue(rec.summary.contains("文件选择器"))
        assertFalse("交接不是数据操作，不应展示撤回", rec.undoable)
        assertEquals(before, repo.snapshot().tasks.size)
    }

    @Test fun unknownCourseAndTaskAreRejectedWithoutWriting() = runBlocking {
        val a = repo.runAiAction(call("timetable.update", """{"id":"missing","name":"X"}""", "x1"), "s", "m")
        assertEquals(AiActionRecord.FAILED, a.status)
        val b = repo.runAiAction(call("tasknotes.update", """{"taskId":"missing","note":"X"}""", "x2"), "s", "m")
        assertEquals(AiActionRecord.FAILED, b.status)
        assertTrue(repo.snapshot().courses.isEmpty())
    }
}
