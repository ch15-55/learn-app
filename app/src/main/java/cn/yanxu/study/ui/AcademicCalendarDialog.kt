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
import cn.yanxu.study.engine.*
import java.time.LocalDate

/** C42：学期结束与假期作息。只补必要日期/上限；旧课程结束后不占假期，不重置进度。 */
@Composable
fun AcademicCalendarDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit) {
    PagePortal("plan/academic",onClose) {
    val existing = s.academicCalendar()
    var end by rememberSaveable { mutableStateOf(existing?.semesterEnd ?: "") }
    var holidayStart by rememberSaveable { mutableStateOf(existing?.holidayStart ?: "") }
    var holidayEnd by rememberSaveable { mutableStateOf(existing?.holidayEnd ?: "") }
    var minutes by rememberSaveable { mutableStateOf((existing?.holidayMinutes ?: 120).toString()) }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var error by rememberSaveable { mutableStateOf("") }
    val parsed = AcademicCalendar(end.trim(), holidayStart.trim(), holidayEnd.trim(), minutes.toIntOrNull() ?: 0, note)
    val validation = validateAcademicCalendar(s.profile.semesterStart, parsed)
    val regularCourses = s.courses.count { it.exactDate.isBlank() }
    val preview = if (validation == null && holidayStart.isNotBlank()) {
        val start = runCatching { LocalDate.parse(holidayStart) }.getOrNull()
        if (start == null) emptyList() else (0..6).map { start.plusDays(it.toLong()) }.filter { !it.isAfter(LocalDate.parse(holidayEnd)) }.map { day ->
            val base = Planner.suggestedMinutes(s, day)
            day to holidayAdjustedMinutes(base, true, minutes.toIntOrNull() ?: 120)
        }
    } else emptyList()
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("学期结束与假期作息") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("学期结束后，常规课程不再占用假期；假期只按你确认的每日上限，不默认全天可学。既有任务、掌握和计时记录不重置，只调整未来排程。", style = MaterialTheme.typography.bodySmall)
                Field("学期结束日期 YYYY-MM-DD（可留空）", end, { end = it })
                Field("假期开始日期 YYYY-MM-DD（可留空）", holidayStart, { holidayStart = it })
                Field("假期结束日期 YYYY-MM-DD（可留空）", holidayEnd, { holidayEnd = it })
                Field("假期每日上限（30–480 分钟）", minutes, { minutes = it }, numeric = true)
                Field("备注（可留空）", note, { note = it })
                if (validation != null) Text(validation, color = MaterialTheme.colorScheme.error)
                else {
                    Text("学期结束后将停止 ${regularCourses} 门常规课程占用；单日临时安排仍按日期生效。", style = MaterialTheme.typography.bodySmall)
                    if (preview.isNotEmpty()) {
                        Text("假期前 7 天预览（新学+复习总预算上限）：", style = MaterialTheme.typography.labelLarge)
                        preview.forEach { (day, cap) -> Text("$day · 最多 $cap 分钟", style = MaterialTheme.typography.bodySmall) }
                    }
                    Text("只影响未来排程；已完成记录和书签不动。没有新学期的课程数据时，不自动生成新学期安排。", style = MaterialTheme.typography.labelSmall)
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                if (validation != null) { error = validation; return@TextButton }
                vm.act("学期/假期安排已保存，未来排程已更新") {
                    vm.repo.putRecord("academic-calendar", parsed)
                    vm.repo.plan(LocalDate.now(), recalculate = true)
                }
                onClose()
            }) { Text("保存并重排未来") }
        },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
    }
}
