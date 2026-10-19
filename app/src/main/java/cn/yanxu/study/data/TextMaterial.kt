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
    val createdAt: Long = System.currentTimeMillis()
)

suspend fun Repository.saveTextMaterial(name: String, text: String, taskId: String = "", book: String = "", pdfId: String = ""): String = db.withTransaction {
    require(name.isNotBlank() && text.isNotBlank()) { "资料名称和文字不能为空" }
    val id = UUID.randomUUID().toString()
    val list = snapshot().textMaterials().filter { it.id != id } + TextMaterial(id, name.trim().take(80), text.take(200_000), taskId, book.trim().take(80), pdfId)
    putRecord("text-materials", list.takeLast(40))
    appendOperation("text-material", id, "导入文字资料 ${name.take(40)}")
    id
}

suspend fun Repository.deleteTextMaterial(id: String) = db.withTransaction {
    putRecord("text-materials", snapshot().textMaterials().filter { it.id != id })
    appendOperation("text-material-delete", id, "删除文字资料；不影响任务和错题")
    Unit
}

fun StudySnapshot.textMaterials(): List<TextMaterial> = record<List<TextMaterial>>("text-materials").orEmpty()
