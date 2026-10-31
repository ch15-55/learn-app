package cn.yanxu.study.data

import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** C50：本机 PDF 资料。只保存副本；哪一页是否已 OCR 由文字资料记录决定。 */
data class PdfMaterial(
    val id: String,
    val name: String,
    val fileName: String,
    val pageCount: Int,
    val createdAt: Long = System.currentTimeMillis()
)

object PdfLimits {
    const val MAX_PDF_BYTES = BackupLimits.MAX_ATTACHMENT_BYTES
    const val MAX_PAGES = 3000
    const val MAX_MATERIALS = 100
}

/**
 * R17：先写临时文件、限量读取、校验页数与文件头，全部通过后再发布为正式副本。
 * 失败或空间不足时删除临时文件，不在 pdf-materials 留下没有索引的孤立文件。
 */
suspend fun Repository.importPdf(uri: Uri, name: String): PdfMaterial = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, "pdf-materials").apply { mkdirs() }
    val existing = snapshot().pdfMaterials()
    require(existing.size < PdfLimits.MAX_MATERIALS) {
        "PDF 资料已达 ${PdfLimits.MAX_MATERIALS} 份上限，请先删除不再需要的副本，不会自动淘汰旧资料"
    }
    val id = UUID.randomUUID().toString()
    val part = File(dir, "$id.part")
    val finalFile = File(dir, "$id.pdf")
    try {
        val input = context.contentResolver.openInputStream(uri) ?: error("无法读取所选 PDF")
        input.use { stream ->
            part.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= PdfLimits.MAX_PDF_BYTES) { "PDF 超过 200MiB 上限，未导入" }
                    out.write(buffer, 0, read)
                }
            }
        }
        require(part.isFile && part.length() > 8) { "所选 PDF 为空或无法读取" }
        val header = part.inputStream().use { input -> ByteArray(1024).also { input.read(it) } }.toString(Charsets.ISO_8859_1)
        require(header.contains("%PDF-")) { "所选文件不是 PDF" }
        val pages = ParcelFileDescriptor.open(part, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer -> renderer.pageCount }
        }
        require(pages in 1..PdfLimits.MAX_PAGES) { "PDF 页数不合法或文件损坏" }
        currentCoroutineContext().ensureActive()
        try {
            Files.move(part.toPath(), finalFile.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            part.copyTo(finalFile, overwrite = false)
            part.delete()
        }
        val material = PdfMaterial(id, name.ifBlank { "PDF ${pages}页" }.take(80), finalFile.name, pages)
        try {
            db.withTransaction {
                putRecord("pdf-materials", snapshot().pdfMaterials().filter { it.id != id } + material)
                appendOperation("pdf-material", id, "导入 PDF ${material.name}（$pages 页）")
            }
        } catch (e: Exception) {
            finalFile.delete()
            throw e
        }
        material
    } catch (e: Exception) {
        part.delete()
        finalFile.delete()
        throw e
    }
}

suspend fun Repository.deletePdfMaterial(id: String) = db.withTransaction {
    val old = snapshot().pdfMaterials().firstOrNull { it.id == id }
    putRecord("pdf-materials", snapshot().pdfMaterials().filter { it.id != id })
    old?.let { runCatching { File(File(context.filesDir, "pdf-materials"), it.fileName).delete() } }
    appendOperation("pdf-material-delete", id, "删除 PDF 副本；已 OCR 的文字仍保留")
    Unit
}

fun StudySnapshot.pdfMaterials(): List<PdfMaterial> = record<List<PdfMaterial>>("pdf-materials").orEmpty()
