package cn.yanxu.study.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import cn.yanxu.study.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import java.net.SocketTimeoutException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AiHttpResponse(val code: Int, val body: String)

/** 可替换的传输层，便于在没有真实密钥时用假服务验证全部错误路径。 */
interface AiTransport {
    suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse

    /** 认证/模型查询只需要 GET；假传输可以只实现 post，默认明确报不支持。 */
    suspend fun get(url: String, headers: Map<String, String>, timeoutMs: Int): AiHttpResponse =
        throw UnsupportedOperationException("GET is not supported by this transport")
}

class UrlConnectionTransport : AiTransport {
    override suspend fun get(url: String, headers: Map<String, String>, timeoutMs: Int): AiHttpResponse =
        withContext(Dispatchers.IO) {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            try {
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                AiHttpResponse(code, stream?.bufferedReader()?.use { it.readText() }?.take(1024 * 1024).orEmpty())
            } finally {
                connection.disconnect()
            }
        }

    override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse =
        withContext(Dispatchers.IO) {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            try {
                connection.outputStream.use { it.write(body) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { reader ->
                    val builder = StringBuilder()
                    val buffer = CharArray(4096)
                    var total = 0
                    while (true) {
                        val read = reader.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > 2 * 1024 * 1024) break
                        builder.append(buffer, 0, read)
                    }
                    builder.toString()
                }.orEmpty()
                AiHttpResponse(code, text)
            } finally {
                connection.disconnect()
            }
        }
}

data class AiWrongInput(
    val subject: String,
    val chapter: String,
    val nodeTitle: String,
    val statement: String,
    val correction: String,
    val userWork: String,
    val images: List<AiWireImage>,
    val wantFullAnswer: Boolean,
    /** 现有稳定知识点 ID 与标题，AI 只能从中建议，不能编造新 ID。 */
    val knowledgeCandidates: List<Pair<String, String>> = emptyList()
)

sealed class AiServiceResult {
    data class Success(
        val analysis: AiWrongAnalysis,
        val content: String,
        val inputTokens: Long,
        val outputTokens: Long,
        val model: String
    ) : AiServiceResult()

    data class Failure(
        val kind: String,
        val message: String,
        val retryable: Boolean = false,
        val maybeCharged: Boolean = false
    ) : AiServiceResult()
}

/**
 * DeepSeek 文本/图像分析客户端。密钥只在调用瞬间从本地加密存储读出，不进入请求日志、
 * 学习 ZIP 或源码；没有配置时返回明确的未配置状态，不伪造“已调用成功”。
 */
class DeepSeekService(
    private val transport: AiTransport = UrlConnectionTransport(),
    private val keyProvider: () -> String?,
    private val model: String = AiWire.DEFAULT_MODEL,
    private val baseUrl: String = "https://api.deepseek.com",
    private val timeoutMs: Int = 90_000
) {
    private sealed class Raw {
        data class Ok(val content: String, val inputTokens: Long, val outputTokens: Long, val model: String) : Raw()
        data class Fail(val kind: String, val message: String, val retryable: Boolean = false, val maybeCharged: Boolean = false) : Raw()
    }

    private suspend fun chat(system: String, userText: String, images: List<AiWireImage>, maxTokens: Int = 2048, jsonMode: Boolean = true): Raw {
        val key = keyProvider()?.trim().orEmpty()
        if (key.isBlank()) return Raw.Fail(AiErrors.AUTH, "还没有配置 DeepSeek API 密钥。可以先用离线保存和手动复习。")
        val body = runCatching { AiWire.requestBody(model, userText, images, maxTokens, system, jsonMode) }
            .getOrElse { return Raw.Fail(AiErrors.BAD_REQUEST, it.message ?: "无法组装请求") }
        return postChat(body, key)
    }

    private suspend fun postChat(body: String, key: String): Raw {
        val response = try {
            transport.post("${baseUrl.trimEnd('/')}/chat/completions", mapOf("Authorization" to "Bearer $key"), body.toByteArray(), timeoutMs)
        } catch (e: SocketTimeoutException) {
            return Raw.Fail(AiErrors.TIMEOUT, AiErrors.message(AiErrors.TIMEOUT), maybeCharged = true)
        } catch (e: UnknownHostException) {
            return Raw.Fail(AiErrors.NETWORK, AiErrors.message(AiErrors.NETWORK), retryable = true)
        } catch (e: java.io.IOException) {
            return Raw.Fail(AiErrors.NETWORK, AiErrors.message(AiErrors.NETWORK) + " 连接中断时服务端可能已执行并计费，请检查后再手动重试。", retryable = true, maybeCharged = true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return Raw.Fail(AiErrors.UNKNOWN, AiErrors.message(AiErrors.UNKNOWN), maybeCharged = true)
        }
        if (response.code !in 200..299) {
            val kind = AiErrors.fromHttp(response.code)
            return Raw.Fail(
                kind, AiErrors.message(kind) + (if (response.body.isNotBlank()) "（服务端 ${response.code}）" else ""),
                retryable = kind == AiErrors.RATE || kind == AiErrors.SERVER
            )
        }
        return when (val parsed = AiWire.parse(response.body)) {
            is AiWireReply.Fail -> Raw.Fail(parsed.kind, AiErrors.message(parsed.kind))
            is AiWireReply.Ok -> if (parsed.truncated) {
                // R18：截断输出不能当成完整 OCR/分析成功，更不能覆盖已确认内容。
                Raw.Fail(AiErrors.TRUNCATED, AiErrors.message(AiErrors.TRUNCATED))
            } else {
                Raw.Ok(parsed.content, parsed.inputTokens, parsed.outputTokens, parsed.model.ifBlank { model })
            }
        }
    }

    suspend fun analyze(input: AiWrongInput): AiServiceResult {
        val userText = AiPrompts.wrongAnalysis(
            input.subject, input.chapter, input.nodeTitle, input.statement,
            input.correction, input.userWork, input.wantFullAnswer, input.knowledgeCandidates
        )
        return when (val raw = chat(AiPrompts.SYSTEM, userText, input.images)) {
            is Raw.Fail -> AiServiceResult.Failure(raw.kind, raw.message, raw.retryable, raw.maybeCharged)
            is Raw.Ok -> when (val analysis = AiAnalysisParser.parse(raw.content)) {
                is AiParse.Bad -> AiServiceResult.Failure(AiErrors.PARSE, analysis.reason)
                is AiParse.Ok -> AiServiceResult.Success(analysis.analysis, raw.content, raw.inputTokens, raw.outputTokens, raw.model)
            }
        }
    }

    /** F08：只提取，不排程；结果仍要经过本地 validateTimetable 才能应用。 */
    suspend fun extractTimetable(input: AiTimetableInput): AiTimetableResult {
        val semester = runCatching { java.time.LocalDate.parse(input.semesterStart) }.getOrNull()
            ?: return AiTimetableResult.Failure(AiErrors.BAD_REQUEST, "请先填写学期第1周周一（YYYY-MM-DD）")
        val userText = AiTimetablePrompt.user(input.text, input.semesterStart, input.periods)
        return when (val raw = chat(AiTimetablePrompt.SYSTEM, userText, input.images, 3000)) {
            is Raw.Fail -> AiTimetableResult.Failure(raw.kind, raw.message)
            is Raw.Ok -> AiTimetableResult.Success(AiTimetablePrompt.parse(raw.content, semester), raw.inputTokens, raw.outputTokens)
        }
    }
    /** C50：单页照片 OCR。必须由用户明确发起，结果可校正后保存。 */
    suspend fun ocrPage(image: AiWireImage): AiOcrResult {
        return when (val raw = chat(AiOcrPrompt.SYSTEM, AiOcrPrompt.user(), listOf(image), 3000)) {
            is Raw.Fail -> AiOcrResult.Failure(raw.message)
            is Raw.Ok -> AiOcrPrompt.parse(raw.content)
        }
    }

    /** C21：只提取分题草稿，不保存；结果必须由用户预览校正。 */
    suspend fun extractSplitQuestions(images: List<AiWireImage>, subject: String, book: String): AiSplitResult {
        if (images.isEmpty()) return AiSplitResult.Failure("先拍照或选一张题目图片")
        val userText = AiSplitPrompt.user(subject, book)
        return when (val raw = chat(AiSplitPrompt.SYSTEM, userText, images, 2000)) {
            is Raw.Fail -> AiSplitResult.Failure(raw.message)
            is Raw.Ok -> AiSplitPrompt.parse(raw.content)
        }
    }

    /** C34：只提取目录，不写页码、不推断；结果仍由用户校正后保存。 */
    suspend fun extractToc(input: AiTocInput): AiTocResult {
        if (input.images.isEmpty()) return AiTocResult.Failure("先拍或选一张目录/封面照片")
        val userText = AiTocPrompt.user(input.bookHint, input.editionHint)
        return when (val raw = chat(AiTocPrompt.SYSTEM, userText, input.images, 2500)) {
            is Raw.Fail -> AiTocResult.Failure(raw.message)
            is Raw.Ok -> AiTocPrompt.parse(raw.content)
        }
    }
    /** C25：只评价讲题解释的遗漏/跳跃，不给完整答案，不写掌握。 */
    suspend fun evaluateExplanation(statement: String, explanation: String): AiExplainResult {
        if (explanation.isBlank()) return AiExplainResult.Failure("先用自己的话写一两句，再请 AI 指出遗漏")
        return when (val raw = chat(ExplainPrompt.SYSTEM, ExplainPrompt.user(statement, explanation), emptyList(), 1200)) {
            is Raw.Fail -> AiExplainResult.Failure(raw.message)
            is Raw.Ok -> ExplainPrompt.parse(raw.content)
                ?.let { AiExplainResult.Success(it, raw.content) }
                ?: AiExplainResult.Failure("AI 返回内容无法解析；解释仍保留在本机")
        }
    }
    /** C43：自由文本追问，不走 JSON 模式；回答只作参考。 */
    suspend fun askFollowUp(input: AiFollowUpInput): AiFollowUpResult {
        val userText = FollowUpPrompt.user(
            input.statement, input.correction, input.aiIssue, input.aiBasis, input.kind, input.question
        )
        return when (val raw = chat(FollowUpPrompt.SYSTEM, userText, emptyList(), 1200, jsonMode = false)) {
            is Raw.Fail -> AiFollowUpResult.Failure(raw.kind, raw.message, raw.maybeCharged)
            is Raw.Ok -> parseFollowUpAnswer(raw.content)
                ?.let { AiFollowUpResult.Success(it, raw.inputTokens, raw.outputTokens, raw.model) }
                ?: AiFollowUpResult.Failure(AiErrors.PARSE, "回答为空，未保存；本地记录仍在")
        }
    }

    /**
     * 真正的多轮对话：保留逐条 role，不把历史折叠成一段提示词。
     * 截断时返回 truncated=true 和部分内容，由 UI 明确标记，不冒充完整回答。
     */
    suspend fun chatConversation(messages: List<AiWireMessage>, maxTokens: Int = 2048): AiChatResult {
        val key = keyProvider()?.trim().orEmpty()
        if (key.isBlank()) return AiChatResult.Failure(AiErrors.AUTH, "还没有配置 DeepSeek API 密钥。请先在「我的 → AI 与 DeepSeek」保存。")
        val body = runCatching { AiWire.requestBodyMessages(model, messages, maxTokens) }
            .getOrElse { return AiChatResult.Failure(AiErrors.BAD_REQUEST, it.message ?: "无法组装请求") }
        val response = try {
            transport.post("${baseUrl.trimEnd('/')}/chat/completions", mapOf("Authorization" to "Bearer $key"), body.toByteArray(), timeoutMs)
        } catch (e: SocketTimeoutException) {
            return AiChatResult.Failure(AiErrors.TIMEOUT, AiErrors.message(AiErrors.TIMEOUT), maybeCharged = true)
        } catch (e: UnknownHostException) {
            return AiChatResult.Failure(AiErrors.NETWORK, AiErrors.message(AiErrors.NETWORK), retryable = true)
        } catch (e: java.io.IOException) {
            return AiChatResult.Failure(AiErrors.NETWORK, AiErrors.message(AiErrors.NETWORK), retryable = true, maybeCharged = true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return AiChatResult.Failure(AiErrors.UNKNOWN, AiErrors.message(AiErrors.UNKNOWN), maybeCharged = true)
        }
        if (response.code !in 200..299) {
            val kind = AiErrors.fromHttp(response.code)
            return AiChatResult.Failure(
                kind, AiErrors.message(kind) + "（服务端 ${response.code}）",
                retryable = kind == AiErrors.RATE || kind == AiErrors.SERVER
            )
        }
        return when (val parsed = AiWire.parse(response.body)) {
            is AiWireReply.Fail -> if (parsed.kind == AiErrors.TRUNCATED) {
                AiChatResult.Success(parsed.partial, true, 0, 0, model)
            } else {
                AiChatResult.Failure(parsed.kind, AiErrors.message(parsed.kind), partial = parsed.partial)
            }
            is AiWireReply.Ok -> AiChatResult.Success(
                parsed.content, parsed.truncated, parsed.inputTokens, parsed.outputTokens, parsed.model.ifBlank { model }
            )
        }
    }

    /**
     * 只做认证/模型查询，不调用生成接口，因此不会产生生成费用。
     * 官方接口：GET https://api.deepseek.com/models ，使用同一 Bearer 密钥。
     */
    suspend fun testConnection(): AiConnectionResult {
        val key = keyProvider()?.trim().orEmpty()
        if (key.isBlank()) return AiConnectionResult.NotConfigured
        val response = try {
            transport.get("${baseUrl.trimEnd('/')}/models", mapOf("Authorization" to "Bearer $key"), 20_000)
        } catch (e: SocketTimeoutException) {
            return AiConnectionResult.Failure(AiErrors.TIMEOUT, AiErrors.message(AiErrors.TIMEOUT))
        } catch (e: UnknownHostException) {
            return AiConnectionResult.Failure(AiErrors.NETWORK, AiErrors.message(AiErrors.NETWORK))
        } catch (e: java.io.IOException) {
            return AiConnectionResult.Failure(AiErrors.NETWORK, AiErrors.message(AiErrors.NETWORK))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: UnsupportedOperationException) {
            return AiConnectionResult.Failure(AiErrors.UNKNOWN, "当前测试传输层不支持模型查询")
        } catch (e: Exception) {
            return AiConnectionResult.Failure(AiErrors.UNKNOWN, AiErrors.message(AiErrors.UNKNOWN))
        }
        if (response.code !in 200..299) {
            val kind = AiErrors.fromHttp(response.code)
            return AiConnectionResult.Failure(kind, AiErrors.message(kind) + "（服务端 ${response.code}）")
        }
        val root = runCatching { com.google.gson.JsonParser.parseString(response.body).asJsonObject }.getOrNull()
            ?: return AiConnectionResult.Failure(AiErrors.PARSE, "模型列表不是 JSON")
        val data = root.getAsJsonArray("data") ?: return AiConnectionResult.Failure(AiErrors.PARSE, "模型列表缺少 data")
        val models = data.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            val id = element.asJsonObject.get("id") ?: return@mapNotNull null
            if (id.isJsonPrimitive && id.asJsonPrimitive.isString) id.asString else null
        }.distinct()
        if (models.isEmpty()) return AiConnectionResult.Failure(AiErrors.PARSE, "模型列表为空或格式不正确")
        return AiConnectionResult.Success(models, model in models)
    }
}

sealed class AiChatResult {
    data class Success(
        val text: String,
        val truncated: Boolean,
        val inputTokens: Long,
        val outputTokens: Long,
        val model: String
    ) : AiChatResult()

    data class Failure(
        val kind: String,
        val message: String,
        val retryable: Boolean = false,
        val maybeCharged: Boolean = false,
        val partial: String = ""
    ) : AiChatResult()
}

/**
 * 2026-11-02（A34）：多轮对话的**总用量**。
 * 一次提问可能走多轮（模型→工具→模型），每一轮实际发出的请求都要计入；
 * 失败轮没有 token，不计；被截断的轮次请求已经发出，仍要计入。
 */
fun totalUsage(rounds: List<AiChatResult>): Pair<Long, Long> =
    rounds.filterIsInstance<AiChatResult.Success>()
        .fold(0L to 0L) { acc, r -> (acc.first + r.inputTokens) to (acc.second + r.outputTokens) }

sealed class AiConnectionResult {
    object NotConfigured : AiConnectionResult()
    data class Success(val models: List<String>, val selectedModelAvailable: Boolean) : AiConnectionResult()
    data class Failure(val kind: String, val message: String) : AiConnectionResult()
}

data class AiFollowUpInput(
    val statement: String,
    val correction: String = "",
    val aiIssue: String = "",
    val aiBasis: String = "",
    val kind: String = FollowUpKinds.CUSTOM,
    val question: String
)

sealed class AiFollowUpResult {
    data class Success(val answer: String, val inputTokens: Long, val outputTokens: Long, val model: String) : AiFollowUpResult()
    data class Failure(val kind: String, val message: String, val maybeCharged: Boolean = false) : AiFollowUpResult()
}

data class AiTimetableInput(
    val text: String,
    val images: List<AiWireImage> = emptyList(),
    val semesterStart: String,
    val periods: List<PeriodTime>? = null
)

sealed class AiTimetableResult {
    data class Success(val parse: TimetableParse, val inputTokens: Long, val outputTokens: Long) : AiTimetableResult()
    data class Failure(val kind: String, val message: String) : AiTimetableResult()
}

/**
 * 密钥只在设备本地保存，使用 Android Keystore 的 AES/GCM 加密；密文不进入普通学习备份 ZIP。
 * Keystore 不可用时不退化成明文落盘：调用方会看到“未配置”，用户可重新输入。
 * 换机/恢复出厂后需要重新填写密钥；这与普通学习数据恢复是两件事。
 */
class AiKeyStore(context: Context) {
    private val prefs = context.getSharedPreferences("ai-local-secrets", Context.MODE_PRIVATE)
    private val alias = "yanxu-ai-key-v1"

    fun hasKey(): Boolean = get() != null

    // 随密钥变更的随机标识；不是密钥摘要，不进入学习备份的安全存储。
    fun credentialId(): String = synchronized(prefs) {
        prefs.getString("credential-id", "").orEmpty().ifBlank {
            if (!prefs.contains("payload")) "" else java.util.UUID.randomUUID().toString().let { id ->
                if (prefs.edit().putString("credential-id", id).commit()) id else ""
            }
        }
    }

    fun get(): String? {
        val payload = prefs.getString("payload", null) ?: return null
        return runCatching {
            val parts = payload.split(':')
            require(parts.size == 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrNull()
    }

    fun save(key: String): Boolean {
        val clean = key.trim()
        require(clean.length in 8..400) { "密钥长度异常" }
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
            prefs.edit().putString(
                "payload",
                Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
            ).putString("credential-id", java.util.UUID.randomUUID().toString()).commit()
        }.getOrDefault(false)
    }

    fun clear() {
        check(prefs.edit().remove("payload").remove("credential-id").commit()) { "无法移除密钥，请重试" }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}

/** 读取本题已保存的角色图用于主动发起的分析；只读原题/订正，不发送答案图。 */
suspend fun Repository.aiImagesForWrong(meta: WrongMeta, max: Int = 3): List<AiWireImage> {
    val ids = (meta.roles(ImageRoles.ORIGINAL) + meta.roles(ImageRoles.CORRECTION)).distinct()
    require(ids.size <= max) { "本题相关图片超过 $max 张，请先调整图片后重试；原记录未改动" }
    val savedImages = snapshotImages()
    return ids.map { imageId ->
        val image = savedImages.find { it.id == imageId } ?: error("本题图片记录缺失，请检查原图后重试；原记录未改动")
        val file = File(evidenceDir, image.fileName)
        require(file.isFile && file.length() in 1..AiWire.MAX_IMAGE_BYTES.toLong()) { "本题图片缺失或过大，请检查原图后重试；原记录未改动" }
        val bytes = file.readBytes()
        val mime = AiWire.detectImageMime(bytes) ?: error("本题图片格式不支持，请使用 JPEG、PNG、GIF 或 WebP；原记录未改动")
        AiWireImage(mime, bytes)
    }
}

private suspend fun Repository.snapshotImages(): List<EvidenceImage> = dao.images()
