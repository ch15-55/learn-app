package cn.yanxu.study.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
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
import androidx.core.graphics.createBitmap
import cn.yanxu.study.data.PdfMaterial
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.pdfMaterials
import cn.yanxu.study.data.textMaterials
import cn.yanxu.study.engine.MaterialHit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * C50：跳到 PDF 页，显示渲染页与已 OCR 文字；命中词在 OCR 文字中高亮。
 *
 * 这里的页面是“核对位置”的预览，不承诺缩放与翻页；真正读原资料请用 [PdfMaterialDialog]。
 */
private sealed interface PagePreview {
    data object Loading : PagePreview
    data class Ready(val bitmap: Bitmap) : PagePreview
    data class Failed(val message: String) : PagePreview
}

/** 纯逻辑：命中页里没写页码时，用文字资料记录里的真实页码补上。 */
internal fun resolveHitPage(hitPage: Int?, materialPage: Int): Int =
    if (hitPage != null && hitPage > 0) hitPage else if (materialPage > 0) materialPage else 1

private suspend fun renderPreview(file: File, page: Int): Bitmap = withContext(Dispatchers.IO) {
    if (!file.isFile) throw IllegalStateException("这份资料的文件已经不在本机")
    if (file.length() <= 0L) throw IllegalStateException("这份资料的文件是空的")
    if (file.length() > 200L * 1024 * 1024) throw IllegalStateException("这份资料太大，无法预览")
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    try {
        PdfRenderer(descriptor).use { renderer ->
            if (page !in 1..renderer.pageCount) throw IllegalStateException("这份资料里没有第 $page 页")
            renderer.openPage(page - 1).use { source ->
                // 保持长宽比：长页缩宽度，不把内容压扁。
                val scale = minOf(900.0 / source.width.toDouble(), 2400.0 / source.height.toDouble())
                    .coerceAtLeast(0.01)
                val width = (source.width * scale).toInt().coerceAtLeast(1)
                val height = (source.height * scale).toInt().coerceAtLeast(1)
                // PdfRenderer 只接受 ARGB_8888；用 RGB_565 会抛 "Unsupported pixel format"。
                createBitmap(width, height).also {
                    it.eraseColor(AndroidColor.WHITE)
                    source.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    } catch (e: Throwable) {
        runCatching { descriptor.close() }
        throw e
    }
}

@Composable
fun PdfPageDialog(s: StudySnapshot, hit: MaterialHit, context: Context, query: String, onClose: () -> Unit) {
    val pdf = s.pdfMaterials().find { it.id == hit.pdfId }
    // R04：优先用搜索命中的稳定记录身份；同页重识别后不会拿 firstOrNull 取到旧版本。
    val sourceId = hit.sourceId.removePrefix("text:")
    val material = s.textMaterials().firstOrNull { it.id == sourceId }
        ?: s.textMaterials().firstOrNull { it.pdfId == pdf?.id && it.page == hit.page }
    val page = resolveHitPage(hit.page, material?.page ?: 0)
    val ocr = material

    var preview by remember { mutableStateOf<PagePreview>(PagePreview.Loading) }
    LaunchedEffect(pdf?.id, pdf?.fileName, page) {
        preview = PagePreview.Loading
        val file = pdf?.let { File(File(context.filesDir, "pdf-materials"), it.fileName) }
        preview = if (file == null) {
            PagePreview.Failed("这份资料的副本已经不在本机")
        } else {
            try {
                PagePreview.Ready(renderPreview(file, page))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PagePreview.Failed(e.message ?: "这一页无法读取")
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val current = (preview as? PagePreview.Ready)?.bitmap
            if (current != null && !current.isRecycled) current.recycle()
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${pdf?.name ?: "PDF"} · 第 $page 页") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (val current = preview) {
                    is PagePreview.Loading -> Text("正在打开第 $page 页…", style = MaterialTheme.typography.bodySmall)
                    is PagePreview.Failed -> Text(
                        current.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    is PagePreview.Ready -> Image(
                        current.bitmap.asImageBitmap(),
                        "PDF第${page}页的页图",
                        Modifier.fillMaxWidth()
                    )
                }
                if (ocr == null) {
                    Text("这一页还没有 OCR 文字；扫描页不可搜索，也没有可高亮文本。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("已 OCR 文字（命中高亮；未识别字以 □ 表示）：", style = MaterialTheme.typography.labelLarge)
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(highlight(ocr.text.trim(), query), style = MaterialTheme.typography.bodySmall)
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
