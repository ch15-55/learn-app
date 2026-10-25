package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** C06：最近操作记录与安全撤回。没有撤回快照的操作明确说明，不假装能恢复。 */
@Composable
fun OperationHistoryDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit) {
    PagePortal("me/operations",onClose) {
    val operations = s.operations().take(60)
    var error by rememberSaveable { mutableStateOf("") }
    val formatter = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm") }
    fun time(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(formatter)
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("最近操作") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("这里列出真实发生过的更正、移动、重排、恢复与设置变更。撤回会再记一条操作；有后续依赖时功能会拒绝并说明，不覆盖学习记录。", style = MaterialTheme.typography.bodySmall)
                if (operations.isEmpty()) Text("还没有操作记录。")
                operations.forEach { entry ->
                    SurfaceCard {
                        Text("${time(entry.at)} · ${entry.kind}", style = MaterialTheme.typography.labelLarge)
                        Text(entry.detail, style = MaterialTheme.typography.bodySmall)
                        when (entry.kind) {
                            "weekly-minutes" -> TextButton({ vm.act("已撤回上次每周调整") { vm.repo.undoWeeklyMinutes() } }) { Text("撤回这次调整") }
                            "blocked-time" -> TextButton({ vm.act("已移除挡期并重排") { vm.repo.removeBlockedTime(entry.target) } }) { Text("撤回挡期") }
                            "exam-week" -> TextButton({ vm.act("已结束考试周模式") { vm.repo.endExamWeek() } }) { Text("结束该模式") }
                            "swap" -> TextButton({ vm.undoSwap { err -> if (err != null) error = err } }) { Text("撤回这次换科") }
                            "timetable-import" -> TextButton({ vm.undoTimetable { err -> if (err != null) error = err } }) { Text("撤回这次课表导入") }
                            "task-move" -> TextButton({ vm.undoTaskMove() }) { Text("撤回这次移动") }
                            "completion-correct", "completion-undo", "completion" -> Text("完成记录请到对应任务页撤销或更正；这里不覆盖学习记录。", style = MaterialTheme.typography.labelSmall)
                            else -> Text("这项没有独立撤回快照；请到对应页面更正或撤销。", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClose) { Text("关闭") } }
    )
    }
}
