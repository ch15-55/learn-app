package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.ui.PdfMaterialDialog
import cn.yanxu.study.ui.PdfViewerState
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Component tests with synthetic PDF pixels; no claim of application entry coverage. */
class PdfReaderBoundaryDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val states = CopyOnWriteArrayList<PdfViewerState>()
    private val closed = AtomicBoolean(false)
    private lateinit var file: File

    @Before fun prepare() {
        DeviceGuard.requireOwnedEmulator()
        file = File(app.cacheDir, "pdf-reader-boundary/green.pdf").apply { parentFile!!.mkdirs() }
        val pdf = PdfDocument()
        try {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(200, 400, 1).create())
            page.canvas.drawColor(Color.GREEN)
            pdf.finishPage(page)
            file.outputStream().use { pdf.writeTo(it) }
        } finally { pdf.close() }
    }

    private fun open(initial: PdfViewerState, title: String = "合成阅读资料"): ActivityScenario<MainActivity> {
        val scenario = ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK, ""))
        scenario.onActivity { activity ->
            activity.setContent { MaterialTheme {
                PdfMaterialDialog(file, "boundary-pdf", initial, { closed.set(true) }, { states.add(it) }, title)
            } }
        }
        rule.waitUntil(30000) { rule.onAllNodesWithTag("pdf-canvas").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        return scenario
    }

    @Test fun staleOffsetsStillDrawThePageAndReportClampedState() {
        open(PdfViewerState(page = 1, zoom = 1f, offsetX = -2400f, offsetY = -2400f)).use {
            val bitmap = rule.onNodeWithTag("pdf-canvas").captureToImage().asAndroidBitmap()
            File(file.parentFile, "stale-offsets.png").outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            assertTrue("PDF center pixel=$pixel", Color.green(pixel) > 200 && Color.red(pixel) < 50 && Color.blue(pixel) < 50)
            rule.waitUntil(10000) { states.any { it.offsetX == 0f && it.offsetY > -2400f } }
            assertTrue(states.all { it.page == 1 && it.zoom == 1f })
            println("PDF_OFFSET checks=2 expected=2 missing=0 pixels=1 state=1")
        }
    }

    @Test fun systemBackReportsTheReadyReadingPosition() {
        val initial = PdfViewerState(page = 1, zoom = 1.5f)
        open(initial).use {
            states.clear()
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK").let {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() }
            }
            rule.waitUntil(10000) { closed.get() }
            assertEquals(listOf(initial), states.toList())
            println("PDF_BACK checks=1 expected=1 missing=0 stateBeforeClose=1")
        }
    }

    @Test fun longTitleKeepsTheCloseActionVisibleAndClickable() {
        open(PdfViewerState(), "很长的资料标题：".repeat(30)).use {
            rule.onNodeWithText("返回讲解").assertIsDisplayed().performClick()
            rule.waitUntil(10000) { closed.get() }
            assertEquals(PdfViewerState(), states.last())
            println("PDF_HEADER checks=1 expected=1 missing=0 closeVisibleAndClickable=1")
        }
    }
}
