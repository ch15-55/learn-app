package cn.yanxu.study.data

import cn.yanxu.study.engine.vocabEntries

/**
 * RAI01：局部保护和“整轮只读”是两回事，不能互相顶替。
 *
 * - 整轮只读：用户这一轮根本没有授权写入（“只分析，不修改任何记录”“先别执行”）。
 * - 局部保护：用户授权了写入，但点名某些对象或字段不许动（“第一条不要动”“解释不要动”）。
 *
 * 局部保护必须落在执行边界：即使模型误发针对受保护对象的写操作，本地也要拒绝。
 * 这里只做句法层面的判断，不猜目标对象；对象由执行层按真实记录内容解析成真实 id。
 */
data class AiScope(
    /** 用户点名要保护的对象（按记录内容或真实 id 匹配，执行前解析）。 */
    val entityReferences: List<String> = emptyList(),
    /** 用户点名要保护的字段（中文说法，执行时映射到协议字段名）。 */
    val fieldLabels: Set<String> = emptySet(),
    /** “其它内容保持不变”：只允许改用户点名的字段。 */
    val onlyRequestedFields: Boolean = false,
    /** 用户本轮点名要改的字段（中文说法）。 */
    val requestedFieldLabels: Set<String> = emptySet(),
    /** 保护对象解析不出来时的说明；非空表示本轮不执行任何写操作。 */
    val unresolved: String = "",
    /** 非否定句里的“第 N 条/张/个/项”，按最近一次查询结果的顺序，从 1 计。 */
    val targetOrdinals: List<Int> = emptyList(),
    /** 用户明确说了全部/所有/每一/批量，并且点了记录种类。 */
    val bulkAll: Boolean = false,
    /** notes、vocab、tasks、courses、wrong；没有种类时不算批量授权。 */
    val bulkKind: String = ""
)

/** 解析后的保护范围：对象已经是真实 id，字段已经是协议字段名。 */
data class AiResolvedScope(
    val protectedIds: Set<String> = emptySet(),
    val protectedFieldKeys: Set<String> = emptySet(),
    val onlyRequestedFields: Boolean = false,
    val requestedFieldKeys: Set<String> = emptySet(),
    val unresolved: String = ""
)

/**
 * 字段中文说法与协议字段名的对应关系。执行层与提示词共用这一份，
 * 避免“提示词说标题、执行层认 title”这种两套命名互相漂移。
 */
object AiFieldLabels {
    /** 同义字段放在一族：用户说“解释”“释义”时，两种记录里的对应字段都要挡住。 */
    private val families = listOf(
        setOf("title", "name") to listOf("标题", "题目", "名称", "名字"),
        setOf("explanation", "meaning") to listOf("解释", "释义", "含义", "意思", "词义", "说明"),
        setOf("word") to listOf("单词"),
        setOf("sentence", "example") to listOf("例句", "句子", "示例"),
        setOf("confusion") to listOf("易混", "易混点"),
        setOf("caption") to listOf("图注"),
        setOf("understanding") to listOf("理解", "心得"),
        setOf("level", "difficulty") to listOf("难度"),
        setOf("note") to listOf("备注"),
        setOf("minutes") to listOf("时长", "分钟"),
        setOf("date") to listOf("日期"),
        setOf("nodeId") to listOf("节点", "所属节点")
    )

    /** 协议字段名 → 用户可能说的中文。 */
    fun labelsOf(key: String): Set<String> =
        families.firstOrNull { key in it.first }?.second.orEmpty().toSet()

    /** 中文说法 → 协议字段名。 */
    fun keysOf(label: String): Set<String> =
        families.filter { label in it.second }.flatMap { it.first }.toSet()

    /** 全部可识别的中文说法。 */
    fun all(): Set<String> = families.flatMap { it.second }.toSet()

    /** 一段话里点名的字段说法。 */
    fun mentionedIn(text: String): Set<String> = all().filter { text.contains(it) }.toSet()
}

/**
 * 把用户这一轮的原话拆成“整轮只读”与“局部保护”。
 *
 * 判定顺序：
 * 1. “其它内容保持不变”这类说法先摘出来，它是“只改点名字段”，不是禁止写入。
 * 2. 剩下的否定里，与具体对象无关的（不要改 / 先别执行 / 不用改了 / 不要改任何记录）是整轮只读。
 * 3. 否定前面带具体对象或字段的（第一条不要动 / 解释不要动）是局部保护。
 */
object AiScopeParser {
    /** 断句：标点、换行、破折号都算。 */
    private val clauseSplit = Regex("[，,。；;！？!?\\n\\r、]+|——+|-{2,}")

    /** 否定写入的说法。 */
    private val negation = Regex(
        "(?:不要|别|不用|不得|禁止|不能|先不|暂时不|不再)(?:再|去)?(?:修改|改动|改|动|执行|删除|删|更新|新增|新建|加)|" +
            "保持原样|保留原样|原样保留|保持不变"
    )

    /** “其它内容保持不变 / 其余字段不要改”：只改点名字段，不是禁止写入。 */
    private val patchOnly = Regex(
        "(?:其它|其他|其余|别的|剩下的)(?:的)?(?:内容|字段|部分|东西|信息|资料|记录|条目)?\\s*" +
            "(?:保持不变|保持原样|不要改|不要动|不要修改|别改|别动|不用改|不要变)|" +
            "(?:不要改|不要动|别改|别动|不要修改|不用改)\\s*(?:其它|其他|其余|别的)" +
            "(?:内容|字段|部分|东西|信息|记录)?"
    )

    /** 明确针对“任何 / 全部”的否定＝整轮禁止写入。 */
    private val globalWords = Regex("任何|全部|所有|一切|整个")

    /** “只总结 / 只分析 / 只看”这类整轮只读说法。 */
    private val readOnlyIntent = Regex("(?:只|仅)(?:总结|分析|解释|看|读|讲|做分析|查询|列出)")

    /** 写动作动词。用来判断否定前面到底是对象还是另一个写指令。 */
    private val writeVerbs = Regex("改|修改|移动|挪|延期|删除|新建|创建|更新|新增|重排|安排|换|调")

    /** 否定前面的引导词，剥掉后剩下的才是用户点名的对象。 */
    private val filler = Regex("^(?:请|麻烦|帮我|帮忙|帮忙把|把|将|对|给|我|你|要|想|再|先|然后|并|和|跟|把|从|在|它|这条|那张|这个|那个)+")

    /** 泛指名词。“第一条记录”与“第一条”说的是同一个对象，别把泛指词留在匹配串里。 */
    private val genericNouns = Regex("(记录|条目|内容|数据|东西|资料|材料|信息)$")

    data class Analysis(
        val readOnly: Boolean,
        val reason: String,
        val scope: AiScope
    )

    fun analyze(text: String): Analysis {
        val t = text.trim()
        if (t.isBlank()) return Analysis(true, "这条消息只有材料，没有明确的操作要求", AiScope())
        val onlyRequested = patchOnly.containsMatchIn(t)
        val cleaned = t.replace(patchOnly, "，")
        val clauses = clauseSplit.split(cleaned).map { it.trim() }.filter { it.isNotBlank() }
        val references = mutableListOf<String>()
        val fieldLabels = mutableSetOf<String>()
        var global = readOnlyIntent.containsMatchIn(t)
        for (clause in clauses) {
            val hit = negation.find(clause) ?: continue
            val before = normalize(clause.substring(0, hit.range.first))
            val after = clause.substring(hit.range.last + 1)
            if (globalWords.containsMatchIn(clause) || before.isBlank() || writeVerbs.containsMatchIn(before)) {
                // 与具体对象无关的否定：整轮只读。
                global = true
                continue
            }
            val labelBefore = labelIn(before)
            val label = labelBefore ?: labelIn(after)
            if (label != null) {
                fieldLabels += label
                val rest = if (labelBefore != null) before.replace(label, "") else after.replace(label, "")
                val entity = normalize(rest.replace("的", "").replace("和", "").trim())
                if (entity.isNotBlank() && !writeVerbs.containsMatchIn(entity)) references += entity
                continue
            }
            references += before
        }
        val ordinals = mutableListOf<Int>()
        for (clause in clauses) {
            if (negation.containsMatchIn(clause)) continue
            for (match in ordinalPattern.findAll(clause)) {
                ordinalNumber(match.groupValues[1])?.let { ordinals += it }
            }
        }
        val kind = bulkKindOf(t)
        val scope = AiScope(
            entityReferences = references.distinct(),
            fieldLabels = fieldLabels,
            onlyRequestedFields = onlyRequested,
            requestedFieldLabels = if (onlyRequested) AiFieldLabels.mentionedIn(t) else emptySet(),
            targetOrdinals = ordinals.distinct(),
            bulkAll = kind.isNotBlank(),
            bulkKind = kind
        )
        if (global) return Analysis(true, "你明确要求不要修改，本轮只读", scope)
        return Analysis(false, "", scope)
    }

    /** 一段话里点名的字段说法里，最长的那个（“易混点”优先于“易混”）。 */
    private fun labelIn(text: String): String? =
        AiFieldLabels.all().filter { text.contains(it) }.maxByOrNull { it.length }

    /** 去掉引导词，只留下用户点名的对象。 */
    private fun strip(text: String): String {
        var out = text.trim()
        while (true) {
            val next = out.replaceFirst(filler, "").trim()
            if (next == out) return out
            out = next
        }
    }

    /** 引导词 + 泛指名词一起剥掉；剥空了则保留原样，避免把对象说成“没有对象”。 */
    private fun normalize(text: String): String {
        val stripped = strip(text)
        val cleaned = stripped.replaceFirst(genericNouns, "").trim()
        return if (cleaned.isBlank()) stripped else cleaned
    }

    private val ordinalPattern = Regex("第([0-9]{1,2}|[一二三四五六七八九十两]+)[条张个项]")
    private val bulkWords = Regex("全部|所有|每一|批量")

    /** 去掉否定句后剩下的、用户确实要求去改的部分。 */
    fun writableText(text: String): String {
        val cleaned = text.replace(patchOnly, "，")
        return clauseSplit.split(cleaned).map { it.trim() }
            .filter { it.isNotBlank() && !negation.containsMatchIn(it) }
            .joinToString("\n")
    }

    /** 有明确种类才算批量；光说“全部”不猜是哪一类记录。 */
    fun bulkKindOf(text: String): String {
        if (!bulkWords.containsMatchIn(text)) return ""
        return when {
            text.contains("概念卡") || text.contains("笔记") -> "notes"
            text.contains("生词") || text.contains("单词") -> "vocab"
            text.contains("错题") -> "wrong"
            text.contains("课程") || text.contains("课表") -> "courses"
            text.contains("任务") -> "tasks"
            else -> ""
        }
    }

    private fun ordinalNumber(raw: String): Int? {
        raw.toIntOrNull()?.let { return it.takeIf { n -> n in 1..50 } }
        val map = mapOf(
            "一" to 1, "二" to 2, "两" to 2, "三" to 3, "四" to 4, "五" to 5,
            "六" to 6, "七" to 7, "八" to 8, "九" to 9, "十" to 10
        )
        if (raw in map) return map.getValue(raw)
        if (raw.length == 2 && raw.startsWith("十")) return 10 + (map[raw.drop(1)] ?: return null)
        if (raw.length == 2 && raw.endsWith("十")) return (map[raw.dropLast(1)] ?: return null) * 10
        if (raw.length == 3 && raw[1] == '十') {
            val high = map[raw.substring(0, 1)] ?: return null
            val low = map[raw.substring(2)] ?: return null
            return high * 10 + low
        }
        return null
    }

    /**
     * 只用概念卡标题、解释和任务标题做全文匹配，不用生词这种短词。
     * 能唯一对上的最长说法优先；同一句话里的“第 N 条”不再另外猜一条。
     * 多个对象都对上、又没有更长的唯一说法时，不猜。
     */
    internal fun contentDecision(writable: String, cards: List<ConceptCard>, tasks: List<LearningTask>): ContentDecision {
        if (writable.isBlank()) return ContentDecision()
        data class Hit(val id: String, val phrase: String)
        val hits = mutableListOf<Hit>()
        cards.forEach { card ->
            if (card.title.length >= 4 && writable.contains(card.title)) hits += Hit(card.id, card.title)
            if (card.explanation.length >= 4 && writable.contains(card.explanation)) hits += Hit(card.id, card.explanation)
        }
        tasks.forEach { task ->
            if (task.title.length >= 4 && writable.contains(task.title)) hits += Hit(task.id, task.title)
        }
        if (hits.isEmpty()) return ContentDecision()
        val unique = hits.groupBy { it.phrase }.filter { group -> group.value.map { it.id }.distinct().size == 1 }
        if (unique.isEmpty()) return ContentDecision(ambiguous = true)
        val best = unique.keys.maxOf { it.length }
        val ids = unique.filter { it.key.length == best }.flatMap { it.value.map { hit -> hit.id } }.toSet()
        return if (ids.size == 1) ContentDecision(ids) else ContentDecision(ambiguous = true)
    }
}

/**
 * 记录的可匹配文本。用户点名对象时（“第一条”）按这些真实内容定位，
 * 不靠模型自觉，也不按最近一条记录猜。
 */
internal fun aiVisibleText(s: StudySnapshot): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    s.conceptCards().forEach { out[it.id] = listOf(it.title, it.explanation, it.example, it.confusion).joinToString(" ") }
    s.vocabEntries().forEach { out[it.id] = listOf(it.word, it.sentence, it.meaning, it.sourceBook).joinToString(" ") }
    s.tasks.forEach { out[it.id] = listOf(it.title, it.note, it.nodeId).joinToString(" ") }
    s.courses.forEach { out[it.id] = listOf(it.name).joinToString(" ") }
    s.wrong.forEach { out[it.id] = listOf(it.reason, it.nodeId).joinToString(" ") }
    return out
}

/**
 * 把用户点名的保护对象解析成真实 id。
 *
 * 先看本会话最近几次查询的结果——那才是用户正在看的对象；再退回到全部本地记录。
 * 解析不出或指向多条时都不猜：本轮不执行写操作，并让助手请用户说清是哪一条。
 */
internal suspend fun Repository.resolveAiScope(scope: AiScope, sessionId: String): AiResolvedScope {
    if (scope.entityReferences.isEmpty() && scope.fieldLabels.isEmpty() && !scope.onlyRequestedFields) {
        return AiResolvedScope()
    }
    val s = snapshot()
    val textById = aiVisibleText(s)
    val sessionIds = s.aiActions()
        .filter { it.sessionId == sessionId && it.status == AiActionRecord.DONE }
        .filter { AiProtocol.spec(it.tool)?.action == "query" }
        .sortedByDescending { it.createdAt }
        .take(3)
        .flatMap { it.entityIds }
        .distinct()
    val protected = mutableSetOf<String>()
    val unresolved = mutableListOf<String>()
    for (ref in scope.entityReferences) {
        val inSession = sessionIds.filter { textById[it]?.contains(ref, ignoreCase = true) == true }
        val matches = when {
            inSession.size == 1 -> inSession
            inSession.size > 1 -> emptyList()
            else -> textById.entries.filter { it.value.contains(ref, ignoreCase = true) }.map { it.key }
        }
        if (matches.size == 1) protected += matches.first() else unresolved += "「$ref」"
    }
    return AiResolvedScope(
        protectedIds = protected,
        protectedFieldKeys = scope.fieldLabels.flatMap { AiFieldLabels.keysOf(it) }.toSet(),
        onlyRequestedFields = scope.onlyRequestedFields,
        requestedFieldKeys = scope.requestedFieldLabels.flatMap { AiFieldLabels.keysOf(it) }.toSet(),
        unresolved = if (unresolved.isEmpty()) ""
        else "无法确定您要保护的是哪一条（${unresolved.joinToString("、")}），请说明具体是哪一条，本轮没有改动任何数据"
    )
}

internal data class ContentDecision(val ids: Set<String> = emptySet(), val ambiguous: Boolean = false)

/** 这一轮允许写入的真实 id。constrained 为 false 表示用户没有点名具体对象，沿用原有写入能力。 */
data class AiWriteGrant(
    val constrained: Boolean = false,
    val ids: List<String> = emptyList(),
    val ambiguous: String = "",
    val allowReplan: Boolean = true,
    val allowUntargetedCreate: Boolean = true
)

internal suspend fun Repository.resolveWriteGrant(auth: AiAuth, sessionId: String): AiWriteGrant {
    val scope = auth.scope
    val text = auth.utterance
    if (text.isBlank() && scope.targetOrdinals.isEmpty() && !scope.bulkAll) {
        return AiWriteGrant(constrained = false, allowReplan = true, allowUntargetedCreate = true)
    }
    val s = snapshot()
    val content = AiScopeParser.contentDecision(AiScopeParser.writableText(text), s.conceptCards(), s.tasks)
    val queryIds = s.aiActions()
        .filter { it.sessionId == sessionId && it.status == AiActionRecord.DONE && AiProtocol.spec(it.tool)?.action == "query" }
        .maxByOrNull { it.createdAt }
        ?.entityIds
        .orEmpty()
    var ambiguous = ""
    val decisionIds: Set<String>? = when {
        content.ambiguous && scope.targetOrdinals.isEmpty() -> {
            ambiguous = "无法唯一确定要修改的是哪一条，请说明具体是哪一条；这次没有改动任何数据"
            emptySet()
        }
        content.ids.size == 1 -> content.ids
        scope.targetOrdinals.isNotEmpty() -> {
            if (queryIds.isEmpty()) {
                ambiguous = "无法确定要修改的是哪一条，请先查询或直接说出记录内容；这次没有改动任何数据"
                emptySet()
            } else {
                val ids = mutableListOf<String>()
                for (n in scope.targetOrdinals) {
                    if (n !in 1..queryIds.size) {
                        ambiguous = "说的第${n}条不在刚才的查询结果里，请说明具体是哪一条；这次没有改动任何数据"
                        break
                    }
                    ids += queryIds[n - 1]
                }
                if (ambiguous.isBlank()) ids.toSet() else emptySet()
            }
        }
        scope.bulkAll && scope.bulkKind.isNotBlank() -> bulkIds(s, scope.bulkKind)
        else -> null
    }
    val constrained = decisionIds != null && ambiguous.isBlank()
    val allowReplan = !constrained || text.contains("重排") || (scope.bulkAll && scope.bulkKind == "tasks")
    val allowCreate = !constrained || Regex("新建|新增|创建|加入").containsMatchIn(text)
    return AiWriteGrant(
        constrained = constrained,
        ids = if (constrained) decisionIds.orEmpty().toList() else emptyList(),
        ambiguous = ambiguous,
        allowReplan = allowReplan,
        allowUntargetedCreate = allowCreate
    )
}

private fun bulkIds(s: StudySnapshot, kind: String): Set<String> = when (kind) {
    "notes" -> s.conceptCards().map { it.id }.toSet()
    "vocab" -> s.vocabEntries().map { it.id }.toSet()
    "tasks" -> s.tasks.map { it.id }.toSet()
    "courses" -> s.courses.map { it.id }.toSet()
    "wrong" -> s.wrong.map { it.id }.toSet()
    else -> emptySet()
}

internal fun grantRejection(call: AiActionCall, grant: AiWriteGrant): AiActionRejection? {
    if (grant.ambiguous.isNotBlank()) {
        return AiActionRejection(call.tool, grant.ambiguous, AiActionRejection.NOT_AUTHORIZED)
    }
    if (!grant.constrained) return null
    val spec = AiProtocol.spec(call.tool)
    if (spec?.action == "query" || call.tool == "backup.prepare") return null
    val key = AiProtocol.targetKeyOf(call.tool)
    if (key == null) {
        if (call.tool == "task.replan" && grant.allowReplan) return null
        if (grant.allowUntargetedCreate && (call.tool.endsWith(".create") || call.tool == "timetable.add")) return null
        return AiActionRejection(call.tool, "这次只授权修改指定的条目，不能扩大到其他操作", AiActionRejection.NOT_AUTHORIZED)
    }
    val id = call.args.str(key)
    if (id.isNullOrBlank() || id !in grant.ids) {
        return AiActionRejection(call.tool, "这次只授权修改指定的条目，不能改到其他记录", AiActionRejection.NOT_AUTHORIZED)
    }
    return null
}
