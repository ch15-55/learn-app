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

    @Test fun newDomainsAreRegisteredWithTheirRequiredFields() {
        listOf("tasks.create", "tasks.update", "tasks.remove", "tasknotes.query", "tasknotes.update",
            "timetable.add", "timetable.update", "timetable.remove", "reminders.query", "reminders.update",
            "paperresult.record", "review.basket", "backup.prepare").forEach { name ->
            assertNotNull("缺少工具 $name", AiProtocol.spec(name))
        }
        assertTrue(AiProtocol.specs.size >= 34)
        assertTrue(AiProtocol.spec("tasks.remove")!!.confirm)
        assertTrue(AiProtocol.spec("timetable.remove")!!.confirm)
        assertFalse(AiProtocol.spec("tasks.update")!!.confirm)
    }

    @Test fun readOnlyPhrasesDoNotAuthorizeWrites() {
        assertTrue(AiAuthPolicy.of("只总结这份材料，别改任何东西").readOnly)
        assertTrue(AiAuthPolicy.of("帮我看看这道错题").readOnly)
        assertTrue(AiAuthPolicy.of("解释一下这一段").readOnly)
        assertFalse(AiAuthPolicy.of("把这条笔记标题改成Cache").readOnly)
        assertFalse(AiAuthPolicy.of("帮我看看这条笔记，把标题改成Cache").readOnly)
        assertFalse(AiAuthPolicy.of("明天下午有课，把那段时间的任务挪开").readOnly)
        assertTrue("只有附件没有文字时不授权写操作", AiAuthPolicy.of("", hasMaterials = true).readOnly)
    }

    @Test fun toolResultsAreBoundedAndMarkPendingOrFailed() {
        val big = "长".repeat(9000)
        val records = listOf(
            AiActionRecord(id = "1", requestId = "r1", tool = "notes.query", request = "{}", status = AiActionRecord.DONE,
                summary = "查到 2 张", detail = big, entityIds = listOf("c1")),
            AiActionRecord(id = "2", requestId = "r2", tool = "task.replan", request = "{}", status = AiActionRecord.PREVIEW, summary = "待确认"),
            AiActionRecord(id = "3", requestId = "r3", tool = "tasks.create", request = "{}", status = AiActionRecord.FAILED, summary = "没有执行：额度不足")
        )
        val message = toolResultMessage(records)
        assertTrue(message.length <= 6000)
        assertTrue(message.contains("待确认"))
        assertTrue(message.contains("没有执行：额度不足"))
        assertTrue(message.contains("不要说成完成") || message.contains("不要"))
        assertFalse("不能把整段长文本原样塞回模型", message.contains("长".repeat(2000)))
    }

    @Test fun newToolArgumentsAreTypeChecked() {
        fun reason(json: String) = AiProtocol.validate(call("```yanxu-action\n$json\n```"))?.reason.orEmpty()
        assertTrue(reason("""{"tool":"tasks.create","requestId":"r","args":{"nodeId":"math-008","date":"2026-10-21","minutes":"30"}}""").contains("minutes"))
        assertTrue(reason("""{"tool":"timetable.add","requestId":"r","args":{"name":"课","dayOfWeek":8,"startMinute":540,"endMinute":600}}""").contains("dayOfWeek"))
        assertTrue(reason("""{"tool":"reminders.update","requestId":"r","args":{"remindersEnabled":"yes"}}""").contains("remindersEnabled"))
        assertTrue(reason("""{"tool":"paperresult.record","requestId":"r","args":{"taskId":"t","number":1,"outcome":"大概对"}}""").contains("对/错/半对"))
        assertTrue(reason("""{"tool":"tasks.update","requestId":"r","args":{"taskId":"t"}}""").contains("没有要修改的字段"))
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
