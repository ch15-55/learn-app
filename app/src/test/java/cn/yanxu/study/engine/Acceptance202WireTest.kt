package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

/** 独立验收 R18/R19 的原始断言，保留为回归探针。 */
class Acceptance202WireTest {
    @Test fun truncatedCompletionIsNotAcceptedAsSuccessfulOcr() {
        val reply = AiWire.parse("""{"choices":[{"message":{"content":"{\"text\":\"partial\"}"},"finish_reason":"length"}]}""")
        assertTrue("finish_reason=length must not be treated as complete output", reply is AiWireReply.Fail)
        assertEquals(AiErrors.TRUNCATED, (reply as AiWireReply.Fail).kind)
    }

    @Test fun malformedUsageIsAnExplicitFailureInsteadOfThrowing() {
        val reply = runCatching { AiWire.parse("""{"choices":[{"message":{"content":"ok"}}],"usage":{"prompt_tokens":"not-a-number"}}""") }
        assertTrue("Malformed server usage must not throw out of the parser", reply.isSuccess)
        assertTrue(reply.getOrThrow() is AiWireReply.Fail)
    }

    @Test fun nullChoiceIsAnExplicitFailureInsteadOfThrowing() {
        val reply = runCatching { AiWire.parse("""{"choices":[null]}""") }
        assertTrue("Null choices must produce a typed failure", reply.isSuccess)
        assertTrue(reply.getOrThrow() is AiWireReply.Fail)
    }

    @Test fun missingFieldsAndWrongTypesAreStructuredFailures() {
        listOf(
            """{"choices":[{"message":{"content":123}}]}""",
            """{"choices":[{"message":{"content":"ok"},"finish_reason":1}]}""",
            """{"choices":{"message":{"content":"ok"}}}""",
            """{"choices":[]}""",
            """{"choices":[{"message":{"content":"ok"}}],"usage":[]}""",
            """{"choices":[{"message":{"content":"ok"}}],"usage":{"prompt_tokens":-1}}"""
        ).forEach { body ->
            val parsed = runCatching { AiWire.parse(body) }
            assertTrue("Parser must not throw for: $body", parsed.isSuccess)
            assertTrue("Expected typed failure for: $body", parsed.getOrThrow() is AiWireReply.Fail)
        }
    }
}
