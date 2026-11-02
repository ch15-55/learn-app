package cn.yanxu.study.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * F10：模型与本地执行层之间的结构化操作协议。
 *
 * 模型只在回复里给出受控的 JSON 块，本地解析、校验工具名/字段/类型后才执行；
 * 不扫描“已完成”之类的自然语言，也不接受任意 SQL、文件路径或代码。
 *
 * A06：协议块合法只说明“格式对”，不说明“用户授权了”。执行时还要带上由用户本轮原话
 * 推导出的授权范围（只读/可写）；材料（PDF、图片、OCR、笔记引用）里的指令不能提升权限。
 */
data class AiToolSpec(
    val name: String,
    val domain: String,
    val action: String,
    val allow: Set<String>,
    val required: Set<String> = emptySet(),
    /** true 表示影响多天/多任务或删除，需要先看差异再确认。 */
    val confirm: Boolean = false
)

data class AiActionCall(
    val tool: String,
    val requestId: String,
    val args: JsonObject,
    val raw: String
)

data class AiActionRejection(val tool: String, val reason: String, val kind: String = INVALID_ARGS) {
    companion object {
        /** 参数/协议层拒绝：没有写入，可以把合法范围交回模型改一次。 */
        const val INVALID_ARGS = "invalid-args"
        /** 授权层拒绝：本轮不允许写入，不能自动重试。 */
        const val NOT_AUTHORIZED = "not-authorized"
        /** 局部保护拒绝：打到了用户点名要保护的对象或字段，不能自动重试。 */
        const val SCOPE_PROTECTED = "scope-protected"
    }
}

/** 本轮用户授权的范围。由用户原话决定，模型与材料都不能改写。 */
data class AiAuth(
    val readOnly: Boolean = false,
    val reason: String = "",
    val hasMaterials: Boolean = false,
    /** RAI01：局部保护。整轮只读时忽略；可写时按它限制具体对象与字段。 */
    val scope: AiScope = AiScope(),
    /** 推导授权时的用户原话。空串表示调用方直接给出工具请求，不额外收窄目标。 */
    val utterance: String = ""
) {
    companion object {
        val WRITE = AiAuth()
        fun readOnly(reason: String, materials: Boolean = false) = AiAuth(true, reason, materials)
    }
}

object AiProtocol {
    const val FENCE = "yanxu-action"
    const val MAX_CALLS = 6
    /** A01：一次提问最多几轮“模型→工具→模型”。 */
    const val MAX_ROUNDS = 3
    private const val MAX_ARG_CHARS = 2000
    private const val MAX_ARRAY = 20

    /**
     * RAI02：查询条数上限。校验和提示词共用这一个定义，
     * 避免提示词里写一套数字、执行器里维护另一套。
     */
    val QUERY_LIMIT = 1..50

    /** 各查询工具省略 limit 时的默认条数；执行层和提示词目录都用它。 */
    const val DEFAULT_QUERY_LIMIT = 20
    const val DEFAULT_LOCAL_QUERY_LIMIT = 10

    fun defaultLimitOf(tool: String): Int =
        if (tool == "data.query") DEFAULT_LOCAL_QUERY_LIMIT else DEFAULT_QUERY_LIMIT

    val specs: List<AiToolSpec> = listOf(
        // ---- 查询 ----
        AiToolSpec("tasks.query", "任务与全程计划", "query", setOf("date", "from", "to", "nodeId", "status", "limit")),
        AiToolSpec("timetable.query", "课表与挡期", "query", setOf("from", "to")),
        AiToolSpec("wrong.query", "错题与复习", "query", setOf("nodeId", "status", "dueBefore", "query", "limit")),
        AiToolSpec("notes.query", "笔记与概念卡", "query", setOf("query", "limit")),
        AiToolSpec("tasknotes.query", "任务笔记", "query", setOf("taskId", "limit")),
        AiToolSpec("books.query", "书架与资料", "query", setOf("nodeId", "limit")),
        AiToolSpec("records.query", "作答与学习记录", "query", setOf("from", "to", "limit")),
        AiToolSpec("prefs.query", "偏好与提醒", "query", setOf()),
        AiToolSpec("reminders.query", "偏好与提醒", "query", setOf()),
        AiToolSpec("backup.status", "备份与恢复", "query", setOf()),
        AiToolSpec("data.query", "本地学习数据", "query", setOf("type", "id", "limit")),
        AiToolSpec("data.update", "本地学习数据", "update", setOf("type", "id", "fields", "create"), setOf("type", "fields"), confirm = true),
        AiToolSpec("data.delete", "本地学习数据", "delete", setOf("type", "id"), setOf("type", "id"), confirm = true),

        // ---- 笔记与概念卡 ----
        AiToolSpec("notes.update", "笔记与概念卡", "update", setOf("id", "title", "explanation", "example", "confusion", "nodeId"), setOf("id")),
        AiToolSpec("notes.create", "笔记与概念卡", "create", setOf("title", "explanation", "example", "confusion", "nodeId"), setOf("title")),
        AiToolSpec("notes.delete", "笔记与概念卡", "delete", setOf("id"), setOf("id"), confirm = true),
        AiToolSpec("tasknotes.update", "任务笔记", "update", setOf("taskId", "note"), setOf("taskId", "note")),

        // ---- 书架 ----
        AiToolSpec("bookmark.update", "书架与资料", "update", setOf("nodeId", "sectionIndex", "locator", "nextExercise", "passage", "vocabulary"), setOf("nodeId")),

        // ---- 错题与复习 ----
        AiToolSpec("wrong.update", "错题与复习", "update", setOf("id", "nodeId", "errorTypes", "baseDifficulty", "personalDifficulty", "method", "reason"), setOf("id")),
        AiToolSpec("wrong.restore", "错题与复习", "update", setOf("id", "reason"), setOf("id")),
        AiToolSpec("wrong.archive", "错题与复习", "update", setOf("id", "reason"), setOf("id")),
        AiToolSpec("review.basket", "错题与复习", "update", setOf("wrongId", "add", "day"), setOf("wrongId")),

        // ---- 任务 ----
        AiToolSpec("tasks.create", "任务与全程计划", "create", setOf("nodeId", "date", "title", "minutes", "kind", "startMinute"), setOf("nodeId", "date")),
        AiToolSpec("tasks.update", "任务与全程计划", "update", setOf("taskId", "title", "minutes", "note", "date", "startMinute"), setOf("taskId")),
        AiToolSpec("tasks.remove", "任务与全程计划", "delete", setOf("taskId"), setOf("taskId"), confirm = true),
        AiToolSpec("task.move", "任务与全程计划", "update", setOf("taskId", "date", "startMinute", "minutes"), setOf("taskId", "date")),
        AiToolSpec("task.defer", "任务与全程计划", "update", setOf("taskId"), setOf("taskId")),
        AiToolSpec("task.replan", "任务与全程计划", "update", setOf("from", "to", "reason"), setOf("from"), confirm = true),

        // ---- 课表 ----
        AiToolSpec("timetable.add", "课表与挡期", "create", setOf("name", "dayOfWeek", "startMinute", "endMinute", "firstWeek", "lastWeek", "parity", "exactDate", "category"), setOf("name", "dayOfWeek", "startMinute", "endMinute")),
        AiToolSpec("timetable.update", "课表与挡期", "update", setOf("id", "name", "dayOfWeek", "startMinute", "endMinute", "firstWeek", "lastWeek", "parity", "exactDate", "category"), setOf("id")),
        AiToolSpec("timetable.remove", "课表与挡期", "delete", setOf("id"), setOf("id"), confirm = true),

        // ---- 成绩与纸书 ----
        AiToolSpec("score.correct", "作答与成绩", "update", setOf("taskId", "accuracy", "independence", "reason"), setOf("taskId", "accuracy", "independence", "reason")),
        AiToolSpec("paperresult.record", "纸书练习", "update", setOf("taskId", "number", "outcome"), setOf("taskId", "number", "outcome")),
        AiToolSpec("time.correct", "计时与专注", "update", setOf("taskId", "date", "minutes"), setOf("taskId", "date", "minutes")),

        // ---- 偏好 / 计时 ----
        AiToolSpec("prefs.update", "偏好与提醒", "update", setOf("dailyMinutes", "breakEnabled", "breakMinutes")),
        AiToolSpec("reminders.update", "偏好与提醒", "update", setOf("reminderHour", "remindersEnabled", "scheduleReminders", "rolloverNotify")),
        AiToolSpec("timer.start", "计时与专注", "update", setOf("taskId"), setOf("taskId")),
        AiToolSpec("timer.pause", "计时与专注", "update", setOf()),

        // ---- 备份交接 ----
        AiToolSpec("backup.prepare", "备份与恢复", "update", setOf("mode")),

        // ---- 撤回 ----
        AiToolSpec("undo.last", "操作记录", "undo", setOf("id"))
    )

    fun spec(tool: String): AiToolSpec? = specs.firstOrNull { it.name == tool }

    /** 从回复正文里取出受控块。没有块就是不执行，不会从自然语言推测操作。 */
    fun extract(text: String): List<AiActionCall> {
        val out = mutableListOf<AiActionCall>()
        var index = 0
        while (index < text.length && out.size < MAX_CALLS) {
            val open = text.indexOf("```$FENCE", index)
            if (open < 0) break
            val bodyStart = text.indexOf('\n', open).let { if (it < 0) return out else it + 1 }
            val end = text.indexOf("```", bodyStart)
            if (end < 0) break
            val body = text.substring(bodyStart, end).trim()
            index = end + 3
            runCatching { JsonParser.parseString(body) }.getOrNull()?.let { parsed ->
                when {
                    parsed.isJsonObject && parsed.asJsonObject.has("actions") ->
                        parsed.asJsonObject.getAsJsonArray("actions").forEach { item ->
                            if (item.isJsonObject && out.size < MAX_CALLS) toCall(item.asJsonObject)?.let { out += it }
                        }
                    parsed.isJsonObject -> toCall(parsed.asJsonObject)?.let { out += it }
                }
            }
        }
        return out
    }

    private fun toCall(o: JsonObject): AiActionCall? {
        val tool = o.get("tool")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        if (tool.isBlank()) return null
        val requestId = o.get("requestId")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val args = o.get("args")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
        return AiActionCall(tool, requestId, args, o.toString())
    }

    /** 未知工具、未知字段、缺字段、类型不对、参数过大都拒绝，且不写库。 */
    fun validate(call: AiActionCall): AiActionRejection? {
        val spec = spec(call.tool) ?: return AiActionRejection(call.tool, "没有这个操作（未知工具）")
        if (call.requestId.length > 80) return AiActionRejection(call.tool, "请求标识过长")
        val unknown = call.args.keySet() - spec.allow
        if (unknown.isNotEmpty()) return AiActionRejection(call.tool, "不允许的字段：${unknown.joinToString("、")}")
        val missing = spec.required.filter { !call.args.has(it) || call.args.get(it).isJsonNull }
        if (missing.isNotEmpty()) return AiActionRejection(call.tool, "缺少必要参数：${missing.joinToString("、")}")
        for ((key, value) in call.args.entrySet()) {
            // Only this typed adapter accepts an object, and every nested field is validated below.
            if (call.tool == "data.update" && key == "fields") continue
            val bad = when {
                value.isJsonNull -> "参数 $key 不能为空"
                value.isJsonPrimitive -> if (value.asJsonPrimitive.isString && value.asString.length > MAX_ARG_CHARS) "参数 $key 过长" else null
                value.isJsonArray -> {
                    val arr = value.asJsonArray
                    when {
                        arr.size() > MAX_ARRAY -> "参数 $key 条目过多"
                        arr.any { !it.isJsonPrimitive || !it.asJsonPrimitive.isString } -> "参数 $key 只能是文字列表"
                        arr.any { it.asString.length > MAX_ARG_CHARS } -> "参数 $key 有过长条目"
                        else -> null
                    }
                }
                else -> "参数 $key 不能是嵌套对象"
            }
            if (bad != null) return AiActionRejection(call.tool, bad)
        }
        fun intArg(key: String, range: IntRange): String? {
            val el = call.args.get(key) ?: return null
            if (el.isJsonPrimitive && el.asJsonPrimitive.isString) return "$key 应为整数"
            val n = el.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asInt ?: return "$key 应为整数"
            return if (n in range) null else "$key 应在 ${range.first}–${range.last}"
        }
        fun boolArg(key: String): String? {
            val el = call.args.get(key) ?: return null
            return if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) null else "$key 应为 true/false"
        }
        val numeric = when (call.tool) {
            "task.move", "tasks.update", "tasks.create" -> listOf("startMinute" to 0..1439, "minutes" to TaskLimits.MIN..TaskLimits.MAX)
            "time.correct" -> listOf("minutes" to 0..1440)
            "score.correct" -> listOf("accuracy" to 0..100, "independence" to 0..3)
            "wrong.update" -> listOf("baseDifficulty" to 0..5, "personalDifficulty" to 0..5)
            "bookmark.update" -> listOf("sectionIndex" to 0..99)
            "prefs.update" -> listOf("dailyMinutes" to 20..600, "breakMinutes" to 5..240)
            "reminders.update" -> listOf("reminderHour" to 0..23)
            "timetable.add", "timetable.update" -> listOf(
                "dayOfWeek" to 1..7, "startMinute" to 0..1439, "endMinute" to 1..1440,
                "firstWeek" to 1..30, "lastWeek" to 1..30, "parity" to 0..2
            )
            "paperresult.record" -> listOf("number" to 1..200)
            "tasks.query", "wrong.query", "notes.query", "tasknotes.query", "books.query", "records.query", "data.query" -> listOf("limit" to QUERY_LIMIT)
            else -> emptyList()
        }
        numeric.forEach { (key, range) -> intArg(key, range)?.let { return AiActionRejection(call.tool, it) } }
        listOf("remindersEnabled", "scheduleReminders", "rolloverNotify", "add", "breakEnabled", "create").forEach { key ->
            if (call.args.has(key)) boolArg(key)?.let { return AiActionRejection(call.tool, it) }
        }
        if (call.tool == "notes.update" && (call.args.keySet() - "id").isEmpty()) {
            return AiActionRejection(call.tool, "没有要修改的字段")
        }
        if (call.tool == "tasks.update" && (call.args.keySet() - "taskId").isEmpty()) {
            return AiActionRejection(call.tool, "没有要修改的字段")
        }
        if (call.tool == "tasknotes.update" && call.args.str("note").orEmpty().length > 4000) {
            return AiActionRejection(call.tool, "笔记超过 4000 字，请分段保存")
        }
        if (call.tool == "paperresult.record") {
            val outcome = call.args.str("outcome").orEmpty()
            if (outcome !in setOf("对", "错", "半对")) return AiActionRejection(call.tool, "结果只能是 对/错/半对")
        }
        if (call.tool == "backup.prepare") {
            val mode = call.args.str("mode") ?: "export"
            if (mode !in setOf("export", "restore")) return AiActionRejection(call.tool, "备份动作只能是 export 或 restore")
        }
        if (call.tool.startsWith("data.") && !(call.tool == "data.query" && !call.args.has("type"))) {
            AiLocalData.validate(call)?.let { return AiActionRejection(call.tool, it) }
        }
        return null
    }

    /** 给提示词用的工具清单，和注册表保持同一来源；测试会核对两者不脱节。 */
    fun promptCatalog(): String = specs.joinToString("\n") { spec ->
        val args = if (spec.allow.isEmpty()) "无参数" else spec.allow.joinToString(", ")
        val required = if (spec.required.isEmpty()) "" else "；必须给 ${spec.required.joinToString("、")}"
        val limit = if (spec.allow.contains("limit"))
            "；limit 取 ${QUERY_LIMIT.first}–${QUERY_LIMIT.last}，省略时默认 ${defaultLimitOf(spec.name)} 条" else ""
        "- ${spec.name}（${spec.domain}·${spec.action}）参数：$args$required$limit${if (spec.confirm) "；需确认" else ""}"
    } + "\n本地数据工具说明：data.query 不传 type 查询能力清单；修改用 data.update，fields 为下列字段对象，未列字段禁止写入；" +
        "删除用 data.delete。先查询真实 id，创建新记录需 create=true 与不冲突的新 id。所有新数据修改先预览确认。\n" +
        "查询条数统一规则：所有查询工具的 limit 只能是 ${QUERY_LIMIT.first}–${QUERY_LIMIT.last}（例如 ${QUERY_LIMIT.first}、${QUERY_LIMIT.last}），" +
        "超出范围会被直接拒绝且不会写入；省略 limit 时按各工具默认条数返回，不要自己假设更大上限。\n" +
        "局部保护规则：用户点名要保护的对象或字段（例如“第一条不要动”“解释不要动”）时，只能改其余对象与字段；" +
        "用户说“其它内容保持不变”时，fields 里只放用户点名的字段。\n" + AiLocalData.catalog()

    /**
     * 每个工具的“目标标识”参数名。局部保护按它判断这次操作打到了哪一条记录。
     * 返回 null 表示这个工具不指向既有记录（例如新建）。
     */
    fun targetKeyOf(tool: String): String? = when (tool) {
        "notes.update", "notes.delete", "data.update", "data.delete",
        "wrong.update", "wrong.restore", "wrong.archive",
        "timetable.update", "timetable.remove", "undo.last" -> "id"
        "tasks.update", "tasks.remove", "task.move", "task.defer", "tasknotes.update",
        "score.correct", "paperresult.record", "time.correct", "timer.start" -> "taskId"
        "review.basket" -> "wrongId"
        "bookmark.update" -> "nodeId"
        else -> null
    }

    /** 这次调用真正会写入的字段名（不含目标标识和 create 标记）。 */
    fun writtenFieldKeysOf(call: AiActionCall): Set<String> = when (call.tool) {
        "data.update" -> call.args.get("fields")?.takeIf { it.isJsonObject }?.asJsonObject?.keySet()?.toSet().orEmpty()
        else -> call.args.keySet() - setOfNotNull(targetKeyOf(call.tool), "create")
    }

    fun argsOf(call: AiActionCall): String = call.args.toString()
}

/** 本地执行结果。成功必须来自真实读回，失败要说清是哪一步。 */
data class AiActionOutcome(
    val ok: Boolean,
    val summary: String,
    val detail: String = "",
    val entityIds: List<String> = emptyList(),
    val needsConfirm: Boolean = false,
    val undoable: Boolean = false
)

/**
 * 一次操作的持久化记录。每次操作单独一行（A05），索引用只含短字段的列表。
 * 状态独立于聊天回复；待确认、执行中、成功、失败、取消、已撤回都可重开后查询。
 */
/**
 * 2026-11-02（A29）：同一条操作上「确认」与「取消」只能有一个终态。
 * 已经执行完（DONE）的操作不能被旧取消状态改写；
 * 这里只做判定，写入必须在事务里做，保证判定与写入同源。
 */
object AiActionTerminal {
    /** 只有还在等待确认的操作可以取消。 */
    fun cancellable(record: AiActionRecord): Boolean =
        record.status == AiActionRecord.PREVIEW || record.status == AiActionRecord.STALE

    /**
     * 可以取消时返回取消后的记录；已经执行或已撤销时返回 null，表示不写。
     * 返回 null 就是"后到的取消不能覆盖先到的执行"。
     */
    fun cancelIfPending(record: AiActionRecord): AiActionRecord? =
        if (cancellable(record)) record.copy(status = AiActionRecord.CANCELLED, summary = "已取消，没有改动任何数据") else null
}

data class AiActionRecord(
    val id: String,
    val requestId: String,
    val tool: String,
    val request: String,
    val status: String = "pending",
    val summary: String = "",
    val detail: String = "",
    val before: String = "",
    val after: String = "",
    val entityIds: List<String> = emptyList(),
    val sessionId: String = "",
    val messageId: String = "",
    val round: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val confirmedAt: Long = 0,
    val undoneAt: Long = 0,
    val reason: String = "",
    val undoable: Boolean = false,
    /** 预览时的对象与版本指纹；确认前后不一致就不能按旧差异执行。 */
    val previewFingerprint: String = "",
    /** before/after 因过大被截断时，不允许声称可安全撤回。 */
    val truncated: Boolean = false
) {
    val settled: Boolean get() = status in setOf(DONE, FAILED, CANCELLED, REVERTED, STALE)

    companion object {
        const val PENDING = "pending"
        const val RUNNING = "running"
        const val DONE = "done"
        const val FAILED = "failed"
        const val PREVIEW = "preview"
        const val STALE = "stale"
        const val CANCELLED = "cancelled"
        const val REVERTED = "reverted"
        const val PARTIAL = "partial"
    }
}

/** 索引只保存展示所需短字段；长 before/after 不进入索引行。 */
data class AiActionIndexEntry(
    val id: String,
    val requestId: String,
    val tool: String,
    val status: String,
    val at: Long,
    val summary: String
)

fun StudySnapshot.aiActionIndex(): List<AiActionIndexEntry> =
    record<List<AiActionIndexEntry>>("ai-action-index").orEmpty()

/**
 * 2.0.6 写的记录没有 undoable / previewFingerprint / truncated / round。
 * Gson 反射构造时会把缺的 String 字段留成 null，Kotlin 非空参数在 copy()
 * 里立刻 NPE——升级到 2.0.7 时整个启动事务因此回滚，旧日志永远迁不出来。
 * 这里用全可空 DTO 兜住旧字段，再补默认值，绝不假设旧行一定有新字段。
 */
private data class LegacyAiAction(
    val id: String? = null,
    val requestId: String? = null,
    val tool: String? = null,
    val request: String? = null,
    val status: String? = null,
    val summary: String? = null,
    val detail: String? = null,
    val before: String? = null,
    val after: String? = null,
    val entityIds: List<String>? = null,
    val sessionId: String? = null,
    val messageId: String? = null,
    val round: Int? = null,
    val createdAt: Long? = null,
    val confirmedAt: Long? = null,
    val undoneAt: Long? = null,
    val reason: String? = null,
    val undoable: Boolean? = null,
    val previewFingerprint: String? = null,
    val truncated: Boolean? = null
) {
    fun toRecord(): AiActionRecord {
        val st = status?.takeIf { it.isNotBlank() } ?: AiActionRecord.DONE
        val undone = undoneAt ?: 0L
        // 2.0.6 没有这个标记；当时能撤回的就是“已成功、没撤过、留有 before”的记录。
        val canUndo = undoable ?: (st == AiActionRecord.DONE && undone == 0L && !before.isNullOrBlank())
        return AiActionRecord(
            id = id.orEmpty(),
            requestId = requestId.orEmpty(),
            tool = tool.orEmpty(),
            request = request.orEmpty(),
            status = st,
            summary = summary.orEmpty(),
            detail = detail.orEmpty(),
            before = before.orEmpty(),
            after = after.orEmpty(),
            entityIds = entityIds.orEmpty(),
            sessionId = sessionId.orEmpty(),
            messageId = messageId.orEmpty(),
            round = round ?: 0,
            createdAt = createdAt ?: 0L,
            confirmedAt = confirmedAt ?: 0L,
            undoneAt = undone,
            reason = reason.orEmpty(),
            undoable = canUndo,
            previewFingerprint = previewFingerprint.orEmpty(),
            truncated = truncated ?: false
        )
    }
}

/**
 * 兼容 2.0.6 的单行列表；迁移后 `ai-actions` 会被删除。
 * 先按全可空形状解析再补默认值，旧行缺字段也不会让启动失败。
 */
fun StudySnapshot.aiLegacyActions(): List<AiActionRecord> =
    record<List<LegacyAiAction>>("ai-actions").orEmpty().map { it.toRecord() }

fun StudySnapshot.aiAction(id: String): AiActionRecord? = record("ai-action:$id")

/** 按时间倒序读取有界列表：逐条读记录行，索引缺失时回退旧列表。 */
fun StudySnapshot.aiActions(): List<AiActionRecord> {
    val index = aiActionIndex()
    if (index.isNotEmpty()) return index.mapNotNull { aiAction(it.id) }
    return aiLegacyActions().sortedByDescending { it.createdAt }
}

fun StudySnapshot.aiActionByRequest(requestId: String): AiActionRecord? {
    if (requestId.isBlank()) return null
    return record<String>("ai-action-req:$requestId")?.let { aiAction(it) }
}

fun JsonObject.str(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString
fun JsonObject.int(key: String): Int? = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asInt
fun JsonObject.bool(key: String): Boolean? = get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean
fun JsonObject.stringList(key: String): List<String>? = get(key)?.takeIf { it.isJsonArray }?.asJsonArray?.map { it.asString }


/**
 * 2026-11-02（A31）：领域词表与工具归属。
 *
 * 用户原话点名了哪些领域、某个写工具属于哪个领域，都用这一份定义。
 * 之前领域判定只写在材料轮的 [AiAuthPolicy.permitsMaterialWrite] 里，
 * 而且没有材料时第一行就放行 —— 普通文字轮的跨领域写入没人拦：
 * 用户只要求改生词释义，模型发出合法的 reminders.update 也能真的写进设置。
 */
object AiDomains {
    /** 领域关键词。命中即表示用户点名了这个领域。 */
    val keywords: Map<String, Regex> = linkedMapOf(
        "timetable" to Regex("课表|课程|挡期"),
        "notes" to Regex("概念卡|(?<!任务)笔记"),
        "tasknotes" to Regex("任务笔记"),
        "tasks" to Regex("任务(?!笔记)|(?<!课)计划"),
        "wrong" to Regex("错题"),
        "vocab" to Regex("生词|单词"),
        "bookmark" to Regex("书签"),
        "score" to Regex("成绩|分数"),
        "timer" to Regex("计时"),
        "reminders" to Regex("提醒")
    )

    /**
     * 写工具属于哪个领域。
     * null = 这个工具不写学习数据领域（撤回、备份准备等），不受领域关卡限制。
     */
    fun writeDomainOf(call: AiActionCall): String? = when (call.tool) {
        "timetable.add", "timetable.update", "timetable.remove" -> "timetable"
        "notes.create", "notes.update", "notes.delete" -> "notes"
        "tasknotes.update" -> "tasknotes"
        "tasks.create", "tasks.update", "tasks.remove", "task.move", "task.defer", "task.replan" -> "tasks"
        "wrong.update", "wrong.restore", "wrong.archive", "review.basket" -> "wrong"
        "bookmark.update" -> "bookmark"
        "score.correct", "paperresult.record" -> "score"
        "time.correct", "timer.start", "timer.pause" -> "timer"
        "reminders.update" -> "reminders"
        "data.update", "data.delete" -> when (call.args.str("type")) {
            "vocab" -> "vocab"
            "wrongcontent" -> "wrong"
            else -> null
        }
        else -> null
    }

    /** 用户原话点名了哪些领域。没点名就是空集 —— 那时不额外收紧，只走原有规则。 */
    fun requestedDomains(utterance: String): Set<String> {
        if (utterance.isBlank()) return emptySet()
        return keywords.filterValues { it.containsMatchIn(utterance) }.keys
    }

    /** 给用户看的领域名。 */
    fun label(domain: String): String = when (domain) {
        "timetable" -> "课表与挡期"
        "notes" -> "笔记与概念卡"
        "tasknotes" -> "任务笔记"
        "tasks" -> "任务与计划"
        "wrong" -> "错题与复习"
        "vocab" -> "生词与单词"
        "bookmark" -> "书签与资料"
        "score" -> "成绩与纸书"
        "timer" -> "计时与专注"
        "reminders" -> "提醒设置"
        else -> domain
    }
}

/**
 * A06：从用户原话推导本轮授权。模型和材料都不能扩大这个范围。
 *
 * RAI01：整轮只读与局部保护分开判断。
 * - 整轮只读（“只分析，不修改任何记录”“先别执行”“不用改了”）→ 写工具一律被拒。
 * - 局部保护（“第一条不要动”“解释不要动”）→ 只挡这些对象/字段，其余照用户要求改。
 * 两种判断都不能被句子里出现的“修改”关键词顶掉。
 */
object AiAuthPolicy {
    /** 避免把“错题记录”“修改记录”“空调”“换算”等名词当成写入指令。 */
    private val writeVerbs = Regex(
        "修改|更改|改(?:成|为|一下|动|掉|这|那|第|标题|名字|名称|释义|内容|时间|成绩|记录|课表|课程|任务|计划|笔记|错题)|移动|挪|延期|推迟|删除|删掉|移除|新建|新增|创建|添加|加入|录入|写入|保存|记录(?:一下|下来|为|到|成绩|用时|结果|进度|本次|这次)|更正|标记|归档|放回|重排|安排|恢复|导入|调整|调(?:一下|到|成|为|高|低|后|前)|换(?:成|到|为|一个|掉|这|那|第)|撤回|撤销|启动|开始计时|暂停|开启|关闭|更新"
    )

    /** 带了图片或材料时，用户必须点名要动的对象，才可能写入。 */
    private val materialWriteTarget = Regex("记录|数据|笔记|概念卡|生词|单词|错题|错题本|错题记录|课表|课程|任务|计划|提醒|计时|成绩|分数|书签|标题|释义|撤回|撤销")

    /** 纯询问（“怎么改”“要不要删”）不是执行要求。 */
    private val adviceOnly = Regex("如何|怎么|怎样|是否|能否|可不可以|需不需要|要不要|建议|后果")
    private val readClause = Regex("^(?:(?:请|麻烦|帮我|请帮我|先|给我|帮忙)\\s*)*(?:识别|提取|检查|解释|理解|分析|总结|查看|看看|看一下|阅读|读出|朗读|复述|翻译|描述)")
    private val materialDescription = Regex("^(?:图片|图中|图里|材料|课表截图|截图|这张图|这份材料)")
    private val clauseBreak = Regex("[，,。；;！？!?\\n]|并且|然后|同时|并")

    private fun requestedClauses(text: String, hasMaterials: Boolean): List<String> =
        clauseBreak.split(AiScopeParser.writableText(text)).map { it.trim() }.filter { clause ->
            clause.isNotBlank() && !readClause.containsMatchIn(clause) &&
                !(hasMaterials && materialDescription.containsMatchIn(clause))
        }

    /** 材料轮的写权限必须由同一条用户原话同时点名领域与动作；不明或跨领域操作拒绝。 */
    fun permitsMaterialWrite(call: AiActionCall, auth: AiAuth): Boolean {
        if (!auth.hasMaterials) return true
        val spec = AiProtocol.spec(call.tool) ?: return false
        if (spec.action == "query") return true
        if (auth.readOnly || auth.utterance.isBlank() || adviceOnly.containsMatchIn(auth.utterance)) return false
        val create = Regex("新建|新增|创建|添加|加入|导入|录入|写入|保存")
        val update = Regex("修改|更改|改(?:成|为|一下|动|掉|这|那|第|标题|名字|名称|释义|内容|时间|成绩|记录|课表|课程|任务|计划|笔记|错题)|更新|更正|调整|调(?:一下|到|成|为|高|低|后|前)|换(?:成|到|为|一个|掉|这|那|第)")
        val delete = Regex("删除|删掉|移除")
        val undo = Regex("撤回|撤销")
        // 材料轮比领域关卡更严：同一条子句必须同时点名领域与动作。
        val verb = when (call.tool) {
            "timetable.add" -> create
            "timetable.update" -> update
            "timetable.remove" -> delete
            "notes.create" -> create
            "notes.update" -> update
            "notes.delete" -> delete
            "tasknotes.update" -> update
            "tasks.create" -> create
            "tasks.update" -> update
            "tasks.remove" -> delete
            "task.move" -> Regex("移动|挪|改到|调到|换到")
            "task.defer" -> Regex("延期|推迟")
            "task.replan" -> Regex("重排|重新安排")
            "wrong.update" -> update
            "wrong.restore" -> Regex("恢复|放回")
            "wrong.archive" -> Regex("归档")
            "bookmark.update" -> Regex(update.pattern + "|移动|挪")
            "score.correct" -> update
            "time.correct" -> update
            "timer.start" -> Regex("开始|启动")
            "timer.pause" -> Regex("暂停|停止")
            "reminders.update" -> Regex(update.pattern + "|开启|关闭")
            "undo.last" -> undo
            "data.update", "data.delete" -> when (call.args.str("type")) {
                "vocab", "wrongcontent" ->
                    if (call.tool == "data.delete") delete else if (call.args.bool("create") == true) create else update
                else -> return false
            }
            else -> return false
        }
        val domain = if (call.tool == "undo.last") "undo" else (AiDomains.writeDomainOf(call) ?: return false)
        return requestedClauses(auth.utterance, true).any { clause ->
            if (!verb.containsMatchIn(clause)) return@any false
            if (domain == "undo") return@any true
            val mentionedDomains = AiDomains.keywords.filterValues { it.containsMatchIn(clause) }.keys
            mentionedDomains == setOf(domain)
        }
    }

    /**
     * 2026-11-02（A31）：执行层的**领域关卡**。
     *
     * 用户在原话里点名了领域时，只能改这些领域；模型不能顺带改别的领域。
     * 例如"只改生词释义"这一轮，reminders.update（改真实提醒设置）必须被拒绝。
     *
     * 用户没有点名任何领域时不额外收紧 —— 只读判定、对象限制、确认与撤回规则照旧。
     */
    fun permitsDomainWrite(call: AiActionCall, auth: AiAuth): Boolean {
        val spec = AiProtocol.spec(call.tool) ?: return false
        if (spec.action == "query") return true
        if (auth.readOnly) return false
        if (call.tool == "backup.prepare") return true
        val domain = AiDomains.writeDomainOf(call) ?: return true
        val requested = AiDomains.requestedDomains(auth.utterance)
        if (requested.isEmpty()) return true
        return domain in requested
    }

    /** 领域关卡的拒绝说明：说清用户点名了什么、模型想改什么。 */
    fun domainWriteRejection(call: AiActionCall, auth: AiAuth): String {
        val domain = AiDomains.writeDomainOf(call) ?: return "这一轮没有授权这个操作"
        val requested = AiDomains.requestedDomains(auth.utterance)
        return "这一轮用户点名的是${requested.joinToString("、") { AiDomains.label(it) }}，" +
            "不能顺带改${AiDomains.label(domain)}；请只执行用户明确要求的部分。"
    }

    fun of(text: String, hasMaterials: Boolean = false): AiAuth {
        val t = text.trim()
        if (t.isBlank()) return AiAuth.readOnly("这条消息只有材料，没有明确的操作要求", hasMaterials)
        val analysis = AiScopeParser.analyze(t)
        if (analysis.readOnly) return AiAuth.readOnly(analysis.reason, hasMaterials)
        // 授权只依据用户原话的肯定操作，材料内容和询问修改建议都不能授予写入权。
        val requested = AiScopeParser.writableText(t)
        // 材料只读子句中的“修改记录”“删除课程”等是待识别内容，不能当成操作要求。
        // 后续独立子句如“并添加到课表”仍可表达用户的明确写入意图。
        val writeClauses = requestedClauses(t, hasMaterials)
        val write = !adviceOnly.containsMatchIn(requested) && writeClauses.any { clause ->
            writeVerbs.containsMatchIn(clause) && (!hasMaterials || materialWriteTarget.containsMatchIn(clause))
        }
        return if (!write) AiAuth(true, "没有明确要求修改学习数据", hasMaterials, analysis.scope, utterance = t)
        else AiAuth(false, "", hasMaterials, analysis.scope, utterance = t)
    }
}

/** A01：把本地真实结果交回模型。裁剪到有界长度，不把整库塞进上下文。 */
fun toolResultMessage(records: List<AiActionRecord>, perRecord: Int = 1200, total: Int = 6000): String {
    if (records.isEmpty()) return "<本地执行结果>没有操作</本地执行结果>"
    val body = buildString {
        appendLine("<本地执行结果>")
        records.forEachIndexed { i, r ->
            appendLine("${i + 1}) ${r.tool} · ${statusLabel(r.status)} · ${r.summary}")
            if (r.detail.isNotBlank()) appendLine(r.detail.take(perRecord))
            if (r.status == AiActionRecord.PREVIEW) appendLine("（这一条还在等用户确认，不能说已经完成）")
            if (r.status == AiActionRecord.FAILED) appendLine("（这一条没有执行，不要当成完成）")
        }
        appendLine("</本地执行结果>")
        appendLine("这些是 App 本地的真实结果，只能据此回答；不要重复已成功的操作，也不要把待确认或失败说成完成。")
    }
    return body.take(total)
}

fun statusLabel(status: String): String = when (status) {
    AiActionRecord.DONE -> "成功"
    AiActionRecord.PREVIEW -> "待确认"
    AiActionRecord.STALE -> "数据已变化，待重新确认"
    AiActionRecord.FAILED -> "失败"
    AiActionRecord.CANCELLED -> "已取消"
    AiActionRecord.REVERTED -> "已撤回"
    AiActionRecord.RUNNING -> "执行中"
    else -> status
}
