package cn.yanxu.study.engine

import com.google.gson.JsonParser

/** C21：一次拍照/多页图的 AI 分题草稿。只做提取，结果必须由用户预览、校正后才保存。 */
data class AiSplitQuestion(
    val statement: String,
    val crop: String = "",
    val page: Int = 1
)

sealed class AiSplitResult {
    data class Success(val questions: List<AiSplitQuestion>, val content: String) : AiSplitResult()
    data class Failure(val message: String) : AiSplitResult()
}

object AiSplitPrompt {
    const val SYSTEM = """你是纸书题目的分题助手。只根据图片中清晰可见的内容，把题目拆成 2–6 道独立题目。
输出 JSON：{"questions":[{"statement":"题干/关键条件","page":1,"left":0.05,"top":0.1,"right":0.95,"bottom":0.4}]}
规则：
1. 坐标是相对该页图片的 0–1 归一化值；看不清边界时 left/top/right/bottom 全部填 0，不要猜。
2. 不补写被裁掉的条件，不把一道题拆成多道，也不合并不同题。
3. 共同材料可以重复写进每道题的 statement，但不要编造材料。
4. 最多 6 道；只输出 JSON。"""

    fun user(subject: String, book: String): String =
        "科目：${subject.ifBlank { "未填写" }}；书册：${book.ifBlank { "未填写" }}。请分题。"

    fun parse(content: String): AiSplitResult {
        val start = content.indexOf('{'); val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return AiSplitResult.Failure("识别结果不是 JSON，未写入拆分")
        val root = runCatching { JsonParser.parseString(content.substring(start, end + 1)).asJsonObject }.getOrNull()
            ?: return AiSplitResult.Failure("识别结果无法解析，未写入拆分")
        val array = root.get("questions")?.takeIf { it.isJsonArray }?.asJsonArray
            ?: return AiSplitResult.Failure("识别结果缺少 questions 数组")
        val questions = array.mapNotNull { el ->
            val obj = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val statement = obj.get("statement")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.trim().orEmpty()
            if (statement.isBlank()) return@mapNotNull null
            fun coord(key: String): Float? = obj.get(key)?.takeIf { !it.isJsonNull }
                ?.let { runCatching { it.asDouble }.getOrNull() }?.takeIf { it in 0.0..1.0 }?.toFloat()
            val left = coord("left")
            val top = coord("top")
            val right = coord("right")
            val bottom = coord("bottom")
            val crop = if (left != null && top != null && right != null && bottom != null && right > left && bottom > top)
                CropRect(left, top, right, bottom).serialize() else ""
            val page = obj.get("page")?.takeIf { !it.isJsonNull }?.let { runCatching { it.asInt }.getOrNull() }
                ?.takeIf { it in 1..20 } ?: 1
            AiSplitQuestion(statement.take(1200), crop, page)
        }.take(6)
        if (questions.size < 2) return AiSplitResult.Failure("只识别出 ${questions.size} 道题；请手动拆分，不把不完整结果当成功")
        return AiSplitResult.Success(questions, content)
    }
}
