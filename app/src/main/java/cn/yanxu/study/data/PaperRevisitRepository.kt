package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.paperWrongs
import cn.yanxu.study.engine.revisitNumbers

/**
 * F04：把 C13 纸书结果里的错/蒙对/不确定题号转进同一错题本。
 * 只记书册、章节与题号，不要求抄整题；以 paperBatchId+题号幂等，重复点击不复制。
 */
suspend fun Repository.convertPaperWrongs(batch: PaperResultBatch): Int {
    val s = snapshot()
    val task = s.tasks.find { it.id == batch.taskId } ?: error("这项纸书练习的原始任务已不在记录里")
    val existing = s.wrongMetaList().filter { it.paperBatchId == batch.id }.map { it.paperNumber }.toSet()
    var created = 0
    batch.revisitNumbers().filterNot { it in existing }.forEach { number ->
        val locator = listOf(batch.section, "第${number}题").filter { it.isNotBlank() }.joinToString(" · ")
        addWrongFromCapture(
            task = task,
            statement = "《${batch.book.ifBlank { "纸书练习" }}》$locator",
            originalRecognition = "纸书第${number}题",
            imageRoles = emptyList(),
            errorTypes = listOf("待确认"),
            sourceType = "纸书自评",
            sourceBook = batch.book,
            sourceLocator = locator,
            paperBatchId = batch.id,
            paperNumber = number
        )
        created++
    }
    return created
}

suspend fun Repository.paperBatchWrongIds(batch: PaperResultBatch): List<String> = db.withTransaction {
    snapshot().paperWrongs(batch).map { it.id }
}
