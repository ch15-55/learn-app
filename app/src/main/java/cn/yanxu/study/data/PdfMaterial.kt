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
    /** 磁盘上的资料目录名。备份 ZIP 里的前缀是另一回事，别混用。 */
    const val DIRECTORY = "pdf-materials"
}

/** 2026-11-02（A40）：待删的 PDF 原件。事务提交后才真正删文件；没删掉的留在这里等重试。 */
data class PdfPendingDelete(val id: String, val fileName: String, val at: Long = System.currentTimeMillis())

/** 待删清单的记录 id。 */
const val PDF_PENDING_DELETE = "pdf-pending-delete"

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

/**
 * 2026-11-02（A40）：删除 PDF 资料。
 *
 * 顺序改了：**先提交事务，再删物理文件**。
 * 之前文件删除在事务里，事务回滚（取消、日志写失败、进程终止）时数据库引用会恢复，
 * 而 PDF 字节已经被删掉 —— 记录存在但文件丢失。
 *
 * 现在：
 * 1. 事务里只改记录 + 写待删清单 + 写操作日志，一起提交；
 * 2. 事务提交之后才删物理文件 —— 这时数据库已经不引用它，不会留下悬空引用；
 * 3. 文件删不掉（被占用等）就留在待删清单里，下次启动重试；删成功再从清单里去掉。
 */
suspend fun Repository.deletePdfMaterial(id: String): String {
    val pending = db.withTransaction {
        val old = snapshot().pdfMaterials().firstOrNull { it.id == id } ?: return@withTransaction emptyList()
        putRecord("pdf-materials", snapshot().pdfMaterials().filter { it.id != id })
        val item = PdfPendingDelete(old.id, old.fileName)
        putRecord(PDF_PENDING_DELETE, snapshot().record<List<PdfPendingDelete>>(PDF_PENDING_DELETE).orEmpty() + item)
        appendOperation("pdf-material-delete", id, "删除 PDF 副本；已 OCR 的文字仍保留")
        listOf(item)
    }
    // 事务已经提交：这时删文件是安全的，数据库不再引用它。
    var deferred = false
    pending.forEach { item ->
        if (!deletePdfFileNow(item)) deferred = true
    }
    return if (deferred) {
        "PDF 副本已从资料库移除；文件暂时删不掉，会在下次启动时重试清理"
    } else {
        "PDF 副本已删除；已 OCR 的文字仍保留"
    }
}

/**
 * 真正删掉一个 PDF 原件。文件不存在也算成功（幂等）。
 * 返回 false 表示这次没删掉，待删清单里要留着等下次重试。
 */
suspend fun Repository.deletePdfFileNow(item: PdfPendingDelete): Boolean {
    val file = File(File(context.filesDir, PdfLimits.DIRECTORY), item.fileName)
    val done = runCatching { !file.exists() || file.delete() }.getOrDefault(false)
    if (done) removePendingPdfDelete(item.fileName)
    return done
}

/** 从待删清单里去掉一条已经删成功的记录。 */
private suspend fun Repository.removePendingPdfDelete(fileName: String) = db.withTransaction {
    val current = snapshot().record<List<PdfPendingDelete>>(PDF_PENDING_DELETE).orEmpty()
    val rest = current.filterNot { it.fileName == fileName }
    if (rest.size != current.size) putRecord(PDF_PENDING_DELETE, rest)
}

/**
 * 2026-11-02（A40）：重试没删完的 PDF 原件。
 *
 * 进程在"事务已提交、文件还没删"之间被杀时，文件成了没有索引的孤立文件。
 * 启动时重试一次：只删**数据库里已经不再引用**的那些，不会误删仍在用的原件。
 * 返回这次真正删掉的数量。
 */
suspend fun Repository.retryPendingPdfDeletes(): Int = db.withTransaction {
    val pending = snapshot().record<List<PdfPendingDelete>>(PDF_PENDING_DELETE).orEmpty()
    if (pending.isEmpty()) return@withTransaction 0
    val referenced = snapshot().pdfMaterials().map { it.fileName }.toSet()
    val dir = File(context.filesDir, PdfLimits.DIRECTORY)
    var removed = 0
    val stillPending = mutableListOf<PdfPendingDelete>()
    pending.forEach { item ->
        if (item.fileName in referenced) {
            // 又被引用了（同名重新导入等），不能再删，也不能继续留在待删清单里。
            return@forEach
        }
        val file = File(dir, item.fileName)
        val done = runCatching { !file.exists() || file.delete() }.getOrDefault(false)
        if (done) removed++ else stillPending += item
    }
    if (stillPending.size != pending.size) putRecord(PDF_PENDING_DELETE, stillPending)
    removed
}

fun StudySnapshot.pdfMaterials(): List<PdfMaterial> = record<List<PdfMaterial>>("pdf-materials").orEmpty()

/** 待删清单。备份与恢复都会带着它走；恢复后重试即可。 */
fun StudySnapshot.pendingPdfDeletes(): List<PdfPendingDelete> = record<List<PdfPendingDelete>>(PDF_PENDING_DELETE).orEmpty()
