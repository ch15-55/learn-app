package cn.yanxu.study.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import cn.yanxu.study.data.PdfMaterial
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.pdfMaterials
import cn.yanxu.study.data.textMaterials
import java.io.ByteArrayOutputStream
import java.io.File
import cn.yanxu.study.engine.searchMaterials

/** C50：资料内文字查找；可点知识点作关键词，命中带上下文，扫描页明确不可搜。 */
@Composable
fun MaterialSearchDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit, openTask: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var ocrConsent by rememberSaveable { mutableStateOf(false) }
    var ocrNote by remember { mutableStateOf("") }
    var pdf by remember { mutableStateOf<PdfMaterial?>(null) }
    var pdfPage by rememberSaveable { mutableIntStateOf(1) }
    var viewHit by remember { mutableStateOf<cn.yanxu.study.engine.MaterialHit?>(null) }
    val context = LocalContext.current
    val ocrPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes == null) { ocrNote = "图片读取失败"; return@rememberLauncherForActivityResult }
        vm.ocrPage(bytes) { result ->
            when (result) {
                is cn.yanxu.study.engine.AiOcrResult.Success -> {
                    val ocrName = "OCR 页 ${java.time.LocalDate.now()}"
                    vm.saveTextMaterial(ocrName, "[p1]\n" + result.text, "", "") { ocrNote = "已保存为可搜索文字；请核对识别结果，OCR 可能出错" }
                }
                is cn.yanxu.study.engine.AiOcrResult.Failure -> ocrNote = result.message
            }
        }
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        vm.importPdf(uri, "PDF 资料") { imported ->
            pdf = imported
            pdfPage = 1
            ocrNote = "已导入 ${imported.pageCount} 页；未 OCR 的页仍不可搜索"
        }
    }
    val result = remember(query, s.tasks, s.versions, s.wrong, s.images) {
        if (query.isBlank()) null else s.searchMaterials(query)
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("资料内查找") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("只搜索本机已有文字：任务材料、笔记、书签摘录、错题记录和概念卡。照片/扫描页没有文本层时明确标出，不猜命中位置。", style = MaterialTheme.typography.bodySmall)
                Field("关键词", query, { query = it })
                Text("用知识点作关键词：", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.nodes.take(8).forEach { node -> AssistChip({ query = node.title }, { Text(node.title) }) }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("文字资料（TXT/粘贴，不做 OCR）", style = MaterialTheme.typography.labelLarge)
                    TextButton({ importOpen = !importOpen }) { Text(if (importOpen) "收起" else "导入") }
                }
                if (importOpen) {
                    Field("资料名称", name, { name = it })
                    Field("粘贴文字/页码标记（如 [p12] 或 第12页）", text, { text = it }, single = false)
                    Button({
                        if (name.isBlank() || text.isBlank()) return@Button
                        vm.saveTextMaterial(name, text, "", "") { name = ""; text = ""; importOpen = false }
                    }) { Text("保存为可搜索文字") }
                    HorizontalDivider()
                    Text("照片页 OCR：会把这一页图片发送给 DeepSeek，可能产生费用；扫描 PDF 仍需先转成图片。", style = MaterialTheme.typography.labelSmall)
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(ocrConsent, { ocrConsent = it })
                        Text("我确认发送这一页图片", Modifier.padding(top = 12.dp))
                    }
                    Button({
                        ocrPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, enabled = ocrConsent) { Text("选照片并识别这一页") }
                    if (ocrNote.isNotBlank()) Text(ocrNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    HorizontalDivider()
                    Text("PDF 资料：导入本机副本后逐页 OCR；未识别页不可搜索。", style = MaterialTheme.typography.labelSmall)
                    Button({ pdfPicker.launch(arrayOf("application/pdf")) }) { Text("导入 PDF") }
                    pdf?.let { p ->
                        Text("${p.name} · ${p.pageCount} 页 · 当前第 $pdfPage 页", style = MaterialTheme.typography.labelSmall)
                        Slider(pdfPage.toFloat(), { pdfPage = it.toInt().coerceIn(1, p.pageCount) }, valueRange = 1f..p.pageCount.toFloat(), steps = (p.pageCount - 2).coerceAtLeast(0))
                        Button({
                            ocrNote = "正在识别第 $pdfPage 页…"
                            val file = File(File(context.filesDir, "pdf-materials"), p.fileName)
                            val bitmap = runCatching {
                                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                                    PdfRenderer(fd).use { renderer ->
                                        renderer.openPage(pdfPage - 1).use { page ->
                                            Bitmap.createBitmap(1000, (1000 * page.height / page.width).coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
                                                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                            }
                                        }
                                    }
                                }
                            }.getOrNull()
                            if (bitmap == null) { ocrNote = "PDF 页渲染失败"; return@Button }
                            val out = ByteArrayOutputStream()
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                            bitmap.recycle()
                            vm.ocrPage(out.toByteArray()) { result ->
                                when (result) {
                                    is cn.yanxu.study.engine.AiOcrResult.Success -> vm.saveTextMaterial("${p.name} 第$pdfPage 页", "[p$pdfPage]\n" + result.text, "", "", p.id) {
                                        ocrNote = "第 $pdfPage 页已保存为可搜索文字；请核对 OCR"
                                    }
                                    is cn.yanxu.study.engine.AiOcrResult.Failure -> ocrNote = result.message
                                }
                            }
                        }, enabled = ocrConsent) { Text("识别 PDF 第 $pdfPage 页") }
                    }
                }
                s.textMaterials().take(5).forEach { material ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${material.name} · ${material.text.length} 字", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                        TextButton({ vm.deleteTextMaterial(material.id) }) { Text("删除") }
                    }
                }
                if (result != null) {
                    if (result.hits.isEmpty()) Text("没有匹配的文字；没有跨出已有材料编造结果。", style = MaterialTheme.typography.bodySmall)
                    result.hits.forEach { hit ->
                        SurfaceCard {
                            Text("${hit.kind} · ${hit.label}${hit.page?.let { " · 第 $it 页" } ?: ""}", style = MaterialTheme.typography.titleSmall)
                            Text(hit.snippet, style = MaterialTheme.typography.bodySmall)
                            if (hit.taskId != null) TextButton({ openTask(hit.taskId); onClose() }) { Text("打开对应任务") }
                            if (hit.pdfId != null && hit.page != null) TextButton({ viewHit = hit }) { Text("查看第 ${hit.page} 页") }
                        }
                    }
                    Text(result.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("关闭") } }
    )
    viewHit?.let { hit -> PdfPageDialog(s, hit, context, query) { viewHit = null } }
}
