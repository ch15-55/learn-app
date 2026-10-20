package cn.yanxu.study

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.AiWrongAnalysis
import cn.yanxu.study.engine.searchMaterials
import cn.yanxu.study.engine.statementFingerprint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.UUID
import java.util.zip.ZipFile

/** 2.0.3 设备回归：资料往返、PDF 原件、会话附件、AI 分类与分享 URI。 */
class Remediation203DeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private fun snapshot() = runBlocking(Dispatchers.IO) { repo.snapshot() }

    @Before fun fixture() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true), s.goal)
    }

    private fun pdf(name: String = "audit203.pdf"): PdfMaterial = runBlocking(Dispatchers.IO) {
        val input = File(app.cacheDir, "$name-input.pdf")
        val doc = PdfDocument()
        try {
            repeat(2) { index ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(300, 400, index + 1).create())
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawText("audit203-page-${index + 1}", 30f, 60f, Paint())
                doc.finishPage(page)
            }
            input.outputStream().use { doc.writeTo(it) }
        } finally { doc.close() }
        repo.importPdf(Uri.fromFile(input), name)
    }

    @Test fun pdfOriginalSurvivesBackupRestore() = runBlocking(Dispatchers.IO) {
        val material = pdf()
        val original = File(File(app.filesDir, "pdf-materials"), material.fileName)
        val bytes = original.readBytes()
        val archive = File(app.cacheDir, "audit203-pdf.zip")
        val manager = BackupManager(repo)
        manager.export(Uri.fromFile(archive), false)
        original.delete()
        val preview = manager.preview(Uri.fromFile(archive))
        manager.restore(preview)
        val restored = snapshot().pdfMaterials().single { it.id == material.id }
        val file = File(File(app.filesDir, "pdf-materials"), restored.fileName)
        assertTrue("PDF 元数据回来但原件没有恢复", file.isFile)
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test fun rejectedPdfDoesNotLeavePrivateFile() = runBlocking(Dispatchers.IO) {
        val dir = File(app.filesDir, "pdf-materials")
        val before = dir.listFiles().orEmpty().map { it.name }.toSet()
        val invalid = File(app.cacheDir, "audit203-invalid.pdf").apply { writeText("not a PDF") }
        assertTrue(runCatching { repo.importPdf(Uri.fromFile(invalid), "invalid") }.isFailure)
        assertEquals("损坏 PDF 留下孤立文件", before, dir.listFiles().orEmpty().map { it.name }.toSet())
    }

    @Test fun fortyFirstTextIsKeptAndLimitIsExplicit() = runBlocking(Dispatchers.IO) {
        repeat(41) { repo.saveTextMaterial("audit203-$it", "audit203-text-$it") }
        assertTrue(snapshot().textMaterials().any { it.name == "audit203-0" })
        val count = snapshot().textMaterials().size
        assertTrue(count >= 41)
    }

    @Test fun repeatedOcrReplacesSamePageAndSearchPointsAtIt() = runBlocking(Dispatchers.IO) {
        val material = pdf()
        repo.savePdfPageText(material.id, 1, "old OCR", "audit203-old")
        repo.savePdfPageText(material.id, 1, "new OCR", "audit203-new")
        val s = snapshot()
        val hits = s.searchMaterials("audit203-new").hits
        assertEquals(1, hits.size)
        val sourceId = hits.single().sourceId.removePrefix("text:")
        assertEquals("pdf-${material.id}-p1", sourceId)
        assertFalse(s.textMaterials().any { it.id == sourceId && it.text.contains("audit203-old") })
    }

    @Test fun aiSuggestionsPersistAndCanBeConfirmed() = runBlocking(Dispatchers.IO) {
        val s0 = snapshot()
        val node = s0.nodes.first()
        val task = LearningTask("audit203-task", node.id, LocalDate.now().toString(), "audit203", 15)
        repo.dao.putTasks(listOf(task))
        repo.dao.putWrong(listOf(WrongQuestion("audit203-wrong", task.id, node.id, null, "待确认", "题", "", LocalDate.now().toString())))
        repo.putRecord("wrong-meta:audit203-wrong", WrongMeta("audit203-wrong", task.id, node.id, "manual", "题干"))
        val before = snapshot().wrongMeta("audit203-wrong")!!
        val state = AiRequestState(before.wrongId, revision = before.aiRevision, fingerprint = statementFingerprint(before.statement, emptyList(), before.aiRevision))
        val analysis = AiWrongAnalysis(
            "issue", "basis", suggestedErrorTypes = listOf("审题偏差"),
            suggestedBaseDifficulty = 4, suggestedPersonalDifficulty = 5,
            suggestedMethod = "audit203-method", suggestedKnowledgeIds = listOf(node.id), confidence = .95
        )
        assertTrue(repo.applyAiAnalysis(before.wrongId, state, analysis))
        val suggested = snapshot().wrongMeta("audit203-wrong")!!
        assertEquals("audit203-method", suggested.aiSuggestedMethod)
        assertEquals(4, suggested.aiSuggestedBaseDifficulty)
        assertTrue("AI 建议不能自动覆盖用户标签", suggested.errorTypes.isEmpty())
        repo.confirmWrongClassification(before.wrongId, node.id, listOf("审题偏差"), 4, 5, "audit203-method", "题干")
        val confirmed = snapshot().wrongMeta("audit203-wrong")!!
        assertEquals(listOf("审题偏差"), confirmed.errorTypes)
        assertEquals(4, confirmed.baseDifficulty)
        assertEquals("confirmed", confirmed.aiSuggestionState)
    }

    @Test fun chatAndAttachmentRoundTripThroughZip() = runBlocking(Dispatchers.IO) {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.YELLOW) }
        val png = File(app.cacheDir, "audit203-chat.png")
        png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val attachment = repo.prepareChatAttachment(Uri.fromFile(png))
        val session = repo.newChatSession(ChatContext("task", "t1", "任务"))
        val message = ChatMessage(UUID.randomUUID().toString(), ChatMessage.USER, "看图", attachments = listOf(attachment))
        repo.saveChatSession(session.copy(messages = listOf(message), draft = "草稿还在"))
        val archive = File(app.cacheDir, "audit203-chat.zip")
        val manager = BackupManager(repo)
        manager.export(Uri.fromFile(archive), false)
        val oldFile = File(File(app.filesDir, "chat-files"), attachment.fileName)
        val oldBytes = oldFile.readBytes()
        oldFile.delete()
        manager.restore(manager.preview(Uri.fromFile(archive)))
        val restored = snapshot().chatSessions().single { it.id == session.id }
        assertEquals("草稿还在", restored.draft)
        val restoredAttachment = restored.messages.single().attachments.single()
        val restoredFile = File(File(app.filesDir, "chat-files"), restoredAttachment.fileName)
        assertTrue(restoredFile.isFile)
        assertArrayEquals(oldBytes, restoredFile.readBytes())
        ZipFile(archive).use { zip ->
            assertTrue(zip.entries().asSequence().any { it.name.startsWith("chat-files/") })
            assertTrue(zip.entries().asSequence().any { it.name.startsWith("pdf-materials/") || it.name == "data.json" })
        }
    }

    @Test fun savedKeyIsReadableBySameStore() = runBlocking(Dispatchers.IO) {
        val keys = AiKeyStore(app)
        keys.clear()
        assertFalse(keys.hasKey())
        val fake = "sk-audit203-readable-not-real"
        assertTrue(keys.save(fake))
        assertTrue("保存成功但同一存储读不回来", keys.hasKey())
        assertEquals(fake, keys.get())
        keys.clear()
        assertFalse(keys.hasKey())
    }

    @Test fun backupExcludesApiKeyPlaintext() = runBlocking(Dispatchers.IO) {
        val keys = AiKeyStore(app)
        val fake = "audit203-dummy-key-not-a-real-credential"
        assertTrue(keys.save(fake))
        val archive = File(app.cacheDir, "audit203-key.zip")
        BackupManager(repo).export(Uri.fromFile(archive), false)
        ZipFile(archive).use { zip ->
            zip.entries().asSequence().forEach { entry ->
                assertFalse("API key leaked into ${entry.name}", zip.getInputStream(entry).readBytes().toString(Charsets.UTF_8).contains(fake))
            }
        }
        keys.clear()
    }

    @Test fun shareExportUriIsReadableAndSourceUnchanged() = runBlocking(Dispatchers.IO) {
        val image = File(repo.evidenceDir, "audit203-share.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val shareDir = File(app.cacheDir, "share").apply { mkdirs() }
        val copy = File(shareDir, "question-${UUID.randomUUID()}.jpg")
        image.copyTo(copy)
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", copy)
        val read = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), read)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), image.readBytes())
        val outside = File(app.filesDir, "outside-share-test.jpg").apply { writeBytes(byteArrayOf(9)) }
        val blocked = runCatching { FileProvider.getUriForFile(app, "${app.packageName}.files", outside) }
        assertTrue("FileProvider 不应开放整个 files/", blocked.isFailure)
        outside.delete()
        Unit
    }
}
