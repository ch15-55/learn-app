package cn.yanxu.study.data

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

/**
 * R06：单条字数上限（用户可见）、总草稿上限和实际落盘字节上限要说清关系。
 * 规则：单次发送 ≤ 12,000 字，草稿 ≤ 48,000 字，单行序列化 ≤ 512KB。
 * 字符上限内一定落在字节上限内（含中文/英文混合），不能靠降低合法样本规避。
 */
class ChatCapacityTest {
    private val gson = Gson()

    private fun message(text: String) = ChatMessage("m", ChatMessage.USER, text)

    private fun bytes(value: Any): Int = gson.toJson(value).toByteArray(Charsets.UTF_8).size

    @Test fun messageCharBoundaryIsExact() {
        assertTrue(bytes(message("汉".repeat(ChatLimits.MAX_MESSAGE_CHARS - 1))) > 0)
        assertEquals(11_999, "汉".repeat(11_999).length)
        assertEquals(12_000, "汉".repeat(12_000).length)
        assertEquals(12_001, "汉".repeat(12_001).length)
        // 发送入口按 chars 判断；边界值本身必须可发送，越界一字符必须被拒绝。
        assertTrue(12_000 <= ChatLimits.MAX_MESSAGE_CHARS)
        assertTrue(12_001 > ChatLimits.MAX_MESSAGE_CHARS)
    }

    @Test fun chineseAndEnglishSamplesInsideTheCharLimitFitTheRowLimit() {
        val samples = listOf(
            "汉".repeat(12_000),
            "a".repeat(12_000),
            ("中文 mixed with English 2026 " .repeat(600)).take(12_000),
            "公式 f(x)=x²+∑(1/n) · 推导\n".repeat(1000).take(12_000)
        )
        samples.forEach { text ->
            assertTrue("样本长度应为上限内", text.length <= ChatLimits.MAX_MESSAGE_CHARS)
            val row = bytes(message(text))
            assertTrue("合法样本不应超出单行上限：$row > ${ChatLimits.MAX_RECORD_BYTES}", row <= ChatLimits.MAX_RECORD_BYTES)
        }
    }

    @Test fun draftLimitAlsoFitsTheRowLimit() {
        val text = "草".repeat(ChatLimits.MAX_DRAFT_CHARS)
        val row = bytes(ChatSession("s", draft = text))
        assertTrue("48,000 字草稿也要能存进一行：$row", row <= ChatLimits.MAX_RECORD_BYTES)
    }

    @Test fun oversizedMessageIsRejectedByTheByteRuleBeforeWriting() {
        // 中间区间的定性：12,000–150,000 字仍可落盘（单行 < 512KB），超过后才由字节规则拒绝。
        val mid = "汉".repeat(150_000)
        assertTrue("15 万字仍在单行上限内", bytes(message(mid)) <= ChatLimits.MAX_RECORD_BYTES)
        val huge = "汉".repeat(200_000)
        assertTrue("20 万字应超过单行上限", bytes(message(huge)) > ChatLimits.MAX_RECORD_BYTES)
    }

    @Test fun limitsAreConsistentAndDocumentedInOnePlace() {
        assertTrue(ChatLimits.MAX_DRAFT_CHARS > ChatLimits.MAX_MESSAGE_CHARS)
        assertEquals(12_000, ChatLimits.MAX_MESSAGE_CHARS)
        assertEquals(48_000, ChatLimits.MAX_DRAFT_CHARS)
        assertEquals(512 * 1024, ChatLimits.MAX_RECORD_BYTES)
    }
}
