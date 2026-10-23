package cn.yanxu.study.data

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withTranslation
import cn.yanxu.study.engine.PrintQuestion
import cn.yanxu.study.engine.printSheet
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min

/**
 * C22：生成 A4 打印复习版。题目页只包含题面、可选题图和答题空间；答案/订正单独成页。
 * 公式以文本绘制，长图按页宽等比缩放并裁到用户确认的区域；分页前检查剩余高度，避免截断。
 */
suspend fun Repository.buildWrongPrintPdf(
    wrongIds: List<String>,
    includeImages: Boolean = true,
    answerSpaceLines: Int = 6
): ByteArray {
    val s = snapshot()
    val sheet = s.printSheet(wrongIds, includeImages, answerSpaceLines, includeAnswers = true)
    require(sheet.questions.isNotEmpty()) { "先选择至少一道要打印的错题" }
    val document = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val margin = 40f
    val contentWidth = pageWidth - margin * 2
    var pageNumber = 1
    var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var canvas = page.canvas
    var y = margin
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#9AA79F".toColorInt(); style = Paint.Style.STROKE; strokeWidth = 0.6f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(3f, 3f), 0f)
    }
    val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun newPage() {
        document.finishPage(page)
        pageNumber++
        page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        canvas = page.canvas
        y = margin
    }

    fun draw(text: String, size: Float, bold: Boolean = false, gapAfter: Float = 6f): Float {
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.18f)
            .setIncludePad(false)
            .build()
        canvas.withTranslation(margin, y) { layout.draw(this) }
        y += layout.height + gapAfter
        return y
    }

    fun drawImage(question: PrintQuestion): Boolean {
        val id = question.imageId ?: return false
        val image = s.images.find { it.id == id } ?: return false
        val file = File(evidenceDir, image.fileName)
        if (!file.isFile) return false
        val bitmap = runCatching {
            android.graphics.BitmapFactory.decodeFile(file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 })
        }.getOrNull() ?: return false
        val crop = question.crop
        val src = if (crop != null) {
            Rect(
                (crop.left * bitmap.width).toInt().coerceIn(0, bitmap.width - 1),
                (crop.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 1),
                (crop.right * bitmap.width).toInt().coerceIn(1, bitmap.width),
                (crop.bottom * bitmap.height).toInt().coerceIn(1, bitmap.height)
            )
        } else Rect(0, 0, bitmap.width, bitmap.height)
        val maxHeight = 220f
        val scale = min(contentWidth / src.width(), maxHeight / src.height())
        val dstWidth = src.width() * scale
        val dstHeight = src.height() * scale
        if (y + dstHeight > pageHeight - margin - 20) newPage()
        val dst = RectF(margin, y, margin + dstWidth, y + dstHeight)
        canvas.drawBitmap(bitmap, src, dst, imagePaint)
        bitmap.recycle()
        y += dstHeight + 10f
        return true
    }

    // 题目页
    draw("研序 · 错题打印复习版", 16f, bold = true, gapAfter = 4f)
    draw("共 ${sheet.questions.size} 题 · 答案与解析在最后一页 · 生成于 ${java.time.LocalDate.now()}", 9f, gapAfter = 12f)
    sheet.questions.forEach { q ->
        val estimatedHeader = 60f
        if (y + estimatedHeader > pageHeight - margin) newPage()
        draw("第 ${q.number} 题 · ${q.title}", 12f, bold = true, gapAfter = 2f)
        if (q.source.isNotBlank()) draw(q.source, 8.5f, gapAfter = 4f)
        draw(q.statement, 10.5f, gapAfter = 6f)
        if (sheet.includeImages) drawImage(q)
        repeat(sheet.answerSpaceLines) {
            if (y + 26f > pageHeight - margin) newPage()
            y += 22f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        }
        y += 10f
    }
    // 答案页
    newPage()
    draw("答案与订正 · 单独成页", 16f, bold = true, gapAfter = 10f)
    sheet.questions.forEachIndexed { index, q ->
        val answer = sheet.answers.getOrElse(index) { "未记录订正" }
        val needed = 70f
        if (y + needed > pageHeight - margin) newPage()
        draw("第 ${q.number} 题 · ${q.title}", 11.5f, bold = true, gapAfter = 2f)
        draw(answer, 10f, gapAfter = 10f)
    }
    if (y + 30f < pageHeight - margin) {
        draw("提示：答案页只使用你记录过的订正；没有记录时不会编造。", 8f, gapAfter = 0f)
    }
    document.finishPage(page)
    val output = ByteArrayOutputStream()
    document.writeTo(output)
    document.close()
    return output.toByteArray()
}
