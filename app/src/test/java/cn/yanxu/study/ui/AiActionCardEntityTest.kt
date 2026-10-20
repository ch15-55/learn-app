package cn.yanxu.study.ui

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

/**
 * S02 / I01 配套 JVM 用例：助手结果卡根据 record.tool 推断直达按钮。
 * 任务笔记（tasknotes.*）走任务入口，概念卡（notes.*）走概念卡入口；
 * 错题、书签、课表、提醒、备份交接各自去自己的详情或设置。
 *
 * 这些类不依赖 Compose 或 ViewModel，可在纯 JVM 环境复现"只用先判语义"的判据。
 */
class AiActionCardEntityTest {
    @Test fun `local data ids never accidentally route to a task`() {
        val snap = StudySnapshot(tasks = listOf(LearningTask("shared", "math-1", "2026-10-20", "学习", 30)))
        val rec = AiActionRecord("r", "req", "data.update", """{"args":{"type":"vocab","id":"shared"}}""", entityIds = listOf("shared"))
        assertEquals(CardEntityType.Other, detectEntityType(rec, snap))
        assertEquals(CardEntityType.Wrong, detectEntityType(rec.copy(request = """{"args":{"type":"wrongcontent","id":"shared"}}"""), snap))
    }

    private val gson = Gson()

    private fun noteRecord(tool: String, id: String = "n1") = AiActionRecord(
        id = "r-note-$tool-$id", requestId = "req", tool = tool, request = "",
        status = AiActionRecord.DONE, summary = "ok", entityIds = listOf(id)
    )

    private fun taskNoteRecord(tool: String, id: String = "t1") = AiActionRecord(
        id = "r-taskn-$tool-$id", requestId = "req", tool = tool, request = "",
        status = AiActionRecord.DONE, summary = "ok", entityIds = listOf(id)
    )

    @Test fun `task tools route to Task`() {
        listOf("task.move", "tasks.create", "tasks.update", "tasks.remove", "task.defer", "task.replan",
            "tasknotes.update", "paperresult.record", "score.correct", "time.correct")
            .forEach { tool ->
                assertEquals("tool=$tool", CardEntityType.Task, detectEntityType(taskNoteRecord(tool), null))
            }
    }

    @Test fun `notes tools route to Note and never Task`() {
        listOf("notes.create", "notes.update", "notes.delete").forEach { tool ->
            val type = detectEntityType(noteRecord(tool), null)
            assertEquals("tool=$tool", CardEntityType.Note, type)
            assertNotEquals("tasknote must not classify as task", CardEntityType.Task, type)
        }
    }

    @Test fun `wrong bookmark timetable reminders backup route to their own entity`() {
        assertEquals(CardEntityType.Wrong, detectEntityType(noteRecord("wrong.update", "w1"), null))
        assertEquals(CardEntityType.Wrong, detectEntityType(noteRecord("wrong.archive", "w1"), null))
        assertEquals(CardEntityType.Bookmark, detectEntityType(noteRecord("bookmark.update", "math-1"), null))
        assertEquals(CardEntityType.Timetable, detectEntityType(noteRecord("timetable.add", "c1"), null))
        assertEquals(CardEntityType.Timetable, detectEntityType(noteRecord("timetable.update", "c1"), null))
        assertEquals(CardEntityType.Reminder, detectEntityType(noteRecord("reminders.update"), null))
        assertEquals(CardEntityType.Backup, detectEntityType(noteRecord("backup.prepare"), null))
    }

    @Test fun `prefs and undo go to Other`() {
        assertEquals(CardEntityType.Other, detectEntityType(noteRecord("prefs.update"), null))
        assertEquals(CardEntityType.Other, detectEntityType(noteRecord("undo.last"), null))
    }

    @Test fun `fallback matches by entity id when tool is blank`() {
        val card = ConceptCard("c1", "Cache 映射", "笔记", "", "", "", 0, 0)
        val course = CourseSchedule("course-1", "高数", 1, 480, 600, 1, 20, 0, "", "大学课程", "")
        val task = LearningTask("t1", "math-1", "2026-10-20", "学习", 30)
        val snap = StudySnapshot(
            tasks = listOf(task), courses = listOf(course),
            versions = listOf(StudyPlanVersion("concept-card:c1", 1, 1, gson.toJson(card)))
        )
        assertEquals(CardEntityType.Task, fallbackByEntityIds(listOf("t1"), snap))
        assertEquals(CardEntityType.Note, fallbackByEntityIds(listOf("c1"), snap))
        assertEquals(CardEntityType.Timetable, fallbackByEntityIds(listOf("course-1"), snap))
        assertEquals(CardEntityType.Other, fallbackByEntityIds(listOf("unknown"), snap))
        assertEquals(CardEntityType.Other, fallbackByEntityIds(emptyList(), snap))
        assertEquals(CardEntityType.Other, fallbackByEntityIds(listOf("t1"), null))
    }

    @Test fun `unknown tool still falls back to entity match`() {
        val task = LearningTask("t1", "math-1", "2026-10-20", "学习", 30)
        val snap = StudySnapshot(tasks = listOf(task))
        assertEquals(CardEntityType.Task, detectEntityType(taskNoteRecord("custom.tool"), snap))
    }

    /**
     * 关键不混淆：notes.update 改的是概念卡，tasknotes.update 改的是任务本身。
     * 助手结果卡给出错误的直达动作，会让用户以为笔记改动发生在任务行，反之亦然。
     */
    @Test fun `notes and tasknotes are never conflated`() {
        val task = LearningTask("t1", "math-1", "2026-10-20", "学习", 30)
        val card = ConceptCard("c1", "Cache 映射", "笔记", "", "", "", 0, 0)
        val snap = StudySnapshot(
            tasks = listOf(task),
            versions = listOf(StudyPlanVersion("concept-card:c1", 1, 1, gson.toJson(card)))
        )
        assertEquals(CardEntityType.Note, detectEntityType(noteRecord("notes.update", "c1"), snap))
        assertEquals(CardEntityType.Task, detectEntityType(taskNoteRecord("tasknotes.update", "t1"), snap))
        // tasknotes 永远走任务入口，即使 entityId 命中概念卡也不走概念卡入口。
        val conflictRecord = noteRecord("tasknotes.update", "c1")
        assertEquals(CardEntityType.Task, detectEntityType(conflictRecord, snap))
    }
}
