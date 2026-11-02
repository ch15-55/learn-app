package cn.yanxu.study.data

import androidx.room.withTransaction
import java.util.UUID

/** C50：用户导入的纯文字资料（TXT/粘贴）。不做 OCR，不把扫描页伪装成可搜索。 */
data class TextMaterial(
    val id: String,
    val name: String,
    val text: String,
    val taskId: String = "",
    val book: String = "",
    val pdfId: String = "",
    /** 来自 PDF OCR 时的真实页码；粘贴文字没有页码时为 0。 */
    val page: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

object TextMaterialLimits {
    const val MAX_MATERIALS = 500
    const val MAX_TEXT_CHARS = 200_000

    /**
     * 2026-11-02（A39 第三轮）：单份资料的**序列化字节上限**。
     *
     * 下面是本轮**实测**出来的字节数（Gson 默认 html-safe 转义，正文原样进 JSON）：
     *
     * | 20 万字符的正文 | 记录字节数 |
     * |---|---|
     * | 纯 ASCII | 200,105 |
     * | 中文 | 600,105 |
     * | 引号与反斜杠 | 400,105 |
     * | 换行与制表 | 400,105 |
     * | 控制字符（``）或 `<>&='` | **1,200,105**（最坏：每个字符 6 字节 `\\u00XX`） |
     *
     * 所以 [MAX_TEXT_CHARS] 内的**任何**合法样本最坏是 1,200,105 字节。
     * 上限取 1.25MiB = 1,310,720 字节，保证"字符上限内的样本一定放得下"，
     * 同时远小于 SQLite CursorWindow 的 2MiB —— 单行读得动，不会触发整行读失败。
     *
     * 这不是照搬聊天的 512KB 护栏：聊天消息的正文上限是 12,000 字，
     * 资料的正文上限是 200,000 字，量级本来就不同；这里按**实测**取值。
     */
    const val MAX_RECORD_BYTES = 1_310_720

    /**
     * 2026-11-02（A39 第三轮）：全部资料的**序列化字节总量上限** = 16MiB。
     *
     * 资料正文全部进 `data.json`（备份的元数据条目），而 `data.json` 的单项上限是
     * [BackupLimits.MAX_METADATA_BYTES] = 32MiB。取一半做资料额度，
     * 剩下的一半留给任务、聊天、错题、课表等其它元数据。
     *
     * **允许保存的资料总量因此与备份上限自洽**：合法档案的 `data.json` 一定放得进备份，
     * 不会出现"能存进去、备份不出去"的档案。
     *
     * 改前的问题（实测）：500 份 × 20 万汉字 ≈ 286MiB、最坏 ≈ 572MiB，
     * 早已超过 32MiB 的 `data.json` 上限与 512MiB 的备份总量上限；
     * 一次性构造这批资料还会直接 `OutOfMemoryError`。
     */
    const val MAX_TOTAL_BYTES = 16L * 1024 * 1024

    /**
     * 2026-11-02（A39 复核）：旧聚合行超过这个字符数时，启动期就要先拆分。
     * 它的意义是"这行大到整行读不动"：SQLite 的 CursorWindow 装不下时，
     * 连 `snapshot()` 的全表读取都会抛异常，迁移根本走不到。
     */
    const val LEGACY_ROW_CHARS = 300_000
}

/**
 * R02：持久资料达到上限时明确拒绝，不再用 takeLast 静默淘汰旧资料。
 * 第 501 份会失败并保留原来的 500 份；用户可先删除不再需要的副本。
 */
suspend fun Repository.saveTextMaterial(
    name: String,
    text: String,
    taskId: String = "",
    book: String = "",
    pdfId: String = "",
    page: Int = 0,
    id: String = UUID.randomUUID().toString()
): String = db.withTransaction {
    require(name.isNotBlank() && text.isNotBlank()) { "资料名称和文字不能为空" }
    // 2026-11-02（A38）：正文不再静默截断。
    // 旧实现 take(MAX_TEXT_CHARS) 会悄悄丢掉后半段，界面却按"保存成功"清空输入，
    // 用户以为整份资料都在，之后再也搜不到那一段。
    require(text.length <= TextMaterialLimits.MAX_TEXT_CHARS) {
        "文字资料超过 ${TextMaterialLimits.MAX_TEXT_CHARS} 字上限；请分段落保存或删减后再保存，不会静默丢掉后半段"
    }
    val existing = snapshot().textMaterials()
    require(existing.size < TextMaterialLimits.MAX_MATERIALS || existing.any { it.id == id }) {
        "文字/OCR 资料已达 ${TextMaterialLimits.MAX_MATERIALS} 份上限，请先删除不再需要的资料，不会自动淘汰旧资料"
    }
    // 2026-11-02（A39 复核）：把旧的聚合行一次性拆成每份一行，之后不再有大行。
    // 2026-11-02（A39 复核）：迁移用**分行的内容**，不拿旧聚合行覆盖已经写好的新行。
    val legacy = snapshot().record<List<TextMaterial>>(LEGACY_TEXT_MATERIALS).orEmpty()
    if (legacy.isNotEmpty()) {
        legacy.forEach { item ->
            if (snapshot().record<TextMaterial>("$TEXT_MATERIAL_PREFIX${item.id}") != null) return@forEach
            putRecord("$TEXT_MATERIAL_PREFIX${item.id}", item)
        }
        dao.deleteVersion(LEGACY_TEXT_MATERIALS)
    }
    val clean = TextMaterial(
        id = id,
        name = name.trim().take(80),
        text = text,
        taskId = taskId,
        book = book.trim().take(80),
        pdfId = pdfId,
        page = page.coerceAtLeast(0)
    )
    // 2026-11-02（A39 第三轮）：字节上限。
    // 字符上限管的是"用户能写多少字"，字节上限管的是"这一行/这一库到底多大"：
    // 单份按实测取 1.25MiB（字符上限内的任何样本都放得下），总量按 16MiB
    // —— 与备份 data.json 的 32MiB 上限自洽，合法档案一定备份得出去。
    // 超限时明确拒绝，不截断正文、不丢附件。
    val recordBytes = gson.toJson(clean).toByteArray(Charsets.UTF_8).size
    require(recordBytes <= TextMaterialLimits.MAX_RECORD_BYTES) {
        "这份资料的正文有 $recordBytes 字节，超过单份上限 ${TextMaterialLimits.MAX_RECORD_BYTES} 字节；" +
            "请分段落保存，不会静默丢掉后半段"
    }
    val totalBytes = snapshot().textMaterialBytes()
    require(totalBytes + recordBytes <= TextMaterialLimits.MAX_TOTAL_BYTES) {
        "文字/OCR 资料总量已达 ${totalBytes / 1024 / 1024}MiB，加上这一份会超过 " +
            "${TextMaterialLimits.MAX_TOTAL_BYTES / 1024 / 1024}MiB 上限；" +
            "请先删除不再需要的资料（不会自动淘汰），不会截断任何正文"
    }
    putRecord("text-material:$id", clean)
    appendOperation("text-material", id, "导入文字资料 ${name.take(40)}")
    id
}

/**
 * R04：同一 PDF 同一页重新 OCR 使用稳定记录 ID 替换旧版本，搜索命中与打开的页始终对应同一份文字。
 */
suspend fun Repository.savePdfPageText(pdfId: String, page: Int, name: String, text: String): String {
    require(pdfId.isNotBlank() && page >= 1) { "PDF 页码不合法" }
    return saveTextMaterial(
        name = name,
        text = text,
        pdfId = pdfId,
        page = page,
        id = "pdf-$pdfId-p$page"
    )
}

suspend fun Repository.deleteTextMaterial(id: String) = db.withTransaction {
    // 2026-11-02（A39）：资料已按份分行存放，删除要同时清掉这一行。
    dao.deleteVersion("text-material:$id")
    val legacy = snapshot().record<List<TextMaterial>>(LEGACY_TEXT_MATERIALS).orEmpty()
    if (legacy.any { it.id == id }) {
        val remaining = legacy.filterNot { it.id == id }
        if (remaining.isEmpty()) dao.deleteVersion(LEGACY_TEXT_MATERIALS) else putRecord(LEGACY_TEXT_MATERIALS, remaining)
    }
    appendOperation("text-material-delete", id, "删除文字资料；不影响任务和错题")
    Unit
}

/**
 * 2026-11-02（A39）：文字/OCR 资料改为**每份一行**（text-material:<id>）。
 * 最多 500 份 × 每份 20 万字全塞在一个 JSON 行里，会触及单行读取与内存上限，
 * snapshot 又是全表读取，影响面可能扩到整个 App。
 * 旧的聚合行（text-materials）仍可读；超大旧行在**启动期**先拆分（见 Repository.migrateOversizedTextMaterials），
 * 首次写入时也会拆一次。
 *
 * 2026-11-02（A39 复核）：合并时**分行优先**。
 * 旧聚合行与分行同 id 时，分行是后来写的，不能被旧内容盖掉。
 */
fun StudySnapshot.textMaterials(): List<TextMaterial> {
    val legacy = record<List<TextMaterial>>(LEGACY_TEXT_MATERIALS).orEmpty()
    val perItem = versions.filter { it.id.startsWith(TEXT_MATERIAL_PREFIX) }
        .mapNotNull { record<TextMaterial>(it.id) }
    return (perItem + legacy).distinctBy { it.id }.sortedBy { it.createdAt }
}

/**
 * 2026-11-02（A39 第三轮）：已存资料的**实际存储字节数**（UTF-8）。
 *
 * 直接量 `versions` 里那一行的 `description` —— 它就是落库的 JSON，
 * 量的是真实行大小，不是"按字符数估"。旧聚合行也算进去：
 * 迁移前它与分行同时存在，`data.json` 里两份都要占地方。
 */
fun StudySnapshot.textMaterialBytes(): Long {
    val perItem = versions.filter { it.id.startsWith(TEXT_MATERIAL_PREFIX) }
        .sumOf { it.description.toByteArray(Charsets.UTF_8).size.toLong() }
    val legacy = versions.firstOrNull { it.id == LEGACY_TEXT_MATERIALS }
        ?.description?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L
    return perItem + legacy
}

/** 旧的单行聚合记录 id（兼容读取）。 */
const val LEGACY_TEXT_MATERIALS = "text-materials"

/** 每份资料一行的记录前缀。 */
const val TEXT_MATERIAL_PREFIX = "text-material:"
