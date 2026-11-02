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
        val snap = parseWrongSnapshot(wrong.solution)
        if (snap != null) {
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
