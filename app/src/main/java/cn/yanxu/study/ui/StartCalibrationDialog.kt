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
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.OwnedBooks
import cn.yanxu.study.engine.startCalibration
import cn.yanxu.study.engine.startLevels

/** C11：按材料定位校准已学起点。自报起点只移动后续排程，不写掌握。 */
@Composable
fun StartCalibrationDialog(vm: StudyViewModel, s: StudySnapshot, node: SyllabusNode, onClose: () -> Unit) {
    val existing = s.startCalibration(node.id)
    val total = OwnedBooks.sectionCount(node.id).coerceAtLeast(1)
    val progress = s.progress(node.id)
    var section by rememberSaveable(node.id) { mutableIntStateOf((existing?.sectionIndex ?: 0).coerceIn(0, total - 1)) }
    var level by rememberSaveable(node.id) { mutableIntStateOf(existing?.level ?: 1) }
    var note by rememberSaveable(node.id) { mutableStateOf(existing?.note ?: "") }
    var confirmed by rememberSaveable(node.id) { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val mastery = s.mastery.find { it.nodeId == node.id }
    val attempts = s.attempts.count { it.nodeId == node.id }
    val objective = buildString {
        append("掌握记录：${if (mastery == null || mastery.state == 0) "暂无客观掌握" else "状态 ${mastery.state}（${mastery.basis}）"}")
        append("；本知识点练习记录 $attempts 次")
    }
    val locator = listOf(progress.book, progress.edition, progress.locator).filter { it.isNotBlank() }.joinToString(" · ")
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("校准已学起点") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("先按实际材料定位，再自报从哪一节开始。自报不等于客观掌握：不会写掌握记录，也不会把前面标成已完成。", style = MaterialTheme.typography.bodySmall)
                Text("客观证据：$objective", style = MaterialTheme.typography.bodySmall)
                Text(if (locator.isBlank()) "材料定位：待核实（还没有书记录）" else "材料定位：$locator", style = MaterialTheme.typography.bodySmall)
                Text("起点小节：第 ${section + 1} / $total 节 · ${OwnedBooks.location(node.id, section + 1)}", style = MaterialTheme.typography.labelLarge)
                Slider(section.toFloat(), { section = it.toInt(); confirmed = false }, valueRange = 0f..(total - 1).toFloat(), steps = (total - 2).coerceAtLeast(0))
                Text("自报级别", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    startLevels.forEachIndexed { i, label -> FilterChip(level == i, { level = i; confirmed = false }, label = { Text(label) }) }
                }
                Field("备注（可留空，如“已看过前两节并做过例题”）", note, { note = it }, single = false)
                if (level >= 2) {
                    Row {
                        Checkbox(confirmed, { confirmed = it })
                        Text("我确认这是自报起点，不是客观掌握", Modifier.padding(top = 12.dp))
                    }
                    Text("保存后会从第 ${section + 1} 节开始排新学；更早的小节不再重复排，但不会被标成完成，也不写掌握。", style = MaterialTheme.typography.labelSmall)
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                if (level >= 2 && !confirmed) { error = "请先确认这是自报起点"; return@TextButton }
                vm.act("已按自报起点重排；未写掌握") {
                    vm.repo.saveStartCalibration(node.id, section, level, locator, objective, note)
                }
                onClose()
            }) { Text("保存起点") }
        },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
}
