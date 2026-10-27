package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.SocketTimeoutException

class AiWireTest {
    @Test fun `image signatures determine actual format`() {
        assertEquals("image/jpeg", AiWire.detectImageMime(byteArrayOf(-1, -40, -1, 0)))
        assertEquals("image/png", AiWire.detectImageMime(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)))
        assertEquals("image/gif", AiWire.detectImageMime("GIF89a".toByteArray()))
        assertEquals("image/webp", AiWire.detectImageMime("RIFF0000WEBP".toByteArray()))
        assertNull(AiWire.detectImageMime("not an image".toByteArray()))
        assertNull(AiWire.detectImageMime(byteArrayOf()))
    }

    @Test fun `multiple images are sent with text and over limit is rejected`() {
        val image = AiWireImage("image/png", byteArrayOf(1, 2, 3))
        val body = JsonParser.parseString(AiWire.requestBodyMessages(AiWire.DEFAULT_MODEL, listOf(
            AiWireMessage("system", "s"), AiWireMessage("user", "解释题目", listOf(image, image))
        ))).asJsonObject
        assertEquals("deepseek-flash", body["model"].asString)
        val blocks = body.getAsJsonArray("messages")[1].asJsonObject.getAsJsonArray("content")
        assertEquals(3, blocks.size())
        assertEquals("解释题目", blocks[0].asJsonObject["text"].asString)
        assertEquals(2, blocks.count { it.asJsonObject["type"].asString == "image_url" })
        assertThrows(IllegalArgumentException::class.java) {
            AiWire.requestBody(AiWire.DEFAULT_MODEL, "题", List(AiWire.MAX_IMAGES + 1) { image })
        }
    }
    private fun response(content: String, model: String = "deepseek-flash", input: Long = 12, output: Long = 34): String =
        """{"id":"x","model":"$model","choices":[{"index":0,"message":{"role":"assistant","content":${com.google.gson.Gson().toJson(content)}},"finish_reason":"stop"}],"usage":{"prompt_tokens":$input,"completion_tokens":$output,"total_tokens":${input + output}}}"""

    @Test fun `request body carries model json mode and image data url`() {
        val image = AiWireImage("image/jpeg", byteArrayOf(1, 2, 3))
        val body = JsonParser.parseString(AiWire.requestBody(AiWire.DEFAULT_MODEL, "题干材料", listOf(image))).asJsonObject
        assertEquals("deepseek-flash", body["model"].asString)
        assertEquals("json_object", body.getAsJsonObject("response_format")["type"].asString)
        val messages = body.getAsJsonArray("messages")
        assertEquals("system", messages[0].asJsonObject["role"].asString)
        assertTrue(messages[0].asJsonObject["content"].asString.contains("json"))
        val user = messages[1].asJsonObject
        val blocks = user.getAsJsonArray("content")
        assertEquals("text", blocks[0].asJsonObject["type"].asString)
        assertEquals("image_url", blocks[1].asJsonObject["type"].asString)
        assertTrue(blocks[1].asJsonObject.getAsJsonObject("image_url")["url"].asString.startsWith("data:image/jpeg;base64,"))
    }

    @Test fun `parse extracts content usage and model`() {
        val reply = AiWire.parse(response("""{"issue":"条件少了一个","basis":"题干没有给出定义域"}"""))
        assertTrue(reply is AiWireReply.Ok)
        val ok = reply as AiWireReply.Ok
        assertEquals(12, ok.inputTokens)
        assertEquals(34, ok.outputTokens)
        assertEquals("deepseek-flash", ok.model)
        assertTrue(ok.content.contains("条件少了一个"))
    }

    @Test fun `parse reports server error and empty content without pretending success`() {
        val err = AiWire.parse("""{"error":{"code":429,"message":"rate limited"}}""")
        assertTrue(err is AiWireReply.Fail)
        assertEquals(AiErrors.RATE, (err as AiWireReply.Fail).kind)
        val empty = AiWire.parse("""{"choices":[{"message":{"content":""}}]}""")
        assertTrue(empty is AiWireReply.Fail)
        assertEquals(AiErrors.PARSE, (empty as AiWireReply.Fail).kind)
    }

    @Test fun `analysis parser rejects missing basis and filters unknown tags`() {
        assertTrue(AiAnalysisParser.parse("""{"issue":"审题偏差"}""") is AiParse.Bad)
        val parsed = AiAnalysisParser.parse(
            """{"issue":"条件用完就停了","basis":"第2步没有用到连续性条件","needs":["补充定义域"],"error_types":["概念不清","随手编的"],"base_difficulty":9,"personal_difficulty":4,"confidence":2}"""
        )
        assertTrue(parsed is AiParse.Ok)
        val a = (parsed as AiParse.Ok).analysis
        assertEquals(listOf("概念不清"), a.suggestedErrorTypes)
        assertEquals(5, a.suggestedBaseDifficulty)
        assertEquals(4, a.suggestedPersonalDifficulty)
        assertEquals(1.0, a.confidence, 0.0)
    }

    @Test fun `analysis confidence rejects non finite model values`() {
        listOf("NaN", "\"NaN\"", "Infinity", "-Infinity", "1e1000", "-1e1000").forEach { value ->
            val result = AiAnalysisParser.parse("""{"issue":"a","basis":"b","confidence":$value}""") as AiParse.Ok
            assertEquals(value, 0.0, result.analysis.confidence, 0.0)
        }
    }

    @Test fun `analysis confidence preserves finite values and clamps finite bounds`() {
        listOf("0.75" to 0.75, "2" to 1.0, "-1" to 0.0).forEach { (value, expected) ->
            val result = AiAnalysisParser.parse("""{"issue":"a","basis":"b","confidence":$value}""") as AiParse.Ok
            assertEquals(value, expected, result.analysis.confidence, 0.0)
        }
    }

    @Test fun `analysis parser strips json code fence`() {
        val parsed = AiAnalysisParser.parse("```json\n{\"issue\":\"a\",\"basis\":\"b\"}\n```")
        assertTrue(parsed is AiParse.Ok)
    }

    @Test fun `request machine blocks duplicate and unknown resend`() {
        val running = AiRequestState("w1", "r1", 0, "fp", AiRequestState.RUNNING, startedAt = 1)
        assertNull(AiRequestMachine.begin(running, "w1", "r2", "fp", 0, 2))
        val unknown = running.copy(status = AiRequestState.UNKNOWN)
        assertNull(AiRequestMachine.begin(unknown, "w1", "r3", "fp", 0, 3))
        val fresh = AiRequestMachine.begin(null, "w1", "r4", "fp", 0, 4)
        assertNotNull(fresh)
        assertEquals(AiRequestState.RUNNING, fresh!!.status)
    }

    @Test fun `stale response is rejected by fingerprint`() {
        val state = AiRequestState("w1", "r1", 1, "old", AiRequestState.RUNNING)
        assertFalse(AiRequestMachine.finishRunning(state, "new", 1))
        assertFalse(AiRequestMachine.finishRunning(state, "old", 2))
        assertTrue(AiRequestMachine.finishRunning(state, "old", 1))
    }

    @Test fun `timeout maps to unknown so it is never silently retried`() {
        val state = AiRequestState("w1", "r1", 0, "fp", AiRequestState.RUNNING)
        val failed = AiRequestMachine.failure(state, AiErrors.TIMEOUT, "超时", 10)
        assertEquals(AiRequestState.UNKNOWN, failed.status)
        assertTrue(AiErrors.maybeCharged(AiErrors.TIMEOUT))
        assertFalse(AiErrors.autoRetry(AiErrors.TIMEOUT))
        val cancelled = AiRequestMachine.failure(state, AiErrors.CANCELLED, "取消", 11)
        assertEquals(AiRequestState.CANCELLED, cancelled.status)
    }

    @Test fun `service calls fake transport and validates payload`() = runBlocking {
        val bodies = mutableListOf<String>()
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                bodies += String(body)
                assertTrue(headers["Authorization"]!!.startsWith("Bearer "))
                return AiHttpResponse(200, response("""{"issue":"审题偏差","basis":"漏看单位"}"""))
            }
        }
        val service = DeepSeekService(transport, keyProvider = { "sk-test-key" })
        val result = service.analyze(AiWrongInput("数学", "第一章", "极限", "求极限", "", "", emptyList(), false))
        assertTrue(result is AiServiceResult.Success)
        assertEquals("审题偏差", (result as AiServiceResult.Success).analysis.issue)
        assertTrue(bodies.single().contains("只指出问题和依据"))
    }

    @Test fun `service maps auth quota rate and timeout without retrying`() = runBlocking {
        suspend fun fail(code: Int, text: String = "") = DeepSeekService(
            object : AiTransport {
                override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int) = AiHttpResponse(code, text)
            }, keyProvider = { "sk-test-key" }
        ).analyze(AiWrongInput("数学", "", "极限", "题", "", "", emptyList(), false))
        assertEquals(AiErrors.AUTH, (fail(401) as AiServiceResult.Failure).kind)
        val quota = fail(402) as AiServiceResult.Failure
        assertEquals(AiErrors.QUOTA, quota.kind)
        val rate = fail(429) as AiServiceResult.Failure
        assertEquals(AiErrors.RATE, rate.kind)
        assertTrue(rate.retryable)
        val timeout = DeepSeekService(object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse =
                throw SocketTimeoutException("timeout")
        }, keyProvider = { "sk-test-key" }).analyze(AiWrongInput("数学", "", "极限", "题", "", "", emptyList(), false)) as AiServiceResult.Failure
        assertEquals(AiErrors.TIMEOUT, timeout.kind)
        assertTrue(timeout.maybeCharged)
    }

    @Test fun `service without key is explicit and sends nothing`() = runBlocking {
        var called = false
        val service = DeepSeekService(object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                called = true
                return AiHttpResponse(200, response("{}"))
            }
        }, keyProvider = { null })
        val result = service.analyze(AiWrongInput("数学", "", "极限", "题", "", "", emptyList(), false))
        assertEquals(AiErrors.AUTH, (result as AiServiceResult.Failure).kind)
        assertFalse(called)
    }

    @Test fun `parse failure from valid transport is a failure not a blank analysis`() = runBlocking {
        val service = DeepSeekService(object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int) =
                AiHttpResponse(200, response("不是 JSON"))
        }, keyProvider = { "sk-test-key" })
        val result = service.analyze(AiWrongInput("数学", "", "极限", "题", "", "", emptyList(), false))
        assertEquals(AiErrors.PARSE, (result as AiServiceResult.Failure).kind)
    }
}
