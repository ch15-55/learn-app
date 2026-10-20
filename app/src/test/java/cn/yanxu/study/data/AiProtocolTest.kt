package cn.yanxu.study.data

import org.junit.Assert.*
import org.junit.Test

/**
 * F10 协议层：只认受控 JSON 块；未知工具、未知字段、缺字段、类型不对、越界数值都在本地拒绝。
 * 自然语言里出现“已完成”“已修改”不构成任何写入依据。
 */
class AiProtocolTest {
    private fun call(json: String): AiActionCall = AiProtocol.extract(json).single()

    @Test fun extractsSingleStructuredCall() {
        val text = """
            我先看一下今天的任务。
            ```yanxu-action
            {"tool":"tasks.query","requestId":"r-1","args":{"date":"2026-10-20","limit":5}}
            ```
        """.trimIndent()
        val c = call(text)
        assertEquals("tasks.query", c.tool)
        assertEquals("r-1", c.requestId)
        assertEquals("2026-10-20", c.args.str("date"))
        assertEquals(5, c.args.int("limit"))
        assertNull(AiProtocol.validate(c))
    }

    @Test fun extractsBatchButCapsTheCount() {
        val actions = (1..9).joinToString(",") { """{"tool":"tasks.query","requestId":"r$it","args":{}}""" }
        val text = "```yanxu-action\n{\"actions\":[$actions]}\n```"
        assertEquals(AiProtocol.MAX_CALLS, AiProtocol.extract(text).size)
    }

    @Test fun plainTextWithoutBlockExecutesNothing() {
        assertTrue(AiProtocol.extract("我已经把任务挪到明天下午了，放心。").isEmpty())
        assertTrue(AiProtocol.extract("```json\n{\"tool\":\"task.defer\"}\n```").isEmpty())
    }

    @Test fun unknownToolIsRejected() {
        val c = call("```yanxu-action\n{\"tool\":\"sql.exec\",\"requestId\":\"r\",\"args\":{\"sql\":\"delete from tasks\"}}\n```")
        assertEquals("没有这个操作（未知工具）", AiProtocol.validate(c)?.reason)
    }

    @Test fun unknownOrNestedFieldIsRejected() {
        val extra = call("```yanxu-action\n{\"tool\":\"task.move\",\"requestId\":\"r\",\"args\":{\"taskId\":\"t1\",\"date\":\"2026-10-21\",\"force\":true}}\n```")
        assertTrue(AiProtocol.validate(extra)!!.reason.contains("不允许的字段"))
        val nested = call("```yanxu-action\n{\"tool\":\"task.move\",\"requestId\":\"r\",\"args\":{\"taskId\":\"t1\",\"date\":{\"x\":1}}}\n```")
        assertTrue(AiProtocol.validate(nested)!!.reason.contains("不能是嵌套对象"))
    }

    @Test fun missingRequiredFieldIsRejected() {
        val c = call("```yanxu-action\n{\"tool\":\"task.move\",\"requestId\":\"r\",\"args\":{\"date\":\"2026-10-21\"}}\n```")
        assertTrue(AiProtocol.validate(c)!!.reason.contains("缺少必要参数"))
    }

    @Test fun numericBoundsAreEnforcedBeforeWriting() {
        fun reason(json: String) = AiProtocol.validate(call("```yanxu-action\n$json\n```"))?.reason.orEmpty()
        assertTrue(reason("""{"tool":"score.correct","requestId":"r","args":{"taskId":"t","accuracy":101,"independence":1,"reason":"改"}}""").contains("accuracy"))
        assertTrue(reason("""{"tool":"score.correct","requestId":"r","args":{"taskId":"t","accuracy":80,"independence":4,"reason":"改"}}""").contains("independence"))
        assertTrue(reason("""{"tool":"score.correct","requestId":"r","args":{"taskId":"t","accuracy":80,"independence":-1,"reason":"改"}}""").contains("independence"))
        assertTrue(reason("""{"tool":"task.move","requestId":"r","args":{"taskId":"t","date":"2026-10-21","minutes":999}}""").contains("minutes"))
        assertTrue(reason("""{"tool":"prefs.update","requestId":"r","args":{"dailyMinutes":19}}""").contains("dailyMinutes"))
        assertTrue(reason("""{"tool":"wrong.update","requestId":"r","args":{"id":"w","personalDifficulty":9}}""").contains("personalDifficulty"))
    }

    @Test fun emptyUpdateAndHugeArrayAreRejected() {
        val empty = call("```yanxu-action\n{\"tool\":\"notes.update\",\"requestId\":\"r\",\"args\":{\"id\":\"c1\"}}\n```")
        assertEquals("没有要修改的字段", AiProtocol.validate(empty)?.reason)
        val many = (1..30).joinToString(",") { "\"类型$it\"" }
        val arr = call("```yanxu-action\n{\"tool\":\"wrong.update\",\"requestId\":\"r\",\"args\":{\"id\":\"w\",\"errorTypes\":[$many]}}\n```")
        assertTrue(AiProtocol.validate(arr)!!.reason.contains("条目过多"))
    }

    @Test fun batchAndDeleteToolsRequireConfirmation() {
        assertTrue(AiProtocol.spec("task.replan")!!.confirm)
        assertTrue(AiProtocol.spec("notes.delete")!!.confirm)
        assertFalse(AiProtocol.spec("notes.update")!!.confirm)
        assertFalse(AiProtocol.spec("wrong.update")!!.confirm)
    }

    @Test fun promptCatalogCoversEveryRegisteredTool() {
        val catalog = AiProtocol.promptCatalog()
        AiProtocol.specs.forEach { spec ->
            assertTrue("提示词缺少工具 ${spec.name}", catalog.contains(spec.name))
            spec.allow.forEach { key -> assertTrue("提示词缺少参数 ${spec.name}.$key", catalog.contains(key)) }
        }
        // 没有注册的工具不能出现在提示词里，避免模型照着不存在的名字调用。
        val listed = Regex("- ([a-z]+\\.[a-z]+)（").findAll(catalog).map { it.groupValues[1] }.toSet()
        assertEquals(AiProtocol.specs.map { it.name }.toSet(), listed)
    }
}
