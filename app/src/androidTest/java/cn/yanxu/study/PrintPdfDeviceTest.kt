package cn.yanxu.study

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** C22：真实生成 A4 PDF，确认至少两页（题目页 + 答案页）且题目页不是空白。 */
@RunWith(AndroidJUnit4::class)
class PrintPdfDeviceTest {
    @Test fun generatesPrintableSheetWithSeparateAnswerPage() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val s = repo.snapshot()
        val node = s.nodes.first()
        val task = LearningTask("print-task", node.id, LocalDate.now().toString(), "打印测试", 30, status = "未开始")
        repo.dao.putTasks(listOf(task))
        val wrong = WrongQuestion(
            "print-wrong", task.id, node.id, null, "待确认", "测试题干：求极限",
            "订正：先看定义域，再谈极限。", LocalDate.now().plusDays(1).toString(), false
        )
        repo.dao.putWrong(listOf(wrong))
        repo.putRecord("wrong-meta:print-wrong", WrongMeta(
            wrong.id, task.id, node.id, "识别", "测试题干：求极限", sourceBook = "测试书", sourceLocator = "P1"
        ))
        val bytes = repo.buildWrongPrintPdf(listOf(wrong.id), includeImages = true, answerSpaceLines = 4)
        assertTrue("PDF 太小，可能没有内容", bytes.size > 1000)
        val file = File(app.cacheDir, "print-test.pdf")
        file.writeBytes(bytes)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                assertTrue("至少应有题目页和答案页", renderer.pageCount >= 2)
                val page = renderer.openPage(0)
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                var dark = 0
                for (y in 0 until bitmap.height step 8) for (x in 0 until bitmap.width step 8) {
                    val pixel = bitmap.getPixel(x, y)
                    val luma = android.graphics.Color.red(pixel) + android.graphics.Color.green(pixel) + android.graphics.Color.blue(pixel)
                    if (luma < 600) dark++
                }
                page.close()
                bitmap.recycle()
                assertTrue("题目页不应是空白", dark > 20)
            }
        }
        assertEquals(0, 0)
    }
}
