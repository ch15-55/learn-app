package cn.yanxu.study.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import java.time.LocalDate
import java.util.UUID

// ---------------------------------------------------------------------------
// C57 保存常用复习筛选
// ---------------------------------------------------------------------------

@Composable
fun SavedFiltersBar(
    vm: StudyViewModel,
    s: StudySnapshot,
    status: String,
    subject: String,
    errorType: String,
    // W05：保存与加载多维筛选条件。
    subjectIds: List<String> = emptyList(),
    errorTypes: List<String> = emptyList(),
    nodeIds: List<String> = emptyList(),
    personalDifficulty: List<Int> = emptyList(),
    onApply: (SavedReviewFilter) -> Unit
) {
    val filters = s.savedReviewFilters()
    var saveOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        filters.forEach { filter ->
            InputChip(
                selected = false,
                onClick = { onApply(filter.normalized()) },
                label = { Text(filter.name) }
            )
        }
        AssistChip(onClick = { saveOpen = true }, label = { Text("保存当前筛选") })
    }
    if (saveOpen) SaveFilterDialog(
        vm = vm, s = s, status = status, subject = subject, errorType = errorType,
        subjectIds = subjectIds, errorTypes = errorTypes, nodeIds = nodeIds,
        personalDifficulty = personalDifficulty,
        close = { saveOpen = false }
    )
}

@Composable
private fun SaveFilterDialog(
    vm: StudyViewModel,
    s: StudySnapshot,
    status: String,
    subject: String,
    errorType: String,
    close: () -> Unit,
    // W05：传入完整多维条件；空列表表示不限制该维度。
    subjectIds: List<String> = emptyList(),
    errorTypes: List<String> = emptyList(),
    nodeIds: List<String> = emptyList(),
    personalDifficulty: List<Int> = emptyList()
) {
    val auto = buildString {
        append(subjectNames[subject] ?: "全部科目")
        if (errorType != "all") append(" · $errorType")
        if (errorTypes.isNotEmpty()) append(" · 错因 ${errorTypes.size} 项")
        if (nodeIds.isNotEmpty()) append(" · 节点 ${nodeIds.size} 项")
        if (personalDifficulty.isNotEmpty()) append(" · 难度 ${personalDifficulty.sorted().joinToString(",")}")
        append(" · ").append(when (status) { "unresolved" -> "未解决"; "new" -> "今天新增"; "all" -> "全部"; else -> "到期" })
    }
    var name by rememberSaveable { mutableStateOf(auto) }
    var error by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        close,
        title = { Text("保存这组筛选") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("保存规则而不是复制题目。之后题目状态变化，结果会按新状态更新。", style = MaterialTheme.typography.bodySmall)
                Field("名称", name, { name = it })
                Text("规则：$auto", style = MaterialTheme.typography.labelSmall)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({
                if (name.isBlank()) { error = "请填写名称"; return@TextButton }
                saving = true; error = ""
                val row = SavedReviewFilter(
                    id = UUID.randomUUID().toString(),
                    name = name.trim(),
                    subject = subject,
                    status = status,
                    errorType = errorType,
                    subjectIds = subjectIds,
                    errorTypes = errorTypes,
                    nodeIds = nodeIds,
                    personalDifficulty = personalDifficulty
                ).normalized()
                vm.actResult({ vm.repo.putRecord("saved-review-filters", s.savedReviewFilters() + row) }) { err ->
                    saving = false
                    if (err == null) close() else error = err
                }
            }, enabled = !saving) { Text(if (saving) "保存中" else "保存") }
        },
        dismissButton = { TextButton(close) { Text("取消") } }
    )
}

// ---------------------------------------------------------------------------
// C19 / C49 易混错题对照
// ---------------------------------------------------------------------------

@Composable
fun WrongComparePicker(s: StudySnapshot, close: () -> Unit, onPick: (List<String>) -> Unit) {
    PagePortal("wrong/compare-select",close) {
    var chosen by rememberSaveable { mutableStateOf(listOf<String>()) }
    val rows = s.wrong.filter { it.nodeId.isNotBlank() }.sortedBy { it.dueDate }
    EntryForm(
        close,
        title = { Text("选 2–3 道易混错题") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("只做并排对照，不合并题目；答案默认隐藏。", style = MaterialTheme.typography.bodySmall)
                rows.forEach { w ->
                    Row(
                        Modifier.fillMaxWidth().toggleable(w.id in chosen, role = Role.Checkbox, onValueChange = { checked ->
                            if (checked && chosen.size < 3) chosen = chosen + w.id else if (!checked) chosen = chosen - w.id
                        }).padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(w.id in chosen, null)
                        Column(Modifier.weight(1f)) {
                            Text(s.nodes.find { it.id == w.nodeId }?.title ?: "知识点", style = MaterialTheme.typography.bodyMedium)
                            Text("${w.errorType} · ${w.dueDate}${if (w.resolved) " · 已重做" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (rows.isEmpty()) Text("还没有可对照的错题。")
                Text("已选 ${chosen.size} 道", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            TextButton({ onPick(chosen.toList()); close() }, enabled = chosen.size in 2..3) { Text("开始对照") }
        },
        dismissButton = { TextButton(close) { Text("取消") } }
    )
    }
}

@Composable
fun WrongCompareDialog(s: StudySnapshot, ids: List<String>, close: () -> Unit, openTask: (String) -> Unit) {
    PagePortal("wrong/compare/"+RouteIds.encode(ids.joinToString(",")),close) {
    val items = s.wrongCompare(ids)
    EntryForm(
        close,
        title = { Text("易混错题对照") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("每道题保留自己的题干、条件与来源；答案和分析要你主动展开。", style = MaterialTheme.typography.bodySmall)
                items.forEachIndexed { index, item ->
                    val reveal = rememberSaveable(item.wrong.id) { mutableStateOf(false) }
                    SurfaceCard {
                        Text("第 ${index + 1} 题 · ${s.nodes.find { it.id == item.wrong.nodeId }?.title ?: "知识点"}", style = MaterialTheme.typography.titleMedium)
                        Text("${item.taskDate} · ${item.taskTitle} · ${item.wrong.errorType}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("来源：${item.source}", style = MaterialTheme.typography.bodySmall)
                        if (item.question != null) {
                            Text(item.question.prompt, style = MaterialTheme.typography.bodyMedium)
                            item.question.options.forEachIndexed { i, option -> Text("${'A' + i}. $option", style = MaterialTheme.typography.bodySmall) }
                        } else {
                            Text("这道题没有结构化题面，只能回到原记录查看；不猜题、不合并。", style = MaterialTheme.typography.bodySmall)
                            Text("错因：${item.wrong.reason.take(160)}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (item.attempts.isNotEmpty()) {
                            Text("我的作答", style = MaterialTheme.typography.labelLarge)
                            item.attempts.forEach { attempt ->
                                val selected = attempt.selected.mapNotNull { attempt.options?.getOrNull(it) }.joinToString("、")
                                Text("${attempt.date}：${selected.ifBlank { "选项文字未保存（下标 ${attempt.selected.joinToString(",")}）" }}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        TextButton({ reveal.value = !reveal.value }) { Text(if (reveal.value) "收起答案与分析" else "展开答案与分析") }
                        if (reveal.value) {
                            if (item.question != null) {
                                Text("答案：${item.question.answers.map { item.question.options.getOrNull(it) ?: "?" }.joinToString("、")}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                Text(item.question.explanation, style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text("原记录里的解析：${item.wrong.solution.take(300)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        TextButton({ openTask(item.wrong.taskId) }) { Text("打开这道题的原记录") }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("关闭") } }
    )
    }
}

/** C49：单题的原题、我的作答、订正对照；订正默认收起。 */
@Composable
fun WrongDetailDialog(vm: StudyViewModel, s: StudySnapshot, wrong: WrongQuestion, close: () -> Unit, openTask: (String) -> Unit) {
    PagePortal("wrong/detail/"+RouteIds.encode(wrong.id),close) {
    val snap = parseWrongSnapshot(wrong.solution)
    var reveal by rememberSaveable(wrong.id) { mutableStateOf(false) }
    var showQuestionCard by remember { mutableStateOf(false) }
    val material = s.materialForWrong(wrong)
    EntryForm(
        close,
        title = { Text("原题 / 我的作答 / 订正") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${s.nodes.find { it.id == wrong.nodeId }?.title ?: "知识点"} · ${wrong.errorType}", style = MaterialTheme.typography.titleMedium)
                Text("来源：${material.book.ifBlank { "书名未记录" }} ${material.section} ${material.locator}".trim(), style = MaterialTheme.typography.bodySmall)
                if (snap != null) {
                    Text("原题", style = MaterialTheme.typography.labelLarge)
                    Text(snap.question.prompt, style = MaterialTheme.typography.bodyMedium)
                    snap.question.options.forEachIndexed { i, option -> Text("${'A' + i}. $option", style = MaterialTheme.typography.bodySmall) }
                    Text("我的作答", style = MaterialTheme.typography.labelLarge)
                    if (snap.allAttempts.isEmpty()) Text("没有保存当时的选项；不补造。", style = MaterialTheme.typography.bodySmall)
                    snap.allAttempts.forEach { attempt ->
                        val selected = attempt.selected.mapNotNull { attempt.options?.getOrNull(it) }.joinToString("、")
                        Text("${attempt.date}：${selected.ifBlank { "下标 ${attempt.selected.joinToString(",")}（选项文字未保存）" }}", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("原题", style = MaterialTheme.typography.labelLarge)
                    Text("这条错题没有结构化题面，只能回到原记录；不猜题。", style = MaterialTheme.typography.bodySmall)
                    Text("我的疑点：${wrong.reason}", style = MaterialTheme.typography.bodyMedium)
                }
                TextButton({ reveal = !reveal }) { Text(if (reveal) "收起订正与答案" else "展开订正与答案") }
                if (reveal) {
                    if (snap != null) {
                        Text("答案：${snap.question.answers.map { snap.question.options.getOrNull(it) ?: "?" }.joinToString("、")}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        Text(snap.question.explanation, style = MaterialTheme.typography.bodySmall)
                        // 2026-11-02（A08 复核）：用户自己写的订正独立保存，快照题也要显示它。
                        val userAnswer = s.wrongMeta(wrong.id)?.userAnswer.orEmpty()
                        if (userAnswer.isNotBlank()) Text("我的订正：$userAnswer", style = MaterialTheme.typography.bodySmall)
                    } else Text("订正：${s.wrongCorrectionText(wrong)}", style = MaterialTheme.typography.bodySmall)
                }
                TextButton({ showQuestionCard = true }) { Text("整理成提问卡片") }
                TextButton({ openTask(wrong.taskId) }) { Text("打开原记录") }
            }
        },
        confirmButton = { TextButton(close) { Text("关闭") } },
        dismissButton = { TextButton(close) { Text("先不展开") } }
    )
    if (showQuestionCard) QuestionCardDialog(vm, s, wrong) { showQuestionCard = false }
    }
}

// ---------------------------------------------------------------------------
// C20 回到基础材料
// ---------------------------------------------------------------------------

@Composable
fun MaterialLinkDialog(s: StudySnapshot, wrong: WrongQuestion, close: () -> Unit, openTask: (String) -> Unit) {
    PagePortal("wrong/material/"+RouteIds.encode(wrong.id),close) {
    val link = s.materialForWrong(wrong)
    EntryForm(
        close,
        title = { Text("回到这道错题的基础材料") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(link.nodeTitle, style = MaterialTheme.typography.titleMedium)
                if (link.book.isNotBlank()) Text("书：${link.book}", style = MaterialTheme.typography.bodyMedium)
                if (link.section.isNotBlank()) Text("章节 / 小节：${link.section}", style = MaterialTheme.typography.bodyMedium)
                if (link.locator.isNotBlank()) Text("记录的位置：${link.locator}", style = MaterialTheme.typography.bodyMedium)
                Text(link.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("只定位、不新增任务；这次错题不会自动改整周安排。", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton({ openTask(link.taskId); close() }) { Text("打开原记录") } },
        dismissButton = { TextButton(close) { Text("关闭") } }
    )
    }
}

// ---------------------------------------------------------------------------
// C45 掌握度依据卡
// ---------------------------------------------------------------------------

@Composable
fun MasteryEvidenceDialog(s: StudySnapshot, node: SyllabusNode, close: () -> Unit, openTask: (String) -> Unit) {
    PagePortal("node/evidence/"+RouteIds.encode(node.id),close) {
    val mastery = s.mastery.find { it.nodeId == node.id }
    val evidence = s.objectiveEvidence(node.id)
    EntryForm(
        close,
        title = { Text("掌握度依据 · ${node.title}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("当前显示状态：${Planner.stateLabel(s, mastery)}", style = MaterialTheme.typography.titleMedium)
                Text("依据：${mastery?.basis ?: "尚无练习记录"}", style = MaterialTheme.typography.bodySmall)
                Text("最近记录：${mastery?.lastDate?.ifBlank { "尚无" } ?: "尚无"} · 这不是预测分数。", style = MaterialTheme.typography.bodySmall)
                if (evidence.isEmpty()) {
                    Text("还没有实际作答证据；不编造解释，也不改原题身份。", style = MaterialTheme.typography.bodyMedium)
                } else {
                    evidence.take(12).forEach { e ->
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("${e.date} · ${e.mode} · ${e.accuracy}% · ${e.independenceText}", style = MaterialTheme.typography.bodySmall)
                                Text(e.taskTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton({ openTask(e.taskId) }) { Text("查看原记录") }
                            }
                        }
                    }
                    Text("自评、提示、蒙对和客观作答分开显示；单题成绩不等于整个知识点掌握。", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = { TextButton(close) { Text("关闭") } }
    )
    }
}
