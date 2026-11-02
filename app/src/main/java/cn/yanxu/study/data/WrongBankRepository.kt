package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.*
import java.time.LocalDate
import java.util.UUID

/** C06：统一操作记录里的一条。只记录可核对的真实操作及影响，不靠整库快照撤回。 */
data class OperationEntry(
    val id: String,
    val kind: String,
    val target: String,
    val detail: String,
    val at: Long = System.currentTimeMillis()
)

data class WrongAuditEntry(val id: String, val wrongId: String, val action: String, val detail: String, val at: Long = System.currentTimeMillis())

data class WrongCaptureResult(
    val wrongId: String,
    val duplicates: List<WrongQuestion>,
    val quality: List<PhotoQuality>
)

/**
 * F01 的写入层：原图/作答/订正角色、识别与校正、标签、复习事件、自动归档、
 * 争议与撤回都写进现有辅助记录和 WrongQuestion 行，随现有 ZIP 备份。
 */
suspend fun Repository.addWrongFromCapture(
    task: LearningTask,
    statement: String,
    originalRecognition: String = "",
    imageRoles: List<ImageRole> = emptyList(),
    baseDifficulty: Int = 0,
    personalDifficulty: Int = 0,
    errorTypes: List<String> = emptyList(),
    method: String = "",
    sourceType: String = "任务拍照",
    sourceBook: String = "",
    sourceEdition: String = "",
    sourceLocator: String = "",
    correction: String = "",
    reason: String = "",
    crop: String = "",
    paperBatchId: String = "",
    paperNumber: Int = 0,
    sharedGroup: String = "",
    sharedMaterial: String = ""
): WrongCaptureResult = db.withTransaction {
    require(statement.isNotBlank() || imageRoles.any { it.role == ImageRoles.ORIGINAL }) {
        "请至少保留一张原题图，或写下可核对的题干"
    }
    require(baseDifficulty in 0..5 && personalDifficulty in 0..5) { "难度请选择1–5或留空" }
    val s = snapshot()
    val imageIds = imageRoles.map { it.imageId }
    val duplicates = s.duplicateCandidates(task.nodeId, statement, imageIds.filter { role -> true })
    val id = UUID.randomUUID().toString()
    val originalImage = imageRoles.firstOrNull { it.role == ImageRoles.ORIGINAL }?.imageId
    val types = errorTypes.map { it.trim() }.filter { it.isNotBlank() }.distinct().toMutableList()
    // 没有题干或没有参考答案时不能客观判分。标成待确认，不写练习成绩。
    if ((statement.isBlank() || correction.isBlank()) && "待确认" !in types) types += "待确认"
    val node = s.nodes.find { it.id == task.nodeId }
    dao.putWrong(listOf(WrongQuestion(
        id = id, taskId = task.id, nodeId = task.nodeId, evidenceId = originalImage,
        errorType = types.joinToString(",").ifBlank { "待确认" },
        reason = reason.ifBlank { statement }, solution = correction,
        dueDate = LocalDate.now().plusDays(1).toString(), resolved = false
    )))
    val now = System.currentTimeMillis()
    putRecord("wrong-meta:$id", WrongMeta(
        wrongId = id, taskId = task.id, nodeId = task.nodeId,
        originalRecognition = originalRecognition.ifBlank { statement },
        statement = statement, tags = imageRoles,
        baseDifficulty = baseDifficulty, personalDifficulty = personalDifficulty,
        errorTypes = types, method = method, sourceType = sourceType,
        sourceBook = sourceBook.ifBlank { node?.resource.orEmpty().substringBefore('：') },
        sourceEdition = sourceEdition, sourceLocator = sourceLocator,
        crop = crop, paperBatchId = paperBatchId, paperNumber = paperNumber,
        sharedGroup = sharedGroup, sharedMaterial = sharedMaterial,
        aiIssue = "", aiBasis = "", createdAt = now, updatedAt = now
    ))
    val touched = imageRoles.filter { it.role == ImageRoles.ORIGINAL || it.role == ImageRoles.CORRECTION }.map { it.imageId }.toSet()
    if (touched.isNotEmpty()) dao.putImages(dao.images().filter { it.id in touched }.map { it.copy(hasError = true) })
    putRecord("wrong-noted:$id", LocalDate.now().toString())
    val quality = imageIds.mapNotNull { s.record<PhotoQuality>("image-quality:$it") }
    WrongCaptureResult(id, duplicates, quality)
}

data class SplitQuestionInput(val statement: String, val crop: String = "", val imageIds: List<String>? = null)

/**
 * C21/C46：一页多题一次收进来。每题一条独立 WrongQuestion，共用已确认的任务/书册与角色图；
 * 边界只记归一化区域，不改原图；保存失败整批回滚，已保存的图仍是本机附件。
 */
suspend fun Repository.addWrongBatch(
    task: LearningTask,
    questions: List<SplitQuestionInput>,
    imageRoles: List<ImageRole>,
    baseDifficulty: Int = 0,
    personalDifficulty: Int = 0,
    errorTypes: List<String> = emptyList(),
    method: String = "",
    sourceType: String = "任务拍照",
    sourceBook: String = "",
    correction: String = "",
    sharedMaterial: String = ""
): List<String> = db.withTransaction {
    require(questions.size in 2..6) { "多题拆分一次支持 2–6 道题" }
    require(questions.all { it.statement.isNotBlank() || imageRoles.any { r -> r.role == ImageRoles.ORIGINAL } }) {
        "每道题至少要有题干文字或一张原题图"
    }
    val group = "split:${UUID.randomUUID().toString().take(8)}"
    val ids = mutableListOf<String>()
    questions.forEach { q ->
        val roles = q.imageIds?.let { wanted -> imageRoles.filter { it.imageId in wanted } } ?: imageRoles
        val result = addWrongFromCapture(
            task = task, statement = q.statement, originalRecognition = q.statement,
            imageRoles = roles, baseDifficulty = baseDifficulty, personalDifficulty = personalDifficulty,
            errorTypes = errorTypes, method = method, sourceType = sourceType,
            sourceBook = sourceBook, correction = correction, crop = q.crop,
            sharedGroup = group, sharedMaterial = sharedMaterial
        )
        ids += result.wrongId
    }
    ids
}

suspend fun Repository.updateWrongMeta(wrongId: String, transform: (WrongMeta) -> WrongMeta): WrongMeta = db.withTransaction {
    val s = snapshot()
    val wrong = s.wrong.firstOrNull { it.id == wrongId } ?: error("这道错题已不在记录里")
    val old = s.wrongMeta(wrongId) ?: s.synthesizedWrongMeta(wrong)
    val updated = transform(old).copy(wrongId = wrongId, taskId = old.taskId, nodeId = old.nodeId, updatedAt = System.currentTimeMillis())
    // 题干或角色图变化时，旧 AI 分析不再对应当前版本；不删除历史，但要求重新分析。
    val fingerprintChanged = updated.statement != old.statement || updated.tags != old.tags
    val stored = if (fingerprintChanged) updated.copy(aiRevision = old.aiRevision + 1) else updated
    putRecord("wrong-meta:$wrongId", stored)
    dao.putWrong(listOf(wrong.copy(
        errorType = stored.errorTypes.joinToString(",").ifBlank { wrong.errorType },
        reason = stored.statement.ifBlank { wrong.reason },
        // 2026-11-02（A08 复核）：不再用 AI 的答案覆盖错题正文。
        // 小测错题的 solution 是题面快照，覆盖它会销毁题干、选项、正确答案与历次作答；
        // 普通错题的正文本来就是用户自己的订正，也不能被 AI 的答案顶掉。
        solution = wrong.solution,
        resolved = stored.archived
    )))
    appendWrongAudit(wrongId, "edit", "更新标签/题干/角色")
    stored
}

suspend fun Repository.recordWrongEvent(
    wrongId: String,
    correct: Boolean,
    usedHint: Boolean = false,
    sawAnswer: Boolean = false,
    guessed: Boolean = false,
    independence: Int = 0,
    source: String = "objective",
    attemptKey: String = "",
    note: String = "",
    at: Long = System.currentTimeMillis(),
    date: String = LocalDate.now().toString()
): ArchiveDecision = db.withTransaction {
    require(source in setOf("objective", "self", "ai")) { "来源只能是客观作答、自评或AI" }
    require(independence in 0..3) { "独立程度填写不合法" }
    val s = snapshot()
    val wrong = s.wrong.firstOrNull { it.id == wrongId } ?: error("这道错题已不在记录里")
    val meta = s.wrongMeta(wrongId) ?: s.synthesizedWrongMeta(wrong)
    require(!meta.pausedForDispute) { "这道题有未处理争议，已暂停掌握判断；请先核实争议" }
    val events = s.wrongEvents(wrongId)
    if (attemptKey.isNotBlank() && events.any { it.attemptKey == attemptKey && (it.kind == WrongEvent.ATTEMPT || it.kind == WrongEvent.SELF_ATTEMPT) }) {
        return@withTransaction ArchiveDecision(false, "这次作答已经记录过，不重复计入连续次数。")
    }
    val event = WrongEvent(
        id = UUID.randomUUID().toString(), wrongId = wrongId, at = at, date = date,
        kind = if (source == "self") WrongEvent.SELF_ATTEMPT else WrongEvent.ATTEMPT,
        correct = correct, usedHint = usedHint, sawAnswer = sawAnswer, guessed = guessed,
        independence = independence, source = source, attemptKey = attemptKey, note = note
    )
    putRecord("wrong-events:$wrongId", events + event)
    val progress = evaluateWrong(wrong, meta, events + event, s.wrongRule())
    val decision = archiveDecision(progress, meta)
    if (decision.archive) {
        val archived = meta.copy(archived = true, archivedAt = at, archiveSource = "rule", updatedAt = at)
        putRecord("wrong-meta:$wrongId", archived)
        dao.putWrong(listOf(wrong.copy(resolved = true)))
        putRecord("wrong-events:$wrongId", events + event + WrongEvent(
            UUID.randomUUID().toString(), wrongId, at, date, WrongEvent.ARCHIVE, true, source = "rule", note = "自动归档"
        ))
        appendWrongAudit(wrongId, "auto-archive", decision.reason)
    }
    decision
}

suspend fun Repository.setWrongArchived(wrongId: String, archived: Boolean, reason: String = ""): ArchiveDecision = db.withTransaction {
    val s = snapshot()
    val wrong = s.wrong.firstOrNull { it.id == wrongId } ?: error("这道错题已不在记录里")
    val meta = s.wrongMeta(wrongId) ?: s.synthesizedWrongMeta(wrong)
    if (meta.archived == archived && wrong.resolved == archived) {
        return@withTransaction ArchiveDecision(false, if (archived) "已经是已会错题。" else "这道题本来就在未会池。")
    }
    val now = System.currentTimeMillis()
    val stored = if (archived) meta.copy(
        archived = true, archivedAt = now, archiveSource = "manual", updatedAt = now
    ) else meta.copy(
        archived = false, archivedAt = 0, archiveSource = "", ruleResetAt = now, updatedAt = now
    )
    putRecord("wrong-meta:$wrongId", stored)
    dao.putWrong(listOf(wrong.copy(resolved = archived)))
    val events = s.wrongEvents(wrongId) + WrongEvent(
        UUID.randomUUID().toString(), wrongId, now, LocalDate.now().toString(),
        if (archived) WrongEvent.ARCHIVE else WrongEvent.RESTORE, archived, source = "manual", note = reason
    )
    putRecord("wrong-events:$wrongId", events)
    appendWrongAudit(wrongId, if (archived) "archive" else "restore", reason.ifBlank { if (archived) "手动标为已会" else "手动移回未会" })
    ArchiveDecision(true, when {
        archived -> "已移入已会错题。历史保留，可随时撤回，也能从已会列表移回未会。"
        else -> "已移回未会错题。撤回后之前的连续记录不再用于自动归档，历史仍保留。"
    })
}

suspend fun Repository.openWrongDispute(wrongId: String, target: String, reason: String) = db.withTransaction {
    require(reason.isNotBlank()) { "请写下争议点，便于之后核实" }
    val s = snapshot()
    val wrong = s.wrong.firstOrNull { it.id == wrongId } ?: error("这道错题已不在记录里")
    val meta = s.wrongMeta(wrongId) ?: s.synthesizedWrongMeta(wrong)
    val dispute = WrongDispute(target = target, reason = reason)
    putRecord("wrong-meta:$wrongId", meta.copy(disputed = dispute, disputeHistory = meta.disputeHistory + dispute, updatedAt = dispute.at))
    putRecord("wrong-events:$wrongId", s.wrongEvents(wrongId) + WrongEvent(
        UUID.randomUUID().toString(), wrongId, dispute.at, LocalDate.now().toString(), WrongEvent.DISPUTE, false, source = "manual", note = "$target：$reason"
    ))
    appendWrongAudit(wrongId, "dispute", "$target：$reason")
    Unit
}

suspend fun Repository.resolveWrongDispute(wrongId: String, resolution: String, keepPaused: Boolean = false) = db.withTransaction {
    require(resolution.isNotBlank()) { "请写下核实结论" }
    val s = snapshot()
    val meta = s.wrongMeta(wrongId) ?: error("找不到这道错题的扩展记录")
    val current = meta.disputed ?: error("这道题当前没有争议")
    val closed = current.copy(open = keepPaused, resolution = resolution, resolvedAt = System.currentTimeMillis())
    putRecord("wrong-meta:$wrongId", meta.copy(
        disputed = closed,
        disputeHistory = meta.disputeHistory.map { if (it.at == current.at && it.reason == current.reason) closed else it },
        updatedAt = System.currentTimeMillis()
    ))
    appendWrongAudit(wrongId, "resolve-dispute", resolution + if (keepPaused) "（仍暂停抽取）" else "（恢复抽取）")
    Unit
}

suspend fun Repository.saveWrongRule(rule: WrongRuleSettings) = db.withTransaction {
    val clean = rule.copy(
        consecutive = rule.consecutive.coerceIn(1, 10),
        confirmedAt = if (rule.autoArchive) (rule.confirmedAt.takeIf { it > 0 } ?: System.currentTimeMillis()) else 0
    )
    putRecord("wrong-rule", clean)
    appendWrongAudit("rule", "save-rule", if (clean.active) "启用自动归档：${clean.summary}" else "关闭自动归档")
    Unit
}

suspend fun Repository.saveCorrection(original: String, corrected: String, kind: String = "term") = db.withTransaction {
    require(original.trim().length >= 2 && corrected.isNotBlank()) { "需要至少两个字的原词和正确写法" }
    require(original.trim() != corrected.trim()) { "原词与正确写法相同，不需要记录" }
    val s = snapshot()
    val entries = s.corrections().toMutableList()
    val existing = entries.indexOfFirst { it.wrong.equals(original.trim(), ignoreCase = true) && it.kind == kind }
    if (existing >= 0) {
        val row = entries[existing]
        entries[existing] = row.copy(right = corrected.trim(), count = row.count + 1)
    } else {
        entries += CorrectionEntry(UUID.randomUUID().toString(), original.trim(), corrected.trim(), kind)
    }
    putRecord("correction-dictionary", entries.takeLast(200))
    appendWrongAudit("dictionary", "correction", "${original.trim()} → ${corrected.trim()}")
    Unit
}

suspend fun Repository.deleteCorrection(id: String) = db.withTransaction {
    val s = snapshot()
    putRecord("correction-dictionary", s.corrections().filterNot { it.id == id })
    appendWrongAudit("dictionary", "delete", "删除一条纠错词；原始识别不清空")
    Unit
}

suspend fun Repository.saveFollowUp(wrongId: String, record: cn.yanxu.study.engine.FollowUpRecord) = db.withTransaction {
    val s = snapshot()
    val kept = s.followUps(wrongId).filterNot { it.id == record.id }
    putRecord("wrong-followups:$wrongId", (kept + record).takeLast(12))
    appendWrongAudit(wrongId, "follow-up", record.question.take(60))
    Unit
}

suspend fun Repository.applyAiAnalysis(wrongId: String, state: AiRequestState, analysis: AiWrongAnalysis): Boolean = db.withTransaction {
    val s = snapshot()
    val meta = s.wrongMeta(wrongId) ?: return@withTransaction false
    val fingerprint = statementFingerprint(meta.statement, meta.roles(ImageRoles.ORIGINAL) + meta.roles(ImageRoles.CORRECTION), meta.aiRevision)
    if (state.fingerprint != fingerprint || state.revision != meta.aiRevision) return@withTransaction false
    // R05：只保存建议，不替用户覆盖手动标签、难度或方法；确认由 UI 走 updateWrongMeta。
    val validNodes = analysis.suggestedKnowledgeIds.filter { id -> s.nodes.any { it.id == id } }.distinct().take(3)
    putRecord("wrong-meta:$wrongId", meta.copy(
        aiIssue = analysis.issue, aiBasis = analysis.basis, aiNeeds = analysis.needs,
        aiHint = analysis.hint, aiSteps = analysis.steps, aiAnswer = analysis.answer,
        aiUnclear = analysis.unclear, aiRevision = meta.aiRevision,
        aiSuggestedErrorTypes = analysis.suggestedErrorTypes.take(3),
        aiSuggestedBaseDifficulty = analysis.suggestedBaseDifficulty,
        aiSuggestedPersonalDifficulty = analysis.suggestedPersonalDifficulty,
        aiSuggestedMethod = analysis.suggestedMethod,
        aiSuggestedKnowledgeIds = validNodes,
        aiConfidence = analysis.confidence,
        aiSuggestedAt = System.currentTimeMillis(),
        aiSuggestionState = "suggested",
        updatedAt = System.currentTimeMillis()
    ))
    appendWrongAudit(wrongId, "ai-analysis", analysis.issue.take(80))
    true
}

/**
 * R05：用户确认/修改 AI 分类后一次性落盘。只有用户明确点保存才改实际标签；
 * 知识点必须来自现有稳定 ID，并同步 WrongQuestion 与 WrongMeta，让筛选/复习用同一身份。
 */
suspend fun Repository.confirmWrongClassification(
    wrongId: String,
    nodeId: String?,
    errorTypes: List<String>,
    baseDifficulty: Int,
    personalDifficulty: Int,
    method: String,
    statement: String? = null,
    /** 2026-11-02（A08）：参考答案/订正文案。旧调用点不传时保持原值。 */
    answer: String? = null
) = db.withTransaction {
    val s = snapshot()
    val wrong = s.wrong.firstOrNull { it.id == wrongId } ?: error("这道错题已不在记录里")
    val meta = s.wrongMeta(wrongId) ?: s.synthesizedWrongMeta(wrong)
    if (nodeId != null && nodeId != wrong.nodeId) {
        require(s.nodes.any { it.id == nodeId }) { "建议的知识点不在当前知识树里" }
        dao.putWrong(listOf(wrong.copy(nodeId = nodeId)))
    }
    // 2026-11-02（A36）：改题干必须让旧 AI 分析失效。
    // 与 updateWrongMeta 同一口径：题干变了就递增 aiRevision 并清掉旧的分析结果，
    // 界面不能继续展示针对旧题干的结论；历史记录仍保留。
    val nextStatement = statement ?: meta.statement
    val statementChanged = nextStatement != meta.statement
    // 2026-11-02（A08 复核）：用户订正**独立保存**，不覆盖原题快照。
    // 小测错题的 solution 存的是 yanxu-wrong-v1 快照（题干、选项、正确答案、解析、历次作答），
    // 直接覆盖会把它销毁：打印不再展开选项、重做退化成自评、归档口径一起退化。
    // 空串表示"清空订正"，必须真的清掉，不能被 takeIf{isNotBlank()} 吃掉。
    val nextAnswer = answer?.trim()
    val hasQuizSnapshot = parseWrongSnapshot(wrong.solution) != null
    putRecord("wrong-meta:$wrongId", meta.copy(
        nodeId = nodeId ?: meta.nodeId,
        statement = nextStatement,
        errorTypes = errorTypes.filter { it in WrongTags.errorTypes }.take(4),
        baseDifficulty = baseDifficulty.coerceIn(0, 5),
        personalDifficulty = personalDifficulty.coerceIn(0, 5),
        method = method.take(40),
        aiRevision = if (statementChanged) meta.aiRevision + 1 else meta.aiRevision,
        aiIssue = if (statementChanged) "" else meta.aiIssue,
        aiBasis = if (statementChanged) "" else meta.aiBasis,
        aiHint = if (statementChanged) "" else meta.aiHint,
        aiSteps = if (statementChanged) "" else meta.aiSteps,
        // AI 的答案与用户的订正分开存；改题干后 AI 答案也不再对应当前题干。
        aiAnswer = if (statementChanged) "" else meta.aiAnswer,
        userAnswer = nextAnswer ?: meta.userAnswer,
        aiNeeds = if (statementChanged) emptyList() else meta.aiNeeds,
        aiSuggestionState = if (nodeId != null || errorTypes.isNotEmpty() || baseDifficulty > 0 || method.isNotBlank()) "confirmed" else meta.aiSuggestionState,
        updatedAt = System.currentTimeMillis()
    ))
    // 订正正文：只有**没有题面快照**的错题才写回 solution（那里 solution 本来就是订正）；
    // 快照错题的原样保留，订正单独存在 meta.userAnswer。
    if (nextAnswer != null && !hasQuizSnapshot) {
        dao.putWrong(listOf(wrong.copy(nodeId = nodeId ?: wrong.nodeId, solution = nextAnswer)))
    }
    appendWrongAudit(wrongId, "classification", "用户确认 AI/手动分类")
}

suspend fun Repository.saveAiState(state: AiRequestState) = db.withTransaction {
    putRecord("wrong-ai:${state.wrongId}", state)
    Unit
}

suspend fun Repository.appendWrongAudit(wrongId: String, action: String, detail: String) {
    val log = snapshot().record<List<WrongAuditEntry>>("wrong-audit").orEmpty()
    putRecord("wrong-audit", (log + WrongAuditEntry(UUID.randomUUID().toString(), wrongId, action, detail)).takeLast(300))
}

/** C06：进度更正、移动、重排、恢复等操作共用的真实记录。 */
suspend fun Repository.appendOperation(kind: String, target: String, detail: String) {
    val log = snapshot().record<List<OperationEntry>>("operation-log").orEmpty()
    putRecord("operation-log", (log + OperationEntry(UUID.randomUUID().toString(), kind, target, detail)).takeLast(300))
}

/** 纸书自评结果（C13）进入同一错题记录：明确标自评来源，不伪装成客观判分。 */
suspend fun Repository.recordPaperSelfResult(wrongId: String, correct: Boolean, date: String, attemptKey: String) =
    recordWrongEvent(wrongId, correct, independence = 2, source = "self", attemptKey = attemptKey, date = date,
        note = "纸书自评，非客观判分")
