package cn.yanxu.study.engine

import cn.yanxu.study.data.*

/** C22：错题打印复习版。题目页只放题面/图片/答题空间；答案解析单独成页。 */
data class PrintQuestion(
    val number: Int,
    val title: String,
    val statement: String,
    val imageId: String?,
    val crop: CropRect?,
    val source: String
)

data class PrintSheet(
    val questions: List<PrintQuestion>,
    val answers: List<String>,
    val includeImages: Boolean,
    val answerSpaceLines: Int
)

/**
 * 2026-11-02（A42）：一段文本在某一页上要画的行区间与占用高度。
 * [firstLine]/[lastLine] 是行号（含端点），[consumed] 是这些行真实占掉的高度。
 */
data class TextPagePlan(val firstLine: Int, val lastLine: Int, val consumed: Float)

/**
 * 2026-11-02（A42）：按**真实行高**把一段文本切成若干页。
 *
 * [lineTops]/[lineBottoms] 是逐行的上/下边界，与 StaticLayout.getLineTop/getLineBottom 同口径。
 * 第一页用 [firstCapacity]，后续页用 [nextCapacity]（通常是一整页的可用高度）。
 *
 * 不会丢行：当前页连一行都放不下时，这一行整体落到下一页；
 * 单行高于整页时也照样画，不做静默截断 —— 旧实现按固定估值换页，
 * 长题干和长解析会被整段画到页外裁掉。
 */
fun planTextPages(
    lineTops: List<Float>,
    lineBottoms: List<Float>,
    firstCapacity: Float,
    nextCapacity: Float = firstCapacity,
    startLine: Int = 0
): List<TextPagePlan> {
    if (startLine >= lineTops.size || lineTops.size != lineBottoms.size) return emptyList()
    val pages = mutableListOf<TextPagePlan>()
    var line = startLine
    var capacity = firstCapacity
    while (line < lineTops.size) {
        val top = lineTops[line]
        var fit = line
        while (fit < lineTops.size && lineBottoms[fit] - top <= capacity) fit++
        if (fit == line) fit = line + 1
        val last = fit - 1
        pages += TextPagePlan(line, last, lineBottoms[last] - top)
        line = fit
        capacity = nextCapacity
    }
    return pages
}

fun StudySnapshot.printSheet(
    wrongIds: List<String>,
    includeImages: Boolean = true,
    answerSpaceLines: Int = 6,
    includeAnswers: Boolean = true
): PrintSheet {
    val selected = wrongIds.distinct().take(8).mapNotNull { id -> wrong.find { it.id == id } }
    val questions = selected.mapIndexed { index, wrong ->
        val meta = wrongMeta(wrong.id) ?: synthesizedWrongMeta(wrong)
        val node = nodes.find { it.id == wrong.nodeId }
        // 2026-11-02（A41）：小测错题保存的是题面快照，打印必须展开成题面和选项，
        // 不能把内部 JSON 当正文，也不能只留题干丢掉选项。
        val snap = parseWrongSnapshot(wrong.solution)
        val statement = buildString {
            append(meta.statement.ifBlank { wrong.reason }.ifBlank { snap?.question?.prompt ?: "（这道题只有原图，请按原图作答）" })
            val options = snap?.question?.options.orEmpty()
            if (options.isNotEmpty()) {
                append("\n")
                options.forEachIndexed { i, option -> append("\n${('A'.code + i).toChar()}. $option") }
            }
        }
        PrintQuestion(
            number = index + 1,
            title = node?.title ?: "错题",
            statement = statement,
            imageId = meta.roles(ImageRoles.ORIGINAL).firstOrNull(),
            crop = CropRect.parse(meta.crop),
            source = listOfNotNull(
                meta.sourceBook.takeIf { it.isNotBlank() },
                meta.sourceLocator.takeIf { it.isNotBlank() },
                meta.sourceType.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
        )
    }
    val answers = if (!includeAnswers) emptyList() else selected.map { wrong ->
        // 2026-11-02（A41）：小测错题打印"正确答案 + 解析"，不输出 yanxu-wrong-v1 内部快照。
        // 2026-11-02（A08 复核）：用户自己写的订正独立保存，打印时优先用用户的订正，
        // 没有订正才回落到快照的"正确答案 + 解析"。
        val snap = parseWrongSnapshot(wrong.solution)
        val userAnswer = wrongCorrectionText(wrong, wrongMeta(wrong.id) ?: synthesizedWrongMeta(wrong))
        if (userAnswer.isNotBlank()) {
            userAnswer
        } else if (snap != null) {
            val q = snap.question
            val correct = q.answers.mapNotNull { q.options.getOrNull(it) }.joinToString("、")
            buildString {
                append("正确答案：${correct.ifBlank { "未记录正确答案" }}")
                if (q.explanation.isNotBlank()) append("\n解析：${q.explanation}")
            }
        } else {
            wrong.solution.ifBlank { "未记录订正；请回到原题记录，不在这里编造答案。" }
        }
    }
    return PrintSheet(questions, answers, includeImages, answerSpaceLines.coerceIn(0, 12))
}
