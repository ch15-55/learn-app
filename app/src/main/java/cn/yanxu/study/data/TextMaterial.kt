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
    val existing = snapshot().textMaterials()
    require(existing.size < TextMaterialLimits.MAX_MATERIALS || existing.any { it.id == id }) {
        "文字/OCR 资料已达 ${TextMaterialLimits.MAX_MATERIALS} 份上限，请先删除不再需要的资料，不会自动淘汰旧资料"
    }
    val clean = TextMaterial(
        id = id,
        name = name.trim().take(80),
        text = text.take(TextMaterialLimits.MAX_TEXT_CHARS),
        taskId = taskId,
        book = book.trim().take(80),
        pdfId = pdfId,
        page = page.coerceAtLeast(0)
    )
    putRecord("text-materials", existing.filter { it.id != id } + clean)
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
    putRecord("text-materials", snapshot().textMaterials().filter { it.id != id })
    appendOperation("text-material-delete", id, "删除文字资料；不影响任务和错题")
    Unit
}

fun StudySnapshot.textMaterials(): List<TextMaterial> = record<List<TextMaterial>>("text-materials").orEmpty()
