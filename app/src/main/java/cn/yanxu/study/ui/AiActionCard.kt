package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yanxu.study.data.*

/**
 * F10 结果卡：先说结果，再给可展开的差异和撤回。
 * 预览类操作必须在这里确认；确认前没有任何业务数据被改动。
 */
@Composable
fun AiActionCard(
    vm: StudyViewModel,
    actionId: String,
    onOpenTask: (String) -> Unit = {},
    onOpenHistory: () -> Unit = {}
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val record = s?.aiAction(actionId) ?: return
    var note by remember(actionId) { mutableStateOf("") }
    val statusText = when (record.status) {
        AiActionRecord.PENDING, AiActionRecord.RUNNING -> "正在执行…"
        AiActionRecord.PREVIEW -> "待确认 · 还没有改动数据"
        AiActionRecord.STALE -> "数据有变化 · 等待重新确认"
        AiActionRecord.DONE -> if (record.undoneAt > 0) "已撤回" else "已完成"
        AiActionRecord.FAILED -> "没有执行"
        AiActionRecord.CANCELLED -> "已取消"
        AiActionRecord.REVERTED -> "已撤回"
        else -> record.status
    }
    val failed = record.status == AiActionRecord.FAILED
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("助手操作", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text(statusText, style = MaterialTheme.typography.labelSmall)
            }
            Text(record.summary, style = MaterialTheme.typography.bodyMedium)
            if (record.detail.isNotBlank() && record.status != AiActionRecord.DONE) {
                Text(record.detail.take(400), style = MaterialTheme.typography.bodySmall)
            }
            if (record.detail.isNotBlank()) {
                DetailDisclosure("查看具体差异与影响") {
                    Text(record.detail.take(4000), style = MaterialTheme.typography.bodySmall)
                    Text("操作编号 ${record.id.take(8)} · 来源：聊天助手 · 状态独立保存在本机", style = MaterialTheme.typography.labelSmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                when (record.status) {
                    AiActionRecord.PREVIEW, AiActionRecord.STALE -> {
                        Button({ vm.confirmAiAction(actionId) { note = it } }) { Text(if (record.status == AiActionRecord.STALE) "按最新差异确认" else "确认执行") }
                        TextButton({ vm.cancelAiAction(actionId) { note = it } }) { Text("取消") }
                    }
                    AiActionRecord.DONE -> {
                        if (record.undoneAt == 0L) {
                            if (record.undoable && !record.truncated) {
                                TextButton({ vm.undoAiAction(actionId) { note = it } }) { Text("撤回") }
                            } else {
                                Text("这次操作不支持撤回", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        val taskId = record.entityIds.firstOrNull()
                        if (taskId != null && s?.tasks?.any { it.id == taskId } == true) {
                            TextButton({ onOpenTask(taskId) }) { Text("打开任务") }
                        }
                        TextButton(onOpenHistory) { Text("操作记录") }
                    }
                    else -> Unit
                }
                if (note.isNotBlank()) Text(note.take(120), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
