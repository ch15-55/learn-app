package cn.yanxu.study.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.core.graphics.createBitmap
import cn.yanxu.study.data.PdfMaterial
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.pdfMaterials
import cn.yanxu.study.data.textMaterials

import cn.yanxu.study.engine.searchMaterials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** C50：资料内文字查找；可点知识点作关键词，命中带上下文，扫描页明确不可搜。 */
@Composable
fun MaterialSearchDialog(
    vm: StudyViewModel,
    s: StudySnapshot,
    onClose: () -> Unit,
    openTask: (String) -> Unit,
    onAskAi: (String, String, Int) -> Unit = { _, _, _ -> }
) {
    PagePortal("hub/material-search",onClose) {
    var query by rememberSaveable { mutableStateOf("") }
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var ocrConsent by rememberSaveable { mutableStateOf(false) }
    var ocrNote by rememberSaveable { mutableStateOf("") }
    var ocrBusy by remember { mutableStateOf(false) }
    val vmOcrBusy by vm.aiOcrBusy.collectAsState()
    var pdfId by rememberSaveable { mutableStateOf<String?>(null) }
    var pdfPage by rememberSaveable { mutableIntStateOf(1) }
    var viewHit by remember { mutableStateOf<cn.yanxu.study.engine.MaterialHit?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var lastOcrRequest by rememberSaveable { mutableStateOf("") }
    var ocrDraft by rememberSaveable { mutableStateOf("") }
    var hasOcrDraft by rememberSaveable { mutableStateOf(false) }
    var ocrDraftPdfId by rememberSaveable { mutableStateOf("") }
    var ocrDraftPdfName by rememberSaveable { mutableStateOf("") }
    var ocrDraftPage by rememberSaveable { mutableIntStateOf(0) }
    val selected = s.pdfMaterials().find { it.id == pdfId }

    val ocrPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (ocrBusy || vmOcrBusy) { ocrNote = "上一次识别还在进行中"; return@rememberLauncherForActivityResult }
        ocrBusy = true
        val requestId = UUID.randomUUID().toString()
        lastOcrRequest = requestId
        scope.launch {
            val read = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            total += n
                            require(total <= 24 * 1024 * 1024) { "图片超过 24MB，无法识别；请压缩或缩小后重试，原图仍保留" }
                            out.write(buffer, 0, n)
                        }
                        out.toByteArray()
                    }
                }
            }
            if (lastOcrRequest != requestId) return@launch
            val bytes = read.getOrNull()
            if (bytes == null || bytes.isEmpty()) { ocrBusy = false; ocrNote = read.exceptionOrNull()?.message ?: "图片读取失败，请重新选择"; return@launch }
            vm.ocrPage(bytes) { result ->
                if (lastOcrRequest != requestId) return@ocrPage
                ocrBusy = false
                when (result) {
                    is cn.yanxu.study.engine.AiOcrResult.Success -> {
                        ocrDraft = result.text
                        hasOcrDraft = true
                        ocrDraftPdfId = ""
                        ocrDraftPage = 0
                        ocrNote = "识别完成，请核对并校正后保存。"
                    }
                    is cn.yanxu.study.engine.AiOcrResult.Failure -> ocrNote = result.message
                }
            }
        }
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        vm.importPdf(uri, "PDF 资料") { imported ->
            pdfId = imported.id
            pdfPage = 1
            ocrNote = "已导入 ${imported.pageCount} 页；未 OCR 的页仍不可搜索"
        }
    }
    val result = remember(query, s.tasks, s.versions, s.wrong, s.images) {
        if (query.isBlank()) null else s.searchMaterials(query)
    }

    fun recognizePage(material: PdfMaterial, page: Int) {
        if (ocrBusy || vmOcrBusy) { ocrNote = "上一次识别还在进行中"; return }
        if (!vm.hasAiKey()) { ocrNote = "先在「我的 → AI 与 DeepSeek」配置密钥"; return }
        val requestId = UUID.randomUUID().toString()
        lastOcrRequest = requestId
        ocrBusy = true
        ocrNote = "正在渲染第 $page 页并发送识别…"
        scope.launch {
            val bytes = runCatching {
                withContext(Dispatchers.IO) { renderPdfPage(File(File(context.filesDir, "pdf-materials"), material.fileName), page) }
            }.getOrNull()
            if (lastOcrRequest != requestId) return@launch
            if (bytes == null) { ocrBusy = false; ocrNote = "PDF 页渲染失败"; return@launch }
            ocrNote = "正在识别第 $page 页…（可能计费）"
            vm.ocrPage(bytes) { response ->
                if (lastOcrRequest != requestId) return@ocrPage
                ocrBusy = false
                when (response) {
                    is cn.yanxu.study.engine.AiOcrResult.Success -> {
                        val latest = vm.state.value
                        if (latest != null && latest.pdfMaterials().none { it.id == material.id }) {
                            ocrNote = "PDF 已删除，迟到的识别结果未写回"
                            return@ocrPage
                        }
                        ocrDraft = response.text
                        hasOcrDraft = true
                        ocrDraftPdfId = material.id
                        ocrDraftPdfName = material.name
                        ocrDraftPage = page
                        ocrNote = "第 $page 页识别完成，请核对并校正后保存；保存才会替换同页旧文字。"
                    }
                    is cn.yanxu.study.engine.AiOcrResult.Failure -> ocrNote = response.message
                }
            }
        }
    }

    EntryForm(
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
                    Text("文字资料（TXT/粘贴或 PDF 页 OCR）", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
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
                        if (!vm.hasAiKey()) ocrNote = "先在「我的 → AI 与 DeepSeek」配置密钥"
                        else ocrPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, enabled = ocrConsent && !ocrBusy && !vmOcrBusy && !hasOcrDraft) { Text(if (ocrBusy || vmOcrBusy) "识别中…" else "选照片并识别这一页") }
                    if (ocrBusy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        TextButton({ lastOcrRequest = ""; vm.cancelOcr(); ocrBusy = false; ocrNote = "已取消等待；服务端是否已执行/计费无法确认" }) { Text("取消识别") }
                    }
                    if (ocrNote.isNotBlank()) Text(ocrNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    if (hasOcrDraft) {
                        Text("核对识别文字${if (ocrDraftPage > 0) " · 第 $ocrDraftPage 页" else ""}；不确定处请对照原图。", style = MaterialTheme.typography.labelSmall)
                        Field("识别结果（可校正）", ocrDraft, { ocrDraft = it }, single = false)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button({
                                if (ocrDraftPdfId.isEmpty()) {
                                    vm.saveTextMaterial("OCR 页 ${java.time.LocalDate.now()}", "[p1]\n" + ocrDraft, "", "", page = 1) {
                                        ocrDraft = ""; hasOcrDraft = false; ocrNote = "已保存为可搜索文字"
                                    }
                                } else if (vm.state.value?.pdfMaterials()?.none { it.id == ocrDraftPdfId } != false) {
                                    ocrNote = "PDF 已删除，识别结果未保存"
                                } else {
                                    val targetId = ocrDraftPdfId
                                    val targetPage = ocrDraftPage
                                    vm.savePdfPageText(targetId, targetPage, "$ocrDraftPdfName 第$targetPage 页", ocrDraft) { err ->
                                        ocrNote = err ?: "第 $targetPage 页已保存为可搜索文字"
                                        if (err == null) { pdfId = targetId; pdfPage = targetPage; ocrDraft = ""; hasOcrDraft = false }
                                    }
                                }
                            }, enabled = ocrDraft.isNotBlank()) { Text("保存校正后的文字") }
                            TextButton({ ocrDraft = ""; hasOcrDraft = false; ocrNote = "已放弃识别结果，原有文字未改变" }) { Text("放弃结果") }
                        }
                    }
                    HorizontalDivider()
                    Text("PDF 资料：导入本机副本后逐页 OCR；未识别页不可搜索。列表会持久保存，重启后不用重新导入。", style = MaterialTheme.typography.labelSmall)
                    Button({ pdfPicker.launch(arrayOf("application/pdf")) }) { Text("导入 PDF") }
                    if (s.pdfMaterials().isNotEmpty()) {
                        Text("已导入的 PDF", style = MaterialTheme.typography.labelLarge)
                        s.pdfMaterials().reversed().take(100).forEach { p ->
                            val ocrPages = s.textMaterials().count { it.pdfId == p.id }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${p.name} · ${p.pageCount} 页 · 已识别 $ocrPages 页", style = MaterialTheme.typography.bodySmall)
                                    if (pdfId == p.id) Text("当前选择第 $pdfPage 页", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                TextButton({ pdfId = p.id; pdfPage = 1; ocrNote = "" }) { Text(if (pdfId == p.id) "已选" else "继续识别") }
                                TextButton({ vm.deletePdfMaterial(p.id) }) { Text("删除") }
                            }
                        }
                    }
                    selected?.let { p ->
                        Text("${p.name} · ${p.pageCount} 页 · 当前第 $pdfPage 页", style = MaterialTheme.typography.labelSmall)
                        Slider(pdfPage.toFloat(), { pdfPage = it.toInt().coerceIn(1, p.pageCount) }, valueRange = 1f..p.pageCount.toFloat(), steps = (p.pageCount - 2).coerceAtLeast(0))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Button({ recognizePage(p, pdfPage) }, enabled = ocrConsent && !ocrBusy && !vmOcrBusy && !hasOcrDraft) { Text("识别 PDF 第 $pdfPage 页") }
                            val hasOcr = s.textMaterials().any { it.pdfId == p.id && (it.page == pdfPage || it.text.trimStart().startsWith("[p$pdfPage]")) }
                            TextButton({ onAskAi("pdf", p.id, pdfPage); onClose() }, enabled = hasOcr) { Text("带第 $pdfPage 页问 AI") }
                        }
                        if (!ocrConsent) Text("识别前请先勾选“我确认发送这一页图片”；PDF 页图会作为图片发送。", style = MaterialTheme.typography.labelSmall)
                    }
                }
                s.textMaterials().reversed().take(20).forEach { material ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${material.name} · ${material.text.length} 字", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                        TextButton({ vm.deleteTextMaterial(material.id) }) { Text("删除") }
                    }
                }
                result?.let { found ->
                    Text("命中 ${found.hits.size} 处", style = MaterialTheme.typography.labelLarge)
                    found.hits.forEach { hit ->
                        SurfaceCard {
                            Text("${hit.kind} · ${hit.label}", style = MaterialTheme.typography.labelLarge)
                            if (hit.page != null) Text("第 ${hit.page} 页", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(hit.snippet, style = MaterialTheme.typography.bodySmall)
                            when {
                                hit.pdfId != null && hit.page != null -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton({ viewHit = hit }) { Text("查看第 ${hit.page} 页") }
                                    TextButton({ onAskAi("pdf", hit.pdfId!!, hit.page); onClose() }) { Text("带这一页问 AI") }
                                }
                                hit.taskId != null -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton({ openTask(hit.taskId); onClose() }) { Text("打开对应任务") }
                                    TextButton({ onAskAi("task", hit.taskId!!, 0); onClose() }) { Text("带任务问 AI") }
                                }
                                hit.sourceId.startsWith("text:") -> TextButton({ onAskAi("text", hit.sourceId.removePrefix("text:"), hit.page ?: 0); onClose() }) { Text("带这段资料问 AI") }
                            }
                        }
                    }
                    Text(found.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("关闭") } }
    )
    viewHit?.let { hit -> PdfPageDialog(s, hit, context, query) { viewHit = null } }
    }
}

/** 页图渲染放到 IO；限制宽度与像素，压缩后立即回收 bitmap。 */
private fun renderPdfPage(file: File, page: Int): ByteArray? {
    if (!file.isFile || file.length() > 200L * 1024 * 1024) return null
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { renderer ->
            if (page !in 1..renderer.pageCount) return null
            renderer.openPage(page - 1).use { p ->
                val width = 1000
                val height = (width.toLong() * p.height / p.width).toInt().coerceIn(1, 5000)
                val bitmap = createBitmap(width, height)
                try {
                    p.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    return out.toByteArray()
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }
}
