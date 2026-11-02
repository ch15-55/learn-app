package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale

/**
 * F01 错题本的纯规则层。所有“是否算有效答对、是否自动归档、随机池里能否出现”
 * 都在这里用可测试的函数决定，UI 只负责展示和发起点按。
 */

/** C21：一页多题的可调边界。归一化到 0..1，只记录用户确认的区域，不改原图。 */
data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f) { "裁剪边界必须在 0–1" }
        require(right > left && bottom > top) { "裁剪边界不能为空" }
    }
    fun serialize(): String {
        val values = listOf(left, top, right, bottom)
        val rounded = values.joinToString(",") { "%.3f".format(Locale.US, it) }
        return if (parse(rounded) != null) rounded else values.joinToString(",")
    }
    companion object {
        fun parse(raw: String): CropRect? {
            val fields = raw.split(',')
            if (fields.size != 4) return null
            val parts = fields.map { it.trim().toFloatOrNull() ?: return null }
            return runCatching { CropRect(parts[0], parts[1], parts[2], parts[3]) }.getOrNull()
        }
    }
}

object WrongTags {
    /** 错因可多选；没有过程时标“待确认”，不编造具体错在某一步。 */
    val errorTypes = listOf("概念不清", "计算失误", "审题偏差", "方法不熟", "步骤遗漏", "条件误用", "时间不足", "抄写错误", "待确认")
    val sources = listOf("任务拍照", "纸书自评", "PDF/资料", "整卷复盘", "老师讲义", "其他")
    val methods = listOf("直接计算", "分类讨论", "数形结合", "构造法", "归纳法", "排除法", "模板套用", "阅读理解", "代码实现")

    fun difficultyLabel(value: Int) = when (value) {
        1 -> "很容易"
        2 -> "容易"
        3 -> "中等"
        4 -> "偏难"
        5 -> "很难"
        else -> "未标"
    }

    /** 题目难度和个人难度分开显示，避免把“这次我做得吃力”写成“这题很难”。 */
    fun pair(base: Int, personal: Int): String {
        val b = if (base == 0) "题目难度未标" else "题目${difficultyLabel(base)}"
        val p = if (personal == 0) "个人难度未标" else "这次做起来${difficultyLabel(personal)}"
        return "$b · $p"
    }

    /** 兼容旧错题行：errorType 可能是逗号分隔的多个值。 */
    fun errorTypesOf(wrong: WrongQuestion, meta: WrongMeta?): Set<String> =
        (meta?.errorTypes.orEmpty().filter { it.isNotBlank() } +
            wrong.errorType.split(',', '，', ';', '；').map { it.trim() }.filter { it.isNotBlank() }).toSet()
}

/** 跨维度取交集，同一维度多选取并集。 */
data class WrongFilter(
    val subjectIds: Set<String> = emptySet(),
    val nodeIds: Set<String> = emptySet(),
    val status: String = "unresolved",
    val baseDifficulty: Set<Int> = emptySet(),
    val personalDifficulty: Set<Int> = emptySet(),
    val errorTypes: Set<String> = emptySet(),
    val methods: Set<String> = emptySet(),
    val sourceTypes: Set<String> = emptySet(),
    val fromDate: String = "",
    val toDate: String = "",
    val untaggedOnly: Boolean = false
) {
    val active: Boolean
        get() = subjectIds.isNotEmpty() || nodeIds.isNotEmpty() || status != "unresolved" ||
            baseDifficulty.isNotEmpty() || personalDifficulty.isNotEmpty() || errorTypes.isNotEmpty() ||
            methods.isNotEmpty() || sourceTypes.isNotEmpty() || fromDate.isNotBlank() || toDate.isNotBlank() || untaggedOnly
}

data class WrongPoolItem(
    val wrong: WrongQuestion,
    val meta: WrongMeta,
    val node: SyllabusNode?,
    val events: List<WrongEvent> = emptyList(),
    val progress: MasteryProgress? = null
)

data class WrongPick(
    val items: List<WrongPoolItem>,
    val poolSize: Int,
    val requested: Int
) {
    val shortfall get() = (requested - items.size).coerceAtLeast(0)
    val message get() = when {
        poolSize == 0 -> "当前筛选下没有可复习的未会错题。不会用已会题或筛选外的题补足。"
        items.size < requested -> "当前只抽到 ${items.size} 题，池中共 $poolSize 题；不重复、不补已会题。"
        else -> "从 $poolSize 题中抽 ${items.size} 题，本轮不重复。"
    }
}

fun StudySnapshot.wrongItem(wrong: WrongQuestion): WrongPoolItem {
    val meta = wrongMeta(wrong.id) ?: synthesizedWrongMeta(wrong)
    val events = wrongEvents(wrong.id)
    return WrongPoolItem(wrong, meta, nodes.find { it.id == wrong.nodeId }, events, evaluateWrong(wrong, meta, events, wrongRule()))
}

/** 旧错题行没有 F01 扩展记录时仍能进入同一错题本，不另造第二套。 */
fun StudySnapshot.synthesizedWrongMeta(wrong: WrongQuestion): WrongMeta {
    val node = nodes.find { it.id == wrong.nodeId }
    return WrongMeta(
        wrongId = wrong.id, taskId = wrong.taskId, nodeId = wrong.nodeId,
        originalRecognition = wrong.reason, statement = wrong.reason,
        errorTypes = wrong.errorType.split(',', '，', ';', '；').map { it.trim() }.filter { it.isNotBlank() },
        sourceType = "任务拍照", sourceBook = node?.resource.orEmpty().substringBefore('：'),
        archived = wrong.resolved,
        createdAt = 0
    )
}

fun StudySnapshot.wrongPool(filter: WrongFilter = WrongFilter(), includeArchived: Boolean = false, today: String = LocalDate.now().toString()): List<WrongPoolItem> =
    wrong.map { wrongItem(it) }
        .filter { item ->
            val archived = item.wrong.resolved || item.meta.archived
            val paused = item.meta.pausedForDispute
            // 2026-11-02（A09）："到期/今天新增"必须进池规则本身，不能只在列表侧额外过滤。
            // 否则随机抽题会抽到当前筛选范围外的题。
            val noted = wrongNotedOn(item.wrong, today, record<String>("wrong-noted:${item.wrong.id}"))
            val statusOk = when (filter.status) {
                "archived" -> archived
                "disputed" -> paused
                "all" -> true
                "due" -> !archived && !paused && (item.wrong.dueDate <= today || noted)
                "new" -> !archived && !paused && noted
                else -> !archived && !paused
            }
            statusOk && filter.matches(item) &&
                (includeArchived || !archived || filter.status == "archived")
        }
        .sortedWith(compareBy<WrongPoolItem> { it.meta.createdAt }.thenBy { it.wrong.id })

fun WrongFilter.matches(item: WrongPoolItem): Boolean {
    val meta = item.meta
    val node = item.node
    if (subjectIds.isNotEmpty() && node?.subjectId !in subjectIds) return false
    if (nodeIds.isNotEmpty() && item.wrong.nodeId !in nodeIds) return false
    if (baseDifficulty.isNotEmpty() && meta.baseDifficulty !in baseDifficulty) return false
    if (personalDifficulty.isNotEmpty() && meta.personalDifficulty !in personalDifficulty) return false
    if (errorTypes.isNotEmpty() && WrongTags.errorTypesOf(item.wrong, meta).none { it in errorTypes }) return false
    if (methods.isNotEmpty() && meta.method !in methods) return false
    if (sourceTypes.isNotEmpty() && meta.sourceType !in sourceTypes) return false
    if (fromDate.isNotBlank() && meta.createdAt > 0 && dateOf(meta.createdAt) < fromDate) return false
    if (toDate.isNotBlank() && meta.createdAt > 0 && dateOf(meta.createdAt) > toDate) return false
    if (untaggedOnly && (meta.errorTypes.any { it.isNotBlank() } || meta.baseDifficulty != 0 || meta.personalDifficulty != 0)) return false
    return true
}

private fun dateOf(epochMillis: Long): String =
    java.time.Instant.ofEpochMilli(epochMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()

/**
 * 随机复习只从已过滤的未会池抽题，轮内不重复，不跨筛选、不用已会题补足。
 * 纯随机；不把未来可能加的权重策略混叫成同一种规则。
 */
fun StudySnapshot.pickWrong(filter: WrongFilter, count: Int, seed: Long = System.nanoTime()): WrongPick {
    val pool = wrongPool(filter, includeArchived = false)
    val n = count.coerceIn(1, 20)
    if (pool.isEmpty()) return WrongPick(emptyList(), 0, n)
    val order = pool.shuffled(java.util.Random(seed))
    return WrongPick(order.take(n), pool.size, n)
}

data class MasteryProgress(
    val consecutive: Int,
    val distinctDays: Int,
    val remaining: Int,
    val eligible: Boolean,
    val ruleActive: Boolean,
    val reason: String
)

/** 一次作答是否算“有效答对”：独立、未看提示/答案、不是蒙的，且不是 AI 直接认可。 */
fun effectiveWrongEvent(event: WrongEvent, rule: WrongRuleSettings): Boolean =
    (event.kind == WrongEvent.ATTEMPT || event.kind == WrongEvent.SELF_ATTEMPT) &&
        event.correct && !event.usedHint && !event.sawAnswer && !event.guessed &&
        event.source != "ai" &&
        (event.source != "self" || rule.allowSelfReport) &&
        // 自评必须明确标来源；客观作答默认独立度为 0/1。
        (event.source != "objective" || event.independence <= 1)

fun evaluateWrong(
    wrong: WrongQuestion,
    meta: WrongMeta,
    events: List<WrongEvent>,
    rule: WrongRuleSettings
): MasteryProgress {
    var streak = 0
    val days = linkedSetOf<String>()
    val counted = events.sortedBy { it.at }.filter { it.at > meta.ruleResetAt }
    counted.forEach { event ->
        if (event.kind != WrongEvent.ATTEMPT && event.kind != WrongEvent.SELF_ATTEMPT) return@forEach
        val effective = effectiveWrongEvent(event, rule)
        when {
            effective -> {
                streak++
                days += event.date
            }
            !event.correct -> {
                streak = 0
                days.clear()
            }
            rule.resetOnHint -> {
                // 用了提示/看了答案/蒙对：不是失败，但“独立连续”已中断。
                streak = 0
                days.clear()
            }
        }
    }
    val trailingDays = if (streak == 0) 0 else {
        val run = counted.filter { it.kind == WrongEvent.ATTEMPT || it.kind == WrongEvent.SELF_ATTEMPT }
            .takeLastWhile { effectiveWrongEvent(it, rule) }
        run.map { it.date }.distinct().size
    }
    val active = rule.active
    val enough = active && streak >= rule.consecutive && (!rule.distinctDays || trailingDays >= rule.consecutive)
    val paused = meta.pausedForDispute
    val eligible = enough && !paused
    val remaining = (rule.consecutive - streak).coerceAtLeast(0)
    val reason = when {
        meta.archived || wrong.resolved -> "这道题已标为已会；历史保留，可手动移回未会。"
        paused -> "题目存在未处理争议，已暂停自动归档与随机抽取。"
        !active -> "自动归档未启用。当前连续有效答对 $streak 次；启用前不会自动移出随机池。"
        eligible -> "已达到你确认的规则（${rule.summary}），这道题可移入已会错题。"
        rule.distinctDays && streak >= rule.consecutive -> "连续次数已够，但还缺不同日期的有效答对。"
        else -> "还差 $remaining 次有效答对。提示、看答案、蒙对和纸书自评不计入。"
    }
    return MasteryProgress(streak, trailingDays, remaining, eligible, active, reason)
}

data class ArchiveDecision(val archive: Boolean, val reason: String)

fun archiveDecision(progress: MasteryProgress, meta: WrongMeta): ArchiveDecision = when {
    meta.archived -> ArchiveDecision(false, "已经是已会错题。")
    !progress.eligible -> ArchiveDecision(false, progress.reason)
    else -> ArchiveDecision(true, "按你确认的规则自动移入已会错题；历史记录保留，可撤回。")
}

/** 题面指纹用于把 AI 请求绑定到具体版本；换图或改题干后旧结果不适用。 */
fun statementFingerprint(statement: String, imageIds: List<String>, revision: Int): String {
    val raw = normalizeStatement(statement) + "|" + imageIds.sorted().joinToString(",") + "|" + revision
    return sha256(raw)
}

/**
 * 2026-11-02（A08 复核）：错题的"订正正文"。
 *
 * 用户自己写的订正独立存在 `WrongMeta.userAnswer`；
 * 小测错题的 `WrongQuestion.solution` 是题面快照（题干、选项、正确答案、解析、历次作答），
 * 不能当订正用，也不能被覆盖。这里给出统一的取法：
 * 有用户订正就用它；没有订正且不是快照题才回落到正文；快照题没有订正就返回空串。
 */
fun StudySnapshot.wrongCorrectionText(wrong: WrongQuestion, meta: WrongMeta? = null): String {
    val user = (meta ?: wrongMeta(wrong.id))?.userAnswer?.trim().orEmpty()
    if (user.isNotBlank()) return user
    if (parseWrongSnapshot(wrong.solution) != null) return ""
    return wrong.solution
}

fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

fun normalizeStatement(text: String): String =
    text.lowercase().replace(Regex("\\s+"), "").replace(Regex("[，。；：、,!?？;:（）()\\[\\]【】\"'“”‘’]"), "")

/** 近似题面相似度：字符二元组 Jaccard。用于 C33 提示疑似重复，不自动合并。 */
fun statementSimilarity(a: String, b: String): Double {
    val x = normalizeStatement(a)
    val y = normalizeStatement(b)
    if (x.isEmpty() || y.isEmpty()) return 0.0
    if (x == y) return 1.0
    fun grams(s: String) = (0 until s.length - 1).map { s.substring(it, it + 2) }.toSet()
    val ga = grams(x)
    val gb = grams(y)
    if (ga.isEmpty() || gb.isEmpty()) return 0.0
    return ga.intersect(gb).size.toDouble() / ga.union(gb).size
}

/**
 * C33：疑似重复只给提示。同一知识点、题面高度相似或原图哈希相同才算候选；
 * 不自动合并，也不因为重拍就增加答对次数或继承已会。
 */
fun StudySnapshot.duplicateCandidates(
    nodeId: String,
    statement: String,
    imageIds: List<String>,
    excludeWrongId: String = ""
): List<WrongQuestion> {
    val hashes = imageIds.mapNotNull { record<String>("image-sha:$it") }.toSet()
    return wrong.filter { it.id != excludeWrongId && it.nodeId == nodeId }.filter { other ->
        val meta = wrongMeta(other.id) ?: synthesizedWrongMeta(other)
        val otherHashes = meta.tags.mapNotNull { record<String>("image-sha:${it.imageId}") }.toSet()
        (hashes.isNotEmpty() && otherHashes.any { it in hashes }) ||
            (statement.isNotBlank() && meta.statement.isNotBlank() && statementSimilarity(statement, meta.statement) >= 0.86)
    }
}

/** C44：只替换明确的术语/书名候选；纯数字、公式符号和单字不参与，避免误改题面。 */
data class CorrectionResult(val text: String, val applied: List<CorrectionEntry>)

fun applyCorrections(text: String, entries: List<CorrectionEntry>): CorrectionResult {
    var out = text
    val applied = mutableListOf<CorrectionEntry>()
    entries.filter { it.wrong.length >= 2 && it.right.isNotBlank() && safeCorrection(it.wrong) }
        .sortedByDescending { it.wrong.length }
        .forEach { entry ->
            val regex = if (entry.wrong.all { it.code < 128 }) {
                Regex("(?<![A-Za-z0-9])" + Regex.escape(entry.wrong) + "(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)
            } else {
                Regex(Regex.escape(entry.wrong))
            }
            if (regex.containsMatchIn(out)) {
                out = out.replace(regex, entry.right)
                applied += entry
            }
        }
    return CorrectionResult(out, applied)
}

private fun safeCorrection(wrong: String): Boolean {
    if (wrong.all { it.isDigit() }) return false
    if (wrong.any { it in "=+-*/^≤≥≠∑∫√π" }) return false
    return wrong.any { it.isLetter() || it.code > 127 }
}

/** C38：只根据可测的图像统计给“可能”的风险提示，不承诺检出所有模糊/缺边。 */
object PhotoQualityCheck {
    fun assess(width: Int, height: Int, sharpness: Double, brightness: Double, contrast: Double, edgeRisk: Boolean): PhotoQuality {
        val issues = mutableListOf<String>()
        if (width <= 0 || height <= 0) issues += "图片尺寸异常，可能无法显示"
        else if (minOf(width, height) < 720) issues += "分辨率偏低，公式小字可能看不清"
        if (sharpness in 0.0..20.0) issues += "画面可能偏模糊"
        if (brightness in 0.0..40.0) issues += "画面可能偏暗"
        if (brightness >= 225.0) issues += "画面可能过曝"
        if (contrast in 0.0..14.0) issues += "对比度偏低，手写或浅色字可能难辨认"
        if (edgeRisk) issues += "题干可能贴近边缘或超出画面"
        val level = when {
            issues.isEmpty() -> "ok"
            issues.size >= 3 -> "high"
            else -> "warn"
        }
        return PhotoQuality(width, height, sharpness, brightness, contrast, edgeRisk, issues, level)
    }

    val note = "只提示明显的模糊、曝光、对比度和边缘风险；不能保证检出所有问题，也不强制重拍。先保存仍然有效。"
}
