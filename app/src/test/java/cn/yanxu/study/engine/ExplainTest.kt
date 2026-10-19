package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class ExplainTest {
    @Test fun `parse feedback lists and next question`() {
        val f = ExplainPrompt.parse("""{"strengths":["条件找对了"],"omissions":["漏了定义域"],"jumps":["直接用了结论"],"nextQuestion":"为什么定义域要排除0？"}""")
        assertNotNull(f)
        assertEquals(listOf("条件找对了"), f!!.strengths)
        assertEquals(listOf("漏了定义域"), f.omissions)
        assertEquals(listOf("直接用了结论"), f.jumps)
        assertTrue(f.nextQuestion.contains("定义域"))
        assertFalse(f.unclear)
    }

    @Test fun `parse unclear and invalid responses`() {
        val f = ExplainPrompt.parse("""{"strengths":[],"omissions":[],"jumps":[],"nextQuestion":"能再说说条件吗","unclear":true}""")
        assertNotNull(f); assertTrue(f!!.unclear)
        assertNull(ExplainPrompt.parse("不是 JSON"))
        assertNull(ExplainPrompt.parse("""{"strengths":[],"omissions":[],"jumps":[],"nextQuestion":""}"""))
    }

    @Test fun `prompt carries statement and explanation but not answers`() {
        val user = ExplainPrompt.user("求极限", "先看定义域再代入")
        assertTrue(user.contains("求极限"))
        assertTrue(user.contains("先看定义域再代入"))
        assertFalse(user.contains("完整答案"))
    }
}
