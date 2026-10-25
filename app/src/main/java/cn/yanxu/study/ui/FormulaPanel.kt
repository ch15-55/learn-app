package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.recordFormulaLookup
import cn.yanxu.study.engine.FormulaEntry
import cn.yanxu.study.engine.FormulaReference

/** C62：公式定理条件速查。条件与边界逐条显示；不冒充具体教材页码，不生成背诵任务。 */
@Composable
fun FormulaPanel(vm: StudyViewModel? = null, taskId: String? = null) {
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }
    val results = remember(query) { FormulaReference.search(query) }
    LaunchedEffect(taskId) {
        if (taskId != null && vm != null) vm.act("已记为辅助查阅；不改成绩") { vm.repo.recordFormulaLookup(taskId, "formula-reference") }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("公式定理条件速查", style = MaterialTheme.typography.titleMedium)
            Text("只收通用定义/定理，逐条写适用条件、边界和来源说明；不冒充你的教材页码，也不生成背诵任务。", style = MaterialTheme.typography.bodySmall)
            Field("搜索（如 极限、链式、可逆）", query, { query = it })
            Text("作答中查看会记为辅助，不修改成绩或掌握。", style = MaterialTheme.typography.labelSmall)
        }
        if (results.isEmpty()) item { SurfaceCard { Text("没有匹配的条目；换一个关键词，或直接看全部。") } }
        items(results, key = { it.id }) { entry ->
            FormulaCard(entry, expanded == entry.id) { expanded = if (expanded == entry.id) null else entry.id }
        }
        item {
            Text("这些条目是通用数学结论，未逐条核对你的教材版本；考试引用前请以任课教材为准。", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun FormulaCard(entry: FormulaEntry, open: Boolean, toggle: () -> Unit) {
    SurfaceCard {
        Text(entry.title, style = MaterialTheme.typography.titleMedium)
        Text(entry.formula, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        TextButton(toggle) { Text(if (open) "收起条件与边界" else "查看条件与边界") }
        if (open) {
            Text("适用条件：${entry.conditions}", style = MaterialTheme.typography.bodySmall)
            Text("边界/易错：${entry.boundary}", style = MaterialTheme.typography.bodySmall)
            Text("来源：${entry.source}", style = MaterialTheme.typography.labelSmall)
            if (!entry.verifiedAgainstTextbook) {
                Text("未核对你的教材版本或页码，不把它当作教材引用。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
fun FormulaDialog(vm: StudyViewModel, taskId: String, onClose: () -> Unit) {
    PagePortal("task/"+RouteIds.encode(taskId)+"/formulas",onClose) {
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("公式速查（辅助）") },
        text = { Box(Modifier.heightIn(max = 520.dp)) { FormulaPanel(vm, taskId) } },
        confirmButton = { TextButton(onClose) { Text("关闭") } }
    )
    }
}
