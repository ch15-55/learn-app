package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.ui.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.zip.ZipFile

/** Independent probes: run only through the owned-AVD runner, against the frozen release. */
class Acceptance202DeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private fun snapshot() = runBlocking(Dispatchers.IO) { repo.snapshot() }
    @Before fun isolatedFixture() = runBlocking(Dispatchers.IO) {
        assertEquals("yanxu-independent1717-delivery", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.stopService(Intent(app, StudyTimerService::class.java))
        delay(200)
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        StudyTimerService.task.value = null
        app.database.clearAllTables()
        repo.initialize(false)
        val initial = repo.snapshot()
        repo.saveProfile(initial.profile.copy(onboarded = true), initial.goal)
        repo.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
    }
    private fun pdf(): PdfMaterial = runBlocking(Dispatchers.IO) {
        val input = File(app.cacheDir, "audit202-input.pdf")
        val doc = PdfDocument()
        try {
            repeat(2) { index ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(300, 400, index + 1).create())
                page.canvas.drawColor(android.graphics.Color.WHITE)
                page.canvas.drawText("audit-page-${index + 1}", 30f, 60f, android.graphics.Paint())
                doc.finishPage(page)
            }
            input.outputStream().use { doc.writeTo(it) }
        } finally { doc.close() }
        repo.importPdf(Uri.fromFile(input), "audit202-source.pdf")
    }
    private fun capture(name: String) {
        val out = app.getExternalFilesDir(null)!!
        File(out, "audit202-$name.txt").writeText(rule.onAllNodes(isRoot()).fetchSemanticsNodes().indices.joinToString("\n") { rule.onAllNodes(isRoot())[it].printToString() })
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        File(out, "audit202-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    @Test fun pdfOriginalSurvivesBackupRestore() = runBlocking(Dispatchers.IO) {
        val material = pdf()
        val original = File(File(app.filesDir, "pdf-materials"), material.fileName)
        val bytes = original.readBytes()
        val archive = File(app.cacheDir, "audit202-pdf-backup.zip")
        val manager = BackupManager(repo)
        manager.export(Uri.fromFile(archive), false)
        original.delete() // Model restoring on a replacement device without the private PDF directory.
        val preview = manager.preview(Uri.fromFile(archive))
        manager.restore(preview)
        val restored = snapshot().pdfMaterials().single { it.id == material.id }
        val file = File(File(app.filesDir, "pdf-materials"), restored.fileName)
        assertTrue("Backup restored PDF metadata but omitted the original PDF bytes", file.isFile)
        assertArrayEquals(bytes, file.readBytes())
    }
    @Test fun rejectedPdfDoesNotLeavePrivateFile() = runBlocking(Dispatchers.IO) {
        val dir = File(app.filesDir, "pdf-materials")
        val before = dir.listFiles().orEmpty().map { it.name }.toSet()
        val invalid = File(app.cacheDir, "audit202-invalid.pdf").apply { writeText("not a PDF") }
        assertTrue(runCatching { repo.importPdf(Uri.fromFile(invalid), "invalid") }.isFailure)
        assertEquals("Rejected PDF leaves an unindexed private copy", before, dir.listFiles().orEmpty().map { it.name }.toSet())
    }
    @Test fun importingFortyFirstTextDoesNotEraseEarlierMaterial() = runBlocking(Dispatchers.IO) {
        repeat(41) { repo.saveTextMaterial("audit202-$it", "audit202-text-$it") }
        assertTrue("Saving the 41st OCR/text record silently evicts the first", snapshot().textMaterials().any { it.name == "audit202-0" })
    }
    @Test fun repeatedOcrShowsTextOfTheSelectedSearchResult() {
        val material = pdf()
        runBlocking(Dispatchers.IO) {
            repo.saveTextMaterial("old OCR", "[p1]\naudit202-old", pdfId = material.id)
            repo.saveTextMaterial("corrected OCR", "[p1]\naudit202-new", pdfId = material.id)
        }
        val state = snapshot()
        val hit = state.searchMaterials("audit202-new").hits.single()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { MaterialTheme { PdfPageDialog(state, hit, activity, "audit202-new") {} } } }
            rule.waitUntil(10000) { rule.onAllNodesWithText(material.name, substring = true).fetchSemanticsNodes().isNotEmpty() }
            capture("repeat-ocr")
            rule.onNodeWithText("audit202-new", substring = true).assertExists()
        }
    }
    @Test fun reopenedMaterialSearchOffersImportedPdf() {
        val material = pdf()
        val state = snapshot()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = StudyViewModel(app)
                activity.setContent { MaterialTheme { MaterialSearchDialog(vm, state, {}, {}) } }
            }
            rule.waitUntil(10000) { rule.onAllNodesWithText("资料内查找").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("导入", substring = false).performScrollTo().performClick()
            capture("reopen-pdf")
            rule.onNodeWithText(material.name, substring = true).assertExists()
        }
    }
    @Test fun backupExcludesApiKeyPlaintext() = runBlocking(Dispatchers.IO) {
        val keys = AiKeyStore(app)
        val fake = "audit202-dummy-key-not-a-real-credential"
        assertTrue(keys.save(fake))
        assertEquals(fake, keys.get())
        val archive = File(app.cacheDir, "audit202-secret-check.zip")
        BackupManager(repo).export(Uri.fromFile(archive), false)
        ZipFile(archive).use { zip ->
            zip.entries().asSequence().forEach { entry ->
                assertFalse("API key leaked into backup ${entry.name}", zip.getInputStream(entry).readBytes().toString(Charsets.UTF_8).contains(fake))
            }
        }
        keys.clear()
    }
    @Test fun missingKeyRejectsBeforeNetwork() = runBlocking {
        var called = false
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                called = true
                error("No network should run")
            }
        }
        val result = DeepSeekService(transport, { null }).ocrPage(AiWireImage("image/jpeg", byteArrayOf(1)))
        assertTrue(result is AiOcrResult.Failure)
        assertFalse(called)
    }
}
