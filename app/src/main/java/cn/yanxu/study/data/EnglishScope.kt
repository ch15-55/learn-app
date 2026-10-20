package cn.yanxu.study.data

import cn.yanxu.study.engine.bookTocs
import com.google.gson.Gson
import java.time.LocalDate

/**
 * 2.0.11：英语两条基础线的**范围来源**。
 *
 * 以前的判定只有「记录字符串长度 > 2」——随便写一句 "ok" 就能把「英语基础已覆盖」
 * 翻成 true，进而对外宣称一轮基础已经结束。这里改成**结构化记录 + 显式校验**：
 * 空 JSON、任意文本、只填了书名、残缺的目录、未经用户确认的草稿，
 * 都不能把英语基础标为已覆盖。
 *
 * 字段一律可空：Gson 反序列化不会跑 Kotlin 默认值，缺字段就是 null，
 * 所以判据必须自己写，不能依赖默认值（旧绑定迁移已经吃过一次这个亏）。
 *
 * 记录区分两件事：
 * - **能学/能排的内容**：词表的单元批次、篇目清单；
 * - **整本范围是否已确认**：`complete` + `confirmedAt`，只由用户显式确认时写入。
 * 词表首页只能证明样例，不能证明整本词表完整；目录能支持篇目范围，
 * 也不等于学生掌握了整篇正文。两者不混为一谈。
 */
data class VocabularyScope(
    val book: String? = null,
    val edition: String? = null,
    /** 词书总词数。用户按实物填写，不要求逐词录入。 */
    val totalWords: Int? = null,
    /** 词书划分出的背诵单元/批次数。 */
    val unitCount: Int? = null,
    /** 只作样例证据，不能证明整本词表完整。 */
    val sampleWords: List<String>? = null,
    /** 来源：用户手填 / 教材目录索引 / AI 草稿。 */
    val source: String? = null,
    /** 是否覆盖整本词表；只确认了样例时必须为 false。 */
    val complete: Boolean? = null,
    /** 用户确认时间。未经确认的草稿没有这个。 */
    val confirmedAt: Long? = null
) {
    /** 只有书名不算范围；词数、单元数、整本确认、确认时间缺一不可。 */
    fun isUsable(): Boolean =
        !book.isNullOrBlank() && (totalWords ?: 0) > 0 && (unitCount ?: 0) > 0 &&
            complete == true && (confirmedAt ?: 0) > 0

    fun unitLabel(): String = book.orEmpty().ifBlank { "词书" } +
        (edition?.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: "")

    fun summary(): String = if (isUsable()) {
        "${unitLabel()}：${totalWords} 词 / ${unitCount} 个单元，已确认整本范围"
    } else {
        "${unitLabel()}：范围尚未确认（词数 ${totalWords ?: 0} / 单元 ${unitCount ?: 0}）"
    }
}

/** 真题篇目的一行：年份、套号、篇号、标题、页码定位与是否已核实页码。 */
data class PassageRef(
    val year: Int? = null,
    val set: Int? = null,
    val passage: Int? = null,
    val title: String? = null,
    val locator: String? = null,
    val pageVerified: Boolean? = null
) {
    fun identity(): String = listOfNotNull(
        year?.takeIf { it > 0 }?.toString(),
        set?.takeIf { it > 0 }?.let { "第${it}套" },
        passage?.takeIf { it > 0 }?.let { "Text$it" }
    ).joinToString(" ").ifBlank { title.orEmpty() }
}

/**
 * 英语阅读的篇目范围。来源可以是教材目录索引（可核对的书+版次+条目+页码），
 * 也可以是用户手填的篇目清单。
 */
data class ReadingScope(
    val book: String? = null,
    val edition: String? = null,
    val passages: List<PassageRef>? = null,
    val source: String? = null,
    val complete: Boolean? = null,
    val confirmedAt: Long? = null
) {
    /** 书名、篇目清单、整本确认、确认时间缺一不可。 */
    fun isUsable(): Boolean =
        !book.isNullOrBlank() && !passages.isNullOrEmpty() &&
            complete == true && (confirmedAt ?: 0) > 0

    fun scopeLabel(): String = book.orEmpty().ifBlank { "真题册" } +
        (edition?.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: "")

    fun summary(): String = if (isUsable()) {
        "${scopeLabel()}：${passages?.size ?: 0} 篇已核对篇目，已确认范围"
    } else {
        "${scopeLabel()}：篇目范围尚未确认（${passages?.size ?: 0} 篇）"
    }
}

const val VOCABULARY_SCOPE_RECORD = "vocabulary-scope"
const val READING_SCOPE_RECORD = "reading-passages"

/**
 * 读范围记录。解析失败或旧记录缺字段时返回 null（保守：不当作已覆盖，也不删原内容）。
 */
fun StudySnapshot.vocabularyScope(): VocabularyScope? = recordTyped<VocabularyScope>(VOCABULARY_SCOPE_RECORD)
fun StudySnapshot.readingScope(): ReadingScope? = recordTyped<ReadingScope>(READING_SCOPE_RECORD)

private inline fun <reified T> StudySnapshot.recordTyped(id: String): T? = record<T>(id)

/**
 * 写入英语词汇范围。`complete` 只有在用户显式确认整本词表时才是 true；
 * 只登记了样例时写入 complete=false —— 这样它**不会**把英语基础标成已覆盖。
 * 写入后经现有领域入口更新计划；取消/校验失败不写记录、不改计划。
 */
suspend fun Repository.saveVocabularyScope(
    book: String,
    edition: String,
    totalWords: Int,
    unitCount: Int,
    sampleWords: List<String> = emptyList(),
    source: String = "用户手填",
    confirmed: Boolean,
    replan: Boolean = true
): String {
    require(book.isNotBlank()) { "请先写明词书名" }
    require(totalWords > 0) { "请填写词书总词数" }
    require(unitCount > 0) { "请填写词书的单元数" }
    val scope = VocabularyScope(
        book = book.trim(), edition = edition.trim(), totalWords = totalWords, unitCount = unitCount,
        sampleWords = sampleWords.map { it.trim() }.filter { it.isNotBlank() },
        source = source.trim().ifBlank { "用户手填" },
        complete = confirmed,
        confirmedAt = if (confirmed) System.currentTimeMillis() else 0L
    )
    putRecord(VOCABULARY_SCOPE_RECORD, scope)
    if (confirmed && replan) replanForward(maxOf(java.time.LocalDate.now(), java.time.LocalDate.parse(snapshot().profile.startDate)))
    return if (confirmed) {
        "已确认词汇范围：${scope.summary()}。计划已按这个范围更新；不代表你已经背完这些词。"
    } else {
        "已登记词汇样例：${scope.summary()}。样例不能证明整本词表完整，英语词汇基础仍按「范围待核实」处理。"
    }
}

/**
 * 写入英语阅读篇目范围。篇目来自教材目录索引或用户手填；
 * 同样只有显式确认整本篇目范围时 complete 才为 true。
 */
suspend fun Repository.saveReadingScope(
    book: String,
    edition: String,
    passages: List<PassageRef>,
    source: String = "用户手填",
    confirmed: Boolean,
    replan: Boolean = true
): String {
    require(book.isNotBlank()) { "请先写明真题册名" }
    require(passages.isNotEmpty()) { "请先录入至少一篇篇目" }
    val scope = ReadingScope(
        book = book.trim(), edition = edition.trim(),
        passages = passages.filter { it.identity().isNotBlank() },
        source = source.trim().ifBlank { "用户手填" },
        complete = confirmed,
        confirmedAt = if (confirmed) System.currentTimeMillis() else 0L
    )
    putRecord(READING_SCOPE_RECORD, scope)
    if (confirmed && replan) replanForward(maxOf(java.time.LocalDate.now(), java.time.LocalDate.parse(snapshot().profile.startDate)))
    return if (confirmed) {
        "已确认阅读篇目范围：${scope.summary()}。计划已按这个范围更新；篇目在范围内不等于已经掌握。"
    } else {
        "已登记阅读篇目：${scope.summary()}。篇目清单未确认前，英语阅读基础仍按「范围待核实」处理。"
    }
}

/** 撤回英语范围确认：记录删除，范围回到「待核实」，计划随之重排。历史完成记录与成绩不动。 */
suspend fun Repository.clearEnglishScope(kind: String): String {
    val id = when (kind) {
        "vocabulary" -> VOCABULARY_SCOPE_RECORD
        "reading" -> READING_SCOPE_RECORD
        else -> error("未知的英语范围类型：$kind")
    }
    dao.deleteVersion(id)
    replanForward(maxOf(java.time.LocalDate.now(), java.time.LocalDate.parse(snapshot().profile.startDate)))
    return if (kind == "vocabulary") {
        "已撤回词汇范围确认，英语词汇基础重新按「范围待核实」处理。"
    } else {
        "已撤回阅读篇目范围确认，英语阅读基础重新按「范围待核实」处理。"
    }
}

/**
 * 从教材目录索引生成篇目清单：目录是用户已经录入并逐行核实页码的可核对来源，
 * 不用另造一套英语管理系统。目录里没有的篇目不会被编造出来。
 */
fun StudySnapshot.passagesFromBookToc(book: String, edition: String): List<PassageRef> =
    bookTocs().firstOrNull { it.book == book && (edition.isBlank() || it.edition == edition) }
        ?.entries.orEmpty()
        .mapNotNull { entry ->
            val title = entry.title.trim()
            if (title.isBlank()) null else PassageRef(
                title = title,
                locator = entry.page?.let { "P$it" },
                pageVerified = entry.pageVerified
            )
        }
