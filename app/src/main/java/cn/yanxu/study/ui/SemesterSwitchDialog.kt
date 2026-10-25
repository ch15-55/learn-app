package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.SemesterSwitchBackup
import cn.yanxu.study.engine.semesterSwitchPreview
import cn.yanxu.study.engine.validateSemesterSwitch
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** C42：新学期切换向导。只改学期起点与旧课程；预览后确认，可撤回。 */
@Composable
fun SemesterSwitchDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit) {
    PagePortal("plan/semester",onClose) {
    val old = s.profile.semesterStart
    var newStart by rememberSaveable { mutableStateOf(LocalDate.parse(old).plusWeeks(20).with(TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY)).toString()) }
    var stopOld by rememberSaveable { mutableStateOf(true) }
    var note by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    val validation = validateSemesterSwitch(old, newStart)
    val preview = runCatching { semesterSwitchPreview(s.courses, old, newStart) }.getOrNull()
    val backup = s.record<SemesterSwitchBackup>("semester-switch-backup")
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("切换到新学期") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("只更新学期起点、停用旧常规课程并重排未来；任务、掌握、错题和计时记录不重置。切换后请导入新学期课表。", style = MaterialTheme.typography.bodySmall)
                Text("当前学期起点：$old", style = MaterialTheme.typography.bodySmall)
                Field("新学期第1周周一 YYYY-MM-DD", newStart, { newStart = it })
                if (validation != null) Text(validation, color = MaterialTheme.colorScheme.error)
                else preview?.let {
                    Text("旧常规课程 ${it.regularCourses} 门将${if (stopOld) "停用" else "保留"}；单日临时安排 ${it.exactCourses} 条不受影响。", style = MaterialTheme.typography.bodySmall)
                    Text("预览：新学期从 $newStart 起算第 1 周；旧课程周次不自动平移，停用后需导入新课表。", style = MaterialTheme.typography.labelSmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(stopOld, { stopOld = it })
                    Text("停用旧常规课程（保留单日安排）", Modifier.padding(top = 12.dp))
                }
                Field("备注（可留空）", note, { note = it })
                if (backup != null) {
                    HorizontalDivider()
                    Text("上次切换：${backup.oldStart} → ${backup.newStart}", style = MaterialTheme.typography.labelSmall)
                    TextButton({ vm.act("已撤回学期切换") { vm.repo.undoSemesterSwitch() }; onClose() }) { Text("撤回上次切换") }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                if (validation != null) { error = validation; return@TextButton }
                vm.act("已切换学期并重排未来；进度未重置") { vm.repo.switchSemester(newStart, stopOld, note) }
                onClose()
            }) { Text("确认切换") }
        },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
    }
}
