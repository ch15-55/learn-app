package cn.yanxu.study.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.checkSwap
import java.time.LocalDate

/** C15：把当前任务和另一科目未开始的任务交换日期/时段；先校验再确认，可撤回。 */
@Composable
fun SwapTaskDialog(vm: StudyViewModel, s: StudySnapshot, task: LearningTask, onClose: () -> Unit) {
    PagePortal("task/"+RouteIds.encode(task.id)+"/swap",onClose) {
    val today = LocalDate.now().toString()
    val candidates = remember(s.tasks, s.assignments, task.id) {
        s.tasks.filter {
            it.id != task.id && it.status == "未开始" && !it.finished() && it.date >= today &&
                s.shownInCurrentPlan(it) && s.nodes.find { n -> n.id == it.nodeId }?.subjectId !=
                s.nodes.find { n -> n.id == task.nodeId }?.subjectId
        }.sortedWith(compareBy<LearningTask> { it.date }.thenBy { it.id }).take(12)
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    val canUndo = s.versions.any { it.id == "swap-last" }
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("换个科目学") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("只交换两项已经排进计划、尚未开始的任务；保留 taskId、笔记、照片和身份，不新增任务、不复制作答。", style = MaterialTheme.typography.bodySmall)
                if (candidates.isEmpty()) Text("今天和之后没有另一科目的未开始任务可换。", style = MaterialTheme.typography.bodyMedium)
                candidates.forEach { other ->
                    val check = s.checkSwap(task, other)
                    SurfaceCard(Modifier.clickable(enabled = check.ok) { selected = other.id }) {
                        Text(other.title, style = MaterialTheme.typography.titleMedium)
                        Text("${other.date} · ${other.minutes} 分钟", style = MaterialTheme.typography.bodySmall)
                        Text(if (check.ok) "可以交换：" + (check.plan?.explanation?.lineSequence()?.firstOrNull() ?: "") else check.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (check.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        if (selected == other.id) Text("已选中这一项", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Text("交换后会明确显示两项各自去了哪一天；可撤回，但已经开始学习后不整段抹掉记录。", style = MaterialTheme.typography.labelSmall)
                if (note.isNotBlank()) Text(note, color = MaterialTheme.colorScheme.error)
                if (canUndo) TextButton({ vm.undoSwap { err -> if (err == null) onClose() else note = err } }) { Text("撤回上次换科") }
            }
        },
        confirmButton = {
            TextButton({
                val other = candidates.find { it.id == selected } ?: run { note = "先选一项要交换的任务"; return@TextButton }
                vm.swapTasks(task, other) { err -> if (err == null) onClose() else note = err }
            }, enabled = selected != null) { Text("确认交换") }
        },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
    }
}
