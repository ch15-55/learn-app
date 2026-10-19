package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.ReadingEvidenceCorrection

/** C32：保存对证据说明的本地纠正，不改题库原文，也不改成绩。 */
suspend fun Repository.saveReadingEvidenceCorrection(questionId: String, note: String) = db.withTransaction {
    require(questionId.isNotBlank() && note.isNotBlank()) { "纠正内容不能为空" }
    val s = snapshot()
    val list = s.record<List<ReadingEvidenceCorrection>>("reading-evidence-corrections").orEmpty()
        .filter { it.questionId != questionId } + ReadingEvidenceCorrection(questionId, note.trim().take(300))
    putRecord("reading-evidence-corrections", list.takeLast(100))
    appendOperation("reading-evidence-correction", questionId, "本地纠正证据说明")
    Unit
}
