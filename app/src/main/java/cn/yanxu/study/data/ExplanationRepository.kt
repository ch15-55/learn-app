package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.ExplanationRecord

/** C25：讲题解释与 AI 反馈只作学习记录，不写成绩/掌握。 */
suspend fun Repository.saveExplanation(wrongId: String, explanation: String, feedback: String, ok: Boolean) = db.withTransaction {
    require(wrongId.isNotBlank() && explanation.isNotBlank()) { "解释不能为空" }
    val key = "wrong-explanations:$wrongId"
    val list = snapshot().record<List<ExplanationRecord>>(key).orEmpty()
    putRecord(key, (list + ExplanationRecord(wrongId, explanation.trim().take(3000), feedback.trim().take(3000), ok)).takeLast(20))
    appendWrongAudit(wrongId, "explain", if (ok) "我来讲这道题：AI 已给反馈" else "我来讲这道题：反馈未保存")
    Unit
}

fun StudySnapshot.explanations(wrongId: String): List<ExplanationRecord> =
    record<List<ExplanationRecord>>("wrong-explanations:$wrongId").orEmpty()
