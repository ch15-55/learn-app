package cn.yanxu.study.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** C34：拍封面/目录页 → AI 提取或粘贴解析 → 逐行校正 → 页码核实后保存。 */
@Composable
fun BookTocDialog(vm: StudyViewModel, s: StudySnapshot, initialBook: String = "", initialEdition: String = "", onClose: () -> Unit) {
    PagePortal("hub/book-toc?args="+entryArgs(listOf(initialBook,initialEdition)),onClose) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var book by rememberSaveable { mutableStateOf(initialBook) }
    var edition by rememberSaveable { mutableStateOf(initialEdition) }
    var paste by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val entriesSaver=listSaver<SnapshotStateList<TocEntry>,String>(save={it.map(::entryArgs)},restore={it.mapNotNull{raw->readEntryArgs(raw,TocEntry::class.java)}.toMutableStateList()})
    val entries = rememberSaveable(saver=entriesSaver) { mutableStateListOf<TocEntry>() }
    val photos = remember { mutableStateListOf<Pair<String, ByteArray>>() }
    var photoNames by rememberSaveable { mutableStateOf(listOf<String>()) }
    LaunchedEffect(photoNames) {
        val loaded=withContext(Dispatchers.IO){photoNames.mapNotNull{name->
            val dir=File(context.filesDir,"toc").canonicalFile;val file=File(dir,name).canonicalFile
            if(file.parentFile==dir && file.isFile)name to file.readBytes() else null
        }}
        photos.clear();photos.addAll(loaded)
    }
    val existing = s.bookToc(book, edition)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                    ?: error("无法读取图片")
                val name = "toc-${System.currentTimeMillis()}.jpg"
                withContext(Dispatchers.IO) { File(context.filesDir, "toc").apply { mkdirs() }.resolve(name).writeBytes(bytes) }
                photoNames=photoNames+name
            }.onFailure { error = it.message ?: "图片读取失败" }
        }
    }
    EntryForm(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("教材目录索引") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("拍封面/版本页和目录页，识别后逐行校正。页码只保存你核实过的实物页码；未核实显示“待核实”，不推算习题页，也不混用版本。目录照片只存本机。", style = MaterialTheme.typography.bodySmall)
                Field("书名", book, { book = it })
                Field("版本 / 年份 / 册次", edition, { edition = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("拍照/选目录页") }
                    if (existing != null && entries.isEmpty()) TextButton({ entries += existing.entries; photoNames=emptyList();photos.clear() }) { Text("载入已存目录") }
                }
                photos.takeLast(3).forEach { (_, bytes) ->
                    val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                    if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 120.dp))
                }
                Text("已选照片 ${photos.size} 张（只在本机）", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({
                        if (photos.isEmpty()) { error = "先拍照或选目录页"; return@Button }
                        error = ""; busy = true
                        val images = photos.map { (_, bytes) -> AiWireImage("image/jpeg", bytes) }
                        vm.aiExtractToc(images, book, edition) { result ->
                            busy = false
                            when (result) {
                                is AiTocResult.Success -> { entries.clear(); entries += result.entries; error = "已提取 ${result.entries.size} 行；请逐行核对页码" }
                                is AiTocResult.Failure -> error = result.message
                            }
                        }
                    }, enabled = !busy) { Text(if (busy) "识别中…" else "AI 识别目录") }
                    OutlinedButton({ if (book.isBlank() || edition.isBlank()) error = "先填书名和版本" else error = "AI 未配置时可用粘贴解析；不会伪造识别结果" }) { Text("识别说明") }
                }
                Field("粘贴目录文字（每行末尾写页码）", paste, { paste = it }, single = false)
                TextButton({
                    val parsed = parseTocText(paste)
                    if (parsed.isEmpty()) error = "没有解析到“标题 + 页码”的行；页码缺失的行不会猜"
                    else { entries.clear(); entries += parsed; error = "解析 ${parsed.size} 行；页码仍需逐行核实" }
                }) { Text("解析粘贴目录") }
                if (entries.isNotEmpty()) {
                    Text("目录（${entries.size} 行）", style = MaterialTheme.typography.labelLarge)
                    entries.forEachIndexed { index, entry ->
                        SurfaceCard {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Field("章节", entry.chapter, { value -> entries[index] = entry.copy(chapter = value) }, Modifier.weight(1f))
                                Field("页码", entry.page?.toString() ?: "", { value ->
                                    val page = value.toIntOrNull()
                                    if (value.isBlank() || (page != null && page in 1..2000)) entries[index] = entry.copy(page = page, pageVerified = false)
                                }, Modifier.width(90.dp), numeric = true)
                            }
                            Field("标题", entry.title, { value -> entries[index] = entry.copy(title = value) })
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Checkbox(entry.pageVerified, { checked -> entries[index] = entry.copy(pageVerified = checked) })
                                Text("页码已按实物核实（${tocPageLabel(entry)}）", style = MaterialTheme.typography.labelSmall)
                                TextButton({ entries.removeAt(index) }) { Text("删除") }
                            }
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({
                if (book.isBlank() || edition.isBlank() || entries.isEmpty()) { error = "书名、版本和至少一行目录不能为空"; return@TextButton }
                val unverified = entries.count { it.page != null && !it.pageVerified }
                vm.act("目录已保存；$unverified 行页码仍待核实") {
                    vm.repo.saveBookToc(BookToc(book, edition, entries.toList(), photos.size))
                }
                onClose()
            }) { Text("保存目录") }
        },
        dismissButton = { TextButton({ if (!busy) onClose() }) { Text("取消") } }
    )
    }
}
