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
import cn.yanxu.study.engine.ExamWeekMode
import cn.yanxu.study.engine.examPreview
import cn.yanxu.study.engine.examWeekMode
import cn.yanxu.study.engine.factorLabel
import cn.yanxu.study.engine.validateExamWeek
import java.time.LocalDate

/** C04：考试/实习周模式。先预览每天新学比例，再开启；结束后 3 天渐进恢复。 */
@Composable
fun ExamWeekDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit) {
    PagePortal("plan/exam-week",onClose) {
    val existing = s.examWeekMode()
    var start by rememberSaveable { mutableStateOf(existing?.startDate ?: LocalDate.now().toString()) }
    var end by rememberSaveable { mutableStateOf(existing?.endDate ?: LocalDate.now().plusDays(7).toString()) }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var error by rememberSaveable { mutableStateOf("") }
    val validation = validateExamWeek(start, end)
    val preview = if (validation == null) runCatching {
        s.examPreview(ExamWeekMode(start, end, note))
    }.getOrElse { emptyList() } else emptyList()
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("考试 / 实习周模式") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("期间把新学目标压到 35%，复习、错题、已保留任务和计时规则不动；结束后第 1/2/3 天按 60%/80%/100% 渐进恢复，不一次压满。", style = MaterialTheme.typography.bodySmall)
                Field("开始日期 YYYY-MM-DD", start, { start = it })
                Field("结束日期 YYYY-MM-DD", end, { end = it })
                Field("说明（可留空，如“学校期末周”）", note, { note = it })
                if (validation != null) Text(validation, color = MaterialTheme.colorScheme.error)
                else {
                    Text("预览：", style = MaterialTheme.typography.labelLarge)
                    preview.forEach { day ->
                        Text("${day.date} · ${factorLabel(day.factor)} · 现有新学任务 ${day.newTasks} 项", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("只调整新学目标；不删任务、不改已完成记录、不把减掉的量堆到次日。", style = MaterialTheme.typography.labelSmall)
                }
                if (existing != null) {
                    HorizontalDivider()
                    Text("当前模式：${existing.startDate} — ${existing.endDate}", style = MaterialTheme.typography.bodySmall)
                    TextButton({ vm.act("已结束考试周模式，新学目标恢复") { vm.repo.endExamWeek() }; onClose() }) { Text("提前结束模式") }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                if (validation != null) { error = validation; return@TextButton }
                vm.act("已开启考试周模式，新学目标调低") { vm.repo.startExamWeek(start, end, note) }
                onClose()
            }) { Text(if (existing == null) "开启模式" else "更新模式") }
        },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
    }
}
