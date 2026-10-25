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
import cn.yanxu.study.engine.blockAffected
import cn.yanxu.study.engine.blockedPeriods
import cn.yanxu.study.engine.validateBlockedPeriod
import java.time.LocalDate

/** C56：临时有事挡期。先预览受影响任务，再写入一次性占用并重排；不记学习失败。 */
@Composable
fun BlockTimeDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit) {
    PagePortal("plan/block",onClose) {
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var start by rememberSaveable { mutableStateOf("14:00") }
    var end by rememberSaveable { mutableStateOf("17:00") }
    var note by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    val startMinute = runCatching { parseClock(start) }.getOrNull()
    val endMinute = runCatching { parseClock(end) }.getOrNull()
    val validation = if (startMinute != null && endMinute != null) validateBlockedPeriod(date, startMinute, endMinute) else "请填写 HH:mm 时间"
    val affected = if (validation == null && startMinute != null && endMinute != null) s.blockAffected(date, startMinute, endMinute) else emptyList()
    val existing = s.blockedPeriods()
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("临时有事挡期") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("圈定一小段未来时间，先看会影响哪些任务，再局部挡期并重排。有事不算学习失败，不改计时、不把减掉的量堆到次日。", style = MaterialTheme.typography.bodySmall)
                Field("日期 YYYY-MM-DD", date, { date = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("开始 HH:mm", start, { start = it }, Modifier.weight(1f))
                    Field("结束 HH:mm", end, { end = it }, Modifier.weight(1f))
                }
                Field("说明（可留空）", note, { note = it })
                if (validation != null) Text(validation, color = MaterialTheme.colorScheme.error)
                else Text("受影响任务 ${affected.size} 项：", style = MaterialTheme.typography.labelLarge)
                affected.take(6).forEach { t ->
                    val a = s.assignments.find { it.taskId == t.id }
                    Text("· ${t.title}  ${a?.let { clock(it.startMinute) + "–" + clock(it.endMinute) } ?: "待安排"}", style = MaterialTheme.typography.bodySmall)
                }
                if (affected.size > 6) Text("另有 ${affected.size - 6} 项", style = MaterialTheme.typography.bodySmall)
                if (existing.isNotEmpty()) {
                    HorizontalDivider()
                    Text("已有挡期", style = MaterialTheme.typography.labelLarge)
                    existing.take(4).forEach { b ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(b.label(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton({ vm.act("已移除挡期并重排") { vm.repo.removeBlockedTime(b.id) } }) { Text("撤回") }
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                if (validation != null || startMinute == null || endMinute == null) { error = validation ?: "时间无效"; return@TextButton }
                vm.act("已挡期并重排未来安排") { vm.repo.applyBlockedTime(date, startMinute, endMinute, note) }
                onClose()
            }) { Text("确认挡期并重排") }
        },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
    }
}
