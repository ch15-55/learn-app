package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ExamWeekTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private val mode = ExamWeekMode("2026-10-20", "2026-10-26", "期末周")
    private fun snapshot(vararg tasks: LearningTask) = StudySnapshot(
        tasks = tasks.toList(),
        versions = listOf(rec("exam-week-mode", mode))
    )

    @Test fun `validation rejects past reversed and too long ranges`() {
        val today = LocalDate.parse("2026-10-19")
        assertNotNull(validateExamWeek("2026-10-18", "2026-10-25", today))
        assertNotNull(validateExamWeek("2026-10-25", "2026-10-20", today))
        assertNotNull(validateExamWeek("2026-10-20", "2027-01-01", today))
        assertNull(validateExamWeek("2026-10-20", "2026-10-26", today))
    }

    @Test fun `factor reduces new learning then tapers after end`() {
        val s = snapshot()
        assertEquals(1.0, s.examFactor(LocalDate.parse("2026-10-19")), 1e-9)
        assertEquals(0.35, s.examFactor(LocalDate.parse("2026-10-20")), 1e-9)
        assertEquals(0.35, s.examFactor(LocalDate.parse("2026-10-26")), 1e-9)
        assertEquals(0.6, s.examFactor(LocalDate.parse("2026-10-27")), 1e-9)
        assertEquals(0.8, s.examFactor(LocalDate.parse("2026-10-28")), 1e-9)
        assertEquals(1.0, s.examFactor(LocalDate.parse("2026-10-29")), 1e-9)
    }

    @Test fun `adjusted minutes never below minimum or above target`() {
        assertEquals(31, examAdjustedMinutes(90, 0.35))
        assertEquals(54, examAdjustedMinutes(90, 0.6))
        assertEquals(15, examAdjustedMinutes(30, 0.35))
        assertEquals(90, examAdjustedMinutes(90, 1.0))
    }

    @Test fun `preview counts only unfinished foundation tasks`() {
        val s = snapshot(
            LearningTask("a", "n1", "2026-10-20", "新学", 60, "基础"),
            LearningTask("b", "n1", "2026-10-20", "复习", 30, "复习"),
            LearningTask("c", "n1", "2026-10-21", "已完成", 60, "基础", status = "已完成")
        )
        val preview = s.examPreview(mode)
        assertEquals(10, preview.size) // 7 天 + 3 天恢复
        assertEquals(1, preview.first { it.date == "2026-10-20" }.newTasks)
        assertEquals(0, preview.first { it.date == "2026-10-21" }.newTasks)
    }

    @Test fun `inactive mode has no effect`() {
        val s = StudySnapshot(versions = listOf(rec("exam-week-mode", mode.copy(active = false))))
        assertEquals(1.0, s.examFactor(LocalDate.parse("2026-10-20")), 1e-9)
    }
}
