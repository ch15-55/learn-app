package cn.yanxu.study.engine

import com.google.gson.JsonParser

/**
 * C25：我来讲这道题。用户主动写解释后，AI 只指出遗漏与推理跳跃；
 * 评价不直接记作客观正确/已会，也不强制长输入。
 */
data class ExplainFeedback(
    val strengths: List<String>,
    val omissions: List<String>,
    val jumps: List<String>,
    val nextQuestion: String,
    val unclear: Boolean = false
)

sealed class AiExplainResult {
    data class Success(val feedback: ExplainFeedback, val content: String) : AiExplainResult()
    data class Failure(val message: String) : AiExplainResult()
}

/**
 * 2026-11-02（A36 复核）：讲题反馈要记清它是针对**哪一版**题干与解释的。
 * [statementFingerprint] 与错题 AI 分析用同一套口径（题干 + 原图/订正图 + 修订号），
 * [revision] 是当时的 aiRevision。旧记录没有这两个字段，按"旧版本"处理，不当成当前版本。
 */
data class ExplanationRecord(
    val wrongId: String,
    val explanation: String,
    val feedback: String = "",
    val ok: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val statementFingerprint: String = "",
    val revision: Int = 0
)

object ExplainPrompt {
    const val SYSTEM = """你是讲题教练。学生用自己的话解释一道题，你只做三件事：
1. 指出解释里正确的部分（strengths）；
2. 指出遗漏的条件/步骤（omissions）；
3. 指出推理跳跃或未说明的理由（jumps）。
再给一个可以继续自问的问题（nextQuestion）。不要直接给完整答案，不要评判“已掌握”，不要把讲解改写成标准答案。
只输出 JSON：{"strengths":["..."],"omissions":["..."],"jumps":["..."],"nextQuestion":"..."}
如果学生解释过短、无法判断，把 unclear 设为 true，并只给一个澄清问题。"""

    fun user(statement: String, explanation: String): String = buildString {
        appendLine("题目：${statement.take(1200)}")
        appendLine("学生的解释：${explanation.take(2000)}")
        append("请按系统要求输出 JSON。")
    }

    fun parse(content: String): ExplainFeedback? {
        val start = content.indexOf('{'); val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val root = runCatching { JsonParser.parseString(content.substring(start, end + 1)).asJsonObject }.getOrNull() ?: return null
        fun list(key: String) = root.getAsJsonArray(key)?.mapNotNull { runCatching { it.asString.trim() }.getOrNull() }
            ?.filter { it.isNotBlank() }?.take(6).orEmpty()
        val strengths = list("strengths")
        val omissions = list("omissions")
        val jumps = list("jumps")
        val next = root.get("nextQuestion")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        val unclear = root.get("unclear")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
        if (strengths.isEmpty() && omissions.isEmpty() && jumps.isEmpty() && next.isBlank()) return null
        return ExplainFeedback(strengths, omissions, jumps, next, unclear)
    }
}
