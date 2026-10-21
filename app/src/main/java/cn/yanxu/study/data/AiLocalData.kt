package cn.yanxu.study.data

import cn.yanxu.study.engine.*
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.LocalDate

/** User-editable data only. Never accepts a table name, record key, path or executable text. */
object AiLocalData {
    data class Type(val label: String, val fields: Map<String, String>, val collection: Boolean = false, val deletable: Boolean = false)
    private fun fields(vararg pairs: Pair<String, String>) = linkedMapOf(*pairs)
    val types = linkedMapOf(
        "profile" to Type("个人资料", fields("name" to "text", "startDate" to "date", "dailyMinutes" to "int", "willingToIncrease" to "bool", "semesterStart" to "date", "politicsStart" to "date", "reviewIntervals" to "text")),
        "goal" to Type("考研目标", fields("school" to "text", "major" to "text", "examDate" to "date", "provisional" to "bool", "math" to "int", "cs" to "int", "english" to "int", "politics" to "int", "subjects" to "text", "alternatives" to "text")),
        "vocab" to Type("语境生词", fields("word" to "text", "sentence" to "text", "meaning" to "text", "sourceBook" to "text", "sourceLocator" to "text", "taskId" to "text", "nodeId" to "text"), true, true),
        "filter" to Type("复习筛选", fields("name" to "text", "status" to "text", "subjectIds" to "texts", "errorTypes" to "texts", "nodeIds" to "texts", "personalDifficulty" to "ints"), true, true),
        "basket" to Type("考前篮子", fields("name" to "text", "nodeIds" to "texts", "errorTypes" to "texts", "minutes" to "int", "wrongIds" to "texts", "includeArchived" to "bool"), true, true),
        "booktoc" to Type("教材目录", fields("book" to "text", "edition" to "text", "entries" to "toc"), true, true),
        "motivation" to Type("鼓励与狠话偏好", fields("start" to "text", "stuck" to "text", "finish" to "text")),
        "shortcuts" to Type("首页快捷入口", fields("ids" to "texts")),
        "wrongrule" to Type("错题自动归档规则", fields("autoArchive" to "bool", "consecutive" to "int", "distinctDays" to "bool", "allowSelfReport" to "bool", "resetOnHint" to "bool")),
        "mainline" to Type("学习主线", fields("taskId" to "text"), deletable = true),
        "difficulty" to Type("任务难度自评", fields("level" to "text"), true, true),
        "wrongcontent" to Type("错题校正文与来源", fields("statement" to "text", "method" to "text", "sourceBook" to "text", "sourceEdition" to "text", "sourceLocator" to "text", "sharedMaterial" to "text"), true),
        "imagecaption" to Type("图片说明", fields("caption" to "text"), true),
        "reflection" to Type("每日复盘", fields("understanding" to "text", "difficulty" to "text", "adjustment" to "text", "energy" to "int"), true),
        "availability" to Type("学习空闲窗口", fields("dayOfWeek" to "int", "startMinute" to "int", "endMinute" to "int", "rest" to "bool"), true, true)
    )
    val gson = Gson()
    fun catalog(): String = types.entries.joinToString("\n") { (key, value) ->
        "$key（${value.label}）：${value.fields.entries.joinToString { "${it.key}:${it.value}" }}；" +
            (if (value.collection) "需要真实 id；新建用 create=true 和新 id" else "id=current") +
            (if (value.deletable) "；可删除" else "；不可删除")
    }

    /** Validate both the outer command and each nested field before any business write. */
    fun validate(call: AiActionCall): String? = runCatching {
        val type = call.args.str("type") ?: error("缺少数据类型 type")
        val spec = types[type] ?: error("不开放的数据类型；不能修改底层、密钥或运行记录")
        val id = call.args.str("id") ?: "current"
        require(id.isNotBlank() && id.length <= 160 && id.none { it.isISOControl() || it == '/' || it == '\\' }) { "数据 id 无效；不接受文件路径" }
        if (!spec.collection) require(id == "current") { "这个类型请使用 id=current" }
        if (call.tool == "data.delete") require(spec.deletable) { "这个类型不允许删除；请修改可编辑字段" }
        if (call.tool == "data.update") {
            val patch = call.args.get("fields")?.takeIf { it.isJsonObject }?.asJsonObject ?: error("fields 应为字段对象")
            require(patch.size() > 0) { "没有要修改的字段" }
            require(patch.toString().length <= 16000) { "单次修改内容过长，请分次修改" }
            require((patch.keySet() - spec.fields.keys).isEmpty()) { "含不可编辑字段；身份、成绩依据和权限状态不能直接覆盖" }
            patch.entrySet().forEach { (key, value) -> validateField(value, spec.fields.getValue(key)) }
        }
    }.exceptionOrNull()?.message

    private fun validateField(value: JsonElement, kind: String) {
        fun primitive(k: String, v: JsonElement) {
            require(v.isJsonPrimitive) { "字段类型不正确" }
            val p = v.asJsonPrimitive
            when (k) {
                "text", "date" -> { require(p.isString && p.asString.length <= 4000) { "应为不超过4000字的文本" }; if (k == "date") LocalDate.parse(p.asString) }
                "bool" -> require(p.isBoolean) { "应为布尔值" }
                "int" -> { require(p.isNumber && Regex("-?[0-9]{1,9}").matches(p.asString)) { "应为整数" }; p.asInt }
            }
        }
        when (kind) {
            "texts", "ints" -> {
                require(value.isJsonArray && value.asJsonArray.size() <= 100) { "列表最多100项" }
                value.asJsonArray.forEach { primitive(if (kind == "texts") "text" else "int", it) }
            }
            "toc" -> {
                require(value.isJsonArray && value.asJsonArray.size() in 1..100) { "目录请分批编辑，每份1至100行" }
                value.asJsonArray.forEach { row ->
                    require(row.isJsonObject) { "目录行应为对象" }
                    val o = row.asJsonObject
                    require(o.keySet().all { it in setOf("chapter", "title", "page", "pageVerified") } && o.has("title")) { "目录行字段不正确" }
                    o.entrySet().forEach { (k, v) -> primitive(when (k) { "page" -> "int"; "pageVerified" -> "bool"; else -> "text" }, v) }
                    require(o.str("title")!!.isNotBlank()) { "目录标题不能为空" }
                    o.get("page")?.let { require(it.asInt in 1..2000) { "页码应在1至2000；未知时省略" } }
                    require(o.get("pageVerified")?.asBoolean != true || o.has("page")) { "未知页码不能标记已核实" }
                }
            }
            else -> primitive(kind, value)
        }
    }

    fun rows(s: StudySnapshot, type: String): Map<String, JsonObject> {
        fun json(value: Any): JsonObject = gson.toJsonTree(value).asJsonObject
        fun singleton(value: Any?) = value?.let { mapOf("current" to json(it)) }.orEmpty()
        return when (type) {
            "profile" -> singleton(s.profile)
            "goal" -> singleton(s.goal)
            "vocab" -> s.vocabEntries().associate { it.id to json(it) }
            "filter" -> s.savedReviewFilters().map { it.normalized() }.associate { it.id to json(it) }
            "basket" -> s.examBaskets().associate { it.id to json(it) }
            "booktoc" -> s.bookTocs().associate { "${it.book}|${it.edition}" to json(it) }
            "motivation" -> singleton(s.motivationPreferences())
            "shortcuts" -> singleton(s.homeShortcuts())
            "wrongrule" -> singleton(s.wrongRule())
            "mainline" -> singleton(s.mainline())
            "difficulty" -> s.tasks.mapNotNull { t -> s.difficultyFeedback(t.id)?.let { t.id to json(it) } }.toMap()
            "wrongcontent" -> s.wrong.associate { it.id to json(s.wrongMeta(it.id) ?: s.synthesizedWrongMeta(it)) }
            "imagecaption" -> s.images.associate { it.id to json(it) }
            "reflection" -> s.reflections.associate { it.date to json(it) }
            "availability" -> s.availability.associate { it.id to json(it) }
            else -> error("不开放的数据类型")
        }
    }

    fun proposed(s: StudySnapshot, call: AiActionCall): JsonObject? {
        validate(call)?.let { error(it) }
        val type = call.args.str("type")!!
        val id = call.args.str("id") ?: "current"
        val old = rows(s, type)[id]
        if (call.tool == "data.delete") { require(old != null) { "目标数据不存在" }; return null }
        val create = call.args.get("create")?.asBoolean ?: false
        require(!create || old == null) { "新建 id 已存在；没有覆盖原记录" }
        require(old != null || create) { "目标不存在；新建请明确 create=true" }
        val base = old?.deepCopy() ?: gson.toJsonTree(when (type) {
            "vocab" -> VocabEntry(id, "", "", "")
            "filter" -> SavedReviewFilter(id, "")
            "basket" -> ExamBasket(id, "")
            "booktoc" -> BookToc("", "", emptyList())
            "mainline" -> MainlineBookmark("", "", "")
            "difficulty" -> DifficultyFeedback(id, LocalDate.now().toString(), "刚好")
            "reflection" -> DailyReflection(id, "", "", "")
            "availability" -> StudyAvailability(id, 1, 540, 600)
            else -> error("这个类型不能新建")
        }).asJsonObject
        call.args.getAsJsonObject("fields").entrySet().forEach { (k, v) -> base.add(k, v.deepCopy()) }
        fun integer(key: String, range: IntRange) = require(base.get(key).asInt in range) { "$key 超出允许范围" }
        fun node(key: String) { val n = base.str(key).orEmpty(); require(n.isBlank() || s.nodes.any { it.id == n }) { "知识点不存在" } }
        fun task(key: String) { val t = base.str(key).orEmpty(); require(t.isBlank() || s.tasks.any { it.id == t }) { "任务不存在" } }
        fun nonblank(vararg keys: String) = require(keys.all { !base.str(it).isNullOrBlank() }) { "必要内容不能为空" }
        when (type) {
            "profile" -> {
                nonblank("name"); integer("dailyMinutes", 20..600)
                listOf("startDate", "semesterStart", "politicsStart").forEach { LocalDate.parse(base.str(it)) }
                require(LocalDate.parse(base.str("semesterStart")).dayOfWeek.value == 1) { "学期开始必须是周一" }
                val intervals = base.str("reviewIntervals")!!.split(',').map { it.trim().toInt() }
                require(intervals.isNotEmpty() && intervals.all { it in 1..365 } && intervals.zipWithNext().all { it.first < it.second }) { "复习间隔应为递增的1至365天整数" }
            }
            "goal" -> { nonblank("school", "major"); LocalDate.parse(base.str("examDate")); integer("math", 0..150); integer("cs", 0..150); integer("english", 0..100); integer("politics", 0..100) }
            "vocab" -> { validateVocab(base.str("word").orEmpty(), base.str("sentence").orEmpty(), base.str("meaning").orEmpty())?.let { error(it) }; node("nodeId"); task("taskId") }
            "filter" -> {
                nonblank("name")
                require(base.str("status") in setOf("all", "due", "unresolved", "archived", "disputed", "open")) { "复习状态无效" }
                base.getAsJsonArray("nodeIds").forEach { n -> require(s.nodes.any { it.id == n.asString }) { "筛选知识点不存在" } }
                base.getAsJsonArray("subjectIds").forEach { n -> require(s.subjects.any { it.id == n.asString }) { "筛选科目不存在" } }
                base.getAsJsonArray("personalDifficulty").forEach { require(it.asInt in 0..5) { "难度应在0至5" } }
                // The multi-value fields are the source of truth, including an explicitly empty list.
                base.addProperty("subject", "all"); base.addProperty("errorType", "all")
            }
            "basket" -> { nonblank("name"); integer("minutes", 5..120); require(base.getAsJsonArray("wrongIds").size() > 0) { "篮子至少一道错题" }; base.getAsJsonArray("wrongIds").forEach { w -> require(s.wrong.any { it.id == w.asString }) { "错题不存在" } } }
            "booktoc" -> {
                nonblank("book", "edition"); require(id == "${base.str("book")}|${base.str("edition")}") { "目录 id 必须是 书名|版本，不允许静默换书" }
                validateField(base.get("entries"), "toc")
                val clean = base.getAsJsonArray("entries").map { e ->
                    val row = e.asJsonObject
                    TocEntry(row.str("chapter").orEmpty(), row.str("title")!!, row.get("page")?.asInt, row.get("pageVerified")?.asBoolean ?: false)
                }
                base.add("entries", gson.toJsonTree(clean))
            }
            "motivation" -> require(listOf("start", "stuck", "finish").all { base.str(it) in setOf("ENCOURAGEMENT", "ROAST") }) { "文案类型只能是 ENCOURAGEMENT 或 ROAST" }
            "shortcuts" -> { val ids = base.getAsJsonArray("ids").map { it.asString }; require(ids.size in 2..3 && ids.distinct().size == ids.size && ids.all { it in setOf("quick15", "search", "cards", "books", "milestones", "todaybooks", "tools", "review") }) { "快捷入口请选择2至3个不同的有效入口" } }
            "wrongrule" -> { integer("consecutive", 1..10); base.addProperty("confirmedAt", if (base.get("autoArchive").asBoolean) System.currentTimeMillis() else 0L) }
            "mainline" -> {
                val t = s.tasks.firstOrNull { it.id == base.str("taskId") } ?: error("学习主线任务不存在")
                val p = s.progress(t.nodeId)
                base.addProperty("nodeId", t.nodeId); base.addProperty("title", t.title); base.addProperty("locator", p.locator); base.addProperty("book", p.book); base.addProperty("edition", p.edition)
            }
            "difficulty" -> { require(s.tasks.any { it.id == id }) { "任务不存在" }; require(base.str("level") in setOf("轻松", "刚好", "吃力")) { "难度自评无效" } }
            "reflection" -> { LocalDate.parse(id); integer("energy", 1..5) }
            "availability" -> { integer("dayOfWeek", 1..7); integer("startMinute", 0..1439); integer("endMinute", 1..1440); require(base.get("startMinute").asInt < base.get("endMinute").asInt) { "开始时间必须早于结束时间" } }
        }
        return base
    }
}

internal suspend fun Repository.queryAiLocal(call: AiActionCall): AiActionOutcome {
    val type = call.args.str("type") ?: return AiActionOutcome(true, "可编辑本地数据与字段", AiLocalData.catalog())
    AiLocalData.validate(call)?.let { return AiActionOutcome(false, it) }
    val id = call.args.str("id")
    val rows = AiLocalData.rows(snapshot(), type).filterKeys { id == null || it == id }.entries.take(call.args.int("limit") ?: AiProtocol.defaultLimitOf("data.query"))
    // Only user-editable fields leave the device; internal provenance, filenames and audit state stay local.
    val fields = AiLocalData.types.getValue(type).fields.keys
    val detail = rows.joinToString("\n") { (key, value) -> "$key: " + JsonObject().apply { value.entrySet().filter { it.key in fields }.forEach { add(it.key, it.value) } } }
    return AiActionOutcome(true, "${AiLocalData.types.getValue(type).label}：${rows.size}条", detail, rows.map { it.key })
}

internal suspend fun Repository.aiLocalValue(call: AiActionCall): String =
    AiLocalData.rows(snapshot(), call.args.str("type")!!)[call.args.str("id") ?: "current"]?.toString() ?: "null"

internal suspend fun Repository.applyAiLocal(call: AiActionCall): AiActionOutcome {
    val s = snapshot()
    val type = call.args.str("type")!!
    val id = call.args.str("id") ?: "current"
    val proposed = AiLocalData.proposed(s, call)
    writeAiLocal(type, id, proposed)
    appendOperation("ai-local-data", "$type:$id", "助手${if (proposed == null) "删除" else "修改"}${AiLocalData.types.getValue(type).label}")
    return AiActionOutcome(true, "已${if (proposed == null) "删除" else "保存"}${AiLocalData.types.getValue(type).label}",
        if (type == "availability") "空闲窗口已按现有规则重排；可再次调整窗口，此次不提供整份排程回滚。" else "修改已落盘，可从操作记录撤回；学习成绩与掌握度不会由此凭空增加。",
        listOf(id), undoable = type != "availability")
}

/** json comes only from a locally validated proposal or this action's local undo snapshot. */
internal suspend fun Repository.writeAiLocal(type: String, id: String, json: JsonObject?) {
    val s = snapshot()
    val g = AiLocalData.gson
    fun <T> read(cls: Class<T>): T = g.fromJson(requireNotNull(json), cls)
    fun capped(size: Int, max: Int) = require(size <= max) { "记录已达上限，请先整理；没有挤掉旧数据" }
    when (type) {
        "profile" -> saveProfile(read(UserProfile::class.java), s.goal)
        "goal" -> saveProfile(s.profile, read(ExamGoal::class.java))
        "vocab" -> { val rows = s.vocabEntries().filterNot { it.id == id } + listOfNotNull(json?.let { read(VocabEntry::class.java) }); capped(rows.size, 1000); putRecord("vocab-book", rows) }
        "filter" -> { val rows = s.savedReviewFilters().filterNot { it.id == id } + listOfNotNull(json?.let { read(SavedReviewFilter::class.java) }); capped(rows.size, 100); putRecord("saved-review-filters", rows) }
        "basket" -> if (json == null) deleteExamBasket(id) else { capped(s.examBaskets().count { it.id != id } + 1, 30); saveExamBasket(read(ExamBasket::class.java)) }
        "booktoc" -> if (json == null) { require(s.bookTocs().any { "${it.book}|${it.edition}" == id }) { "目录不存在" }; val old = s.bookTocs().first { "${it.book}|${it.edition}" == id }; deleteBookToc(old.book, old.edition) } else saveBookToc(read(BookToc::class.java))
        "motivation" -> putRecord("motivation-preferences", read(MotivationPreferences::class.java))
        "shortcuts" -> putRecord("home-shortcuts", read(HomeShortcutConfig::class.java))
        "wrongrule" -> saveWrongRule(read(WrongRuleSettings::class.java))
        "mainline" -> if (json == null) dao.deleteVersion("mainline-bookmark") else putRecord("mainline-bookmark", read(MainlineBookmark::class.java))
        "difficulty" -> if (json == null) dao.deleteVersion("difficulty:$id") else putRecord("difficulty:$id", read(DifficultyFeedback::class.java))
        "wrongcontent" -> { val value = read(WrongMeta::class.java); updateWrongMeta(id) { value } }
        "imagecaption" -> { val old = s.images.first { it.id == id }; dao.putImages(listOf(old.copy(caption = requireNotNull(json).str("caption")!!))) }
        "reflection" -> if (json == null) dao.deleteReflection(id) else dao.putReflections(listOf(read(DailyReflection::class.java)))
        "availability" -> {
            val old = s.availability.firstOrNull { it.id == id }
            val next = json?.let { read(StudyAvailability::class.java) }
            val days = listOfNotNull(old?.dayOfWeek, next?.dayOfWeek).toSet()
            require(days.isNotEmpty()) { "窗口不存在" }
            val rows = s.availability.filterNot { it.id == id } + listOfNotNull(next)
            saveAvailabilityAll(days.associateWith { d -> rows.filter { it.dayOfWeek == d }.also { require(it.isNotEmpty()) { "一天至少保留一个窗口；休息日请设置 rest=true" } } })
        }
        else -> error("不开放的数据类型")
    }
}

internal suspend fun Repository.undoAiLocal(record: AiActionRecord): String {
    val request = JsonParser.parseString(record.request).asJsonObject
    val args = request.getAsJsonObject("args")
    val call = AiActionCall(record.tool, record.requestId, args, record.request)
    require(record.after.isNotBlank() && aiLocalValue(call) == record.after) { "这条数据之后又改过，没有覆盖你的新内容" }
    val json = JsonParser.parseString(record.before).takeUnless { it.isJsonNull }?.asJsonObject
    writeAiLocal(args.str("type")!!, args.str("id") ?: "current", json)
    appendOperation("ai-undo-local", record.id, "撤回助手本地数据修改")
    return "已恢复本次修改前的数据，其他记录保留"
}
