package cn.yanxu.study.engine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Base64

/**
 * DeepSeek 对话请求的装配与响应解析。纯 JVM 逻辑，便于用假传输测试；
 * 不在这一层读取密钥、不写日志、不决定重试。
 *
 * 官方文档核对日期 2026-10-19：
 * - https://api-docs.deepseek.com/zh-cn/guides/vision ：deepseek-flash 支持 JPEG/PNG/GIF/WebP 图片；
 *   base64 data URL 计入 48MiB 请求体，单图 32MiB，单边最长 8192px；图片只能放在 user 消息。
 * - https://api-docs.deepseek.com/zh-cn/guides/json_mode ：response_format={"type":"json_object"}，
 *   prompt 必须含 json 字样并给样例；JSON 模式可能返回空 content。
 * - https://api-docs.deepseek.com/zh-cn/quick_start/error_codes ：400/401/402/422/429/500/503。
 */
data class AiWireImage(val mime: String, val bytes: ByteArray) {
    val base64: String get() = Base64.getEncoder().encodeToString(bytes)
    val size: Int get() = bytes.size
}

sealed class AiWireReply {
    data class Ok(val content: String, val inputTokens: Long, val outputTokens: Long, val model: String) : AiWireReply()
    data class Fail(val kind: String, val message: String, val httpCode: Int = 0) : AiWireReply()
}

object AiWire {
    const val DEFAULT_MODEL = "deepseek-flash"
    const val MAX_IMAGE_BYTES = 30 * 1024 * 1024
    const val MAX_IMAGES = 6

    fun requestBody(
        model: String,
        userText: String,
        images: List<AiWireImage>,
        maxTokens: Int = 2048,
        system: String = AiPrompts.SYSTEM,
        jsonMode: Boolean = true
    ): String {
        require(images.size <= MAX_IMAGES) { "一次最多发送 $MAX_IMAGES 张与本题有关的图" }
        require(images.all { it.size <= MAX_IMAGE_BYTES }) { "单张图片超过发送上限" }
        require(images.all { it.mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif") }) { "只支持 JPEG/PNG/WebP/GIF 图片" }
        val root = JsonObject()
        root.addProperty("model", model)
        root.addProperty("max_tokens", maxTokens.coerceIn(256, 8192))
        root.addProperty("temperature", 0.2)
        if (jsonMode) {
            val format = JsonObject().apply { addProperty("type", "json_object") }
            root.add("response_format", format)
        }
        val messages = JsonArray()
        messages.add(JsonObject().apply {
            addProperty("role", "system")
            addProperty("content", system)
        })
        val user = JsonObject().apply { addProperty("role", "user") }
        if (images.isEmpty()) {
            user.addProperty("content", userText)
        } else {
            val content = JsonArray()
            content.add(JsonObject().apply {
                addProperty("type", "text")
                addProperty("text", userText)
            })
            images.forEach { image ->
                content.add(JsonObject().apply {
                    addProperty("type", "image_url")
                    add("image_url", JsonObject().apply {
                        addProperty("url", "data:${image.mime};base64,${image.base64}")
                        addProperty("detail", "original")
                    })
                })
            }
            user.add("content", content)
        }
        messages.add(user)
        root.add("messages", messages)
        return root.toString()
    }

    fun parse(raw: String): AiWireReply {
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrElse {
            return AiWireReply.Fail(AiErrors.PARSE, "响应不是 JSON")
        }
        root.getAsJsonObject("error")?.let {
            val code = it.get("code")?.takeIf { c -> c.isJsonPrimitive }?.asInt ?: 0
            val message = it.get("message")?.takeIf { m -> m.isJsonPrimitive }?.asString ?: "服务端返回错误"
            return AiWireReply.Fail(AiErrors.fromHttp(if (code in 400..599) code else 0), message.take(300))
        }
        val choices = root.getAsJsonArray("choices") ?: return AiWireReply.Fail(AiErrors.PARSE, "响应缺少 choices")
        val content = choices.firstOrNull()?.asJsonObject?.getAsJsonObject("message")
            ?.get("content")?.takeIf { it.isJsonPrimitive }?.asString
        if (content.isNullOrBlank()) return AiWireReply.Fail(AiErrors.PARSE, "服务端返回空内容，原稿仍在本机")
        val usage = root.getAsJsonObject("usage")
        return AiWireReply.Ok(
            content = content,
            inputTokens = usage?.get("prompt_tokens")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0,
            outputTokens = usage?.get("completion_tokens")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0,
            model = root.get("model")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
        )
    }

    /** 只用于 UI 说明，不打印密钥或题目原文。 */
    fun scopeDescription(imageCount: Int, textChars: Int): String =
        "将把本题的 ${if (imageCount > 0) "$imageCount 张相关图片" else "文字题干"}、题干校正文本（$textChars 字）和你主动填写的作答/订正发送给 DeepSeek（deepseek-flash），用于本次分析。" +
            "不会上传整本书、全库、无关照片或聊天记录。"
}
