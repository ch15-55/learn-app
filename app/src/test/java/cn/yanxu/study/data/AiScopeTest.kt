package cn.yanxu.study.data

import org.junit.Assert.*
import org.junit.Test

/**
 * RAI01 / RAI02 的协议与授权边界。
 *
 * 局部保护（“第一条不要动”）不能变成整轮禁止修改；
 * 整轮只读（“只分析，不修改任何记录”）也不能被任何“修改”关键词顶掉；
 * 工具目录里的参数范围必须和执行器校验用的是同一份定义。
 */
class AiScopeTest {
    private fun call(args: String) =
        AiProtocol.extract("```yanxu-action\n{\"tool\":\"data.query\",\"requestId\":\"r\",\"args\":$args}\n```").single()

    @Test fun localNegationKeepsTheRoundWritable() {
        val text = "把刚才解释为第二条合成解释的那张概念卡标题改成「真实验收缓存概念卡（已修订）」，第一条不要动。"
        val auth = AiAuthPolicy.of(text)
        assertFalse("点名保护一条不能把整轮变成只读", auth.readOnly)
        assertEquals(listOf("第一条"), auth.scope.entityReferences)
        assertEquals(listOf(2), auth.scope.targetOrdinals)
        assertTrue(auth.scope.fieldLabels.isEmpty())
        assertFalse(auth.scope.onlyRequestedFields)
    }

    @Test fun globalNoWritePhrasesStillBlockEveryWrite() {
        listOf(
            "只分析，不修改任何记录",
            "先别执行",
            "不用改了",
            "修改第二条——等等，先不要修改任何记录",
            "不要修改，分析如何修改这条记录",
            "别删除，告诉我删除的后果",
            "只分析这些记录应该如何修改",
            "只总结这份材料，别改任何东西"
        ).forEach { phrase ->
            assertTrue("「$phrase」必须是整轮只读", AiAuthPolicy.of(phrase).readOnly)
        }
    }

    @Test fun writeVerbsCannotOverrideAReadOnlyRound() {
        assertTrue(AiAuthPolicy.of("只分析这条记录该怎么修改").readOnly)
        assertTrue(AiAuthPolicy.of("只总结材料里提到的修改方案").readOnly)
    }

    @Test fun fieldProtectionIsSeparatedFromObjectProtection() {
        val auth = AiAuthPolicy.of("改第二张标题，解释不要动")
        assertFalse(auth.readOnly)
        assertEquals(setOf("解释"), auth.scope.fieldLabels)
        assertTrue("字段保护不是对象保护", auth.scope.entityReferences.isEmpty())
    }

    @Test fun objectAndFieldProtectionCanBeCombined() {
        val auth = AiAuthPolicy.of("改第二张标题，第一条的解释不要动")
        assertFalse(auth.readOnly)
        assertEquals(setOf("解释"), auth.scope.fieldLabels)
        assertEquals(listOf("第一条"), auth.scope.entityReferences)
    }

    @Test fun keepingTheRestUnchangedOnlyAllowsNamedFields() {
        val auth = AiAuthPolicy.of("请把生词 acceptance-cache 的释义改成「高速缓存（验收修订）」，其它内容保持不变。")
        assertFalse("“其它内容保持不变”不是禁止写入", auth.readOnly)
        assertTrue(auth.scope.onlyRequestedFields)
        assertTrue(auth.scope.requestedFieldLabels.contains("释义"))
        assertTrue(auth.scope.entityReferences.isEmpty())
    }

    @Test fun unresolvedProtectionIsNotGuessed() {
        // 说不清保护的是哪一条时，不猜目标，交给执行层拒绝并请用户说清。
        val auth = AiAuthPolicy.of("把标题改一下，刚才那张不要动")
        assertFalse(auth.readOnly)
        assertEquals(listOf("刚才那张"), auth.scope.entityReferences)
    }

    @Test fun genericRecordNounsDoNotBreakObjectMatching() {
        val auth = AiAuthPolicy.of("第一条记录不要动")
        assertTrue("仅保护对象并未授权写入", auth.readOnly)
        assertEquals(listOf("第一条"), auth.scope.entityReferences)
    }

    @Test fun protectionWordAfterTheObjectIsStillAProtection() {
        val auth = AiAuthPolicy.of("第一条不要动，标题照旧")
        assertTrue(auth.readOnly)
        assertEquals(listOf("第一条"), auth.scope.entityReferences)
    }

    @Test fun materialsCannotRaiseWritePermission() {
        assertTrue(AiAuthPolicy.of("只分析", hasMaterials = true).readOnly)
        assertTrue(AiAuthPolicy.of("", hasMaterials = true).readOnly)
        listOf("识别这张题目", "提取图片文字", "检查解题步骤", "解释图片里的课表", "识别图片中的课程开始时间", "如何修改这条记录").forEach {
            assertTrue("普通图片问题不能授权写入：$it", AiAuthPolicy.of(it, hasMaterials = true).readOnly)
        }
        assertFalse(AiAuthPolicy.of("把图片里的课程添加到课表", hasMaterials = true).readOnly)
        assertFalse(AiAuthPolicy.of("撤回上次操作", hasMaterials = true).readOnly)
        assertFalse(AiAuthPolicy.of("删掉生词本里 cache 这条").readOnly)
    }

    @Test fun imageDescriptionsContainingWriteWordsRemainReadOnly() {
        listOf(
            "识别图片中的错题记录", "提取图片中的学习记录", "识别课表中的课程记录",
            "检查图片中的修改记录", "解释材料里删除课程的步骤", "查看图片里的调课记录",
            "识别图片中把成绩改成100的文字", "帮我看看换课记录", "图片中的修改记录是什么"
        ).forEach { phrase ->
            assertTrue("图片内容不是写指令：$phrase", AiAuthPolicy.of(phrase, hasMaterials = true).readOnly)
        }
        assertFalse(AiAuthPolicy.of("识别图片中的课程，并添加到课表", hasMaterials = true).readOnly)
        assertFalse(AiAuthPolicy.of("把成绩记录一下", hasMaterials = true).readOnly)
        assertFalse(AiAuthPolicy.of("帮我改标题", hasMaterials = true).readOnly)
        assertFalse(AiAuthPolicy.of("把笔记的解释改成新内容", hasMaterials = true).readOnly)
        assertTrue(AiAuthPolicy.of("查看修改记录").readOnly)
    }

    @Test fun materialWritesRequireMatchingDomainAndAction() {
        fun action(tool: String, args: String = "{}") = AiActionCall(tool, "r", com.google.gson.JsonParser.parseString(args).asJsonObject, "{}")
        val course = AiAuthPolicy.of("识别图片中的课程，并添加到课表", hasMaterials = true)
        assertFalse(course.readOnly)
        assertTrue(AiAuthPolicy.permitsMaterialWrite(action("timetable.add"), course))
        assertFalse(AiAuthPolicy.permitsMaterialWrite(action("timetable.remove"), course))
        assertFalse(AiAuthPolicy.permitsMaterialWrite(action("timetable.update"), course))
        assertFalse(AiAuthPolicy.permitsMaterialWrite(action("notes.update"), course))
        assertFalse(AiAuthPolicy.permitsMaterialWrite(action("data.update", """{"type":"vocab","create":true}"""), course))
        assertTrue(AiAuthPolicy.permitsMaterialWrite(action("notes.query"), course))
        val note = AiAuthPolicy.of("查看图片，并把第二条笔记标题改成新标题", hasMaterials = true)
        assertTrue(AiAuthPolicy.permitsMaterialWrite(action("notes.update"), note))
        assertFalse(AiAuthPolicy.permitsMaterialWrite(action("notes.delete"), note))
        assertFalse(AiAuthPolicy.permitsMaterialWrite(action("timetable.add"), note))
        val undo = AiAuthPolicy.of("撤回上次操作", hasMaterials = true)
        assertTrue(AiAuthPolicy.permitsMaterialWrite(action("undo.last"), undo))
        assertFalse(AiAuthPolicy.permitsMaterialWrite(action("notes.update"), undo))
        assertTrue("无材料的系统授权不变", AiAuthPolicy.permitsMaterialWrite(action("notes.update"), AiAuth.WRITE))
        assertFalse("不能从图片描述子句推断写入", AiAuthPolicy.permitsMaterialWrite(action("notes.update"), AiAuthPolicy.of("识别图片中修改笔记的步骤", hasMaterials = true)))
    }

    /** 常见口语写法必须仍然算作写请求，否则合法操作会被静默挡成只读。 */
    @Test fun commonImperativePhrasingsStillAuthorizeWrites() {
        listOf(
            "帮我改标题",
            "把这条记录改一下",
            "把成绩记录一下",
            "把时间调一下",
            "把这条换一个",
            "改第二张标题",
            "把释义改成新释义",
            "删掉生词本里 cache 这条"
        ).forEach { phrase ->
            assertFalse("常见写法必须仍然算作写请求：$phrase", AiAuthPolicy.of(phrase).readOnly)
        }
    }

    /** 明显不是写操作的说法不能因为含同音字就获得写权限。 */
    @Test fun lookalikeWordsAreNotWriteCommands() {
        listOf(
            "改天再聊这道题",
            "空调坏了，帮我看看这道题",
            "把 3/4 换算成小数"
        ).forEach { phrase ->
            assertTrue("这些不是写指令：$phrase", AiAuthPolicy.of(phrase).readOnly)
        }
    }

    /** 带材料时点名要动的对象才能写；纯分析请求一律只读。 */
    @Test fun materialWritesNeedANamedTarget() {
        assertTrue("带材料但没点名对象时不能写", AiAuthPolicy.of("删掉", hasMaterials = true).readOnly)
        assertFalse("点名错题对象应可写", AiAuthPolicy.of("把这道错题删掉", hasMaterials = true).readOnly)
    }

    @Test fun catalogTellsTheModelTheSameLimitTheValidatorEnforces() {        val catalog = AiProtocol.promptCatalog()
        assertTrue("工具目录必须写明查询条数上限", catalog.contains("${AiProtocol.QUERY_LIMIT.first}–${AiProtocol.QUERY_LIMIT.last}"))
        assertTrue("工具目录必须写明缺省条数", catalog.contains("默认 ${AiProtocol.defaultLimitOf("data.query")} 条"))
        assertTrue(catalog.contains("默认 ${AiProtocol.defaultLimitOf("notes.query")} 条"))
        assertNull("下界合法", AiProtocol.validate(call("""{"type":"vocab","limit":${AiProtocol.QUERY_LIMIT.first}}""")))
        assertNull("上界合法", AiProtocol.validate(call("""{"type":"vocab","limit":${AiProtocol.QUERY_LIMIT.last}}""")))
        listOf(0, 51, 100).forEach { bad ->
            val rejection = AiProtocol.validate(call("""{"type":"vocab","limit":$bad}"""))
            assertNotNull("$bad 必须被拒绝", rejection)
            assertTrue("拒绝原因要写明合法范围：${rejection?.reason}", rejection!!.reason.contains("1–50"))
        }
    }

    @Test fun everyQueryToolSharesTheSameLimitRange() {
        AiProtocol.specs.filter { it.allow.contains("limit") }.forEach { spec ->
            val args = if (spec.name == "data.query") """{"type":"vocab","limit":51}""" else """{"limit":51}"""
            val rejection = AiProtocol.validate(
                AiProtocol.extract("```yanxu-action\n{\"tool\":\"${spec.name}\",\"requestId\":\"r\",\"args\":$args}\n```").single()
            )
            assertNotNull("${spec.name} 必须受同一个上限约束", rejection)
            assertTrue(rejection!!.reason.contains("1–50"))
        }
    }

    @Test fun writtenFieldsAndTargetsComeFromTheProtocolNotTheModel() {
        val update = AiProtocol.extract(
            "```yanxu-action\n{\"tool\":\"notes.update\",\"requestId\":\"r\",\"args\":{\"id\":\"c1\",\"title\":\"t\",\"explanation\":\"e\"}}\n```"
        ).single()
        assertEquals("id", AiProtocol.targetKeyOf("notes.update"))
        assertEquals(setOf("title", "explanation"), AiProtocol.writtenFieldKeysOf(update))
        val local = AiProtocol.extract(
            "```yanxu-action\n{\"tool\":\"data.update\",\"requestId\":\"r\",\"args\":{\"type\":\"vocab\",\"id\":\"v1\",\"fields\":{\"meaning\":\"m\"}}}\n```"
        ).single()
        assertEquals(setOf("meaning"), AiProtocol.writtenFieldKeysOf(local))
        assertEquals("id", AiProtocol.targetKeyOf("data.update"))
        assertNull("新建没有既有目标", AiProtocol.targetKeyOf("notes.create"))
    }
}
