package cn.yanxu.study.engine

import cn.yanxu.study.data.*

/** F04：C13 纸书结果中需要回访的题号；只包含错、蒙对、不确定，正确题不回访。 */
fun PaperResultBatch.revisitNumbers(): List<Int> =
    entries.filter { it.outcome in setOf("错", "蒙对", "不会") }.map { it.number }.distinct().sorted()

fun paperWrongKey(batchId: String, number: Int): String = "$batchId#$number"

/** 所有纸书结果批次，按时间倒序；用于回访入口。 */
fun StudySnapshot.allPaperBatches(): List<PaperResultBatch> =
    versions.filter { it.id.startsWith("paper-results:") }
        .mapNotNull { record<List<PaperResultBatch>>(it.id) }
        .flatten()
        .sortedByDescending { it.createdAt }

fun StudySnapshot.paperWrongs(batch: PaperResultBatch): List<WrongQuestion> {
    val numbers = batch.revisitNumbers().toSet()
    return wrong.filter { w ->
        val meta = wrongMeta(w.id) ?: synthesizedWrongMeta(w)
        meta.paperBatchId == batch.id && meta.paperNumber in numbers
    }
}
