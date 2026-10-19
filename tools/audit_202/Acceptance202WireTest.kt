package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class Acceptance202WireTest {
    @Test fun truncatedCompletionIsNotAcceptedAsSuccessfulOcr() {
        val reply = AiWire.parse("""{"choices":[{"message":{"content":"{\"text\":\"partial\"}"},"finish_reason":"length"}]}""")
        assertTrue("finish_reason=length must not be treated as complete output", reply is AiWireReply.Fail)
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
}
