package cn.yanxu.study.data

import cn.yanxu.study.engine.AiErrors
import cn.yanxu.study.engine.AiOcrResult
import cn.yanxu.study.engine.AiWireImage
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.UnknownHostException
import java.util.Base64

/** Component tests only: synthetic image and transport, no external calls or device data. */
class AiImageFlowTest {
    private val imageBytes = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII="
    )
    private val image = AiWireImage("image/png", imageBytes)
    private val timetable = AiTimetableInput("", listOf(image), "2026-09-07")
    private val wrong = AiWrongInput("数学", "", "", "题目待核对", "", "", listOf(image), false)

    private class Fake(private val content: String = "", private val finish: String = "stop", private val offline: Boolean = false, private val code: Int = 200) : AiTransport {
        var posts = 0
        var url = ""
        var body = ""
        override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
            posts++
            this.url = url
            this.body = body.toString(Charsets.UTF_8)
            if (offline) throw UnknownHostException("synthetic offline")
            if (code != 200) return AiHttpResponse(code, """{"error":{"message":"synthetic","code":$code}}""")
            val message = JsonObject().apply { addProperty("content", content) }
            val choice = JsonObject().apply { add("message", message); addProperty("finish_reason", finish) }
            val root = JsonObject().apply {
                addProperty("model", "deepseek-flash")
                add("choices", JsonArray().apply { add(choice) })
            }
            return AiHttpResponse(200, root.toString())
        }
    }

    private fun service(fake: Fake) = DeepSeekService(fake, { "synthetic-test-key" })

    private fun assertImageRequest(fake: Fake) {
        assertEquals(1, fake.posts)
        assertEquals("https://api.deepseek.com/chat/completions", fake.url)
        val root = JsonParser.parseString(fake.body).asJsonObject
        assertEquals("deepseek-flash", root["model"].asString)
        val user = root.getAsJsonArray("messages").map { it.asJsonObject }.single { it["role"].asString == "user" }
        val parts = user.getAsJsonArray("content")
        assertEquals("text", parts[0].asJsonObject["type"].asString)
        assertEquals("image_url", parts[1].asJsonObject["type"].asString)
        val url = parts[1].asJsonObject.getAsJsonObject("image_url")["url"].asString
        assertEquals("data:image/png;base64,${Base64.getEncoder().encodeToString(imageBytes)}", url)
        assertEquals(2, parts.size())
    }

    @Test fun ocrSuccessSendsImageAndReturnsTextForReview() = runBlocking {
        val fake = Fake("""{"text":"待核对的文字"}""")
        val result = service(fake).ocrPage(image) as AiOcrResult.Success
        assertEquals("待核对的文字", result.text)
        assertImageRequest(fake)
    }

    @Test fun ocrNetworkFailureDoesNotReturnSuccess() = runBlocking {
        val fake = Fake(offline = true)
        val result = service(fake).ocrPage(image) as AiOcrResult.Failure
        assertEquals(AiErrors.message(AiErrors.NETWORK), result.message)
        assertImageRequest(fake)
    }

    @Test fun ocrTruncationDoesNotReturnSuccess() = runBlocking {
        val fake = Fake("""{"text":"不完整"}""", "length")
        val result = service(fake).ocrPage(image) as AiOcrResult.Failure
        assertEquals(AiErrors.message(AiErrors.TRUNCATED), result.message)
        assertImageRequest(fake)
    }

    @Test fun timetableSuccessSendsImageAndReturnsCandidate() = runBlocking {
        val fake = Fake("""{"courses":[{"name":"数学","day_of_week":1,"start":"08:00","end":"09:40","first_week":1,"last_week":16,"parity":0}],"missing":[]}""")
        val result = service(fake).extractTimetable(timetable) as AiTimetableResult.Success
        assertEquals("数学", result.parse.courses.single().name)
        assertImageRequest(fake)
    }

    @Test fun timetableNetworkFailureDoesNotReturnCandidate() = runBlocking {
        val fake = Fake(offline = true)
        val result = service(fake).extractTimetable(timetable) as AiTimetableResult.Failure
        assertEquals(AiErrors.NETWORK, result.kind)
        assertImageRequest(fake)
    }

    @Test fun timetableTruncationDoesNotReturnCandidate() = runBlocking {
        val fake = Fake("""{"courses":[]}""", "length")
        val result = service(fake).extractTimetable(timetable) as AiTimetableResult.Failure
        assertEquals(AiErrors.TRUNCATED, result.kind)
        assertImageRequest(fake)
    }

    @Test fun wrongAnalysisSuccessSendsImageAndReturnsCandidate() = runBlocking {
        val fake = Fake("""{"issue":"条件遗漏","basis":"第二步缺少条件"}""")
        val result = service(fake).analyze(wrong) as AiServiceResult.Success
        assertEquals("条件遗漏", result.analysis.issue)
        assertImageRequest(fake)
    }

    @Test fun wrongAnalysisNetworkFailureDoesNotReturnCandidate() = runBlocking {
        val fake = Fake(offline = true)
        val result = service(fake).analyze(wrong) as AiServiceResult.Failure
        assertEquals(AiErrors.NETWORK, result.kind)
        assertImageRequest(fake)
    }

    @Test fun wrongAnalysisTruncationDoesNotReturnCandidate() = runBlocking {
        val fake = Fake("""{"issue":"条件遗漏","basis":"不完整"}""", "length")
        val result = service(fake).analyze(wrong) as AiServiceResult.Failure
        assertEquals(AiErrors.TRUNCATED, result.kind)
        assertImageRequest(fake)
    }

    // ---------- 聊天：图片与文字同发，格式与官方协议一致 ----------

    private fun chatWire(fake: Fake): JsonObject {
        val root = JsonParser.parseString(fake.body).asJsonObject
        assertEquals("deepseek-flash", root["model"].asString)
        return root
    }

    @Test fun chatSendsTextThenImagesAsDataUrlsOnTheUserMessage() = runBlocking {
        val fake = Fake("这是回答")
        val messages = listOf(
            cn.yanxu.study.engine.AiWireMessage("system", "系统"),
            cn.yanxu.study.engine.AiWireMessage("user", "识别这道题", listOf(image, image))
        )
        val result = service(fake).chatConversation(messages)
        assertTrue(result is AiChatResult.Success)
        val root = chatWire(fake)
        val user = root.getAsJsonArray("messages").map { it.asJsonObject }.single { it["role"].asString == "user" }
        val parts = user.getAsJsonArray("content")
        assertEquals(3, parts.size())
        assertEquals("text", parts[0].asJsonObject["type"].asString)
        assertEquals("识别这道题", parts[0].asJsonObject["text"].asString)
        repeat(2) { index ->
            val part = parts[1 + index].asJsonObject
            assertEquals("image_url", part["type"].asString)
            val url = part.getAsJsonObject("image_url")["url"].asString
            assertEquals("data:image/png;base64,${Base64.getEncoder().encodeToString(imageBytes)}", url)
        }
        assertEquals("系统", root.getAsJsonArray("messages")[0].asJsonObject["content"].asString)
    }

    @Test fun chatWithoutImagesKeepsPlainStringContent() = runBlocking {
        val fake = Fake("文字回答")
        val result = service(fake).chatConversation(listOf(
            cn.yanxu.study.engine.AiWireMessage("system", "系统"),
            cn.yanxu.study.engine.AiWireMessage("user", "只问文字")
        ))
        assertTrue(result is AiChatResult.Success)
        val root = chatWire(fake)
        val user = root.getAsJsonArray("messages").map { it.asJsonObject }.single { it["role"].asString == "user" }
        assertEquals("只问文字", user["content"].asString)
    }

    @Test fun tooManyImagesAreRejectedBeforeAnyRequest() = runBlocking {
        val fake = Fake("不该被调用")
        val many = List(cn.yanxu.study.engine.AiWire.MAX_IMAGES + 1) { image }
        val result = service(fake).chatConversation(listOf(
            cn.yanxu.study.engine.AiWireMessage("system", "系统"),
            cn.yanxu.study.engine.AiWireMessage("user", "图太多", many)
        )) as AiChatResult.Failure
        assertEquals(AiErrors.BAD_REQUEST, result.kind)
        assertTrue("超限图片不得发出请求", fake.posts == 0)
    }

    @Test fun imageInAssistantMessageIsRejectedBeforeAnyRequest() = runBlocking {
        val fake = Fake("不该被调用")
        val result = service(fake).chatConversation(listOf(
            cn.yanxu.study.engine.AiWireMessage("system", "系统"),
            cn.yanxu.study.engine.AiWireMessage("assistant", "上一轮", listOf(image))
        )) as AiChatResult.Failure
        assertEquals(AiErrors.BAD_REQUEST, result.kind)
        assertTrue("图片只能放在 user 消息，不得发出请求", fake.posts == 0)
    }

    @Test fun missingKeyFailsWithoutSendingAnything() = runBlocking {
        val fake = Fake("不该被调用")
        val service = DeepSeekService(fake, { null })
        val result = service.chatConversation(listOf(
            cn.yanxu.study.engine.AiWireMessage("system", "系统"),
            cn.yanxu.study.engine.AiWireMessage("user", "带图提问", listOf(image))
        )) as AiChatResult.Failure
        assertEquals(AiErrors.AUTH, result.kind)
        assertTrue("未配置密钥时不得发出请求", fake.posts == 0)
    }

    @Test fun invalidKeyServerErrorSurfacesAuthAndKeepsText() = runBlocking {
        val fake = Fake(code = 401)
        val result = service(fake).chatConversation(listOf(
            cn.yanxu.study.engine.AiWireMessage("system", "系统"),
            cn.yanxu.study.engine.AiWireMessage("user", "带图提问", listOf(image))
        )) as AiChatResult.Failure
        assertEquals(AiErrors.AUTH, result.kind)
        assertTrue("401 必须让用户知道下一步", result.message.contains("重新配置"))
    }

    @Test fun insufficientBalanceSurfacesQuotaAndKeepsText() = runBlocking {
        val fake = Fake(code = 402)
        val result = service(fake).chatConversation(listOf(
            cn.yanxu.study.engine.AiWireMessage("system", "系统"),
            cn.yanxu.study.engine.AiWireMessage("user", "带图提问", listOf(image))
        )) as AiChatResult.Failure
        assertEquals(AiErrors.QUOTA, result.kind)
        assertTrue("余额不足必须告诉用户去充值", result.message.contains("充值"))
    }

    @Test fun truncatedChatAnswerIsMarkedIncompleteNotSuccess() = runBlocking {
        val fake = Fake("半截回答", "length")
        val result = service(fake).chatConversation(listOf(
            cn.yanxu.study.engine.AiWireMessage("system", "系统"),
            cn.yanxu.study.engine.AiWireMessage("user", "带图提问", listOf(image))
        )) as AiChatResult.Success
        assertTrue("截断必须标记为不完整", result.truncated)
        assertEquals("半截回答", result.text)
    }

    @Test fun networkFailureKeepsLocalTextAndDoesNotClaimSuccess() = runBlocking {
        val fake = Fake(offline = true)
        val result = service(fake).chatConversation(listOf(
            cn.yanxu.study.engine.AiWireMessage("system", "系统"),
            cn.yanxu.study.engine.AiWireMessage("user", "带图提问", listOf(image))
        )) as AiChatResult.Failure
        assertEquals(AiErrors.NETWORK, result.kind)
        assertTrue("断网提示要让用户知道可重试", result.message.contains("重试"))
    }
}
