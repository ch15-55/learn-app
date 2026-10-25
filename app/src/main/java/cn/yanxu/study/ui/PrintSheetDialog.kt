package cn.yanxu.study.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.wrongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** C22：错题打印复习版。题目页留答题空间，答案解析另页；导出前可预览范围。 */
@Composable
fun PrintSheetDialog(vm: StudyViewModel, s: StudySnapshot, initialIds: List<String>, onClose: () -> Unit) {
    PagePortal("wrong/print?args="+entryArgs(initialIds),onClose) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(initialIds.distinct().take(8).toSet()) }
    var includeImages by rememberSaveable { mutableStateOf(true) }
    var answerLines by rememberSaveable { mutableIntStateOf(6) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    val candidates = remember(s.wrong) {
        s.wrong.filter { !it.resolved }.map { s.wrongItem(it) }.sortedByDescending { it.meta.createdAt }.take(30)
    }
    val printer = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            try {
                val bytes = withContext(Dispatchers.IO) {
                    vm.repo.buildWrongPrintPdf(selected.toList(), includeImages, answerLines)
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("无法写入所选位置")
                }
                vm.message.value = "打印复习版已生成：${bytes.size / 1024} KB，答案在单独页"
                onClose()
            } catch (e: Exception) {
                error = inputError(e)
            } finally { busy = false }
        }
    }
    EntryForm(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("打印错题复习版") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("选题后生成 A4 PDF：题目页留答题空间，答案与解析单独成页；公式以文本绘制，长图按页宽缩放。", style = MaterialTheme.typography.bodySmall)
                Text("已选 ${selected.size} / 最多 8 题", style = MaterialTheme.typography.labelLarge)
                candidates.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(item.wrong.id in selected, { checked ->
                            selected = if (checked) (selected + item.wrong.id).take(8).toSet() else selected - item.wrong.id
                        })
                        Column(Modifier.weight(1f)) {
                            Text(item.wrong.reason.ifBlank { item.meta.statement }.take(60), style = MaterialTheme.typography.bodySmall)
                            Text(item.node?.title ?: "未归类", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(includeImages, { includeImages = !includeImages }, label = { Text("附原题图") })
                    listOf(0, 4, 6, 8).forEach { n ->
                        FilterChip(answerLines == n, { answerLines = n }, label = { Text("答题 ${n} 行") })
                    }
                }
                Text("答案页只使用你记录过的订正；没有记录时会明确写“未记录”，不编造。", style = MaterialTheme.typography.labelSmall)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                if (selected.isEmpty()) { error = "先选至少一道错题"; return@TextButton }
                error = ""
                printer.launch("YanXu-wrong-review-${java.time.LocalDate.now()}.pdf")
            }, enabled = !busy) { Text(if (busy) "生成中…" else "选择位置并生成 PDF") }
        },
        dismissButton = { TextButton({ if (!busy) onClose() }) { Text("取消") } }
    )
    }
}
