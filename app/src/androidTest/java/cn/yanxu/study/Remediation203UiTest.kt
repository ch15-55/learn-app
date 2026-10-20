package cn.yanxu.study

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.searchMaterials
import cn.yanxu.study.ui.MaterialSearchDialog
import cn.yanxu.study.ui.PdfPageDialog
import cn.yanxu.study.ui.StudyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** R03/R04 的真实 Compose 页面路径：重启后从持久列表继续，命中打开同一份新 OCR。 */
class Remediation203UiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository

    @Before fun fixture() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true), s.goal)
    }

    private fun pdf(): PdfMaterial = runBlocking(Dispatchers.IO) {
        val input = File(app.cacheDir, "audit203-ui.pdf")
        val doc = PdfDocument()
        try {
            repeat(2) { index ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(300, 400, index + 1).create())
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawText("audit203-ui-${index + 1}", 30f, 60f, Paint())
                doc.finishPage(page)
            }
            input.outputStream().use { doc.writeTo(it) }
        } finally { doc.close() }
        repo.importPdf(Uri.fromFile(input), "audit203-reopen.pdf")
    }

    @Test fun importedPdfCanBeReopenedFromPersistentList() {
        val material = pdf()
        val state = runBlocking(Dispatchers.IO) { repo.snapshot() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = StudyViewModel(app)
                activity.setContent { MaterialTheme { MaterialSearchDialog(vm, state, {}, {}) } }
            }
            rule.waitUntil(10000) { rule.onAllNodesWithText("资料内查找").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("导入").performClick()
            rule.waitUntil(10000) { rule.onAllNodesWithText(material.name, substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(material.name, substring = true).assertExists()
        }
    }

    @Test fun repeatedOcrOpensTheNewTextThroughSearchHitIdentity() {
        val material = pdf()
        runBlocking(Dispatchers.IO) {
            repo.savePdfPageText(material.id, 1, "old OCR", "audit203-old-text")
            repo.savePdfPageText(material.id, 1, "new OCR", "audit203-new-text")
        }
        val state = runBlocking(Dispatchers.IO) { repo.snapshot() }
        val hit = state.searchMaterials("audit203-new-text").hits.single()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent { MaterialTheme { PdfPageDialog(state, hit, activity, "audit203-new-text") {} } }
            }
            rule.waitUntil(10000) { rule.onAllNodesWithText("audit203-new-text", substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("audit203-new-text", substring = true).assertExists()
            rule.onAllNodesWithText("audit203-old-text", substring = true).assertCountEquals(0)
        }
    }
}
