package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class MaterialSearchTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private val node = SyllabusNode("n1", "math", "", "极限", "", "", "", "", 0, "", "", 1)
    private fun withText(material: TextMaterial) = StudySnapshot(
        versions = listOf(rec("text-materials", listOf(material)))
    )

    @Test fun `search finds task note and material with task id`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            tasks = listOf(LearningTask("t1", "n1", "2026-10-20", "极限任务", 30, note = "这里记了洛必达的条件", customSource = "阅读：极限的定义与去心邻域"))
        )
        val result = s.searchMaterials("洛必达")
        assertEquals("t1", result.hits.single().taskId)
        assertTrue(result.hits.single().snippet.contains("洛必达"))
        assertTrue(result.note.contains("本机"))
    }

    @Test fun `search finds book passage and concept cards`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            versions = listOf(
                rec("book-progress:n1", BookProgress("n1", "书", "版", passage = "极限只关心去心邻域")),
                rec("concept-card:c1", ConceptCard("c1", "极限", explanation = "ε-δ 定义"))
            )
        )
        assertTrue(s.searchMaterials("去心邻域").hits.any { it.kind == "书签摘录" })
        assertTrue(s.searchMaterials("ε-δ").hits.any { it.kind == "概念卡" })
    }

    @Test fun `search finds wrong records and ignores blanks`() {
        val s = StudySnapshot(wrong = listOf(WrongQuestion("w1", "t1", "n1", null, "计算", "符号写反了", "先定符号", "2026-10-21", false)))
        assertEquals("w1", s.searchMaterials("符号").hits.single().sourceId.removePrefix("wrong:"))
        assertTrue(s.searchMaterials("   ").hits.isEmpty())
    }

    @Test fun `scanned images are reported as unsearchable not guessed`() {
        val s = StudySnapshot(images = listOf(EvidenceImage("i1", "t1", "a.jpg", 1L, "原题")))
        val result = s.searchMaterials("任意")
        assertEquals(1, result.scannedImageCount)
        assertTrue(result.note.contains("不能搜索"))
        assertTrue(result.hits.isEmpty())
    }

    @Test fun `case insensitive and limit applied`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            tasks = (1..5).map { LearningTask("t$it", "n1", "2026-10-20", "Task", 30, note = "Keyword $it") }
        )
        assertEquals(3, s.searchMaterials("keyword", limit = 3).hits.size)
    }

    @Test fun `text material finds page marker with context`() {
        val s = StudySnapshot(
            versions = listOf(rec("text-materials", listOf(
                TextMaterial("m1", "公式表", "[p12]\n牛顿-莱布尼茨公式\n[p13]\n泰勒公式")
            )))
        )
        val hit = s.searchMaterials("莱布尼茨").hits.single()
        assertEquals("text:m1", hit.sourceId)
        assertEquals(12, hit.page)
        assertTrue(hit.snippet.contains("莱布尼茨"))
    }

    @Test fun `pdf linked text keeps pdf id and page for jump`() {
        val s = StudySnapshot(
            versions = listOf(rec("text-materials", listOf(
                TextMaterial("m2", "PDF 第3页", "[p3]\n极限的定义", pdfId = "pdf1")
            )))
        )
        val hit = s.searchMaterials("极限").hits.single()
        assertEquals("pdf1", hit.pdfId)
        assertEquals(3, hit.page)
    }

    @Test fun mixedMarkersChooseNearestPrecedingPosition() {
        val examples = listOf(
            "[p90]\n旧文字\n第 2 页\n目标" to 2,
            "第90页\n旧文字\n---2---\n目标" to 2,
            "---90---\n旧文字\n[p2]\n目标" to 2
        )
        examples.forEachIndexed { index, (text, expectedPage) ->
            val hit = withText(TextMaterial("mixed-$index", "合成资料", text))
                .searchMaterials("目标").hits.single()
            assertEquals("mixed marker case $index", expectedPage, hit.page)
        }
    }

    @Test fun pageResetsAndAbsentOrInvalidMarkersStayHonest() {
        val examples: List<Pair<String, Int?>> = listOf(
            "[p9]\n旧文字\n[p2]\n目标" to 2,
            "没有页码的目标" to null,
            "目标\n[p7]" to null,
            "[p7]\n旧文字\n[p0]\n目标" to 7,
            "第 0 页\n目标" to null,
            "---0---\n目标" to null
        )
        examples.forEachIndexed { index, (text, expectedPage) ->
            val hit = withText(TextMaterial("page-$index", "合成资料", text))
                .searchMaterials("目标").hits.single()
            assertEquals("page boundary case $index", expectedPage, hit.page)
        }
    }

    @Test fun unicodeCaseMappingKeepsOriginalTextCoordinates() {
        val hit = withText(TextMaterial("unicode", "合成资料", "İ".repeat(100) + "关键词\n[p7]"))
            .searchMaterials("关键词").hits.single()
        assertEquals("…" + "İ".repeat(40) + "关键词 [p7]", hit.snippet)
        assertNull("命中之后的标记不能用于定位", hit.page)
    }

    @Test fun explicitPdfPageMetadataPreservesSourceIdentityWithoutMarker() {
        val hit = withText(TextMaterial(
            "ocr-page", "合成单页文字", "这里只有关键词，没有内嵌页码标记。",
            taskId = "task-ocr", pdfId = "pdf-source", page = 7
        )).searchMaterials("关键词").hits.single()
        assertEquals("text:ocr-page", hit.sourceId)
        assertEquals("task-ocr", hit.taskId)
        assertEquals("pdf-source", hit.pdfId)
        assertNull("文字资料没有 nodeId，不能猜节点", hit.nodeId)
        assertEquals(7, hit.page)
    }

    @Test fun explicitPdfPageMetadataWinsOverBodyPageMarkers() {
        val examples = listOf(
            Triple("[p2]\n关键词", 7, 7),
            Triple("第2页\n关键词", 7, 7),
            Triple("[p90]\n旧文字\n第 2 页\n关键词", 0, 2)
        )
        examples.forEachIndexed { index, (text, savedPage, expectedPage) ->
            val hit = withText(TextMaterial(
                "ocr-body-$index", "合成单页文字", text,
                taskId = "task-ocr", pdfId = "pdf-source", page = savedPage
            )).searchMaterials("关键词").hits.single()
            assertEquals("pdf-source", hit.pdfId)
            assertEquals("OCR source page case $index", expectedPage, hit.page)
        }
    }
}
