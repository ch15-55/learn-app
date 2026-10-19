package cn.yanxu.study.data

import cn.yanxu.study.engine.AiErrors
import cn.yanxu.study.engine.AiWireMessage
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class AiConnectionAndChatTest {
    private class Fake(
        private val code: Int = 200,
        private val body: String = "{}",
        private val throwable: Exception? = null
    ) : AiTransport {
        var posts = 0
        var gets = 0
        var lastBody = ""
        override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
            posts++; lastBody = String(body, Charsets.UTF_8); throwable?.let { throw it }; return AiHttpResponse(code, this.body)
        }
        override suspend fun get(url: String, headers: Map<String, String>, timeoutMs: Int): AiHttpResponse {
            gets++; throwable?.let { throw it }; return AiHttpResponse(code, body)
        }
    }

    @Test fun connectionTestUsesModelsEndpointWithoutGeneration() = runBlocking {
        val t = Fake(body = """{"object":"list","data":[{"id":"deepseek-flash"},{"id":"deepseek-reasoner"}]}""")
        val result = DeepSeekService(t, { "sk-test" }).testConnection()
        assertTrue(result is AiConnectionResult.Success)
        assertEquals(1, t.gets)
        assertEquals(0, t.posts)
        assertTrue((result as AiConnectionResult.Success).selectedModelAvailable)
    }

    @Test fun connectionFailuresKeepDistinctStates() = runBlocking {
        suspend fun check(t: Fake): AiConnectionResult = DeepSeekService(t, { "sk-test" }).testConnection()
        assertEquals(AiErrors.AUTH, (check(Fake(401, "{}")) as AiConnectionResult.Failure).kind)
        assertEquals(AiErrors.QUOTA, (check(Fake(402, "{}")) as AiConnectionResult.Failure).kind)
        assertEquals(AiErrors.RATE, (check(Fake(429, "{}")) as AiConnectionResult.Failure).kind)
        assertEquals(AiErrors.SERVER, (check(Fake(500, "{}")) as AiConnectionResult.Failure).kind)
        assertEquals(AiErrors.TIMEOUT, (check(Fake(throwable = SocketTimeoutException())) as AiConnectionResult.Failure).kind)
        assertEquals(AiErrors.NETWORK, (check(Fake(throwable = UnknownHostException())) as AiConnectionResult.Failure).kind)
        assertEquals(AiErrors.PARSE, (check(Fake(body = "not-json")) as AiConnectionResult.Failure).kind)
    }

    @Test fun noKeyNeverTouchesNetwork() = runBlocking {
        val t = Fake()
        val service = DeepSeekService(t, { null })
        assertTrue(service.testConnection() is AiConnectionResult.NotConfigured)
        assertTrue(service.chatConversation(listOf(AiWireMessage("system", "s"), AiWireMessage("user", "u"))) is AiChatResult.Failure)
        assertEquals(0, t.gets)
        assertEquals(0, t.posts)
    }

    @Test fun chatSendsRealMessageRolesAndMarksTruncation() = runBlocking {
        val t = Fake(body = """{"choices":[{"message":{"content":"半截回答"},"finish_reason":"length"}]}""")
        val service = DeepSeekService(t, { "sk-test" })
        val result = service.chatConversation(listOf(
            AiWireMessage("system", "系统"),
            AiWireMessage("user", "第一问"),
            AiWireMessage("assistant", "第一答"),
            AiWireMessage("user", "换个说法")
        ))
        val root = JsonParser.parseString(t.lastBody).asJsonObject
        assertEquals(listOf("system", "user", "assistant", "user"), root.getAsJsonArray("messages").map { it.asJsonObject["role"].asString })
        assertTrue(t.lastBody.contains("第一答"))
        assertTrue(result is AiChatResult.Success)
        assertTrue((result as AiChatResult.Success).truncated)
        assertEquals("半截回答", result.text)
    }

    @Test fun httpAuthAndQuotaAreTypedFailures() = runBlocking {
        val auth = DeepSeekService(Fake(401, """{"error":{"code":401,"message":"bad key"}}"""), { "sk-test" })
            .chatConversation(listOf(AiWireMessage("system", "s"), AiWireMessage("user", "u")))
        assertEquals(AiErrors.AUTH, (auth as AiChatResult.Failure).kind)
        val quota = DeepSeekService(Fake(402, """{"error":{"code":402,"message":"balance"}}"""), { "sk-test" })
            .chatConversation(listOf(AiWireMessage("system", "s"), AiWireMessage("user", "u")))
        assertEquals(AiErrors.QUOTA, (quota as AiChatResult.Failure).kind)
    }
}
