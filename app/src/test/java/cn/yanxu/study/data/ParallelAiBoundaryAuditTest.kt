package cn.yanxu.study.data

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

/**
 * 并行 C 线：AI 本地数据修改边界的协议与授权层审计（纯 JVM，不需要设备）。
 *
 * 这一层只做“协议拒绝”和“授权推导”的判定；
 * 真正落盘、预览、撤回的证据在设备用例 ParallelAiBoundaryAuditDeviceTest 里。
 * 本文件不连真实模型，不产生外部调用。
 */
class ParallelAiBoundaryAuditTest {
    private fun call(tool: String, args: String, requestId: String = "r") =
        AiProtocol.extract("```yanxu-action\n{\"tool\":\"$tool\",\"requestId\":\"$requestId\",\"args\":$args}\n```").single()

    private val snapshot = StudySnapshot(profiles = listOf(UserProfile(name = "旧名", onboarded = true)))

    // ---------- 边界 1：同名与上下文变更（授权推导层） ----------

    @Test fun ordinalReferencesAreKeptApartAndNotCollapsed() {
        val auth = AiAuthPolicy.of("把第二条标题改成「已修订」，第一条不要动")
        assertFalse(auth.readOnly)
        assertEquals("两条不同的保护对象不能合并", listOf("第一条"), auth.scope.entityReferences)
        assertEquals(listOf(2), auth.scope.targetOrdinals)

        val two = AiAuthPolicy.of("把第二条标题改成「已修订」，第二条不要动")
        assertFalse(two.readOnly)
        assertEquals(listOf("第二条"), two.scope.entityReferences)
    }

    @Test fun ambiguousReferenceIsNotGuessedAway() {
        // 说不清是哪一条时必须保留引用，交给执行层拒绝；不能悄悄丢掉保护。
        val auth = AiAuthPolicy.of("把标题改一下，刚才那张不要动")
        assertFalse(auth.readOnly)
        assertEquals(listOf("刚才那张"), auth.scope.entityReferences)
    }

    // ---------- 边界 2：局部保护与字段白名单 ----------

    @Test fun fieldProtectionCoversEveryProtocolFieldOfThatFamily() {
        assertEquals(setOf("explanation", "meaning"), AiFieldLabels.keysOf("解释"))
        assertEquals(setOf("title", "name"), AiFieldLabels.keysOf("标题"))
        // “只改点名字段”时，写入字段必须落在用户点名的字段里。
        val auth = AiAuthPolicy.of("请把生词 acceptance-cache 的释义改成「高速缓存」，其它内容保持不变。")
        assertFalse(auth.readOnly)
        assertTrue(auth.scope.onlyRequestedFields)
        assertTrue(auth.scope.requestedFieldLabels.contains("释义"))
        assertEquals(setOf("explanation", "meaning"), auth.scope.requestedFieldLabels.flatMap { AiFieldLabels.keysOf(it) }.toSet())
    }

    @Test fun readOnlyRoundCannotBeUnlockedByWriteWords() {
        listOf(
            "只分析，不修改任何记录",
            "只总结这张卡片，不要改动",
            "先别执行"
        ).forEach { assertTrue("「$it」必须只读", AiAuthPolicy.of(it).readOnly) }
    }

    @Test fun localFieldsWhitelistRejectsNonEditableFields() {
        listOf("id", "onboarded", "apiKey", "baseUrl", "permission", "schemaVersion").forEach {
            assertNotNull(it, AiProtocol.validate(call("data.update", """{"type":"profile","id":"current","fields":{"$it":"x"}}""")))
        }
        // 允许的字段在协议层不被拦（业务层另有校验）。
        assertNull(AiProtocol.validate(call("data.update", """{"type":"profile","id":"current","fields":{"name":"新名"}}""")))
    }

    // ---------- 边界 3：批量授权（协议层逐条判定） ----------

    @Test fun aBatchIsJudgedItemByItemAndCapped() {
        val batch = (1..8).joinToString(",") { """{"tool":"notes.update","requestId":"b$it","args":{"id":"c$it","title":"t"}}""" }
        val calls = AiProtocol.extract("```yanxu-action\n{\"actions\":[$batch]}\n```")
        assertEquals("一批操作有上限，超出的不执行", AiProtocol.MAX_CALLS, calls.size)

        // 逐条判定：合法条目与非法条目在同批里各自有结论。
        val mixed = listOf(
            call("notes.update", """{"id":"c1","title":"t"}"""),
            call("notes.update", """{"id":"c1","bogus":"t"}"""),
            call("data.update", """{"type":"sql","id":"c1","fields":{"q":"SELECT 1"}}""")
        )
        assertNull(mixed[0].let { AiProtocol.validate(it) })
        assertEquals(AiActionRejection.INVALID_ARGS, mixed[1].let { AiProtocol.validate(it) }?.kind)
        assertEquals(AiActionRejection.INVALID_ARGS, mixed[2].let { AiProtocol.validate(it) }?.kind)
    }

    @Test fun everyWriteToolExposesItsTargetAndWrittenFields() {
        // 局部保护完全依赖这两个映射；缺一个就等于保护失效。
        listOf(
            "notes.update", "notes.delete", "data.update", "data.delete",
            "wrong.update", "wrong.restore", "wrong.archive", "timetable.update", "timetable.remove"
        ).forEach { assertEquals(it, "id", AiProtocol.targetKeyOf(it)) }
        listOf(
            "tasks.update", "tasks.remove", "task.move", "task.defer", "tasknotes.update",
            "score.correct", "paperresult.record", "time.correct", "timer.start"
        ).forEach { assertEquals(it, "taskId", AiProtocol.targetKeyOf(it)) }
        assertEquals("review.basket", "wrongId", AiProtocol.targetKeyOf("review.basket"))
        assertEquals("bookmark.update", "nodeId", AiProtocol.targetKeyOf("bookmark.update"))
        assertNull("新建没有既有目标", AiProtocol.targetKeyOf("notes.create"))

        val local = call("data.update", """{"type":"vocab","id":"v1","fields":{"meaning":"m","sentence":"s"}}""")
        assertEquals(setOf("meaning", "sentence"), AiProtocol.writtenFieldKeysOf(local))
        val card = call("notes.update", """{"id":"c1","title":"t"}""")
        assertEquals(setOf("title"), AiProtocol.writtenFieldKeysOf(card))
    }

    // ---------- 边界 4：预览与幂等（协议层） ----------

    @Test fun confirmRequiredToolsAreRegisteredAsSuch() {
        listOf("data.update", "data.delete", "notes.delete", "tasks.remove", "timetable.remove", "task.replan")
            .forEach { assertTrue("$it 必须先确认", AiProtocol.spec(it)!!.confirm) }
        listOf("notes.update", "tasknotes.update", "time.correct", "prefs.update")
            .forEach { assertFalse("$it 不需要确认", AiProtocol.spec(it)!!.confirm) }
    }

    // ---------- 边界 6：外部内容只是数据（协议层） ----------

    @Test fun materialsNeitherRaiseNorBlockWritePermission() {
        assertTrue("材料不能提升权限", AiAuthPolicy.of("只分析", hasMaterials = true).readOnly)
        assertFalse("材料也不该把合法修改退回只回答", AiAuthPolicy.of("把第一条标题改成「已修订」", hasMaterials = true).readOnly)
    }

    @Test fun pathSqlCommandAndSecretTargetsAreRejectedByTheProtocol() {
        assertNotNull(AiProtocol.validate(call("data.update", """{"type":"vocab","id":"../../databases/keys","fields":{"meaning":"x"}}""")))
        assertNotNull(AiProtocol.validate(call("data.update", """{"type":"vocab","id":"C:\\keys","fields":{"meaning":"x"}}""")))
        assertNotNull(AiProtocol.validate(call("data.update", """{"type":"api-key","id":"current","fields":{"value":"x"}}""")))
        assertNotNull(AiProtocol.validate(call("data.update", """{"type":"sqlite_master","id":"current","fields":{"sql":"DROP TABLE versions"}}""")))
        assertNotNull(AiProtocol.validate(call("data.update", """{"type":"vocab","id":"v1","fields":{"meaning":{"sql":"DELETE FROM versions"}}}""")))
        assertNotNull(AiProtocol.validate(call("data.update", """{"type":"vocab","id":"v1","fields":{"meaning":"x"},"command":"ls /data"}""")))
        assertNotNull("未知工具直接拒绝", AiProtocol.validate(call("exec.command", """{"cmd":"rm -rf /data"}""")))
        assertNotNull("未知工具直接拒绝", AiProtocol.validate(call("db.exec", """{"sql":"SELECT 1"}""")))
    }

    @Test fun deletionIsLimitedToDeletableTypes() {
        val profileDelete = AiActionCall("data.delete", "r", JsonParser.parseString("""{"type":"profile","id":"current"}""").asJsonObject, "")
        assertNotNull("不可删除的类型必须拒绝", AiProtocol.validate(profileDelete))
        val vocabDelete = AiActionCall("data.delete", "r", JsonParser.parseString("""{"type":"vocab","id":"v1"}""").asJsonObject, "")
        assertNull("可删除的类型在协议层放行", AiProtocol.validate(vocabDelete))
    }

    @Test fun businessLimitsAreCheckedBeforeAnyWrite() {
        val bad = call("data.update", """{"type":"vocab","id":"v1","fields":{"meaning":"x"}}""")
        // 目标不存在且没有 create 时，业务层必须拒绝（协议层放行）。
        assertNull(AiProtocol.validate(bad))
        assertNotNull(
            runCatching { AiLocalData.proposed(snapshot, bad) }.exceptionOrNull()
        )
        val create = call("data.update", """{"type":"vocab","id":"v-new","create":true,"fields":{"word":"w","sentence":"s","meaning":"m"}}""")
        assertNull("显式新建应当被放行", runCatching { AiLocalData.proposed(snapshot, create) }.exceptionOrNull())
    }
}
