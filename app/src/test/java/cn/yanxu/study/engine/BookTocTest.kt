package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class BookTocTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))

    @Test fun `parse toc keeps lines with pages and ignores guesses`() {
        val text = """
            第一章 极限 12
            1.1 函数与映射 3
            第二章 导数
            2.1 定义 45
            附录 2001
        """.trimIndent()
        val entries = parseTocText(text)
        assertEquals(3, entries.size)
        assertEquals("第一章", entries[0].chapter)
        assertEquals(12, entries[0].page)
        assertEquals("1.1", entries[1].chapter)
        assertEquals("函数与映射", entries[1].title)
        assertFalse(entries[0].pageVerified)
    }

    @Test fun `page label distinguishes verified unverified and missing`() {
        assertEquals("P12（已核实）", tocPageLabel(TocEntry("第一章", "极限", 12, true)))
        assertEquals("P12（待核实）", tocPageLabel(TocEntry("第一章", "极限", 12, false)))
        assertEquals("页码待核实", tocPageLabel(TocEntry("第一章", "极限", null, false)))
    }

    @Test fun `ai parser rejects non json and fabricated pages`() {
        assertTrue(AiTocPrompt.parse("不是 JSON") is AiTocResult.Failure)
        val result = AiTocPrompt.parse("""{"entries":[{"chapter":"第一章","title":"极限","page":12},{"chapter":"第一章","title":"无页码","page":null},{"title":"坏页码","page":9999}]}""")
        assertTrue(result is AiTocResult.Success)
        val entries = (result as AiTocResult.Success).entries
        assertEquals(3, entries.size)
        assertNull(entries[1].page)
        assertNull(entries[2].page)
        assertFalse(entries[0].pageVerified)
    }

    @Test fun `book toc is stored per book and edition`() {
        val toc = BookToc("张宇", "2027版", listOf(TocEntry("第一章", "极限", 12, true)), 2)
        val s = StudySnapshot(versions = listOf(rec(tocKey("张宇", "2027版"), toc)))
        assertEquals(toc, s.bookToc("张宇", "2027版"))
        assertNull(s.bookToc("张宇", "2026版"))
    }
}
