package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.TimeCalibration
import cn.yanxu.study.engine.WeeklySuggestion
import cn.yanxu.study.engine.timeCalibration
import cn.yanxu.study.engine.weeklySuggestion

/** F02：有效耗时校准的可见依据，只用于估计，不自动改每日预算。 */
@Composable
fun TimeCalibrationCard(s: StudySnapshot) {
    val calibration = remember(s.sessions, s.tasks) { s.timeCalibration() }
    SurfaceCard {
        Text("有效耗时校准", style = MaterialTheme.typography.titleMedium)
        Text(calibration.note, style = MaterialTheme.typography.bodySmall)
        if (calibration.kinds.isNotEmpty()) {
            DetailDisclosure("按任务类型看样本与四分位范围") {
                calibration.kinds.forEach { kind ->
                    Text(
                        "${kind.kind}：${kind.samples} 个样本 · 中位数 ${kind.medianMinutes} 分钟 · 范围 ${kind.lowMinutes}–${kind.highMinutes} 分钟" +
                            if (kind.removedOutliers > 0) " · 排除 ${kind.removedOutliers} 个异常值（原始计时不改）" else ""
                        , style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        Text("只统计主动计时保存到本机的有效秒数；暂停、离开和未计时不算学习时长。一次吃力不会自动变成长期加码。", style = MaterialTheme.typography.labelSmall)
    }
}

/** C12：每周只提出一个可选调整，先看依据和影响，再决定是否应用。 */
@Composable
fun WeeklySuggestionCard(vm: StudyViewModel, s: StudySnapshot) {
    val suggestion = remember(s.tasks, s.sessions, s.attempts, s.versions, s.profile.dailyMinutes) { s.weeklySuggestion() }
    var confirm by remember { mutableStateOf(false) }
    var undoOpen by remember { mutableStateOf(false) }
    val hasUndo = s.versions.any { it.id == "weekly-minutes-undo" }
    SurfaceCard {
        Text("本周一个调整建议", style = MaterialTheme.typography.titleMedium)
        Text(suggestion.headline, style = MaterialTheme.typography.titleLarge)
        suggestion.basis.take(5).forEach { Text("· $it", style = MaterialTheme.typography.bodySmall) }
        if (suggestion.enoughData) {
            Text("可选动作：${suggestion.action}", style = MaterialTheme.typography.bodyMedium)
            Text(suggestion.preview, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (suggestion.suggestedDailyMinutes != s.profile.dailyMinutes) {
                    TextButton({ confirm = true }) { Text("预览影响并应用") }
                }
                if (hasUndo) TextButton({ undoOpen = true }) { Text("撤回上次调整") }
            }
        } else {
            Text("不编趋势、不编目标分差；等有足够记录再给建议。", style = MaterialTheme.typography.bodySmall)
        }
        Text("只改每日预算，不把减掉的量堆到次日，也不会改已完成记录。", style = MaterialTheme.typography.labelSmall)
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("应用这个每周调整？") },
            text = { Text(suggestion.preview + "\n\n依据：\n" + suggestion.basis.joinToString("\n") { "· $it" }) },
            confirmButton = {
                TextButton({
                    confirm = false
                    vm.act("已应用本周调整") { vm.repo.applyWeeklyMinutes(suggestion.suggestedDailyMinutes) }
                }) { Text("确认应用") }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("再看看") } }
        )
    }
    if (undoOpen) {
        AlertDialog(
            onDismissRequest = { undoOpen = false },
            title = { Text("撤回上次每周调整？") },
            text = { Text("只恢复每日预算并重排未来未开始任务；之后产生的真实学习记录保留。") },
            confirmButton = {
                TextButton({
                    undoOpen = false
                    vm.act("已撤回上周调整") { vm.repo.undoWeeklyMinutes() }
                }) { Text("撤回") }
            },
            dismissButton = { TextButton({ undoOpen = false }) { Text("取消") } }
        )
    }
}
