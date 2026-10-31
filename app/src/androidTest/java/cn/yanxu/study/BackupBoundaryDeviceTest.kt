package cn.yanxu.study

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import com.google.gson.JsonObject
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 本轮 D1/D2/D3 的设备侧边界用例，全部合成数据。
 *
 * 覆盖：
 * - D1：内部安全副本带应用自己的标记才能拿到内部上限；外部 ZIP 即使改名也仍按 512MiB 拒绝。
 * - D2：未完成产物用 .part 区分；连续失败/取消后**有效副本保留**且数量当场收敛到约定上限；
 *   回滚失败时本轮副本被保留并在错误信息中指明位置。
 * - D3：校验和正确但 PDF 描述损坏的备份必须被拒绝，且原库与附件不变。
 */
class BackupBoundaryDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private lateinit var backups: BackupManager
    private lateinit var dir: File
    private var originalSafety = setOf<String>()
    private var originalStages = setOf<String>()

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        db = Room.inMemoryDatabaseBuilder(app, StudyDatabase::class.java).build()
        repo = Repository(app, db); backups = BackupManager(repo); repo.initialize(false)
        val s = repo.snapshot()
        repo.dao.put(s.profile.copy(onboarded = true, startDate = "2026-10-31"))
        repo.dao.putTasks(listOf(LearningTask("boundary-task", s.nodes.first().id, "2026-10-31", "合成身份", 25, kind = "自定义", note = "已保存笔记")))
        repo.putRecord("task-note-draft:boundary-task", "未提交草稿")
        dir = File(app.cacheDir, "boundary-${UUID.randomUUID()}").apply { mkdirs() }
        originalSafety = app.filesDir.list().orEmpty().filter { it.startsWith("before-restore-") }.toSet()
        originalStages = app.cacheDir.list().orEmpty().filter { it.startsWith("restore-") || it.startsWith("export-") }.toSet()
    }

    @After fun teardown() {
        if (::db.isInitialized) db.close()
        if (::dir.isInitialized) dir.deleteRecursively()
        if (::dir.isInitialized) app.filesDir.listFiles().orEmpty()
            .filter { it.name.startsWith("before-restore-") && it.name !in originalSafety }.forEach { it.delete() }
    }

    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private suspend fun identity() = digest(repo.gson.toJson(repo.snapshot()).toByteArray())
    private fun assertNoStages() = assertEquals(originalStages, app.cacheDir.list().orEmpty().filter { it.startsWith("restore-") || it.startsWith("export-") }.toSet())

    private fun pad(out: java.io.OutputStream, bytes: Long) {
        val buffer = ByteArray(64 * 1024) { 120 }
        var remaining = bytes
        while (remaining > 0) { val n = minOf(buffer.size.toLong(), remaining).toInt(); out.write(buffer, 0, n); remaining -= n }
    }

    /** 合成的、真正能被 PdfRenderer 打开的单页 PDF。 */
    internal fun pdf(file: File, bytes: Long) {
        val content = "q 1 0 0 rg 10 10 30 30 re f Q\n"
        val pieces = listOf(
            "%PDF-1.4\n",
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
            "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 200] /Contents 4 0 R >>\nendobj\n",
            "4 0 obj\n<< /Length ${content.length} >>\nstream\n${content}\nendstream\nendobj\n"
        )
        val offsets = mutableListOf<Long>(); var pos = pieces[0].length.toLong()
        pieces.drop(1).forEach { offsets += pos; pos += it.length }; offsets += pos
        var padding = bytes - pos - 300
        fun tail(xref: Long) = "\nendstream\nendobj\nxref\n0 6\n0000000000 65535 f \n" +
            offsets.joinToString("") { "%010d 00000 n \n".format(it) } +
            "trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n"
        repeat(5) {
            val prefix = "5 0 obj\n<< /Length $padding >>\nstream\n"
            val xref = pos + prefix.length + padding + "\nendstream\nendobj\n".length
            padding = bytes - pos - prefix.length - tail(xref).length
        }
        val prefix = "5 0 obj\n<< /Length $padding >>\nstream\n"
        val suffix = tail(pos + prefix.length + padding + "\nendstream\nendobj\n".length)
        file.outputStream().buffered(64 * 1024).use { out ->
            pieces.forEach { out.write(it.toByteArray()) }; out.write(prefix.toByteArray()); pad(out, padding); out.write(suffix.toByteArray())
        }
        assertEquals(bytes, file.length())
    }

    private fun render(file: File): Int = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { renderer ->
            renderer.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); bitmap.recycle()
            }
            renderer.pageCount
        }
    }

    private fun safeties() = app.filesDir.listFiles().orEmpty().filter { it.isFile && it.name.startsWith("before-restore-") && it.name.endsWith(".zip") }
    private fun partials() = app.filesDir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".part") }
    /** 本应用当前命名（带序号）的副本；旧格式副本不参与收敛。 */
    private fun ownedCopies() = safeties().filter { BackupSafetyPolicy.sequenceOf(it.name) != null }

    @Test fun safetyCopyCarriesTheApplicationMarkerAndUniqueMonotonicName() = runBlocking(Dispatchers.IO) {
        val archive = File(dir, "target.zip"); backups.export(Uri.fromFile(archive), false)
        val preview = backups.preview(Uri.fromFile(archive))
        backups.restore(preview)
        val safety = safeties().single { it.name !in originalSafety }
        assertTrue("Safety copy must use the owned naming: ${safety.name}", safety.name.startsWith("before-restore-s"))
        assertTrue("Safety copy must end with .zip: ${safety.name}", safety.name.endsWith(".zip"))
        assertEquals("Safety copy must carry a sequence", true, BackupSafetyPolicy.sequenceOf(safety.name) != null)
        val entries = java.util.zip.ZipFile(safety).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
        assertTrue("Safety copy must carry the internal marker: $entries", entries.contains("safety-internal.json"))
        assertTrue("Safety copy must carry checksums: $entries", entries.contains("checksums.json"))
        val marker = java.util.zip.ZipFile(safety).use { zip ->
            zip.getInputStream(zip.getEntry("safety-internal.json")).use { it.readBytes().toString(Charsets.UTF_8) }
        }
        val obj = com.google.gson.JsonParser.parseString(marker).asJsonObject
        assertEquals("yanxu-safety-internal", obj.get("format").asString)
        assertEquals(1, obj.get("version").asInt)
        assertTrue(obj.get("id").asString.isNotBlank())
        println("D2_MARKER name=${safety.name} entries=${entries.size} format=${obj.get("format").asString} sequence=${obj.get("sequence").asLong}")
    }

    @Test fun renamedExternalArchiveKeepsTheExternalLimitEvenInsideThePrivateDirectory() = runBlocking(Dispatchers.IO) {
        // 外部 ZIP 总量超过 512MiB，改名成 before-restore-* 放进应用私有目录：仍必须被明确拒绝。
        // 每条附件都低于 200MiB 单项上限，超的是总量，所以拒绝原因必须是 512MiB 而不是单项上限。
        val over = File(dir, "over-limit.zip")
        val entryBytes = 175L * 1024 * 1024
        ZipOutputStream(over.outputStream()).use { zip ->
            zip.setLevel(java.util.zip.Deflater.NO_COMPRESSION)
            repeat(3) { i ->
                zip.putNextEntry(ZipEntry("evidence/a$i.jpg")); pad(zip, entryBytes); zip.closeEntry()
            }
        }
        assertTrue("Fixture must exceed the external total limit: ${over.length()}", over.length() > BackupLimits.MAX_TOTAL_BYTES)
        val renamed = File(app.filesDir, "before-restore-s999-${System.currentTimeMillis()}-${UUID.randomUUID()}.zip")
        over.copyTo(renamed, overwrite = true)
        try {
            val error = runCatching { backups.preview(Uri.fromFile(renamed)) }.exceptionOrNull()
            assertNotNull("Renamed external archive must be rejected", error)
            assertTrue("Reason must be the external limit: ${error?.message}", error?.message.orEmpty().contains("512MiB"))
            assertTrue("Reason must not be the internal exception: ${error?.message}", !error?.message.orEmpty().contains("内部上限"))
            println("D1_RENAME_REJECT reason=${error?.message} unchanged=1/1")
        } finally { renamed.delete() }
    }

    @Test fun repeatedFailuresConvergeSafetyCopiesToTheDocumentedLimit() = runBlocking(Dispatchers.IO) {
        val archive = File(dir, "target.zip"); backups.export(Uri.fromFile(archive), false)
        val safetiesBefore = safeties().map { it.name }.toSet()
        // 升级前旧格式副本（无序号）不参与收敛，也绝不被应用删除：它们可能是唯一的恢复依据。
        val legacyBefore = safeties().count { BackupSafetyPolicy.sequenceOf(it.name) == null }
        repeat(6) { attempt ->
            val preview = backups.preview(Uri.fromFile(archive))
            val invalid = preview.copy(bundle = preview.bundle.copy(data = preview.bundle.data.copy(
                tasks = preview.bundle.data.tasks.map { it.copy(nodeId = "no-such-node") })))
            assertNotNull(runCatching { backups.restore(invalid) }.exceptionOrNull())
            // 失败后本轮已校验完整的副本必须保留，数量当场收敛到约定上限（协议 §3.4）。
            assertTrue("Safety copies must converge, attempt=$attempt, got ${ownedCopies().map { it.name }}",
                ownedCopies().size <= BackupSafetyPolicy.MAX_COPIES)
        }
        val kept = ownedCopies()
        assertEquals("Safety copies must converge to the documented limit", BackupSafetyPolicy.MAX_COPIES, kept.size)
        assertEquals("Legacy copies must never be deleted by the app", legacyBefore, safeties().count { BackupSafetyPolicy.sequenceOf(it.name) == null })
        // 保留下来的副本必须真的可恢复。
        val readable = kept.first { it.name !in safetiesBefore }
        val internal = backups.preview(Uri.fromFile(readable))
        try {
            assertEquals(repo.snapshot().tasks, internal.bundle.data.tasks)
            println("D2_CONVERGE kept=${kept.size} limit=${BackupSafetyPolicy.MAX_COPIES} legacyPreserved=$legacyBefore retainedRestorable=1/1")
        } finally { backups.discard(internal) }
        assertNoStages()
        assertEquals("No unfinished product may survive", 0, partials().size)
    }

    @Test fun unfinishedSafetyProductIsNotOfferedAsARecoverableCopy() = runBlocking(Dispatchers.IO) {
        val partial = File(app.filesDir, "before-restore-s888-${System.currentTimeMillis()}-${UUID.randomUUID()}.zip.part")
        partial.writeBytes(ByteArray(64) { 7 })
        val archive = File(dir, "target.zip"); backups.export(Uri.fromFile(archive), false)
        val preview = backups.preview(Uri.fromFile(archive))
        backups.restore(preview)
        assertTrue("Unfinished product must not be counted as a safety copy", partial.name !in safeties().map { it.name })
        assertEquals("Unfinished product must be reclaimed", 0, partials().size)
        println("D2_PARTIAL notOffered=1/1 reclaimed=1/1")
    }

    /**
     * D2：偏好回滚失败时，本轮安全副本是唯一的恢复依据，必须保留，并在错误信息里指明它。
     * 故障注入：让 shared_prefs 目录不可写，使偏好写入（含回滚时的偏好恢复）真实失败。
     */
    @Test fun preferenceRollbackFailureKeepsTheSafetyCopyAndNamesIt() = runBlocking(Dispatchers.IO) {
        val archive = File(dir, "target.zip"); backups.export(Uri.fromFile(archive), false)
        val preview = backups.preview(Uri.fromFile(archive))
        val invalid = preview.copy(bundle = preview.bundle.copy(data = preview.bundle.data.copy(
            tasks = preview.bundle.data.tasks.map { it.copy(nodeId = "no-such-node") })))
        val before = repo.snapshot()
        val originalPreferences = repo.exportPreferences()
        val prefsDir = File(app.applicationInfo.dataDir, "shared_prefs")
        val error = try {
            prefsDir.setWritable(false, false)
            runCatching { backups.restore(invalid) }.exceptionOrNull()
        } finally {
            prefsDir.setWritable(true, false)
        }
        assertNotNull("Restore must fail when the preference rollback cannot run", error)
        val message = error?.message.orEmpty()
        assertTrue("Error must state the rollback did not complete: $message", message.contains("回滚未完成"))
        val kept = safeties()
        assertTrue("The safety copy must be kept as the only recovery basis", kept.isNotEmpty())
        assertTrue("Error must name the retained copy: $message", kept.any { message.contains(it.name) })
        assertEquals("The database must be untouched", before.tasks, repo.snapshot().tasks)
        // 保留下来的副本必须真的可恢复。
        val readable = kept.maxByOrNull { BackupSafetyPolicy.sequenceOf(it.name) ?: 0L }!!
        val internal = backups.preview(Uri.fromFile(readable))
        try {
            assertEquals(before.tasks, internal.bundle.data.tasks)
        } finally { backups.discard(internal) }
        // 把偏好写回原样，避免污染后续用例。
        repo.restorePreferences(originalPreferences)
        println("D2_PREF_ROLLBACK copy=${readable.name} named=1/1 kept=1/1 restorable=1/1 unchanged=1/1")
    }

    /**
     * D2：文件时间异常（时钟回拨/未来时间）不得影响留存挑选：按序号留，不按文件时间留。
     */
    @Test fun futureFileTimeDoesNotPushOutTheCurrentCopy() = runBlocking(Dispatchers.IO) {
        val archive = File(dir, "target.zip"); backups.export(Uri.fromFile(archive), false)
        repeat(3) { backups.restore(backups.preview(Uri.fromFile(archive))) }
        val owned = ownedCopies()
        assertEquals("Three restores must keep three copies", BackupSafetyPolicy.MAX_COPIES, owned.size)
        val oldest = owned.minByOrNull { BackupSafetyPolicy.sequenceOf(it.name) ?: Long.MAX_VALUE }!!
        assertTrue("The oldest copy must accept a future file time", oldest.setLastModified(System.currentTimeMillis() + 86_400_000L))
        val before = owned.map { it.name }.toSet()
        backups.restore(backups.preview(Uri.fromFile(archive)))
        val after = ownedCopies()
        assertTrue("Copies must stay within the limit, got ${after.size}", after.size <= BackupSafetyPolicy.MAX_COPIES)
        assertNotNull("The copy of this round must be kept", after.firstOrNull { it.name !in before })
        assertTrue("A future file time must not keep an older copy", oldest.name !in after.map { it.name })
        println("D2_CLOCK kept=${after.size} currentKept=1/1 futureTimeIgnored=1/1")
    }

    @Test fun corruptPdfMetadataWithValidChecksumsIsRejectedWithoutTouchingTheDatabase() = runBlocking(Dispatchers.IO) {        for (raw in listOf("{broken", "null", "{}", "[null]")) {
            val archive = File(dir, "malformed.zip")
            val snapshot = repo.snapshot().copy(
                versions = repo.snapshot().versions.filterNot { it.id == "pdf-materials" } + StudyPlanVersion("pdf-materials", 1, 1, raw))
            val data = repo.gson.toJson(BackupBundle(exportedAt = 1, data = snapshot)).toByteArray()
            val hashes = JsonObject().apply { addProperty("data.json", digest(data)) }
            ZipOutputStream(archive.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("data.json")); zip.write(data); zip.closeEntry()
                zip.putNextEntry(ZipEntry("checksums.json")); zip.write(hashes.toString().toByteArray()); zip.closeEntry()
            }
            val before = identity()
            val result = runCatching { backups.preview(Uri.fromFile(archive)) }
            result.getOrNull()?.let { backups.discard(it) }
            assertNotNull("Corrupt PDF metadata must be rejected: $raw", result.exceptionOrNull())
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue("Reason must point at PDF metadata, actual=$message", message.contains("PDF"))
            assertFalse("Reason must not be a digest error, actual=$message", message.contains("备份损坏"))
            assertEquals("Original database must be untouched: $raw", before, identity())
            assertNoStages()
            println("D3_REJECT raw=$raw checksumValid=1/1 unchanged=1/1 staging=0")
        }
    }

    @Test fun validEmptyPdfArrayIsAcceptedWhileMissingRecordMeansNoPdf() = runBlocking(Dispatchers.IO) {
        // 合法空数组：与"没有 PDF 记录"一样表示没有 PDF，但都必须被接受。
        for (description in listOf("[]", null)) {
            val archive = File(dir, "empty-pdf.zip")
            val snapshot = repo.snapshot().copy(
                versions = repo.snapshot().versions.filterNot { it.id == "pdf-materials" } +
                    (description?.let { listOf(StudyPlanVersion("pdf-materials", 1, 1, it)) } ?: emptyList()))
            val data = repo.gson.toJson(BackupBundle(exportedAt = 1, data = snapshot)).toByteArray()
            val hashes = JsonObject().apply { addProperty("data.json", digest(data)) }
            ZipOutputStream(archive.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("data.json")); zip.write(data); zip.closeEntry()
                zip.putNextEntry(ZipEntry("checksums.json")); zip.write(hashes.toString().toByteArray()); zip.closeEntry()
            }
            val preview = runCatching { backups.preview(Uri.fromFile(archive)) }.getOrNull()
            assertNotNull("Legal empty PDF state must be accepted: $description", preview)
            preview?.let { assertTrue(it.bundle.data.pdfBackupNames().isEmpty()); backups.discard(it) }
            println("D3_EMPTY accepted=${description ?: "no-record"}")
        }
    }
}
