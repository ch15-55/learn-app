package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class PaperExamTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private val groups = listOf(
        PaperExamGroup("第1组", 60, score = 8, maximum = 10),
        PaperExamGroup("第2组", 60, score = 10, maximum = 10, selfScored = false),
        PaperExamGroup("第3组", 60, score = 7, maximum = 10)
    )
    private fun session(status: String = "active") = PaperExamSession("mock:1", "数学一", "张宇八套卷", 2026, 180, groups, status = status)

    @Test fun `session total score and self-scored groups`() {
        val s = session()
        assertEquals(25, s.totalScore)
        assertEquals(30, s.totalMaximum)
        assertEquals(2, s.selfScoredGroups)
        s.validate()
    }

    @Test fun `duration must match and score cannot exceed maximum`() {
        val bad = session().copy(totalMinutes = 200)
        assertTrue(runCatching { bad.validate() }.isFailure)
        val over = session().copy(groups = listOf(groups[0].copy(score = 11)))
        assertTrue(runCatching { over.validate() }.isFailure)
    }

    @Test fun `summary says this is not a predicted score`() {
        val text = session().summary()
        assertTrue(text.contains("25 / 30"))
        assertTrue(text.contains("不换算成考研预测分"))
        assertTrue(text.contains("自评"))
    }

    @Test fun `default groups split total minutes with remainder`() {
        val g = defaultPaperGroups(180, 4)
        assertEquals(4, g.size)
        assertEquals(180, g.sumOf { it.allottedMinutes })
        assertEquals(listOf(45, 45, 45, 45), g.map { it.allottedMinutes })
        val odd = defaultPaperGroups(181, 3)
        assertEquals(181, odd.sumOf { it.allottedMinutes })
    }

    @Test fun `active paper exam only points at an unfinished whole-exam task`() {
        val task = LearningTask("mock:1", "n1", "2026-10-19", "整卷", 180, "整卷", status = "学习中")
        val s = StudySnapshot(tasks = listOf(task), versions = listOf(rec("paper-exam-active", "mock:1")))
        assertEquals("mock:1", s.activePaperExamTaskId())
        val done = StudySnapshot(tasks = listOf(task.copy(status = "已完成")), versions = listOf(rec("paper-exam-active", "mock:1")))
        assertNull(done.activePaperExamTaskId())
    }
}
