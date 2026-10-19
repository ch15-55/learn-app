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
        PrintQuestion(
            number = index + 1,
            title = node?.title ?: "错题",
            statement = meta.statement.ifBlank { wrong.reason }.ifBlank { "（这道题只有原图，请按原图作答）" },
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
        wrong.solution.ifBlank { "未记录订正；请回到原题记录，不在这里编造答案。" }
    }
    return PrintSheet(questions, answers, includeImages, answerSpaceLines.coerceIn(0, 12))
}
