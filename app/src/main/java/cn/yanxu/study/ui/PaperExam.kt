package cn.yanxu.study.ui

import androidx.compose.foundation.horizontalScroll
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
import cn.yanxu.study.engine.defaultPaperGroups
import cn.yanxu.study.engine.paperExam
import java.time.LocalDate

/** C37：开始一份纸质整卷；真实预算、同一计时会话，不建备用小测。 */
@Composable
fun PaperExamStartDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit, onStarted: (String) -> Unit) {
    PagePortal("review/paper-start",onClose) {
    val subjects = s.subjects.map { it.name }.ifEmpty { listOf("数学一", "408", "英语一", "政治") }
    var subject by rememberSaveable { mutableIntStateOf(0) }
    var source by rememberSaveable { mutableStateOf("") }
    var year by rememberSaveable { mutableStateOf(LocalDate.now().year.toString()) }
    var minutes by rememberSaveable { mutableStateOf("180") }
    var count by rememberSaveable { mutableIntStateOf(3) }
    var error by rememberSaveable { mutableStateOf("") }
    val groupsPreview = runCatching { defaultPaperGroups(minutes.toInt(), count) }.getOrElse { emptyList() }
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("开始整卷限时复盘") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("使用真实试卷信息，按题组记录耗时与得分。训练会占用当天真实预算，并复用同一学习计时；不生成备用小测，不预测考研分数。", style = MaterialTheme.typography.bodySmall)
                Text("科目", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    subjects.forEachIndexed { i, name -> FilterChip(subject == i, { subject = i }, label = { Text(name) }) }
                }
                Field("试卷来源（如张宇八套卷）", source, { source = it })
                Field("试卷年份", year, { year = it }, numeric = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("总时长（分钟）", minutes, { minutes = it }, Modifier.weight(1f), numeric = true)
                    Field("题组数量 1–8", count.toString(), { count = it.toIntOrNull() ?: count }, Modifier.weight(1f), numeric = true)
                }
                Text("题组默认按时长均分，可在结束后逐组记分；主观题默认标自评。", style = MaterialTheme.typography.bodySmall)
                groupsPreview.forEach { g -> Text("${g.name} · ${g.allottedMinutes} 分钟 · 满分 ${g.maximum}（自评）", style = MaterialTheme.typography.labelSmall) }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                val y = year.toIntOrNull(); val mins = minutes.toIntOrNull(); val n = count
                if (source.isBlank() || y == null || y !in 1900..2100 || mins == null || mins !in 1..600 || n !in 1..8) {
                    error = "请检查来源、年份、时长和题组数量"; return@TextButton
                }
                vm.startPaperExam(subjects[subject], source.trim(), y, mins, defaultPaperGroups(mins, n)) { id -> onStarted(id) }
            }) { Text("开始并计时") }
        },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
    }
}

/** 整卷进行中的面板：题组耗时/得分、主观自评、结束保存。 */
@Composable
fun PaperExamPanel(vm: StudyViewModel, s: StudySnapshot, task: LearningTask, timerSeconds: Long, timerTaskId: String?) {
    val session = s.paperExam(task.id) ?: return
    if (session.status != "active") {
        SurfaceCard {
            Text("整卷已结束", style = MaterialTheme.typography.titleMedium)
            Text(session.summary(), style = MaterialTheme.typography.bodySmall)
            Text("这次记录已写入考试记录，不换算成考研预测分。", style = MaterialTheme.typography.labelSmall)
        }
        return
    }
    val scores = remember(session.taskId) { mutableStateMapOf<Int, Int>().apply { session.groups.forEachIndexed { i, g -> put(i, g.score) } } }
    var reason by rememberSaveable(session.taskId) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val elapsed = if (timerTaskId == task.id) timerSeconds else session.groups.sumOf { it.elapsedSeconds }
    SurfaceCard {
        Text("整卷限时复盘 · ${session.subject}", style = MaterialTheme.typography.titleMedium)
        Text("${session.source}（${session.year}）· 计划 ${session.totalMinutes} 分钟 · 已计时 ${elapsed / 60} 分钟", style = MaterialTheme.typography.bodySmall)
        session.groups.forEachIndexed { index, group ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${group.name} · ${group.allottedMinutes} 分钟 · 已记 ${group.elapsedSeconds / 60} 分钟", style = MaterialTheme.typography.bodySmall)
                    Text("满分 ${group.maximum} · ${if (group.selfScored) "自评" else "客观"}", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedTextField(
                    scores[index]?.toString() ?: "", { value ->
                        val parsed = value.toIntOrNull()
                        if (value.isBlank() || (parsed != null && parsed in 0..group.maximum)) scores[index] = parsed ?: 0
                    }, Modifier.width(80.dp), label = { Text("得分") }, singleLine = true
                )
                TextButton({
                    val previous = session.groups.take(index).sumOf { it.elapsedSeconds }
                    vm.updatePaperExamGroup(task.id, index, elapsedSeconds = (elapsed - previous).coerceAtLeast(0))
                }) { Text("记这组用时") }
            }
        }
        Row {
            TextButton({ vm.pauseTimer() }) { Text("暂停计时") }
            TextButton({
                scores.forEach { (index, value) -> vm.updatePaperExamGroup(task.id, index, score = value) }
            }) { Text("保存这组分") }
        }
        Field("失分原因/备注（可留空）", reason, { reason = it }, single = false)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Button({
            val missing = session.groups.indices.any { scores[it] == null }
            if (missing) { error = "每组都记一个分数后再结束"; return@Button }
            if (reason.isBlank() && session.groups.withIndex().any { (idx, g) -> (scores[idx] ?: 0) < g.maximum }) {
                error = "有题组未满分，写一句失分原因；只在本次记录里使用"
                return@Button
            }
            vm.saveAndFinishPaperExam(task.id, scores.toMap(), reason) { err -> if (err != null) error = err }
        }) { Text("结束整卷并保存") }
        Text("结束可继续拍错题；作答照片和错题沿用任务证据与同一错题本。", style = MaterialTheme.typography.labelSmall)
        Text("主观分始终标自评；整卷成绩只代表这一次，不推断考研分数。", style = MaterialTheme.typography.labelSmall)
    }
}
