package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class PrintSheetTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private val node = SyllabusNode("n1", "math", "", "极限", "", "", "", "", 0, "张宇", "", 1)
    private fun wrong(id: String, solution: String = "") = WrongQuestion(id, "t1", "n1", null, "待确认", "题干$id", solution, "2026-10-20", false)

    @Test fun `print sheet limits selection and keeps order`() {
        val ids = (1..12).map { "w$it" }
        val s = StudySnapshot(nodes = listOf(node), wrong = ids.map { wrong(it) })
        val sheet = s.printSheet(ids)
        assertEquals(8, sheet.questions.size)
        assertEquals(1, sheet.questions.first().number)
        assertEquals(8, sheet.questions.last().number)
    }

    @Test fun `answers can be omitted from the question sheet`() {
        val s = StudySnapshot(nodes = listOf(node), wrong = listOf(wrong("w1", "订正内容")))
        val pageOnly = s.printSheet(listOf("w1"), includeAnswers = false)
        assertTrue(pageOnly.answers.isEmpty())
        val full = s.printSheet(listOf("w1"), includeAnswers = true)
        assertEquals(listOf("订正内容"), full.answers)
    }

    @Test fun `missing correction is stated not invented`() {
        val s = StudySnapshot(nodes = listOf(node), wrong = listOf(wrong("w1")))
        val sheet = s.printSheet(listOf("w1"))
        assertTrue(sheet.answers.single().contains("未记录订正"))
    }

    @Test fun `crop and source are carried into the print sheet`() {
        val s = StudySnapshot(
            nodes = listOf(node), wrong = listOf(wrong("w1")),
            versions = listOf(rec("wrong-meta:w1", WrongMeta(
                "w1", "t1", "n1", "识别", "题面", sourceBook = "张宇", sourceLocator = "P12",
                crop = CropRect(0.1f, 0.2f, 0.9f, 0.8f).serialize()
            )))
        )
        val q = s.printSheet(listOf("w1")).questions.single()
        assertEquals("张宇 · P12", q.source)
        assertEquals(0.1f, q.crop!!.left, 0.001f)
        assertEquals("题面", q.statement)
    }
}
