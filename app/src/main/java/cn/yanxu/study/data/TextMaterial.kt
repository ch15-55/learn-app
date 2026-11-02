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
    // 2026-11-02（A39）：把旧的聚合行一次性拆成每份一行，之后不再有大行。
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

/** 旧的单行聚合记录 id（兼容读取）。 */
const val LEGACY_TEXT_MATERIALS = "text-materials"

/** 每份资料一行的记录前缀。 */
const val TEXT_MATERIAL_PREFIX = "text-material:"
