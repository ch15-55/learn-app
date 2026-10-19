package cn.yanxu.study.data

import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room.withTransaction
import java.io.File
import java.util.UUID

/** C50：本机 PDF 资料。只保存副本；哪一页是否已 OCR 由文字资料记录决定。 */
data class PdfMaterial(
    val id: String,
    val name: String,
    val fileName: String,
    val pageCount: Int,
    val createdAt: Long = System.currentTimeMillis()
)

suspend fun Repository.importPdf(uri: Uri, name: String): PdfMaterial = db.withTransaction {
    val dir = File(context.filesDir, "pdf-materials").apply { mkdirs() }
    val id = UUID.randomUUID().toString()
    val file = File(dir, "$id.pdf")
    context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
        ?: error("无法读取所选 PDF")
    val pages = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { renderer -> renderer.pageCount }
    }
    require(pages in 1..3000) { "PDF 页数不合法或文件损坏" }
    val material = PdfMaterial(id, name.ifBlank { "PDF ${pages}页" }.take(80), file.name, pages)
    putRecord("pdf-materials", (snapshot().pdfMaterials().filter { it.id != id } + material).takeLast(20))
    appendOperation("pdf-material", id, "导入 PDF ${material.name}（$pages 页）")
    material
}

suspend fun Repository.deletePdfMaterial(id: String) = db.withTransaction {
    val old = snapshot().pdfMaterials().firstOrNull { it.id == id }
    putRecord("pdf-materials", snapshot().pdfMaterials().filter { it.id != id })
    old?.let { runCatching { File(File(context.filesDir, "pdf-materials"), it.fileName).delete() } }
    appendOperation("pdf-material-delete", id, "删除 PDF 副本；已 OCR 的文字仍保留")
    Unit
}

fun StudySnapshot.pdfMaterials(): List<PdfMaterial> = record<List<PdfMaterial>>("pdf-materials").orEmpty()
