package cn.yanxu.study.engine

import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import cn.yanxu.study.data.AiFollowUpInput
import cn.yanxu.study.data.AiFollowUpResult
import cn.yanxu.study.data.AiHttpResponse
import cn.yanxu.study.data.AiTransport
import cn.yanxu.study.data.DeepSeekService

class FollowUpTest {
    @Test fun `follow-up prompt carries only the question context`() {
        val prompt = FollowUpPrompt.user("求极限", "0", "审题偏差", "漏看单位", FollowUpKinds.WHY, "为什么先通分？")
        assertTrue(prompt.contains("求极限"))
        assertTrue(prompt.contains("为什么先通分"))
        assertFalse(prompt.contains("任务笔记"))
        assertTrue(prompt.contains("材料"))
    }

    @Test fun `quick questions are non-empty and labelled`() {
        listOf(FollowUpKinds.WHY, FollowUpKinds.CONDITION, FollowUpKinds.REPHRASE).forEach {
            assertTrue(FollowUpPrompt.defaultQuestion(it).isNotBlank())
            assertNotEquals("自己问", FollowUpKinds.label(it))
        }
    }

    @Test fun `answer parse strips fences and rejects empty`() {
        assertEquals("先看条件", parseFollowUpAnswer("```\n先看条件\n```"))
        assertNull(parseFollowUpAnswer("   "))
        assertEquals(4000, parseFollowUpAnswer("x".repeat(5000))!!.length)
    }

    @Test fun `non-json follow-up body has no response format`() {
        val body = JsonParser.parseString(
            AiWire.requestBody(AiWire.DEFAULT_MODEL, "问题", emptyList(), 1200, FollowUpPrompt.SYSTEM, jsonMode = false)
        ).asJsonObject
        assertFalse(body.has("response_format"))
    }

    @Test fun `follow-up service returns text and never asks for json`() = runBlocking {
        val bodies = mutableListOf<String>()
        val service = DeepSeekService(object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                bodies += String(body)
                return AiHttpResponse(200, """{"model":"deepseek-flash","choices":[{"message":{"content":"先看定义域，再谈极限。"}}],"usage":{"prompt_tokens":5,"completion_tokens":3}}""")
            }
        }, keyProvider = { "sk-test-key" })
        val result = service.askFollowUp(AiFollowUpInput(statement = "求极限", question = "为什么？"))
        assertTrue(result is AiFollowUpResult.Success)
        assertEquals("先看定义域，再谈极限。", (result as AiFollowUpResult.Success).answer)
        assertFalse(bodies.single().contains("response_format"))
    }

    @Test fun `empty follow-up answer is a failure not a fake reply`() = runBlocking {
        val service = DeepSeekService(object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int) =
                AiHttpResponse(200, """{"choices":[{"message":{"content":""}}]}""")
        }, keyProvider = { "sk-test-key" })
        val result = service.askFollowUp(AiFollowUpInput(statement = "题", question = "问"))
        assertEquals(AiErrors.PARSE, (result as AiFollowUpResult.Failure).kind)
    }
}
