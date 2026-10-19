package cn.yanxu.study.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.textMaterials
import cn.yanxu.study.engine.searchMaterials

/** C50：资料内文字查找；可点知识点作关键词，命中带上下文，扫描页明确不可搜。 */
@Composable
fun MaterialSearchDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit, openTask: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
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
                        }
                    }
                    Text(result.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("关闭") } }
    )
}
