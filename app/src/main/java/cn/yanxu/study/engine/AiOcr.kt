package cn.yanxu.study.engine

import com.google.gson.JsonParser

/** C50：把一页照片显式发送给视觉模型做 OCR；结果可校正后保存为可搜索文字，不猜未识别内容。 */
sealed class AiOcrResult {
    data class Success(val text: String, val content: String) : AiOcrResult()
    data class Failure(val message: String) : AiOcrResult()
}

object AiOcrPrompt {
    const val SYSTEM = """你是资料页 OCR 助手。只抄写图片中清晰可见的文字，保留段落与换行；看不清的字用「□」标记，不要猜测、不要补全、不要解释。
只输出 JSON：{"text":"识别出的文字"}。没有可读文字时 text 为空字符串。"""

    fun user(): String = "请识别这一页资料。"

    fun parse(content: String): AiOcrResult {
        val start = content.indexOf('{'); val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return AiOcrResult.Failure("识别结果不是 JSON，未保存")
        val obj = runCatching { JsonParser.parseString(content.substring(start, end + 1)).asJsonObject }.getOrNull()
            ?: return AiOcrResult.Failure("识别结果无法解析，未保存")
        val text = obj.get("text")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString.orEmpty().trim()
        if (text.isBlank()) return AiOcrResult.Failure("没有识别到可读文字；不把空白结果当成功")
        return AiOcrResult.Success(text.take(100_000), content)
    }
}
