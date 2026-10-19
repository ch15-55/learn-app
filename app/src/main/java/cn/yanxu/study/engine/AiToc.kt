package cn.yanxu.study.engine

import com.google.gson.JsonParser

data class AiTocInput(
    val images: List<AiWireImage>,
    val bookHint: String,
    val editionHint: String
)

sealed class AiTocResult {
    data class Success(val entries: List<TocEntry>, val content: String) : AiTocResult()
    data class Failure(val message: String) : AiTocResult()
}

object AiTocPrompt {
    const val SYSTEM = """你是教材目录录入助手。只读取图片或文本中清晰可见的目录信息，输出 JSON：
{"entries":[{"chapter":"第一章/1.1 或空","title":"章节标题","page":12或null}]}
规则：
1. 只提取确实出现在目录里的章节与页码；看不到页码就填 null，绝不推导页码或习题页。
2. 不合并不同版本，不补全没拍到的章节，不猜被裁掉的文字。
3. page 必须是 1–2000 的整数；chapter 可为空字符串。
4. 只输出 JSON，不要解释。"""

    fun user(bookHint: String, editionHint: String): String =
        "书名参考：${bookHint.ifBlank { "未填写" }}；版本参考：${editionHint.ifBlank { "未填写" }}。请提取目录。"

    fun parse(content: String): AiTocResult {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return AiTocResult.Failure("识别结果不是 JSON，未写入目录")
        val root = runCatching { JsonParser.parseString(content.substring(start, end + 1)).asJsonObject }.getOrNull()
            ?: return AiTocResult.Failure("识别结果无法解析，未写入目录")
        val array = root.getAsJsonArray("entries") ?: return AiTocResult.Failure("识别结果缺少 entries")
        val entries = array.mapNotNull { element ->
            val obj = runCatching { element.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val title = obj.get("title")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            val chapter = obj.get("chapter")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
            val page = obj.get("page")?.takeIf { !it.isJsonNull }?.let { runCatching { it.asInt }.getOrNull() }
                ?.takeIf { it in 1..2000 }
            TocEntry(chapter.take(40), title.take(120), page, pageVerified = false)
        }.distinctBy { "${it.chapter}|${it.title}|${it.page}" }.take(200)
        if (entries.isEmpty()) return AiTocResult.Failure("没有识别出带标题的目录行")
        return AiTocResult.Success(entries, content)
    }
}
