package cn.yanxu.study.engine

import cn.yanxu.study.data.*

/**
 * C50：资料内文字查找。只搜索本机真实存在的文本字段（任务材料/笔记、书签摘录、错题记录、概念卡）；
 * 照片与扫描页没有文本层时明确标为不可搜索，不猜命中位置，也不用模型生成“找到”的结果。
 */
data class MaterialHit(
    val sourceId: String,
    val kind: String,
    val label: String,
    val snippet: String,
    val taskId: String? = null,
    val nodeId: String? = null,
    val page: Int? = null,
    val pdfId: String? = null
)

data class MaterialSearchResult(
    val hits: List<MaterialHit>,
    val scannedImageCount: Int,
    val note: String
)

fun StudySnapshot.searchMaterials(query: String, limit: Int = 30): MaterialSearchResult {
    val q = query.trim()
    if (q.isBlank()) return MaterialSearchResult(emptyList(), images.size, "输入关键词后再查找。")
    val hits = mutableListOf<MaterialHit>()

    fun add(sourceId: String, kind: String, label: String, text: String, taskId: String? = null, nodeId: String? = null, page: Int? = null, pdfId: String? = null) {
        if (text.isBlank()) return
        val index = text.indexOf(q, ignoreCase = true)
        if (index < 0) return
        val start = (index - 40).coerceAtLeast(0)
        val end = (index + q.length + 40).coerceAtMost(text.length)
        val snippet = (if (start > 0) "…" else "") + text.substring(start, end).replace('\n', ' ') + (if (end < text.length) "…" else "")
        hits += MaterialHit(sourceId, kind, label, snippet, taskId, nodeId, page, pdfId)
    }

    fun pageAt(text: String, index: Int): Int? {
        val before = text.substring(0, index.coerceAtMost(text.length))
        val patterns = listOf(
            Regex("""\[p(\d{1,4})\]""", RegexOption.IGNORE_CASE),
            Regex("""第\s*(\d{1,4})\s*页"""),
            Regex("""---+\s*(\d{1,4})\s*---+""")
        )
        return patterns.mapNotNull { p ->
            p.findAll(before).lastOrNull { it.groupValues[1].toInt() > 0 }
        }.maxByOrNull { it.range.first }?.groupValues?.get(1)?.toIntOrNull()
    }

    tasks.forEach { task ->
        if (task.note.isNotBlank()) add("note:${task.id}", "任务笔记", task.title, task.note, task.id, task.nodeId)
        add("material:${task.id}", "任务材料", task.title, task.customSource, task.id, task.nodeId)
    }
    nodes.forEach { node ->
        val p = progress(node.id)
        if (p.passage.isNotBlank()) add("passage:${node.id}", "书签摘录", "${p.book.ifBlank { node.title }} · ${p.locator}".trim(), p.passage, null, node.id)
        if (p.locator.isNotBlank()) add("locator:${node.id}", "书签位置", node.title, p.locator, null, node.id)
    }
    wrong.forEach { w ->
        val meta = wrongMeta(w.id)
        add("wrong:${w.id}", "错题", w.reason.ifBlank { "错题" }, listOf(meta?.statement.orEmpty(), w.reason, w.solution).joinToString("\n"), w.taskId, w.nodeId)
    }
    conceptCards().forEach { c ->
        add("concept:${c.id}", "概念卡", c.title, listOf(c.explanation, c.example, c.confusion).joinToString("\n"), null, c.nodeId)
    }
    textMaterials().forEach { material ->
        val index = material.text.indexOf(q, ignoreCase = true)
        if (index >= 0) {
            val page = material.page.takeIf { material.pdfId.isNotBlank() && it > 0 }
                ?: pageAt(material.text, index) ?: material.page.takeIf { it > 0 }
            add("text:${material.id}", "文字资料", material.name, material.text, material.taskId.ifBlank { null }, null, page, material.pdfId.ifBlank { null })
        }
    }
    val distinct = hits.distinctBy { it.sourceId }.take(limit.coerceIn(1, 100))
    val scanned = images.size
    val note = if (scanned > 0) {
        "另有 $scanned 张照片/扫描页没有文本层，不能搜索；需要先识别成文字后才能查，这里不猜位置。"
    } else "只搜索本机已有文字；不上传材料。"
    return MaterialSearchResult(distinct, scanned, note)
}
