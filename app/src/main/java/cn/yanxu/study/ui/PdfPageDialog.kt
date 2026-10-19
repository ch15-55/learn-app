package cn.yanxu.study.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.PdfMaterial
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.pdfMaterials
import cn.yanxu.study.data.textMaterials
import cn.yanxu.study.engine.MaterialHit
import java.io.File

/** C50：跳到 PDF 页，显示渲染页与已 OCR 文字；命中词在 OCR 文字中高亮。 */
@Composable
fun PdfPageDialog(s: StudySnapshot, hit: MaterialHit, context: Context, query: String, onClose: () -> Unit) {
    val pdf = s.pdfMaterials().find { it.id == hit.pdfId }
    val page = hit.page ?: 1
    // R04：优先用搜索命中的稳定记录身份；同页重识别后不会拿 firstOrNull 取到旧版本。
    val sourceId = hit.sourceId.removePrefix("text:")
    val ocr = s.textMaterials().firstOrNull { it.id == sourceId }
        ?: s.textMaterials().firstOrNull { it.pdfId == pdf?.id && it.page == page }
        ?: s.textMaterials().firstOrNull { it.pdfId == pdf?.id && it.text.trimStart().startsWith("[p$page]") }
    val bitmap by produceState<Bitmap?>(null, pdf?.id, page, pdf?.fileName) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val file = File(File(context.filesDir, "pdf-materials"), pdf?.fileName ?: return@runCatching null)
                if (!file.isFile || file.length() > 200L * 1024 * 1024) return@runCatching null
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        if (page !in 1..renderer.pageCount) return@runCatching null
                        renderer.openPage(page - 1).use { p ->
                            val width = 900
                            val height = (width.toLong() * p.height / p.width).toInt().coerceIn(1, 4000)
                            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                                p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }
                }
            }.getOrNull()
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${pdf?.name ?: "PDF"} · 第 $page 页") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth()) }
                if (ocr == null) {
                    Text("这一页还没有 OCR 文字；扫描页不可搜索，也没有可高亮文本。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("已 OCR 文字（命中高亮；未识别字以 □ 表示）：", style = MaterialTheme.typography.labelLarge)
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(highlight(ocr.text.removePrefix("[p${ocr.page.coerceAtLeast(page)}]").trim(), query), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("页图只用于核对位置；OCR 可能出错，不把未识别内容当成原文。", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(onClose) { Text("关闭") } }
    )
}

private fun highlight(text: String, query: String): AnnotatedString {
    val q = query.trim()
    if (q.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        var index = 0
        while (index < text.length) {
            val found = text.indexOf(q, index, ignoreCase = true)
            if (found < 0) { append(text.substring(index)); break }
            append(text.substring(index, found))
            withStyle(SpanStyle(background = androidx.compose.ui.graphics.Color(0xFFFFE082), fontWeight = FontWeight.Bold)) {
                append(text.substring(found, found + q.length))
            }
            index = found + q.length
        }
    }
}
