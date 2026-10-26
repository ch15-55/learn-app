package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class AiOcrTest {
    @Test fun `wrong text types return failure instead of throwing or inventing text`() {
        listOf("{}", "[]", "[\"fake\"]", "true", "42", "null").forEach { value ->
            assertTrue(value, AiOcrPrompt.parse("""{"text":$value}""") is AiOcrResult.Failure)
        }
    }

    @Test fun `code fenced long text stays a string and is bounded`() {
        val text = "a".repeat(100_001)
        val result = AiOcrPrompt.parse("```json\n{\"text\":\"$text\"}\n```") as AiOcrResult.Success
        assertEquals(text.take(100_000), result.text)
    }

    @Test fun `parse visible text and keep line breaks`() {
        val result = AiOcrPrompt.parse("""{"text":"第一行\n第二行"}""")
        assertTrue(result is AiOcrResult.Success)
        assertTrue((result as AiOcrResult.Success).text.contains("\n"))
    }

    @Test fun `empty or invalid text is failure not success`() {
        assertTrue(AiOcrPrompt.parse("""{"text":""}""") is AiOcrResult.Failure)
        assertTrue(AiOcrPrompt.parse("不是 JSON") is AiOcrResult.Failure)
        assertTrue(AiOcrPrompt.parse("""{"text":"   "}""") is AiOcrResult.Failure)
    }

    @Test fun `prompt forbids guessing`() {
        assertTrue(AiOcrPrompt.SYSTEM.contains("不要猜测"))
        assertTrue(AiOcrPrompt.SYSTEM.contains("□"))
    }
}
