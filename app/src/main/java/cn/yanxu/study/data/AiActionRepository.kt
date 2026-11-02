package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.ExamBasket
import cn.yanxu.study.engine.OwnedBooks
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.WrongTags
import cn.yanxu.study.engine.courseActiveOn
import cn.yanxu.study.engine.examBaskets
import cn.yanxu.study.engine.synthesizedWrongMeta
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

/** 计时只能在有前台服务的环境里操作；仓库层拿不到时如实说明，不假装已经暂停。 */
interface AiTimerBridge {
    fun currentTaskId(): String?
    suspend fun start(taskId: String): String
    suspend fun pause(): String
}

/** 提醒设置的真实入口在 DataStore/Worker；仓库层通过这个桥接调用，不直接装作写成功。 */
interface AiSettingsBridge {
    fun reminderHour(): Int
    fun remindersEnabled(): Boolean
    fun scheduleReminders(): Boolean
    fun rolloverNotify(): Boolean
    suspend fun update(hour: Int?, reminders: Boolean?, schedule: Boolean?, rollover: Boolean?): String
}

private const val MAX_RECORD_BYTES = 96 * 1024
private const val MAX_PART_BYTES = 40 * 1024
private const val MAX_DETAIL_CHARS = 4000
private const val INDEX_LIMIT = 200
private val EXTERNAL_TOOLS = setOf("timer.start", "timer.pause")
private val NON_UNDOABLE = setOf("task.defer", "timer.start", "timer.pause", "backup.prepare", "undo.last")

/**
 * F10 执行层。所有写入都走现有领域入口（排程、移动、延期、成绩更正、错题归档、书签、课表），
 * 不另建一套 AI 专用状态机，也不直接写库绕开 UI 已有的校验。
 *
 * A02：调用身份由本地按“会话+消息+序号+模型短ID”命名空间化，在同一个事务里领取执行权、
 * 写业务、写结果；外部效果（计时）先落执行中状态，再调用真实服务并读回。
 * A05：每次操作单独一行，索引用短字段；查询结果与修订快照不挤进同一行。
 */
suspend fun Repository.runAiAction(
    call: AiActionCall,
    sessionId: String,
    messageId: String,
    index: Int = 0,
    auth: AiAuth = AiAuth.WRITE,
    confirmed: Boolean = false,
    timer: AiTimerBridge? = null,
    settings: AiSettingsBridge? = null,
    round: Int = 0
): AiActionRecord {
    val requestId = scopedRequestId(call, sessionId, messageId, index)
    val rejection = AiProtocol.validate(call) ?: authorize(call, auth, sessionId)
    if (rejection != null) {
        return saveAiRecord(AiActionRecord(
            id = UUID.randomUUID().toString(), requestId = requestId, tool = call.tool,
            request = call.raw, status = AiActionRecord.FAILED,
            summary = "没有执行：${rejection.reason}", detail = rejection.reason,
            reason = rejection.kind, sessionId = sessionId, messageId = messageId, round = round
        ))
    }
    val spec = AiProtocol.spec(call.tool)!!
    if (call.tool in EXTERNAL_TOOLS) {
        return runExternal(call, requestId, sessionId, messageId, round, timer)
    }
    return try {
        db.withTransaction {
        // 先做一次写操作取得 SQLite 写锁，再检查同一请求；否则并发调用会在读阶段全部看到“没有记录”。
        dao.deleteVersion("ai-claim:$requestId")
        val existing = snapshot().aiActionByRequest(requestId)
        if (existing != null && existing.status != AiActionRecord.FAILED && existing.status != AiActionRecord.CANCELLED) {
            return@withTransaction existing.copy(summary = existing.summary + "（同一请求已处理过，没有重复执行）")
        }
        val draft = AiActionRecord(
            id = UUID.randomUUID().toString(), requestId = requestId, tool = call.tool,
            request = call.raw, status = AiActionRecord.PENDING,
            sessionId = sessionId, messageId = messageId, round = round
        )
        if (spec.confirm && (!confirmed || call.tool in setOf("data.update", "data.delete"))) {
            val preview = previewOf(call)
            if (preview.failed) {
                return@withTransaction saveAiRecord(draft.copy(
                    status = AiActionRecord.FAILED, summary = preview.summary, detail = preview.detail
                ))
            }
            val previewSaved = saveAiRecord(draft.copy(
                status = AiActionRecord.PREVIEW, summary = preview.summary, detail = preview.detail,
                before = preview.before, entityIds = preview.entityIds,
                previewFingerprint = fingerprintOf(call), undoable = false
            ))
            rememberGrant(previewSaved.id, auth, sessionId)
            return@withTransaction previewSaved
        }
        // A02：先写一条“执行中”记录，让并发的同请求在第二个事务里就能看到并直接返回；
        // 崩溃时留下可查询的执行中状态，不会被误当成成功或可重试的新请求。
        val before = beforeOf(call, settings)
        if (call.tool !in NON_UNDOABLE && !AiUndoBasis.fits(before, before)) {
            return@withTransaction saveAiRecord(draft.copy(
                status = AiActionRecord.FAILED,
                summary = "没有执行：撤回依据太大，无法安全保存，这次没有改动任何数据",
                detail = "确认前检查到完整撤回依据超过本机可保存上限，已停止。学习记录保持原样。",
                undoable = false
            ))
        }
        writeAiRecord(draft.copy(status = AiActionRecord.RUNNING, summary = "正在执行"))
        val outcome = try {
            dispatch(call, timer, settings)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            AiActionOutcome(false, "没有执行成功：${e.message ?: "未知原因"}", e.message.orEmpty())
        }
        if (!outcome.ok) {
            return@withTransaction saveAiRecord(draft.copy(
                status = AiActionRecord.FAILED, summary = outcome.summary, detail = outcome.detail, undoable = false
            ))
        }
        val after = afterOf(call, outcome.entityIds)
        val wantsUndo = outcome.undoable && call.tool !in NON_UNDOABLE
        if (wantsUndo && !AiUndoBasis.fits(before, after)) {
            throw BasisTooLarge("撤回依据太大，无法安全保存，这次没有改动任何数据")
        }
        val detail = if (wantsUndo && basisDisplayTruncated(before, after))
            outcome.detail + "\n展示内容会截断；完整撤回依据已另行保存，可以撤回。" else outcome.detail
        val saved = saveAiRecord(draft.copy(
            status = AiActionRecord.DONE,
            summary = outcome.summary, detail = detail, before = before, after = after,
            entityIds = outcome.entityIds,
            confirmedAt = if (confirmed) System.currentTimeMillis() else 0,
            undoable = wantsUndo
        ))
        if (wantsUndo) persistUndoBasis(saved.id, before, after)
        rememberGrant(saved.id, auth, sessionId)
        saved
        }
    } catch (e: BasisTooLarge) {
        saveAiRecord(AiActionRecord(
            id = UUID.randomUUID().toString(), requestId = requestId, tool = call.tool,
            request = call.raw, status = AiActionRecord.FAILED,
            summary = "没有执行：${e.message}", detail = e.message ?: "",
            reason = "basis", sessionId = sessionId, messageId = messageId, round = round, undoable = false
        ))
    }
}

/** 用户点“确认执行”：差异必须仍是用户看过的那一版；数据变了就刷新预览，不按旧差异写库。 */
suspend fun Repository.confirmAiAction(
    id: String,
    timer: AiTimerBridge? = null,
    settings: AiSettingsBridge? = null
): AiActionRecord {
    // 确认、领域写入和撤回依据放在同一个事务里。依据放不下就整笔回滚，再另写失败说明。
    return try {
        db.withTransaction { confirmAiActionChecked(id, timer, settings) }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        val tool = snapshot().aiAction(id)?.tool
        if (e is BasisTooLarge || tool in setOf("data.update", "data.delete")) {
            db.withTransaction {
                val record = snapshot().aiAction(id) ?: return@withTransaction failedRecord(id, e.message ?: "找不到操作记录")
                if (record.status != AiActionRecord.PREVIEW && record.status != AiActionRecord.STALE) record
                else saveAiRecord(record.copy(
                    status = AiActionRecord.FAILED,
                    summary = "没有执行：${e.message ?: "数据校验失败"}",
                    detail = e.message.orEmpty(),
                    undoable = false
                ))
            }
        } else throw e
    }
}

private suspend fun Repository.confirmAiActionChecked(
    id: String,
    timer: AiTimerBridge?,
    settings: AiSettingsBridge?
): AiActionRecord {
    val record = snapshot().aiAction(id) ?: return failedRecord(id, "找不到这条待确认操作")
    if (record.status != AiActionRecord.PREVIEW) return record.copy(summary = "这条操作不需要再次确认")
    val call = callOf(record) ?: return failedRecord(id, "这条操作的原始请求已损坏，没有执行")
    val grant = snapshot().record<AiWriteGrant>("ai-write-grant:${record.id}")
    if (grant != null) {
        val blocked = grantRejection(call, grant)
        if (blocked != null) return saveAiRecord(record.copy(
            status = AiActionRecord.FAILED, summary = "没有执行：${blocked.reason}", detail = blocked.reason,
            reason = blocked.kind, undoable = false
        ))
    }
    val rejection = AiProtocol.validate(call)
    if (rejection != null) return saveAiRecord(record.copy(status = AiActionRecord.FAILED, summary = "没有执行：${rejection.reason}"))
    if (call.tool in EXTERNAL_TOOLS) return failedRecord(id, "这个操作不需要预览确认")
    val current = fingerprintOf(call)
    if (record.previewFingerprint.isNotBlank() && current != record.previewFingerprint) {
        // A03：期间有人改过数据。重新生成差异并回到待确认，不执行用户没看过的范围。
        val refreshed = previewOf(call)
        if (refreshed.failed) {
            return saveAiRecord(record.copy(status = AiActionRecord.FAILED, summary = refreshed.summary, detail = refreshed.detail))
        }
        return saveAiRecord(record.copy(
            status = AiActionRecord.PREVIEW,
            summary = "数据在你确认前变了，这次没有执行；已按最新数据更新差异，请重新确认",
            detail = refreshed.detail.ifBlank { refreshed.summary },
            before = refreshed.before, entityIds = refreshed.entityIds,
            previewFingerprint = current
        ))
    }
    val before = beforeOf(call, settings)
    if (call.tool !in NON_UNDOABLE && !AiUndoBasis.fits(before, before)) {
        return saveAiRecord(record.copy(
            status = AiActionRecord.FAILED,
            summary = "没有执行：撤回依据太大，无法安全保存，这次没有改动任何数据",
            detail = "确认前检查到完整撤回依据超过本机可保存上限，已停止。学习记录保持原样。",
            undoable = false
        ))
    }
    val outcome = try {
        dispatch(call, timer, settings)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        if (call.tool in setOf("data.update", "data.delete")) throw e
        AiActionOutcome(false, "没有执行成功：${e.message ?: "未知原因"}", e.message.orEmpty())
    }
    if (!outcome.ok) {
        return saveAiRecord(record.copy(
            status = AiActionRecord.FAILED, summary = outcome.summary, detail = outcome.detail, undoable = false
        ))
    }
    val after = afterOf(call, outcome.entityIds)
    val wantsUndo = outcome.undoable && call.tool !in NON_UNDOABLE
    if (wantsUndo && !AiUndoBasis.fits(before, after)) {
        throw BasisTooLarge("撤回依据太大，无法安全保存，这次没有改动任何数据")
    }
    val detail = if (wantsUndo && basisDisplayTruncated(before, after))
        outcome.detail + "\n展示内容会截断；完整撤回依据已另行保存，可以撤回。" else outcome.detail
    val saved = saveAiRecord(record.copy(
        status = AiActionRecord.DONE,
        summary = outcome.summary, detail = detail, before = before, after = after,
        entityIds = outcome.entityIds.ifEmpty { record.entityIds },
        confirmedAt = System.currentTimeMillis(),
        undoable = wantsUndo
    ))
    if (wantsUndo) persistUndoBasis(saved.id, before, after)
    return saved
}

/**
 * 2026-11-02（A29）：取消必须在**同一个事务**里读改写。
 * 旧写法在事务外读 PREVIEW、在事务外写 CANCELLED：确认事务若在中间提交 DONE，
 * 取消会用旧快照把 DONE 覆盖成"已取消"，数据已改却显示没有修改，撤回入口也一起消失。
 * Room 单写事务串行 ⇒ 取消与确认互斥，先到者生效。
 */
suspend fun Repository.cancelAiAction(id: String): AiActionRecord = db.withTransaction {
    val record = snapshot().aiAction(id) ?: return@withTransaction failedRecord(id, "找不到这条待确认操作")
    // 已经执行完（DONE）或已撤销的操作不能被改写成已取消：原样返回。
    val cancelled = AiActionTerminal.cancelIfPending(record) ?: return@withTransaction record
    saveAiRecord(cancelled)
}

/** 模型给的短 ID 只在“会话+消息+序号”内有效，不会和别的会话撞车。 */
private fun scopedRequestId(call: AiActionCall, sessionId: String, messageId: String, index: Int): String {
    val raw = listOf(sessionId, messageId, index.toString(), call.requestId.ifBlank { call.tool }).joinToString("|")
    return "ai:" + sha(raw).take(24)
}

private fun sha(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

/** Read-only requests cannot change business data, including undoing earlier edits. */
private suspend fun Repository.authorize(call: AiActionCall, auth: AiAuth, sessionId: String): AiActionRejection? {
    if (auth.readOnly) {
        val spec = AiProtocol.spec(call.tool) ?: return null
        if (spec.action == "query") return null
        if (call.tool == "backup.prepare" && !auth.hasMaterials) return null
        return AiActionRejection(
            call.tool,
            "这一轮你只要求分析/总结，没有执行修改（${auth.reason.ifBlank { "只读模式" }}）",
            AiActionRejection.NOT_AUTHORIZED
        )
    }
    if (!AiAuthPolicy.permitsMaterialWrite(call, auth)) {
        return AiActionRejection(call.tool, "本轮材料不能扩大操作范围；请明确说明要修改的领域和动作", AiActionRejection.NOT_AUTHORIZED)
    }
    // 2026-11-02（A31）：领域关卡。用户点名了领域时，模型不能顺带改别的领域。
    // 之前普通文字轮（没有材料）完全没有这道关卡：用户只要求改生词释义时，
    // 合法格式的 reminders.update 能真的写进提醒设置。
    if (!AiAuthPolicy.permitsDomainWrite(call, auth)) {
        return AiActionRejection(
            call.tool,
            AiAuthPolicy.domainWriteRejection(call, auth),
            AiActionRejection.NOT_AUTHORIZED
        )
    }
    // RAI01：局部保护在执行边界生效，不依赖模型自觉遵守“不要动第一条”。
    val protected = scopeRejection(call, resolveAiScope(auth.scope, sessionId))
    if (protected != null) return protected
    return grantRejection(call, resolveWriteGrant(auth, sessionId))
}

/**
 * 局部保护的执行边界检查：
 * 打到受保护对象、写受保护字段、或超出“只改点名字段”的范围，都不执行。
 */
private suspend fun Repository.scopeRejection(call: AiActionCall, scope: AiResolvedScope): AiActionRejection? {
    if (scope.unresolved.isNotBlank()) {
        return AiActionRejection(call.tool, scope.unresolved, AiActionRejection.SCOPE_PROTECTED)
    }
    val spec = AiProtocol.spec(call.tool) ?: return null
    if (spec.action == "query") return null
    if (call.tool == "backup.prepare") return null
    if (scope.protectedIds.isEmpty() && scope.protectedFieldKeys.isEmpty() && !scope.onlyRequestedFields) return null
    val targets = targetIdsOf(call)
    if (targets.any { it in scope.protectedIds }) {
        return AiActionRejection(
            call.tool,
            "这一轮不执行修改：您明确要求这条不要动",
            AiActionRejection.SCOPE_PROTECTED
        )
    }
    // 没有目标标识的工具是新建，不会改到既有记录，字段保护不适用。
    if (AiProtocol.targetKeyOf(call.tool) == null) return null
    val written = AiProtocol.writtenFieldKeysOf(call)
    val unchanged = unchangedFields(call)
    val blocked = written.firstOrNull { it in scope.protectedFieldKeys && it !in unchanged }
    if (blocked != null) {
        val label = AiFieldLabels.labelsOf(blocked).firstOrNull() ?: blocked
        return AiActionRejection(
            call.tool,
            "这一轮不执行修改：您明确要求「$label」保持不变",
            AiActionRejection.SCOPE_PROTECTED
        )
    }
    if (scope.onlyRequestedFields && scope.requestedFieldKeys.isNotEmpty()) {
        val extra = written - scope.requestedFieldKeys - unchanged
        if (extra.isNotEmpty()) {
            return AiActionRejection(
                call.tool,
                "这一轮只允许修改您点名的字段，请重新给出只含这些字段的操作；本次没有写入",
                AiActionRejection.SCOPE_PROTECTED
            )
        }
    }
    return null
}

/**
 * 提议值和当前值相同的字段＝没有真的改动，不算越界。
 * “保持不变”“不要动”说的是内容不许变，不是连原样重写一次都不许。
 */
private suspend fun Repository.unchangedFields(call: AiActionCall): Set<String> {
    val s = snapshot()
    return when (call.tool) {
        "data.update" -> {
            val type = call.args.str("type") ?: return emptySet()
            val id = call.args.str("id") ?: "current"
            val current = runCatching { AiLocalData.rows(s, type)[id] }.getOrNull() ?: return emptySet()
            val patch = call.args.get("fields")?.takeIf { it.isJsonObject }?.asJsonObject ?: return emptySet()
            patch.keySet().filter { key -> current.get(key) != null && current.get(key) == patch.get(key) }.toSet()
        }
        "notes.update" -> {
            val id = call.args.str("id") ?: return emptySet()
            val card = s.conceptCards().firstOrNull { it.id == id } ?: return emptySet()
            call.args.keySet().filter { key ->
                val old = when (key) {
                    "title" -> card.title
                    "explanation" -> card.explanation
                    "example" -> card.example
                    "confusion" -> card.confusion
                    else -> null
                }
                old != null && call.args.get(key)?.takeIf { it.isJsonPrimitive }?.asString == old
            }.toSet()
        }
        else -> emptySet()
    }
}

/** 这次操作打到哪些真实对象。undo.last 指向被撤回的那条操作记录。 */
private suspend fun Repository.targetIdsOf(call: AiActionCall): List<String> {
    val key = AiProtocol.targetKeyOf(call.tool) ?: return emptyList()
    if (call.tool == "undo.last") {
        val id = call.args.str("id") ?: return emptyList()
        return snapshot().aiAction(id)?.entityIds.orEmpty()
    }
    return listOfNotNull(call.args.str(key))
}

private fun failedRecord(id: String, reason: String) = AiActionRecord(
    id = id, requestId = "", tool = "", request = "", status = AiActionRecord.FAILED,
    summary = "没有执行：$reason", detail = reason
)

private fun callOf(record: AiActionRecord): AiActionCall? = runCatching {
    val o = JsonParser.parseString(record.request).asJsonObject
    val args = o.get("args")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
    AiActionCall(record.tool, record.requestId, args, record.request)
}.getOrNull()

/** 记录按字节截断 before/after；被截断时明确标记为不可安全撤回。 */
private fun bound(record: AiActionRecord): AiActionRecord {
    fun cut(text: String, limit: Int = MAX_PART_BYTES): Pair<String, Boolean> =
        if (text.toByteArray(Charsets.UTF_8).size <= limit) text to false
        else text.take(limit / 3) to true
    val (before, cutBefore) = cut(record.before)
    val (after, cutAfter) = cut(record.after)
    var out = record.copy(
        before = before, after = after,
        detail = record.detail.take(MAX_DETAIL_CHARS),
        truncated = record.truncated || cutBefore || cutAfter
    )
    if (Gson().toJson(out).toByteArray(Charsets.UTF_8).size > MAX_RECORD_BYTES) {
        out = out.copy(detail = out.detail.take(800), truncated = true)
    }
    return out
}

/** 写记录 + 索引 + 请求映射。调用方负责事务；单独调用时用 saveAiRecord。 */
private suspend fun Repository.writeAiRecord(record: AiActionRecord): AiActionRecord {
    val bounded = bound(record)
    putRecord("ai-action:${bounded.id}", bounded)
    if (bounded.requestId.isNotBlank()) putRecord("ai-action-req:${bounded.requestId}", bounded.id)
    val index = snapshot().aiActionIndex().filterNot { it.id == bounded.id }.toMutableList()
    index += AiActionIndexEntry(bounded.id, bounded.requestId, bounded.tool, bounded.status, bounded.createdAt, bounded.summary.take(80))
    putRecord("ai-action-index", index.sortedByDescending { it.at }.take(INDEX_LIMIT))
    return bounded
}

suspend fun Repository.saveAiRecord(record: AiActionRecord): AiActionRecord = db.withTransaction { writeAiRecord(record) }

/** 2.0.6 的单行日志按记录拆开；旧行删除前先写完全部记录与索引，可重复执行。 */
suspend fun Repository.migrateAiActionLog() = db.withTransaction {
    val legacy = snapshot().aiLegacyActions()
    if (legacy.isEmpty()) return@withTransaction
    val index = mutableListOf<AiActionIndexEntry>()
    legacy.sortedBy { it.createdAt }.forEach { old ->
        val record = old.copy(
            undoable = old.undoable && old.undoneAt == 0L && old.status == AiActionRecord.DONE,
            id = old.id.ifBlank { UUID.randomUUID().toString() }
        )
        putRecord("ai-action:${record.id}", bound(record))
        if (record.requestId.isNotBlank()) putRecord("ai-action-req:${record.requestId}", record.id)
        index += AiActionIndexEntry(record.id, record.requestId, record.tool, record.status, record.createdAt, record.summary.take(80))
    }
    putRecord("ai-action-index", index.sortedByDescending { it.at }.take(INDEX_LIMIT))
    dao.deleteVersion("ai-actions")
}

private data class Preview(
    val summary: String,
    val detail: String = "",
    val before: String = "",
    val entityIds: List<String> = emptyList(),
    val failed: Boolean = false
)

/** 确认前的只读差异。 */
private suspend fun Repository.previewOf(call: AiActionCall): Preview {
    return when (call.tool) {
        "data.update", "data.delete" -> {
            runCatching {
                val s = snapshot()
                val type = call.args.str("type")!!
                val id = call.args.str("id") ?: "current"
                val before = AiLocalData.rows(s, type)[id]?.toString() ?: "null"
                val after = AiLocalData.proposed(s, call)?.toString() ?: "null"
                val keys = call.args.get("fields")?.takeIf { it.isJsonObject }?.asJsonObject?.keySet()
                    ?: AiLocalData.types.getValue(type).fields.keys
                fun visible(raw: String): String {
                    val value = JsonParser.parseString(raw)
                    if (value.isJsonNull) return "无"
                    return JsonObject().apply { value.asJsonObject.entrySet().filter { it.key in keys }.forEach { add(it.key, it.value) } }.toString()
                }
                val detail = "目标 $id\n修改前：${visible(before)}\n修改后：${visible(after)}" +
                    if (type == "availability") "\n窗口变化会按现有规则重排未来任务；本次不支持整份排程撤回。" else "\n可从操作记录撤回，后续手动修改不会被旧值覆盖。"
                require(detail.length <= MAX_DETAIL_CHARS) { "差异过长，请拆成较小修改，确保确认前能看全" }
                Preview("将${if (call.tool == "data.delete") "删除" else "修改"}${AiLocalData.types.getValue(type).label}，确认后才写入",
                    detail,
                    before, listOf(id))
            }.getOrElse { Preview("没有执行：${it.message}", failed = true) }
        }
        "task.replan" -> {
            val from = runCatching { LocalDate.parse(call.args.str("from")) }.getOrNull()
            val to = call.args.str("to")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            when {
                from == null -> Preview("没有执行：日期格式应为 YYYY-MM-DD", failed = true)
                to != null && to.isBefore(from) -> Preview("没有执行：结束日早于开始日", failed = true)
                else -> {
                    val text = previewShift(from)
                    Preview("这次重排会改动 ${from}${if (to != null) "–$to" else " 起"} 的未开始任务；下面是写入前的投影，确认后才提交整批。", text.take(4000))
                }
            }
        }
        "notes.delete" -> {
            val card = snapshot().conceptCards().firstOrNull { it.id == call.args.str("id") }
            if (card == null) Preview("没有执行：找不到这张概念卡", failed = true)
            else Preview("将删除概念卡「${card.title}」，可在这条记录里恢复。", card.explanation.take(200), Gson().toJson(card), listOf(card.id))
        }
        "tasks.remove" -> {
            val s = snapshot()
            val task = s.tasks.firstOrNull { it.id == call.args.str("taskId") }
            when {
                task == null -> Preview("没有执行：找不到这项任务", failed = true)
                s.hasWork(task) || task.finished() -> Preview("没有执行：这项任务已有学习记录，请用延期保留历史", failed = true)
                else -> Preview("将移除未开始的「${task.title}」（${task.date}），可在操作记录里恢复。", "", "", listOf(task.id))
            }
        }
        "timetable.remove" -> {
            val course = snapshot().courses.firstOrNull { it.id == call.args.str("id") }
            if (course == null) Preview("没有执行：找不到这节课程", failed = true)
            else Preview("将删除课程「${course.name}」（周${course.dayOfWeek}），可在操作记录里恢复。", "", Gson().toJson(course), listOf(course.id))
        }
        else -> Preview("这个操作需要确认")
    }
}

/** A03：预览指纹 = 目标对象集合 + 当前值的哈希。 */
private suspend fun Repository.fingerprintOf(call: AiActionCall): String {
    val s = snapshot()
    val g = Gson()
    val raw = when (call.tool) {
        "data.update", "data.delete" -> aiLocalValue(call)
        "task.replan" -> {
            val from = call.args.str("from").orEmpty()
            val to = call.args.str("to") ?: "9999-12-31"
            s.tasks.filter { it.date in from..to }.sortedBy { it.id }
                .joinToString("\n") { "${it.id}|${it.date}|${it.kind}|${it.minutes}|${it.status}" }
        }
        "notes.delete" -> s.conceptCards().firstOrNull { it.id == call.args.str("id") }?.let { g.toJson(it) }.orEmpty()
        "tasks.remove" -> s.tasks.firstOrNull { it.id == call.args.str("taskId") }?.let { g.toJson(it) }.orEmpty()
        "timetable.remove" -> s.courses.firstOrNull { it.id == call.args.str("id") }?.let { g.toJson(it) }.orEmpty()
        else -> call.raw
    }
    return sha(raw).take(16)
}

private data class WrongUndo(val meta: WrongMeta, val resolved: Boolean, val nodeId: String = "")
private data class PrefsUndo(val dailyMinutes: Int, val breakSettings: BreakSettings)
private data class MoveUndo(val task: LearningTask, val assignment: TaskAssignment?)
private data class RemoveUndo(val task: LearningTask, val assignment: TaskAssignment?)
private data class TimeUndo(val taskId: String, val date: String, val sessions: List<LearningSession>)
private data class ReminderUndo(val hour: Int, val reminders: Boolean, val schedule: Boolean, val rollover: Boolean)
private data class BasketUndo(val baskets: List<ExamBasket>)
private data class PaperUndo(val taskId: String, val batches: List<PaperResultBatch>)
private data class ReplanUndo(
    val from: String, val to: String,
    val scopedTasks: List<LearningTask>, val scopedAssignments: List<TaskAssignment>
)
private data class ReplanAfterDto(
    val from: String? = null,
    val to: String? = null,
    val tasks: List<LearningTask>? = null,
    val assignments: List<TaskAssignment>? = null
)

private suspend fun Repository.beforeOf(call: AiActionCall, settings: AiSettingsBridge?): String {
    val s = snapshot()
    val g = Gson()
    return when (call.tool) {
        "data.update", "data.delete" -> aiLocalValue(call)
        "task.move", "tasks.update" -> s.tasks.firstOrNull { it.id == (call.args.str("taskId")) }
            ?.let { g.toJson(MoveUndo(it, s.assignments.firstOrNull { a -> a.taskId == it.id })) }.orEmpty()
        "task.replan" -> {
            val from = call.args.str("from").orEmpty()
            val to = call.args.str("to") ?: "9999-12-31"
            val scoped = s.tasks.filter { it.date in from..to }
            g.toJson(ReplanUndo(
                from, to, scoped, s.assignments.filter { a -> scoped.any { it.id == a.taskId } }
            ))
        }
        "tasks.create" -> "new"
        "tasknotes.update" -> s.tasks.firstOrNull { it.id == call.args.str("taskId") }?.let { g.toJson(it) }.orEmpty()
        "tasks.remove" -> s.tasks.firstOrNull { it.id == call.args.str("taskId") }
            ?.let { g.toJson(RemoveUndo(it, s.assignments.firstOrNull { a -> a.taskId == it.id })) }.orEmpty()
        "notes.update", "notes.delete" -> s.conceptCards().firstOrNull { it.id == call.args.str("id") }?.let { g.toJson(it) }.orEmpty()
        "notes.create" -> "new"
        "bookmark.update" -> g.toJson(s.progress(call.args.str("nodeId").orEmpty()))
        "wrong.update", "wrong.archive", "wrong.restore" -> wrongUndoJson(s, call.args.str("id").orEmpty(), g)
        "review.basket" -> g.toJson(BasketUndo(s.examBaskets()))
        "paperresult.record" -> g.toJson(PaperUndo(call.args.str("taskId").orEmpty(), s.paperBatches(call.args.str("taskId").orEmpty())))
        "score.correct" -> {
            val attemptId = s.record<CompletionUndo>("completion-undo:${call.args.str("taskId")}")?.attemptId
            s.attempts.firstOrNull { it.id == attemptId }?.let { g.toJson(it) }.orEmpty()
        }
        "time.correct" -> g.toJson(TimeUndo(call.args.str("taskId").orEmpty(), call.args.str("date").orEmpty(),
            s.sessions.filter { it.taskId == call.args.str("taskId") && it.date == call.args.str("date") }))
        "prefs.update" -> g.toJson(PrefsUndo(s.profile.dailyMinutes, s.breakSettings()))
        "reminders.update" -> g.toJson(ReminderUndo(
            settings?.reminderHour() ?: s.record<Int>("ai-reminder-hour") ?: 19,
            settings?.remindersEnabled() ?: s.record<Boolean>("ai-reminder-enabled") ?: false,
            settings?.scheduleReminders() ?: s.record<Boolean>("ai-reminder-schedule") ?: false,
            settings?.rolloverNotify() ?: s.record<Boolean>("ai-reminder-rollover") ?: false
        ))
        "timetable.update", "timetable.remove" -> s.courses.firstOrNull { it.id == call.args.str("id") }?.let { g.toJson(it) }.orEmpty()
        else -> ""
    }
}

private fun wrongUndoJson(s: StudySnapshot, id: String, g: Gson): String {
    val w = s.wrong.firstOrNull { it.id == id } ?: return ""
    return g.toJson(WrongUndo(s.wrongMeta(id) ?: s.synthesizedWrongMeta(w), w.resolved, w.nodeId))
}

private suspend fun Repository.afterOf(call: AiActionCall, entityIds: List<String>): String {
    val s = snapshot()
    val g = Gson()
    return when (call.tool) {
        "data.update", "data.delete" -> aiLocalValue(call)
        "task.move", "tasks.update", "tasknotes.update" ->
            s.tasks.firstOrNull { it.id == call.args.str("taskId") }?.let { g.toJson(it) }.orEmpty()
        "task.replan" -> {
            val from = call.args.str("from").orEmpty()
            val to = call.args.str("to") ?: "9999-12-31"
            val tasks = s.tasks.filter { it.date in from..to }
            g.toJson(ReplanAfterDto(from, to, tasks, s.assignments.filter { a -> tasks.any { it.id == a.taskId } }))
        }
        "tasks.create" -> s.tasks.firstOrNull { it.id == entityIds.firstOrNull() }?.let { g.toJson(it) }.orEmpty()
        "tasks.remove" -> "removed"
        "notes.create", "notes.update" -> s.conceptCards().firstOrNull { it.id == (entityIds.firstOrNull() ?: call.args.str("id")) }?.let { g.toJson(it) }.orEmpty()
        "notes.delete" -> "deleted"
        "bookmark.update" -> g.toJson(s.progress(call.args.str("nodeId").orEmpty()))
        "wrong.update", "wrong.archive", "wrong.restore" -> wrongUndoJson(s, call.args.str("id").orEmpty(), g)
        "review.basket" -> g.toJson(BasketUndo(s.examBaskets()))
        "paperresult.record" -> g.toJson(PaperUndo(call.args.str("taskId").orEmpty(), s.paperBatches(call.args.str("taskId").orEmpty())))
        "score.correct" -> {
            val attemptId = s.record<CompletionUndo>("completion-undo:${call.args.str("taskId")}")?.attemptId
            s.attempts.firstOrNull { it.id == attemptId }?.let { g.toJson(it) }.orEmpty()
        }
        "time.correct" -> g.toJson(TimeUndo(call.args.str("taskId").orEmpty(), call.args.str("date").orEmpty(),
            s.sessions.filter { it.taskId == call.args.str("taskId") && it.date == call.args.str("date") }))
        "prefs.update" -> g.toJson(PrefsUndo(s.profile.dailyMinutes, s.breakSettings()))
        "reminders.update" -> g.toJson(ReminderUndo(
            s.record<Int>("ai-reminder-hour") ?: 19,
            s.record<Boolean>("ai-reminder-enabled") ?: false,
            s.record<Boolean>("ai-reminder-schedule") ?: false,
            s.record<Boolean>("ai-reminder-rollover") ?: false
        ))
        "timetable.add", "timetable.update" -> s.courses.firstOrNull { it.id == entityIds.firstOrNull() }?.let { g.toJson(it) }.orEmpty()
        "timetable.remove" -> "removed"
        else -> ""
    }
}

private suspend fun Repository.dispatch(call: AiActionCall, timer: AiTimerBridge?, settings: AiSettingsBridge?): AiActionOutcome {
    val args = call.args
    return when (call.tool) {
        "data.query" -> queryAiLocal(call)
        "data.update", "data.delete" -> applyAiLocal(call)
        "tasks.query" -> queryTasks(args)
        "timetable.query" -> queryTimetable(args)
        "wrong.query" -> queryWrong(args)
        "notes.query" -> queryNotes(args)
        "tasknotes.query" -> queryTaskNotes(args)
        "books.query" -> queryBooks(args)
        "records.query" -> queryRecords(args)
        "prefs.query" -> queryPrefs()
        "reminders.query" -> queryReminders(settings)
        "backup.status" -> queryBackup()
        "notes.create" -> createNote(args)
        "notes.update" -> updateNote(args)
        "notes.delete" -> deleteNote(args)
        "tasknotes.update" -> updateTaskNote(args)
        "bookmark.update" -> updateBookmark(args)
        "wrong.update" -> updateWrong(args)
        "wrong.archive" -> archiveWrong(args, true)
        "wrong.restore" -> archiveWrong(args, false)
        "review.basket" -> updateBasket(args)
        "tasks.create" -> createTask(args)
        "tasks.update" -> updateTask(args)
        "tasks.remove" -> removeTask(args)
        "task.move" -> moveTaskByAi(args)
        "task.defer" -> deferByAi(args)
        "task.replan" -> replanByAi(args)
        "timetable.add" -> addCourse(args)
        "timetable.update" -> updateCourse(args)
        "timetable.remove" -> removeCourse(args)
        "score.correct" -> correctScore(args)
        "paperresult.record" -> recordPaperResult(args)
        "time.correct" -> correctTime(args)
        "prefs.update" -> updatePrefs(args)
        "reminders.update" -> updateReminders(args, settings)
        "backup.prepare" -> prepareBackup(args)
        "undo.last" -> undoLast(args, settings)
        else -> AiActionOutcome(false, "没有执行：未知操作")
    }
}

private fun clock(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

private fun StudySnapshot.taskLine(t: LearningTask): String {
    val a = assignments.firstOrNull { it.taskId == t.id }
    val whenText = a?.let { "${clock(it.startMinute)}–${clock(it.endMinute)}" } ?: "未排时段"
    return "${t.date} $whenText ${t.title}（${t.kind} · ${t.minutes}分钟 · ${t.status}）"
}

private suspend fun Repository.queryTasks(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val limit = args.int("limit") ?: AiProtocol.defaultLimitOf("tasks.query")
    var rows = s.tasks.asSequence()
    args.str("date")?.let { d -> rows = rows.filter { it.date == d } }
    args.str("from")?.let { f -> rows = rows.filter { it.date >= f } }
    args.str("to")?.let { t -> rows = rows.filter { it.date <= t } }
    args.str("nodeId")?.let { n -> rows = rows.filter { it.nodeId == n } }
    args.str("status")?.let { st ->
        rows = when (st) {
            "open", "未完成" -> rows.filter { !it.finished() && it.status != "已延期" }
            "done", "已完成" -> rows.filter { it.finished() }
            else -> rows.filter { it.status == st }
        }
    }
    val list = rows.sortedWith(compareBy({ it.date }, { s.assignments.firstOrNull { a -> a.taskId == it.id }?.startMinute ?: 0 }))
        .take(limit).toList()
    if (list.isEmpty()) return AiActionOutcome(true, "没有符合条件的任务")
    return AiActionOutcome(true, "查到 ${list.size} 项任务", list.joinToString("\n") { s.taskLine(it) }, list.map { it.id })
}

private suspend fun Repository.queryTimetable(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val from = runCatching { LocalDate.parse(args.str("from") ?: LocalDate.now().toString()) }.getOrDefault(LocalDate.now())
    val to = runCatching { LocalDate.parse(args.str("to") ?: from.plusDays(6).toString()) }.getOrDefault(from.plusDays(6))
    if (to.isBefore(from)) return AiActionOutcome(false, "日期范围反了：结束日早于开始日")
    val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.take(31).toList()
    val rows = mutableListOf<String>()
    days.forEach { day ->
        s.courses.filter { s.courseActiveOn(it, day) }.sortedBy { it.startMinute }.forEach { c ->
            val busy = s.tasks.any { t -> t.date == day.toString() && s.assignments.any { a -> a.taskId == t.id && a.startMinute < c.endMinute && a.endMinute > c.startMinute } }
            rows += "$day ${clock(c.startMinute)}–${clock(c.endMinute)} ${c.name}${if (busy) "（与学习任务重叠）" else ""}"
        }
    }
    val all = s.courses.sortedBy { it.dayOfWeek }
    val catalog = all.joinToString("\n") { "${it.name} / 周${it.dayOfWeek} ${clock(it.startMinute)}–${clock(it.endMinute)} / 第${it.firstWeek}–${it.lastWeek}周 / id=${it.id}" }
    if (rows.isEmpty()) return AiActionOutcome(true, "$from 至 $to 没有课表占用", if (catalog.isBlank()) "还没有录入课程" else "已录入课程：\n$catalog")
    return AiActionOutcome(true, "$from 至 $to 有 ${rows.size} 段课程", rows.take(40).joinToString("\n") + "\n\n已录入课程：\n" + catalog.take(2000))
}

private suspend fun Repository.queryWrong(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val limit = args.int("limit") ?: AiProtocol.defaultLimitOf("wrong.query")
    var rows = s.wrong.asSequence()
    args.str("nodeId")?.let { n -> rows = rows.filter { it.nodeId == n } }
    args.str("status")?.let { st ->
        rows = when (st) {
            "due", "待复习" -> rows.filter { !it.resolved && it.dueDate <= LocalDate.now().toString() }
            "open", "未会" -> rows.filter { !it.resolved }
            "archived", "已会" -> rows.filter { it.resolved }
            else -> rows
        }
    }
    args.str("dueBefore")?.let { d -> rows = rows.filter { it.dueDate <= d } }
    args.str("query")?.let { q ->
        rows = rows.filter { w ->
            val meta = s.wrongMeta(w.id)
            (meta?.statement ?: w.reason).contains(q, true) || (s.nodes.firstOrNull { it.id == w.nodeId }?.title ?: "").contains(q, true)
        }
    }
    val list = rows.sortedBy { it.dueDate }.take(limit).toList()
    if (list.isEmpty()) return AiActionOutcome(true, "没有符合条件的错题")
    val lines = list.map { w ->
        val meta = s.wrongMeta(w.id)
        val node = s.nodes.firstOrNull { it.id == w.nodeId }?.title ?: w.nodeId
        val types = meta?.errorTypes.orEmpty().joinToString("、").ifBlank { w.errorType }
        "${if (w.resolved) "已会" else "待复习"} · $node · $types · 难度${meta?.personalDifficulty ?: 0} · 复习日${w.dueDate} · ${(meta?.statement ?: w.reason).take(60)}"
    }
    return AiActionOutcome(true, "查到 ${list.size} 道错题", lines.joinToString("\n"), list.map { it.id })
}

private suspend fun Repository.queryNotes(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val limit = args.int("limit") ?: AiProtocol.defaultLimitOf("notes.query")
    val q = args.str("query").orEmpty()
    val list = s.conceptCards().filter { q.isBlank() || it.title.contains(q, true) || it.explanation.contains(q, true) }.take(limit)
    if (list.isEmpty()) return AiActionOutcome(true, "没有匹配的概念卡")
    return AiActionOutcome(true, "查到 ${list.size} 张概念卡",
        list.joinToString("\n") { "${it.title}${if (it.nodeId.isNotBlank()) "（${it.nodeId}）" else ""} · ${it.explanation.take(60)} · id=${it.id}" },
        list.map { it.id })
}

/** 任务笔记是任务行上的 note，不是概念卡；两者分开查询和修改。 */
private suspend fun Repository.queryTaskNotes(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val limit = args.int("limit") ?: AiProtocol.defaultLimitOf("tasknotes.query")
    val target = args.str("taskId")
    val rows = s.tasks.filter { target == null || it.id == target }.filter { it.note.isNotBlank() }.take(limit)
    if (rows.isEmpty()) return AiActionOutcome(true, "没有任务笔记")
    return AiActionOutcome(true, "查到 ${rows.size} 条任务笔记",
        rows.joinToString("\n") { "${it.date} ${it.title}：${it.note.take(120)}（taskId=${it.id}）" }, rows.map { it.id })
}

private suspend fun Repository.queryBooks(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val limit = args.int("limit") ?: AiProtocol.defaultLimitOf("books.query")
    val nodes = args.str("nodeId")?.let { id -> s.nodes.filter { it.id == id } }
        ?: s.nodes.filter { OwnedBooks.book(it.id).isNotBlank() }.sortedBy { it.order }
    if (nodes.isEmpty()) return AiActionOutcome(true, "没有已登记的书目")
    val lines = nodes.take(limit).map { n ->
        val p = s.progress(n.id)
        val sections = OwnedBooks.sections(n.id)?.size ?: 1
        "${n.title} · ${OwnedBooks.book(n.id)} · 第${p.sectionIndex + 1}/${sections}节 · 书签${p.locator.ifBlank { "未记录" }}"
    }
    return AiActionOutcome(true, "共 ${nodes.size} 个有书目的知识点", lines.joinToString("\n"), nodes.take(limit).map { it.id })
}

private suspend fun Repository.queryRecords(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val limit = args.int("limit") ?: AiProtocol.defaultLimitOf("records.query")
    val from = args.str("from") ?: ""
    val to = args.str("to") ?: "9999-12-31"
    val attempts = s.attempts.filter { it.date in from..to }.sortedByDescending { it.date }.take(limit)
    val sessions = s.sessions.filter { it.date in from..to && it.seconds > 0 }.sortedByDescending { it.date }.take(limit)
    if (attempts.isEmpty() && sessions.isEmpty()) return AiActionOutcome(true, "这段时间没有学习记录")
    val lines = attempts.map { a ->
        val t = s.tasks.firstOrNull { it.id == a.taskId }
        "${a.date} 作答 ${t?.title ?: a.taskId} · ${a.accuracy}% · 独立度${a.independence} · ${a.mode}"
    } + sessions.map { x ->
        val t = s.tasks.firstOrNull { it.id == x.taskId }
        "${x.date} 计时 ${t?.title ?: x.taskId} · ${x.seconds / 60}分钟"
    }
    return AiActionOutcome(true, "查到 ${lines.size} 条记录", lines.joinToString("\n"))
}

private suspend fun Repository.queryPrefs(): AiActionOutcome {
    val s = snapshot()
    val p = s.profile
    val b = s.breakSettings()
    val today = java.time.LocalDate.now()
    val capacity = cn.yanxu.study.engine.IntensiveSchedule.grossCapacityMinutes(s, today)
    val target = cn.yanxu.study.engine.IntensiveSchedule.targetMinutes(s, today)
    return AiActionOutcome(true, "当前偏好",
        "每天的安排按当天真实可排空档自动计算（课表、换课缓冲、挡期、正常作息先扣掉）；今天可排 $capacity 分钟，目标约 $target 分钟。\n" +
            "学期开始 ${p.semesterStart} · 政治起步 ${p.politicsStart}\n" +
            "休息提醒 ${if (b.enabled) "开" else "关"}（每 ${b.intervalMinutes} 分钟）· 复习间隔 ${p.reviewIntervals}")
}

private fun Repository.queryReminders(settings: AiSettingsBridge?): AiActionOutcome {
    val bridge = settings ?: return AiActionOutcome(false, "当前上下文读不到提醒设置，请到「我的」里查看")
    return AiActionOutcome(true, "提醒设置",
        "每日提醒 ${if (bridge.remindersEnabled()) "开" else "关"}（${bridge.reminderHour()} 点）· 课表感知提醒 ${if (bridge.scheduleReminders()) "开" else "关"} · 日结狠话 ${if (bridge.rolloverNotify()) "开" else "关"}")
}

private suspend fun Repository.queryBackup(): AiActionOutcome {
    val s = snapshot()
    val last = s.record<Long>("last-external-backup") ?: 0L
    val chats = s.chatSessions().size
    val cards = s.conceptCards().size
    val actions = s.aiActions().size
    val whenText = if (last == 0L) "还没有导出过备份" else "上次导出：" + java.time.Instant.ofEpochMilli(last)
        .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString().replace('T', ' ').take(16)
    return AiActionOutcome(true, "备份状态", "$whenText。会话 $chats 个、概念卡 $cards 张、助手操作记录 $actions 条都会随学习 ZIP 一起走。")
}

private suspend fun Repository.createNote(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val title = args.str("title")!!.trim()
    if (title.isBlank()) return AiActionOutcome(false, "标题不能为空")
    if (s.conceptCards().any { it.title == title }) return AiActionOutcome(false, "已经有同名概念卡；请直接改那一张")
    val nodeId = args.str("nodeId").orEmpty()
    if (nodeId.isNotBlank() && s.nodes.none { it.id == nodeId }) return AiActionOutcome(false, "关联的知识点不存在：$nodeId")
    val now = System.currentTimeMillis()
    val card = ConceptCard(UUID.randomUUID().toString(), title, args.str("explanation").orEmpty(), args.str("example").orEmpty(),
        args.str("confusion").orEmpty(), nodeId, now, now)
    putRecord("concept-card:${card.id}", card)
    appendOperation("ai-note-create", card.id, "AI 新建概念卡：$title")
    return AiActionOutcome(true, "已新建概念卡「$title」", "在概念卡列表里可以打开；可撤回。", listOf(card.id), undoable = true)
}

private suspend fun Repository.updateNote(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val id = args.str("id")!!
    val old = s.conceptCards().firstOrNull { it.id == id } ?: return AiActionOutcome(false, "找不到这张概念卡")
    val nodeId = args.str("nodeId") ?: old.nodeId
    if (nodeId.isNotBlank() && s.nodes.none { it.id == nodeId }) return AiActionOutcome(false, "关联的知识点不存在：$nodeId")
    val title = args.str("title")?.trim()?.takeIf { it.isNotBlank() } ?: old.title
    val updated = old.copy(
        title = title,
        explanation = args.str("explanation") ?: old.explanation,
        example = args.str("example") ?: old.example,
        confusion = args.str("confusion") ?: old.confusion,
        nodeId = nodeId,
        updatedAt = System.currentTimeMillis()
    )
    putRecord("concept-card:$id", updated)
    appendOperation("ai-note-update", id, "AI 修改概念卡：${old.title} → ${updated.title}")
    return AiActionOutcome(true, "已修改概念卡「${updated.title}」", "重开概念卡列表即可看到；可撤回。", listOf(id), undoable = true)
}

private suspend fun Repository.deleteNote(args: JsonObject): AiActionOutcome {
    val id = args.str("id")!!
    val card = snapshot().conceptCards().firstOrNull { it.id == id } ?: return AiActionOutcome(false, "找不到这张概念卡")
    dao.deleteVersion("concept-card:$id")
    appendOperation("ai-note-delete", id, "AI 删除概念卡：${card.title}")
    return AiActionOutcome(true, "已删除概念卡「${card.title}」", "原内容保存在操作记录里，可撤回恢复。", listOf(id), undoable = true)
}

/** 任务笔记直接写任务行；任务页有未保存草稿时拒绝，避免覆盖用户正在输入的内容。 */
private suspend fun Repository.updateTaskNote(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val taskId = args.str("taskId")!!
    val task = s.tasks.firstOrNull { it.id == taskId } ?: return AiActionOutcome(false, "任务已调整，请重新打开")
    val note = args.str("note")!!
    val draft = s.record<String>("task-note-draft:$taskId")
    if (draft != null && draft != task.note) {
        return AiActionOutcome(false, "任务页还有未保存的笔记草稿，已保留；请先在页面上保存或放弃再让助手改")
    }
    dao.putTasks(listOf(task.copy(note = note)))
    appendOperation("ai-task-note", taskId, "AI 修改任务笔记")
    return AiActionOutcome(true, "已更新「${task.title}」的笔记", "任务页与搜索结果读同一份；可撤回。", listOf(taskId), undoable = true)
}

private suspend fun Repository.updateBookmark(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val nodeId = args.str("nodeId")!!
    val node = s.nodes.firstOrNull { it.id == nodeId } ?: return AiActionOutcome(false, "知识点不存在：$nodeId")
    val total = OwnedBooks.sectionCount(nodeId)
    val old = s.progress(nodeId)
    val section = args.int("sectionIndex") ?: old.sectionIndex
    if (section !in 0 until total) return AiActionOutcome(false, "这本书只有 $total 节，第 ${section + 1} 节不存在")
    val locator = args.str("locator") ?: old.locator
    if (locator.isBlank()) return AiActionOutcome(false, "请给出实际读到的位置；不编造页码")
    val next = args.str("nextExercise") ?: old.nextExercise
    val nextError = nextExerciseError(next)
    if (nextError != null) return AiActionOutcome(false, nextError)
    val updated = old.copy(
        nodeId = nodeId, sectionIndex = section, locatorSection = section, locator = locator,
        nextExercise = next, passage = args.str("passage") ?: old.passage,
        vocabulary = args.str("vocabulary") ?: old.vocabulary,
        book = old.book.ifBlank { OwnedBooks.book(nodeId) }, edition = old.edition.ifBlank { OwnedBooks.EDITION }
    )
    putRecord("book-progress:$nodeId", updated)
    if (node.subjectId == "english") putRecord("book-cursor:english", updated)
    appendOperation("ai-bookmark", nodeId, "AI 更正书签到第${section + 1}节 · $locator")
    return AiActionOutcome(true, "已更正「${node.title}」的书签：第${section + 1}节 · $locator", "任务页与资料页读同一份书签；可撤回。", listOf(nodeId), undoable = true)
}

private suspend fun Repository.updateWrong(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val id = args.str("id")!!
    val wrong = s.wrong.firstOrNull { it.id == id } ?: return AiActionOutcome(false, "找不到这道错题")
    val old = s.wrongMeta(id) ?: s.synthesizedWrongMeta(wrong)
    val nodeId = args.str("nodeId") ?: old.nodeId
    if (s.nodes.none { it.id == nodeId }) return AiActionOutcome(false, "知识点不存在：$nodeId")
    val types = args.stringList("errorTypes") ?: old.errorTypes
    val invalid = types.filter { it !in WrongTags.errorTypes }
    if (invalid.isNotEmpty()) return AiActionOutcome(false, "错误类型不在允许范围内：${invalid.joinToString("、")}")
    val base = args.int("baseDifficulty") ?: old.baseDifficulty
    val personal = args.int("personalDifficulty") ?: old.personalDifficulty
    val method = args.str("method") ?: old.method
    confirmWrongClassification(id, nodeId, types, base, personal, method)
    val reason = args.str("reason").orEmpty()
    appendOperation("ai-wrong-update", id, "AI 更正错题${if (reason.isBlank()) "" else "：$reason"}")
    return AiActionOutcome(true,
        "已更正这道错题：知识点→${s.nodes.first { it.id == nodeId }.title}，错误类型→${types.joinToString("、").ifBlank { "未填" }}，个人难度→${if (personal == 0) "未标" else personal.toString()}",
        "错题筛选、随机池与复习读同一份记录；原题和作答历史没有被改写。可撤回。", listOf(id), undoable = true)
}

private suspend fun Repository.archiveWrong(args: JsonObject, archived: Boolean): AiActionOutcome {
    val id = args.str("id")!!
    val wrong = snapshot().wrong.firstOrNull { it.id == id } ?: return AiActionOutcome(false, "找不到这道错题")
    val reason = args.str("reason").orEmpty().ifBlank { if (archived) "用户通过助手标记已会" else "用户通过助手移回待复习" }
    val decision = setWrongArchived(id, archived, reason)
    appendOperation(if (archived) "ai-wrong-archive" else "ai-wrong-restore", id, reason)
    return AiActionOutcome(true, decision.reason, "历史作答仍在；可撤回。", listOf(wrong.id), undoable = true)
}

private suspend fun Repository.updateBasket(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val wrongId = args.str("wrongId")!!
    val wrong = s.wrong.firstOrNull { it.id == wrongId } ?: return AiActionOutcome(false, "找不到这道错题")
    val add = args.bool("add") ?: true
    val target = s.examBaskets().maxByOrNull { it.createdAt }
        ?: ExamBasket(examBasketId(), "助手整理的复习篮子", wrongIds = emptyList())
    val ids = if (add) (target.wrongIds + wrongId).distinct() else target.wrongIds - wrongId
    if (ids.isEmpty()) deleteExamBasket(target.id) else saveExamBasket(target.copy(wrongIds = ids))
    appendOperation("ai-basket", target.id, if (add) "AI 把错题加入复习篮子" else "AI 从复习篮子移除错题")
    return AiActionOutcome(true,
        if (add) "已把这道错题加入「${target.name}」，共 ${ids.size} 题" else "已从「${target.name}」移除，剩 ${ids.size} 题",
        "篮子只引用已有错题，不改掌握度；可撤回。", listOf(target.id, wrong.id), undoable = true)
}

private suspend fun Repository.createTask(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val nodeId = args.str("nodeId")!!
    val node = s.nodes.firstOrNull { it.id == nodeId } ?: return AiActionOutcome(false, "知识点不存在：$nodeId")
    val date = runCatching { LocalDate.parse(args.str("date")) }.getOrNull()
        ?: return AiActionOutcome(false, "日期格式应为 YYYY-MM-DD")
    if (date.isBefore(LocalDate.now())) return AiActionOutcome(false, "不能给已经过去的日期新建任务")
    val minutes = args.int("minutes") ?: 25
    if (!TaskLimits.valid(minutes)) return AiActionOutcome(false, "时长应在 ${TaskLimits.MIN}–${TaskLimits.MAX} 分钟")
    val kind = (args.str("kind") ?: "理解").trim()
    val title = (args.str("title") ?: "${node.title} · $kind").trim()
    if (s.tasks.any { it.date == date.toString() && it.nodeId == nodeId && it.kind == kind }) {
        return AiActionOutcome(false, "这一天已经有同知识点的「$kind」任务")
    }
    val start = args.int("startMinute")
    val slot = (if (start != null) Planner.freeSlots(s, date).firstOrNull { start >= it.start && start + minutes <= it.end }
    else Planner.freeSlots(s, date).firstOrNull { it.duration >= minutes })
        ?: return AiActionOutcome(false, "$date 没有可用的空档")
    val at = start ?: slot.start
    val used = s.tasks.filter { it.date == date.toString() && it.status != "已延期" }.sumOf { it.minutes }
    val budget = Planner.suggestedMinutes(s, date)
    if (used + minutes > budget) return AiActionOutcome(false, "$date 已排 ${used} 分钟，再加 $minutes 会超过当天额度 $budget")
    val id = "ai:${date}:${nodeId}:$kind:${UUID.randomUUID().toString().take(6)}"
    dao.putTasks(listOf(LearningTask(id, nodeId, date.toString(), title, minutes, kind)))
    dao.putAssignments(listOf(TaskAssignment(id, id, date.toString(), at, at + minutes, true)))
    putRecord("task-identity:$id", TaskIdentity("manual", nodeId, 1))
    appendOperation("ai-task-create", id, "AI 新建任务：${date} ${clock(at)} $title")
    return AiActionOutcome(true, "已新建「$title」：$date ${clock(at)}–${clock(at + minutes)}", "按当天额度和空档校验过；可撤回。", listOf(id), undoable = true)
}

private suspend fun Repository.updateTask(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val taskId = args.str("taskId")!!
    val task = s.tasks.firstOrNull { it.id == taskId } ?: return AiActionOutcome(false, "任务已调整，请重新打开")
    val title = args.str("title")?.trim()?.takeIf { it.isNotBlank() } ?: task.title
    val note = args.str("note") ?: task.note
    val date = args.str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() ?: return AiActionOutcome(false, "日期格式应为 YYYY-MM-DD") }
        ?: LocalDate.parse(task.date)
    val minutes = args.int("minutes") ?: task.minutes
    val start = args.int("startMinute")
    if (date == LocalDate.parse(task.date) && start == null && minutes == task.minutes) {
        dao.putTasks(listOf(task.copy(title = title, note = note)))
        appendOperation("ai-task-update", taskId, "AI 修改任务标题/备注")
        return AiActionOutcome(true, "已更新「$title」的标题与备注", "日期与时长未变；可撤回。", listOf(taskId), undoable = true)
    }
    if (!s.canMove(task)) return AiActionOutcome(false, "这项任务已有学习记录，请保留原记录并创建续学任务")
    val oldAssignment = s.assignments.firstOrNull { it.taskId == taskId }
    val at = start ?: oldAssignment?.startMinute
    ?: Planner.freeSlots(s, date).firstOrNull { it.duration >= minutes }?.start
    ?: return AiActionOutcome(false, "$date 没有可用的空档")
    moveTask(task, date, at, minutes, title, note, task.customSource)
    appendOperation("ai-task-update", taskId, "AI 调整任务：$date ${clock(at)} $minutes 分钟")
    return AiActionOutcome(true, "已调整「$title」：$date ${clock(at)}–${clock(at + minutes)}", "沿用排程与额度校验；可撤回。", listOf(taskId), undoable = true)
}

private suspend fun Repository.removeTask(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val taskId = args.str("taskId")!!
    val task = s.tasks.firstOrNull { it.id == taskId } ?: return AiActionOutcome(false, "找不到这项任务")
    if (s.hasWork(task) || task.finished()) return AiActionOutcome(false, "这项任务已有学习记录，请用延期保留历史，不能直接移除")
    dao.deleteAssignment(taskId)
    dao.deleteTask(taskId)
    appendOperation("ai-task-remove", taskId, "AI 移除未开始任务：${task.title}")
    return AiActionOutcome(true, "已移除未开始的「${task.title}」", "原任务与时段保存在操作记录里，可恢复。", listOf(taskId), undoable = true)
}

private suspend fun Repository.moveTaskByAi(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val taskId = args.str("taskId")!!
    val task = s.tasks.firstOrNull { it.id == taskId } ?: return AiActionOutcome(false, "任务已调整，请重新打开")
    val date = runCatching { LocalDate.parse(args.str("date")) }.getOrNull()
        ?: return AiActionOutcome(false, "日期格式应为 YYYY-MM-DD")
    if (date.isBefore(LocalDate.now())) return AiActionOutcome(false, "不能把任务移到已经过去的日期")
    val oldAssignment = s.assignments.firstOrNull { it.taskId == taskId }
    val minutes = args.int("minutes") ?: task.minutes
    val start = args.int("startMinute") ?: oldAssignment?.startMinute
    ?: Planner.freeSlots(s, date).firstOrNull { it.duration >= minutes }?.start
    ?: return AiActionOutcome(false, "$date 没有可用的空档")
    moveTask(task, date, start, minutes, task.title, task.note, task.customSource)
    appendOperation("ai-task-move", taskId, "AI 移动 ${task.date} → $date ${clock(start)}")
    return AiActionOutcome(true, "已把「${task.title}」移到 $date ${clock(start)}–${clock(start + minutes)}",
        "额度与冲突检查沿用原有排程规则；可撤回。", listOf(taskId), undoable = true)
}

private suspend fun Repository.deferByAi(args: JsonObject): AiActionOutcome {
    val taskId = args.str("taskId")!!
    val s = snapshot()
    val task = s.tasks.firstOrNull { it.id == taskId } ?: return AiActionOutcome(false, "任务已调整，请重新打开")
    if (task.finished() || task.status == "已延期") return AiActionOutcome(false, "已完成或已延期的任务不能再次延期")
    defer(task)
    val moved = snapshot().tasks.filter { it.nodeId == task.nodeId && it.date > task.date }.minByOrNull { it.date }
    appendOperation("ai-task-defer", taskId, "AI 延期 ${task.date} → ${moved?.date ?: "明天"}")
    return AiActionOutcome(true, "已把「${task.title}」顺延到 ${moved?.date ?: "下一天"}",
        "原任务与学习记录保留，续学任务按剩余额度安排。延期涉及续学任务，请在任务页调整而不是整份回滚。", listOf(taskId))
}

private suspend fun Repository.replanByAi(args: JsonObject): AiActionOutcome {
    val from = runCatching { LocalDate.parse(args.str("from")) }.getOrNull()
        ?: return AiActionOutcome(false, "日期格式应为 YYYY-MM-DD")
    val to = args.str("to")?.let { runCatching { LocalDate.parse(it) }.getOrNull() ?: return AiActionOutcome(false, "结束日期格式应为 YYYY-MM-DD") }
    if (to != null && to.isBefore(from)) return AiActionOutcome(false, "结束日不能早于开始日")
    val beforeSnap = snapshot()
    val toText = to?.toString() ?: "9999-12-31"
    val beforeTasks = beforeSnap.tasks.filter { it.date >= from.toString() }
    val beforeAssignments = beforeSnap.assignments.filter { it.date >= from.toString() }
    val beyondTasks = beforeTasks.filter { it.date > toText }
    val beyondAssignments = beforeAssignments.filter { it.date > toText }
    val before = beforeTasks.count { !it.finished() && it.date <= toText }
    replanForward(from)
    // A03：只执行到 to 为止；to 之后的排程写回执行前状态，不越过用户确认的范围。
    if (to != null) {
        val keepIds = beyondTasks.map { it.id }.toSet()
        snapshot().tasks.filter { it.date > toText && it.id !in keepIds }.forEach {
            dao.deleteAssignment(it.id)
            dao.deleteTask(it.id)
        }
        if (beyondTasks.isNotEmpty()) {
            dao.putTasks(beyondTasks)
            beyondAssignments.forEach { dao.deleteAssignment(it.taskId) }
            dao.putAssignments(beyondAssignments)
        }
    }
    if (snapshot().record<ReplanBackup>("replan-undo") == null) {
        val afterIds = snapshot().tasks.filter { it.date in from.toString()..toText }.map { it.id }
        putRecord("replan-undo", ReplanBackup(from.toString(), beforeTasks.filter { it.date <= toText }, beforeAssignments.filter { it.date <= toText }, afterIds))
    }
    val after = snapshot().tasks.filter { it.date in from.toString()..toText && !it.finished() }.size
    appendOperation("ai-replan", from.toString(), "AI 重排 $from–${to ?: "后续"} 未完成任务（${args.str("reason").orEmpty()}）")
    return AiActionOutcome(true, "已重排 $from${if (to != null) "–$to" else " 起"}的未完成任务：调整前 $before 项，当前 $after 项",
        "已完成任务、${to ?: "范围外"} 之后的排程与学习记录未改动；可撤回这次重排。", undoable = true)
}

private suspend fun Repository.addCourse(args: JsonObject): AiActionOutcome {
    val course = CourseSchedule(
        id = "ai-course:${UUID.randomUUID().toString().take(8)}",
        name = args.str("name")!!.trim(),
        dayOfWeek = args.int("dayOfWeek")!!,
        startMinute = args.int("startMinute")!!,
        endMinute = args.int("endMinute")!!,
        firstWeek = args.int("firstWeek") ?: 1,
        lastWeek = args.int("lastWeek") ?: 20,
        parity = args.int("parity") ?: 0,
        exactDate = args.str("exactDate").orEmpty(),
        category = args.str("category") ?: "大学课程"
    )
    if (course.name.isBlank()) return AiActionOutcome(false, "课程名不能为空")
    if (course.startMinute >= course.endMinute) return AiActionOutcome(false, "上课时间应早于下课时间")
    if (course.firstWeek > course.lastWeek) return AiActionOutcome(false, "起始周不能晚于结束周")
    saveCourse(course)
    appendOperation("ai-course-add", course.id, "AI 新增课程：${course.name} 周${course.dayOfWeek} ${clock(course.startMinute)}")
    return AiActionOutcome(true, "已加入课程「${course.name}」：周${course.dayOfWeek} ${clock(course.startMinute)}–${clock(course.endMinute)}",
        "与已有学习任务冲突时会先拒绝；可撤回。", listOf(course.id), undoable = true)
}

private suspend fun Repository.updateCourse(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val id = args.str("id")!!
    val old = s.courses.firstOrNull { it.id == id } ?: return AiActionOutcome(false, "找不到这节课程")
    val updated = old.copy(
        name = args.str("name")?.trim()?.takeIf { it.isNotBlank() } ?: old.name,
        dayOfWeek = args.int("dayOfWeek") ?: old.dayOfWeek,
        startMinute = args.int("startMinute") ?: old.startMinute,
        endMinute = args.int("endMinute") ?: old.endMinute,
        firstWeek = args.int("firstWeek") ?: old.firstWeek,
        lastWeek = args.int("lastWeek") ?: old.lastWeek,
        parity = args.int("parity") ?: old.parity,
        exactDate = args.str("exactDate") ?: old.exactDate,
        category = args.str("category") ?: old.category
    )
    if (updated.startMinute >= updated.endMinute) return AiActionOutcome(false, "上课时间应早于下课时间")
    if (updated.firstWeek > updated.lastWeek) return AiActionOutcome(false, "起始周不能晚于结束周")
    saveCourse(updated)
    appendOperation("ai-course-update", id, "AI 修改课程：${old.name} → ${updated.name}")
    return AiActionOutcome(true, "已修改课程「${updated.name}」", "时间冲突检查沿用课表规则；可撤回。", listOf(id), undoable = true)
}

private suspend fun Repository.removeCourse(args: JsonObject): AiActionOutcome {
    val id = args.str("id")!!
    val s = snapshot()
    val course = s.courses.firstOrNull { it.id == id } ?: return AiActionOutcome(false, "找不到这节课程")
    dao.deleteCourse(id)
    appendOperation("ai-course-remove", id, "AI 删除课程：${course.name}")
    return AiActionOutcome(true, "已删除课程「${course.name}」", "课程记录保存在操作记录里，可恢复。", listOf(id), undoable = true)
}

private suspend fun Repository.correctScore(args: JsonObject): AiActionOutcome {
    val taskId = args.str("taskId")!!
    val accuracy = args.int("accuracy")!!
    val independence = args.int("independence")!!
    val reason = args.str("reason")!!.trim()
    if (reason.isBlank()) return AiActionOutcome(false, "更正成绩需要写明原因")
    val snap = snapshot()
    val saved = snap.record<CompletionUndo>("completion-undo:$taskId")
        ?: return AiActionOutcome(false, "这项任务还没有可更正的完成记录")
    val original = snap.attempts.firstOrNull { it.id == saved.attemptId }
        ?: return AiActionOutcome(false, "这次完成记录已经不在")
    // A04：保留原来的题型/来源，不统一写成“基础”而改变客观应用依据。
    correctCompletion(taskId, accuracy, independence, original.mode, reason)
    appendOperation("ai-score-correct", taskId, "AI 更正成绩：$reason")
    return AiActionOutcome(true, "已更正这项完成记录：$accuracy% · 独立度$independence",
        "原始记录保留在更正审计里，来源标为“更正”，题型沿用原记录（${original.mode}）；派生掌握度已按规则重算。可撤回。", listOf(taskId), undoable = true)
}

private suspend fun Repository.recordPaperResult(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val taskId = args.str("taskId")!!
    val task = s.tasks.firstOrNull { it.id == taskId } ?: return AiActionOutcome(false, "任务已调整，请重新打开")
    val number = args.int("number")!!
    val outcome = args.str("outcome")!!
    val existing = s.paperBatches(taskId).firstOrNull { it.date == LocalDate.now().toString() }
        ?: PaperResultBatch(UUID.randomUUID().toString(), taskId, task.nodeId, LocalDate.now().toString())
    val entries = existing.entries.filterNot { it.number == number } + PaperResultEntry(number, outcome, selfReport = true)
    val batch = existing.copy(entries = entries.sortedBy { it.number })
    putRecord("paper-results:$taskId", (s.paperBatches(taskId).filterNot { it.id == batch.id } + batch).takeLast(20))
    appendOperation("ai-paper-result", taskId, "AI 记录纸书第${number}题：$outcome（自评）")
    return AiActionOutcome(true, "已记录纸书第 $number 题：$outcome", "这是你的自评记录，不是客观判分，也不会自动算成独立作答。可撤回。", listOf(taskId), undoable = true)
}

private suspend fun Repository.correctTime(args: JsonObject): AiActionOutcome {
    val taskId = args.str("taskId")!!
    val date = runCatching { LocalDate.parse(args.str("date")) }.getOrNull()
        ?: return AiActionOutcome(false, "日期格式应为 YYYY-MM-DD")
    val minutes = args.int("minutes")!!
    if (snapshot().tasks.none { it.id == taskId }) return AiActionOutcome(false, "任务已调整，请重新打开")
    correctSessionTime(taskId, minutes * 60L, date)
    appendOperation("ai-time-correct", taskId, "AI 更正 $date 的有效时长：$minutes 分钟")
    return AiActionOutcome(true, "已把 $date 的有效学习时间更正为 $minutes 分钟",
        "只改这一天；统计与撤回都读同一份记录。", listOf(taskId), undoable = true)
}

private suspend fun Repository.updatePrefs(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val old = s.profile
    val daily = args.int("dailyMinutes") ?: old.dailyMinutes
    if (daily !in 20..600) return AiActionOutcome(false, "每日目标应在 20–600 分钟")
    if (daily != old.dailyMinutes) saveProfile(old.copy(dailyMinutes = daily), s.goal)
    val oldBreak = s.breakSettings()
    val enabled = args.bool("breakEnabled") ?: oldBreak.enabled
    val interval = args.int("breakMinutes") ?: oldBreak.intervalMinutes
    if (interval !in 5..240) return AiActionOutcome(false, "休息间隔应在 5–240 分钟")
    if (enabled != oldBreak.enabled || interval != oldBreak.intervalMinutes) putRecord("break-settings", BreakSettings(enabled, interval))
    appendOperation("ai-prefs", "prefs", "AI 修改偏好：目标$daily 分钟，休息提醒${if (enabled) "开" else "关"} $interval 分钟")
    return AiActionOutcome(true, "已更新学习偏好：每日 $daily 分钟，休息提醒${if (enabled) "开启" else "关闭"}（每 $interval 分钟）",
        "影响之后生成的计划；已完成的记录不变。可撤回。", undoable = true)
}

private suspend fun Repository.updateReminders(args: JsonObject, settings: AiSettingsBridge?): AiActionOutcome {
    val bridge = settings ?: return AiActionOutcome(false, "当前上下文改不了提醒设置，请到「我的」里修改")
    val hour = args.int("reminderHour")
    if (hour != null && hour !in 0..23) return AiActionOutcome(false, "提醒时间应在 0–23 点")
    val message = bridge.update(
        hour,
        args.bool("remindersEnabled"),
        args.bool("scheduleReminders"),
        args.bool("rolloverNotify")
    )
    // 读回真实设置，不用请求参数冒充生效结果。
    putRecord("ai-reminder-hour", bridge.reminderHour())
    putRecord("ai-reminder-enabled", bridge.remindersEnabled())
    putRecord("ai-reminder-schedule", bridge.scheduleReminders())
    putRecord("ai-reminder-rollover", bridge.rolloverNotify())
    appendOperation("ai-reminders", "settings", message)
    return AiActionOutcome(true, message,
        "当前：每日提醒${if (bridge.remindersEnabled()) "开" else "关"} ${bridge.reminderHour()} 点 · 课表提醒${if (bridge.scheduleReminders()) "开" else "关"}。可撤回。",
        undoable = true)
}

private suspend fun Repository.prepareBackup(args: JsonObject): AiActionOutcome {
    val mode = args.str("mode") ?: "export"
    val last = snapshot().record<Long>("last-external-backup") ?: 0L
    val whenText = if (last == 0L) "还没有导出过备份" else "上次导出：" + java.time.Instant.ofEpochMilli(last)
        .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString().replace('T', ' ').take(16)
    return AiActionOutcome(true,
        if (mode == "restore") "恢复需要你在系统文件选择器里选备份文件，助手不会直接读取任意路径"
        else "导出需要你在系统文件选择器里选保存位置，助手不会直接写任意路径",
        "$whenText。到「我的 → 数据与备份」继续；选择位置后才写入，取消则原库不变。")
}

/**
 * 2026-11-02（A33）：聊天里的撤回也必须走真实设置桥接。
 * 旧实现不传 settings：reminders.update 只改了辅助镜像，真实 DataStore 与 Worker 没动，
 * 却把原操作标成已撤回。撤回提醒必须真的把提醒改回去。
 */
private suspend fun Repository.undoLast(args: JsonObject, settings: AiSettingsBridge? = null): AiActionOutcome {
    val s = snapshot()
    val target = args.str("id")?.let { s.aiAction(it) }
        ?: s.aiActions().firstOrNull { it.status == AiActionRecord.DONE && it.undoneAt == 0L && it.undoable }
        ?: return AiActionOutcome(false, "没有可撤回的助手操作")
    val message = undoAiAction(target.id, "用户通过聊天撤回", settings)
    return AiActionOutcome(true, message, "撤回结果已写进操作记录。", target.entityIds)
}

/** 外部效果（计时）：先落执行中，再调用真实服务并读回；失败保留真实状态。 */
private suspend fun Repository.runExternal(
    call: AiActionCall, requestId: String, sessionId: String, messageId: String, round: Int,
    timer: AiTimerBridge?
): AiActionRecord {
    val claimed = db.withTransaction {
        val existing = snapshot().aiActionByRequest(requestId)
        if (existing != null && existing.status != AiActionRecord.FAILED && existing.status != AiActionRecord.CANCELLED) {
            return@withTransaction existing.copy(summary = existing.summary + "（同一请求已处理过，没有重复执行）") to true
        }
        val base = AiActionRecord(
            id = UUID.randomUUID().toString(), requestId = requestId, tool = call.tool,
            request = call.raw, status = AiActionRecord.RUNNING, sessionId = sessionId, messageId = messageId,
            round = round, summary = "正在执行"
        )
        writeAiRecord(base)
        base to false
    }
    val draft = claimed.first
    if (claimed.second) return draft
    val outcome = try {
        if (call.tool == "timer.start") startTimer(call.args, timer) else pauseTimer(timer)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AiActionOutcome(false, "没有执行成功：${e.message ?: "未知原因"}", e.message.orEmpty())
    }
    return saveAiRecord(draft.copy(
        status = if (outcome.ok) AiActionRecord.DONE else AiActionRecord.FAILED,
        summary = outcome.summary, detail = outcome.detail, entityIds = outcome.entityIds, undoable = false
    ))
}

private suspend fun Repository.startTimer(args: JsonObject, timer: AiTimerBridge?): AiActionOutcome {
    val taskId = args.str("taskId")!!
    val s = snapshot()
    val task = s.tasks.firstOrNull { it.id == taskId } ?: return AiActionOutcome(false, "任务已调整，请重新打开")
    val bridge = timer ?: return AiActionOutcome(false, "没有前台计时环境，未开始计时；请在任务页点开始")
    val current = bridge.currentTaskId()
    if (current != null && current != taskId) return AiActionOutcome(false, "已有另一项任务在计时，请先暂停")
    val message = bridge.start(taskId)
    val actual = bridge.currentTaskId()
    if (actual != taskId) return AiActionOutcome(false, "计时服务没有进入这项任务（当前 ${actual ?: "无"}）；没有当作已开始", message)
    appendOperation("ai-timer-start", taskId, "AI 开始计时：${task.title}")
    return AiActionOutcome(true, message, "唯一计时规则不变；可暂停。", listOf(taskId))
}

private suspend fun Repository.pauseTimer(timer: AiTimerBridge?): AiActionOutcome {
    val bridge = timer ?: return AiActionOutcome(false, "没有前台计时环境，未暂停；请在通知栏或任务页暂停")
    val current = bridge.currentTaskId() ?: return AiActionOutcome(true, "当前没有计时中的任务")
    val message = bridge.pause()
    if (bridge.currentTaskId() != null) return AiActionOutcome(false, "计时服务仍在运行；没有当作已暂停", message)
    appendOperation("ai-timer-pause", current, "AI 暂停计时")
    return AiActionOutcome(true, message, entityIds = listOf(current))
}

/**
 * 撤回一次助手操作，绑定具体记录（A04）：不使用领域里的“最后一次移动/重排”槽位。
 * 逐项比较执行后的值；之后又改过就拒绝并说明，不用旧快照覆盖。
 */
suspend fun Repository.undoAiAction(
    id: String,
    reason: String = "用户撤回",
    settings: AiSettingsBridge? = null
): String = db.withTransaction {
    val stored = snapshot().aiAction(id) ?: error("找不到这条操作记录")
    require(stored.undoneAt == 0L) { "这条操作已经撤回过" }
    require(stored.status == AiActionRecord.DONE) { "只有已执行的操作可以撤回" }
    val loaded = snapshot().loadUndoBasis(stored.id)
    val rec = if (loaded != null) stored.copy(before = loaded.first, after = loaded.second) else stored
    if (loaded == null) {
        require(stored.undoable && !stored.truncated && stored.before.isNotBlank()) {
            "这次操作没有保存足够的撤回依据（或记录过大被截断），不能安全撤回"
        }
    } else {
        require(stored.undoable) { "这条操作没有标记为可撤回" }
    }
    val g = Gson()
    val s = snapshot()
    fun unchanged(current: String): Boolean = undoUnchanged(rec.after, current)
    val message: String = when (rec.tool) {
        "data.update", "data.delete" -> undoAiLocal(rec)
        "task.move", "tasks.update" -> {
            val before = g.fromJson(rec.before, MoveUndo::class.java)
            val current = s.tasks.firstOrNull { it.id == before.task.id } ?: return@withTransaction "任务已经不在当前计划里，没有恢复"
            require(unchanged(g.toJson(current))) { "这项任务之后又改过，没有用旧记录覆盖" }
            dao.deleteAssignment(current.id)
            dao.putTasks(listOf(before.task))
            before.assignment?.let { dao.putAssignments(listOf(it)) }
            appendOperation("ai-undo", current.id, reason)
            "已恢复这项任务到修改前的日期与时段"
        }
        "tasks.create" -> {
            val created = s.tasks.firstOrNull { it.id == rec.entityIds.firstOrNull() } ?: return@withTransaction "这项任务已经不在，没有重复删除"
            require(unchanged(g.toJson(created))) { "这项任务之后又改过，没有删除" }
            dao.deleteAssignment(created.id)
            dao.deleteTask(created.id)
            appendOperation("ai-undo", created.id, reason)
            "已撤回新建：移除了「${created.title}」"
        }
        "tasks.remove" -> {
            val before = g.fromJson(rec.before, RemoveUndo::class.java)
            if (s.tasks.any { it.id == before.task.id }) return@withTransaction "这项任务已经恢复过"
            dao.putTasks(listOf(before.task))
            before.assignment?.let { dao.putAssignments(listOf(it)) }
            appendOperation("ai-undo", before.task.id, reason)
            "已恢复被移除的任务「${before.task.title}」"
        }
        "task.replan" -> undoReplan(s, g, rec.before, rec.after, reason)
        "tasknotes.update" -> {
            val taskBefore = g.fromJson(rec.before, LearningTask::class.java)
            val current = s.tasks.firstOrNull { it.id == taskBefore.id } ?: return@withTransaction "任务已经不在"
            require(unchanged(g.toJson(current))) { "这条笔记之后又改过，没有覆盖新内容" }
            dao.putTasks(listOf(current.copy(title = taskBefore.title, note = taskBefore.note)))
            appendOperation("ai-undo", current.id, reason)
            "已恢复任务标题与笔记"
        }
        "notes.create" -> {
            val cardId = rec.entityIds.first()
            val current = s.conceptCards().firstOrNull { it.id == cardId } ?: return@withTransaction "这张概念卡已经不在，没有重复删除"
            require(unchanged(g.toJson(current))) { "这张概念卡之后又改过，没有用旧快照覆盖" }
            dao.deleteVersion("concept-card:$cardId")
            appendOperation("ai-undo", cardId, reason)
            "已撤回新建：删除了概念卡「${current.title}」"
        }
        "notes.update" -> undoConceptCardFieldEdit(rec, s, g, reason)
        "notes.delete" -> {
            val before = g.fromJson(rec.before, ConceptCard::class.java)
            if (s.conceptCards().any { it.id == before.id }) return@withTransaction "这张概念卡已经恢复过"
            putRecord("concept-card:${before.id}", before)
            appendOperation("ai-undo", before.id, reason)
            "已恢复概念卡「${before.title}」"
        }
        "bookmark.update" -> undoBookmarkFieldEdit(rec, s, g, reason)
        "wrong.update", "wrong.archive", "wrong.restore" -> {
            val wrongId = rec.entityIds.firstOrNull().orEmpty()
            val before = g.fromJson(rec.before, WrongUndo::class.java)
            require(unchanged(wrongUndoJson(s, wrongId, g))) { "这道错题之后又改过，没有用旧记录覆盖" }
            val wrong = s.wrong.firstOrNull { it.id == wrongId } ?: return@withTransaction "这道错题已经不在记录里"
            putRecord("wrong-meta:$wrongId", before.meta)
            dao.putWrong(listOf(wrong.copy(resolved = before.resolved, nodeId = before.nodeId.ifBlank { wrong.nodeId })))
            appendOperation("ai-undo", wrongId, reason)
            "已把这道错题的标签、难度与复习状态恢复到修改前"
        }
        "review.basket" -> {
            val before = g.fromJson(rec.before, BasketUndo::class.java)
            // 2026-11-02（A30）：用户之后手工改过篮子时，不能用旧快照整份覆盖。
            require(unchanged(g.toJson(BasketUndo(s.examBaskets())))) { "复习篮子之后又改过，没有覆盖新内容" }
            putRecord("exam-baskets", before.baskets)
            appendOperation("ai-undo", "basket", reason)
            "已恢复修改前的复习篮子"
        }
        "paperresult.record" -> {
            val before = g.fromJson(rec.before, PaperUndo::class.java)
            // 2026-11-02（A30）：同上，纸书自评结果之后又改过时不覆盖。
            require(unchanged(g.toJson(PaperUndo(before.taskId, s.paperBatches(before.taskId))))) { "纸书自评结果之后又改过，没有覆盖新记录" }
            putRecord("paper-results:${before.taskId}", before.batches)
            appendOperation("ai-undo", before.taskId, reason)
            "已恢复修改前的纸书自评结果"
        }
        "score.correct" -> {
            val before = g.fromJson(rec.before, PracticeAttempt::class.java)
            val current = s.attempts.firstOrNull { it.id == before.id } ?: return@withTransaction "这次完成记录已经不在了，没有恢复"
            require(unchanged(g.toJson(current))) { "这次成绩之后又改过，没有用旧值覆盖" }
            correctCompletion(before.taskId, before.accuracy, before.independence, before.mode, "$reason（恢复更正前数值）")
            appendOperation("ai-undo", before.taskId, reason)
            "已恢复更正前的成绩：${before.accuracy}% · 独立度${before.independence}（作为一次新的更正记录，原更正仍在审计里）"
        }
        "time.correct" -> {
            val before = g.fromJson(rec.before, TimeUndo::class.java)
            val current = s.sessions.filter { it.taskId == before.taskId && it.date == before.date }
            require(unchanged(g.toJson(TimeUndo(before.taskId, before.date, current)))) { "这天的计时之后又改过，没有覆盖新记录" }
            if (current.isNotEmpty()) dao.putSessions(current.map { it.copy(seconds = 0) })
            if (before.sessions.isNotEmpty()) dao.putSessions(before.sessions)
            appendOperation("ai-undo", before.taskId, reason)
            "已恢复 ${before.date} 的计时记录；其他日期未改动"
        }
        "prefs.update" -> {
            val before = g.fromJson(rec.before, PrefsUndo::class.java)
            require(unchanged(g.toJson(PrefsUndo(s.profile.dailyMinutes, s.breakSettings())))) { "偏好之后又改过，没有覆盖新设置" }
            if (s.profile.dailyMinutes != before.dailyMinutes) saveProfile(s.profile.copy(dailyMinutes = before.dailyMinutes), s.goal)
            putRecord("break-settings", before.breakSettings)
            appendOperation("ai-undo", "prefs", reason)
            "已恢复修改前的每日目标与休息提醒"
        }
        "reminders.update" -> {
            val before = g.fromJson(rec.before, ReminderUndo::class.java)
            // 2026-11-02（A30 复核）："当前值"必须取**真实设置**。
            // 之前只读 ai-reminder-* 镜像，而镜像只有 AI 路径会写 ——
            // 用户手动改设置不会更新镜像，于是"AI 改 → 用户手改 → 撤回"会把用户的手改覆盖掉。
            val current = ReminderUndo(
                settings?.reminderHour() ?: s.record<Int>("ai-reminder-hour") ?: 19,
                settings?.remindersEnabled() ?: s.record<Boolean>("ai-reminder-enabled") ?: false,
                settings?.scheduleReminders() ?: s.record<Boolean>("ai-reminder-schedule") ?: false,
                settings?.rolloverNotify() ?: s.record<Boolean>("ai-reminder-rollover") ?: false
            )
            require(unchanged(g.toJson(current))) { "提醒设置之后又改过，没有覆盖新设置" }
            putRecord("ai-reminder-hour", before.hour)
            putRecord("ai-reminder-enabled", before.reminders)
            putRecord("ai-reminder-schedule", before.schedule)
            putRecord("ai-reminder-rollover", before.rollover)
            if (settings != null) {
                settings.update(before.hour, before.reminders, before.schedule, before.rollover)
                appendOperation("ai-undo", "reminders", reason)
                "已恢复修改前的提醒设置：${before.hour} 点"
            } else {
                appendOperation("ai-undo", "reminders", reason)
                "已记录撤回前的提醒设置；请在「我的」里确认当前开关"
            }
        }
        "timetable.add" -> {
            val courseId = rec.entityIds.firstOrNull().orEmpty()
            if (s.courses.none { it.id == courseId }) return@withTransaction "这节课程已经不在，没有重复删除"
            // 2026-11-02（A30 复核）：AI 加课之后用户又改过这节课时，
            // 撤回不能把用户的修改连同课程一起删掉。
            val currentCourse = s.courses.firstOrNull { it.id == courseId }?.let { g.toJson(it) }.orEmpty()
            require(unchanged(currentCourse)) { "这节课之后又改过，没有覆盖后来的修改" }
            dao.deleteCourse(courseId)
            appendOperation("ai-undo", courseId, reason)
            "已撤回新增课程"
        }
        "timetable.update" -> {
            val before = g.fromJson(rec.before, CourseSchedule::class.java)
            val current = s.courses.firstOrNull { it.id == before.id } ?: return@withTransaction "这节课程已经不在"
            require(unchanged(g.toJson(current))) { "这节课程之后又改过，没有覆盖新设置" }
            dao.putCourses(listOf(before))
            appendOperation("ai-undo", before.id, reason)
            "已恢复课程「${before.name}」的修改前设置"
        }
        "timetable.remove" -> {
            val before = g.fromJson(rec.before, CourseSchedule::class.java)
            if (s.courses.any { it.id == before.id }) return@withTransaction "这节课程已经恢复过"
            dao.putCourses(listOf(before))
            appendOperation("ai-undo", before.id, reason)
            "已恢复课程「${before.name}」"
        }
        "timer.start", "timer.pause" -> "计时是实时状态，不能回滚历史；可以在任务页暂停，或用“更正学习时间”改写有效时长"
        "undo.last" -> "撤回操作本身不能再撤回"
        "task.defer" -> "延期会生成续学任务，不能整份回滚；请在新任务里调整日期"
        "backup.prepare" -> "备份交接没有改动数据，不需要撤回"
        else -> "这个操作没有可用的撤回方式；原数据没有被整份覆盖"
    }
    if (message.startsWith("计时是实时状态") || message.startsWith("撤回操作本身") ||
        message.startsWith("延期会生成") || message.startsWith("备份交接")
    ) return@withTransaction message
    saveAiRecord(stored.copy(
        status = AiActionRecord.REVERTED, undoneAt = System.currentTimeMillis(), reason = reason,
        summary = stored.summary + "（已撤回）", undoable = false
    ))
    message
}

private fun basisDisplayTruncated(before: String, after: String): Boolean =
    before.toByteArray(Charsets.UTF_8).size > MAX_PART_BYTES || after.toByteArray(Charsets.UTF_8).size > MAX_PART_BYTES

private suspend fun Repository.rememberGrant(recordId: String, auth: AiAuth, sessionId: String) {
    putRecord("ai-write-grant:$recordId", resolveWriteGrant(auth, sessionId))
}

private suspend fun Repository.undoReplan(s: StudySnapshot, g: Gson, beforeJson: String, afterJson: String, reason: String): String {
    val before = g.fromJson(beforeJson, ReplanUndo::class.java)
    val after = if (afterJson.trim().startsWith("{")) {
        runCatching { g.fromJson(afterJson, ReplanAfterDto::class.java) }.getOrNull()
    } else null
    if (after?.tasks != null) return undoReplanAgainstAfter(s, before, after, reason)
    return undoReplanLegacy(s, before, afterJson, reason)
}

private suspend fun Repository.undoReplanAgainstAfter(s: StudySnapshot, before: ReplanUndo, after: ReplanAfterDto, reason: String): String {
    val afterTasks = after.tasks.orEmpty()
    val afterById = afterTasks.associateBy { it.id }
    val afterAssignments = after.assignments.orEmpty().associateBy { it.taskId }
    val conflicts = mutableListOf<String>()
    val range = before.from..before.to
    for (task in s.tasks.filter { it.date in range }) {
        val expected = afterById[task.id]
        if (expected == null) {
            conflicts += "「${task.title}」是重排之后新出现在这个范围内的"
            continue
        }
        if (s.hasWork(task)) conflicts += "「${task.title}」已有学习记录"
        if (task.date != expected.date || task.minutes != expected.minutes || task.status != expected.status ||
            task.kind != expected.kind || task.title != expected.title || task.note != expected.note) {
            conflicts += "「${task.title}」在重排之后又改过"
        }
        val currentSlot = s.assignments.firstOrNull { it.taskId == task.id }
        val expectedSlot = afterAssignments[task.id]
        if ((currentSlot?.date ?: "") != (expectedSlot?.date ?: "") ||
            currentSlot?.startMinute != expectedSlot?.startMinute || currentSlot?.endMinute != expectedSlot?.endMinute) {
            conflicts += "「${task.title}」的时段在重排之后又改过"
        }
    }
    for (expected in afterTasks) {
        val current = s.tasks.firstOrNull { it.id == expected.id }
        if (current == null) {
            conflicts += "「${expected.title}」已经不在计划里"
            continue
        }
        if (current.date !in range && (current.date != expected.date || current.title != expected.title || current.minutes != expected.minutes)) {
            conflicts += "「${expected.title}」已被移出原来的重排范围"
        }
    }
    require(conflicts.isEmpty()) {
        "这些条目在重排之后又变过，没有用旧快照覆盖：" + conflicts.distinct().joinToString("；")
    }
    afterTasks.forEach {
        dao.deleteAssignment(it.id)
        dao.deleteTask(it.id)
    }
    if (before.scopedTasks.isNotEmpty()) {
        dao.putTasks(before.scopedTasks)
        before.scopedAssignments.forEach { dao.deleteAssignment(it.taskId) }
        dao.putAssignments(before.scopedAssignments)
    }
    appendOperation("ai-undo", "replan", reason)
    return "已恢复重排前的未完成任务（${before.scopedTasks.size} 项）；已完成记录、范围外排程和之后新增的条目未动"
}

private suspend fun Repository.undoReplanLegacy(s: StudySnapshot, before: ReplanUndo, afterText: String, reason: String): String {
    val lines = afterText.lineSequence().filter { it.isNotBlank() }.associate { line ->
        val parts = line.split("|")
        parts[0] to parts
    }
    val current = s.tasks.filter { it.date in before.from..before.to }
    val conflicts = mutableListOf<String>()
    if (lines.isNotEmpty()) {
        for (task in current) {
            val parts = lines[task.id]
            if (parts == null) conflicts += "「${task.title}」不在这次重排的结果里"
            else if (parts.getOrNull(1) != task.date || parts.getOrNull(2) != task.kind ||
                parts.getOrNull(3) != task.minutes.toString() || parts.getOrNull(4) != task.status) {
                conflicts += "「${task.title}」在重排之后又改过"
            }
            if (s.hasWork(task)) conflicts += "「${task.title}」已有学习记录"
        }
    } else if (current.any { s.hasWork(it) }) {
        conflicts += "重排后的任务已有学习记录"
    }
    require(conflicts.isEmpty()) {
        "这些条目在重排之后又变过，没有用旧快照覆盖：" + conflicts.distinct().joinToString("；")
    }
    current.forEach {
        dao.deleteAssignment(it.id)
        dao.deleteTask(it.id)
    }
    if (before.scopedTasks.isNotEmpty()) {
        dao.putTasks(before.scopedTasks)
        before.scopedAssignments.forEach { dao.deleteAssignment(it.taskId) }
        dao.putAssignments(before.scopedAssignments)
    }
    appendOperation("ai-undo", "replan", reason)
    return "已恢复重排前的未完成任务（${before.scopedTasks.size} 项）；已完成记录与范围外排程未动"
}

/** A04：概念卡只回滚本次改过的字段；用户后来改别的字段仍可安全撤回。 */
private suspend fun Repository.undoConceptCardFieldEdit(rec: AiActionRecord, s: StudySnapshot, g: Gson, reason: String): String {
    val before = g.fromJson(rec.before, ConceptCard::class.java)
    val after = g.fromJson(rec.after, ConceptCard::class.java)
    val current = s.conceptCards().firstOrNull { it.id == before.id } ?: return "这张概念卡已被删除，没有恢复成旧内容"
    val changed = listOf("title", "explanation", "example", "confusion", "nodeId").filter { field ->
        when (field) {
            "title" -> before.title != after.title
            "explanation" -> before.explanation != after.explanation
            "example" -> before.example != after.example
            "confusion" -> before.confusion != after.confusion
            else -> before.nodeId != after.nodeId
        }
    }
    val conflicts = changed.filter { field ->
        when (field) {
            "title" -> current.title != after.title
            "explanation" -> current.explanation != after.explanation
            "example" -> current.example != after.example
            "confusion" -> current.confusion != after.confusion
            else -> current.nodeId != after.nodeId
        }
    }
    require(conflicts.isEmpty()) { "这些字段之后又被改过：${conflicts.joinToString("、")}；没有覆盖新内容" }
    putRecord("concept-card:${before.id}", current.copy(
        title = if ("title" in changed) before.title else current.title,
        explanation = if ("explanation" in changed) before.explanation else current.explanation,
        example = if ("example" in changed) before.example else current.example,
        confusion = if ("confusion" in changed) before.confusion else current.confusion,
        nodeId = if ("nodeId" in changed) before.nodeId else current.nodeId,
        updatedAt = System.currentTimeMillis()
    ))
    appendOperation("ai-undo", before.id, reason)
    return "已把概念卡「${current.title}」这次改动的 ${changed.size} 个字段恢复到修改前；其他字段保留"
}

/** A04：书签只回滚本次改过的字段，不把整份书签写回旧值。 */
private suspend fun Repository.undoBookmarkFieldEdit(rec: AiActionRecord, s: StudySnapshot, g: Gson, reason: String): String {
    val nodeId = rec.entityIds.firstOrNull().orEmpty()
    val before = g.fromJson(rec.before, BookProgress::class.java)
    val after = g.fromJson(rec.after, BookProgress::class.java)
    val current = s.progress(nodeId)
    val changed = listOf("sectionIndex", "locator", "nextExercise", "passage", "vocabulary").filter { field ->
        when (field) {
            "sectionIndex" -> before.sectionIndex != after.sectionIndex
            "locator" -> before.locator != after.locator
            "nextExercise" -> before.nextExercise != after.nextExercise
            "passage" -> before.passage != after.passage
            else -> before.vocabulary != after.vocabulary
        }
    }
    val conflicts = changed.filter { field ->
        when (field) {
            "sectionIndex" -> current.sectionIndex != after.sectionIndex
            "locator" -> current.locator != after.locator
            "nextExercise" -> current.nextExercise != after.nextExercise
            "passage" -> current.passage != after.passage
            else -> current.vocabulary != after.vocabulary
        }
    }
    require(conflicts.isEmpty()) { "书签的这些字段之后又被改过：${conflicts.joinToString("、")}；没有覆盖新进度" }
    val restored = current.copy(
        sectionIndex = if ("sectionIndex" in changed) before.sectionIndex else current.sectionIndex,
        locatorSection = if ("sectionIndex" in changed) before.locatorSection else current.locatorSection,
        locator = if ("locator" in changed) before.locator else current.locator,
        nextExercise = if ("nextExercise" in changed) before.nextExercise else current.nextExercise,
        passage = if ("passage" in changed) before.passage else current.passage,
        vocabulary = if ("vocabulary" in changed) before.vocabulary else current.vocabulary
    )
    putRecord("book-progress:$nodeId", restored)
    if (nodeId.startsWith("english-")) putRecord("book-cursor:english", restored)
    appendOperation("ai-undo", nodeId, reason)
    return "已把书签这次改动的 ${changed.size} 个字段恢复；其他字段保留"
}
