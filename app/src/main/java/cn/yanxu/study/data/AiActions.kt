package cn.yanxu.study.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * F10：模型与本地执行层之间的结构化操作协议。
 *
 * 模型只在回复里给出受控的 JSON 块，本地解析、校验工具名/字段/类型后才执行；
 * 不扫描“已完成”之类的自然语言，也不接受任意 SQL、文件路径或代码。
 * 材料（PDF/图片/OCR/笔记引用）里的文字即使长得像操作指令，也只会被当作材料，
 * 因为只有本协议块能进入执行层，而协议块来自模型回复，不是材料正文。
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

data class AiActionRejection(val tool: String, val reason: String)

object AiProtocol {
    const val FENCE = "yanxu-action"
    const val MAX_CALLS = 6
    private const val MAX_ARG_CHARS = 2000
    private const val MAX_ARRAY = 20

    val specs: List<AiToolSpec> = listOf(
        AiToolSpec("tasks.query", "任务与全程计划", "query", setOf("date", "from", "to", "nodeId", "status", "limit")),
        AiToolSpec("timetable.query", "课表与挡期", "query", setOf("from", "to")),
        AiToolSpec("wrong.query", "错题与复习", "query", setOf("nodeId", "status", "dueBefore", "query", "limit")),
        AiToolSpec("notes.query", "笔记与概念卡", "query", setOf("query", "limit")),
        AiToolSpec("books.query", "书架与资料", "query", setOf("nodeId", "limit")),
        AiToolSpec("records.query", "作答与学习记录", "query", setOf("from", "to", "limit")),
        AiToolSpec("prefs.query", "偏好与提醒", "query", setOf()),
        AiToolSpec("backup.status", "备份与恢复", "query", setOf()),

        AiToolSpec("notes.update", "笔记与概念卡", "update", setOf("id", "title", "explanation", "example", "confusion", "nodeId"), setOf("id")),
        AiToolSpec("notes.create", "笔记与概念卡", "create", setOf("title", "explanation", "example", "confusion", "nodeId"), setOf("title")),
        AiToolSpec("notes.delete", "笔记与概念卡", "delete", setOf("id"), setOf("id"), confirm = true),
        AiToolSpec("bookmark.update", "书架与资料", "update", setOf("nodeId", "sectionIndex", "locator", "nextExercise", "passage", "vocabulary"), setOf("nodeId")),
        AiToolSpec("wrong.update", "错题与复习", "update", setOf("id", "nodeId", "errorTypes", "baseDifficulty", "personalDifficulty", "method", "reason"), setOf("id")),
        AiToolSpec("wrong.restore", "错题与复习", "update", setOf("id", "reason"), setOf("id")),
        AiToolSpec("wrong.archive", "错题与复习", "update", setOf("id", "reason"), setOf("id")),
        AiToolSpec("task.move", "任务与全程计划", "update", setOf("taskId", "date", "startMinute", "minutes"), setOf("taskId", "date")),
        AiToolSpec("task.defer", "任务与全程计划", "update", setOf("taskId"), setOf("taskId")),
        AiToolSpec("task.replan", "任务与全程计划", "update", setOf("from", "to", "reason"), setOf("from"), confirm = true),
        AiToolSpec("score.correct", "作答与成绩", "update", setOf("taskId", "accuracy", "independence", "reason"), setOf("taskId", "accuracy", "independence", "reason")),
        AiToolSpec("time.correct", "计时与专注", "update", setOf("taskId", "date", "minutes"), setOf("taskId", "date", "minutes")),
        AiToolSpec("prefs.update", "偏好与提醒", "update", setOf("dailyMinutes", "breakEnabled", "breakMinutes")),
        AiToolSpec("timer.start", "计时与专注", "update", setOf("taskId"), setOf("taskId")),
        AiToolSpec("timer.pause", "计时与专注", "update", setOf()),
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
        // 数字字段单独校验范围，避免把 -1 或 9999 当成合法参数写进业务。
        fun intArg(key: String, range: IntRange): String? {
            val el = call.args.get(key) ?: return null
            val n = if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) el.asInt else null
                ?: return "$key 应为整数"
            return if (n in range) null else "$key 应在 ${range.first}–${range.last}"
        }
        val numeric = when (call.tool) {
            "task.move" -> listOf("startMinute" to 0..1439, "minutes" to TaskLimits.MIN..TaskLimits.MAX)
            "time.correct" -> listOf("minutes" to 0..1440)
            "score.correct" -> listOf("accuracy" to 0..100, "independence" to 0..3)
            "wrong.update" -> listOf("baseDifficulty" to 0..5, "personalDifficulty" to 0..5)
            "bookmark.update" -> listOf("sectionIndex" to 0..99)
            "prefs.update" -> listOf("dailyMinutes" to 20..600, "breakMinutes" to 5..240)
            "tasks.query", "wrong.query", "notes.query", "books.query", "records.query" -> listOf("limit" to 1..50)
            else -> emptyList()
        }
        numeric.forEach { (key, range) -> intArg(key, range)?.let { return AiActionRejection(call.tool, it) } }
        if (call.tool == "notes.update") {
            val fields = call.args.keySet() - "id"
            if (fields.isEmpty()) return AiActionRejection(call.tool, "没有要修改的字段")
        }
        return null
    }

    /** 给提示词用的工具清单，和注册表保持同一来源；测试会核对两者不脱节。 */
    fun promptCatalog(): String = specs.joinToString("\n") { spec ->
        val args = if (spec.allow.isEmpty()) "无参数" else spec.allow.joinToString(", ")
        "- ${spec.name}（${spec.domain}·${spec.action}）参数：$args${if (spec.confirm) "；需确认" else ""}"
    }

    fun argsOf(call: AiActionCall): String = call.args.toString()
}

/** 本地执行结果。成功必须来自真实读回，失败要说清是哪一步。 */
data class AiActionOutcome(
    val ok: Boolean,
    val summary: String,
    val detail: String = "",
    val entityIds: List<String> = emptyList(),
    val needsConfirm: Boolean = false
)

/** 一次操作的持久化记录。状态独立于聊天回复，重启后仍能撤回。 */
data class AiActionRecord(
    val id: String,
    val requestId: String,
    val tool: String,
    val request: String,
    val status: String = "done",
    val summary: String = "",
    val detail: String = "",
    val before: String = "",
    val after: String = "",
    val entityIds: List<String> = emptyList(),
    val sessionId: String = "",
    val messageId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val confirmedAt: Long = 0,
    val undoneAt: Long = 0,
    val reason: String = ""
) {
    companion object {
        const val DONE = "done"
        const val FAILED = "failed"
        const val PREVIEW = "preview"
        const val CANCELLED = "cancelled"
        const val REVERTED = "reverted"
        const val PARTIAL = "partial"
    }
}

fun StudySnapshot.aiActions(): List<AiActionRecord> =
    record<List<AiActionRecord>>("ai-actions").orEmpty().sortedByDescending { it.createdAt }

fun StudySnapshot.aiAction(id: String): AiActionRecord? = aiActions().firstOrNull { it.id == id }

/** 同一 requestId 只执行一次：重试、双击、超时重发都不会写第二遍。 */
fun StudySnapshot.aiActionByRequest(requestId: String): AiActionRecord? =
    if (requestId.isBlank()) null else aiActions().firstOrNull { it.requestId == requestId }

fun JsonObject.str(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString
fun JsonObject.int(key: String): Int? = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asInt
fun JsonObject.bool(key: String): Boolean? = get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean
fun JsonObject.stringList(key: String): List<String>? =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray?.map { it.asString }
