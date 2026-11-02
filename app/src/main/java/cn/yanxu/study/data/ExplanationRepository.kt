package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.ExplanationRecord
import cn.yanxu.study.engine.statementFingerprint
import cn.yanxu.study.engine.synthesizedWrongMeta

/**
 * C25：讲题解释与 AI 反馈只作学习记录，不写成绩/掌握。
 *
 * 2026-11-02（A36 复核）：反馈必须绑定到**当前这一版**题干。
 * 之前落库记录里没有题干指纹/修订号，迟到反馈照样写进库并当成"上次讲题"，
 * 错题被删后还会留下孤儿记录。现在：
 * - 错题已经不在 → 不写孤儿记录；
 * - 题干或配图改过 → 指纹对不上，拒绝落库并说明原因。
 */
suspend fun Repository.saveExplanation(
    wrongId: String,
    explanation: String,
    feedback: String,
    ok: Boolean,
    fingerprint: String = ""
) = db.withTransaction {
    require(wrongId.isNotBlank() && explanation.isNotBlank()) { "解释不能为空" }
    val s = snapshot()
    val wrong = s.wrong.firstOrNull { it.id == wrongId } ?: error("这道错题已不在记录里，没有保存这条反馈")
    val meta = s.wrongMeta(wrongId) ?: s.synthesizedWrongMeta(wrong)
    val current = statementFingerprint(
        meta.statement.ifBlank { wrong.reason },
        meta.roles(ImageRoles.ORIGINAL) + meta.roles(ImageRoles.CORRECTION),
        meta.aiRevision
    )
    require(fingerprint.isBlank() || fingerprint == current) {
        "这道题的题干在你提问之后又改过，这条反馈没有写入；请按当前题干重新讲一次"
    }
    val key = "wrong-explanations:$wrongId"
    val list = s.record<List<ExplanationRecord>>(key).orEmpty()
    putRecord(
        key,
        (list + ExplanationRecord(
            wrongId = wrongId,
            explanation = explanation.trim().take(3000),
            feedback = feedback.trim().take(3000),
            ok = ok,
            createdAt = System.currentTimeMillis(),
            statementFingerprint = current,
            revision = meta.aiRevision
        )).takeLast(20)
    )
    appendWrongAudit(wrongId, "explain", if (ok) "我来讲这道题：AI 已给反馈" else "我来讲这道题：反馈未保存")
    Unit
}

fun StudySnapshot.explanations(wrongId: String): List<ExplanationRecord> =
    record<List<ExplanationRecord>>("wrong-explanations:$wrongId").orEmpty()
