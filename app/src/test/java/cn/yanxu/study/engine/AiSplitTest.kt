package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class AiSplitTest {
    @Test fun `bounds smaller than float precision leave no crop instead of throwing`() {
        val result = AiSplitPrompt.parse("""{"questions":[{"statement":"甲","left":0.5,"top":0.1,"right":0.5000000001,"bottom":0.9},{"statement":"乙"}]}""") as AiSplitResult.Success
        assertTrue(result.questions.all { it.crop.isBlank() })
    }

    @Test fun `wrong questions container types return failure without throwing`() {
        listOf("null", "{}", "true", "42", "\"questions\"").forEach { value ->
            assertTrue(value, AiSplitPrompt.parse("""{"questions":$value}""") is AiSplitResult.Failure)
        }
    }

    @Test fun `wrong statement types are skipped without inventing a question`() {
        listOf("{}", "[]", "[\"fake\"]", "true", "42").forEach { value ->
            val result = AiSplitPrompt.parse("""{"questions":[{"statement":$value},{"statement":"甲"},{"statement":"乙"}]}""")
            assertTrue(value, result is AiSplitResult.Success)
            assertEquals(value, listOf("甲", "乙"), (result as AiSplitResult.Success).questions.map { it.statement })
        }
    }

    @Test fun `one invalid coordinate never becomes a guessed crop boundary`() {
        listOf("\"left\":-1", "\"left\":null", "\"left\":\"NaN\"").forEach { left ->
            val result = AiSplitPrompt.parse("""{"questions":[{"statement":"甲",$left,"top":0.1,"right":0.9,"bottom":0.9},{"statement":"乙"}]}""") as AiSplitResult.Success
            assertTrue(left, result.questions.all { it.crop.isBlank() })
        }
    }

    @Test fun `parse two questions with normalized crop and page`() {
        val result = AiSplitPrompt.parse("""{"questions":[
            {"statement":"第一题","page":1,"left":0.1,"top":0.2,"right":0.9,"bottom":0.4},
            {"statement":"第二题","page":2,"left":0,"top":0,"right":0,"bottom":0}
        ]}""")
        assertTrue(result is AiSplitResult.Success)
        val qs = (result as AiSplitResult.Success).questions
        assertEquals(2, qs.size)
        assertEquals(1, qs[0].page)
        assertTrue(qs[0].crop.isNotBlank())
        assertTrue(qs[1].crop.isBlank())
        assertEquals(2, qs[1].page)
    }

    @Test fun `parser rejects one question or missing statements`() {
        assertTrue(AiSplitPrompt.parse("""{"questions":[{"statement":"只有一题"}]}""") is AiSplitResult.Failure)
        assertTrue(AiSplitPrompt.parse("""{"questions":[{"statement":""},{"statement":"第二题"}]}""") is AiSplitResult.Failure)
        assertTrue(AiSplitPrompt.parse("不是 JSON") is AiSplitResult.Failure)
    }

    @Test fun `invalid coordinates fall back to no crop instead of guessing`() {
        val result = AiSplitPrompt.parse("""{"questions":[
            {"statement":"甲","left":-1,"top":0.2,"right":2,"bottom":0.4},
            {"statement":"乙","left":0.4,"top":0.5,"right":0.2,"bottom":0.9}
        ]}""")
        val qs = (result as AiSplitResult.Success).questions
        assertTrue(qs.all { it.crop.isBlank() })
    }
}
