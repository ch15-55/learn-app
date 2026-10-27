package cn.yanxu.study.engine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Base64

/**
 * DeepSeek 对话请求的装配与响应解析。纯 JVM 逻辑，便于用假传输测试；
 * 不在这一层读取密钥、不写日志、不决定重试。
 *
 * 官方文档核对日期 2026-10-27（逐条复核，比上一次核对更严）：
 * - https://api-docs.deepseek.com/guides/vision ：deepseek-flash 支持 JPEG/PNG/GIF/WebP 图片；
 *   **格式按文件内容判定，不看文件名或声明的 MIME**；base64 data URL 计入 48MiB 请求体，
 *   单图 32MiB，单边最长 8192px（同一请求里图片达到 15 张时降到 4096px）；图片只能放在 user 消息。
 *   本 App 的上限一律取更保守的值：单图 30MiB、请求体 40MiB、每次 6 张，均在官方限制之内。
 * - https://api-docs.deepseek.com/api/list-models ：GET /models 用同一密钥认证，可用于不产生生成费用的连接测试。
 * - https://api-docs.deepseek.com/api/create-chat-completion ：choices[].finish_reason=length 表示输出被截断。
 * - https://api-docs.deepseek.com/quick_start/error_codes ：400/401/402/422/429/500/503。
 */
data class AiWireImage(val mime: String, val bytes: ByteArray) {
    val base64: String get() = Base64.getEncoder().encodeToString(bytes)
    val size: Int get() = bytes.size
}

/** 一条真正会进入请求体的消息；图片只允许挂在 user 消息上。 */
data class AiWireMessage(
    val role: String,
    val content: String,
    val images: List<AiWireImage> = emptyList()
)

sealed class AiWireReply {
    data class Ok(
        val content: String,
        val inputTokens: Long,
        val outputTokens: Long,
        val model: String,
        val finishReason: String = ""
    ) : AiWireReply() {
        /** 截断输出不是完整回答；调用方必须显式处理。 */
        val truncated: Boolean get() = finishReason == "length"
    }

    data class Fail(
        val kind: String,
        val message: String,
        val httpCode: Int = 0,
        /** 截断时仍可能有一段可展示的部分内容；不得当成完整成功保存。 */
        val partial: String = ""
    ) : AiWireReply()
}

object AiWire {
    const val DEFAULT_MODEL = "deepseek-flash"
    const val MAX_IMAGE_BYTES = 30 * 1024 * 1024
    const val MAX_IMAGES = 6
    const val MAX_TEXT_CHARS = 100_000
    const val MAX_REQUEST_BYTES = 40 * 1024 * 1024

    /** 根据文件内容识别格式，避免选择器提供错误 MIME 或把 PNG 当成 JPEG。 */
    fun detectImageMime(bytes: ByteArray): String? {
        fun matches(offset: Int, signature: ByteArray): Boolean =
            bytes.size >= offset + signature.size && signature.indices.all { bytes[offset + it] == signature[it] }
        return when {
            matches(0, byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte())) -> "image/jpeg"
            matches(0, byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)) -> "image/png"
            matches(0, "GIF87a".toByteArray()) || matches(0, "GIF89a".toByteArray()) -> "image/gif"
            matches(0, "RIFF".toByteArray()) && matches(8, "WEBP".toByteArray()) -> "image/webp"
            else -> null
        }
    }

    fun requestBody(
        model: String,
        userText: String,
        images: List<AiWireImage>,
        maxTokens: Int = 2048,
        system: String = AiPrompts.SYSTEM,
        jsonMode: Boolean = true
    ): String = requestBodyMessages(
        model = model,
        messages = listOf(
            AiWireMessage("system", system),
            AiWireMessage("user", userText, images)
        ),
        maxTokens = maxTokens,
        jsonMode = jsonMode
    )

    /** 多轮对话请求：按顺序保留 system/user/assistant 角色，不把历史拼成一整段文本。 */
    fun requestBodyMessages(
        model: String,
        messages: List<AiWireMessage>,
        maxTokens: Int = 2048,
        jsonMode: Boolean = false
    ): String {
        require(model.isNotBlank()) { "模型名不能为空" }
        require(messages.isNotEmpty()) { "至少需要一条消息" }
        require(messages.first().role == "system") { "第一条消息必须是 system" }
        require(messages.all { it.role in setOf("system", "user", "assistant") }) { "消息角色不合法" }
        require(messages.all { it.content.length <= MAX_TEXT_CHARS }) { "单条消息超过长度上限" }
        require(messages.sumOf { it.content.length } <= MAX_TEXT_CHARS * 2) { "对话上下文超过长度上限" }
        val allImages = messages.flatMap { it.images }
        require(allImages.size <= MAX_IMAGES) { "一次最多发送 $MAX_IMAGES 张与本次问题有关的图" }
        require(allImages.all { it.size <= MAX_IMAGE_BYTES }) { "单张图片超过 ${MAX_IMAGE_BYTES / (1024 * 1024)}MiB 上限，请缩小后重试" }
        require(allImages.sumOf { ((it.size.toLong() + 2) / 3) * 4 } <= MAX_REQUEST_BYTES) { "图片编码后超过发送上限，请减少图片或缩小后重试" }
        require(messages.all { it.images.isEmpty() || it.role == "user" }) { "图片只能放在 user 消息" }
        require(allImages.all { it.mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif") }) { "只支持 JPEG/PNG/WebP/GIF 图片" }
        val root = JsonObject()
        root.addProperty("model", model)
        root.addProperty("max_tokens", maxTokens.coerceIn(256, 8192))
        root.addProperty("temperature", 0.2)
        if (jsonMode) {
            val format = JsonObject().apply { addProperty("type", "json_object") }
            root.add("response_format", format)
        }
        val array = JsonArray()
        messages.forEach { message ->
            val item = JsonObject().apply { addProperty("role", message.role) }
            if (message.images.isEmpty()) {
                item.addProperty("content", message.content)
            } else {
                val content = JsonArray()
                content.add(JsonObject().apply {
                    addProperty("type", "text")
                    addProperty("text", message.content)
                })
                message.images.forEach { image ->
                    content.add(JsonObject().apply {
                        addProperty("type", "image_url")
                        add("image_url", JsonObject().apply {
                            addProperty("url", "data:${image.mime};base64,${image.base64}")
                            addProperty("detail", "original")
                        })
                    })
                }
                item.add("content", content)
            }
            array.add(item)
        }
        root.add("messages", array)
        val text = root.toString()
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_REQUEST_BYTES) { "请求体超过发送上限，请减少图片或上下文" }
        return text
    }

    /**
     * 对畸形响应返回结构化失败，而不是让 Gson 的类型转换异常逃逸。
     * finish_reason=length 保留部分内容但标记截断，由调用方决定是否展示/保存。
     */
    fun parse(raw: String): AiWireReply {
        val element = runCatching { JsonParser.parseString(raw) }.getOrNull()
            ?: return AiWireReply.Fail(AiErrors.PARSE, "响应不是 JSON")
        if (!element.isJsonObject) return AiWireReply.Fail(AiErrors.PARSE, "响应不是 JSON 对象")
        val root = element.asJsonObject
        val error = root.get("error")
        if (error != null && !error.isJsonNull) {
            if (!error.isJsonObject) return AiWireReply.Fail(AiErrors.PARSE, "服务端错误格式无法解析")
            val err = error.asJsonObject
            val codeEl = err.get("code")
            val code = if (codeEl != null && codeEl.isJsonPrimitive && codeEl.asJsonPrimitive.isNumber) {
                runCatching { codeEl.asInt }.getOrDefault(0)
            } else 0
            val messageEl = err.get("message")
            val message = if (messageEl != null && messageEl.isJsonPrimitive && messageEl.asJsonPrimitive.isString) {
                messageEl.asString.take(300)
            } else "服务端返回错误"
            return AiWireReply.Fail(AiErrors.fromHttp(if (code in 400..599) code else 0), message)
        }
        val choicesEl = root.get("choices") ?: return AiWireReply.Fail(AiErrors.PARSE, "响应缺少 choices")
        if (!choicesEl.isJsonArray || choicesEl.asJsonArray.size() == 0) return AiWireReply.Fail(AiErrors.PARSE, "响应 choices 结构不正确")
        val first = choicesEl.asJsonArray[0]
        if (first == null || !first.isJsonObject) return AiWireReply.Fail(AiErrors.PARSE, "响应 choices 首项不是对象")
        val choice = first.asJsonObject
        val messageEl = choice.get("message")
        if (messageEl == null || !messageEl.isJsonObject) return AiWireReply.Fail(AiErrors.PARSE, "响应缺少 message")
        val contentEl = messageEl.asJsonObject.get("content")
        if (contentEl == null || contentEl.isJsonNull || !contentEl.isJsonPrimitive || !contentEl.asJsonPrimitive.isString) {
            return AiWireReply.Fail(AiErrors.PARSE, "响应缺少可读的 content")
        }
        val content = contentEl.asString
        val finishEl = choice.get("finish_reason")
        val finishReason = when {
            finishEl == null || finishEl.isJsonNull -> ""
            finishEl.isJsonPrimitive && finishEl.asJsonPrimitive.isString -> finishEl.asString
            else -> return AiWireReply.Fail(AiErrors.PARSE, "响应 finish_reason 类型不正确")
        }
        val usageEl = root.get("usage")
        var input = 0L
        var output = 0L
        if (usageEl != null && !usageEl.isJsonNull) {
            if (!usageEl.isJsonObject) return AiWireReply.Fail(AiErrors.PARSE, "响应 usage 结构不正确")
            val usage = usageEl.asJsonObject
            input = usage.tokens("prompt_tokens") ?: return AiWireReply.Fail(AiErrors.PARSE, "响应 usage.prompt_tokens 类型不正确")
            output = usage.tokens("completion_tokens") ?: return AiWireReply.Fail(AiErrors.PARSE, "响应 usage.completion_tokens 类型不正确")
        }
        if (finishReason == "length") {
            // R18：截断不是完整成功。保留 partial 供对话页明确展示，但调用方不能把它当完整回答保存。
            return AiWireReply.Fail(AiErrors.TRUNCATED, "输出被服务端截断，不是完整回答", partial = content)
        }
        if (content.isBlank()) {
            return AiWireReply.Fail(AiErrors.PARSE, "服务端返回空内容，原稿仍在本机")
        }
        val modelEl = root.get("model")
        val model = when {
            modelEl == null || modelEl.isJsonNull -> ""
            modelEl.isJsonPrimitive && modelEl.asJsonPrimitive.isString -> modelEl.asString
            else -> return AiWireReply.Fail(AiErrors.PARSE, "响应 model 类型不正确")
        }
        return AiWireReply.Ok(content, input, output, model, finishReason)
    }

    private fun JsonObject.tokens(key: String): Long? {
        val value = get(key) ?: return 0L
        if (value.isJsonNull) return 0L
        if (!value.isJsonPrimitive || !value.asJsonPrimitive.isNumber) return null
        val number = runCatching { value.asLong }.getOrNull() ?: return null
        return if (number >= 0) number else null
    }

    /** 只用于 UI 说明，不打印密钥或题目原文。 */
    fun scopeDescription(imageCount: Int, textChars: Int, model: String = DEFAULT_MODEL): String =
        "将把本题的 ${if (imageCount > 0) "$imageCount 张相关图片" else "文字题干"}、题干校正文本（$textChars 字）和你主动填写的作答/订正发送给 DeepSeek（$model），用于本次分析。" +
            "点击发送后上传，可能产生费用；最多发送 3 张相关图片，超过时请先调整。不会上传整本书、全库、无关照片或聊天记录。"
}
