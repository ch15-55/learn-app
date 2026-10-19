package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class AiSplitTest {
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
