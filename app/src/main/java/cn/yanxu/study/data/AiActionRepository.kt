package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.OwnedBooks
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.WrongTags
import cn.yanxu.study.engine.synthesizedWrongMeta
import cn.yanxu.study.engine.courseActiveOn
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.LocalDate
import java.util.UUID

/** 计时只能在有前台服务的环境里操作；仓库层拿不到时如实说明，不假装已经暂停。 */
interface AiTimerBridge {
    fun currentTaskId(): String?
    suspend fun start(taskId: String): String
    suspend fun pause(): String
}

/**
 * F10 执行层。所有写入都走现有领域入口（排程、移动、延期、成绩更正、错题归档、书签），
 * 不另建一套 AI 专用状态机，也不直接写库绕开 UI 已有的校验。
 * 每次真正执行前后都保存可核对记录，撤回按字段比较，不用整库快照覆盖后续编辑。
 */
suspend fun Repository.runAiAction(
    call: AiActionCall,
    sessionId: String,
    messageId: String,
    index: Int = 0,
    confirmed: Boolean = false,
    timer: AiTimerBridge? = null
): AiActionRecord {
    val rejection = AiProtocol.validate(call)
    if (rejection != null) {
        return saveAiRecord(AiActionRecord(
            id = UUID.randomUUID().toString(), requestId = requestIdOf(call, sessionId, messageId, index),
            tool = call.tool, request = call.raw, status = AiActionRecord.FAILED,
            summary = "没有执行：${rejection.reason}", detail = rejection.reason,
            sessionId = sessionId, messageId = messageId
        ))
    }
    val requestId = requestIdOf(call, sessionId, messageId, index)
    val existing = snapshot().aiActionByRequest(requestId)
    if (existing != null && existing.status in setOf(AiActionRecord.DONE, AiActionRecord.PREVIEW, AiActionRecord.PARTIAL, AiActionRecord.REVERTED)) {
        return existing.copy(summary = existing.summary + "（同一请求已处理过，没有重复执行）")
    }
    val spec = AiProtocol.spec(call.tool)!!
    // 批量/删除先给真实差异，确认前不写业务数据。
    if (spec.confirm && !confirmed) {
        val preview = previewOf(call)
        return saveAiRecord(AiActionRecord(
            id = UUID.randomUUID().toString(), requestId = requestId, tool = call.tool,
            request = call.raw, status = AiActionRecord.PREVIEW,
            summary = preview.summary, detail = preview.detail, before = preview.before,
            entityIds = preview.entityIds, sessionId = sessionId, messageId = messageId
        ))
    }
    val before = beforeOf(call)
    val outcome = try {
        db.withTransaction { dispatch(call, timer) }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AiActionOutcome(false, "没有执行成功：${e.message ?: "未知原因"}", e.message.orEmpty())
    }
    val after = if (outcome.ok) afterOf(call) else ""
    return saveAiRecord(AiActionRecord(
        id = UUID.randomUUID().toString(), requestId = requestId, tool = call.tool,
        request = call.raw, status = if (outcome.ok) AiActionRecord.DONE else AiActionRecord.FAILED,
        summary = outcome.summary, detail = outcome.detail, before = before, after = after,
        entityIds = outcome.entityIds, sessionId = sessionId, messageId = messageId,
        confirmedAt = if (confirmed) System.currentTimeMillis() else 0
    ))
}

/** 用户点“确认执行”：用同一条预览记录落盘，requestId 不变，不会重复生成第二批。 */
suspend fun Repository.confirmAiAction(id: String, timer: AiTimerBridge? = null): AiActionRecord {
    val record = snapshot().aiAction(id) ?: return failedRecord(id, "找不到这条待确认操作")
    if (record.status != AiActionRecord.PREVIEW) return record.copy(summary = "这条操作不需要再次确认")
    val call = runCatching { JsonParser.parseString(record.request).asJsonObject }.getOrNull()
        ?: return failedRecord(id, "这条操作的原始请求已损坏，没有执行")
    val args = call.get("args")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
    val confirmedCall = AiActionCall(record.tool, record.requestId, args, record.request)
    val rejection = AiProtocol.validate(confirmedCall)
    if (rejection != null) return failedRecord(id, rejection.reason)
    val before = beforeOf(confirmedCall)
    val outcome = try {
        db.withTransaction { dispatch(confirmedCall, timer) }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        AiActionOutcome(false, "没有执行成功：${e.message ?: "未知原因"}", e.message.orEmpty())
    }
    val after = if (outcome.ok) afterOf(confirmedCall) else ""
    val updated = record.copy(
        status = if (outcome.ok) AiActionRecord.DONE else AiActionRecord.FAILED,
        summary = outcome.summary, detail = outcome.detail, before = before, after = after,
        entityIds = outcome.entityIds.ifEmpty { record.entityIds }, confirmedAt = System.currentTimeMillis()
    )
    return saveAiRecord(updated)
}

suspend fun Repository.cancelAiAction(id: String): AiActionRecord {
    val record = snapshot().aiAction(id) ?: return failedRecord(id, "找不到这条待确认操作")
    if (record.status != AiActionRecord.PREVIEW) return record
    return saveAiRecord(record.copy(status = AiActionRecord.CANCELLED, summary = "已取消，没有改动任何数据"))
}

private fun failedRecord(id: String, reason: String) = AiActionRecord(
    id = id, requestId = "", tool = "", request = "", status = AiActionRecord.FAILED,
    summary = "没有执行：$reason", detail = reason
)

private fun requestIdOf(call: AiActionCall, sessionId: String, messageId: String, index: Int): String =
    call.requestId.ifBlank { "auto:$sessionId:$messageId:$index" }

private suspend fun Repository.saveAiRecord(record: AiActionRecord): AiActionRecord = db.withTransaction {
    // 同一条记录再次写入时必须替换旧行（确认、撤回都会更新同一条），不能留下两份状态。
    val list = snapshot().aiActions().filterNot {
        it.id == record.id || (record.requestId.isNotBlank() && it.requestId == record.requestId)
    }
    putRecord("ai-actions", (list + record).sortedByDescending { it.createdAt }.take(200))
    record
}

private data class Preview(val summary: String, val detail: String = "", val before: String = "", val entityIds: List<String> = emptyList())

/** 确认前的只读差异。 */
private suspend fun Repository.previewOf(call: AiActionCall): Preview {
    return when (call.tool) {
        "task.replan" -> {
            val from = runCatching { LocalDate.parse(call.args.str("from")) }.getOrNull()
            if (from == null) Preview("没有执行：日期格式应为 YYYY-MM-DD") else {
                val text = previewShift(from)
                Preview("这次重排会改动未开始的任务；下面是写入前的投影，确认后才提交整批。", text.take(4000))
            }
        }
        "notes.delete" -> {
            val card = snapshot().conceptCards().firstOrNull { it.id == call.args.str("id") }
            if (card == null) Preview("没有执行：找不到这张概念卡")
            else Preview("将删除概念卡「${card.title}」，可在这条记录里恢复。", card.explanation.take(200), Gson().toJson(card), listOf(card.id))
        }
        else -> Preview("这个操作需要确认")
    }
}

private data class WrongUndo(val meta: WrongMeta, val resolved: Boolean, val nodeId: String = "")
private data class PrefsUndo(val dailyMinutes: Int, val breakSettings: BreakSettings)

/** 写入前的值，供撤回时比较字段，而不是整份覆盖。 */
private suspend fun Repository.beforeOf(call: AiActionCall): String {
    val s = snapshot()
    val g = Gson()
    return when (call.tool) {
        "task.move", "task.defer" -> s.tasks.firstOrNull { it.id == call.args.str("taskId") }?.let { g.toJson(it) }.orEmpty()
        "notes.update", "notes.delete" -> s.conceptCards().firstOrNull { it.id == call.args.str("id") }?.let { g.toJson(it) }.orEmpty()
        "notes.create" -> "new"
        "bookmark.update" -> g.toJson(s.progress(call.args.str("nodeId").orEmpty()))
        "wrong.update", "wrong.archive", "wrong.restore" -> wrongUndoJson(s, call.args.str("id").orEmpty(), g)
        "score.correct" -> {
            val attemptId = s.record<CompletionUndo>("completion-undo:${call.args.str("taskId")}")?.attemptId
            s.attempts.firstOrNull { it.id == attemptId }?.let { g.toJson(it) }.orEmpty()
        }
        "time.correct" -> g.toJson(s.sessions.filter { it.taskId == call.args.str("taskId") })
        "prefs.update" -> g.toJson(PrefsUndo(s.profile.dailyMinutes, s.breakSettings()))
        else -> ""
    }
}

private fun wrongUndoJson(s: StudySnapshot, id: String, g: Gson): String {
    val w = s.wrong.firstOrNull { it.id == id } ?: return ""
    return g.toJson(WrongUndo(s.wrongMeta(id) ?: s.synthesizedWrongMeta(w), w.resolved, w.nodeId))
}

private suspend fun Repository.afterOf(call: AiActionCall): String {
    val s = snapshot()
    val g = Gson()
    return when (call.tool) {
        "task.move", "task.defer" -> s.tasks.firstOrNull { it.id == call.args.str("taskId") }?.let { g.toJson(it) }.orEmpty()
        "notes.create" -> s.conceptCards().firstOrNull { it.title == call.args.str("title") }?.let { g.toJson(it) }.orEmpty()
        "notes.update" -> s.conceptCards().firstOrNull { it.id == call.args.str("id") }?.let { g.toJson(it) }.orEmpty()
        "notes.delete" -> "deleted"
        "bookmark.update" -> g.toJson(s.progress(call.args.str("nodeId").orEmpty()))
        "wrong.update", "wrong.archive", "wrong.restore" -> wrongUndoJson(s, call.args.str("id").orEmpty(), g)
        "score.correct" -> {
            val attemptId = s.record<CompletionUndo>("completion-undo:${call.args.str("taskId")}")?.attemptId
            s.attempts.firstOrNull { it.id == attemptId }?.let { g.toJson(it) }.orEmpty()
        }
        "time.correct" -> g.toJson(s.sessions.filter { it.taskId == call.args.str("taskId") })
        "prefs.update" -> g.toJson(PrefsUndo(s.profile.dailyMinutes, s.breakSettings()))
        else -> ""
    }
}

private suspend fun Repository.dispatch(call: AiActionCall, timer: AiTimerBridge?): AiActionOutcome {
    val args = call.args
    return when (call.tool) {
        "tasks.query" -> queryTasks(args)
        "timetable.query" -> queryTimetable(args)
        "wrong.query" -> queryWrong(args)
        "notes.query" -> queryNotes(args)
        "books.query" -> queryBooks(args)
        "records.query" -> queryRecords(args)
        "prefs.query" -> queryPrefs()
        "backup.status" -> queryBackup()
        "notes.create" -> createNote(args)
        "notes.update" -> updateNote(args)
        "notes.delete" -> deleteNote(args)
        "bookmark.update" -> updateBookmark(args)
        "wrong.update" -> updateWrong(args)
        "wrong.archive" -> archiveWrong(args, true)
        "wrong.restore" -> archiveWrong(args, false)
        "task.move" -> moveTaskByAi(args)
        "task.defer" -> deferByAi(args)
        "task.replan" -> replanByAi(args)
        "score.correct" -> correctScore(args)
        "time.correct" -> correctTime(args)
        "prefs.update" -> updatePrefs(args)
        "timer.start" -> startTimer(args, timer)
        "timer.pause" -> pauseTimer(timer)
        "undo.last" -> undoLast(args)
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
    val limit = args.int("limit") ?: 20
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
    if (rows.isEmpty()) return AiActionOutcome(true, "$from 至 $to 没有课表占用")
    return AiActionOutcome(true, "$from 至 $to 有 ${rows.size} 段课程", rows.take(40).joinToString("\n"))
}

private suspend fun Repository.queryWrong(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val limit = args.int("limit") ?: 20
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
    val limit = args.int("limit") ?: 20
    val q = args.str("query").orEmpty()
    val list = s.conceptCards().filter { q.isBlank() || it.title.contains(q, true) || it.explanation.contains(q, true) }.take(limit)
    if (list.isEmpty()) return AiActionOutcome(true, "没有匹配的概念卡")
    return AiActionOutcome(true, "查到 ${list.size} 张概念卡",
        list.joinToString("\n") { "${it.title}${if (it.nodeId.isNotBlank()) "（${it.nodeId}）" else ""} · ${it.explanation.take(60)} · id=${it.id}" },
        list.map { it.id })
}

private suspend fun Repository.queryBooks(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val limit = args.int("limit") ?: 20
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
    val limit = args.int("limit") ?: 20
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
    return AiActionOutcome(true, "当前偏好",
        "每日目标 ${p.dailyMinutes} 分钟 · 学期开始 ${p.semesterStart} · 政治起步 ${p.politicsStart}\n" +
            "休息提醒 ${if (b.enabled) "开" else "关"}（每 ${b.intervalMinutes} 分钟）· 复习间隔 ${p.reviewIntervals}")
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
    return AiActionOutcome(true, "已新建概念卡「$title」", "在概念卡列表里可以打开；可撤回。", listOf(card.id))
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
    return AiActionOutcome(true, "已修改概念卡「${updated.title}」", "重开概念卡列表即可看到；可撤回。", listOf(id))
}

private suspend fun Repository.deleteNote(args: JsonObject): AiActionOutcome {
    val id = args.str("id")!!
    val card = snapshot().conceptCards().firstOrNull { it.id == id } ?: return AiActionOutcome(false, "找不到这张概念卡")
    dao.deleteVersion("concept-card:$id")
    appendOperation("ai-note-delete", id, "AI 删除概念卡：${card.title}")
    return AiActionOutcome(true, "已删除概念卡「${card.title}」", "原内容保存在操作记录里，可撤回恢复。", listOf(id))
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
    return AiActionOutcome(true, "已更正「${node.title}」的书签：第${section + 1}节 · $locator", "任务页与资料页读同一份书签；可撤回。", listOf(nodeId))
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
        "错题筛选、随机池与复习读同一份记录；原题和作答历史没有被改写。可撤回。", listOf(id))
}

private suspend fun Repository.archiveWrong(args: JsonObject, archived: Boolean): AiActionOutcome {
    val id = args.str("id")!!
    val wrong = snapshot().wrong.firstOrNull { it.id == id } ?: return AiActionOutcome(false, "找不到这道错题")
    val reason = args.str("reason").orEmpty().ifBlank { if (archived) "用户通过助手标记已会" else "用户通过助手移回待复习" }
    val decision = setWrongArchived(id, archived, reason)
    appendOperation(if (archived) "ai-wrong-archive" else "ai-wrong-restore", id, reason)
    return AiActionOutcome(true, decision.reason, "历史作答仍在；可撤回。", listOf(wrong.id))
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
        "额度与冲突检查沿用原有排程规则；可撤回。", listOf(taskId))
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
    val beforeSnap = snapshot()
    val beforeTasks = beforeSnap.tasks.filter { it.date >= from.toString() }
    val beforeAssignments = beforeSnap.assignments.filter { it.date >= from.toString() }
    val before = beforeTasks.count { !it.finished() }
    replanForward(from)
    // 近程计划原来不写 replan-undo；这次由助手发起时补写同一结构的快照，撤回才真实可用。
    if (snapshot().record<ReplanBackup>("replan-undo") == null) {
        val afterIds = snapshot().tasks.filter { it.date >= from.toString() }.map { it.id }
        putRecord("replan-undo", ReplanBackup(from.toString(), beforeTasks, beforeAssignments, afterIds))
    }
    val after = snapshot().tasks.filter { it.date >= from.toString() && !it.finished() }
    appendOperation("ai-replan", from.toString(), "AI 重排 $from 起未完成任务（${args.str("reason").orEmpty()}）")
    return AiActionOutcome(true, "已重排 $from 起的未完成任务：调整前 $before 项，当前 ${after.size} 项",
        "已完成任务与学习记录未改动；可撤回这次重排。")
}

private suspend fun Repository.correctScore(args: JsonObject): AiActionOutcome {
    val taskId = args.str("taskId")!!
    val accuracy = args.int("accuracy")!!
    val independence = args.int("independence")!!
    val reason = args.str("reason")!!.trim()
    if (reason.isBlank()) return AiActionOutcome(false, "更正成绩需要写明原因")
    correctCompletion(taskId, accuracy, independence, "基础", reason)
    appendOperation("ai-score-correct", taskId, "AI 更正成绩：$reason")
    return AiActionOutcome(true, "已更正这项完成记录：$accuracy% · 独立度$independence",
        "原始记录保留在更正审计里，来源标为“更正”；派生掌握度已按规则重算。", listOf(taskId))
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
        "只改这一天；统计与撤回都读同一份记录。", listOf(taskId))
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
        "影响之后生成的计划；已完成的记录不变。可撤回。")
}

private suspend fun Repository.startTimer(args: JsonObject, timer: AiTimerBridge?): AiActionOutcome {
    val taskId = args.str("taskId")!!
    val s = snapshot()
    val task = s.tasks.firstOrNull { it.id == taskId } ?: return AiActionOutcome(false, "任务已调整，请重新打开")
    val bridge = timer ?: return AiActionOutcome(false, "没有前台计时环境，未开始计时；请在任务页点开始")
    val current = bridge.currentTaskId()
    if (current != null && current != taskId) return AiActionOutcome(false, "已有另一项任务在计时，请先暂停")
    val message = bridge.start(taskId)
    appendOperation("ai-timer-start", taskId, "AI 开始计时：${task.title}")
    return AiActionOutcome(true, message, "唯一计时规则不变；可暂停。", listOf(taskId))
}

private suspend fun Repository.pauseTimer(timer: AiTimerBridge?): AiActionOutcome {
    val bridge = timer ?: return AiActionOutcome(false, "没有前台计时环境，未暂停；请在通知栏或任务页暂停")
    val current = bridge.currentTaskId() ?: return AiActionOutcome(true, "当前没有计时中的任务")
    val message = bridge.pause()
    appendOperation("ai-timer-pause", current, "AI 暂停计时")
    return AiActionOutcome(true, message, entityIds = listOf(current))
}

private suspend fun Repository.undoLast(args: JsonObject): AiActionOutcome {
    val s = snapshot()
    val target = args.str("id")?.let { s.aiAction(it) }
        ?: s.aiActions().firstOrNull { it.status == AiActionRecord.DONE && it.undoneAt == 0L }
        ?: return AiActionOutcome(false, "没有可撤回的助手操作")
    val message = undoAiAction(target.id, "用户通过聊天撤回")
    return AiActionOutcome(true, message, "撤回结果已写进操作记录。", target.entityIds)
}

/**
 * 撤回一次助手操作。逐项比较“执行后”的值：之后又手动改过的字段不会被旧快照覆盖。
 * 计时是实时状态、延期会产生续学任务，这两类不用整份回滚，改为说明可用的操作。
 */
suspend fun Repository.undoAiAction(id: String, reason: String = "用户撤回"): String = db.withTransaction {
    val s = snapshot()
    val rec = s.aiAction(id) ?: error("找不到这条操作记录")
    require(rec.undoneAt == 0L) { "这条操作已经撤回过" }
    require(rec.status == AiActionRecord.DONE) { "只有已执行的操作可以撤回" }
    val g = Gson()
    fun unchanged(current: String): Boolean = rec.after.isBlank() || current == rec.after
    val message: String = when (rec.tool) {
        "task.move", "task.defer" -> {
            require(rec.tool == "task.move") { "延期涉及续学任务，请在任务页调整新任务的日期，而不是整份回滚" }
            val moved = rec.entityIds.firstOrNull()?.let { id -> snapshot().tasks.firstOrNull { it.id == id } }
            require(moved != null && unchanged(g.toJson(moved))) { "这项任务之后又移动过，没有撤回不是这一次的改动" }
            undoTaskMove()
        }
        "task.replan" -> undoReplan()
        "notes.create" -> {
            val cardId = rec.entityIds.first()
            val current = snapshot().conceptCards().firstOrNull { it.id == cardId } ?: return@withTransaction "这张概念卡已经不在，没有重复删除"
            require(unchanged(g.toJson(current))) { "这张概念卡之后又改过，没有用旧快照覆盖；可以直接改回你想要的内容" }
            dao.deleteVersion("concept-card:$cardId")
            appendOperation("ai-undo", cardId, reason)
            "已撤回新建：删除了概念卡「${current.title}」"
        }
        "notes.update" -> {
            val before = g.fromJson(rec.before, ConceptCard::class.java)
            val current = snapshot().conceptCards().firstOrNull { it.id == before.id }
                ?: return@withTransaction "这张概念卡已被删除，没有恢复成旧内容"
            require(unchanged(g.toJson(current))) { "这张概念卡之后又改过，没有用旧快照覆盖；请直接改回想要的内容" }
            putRecord("concept-card:${before.id}", before)
            appendOperation("ai-undo", before.id, reason)
            "已把概念卡「${current.title}」恢复到修改前的内容"
        }
        "notes.delete" -> {
            val before = g.fromJson(rec.before, ConceptCard::class.java)
            if (snapshot().conceptCards().any { it.id == before.id }) return@withTransaction "这张概念卡已经恢复过，没有重复写入"
            putRecord("concept-card:${before.id}", before)
            appendOperation("ai-undo", before.id, reason)
            "已恢复概念卡「${before.title}」"
        }
        "bookmark.update" -> {
            val nodeId = rec.entityIds.firstOrNull().orEmpty()
            val before = g.fromJson(rec.before, BookProgress::class.java)
            val current = snapshot().progress(nodeId)
            require(unchanged(g.toJson(current))) { "书签之后又改过，没有覆盖新进度；请确认当前读到哪一节" }
            putRecord("book-progress:$nodeId", before)
            if (before.nodeId.startsWith("english-")) putRecord("book-cursor:english", before)
            appendOperation("ai-undo", nodeId, reason)
            "已把「${before.nodeId}」的书签恢复到第${before.sectionIndex + 1}节 · ${before.locator}"
        }
        "wrong.update", "wrong.archive", "wrong.restore" -> {
            val wrongId = rec.entityIds.firstOrNull().orEmpty()
            val before = g.fromJson(rec.before, WrongUndo::class.java)
            val current = wrongUndoJson(snapshot(), wrongId, g)
            require(unchanged(current)) { "这道错题之后又改过，没有用旧记录覆盖" }
            val wrong = snapshot().wrong.firstOrNull { it.id == wrongId } ?: return@withTransaction "这道错题已经不在记录里"
            putRecord("wrong-meta:$wrongId", before.meta)
            dao.putWrong(listOf(wrong.copy(resolved = before.resolved, nodeId = before.nodeId.ifBlank { wrong.nodeId })))
            appendOperation("ai-undo", wrongId, reason)
            "已把这道错题的标签、难度与复习状态恢复到修改前"
        }
        "score.correct" -> {
            val before = g.fromJson(rec.before, PracticeAttempt::class.java)
            val current = snapshot().attempts.firstOrNull { it.id == before.id }
                ?: return@withTransaction "这次完成记录已经不在了，没有恢复"
            require(unchanged(g.toJson(current))) { "这次成绩之后又改过，没有用旧值覆盖" }
            correctCompletion(before.taskId, before.accuracy, before.independence, before.mode, "$reason（恢复更正前数值）")
            appendOperation("ai-undo", before.taskId, reason)
            "已恢复更正前的成绩：${before.accuracy}% · 独立度${before.independence}（作为一次新的更正记录，原更正仍在审计里）"
        }
        "time.correct" -> {
            val taskId = rec.entityIds.firstOrNull().orEmpty()
            val before = g.fromJson(rec.before, Array<LearningSession>::class.java).toList()
            val current = g.toJson(snapshot().sessions.filter { it.taskId == taskId })
            require(unchanged(current)) { "这天的计时之后又改过，没有覆盖新记录" }
            // 先清零现有分段，再写回原记录；不改其他任务的计时。
            val currentRows = snapshot().sessions.filter { it.taskId == taskId }
            if (currentRows.isNotEmpty()) dao.putSessions(currentRows.map { it.copy(seconds = 0) })
            val restored = before.filter { it.taskId == taskId }
            if (restored.isNotEmpty()) dao.putSessions(restored)
            appendOperation("ai-undo", taskId, reason)
            "已恢复更正前的计时记录"
        }
        "prefs.update" -> {
            val before = g.fromJson(rec.before, PrefsUndo::class.java)
            val now = snapshot()
            require(unchanged(g.toJson(PrefsUndo(now.profile.dailyMinutes, now.breakSettings())))) { "偏好之后又改过，没有覆盖新设置" }
            if (now.profile.dailyMinutes != before.dailyMinutes) saveProfile(now.profile.copy(dailyMinutes = before.dailyMinutes), now.goal)
            putRecord("break-settings", before.breakSettings)
            appendOperation("ai-undo", "prefs", reason)
            "已恢复修改前的每日目标与休息提醒"
        }
        "timer.start", "timer.pause" -> "计时是实时状态，不能回滚历史；可以在任务页暂停，或用“更正学习时间”改写有效时长"
        "undo.last" -> "撤回操作本身不能再撤回"
        else -> "这个操作没有可用的撤回方式；原数据没有被整份覆盖"
    }
    if (message.startsWith("计时是实时状态") || message.startsWith("撤回操作本身")) return@withTransaction message
    saveAiRecord(rec.copy(status = AiActionRecord.REVERTED, undoneAt = System.currentTimeMillis(), reason = reason, summary = rec.summary + "（已撤回）"))
    message
}
