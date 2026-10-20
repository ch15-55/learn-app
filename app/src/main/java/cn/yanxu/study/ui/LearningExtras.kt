package cn.yanxu.study.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

// ---------------------------------------------------------------------------
// F03 + C07 今日完成线与收工反馈
// ---------------------------------------------------------------------------

@Composable
fun DailyLineCard(s: StudySnapshot, date: String, masked: Boolean = false, onDone: () -> Unit) {
    val line = s.dailyLine(date)
    SurfaceCard {
        Text(
            if (line.emptyDay) "今天没有排任务" else if (line.reached) "今天到这里就够了" else "今天做到这里就够了",
            style = MaterialTheme.typography.titleMedium
        )
        if (masked) {
            Text("隐私遮挡已开启：完成数、计划/实际分钟、待办标题和进度条已隐藏。", style = MaterialTheme.typography.bodyMedium)
            Text("学习入口仍可使用；可在「我的 → 显示与提醒」关闭遮挡。", style = MaterialTheme.typography.labelSmall)
        } else {
        Text(line.lineText, style = MaterialTheme.typography.bodyMedium)
        if (!line.emptyDay) {
            LinearProgressIndicator(
                progress = { line.completed.toFloat() / line.total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                drawStopIndicator = {}
            )
            Text(
                "已完成 ${line.completed} / ${line.total} 项 · 计划 ${line.plannedMinutes} 分钟 · 实际 ${line.actualMinutes} 分钟",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            line.pendingTasks.take(2).forEach { task ->
                Text("还差：${task.title}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            if (line.pendingTasks.size > 2) Text("另有 ${line.pendingTasks.size - 2} 项未完成", style = MaterialTheme.typography.bodySmall)
            if (line.extraMinutes > 0) Text(
                "额外学习 ${line.extraMinutes} 分钟已单独记录，不加进完成线，也不会自动抬高明天标准。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (line.reached) {
            FilledTonalButton(onDone, Modifier.fillMaxWidth()) { Text("看看今天的收工反馈") }
        } else if (line.emptyDay) {
            Text("空任务日不按“全部完成”处理，也不会因此追加任务。", style = MaterialTheme.typography.bodySmall)
        }
        }
    }
}

@Composable
fun DayDoneDialog(vm: StudyViewModel, s: StudySnapshot, date: String, close: () -> Unit) {
    val summary = s.dayDoneSummary(date)
    val voice = runCatching { Voice.valueOf(s.motivationPreferences().finish) }.getOrDefault(Voice.ENCOURAGEMENT)
    var line by remember(voice) { mutableStateOf<MotivationLine?>(null) }
    var changing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(voice) {
        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.repo.motivation.current(voice) } }
            .onSuccess { line = it }
            .onFailure { vm.message.value = "收尾文案暂时无法读取，其他记录不受影响" }
    }
    AlertDialog(
        close,
        title = { Text("今天可以到这里") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // R20：使用“收尾”偏好对应的文案库，点击换句并持久去重，不再在两句固定文字间循环。
                SurfaceCard {
                    Text(if (voice == Voice.ROAST) "收尾 · 狠话" else "收尾 · 鼓励", style = MaterialTheme.typography.labelMedium)
                    line?.let { shown ->
                        Text(shown.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            if (shown.remaining > 0) "点一下换一句 · 还有 ${shown.remaining} 句没看过" else "这组文案已全部看过，已停止切换，避免重复。",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } ?: Text("正在读取文案…", style = MaterialTheme.typography.bodySmall)
                    if (line?.remaining != 0) TextButton({
                        if (changing) return@TextButton
                        changing = true
                        scope.launch {
                            try {
                                line = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.repo.motivation.next(voice) } ?: line
                            } catch (e: Exception) {
                                e.rethrowIfCancelled()
                                vm.message.value = "文案记录保存失败，请检查设备存储空间后重试"
                            } finally { changing = false }
                        }
                    }) { Text("换一句${voice.label}") }
                }
                Text("实际做过：${summary.line.completed} 项任务，有效学习 ${summary.actualMinutes} 分钟，保存练习 ${summary.practiceCount} 次。", style = MaterialTheme.typography.bodyMedium)
                summary.line.completedTasks.take(6).forEach { Text("· ${it.title}", style = MaterialTheme.typography.bodySmall) }
                if (summary.line.completedTasks.size > 6) Text("还有 ${summary.line.completedTasks.size - 6} 项已完成记录", style = MaterialTheme.typography.bodySmall)
                Text(summary.nextText, style = MaterialTheme.typography.bodyMedium)
                if (summary.line.extraMinutes > 0) Text("额外学习 ${summary.line.extraMinutes} 分钟只作记录，不算成更多待办。", style = MaterialTheme.typography.bodySmall)
                Text("今天没有追加任务，也不会把空任务日误称全部完成。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton({ close() }) { Text("今天到这里") } },
        dismissButton = { TextButton({ close() }) { Text("关闭") } }
    )
}

// ---------------------------------------------------------------------------
// C58 今日用书
// ---------------------------------------------------------------------------

@Composable
fun TodayBooksCard(s: StudySnapshot, date: String, openTask: (String) -> Unit) {
    val books = s.todayBooks(date)
    if (books.isEmpty()) return
    SurfaceCard {
        Text("今日用书 · ${books.size} 本", style = MaterialTheme.typography.titleMedium)
        Text("只列今天实际排上任务需要的书册和章节；勾选这里不会算学习完成。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        books.take(4).forEach { entry ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.book, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                if (entry.locations.isNotEmpty()) Text(entry.locations.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                entry.taskIds.firstOrNull()?.let { id -> TextButton({ openTask(id) }) { Text("打开对应任务") } }
            }
        }
        if (books.size > 4) Text("还有 ${books.size - 4} 本；到「学习工具 · 今日用书」看完整清单。", style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------------------
// C47 首页快捷区
// ---------------------------------------------------------------------------

private data class ShortcutOption(val id: String, val label: String)

private val shortcutOptions = listOf(
    ShortcutOption("quick15", "只有15分钟"),
    ShortcutOption("search", "搜索记录"),
    ShortcutOption("cards", "概念卡"),
    ShortcutOption("books", "书架"),
    ShortcutOption("milestones", "里程碑"),
    ShortcutOption("todaybooks", "今日用书"),
    ShortcutOption("tools", "学习工具"),
    ShortcutOption("review", "错题复习")
)

@Composable
fun HomeShortcutBar(
    vm: StudyViewModel,
    s: StudySnapshot,
    onOpenHub: (Int) -> Unit,
    onOpenReview: () -> Unit,
    openTask: (String) -> Unit
) {
    val config = s.homeShortcuts()
    var quick by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("快捷", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ editing = true }) { Text("调整") }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            config.ids.forEach { id ->
                val option = shortcutOptions.find { it.id == id } ?: return@forEach
                AssistChip(
                    onClick = {
                        when (id) {
                            "quick15" -> quick = true
                            "search" -> onOpenHub(0)
                            "cards" -> onOpenHub(1)
                            "books" -> onOpenHub(2)
                            "milestones" -> onOpenHub(3)
                            "todaybooks" -> onOpenHub(4)
                            "tools" -> onOpenHub(5)
                            "review" -> onOpenReview()
                        }
                    },
                    label = { Text(option.label) }
                )
            }
        }
    }
    if (quick) Quick15Dialog(s, { quick = false }, openTask)
    if (editing) HomeShortcutEditor(vm, s) { editing = false }
}

@Composable
private fun HomeShortcutEditor(vm: StudyViewModel, s: StudySnapshot, close: () -> Unit) {
    val current = s.homeShortcuts().ids
    val selected = remember { mutableStateListOf<String>().apply { addAll(current) } }
    var error by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        close,
        title = { Text("挑两三个常用入口") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("默认已有三个，可直接用。只放你常用的动作，不复制任务，也不绕过计时和校验。", style = MaterialTheme.typography.bodySmall)
                shortcutOptions.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().toggleable(option.id in selected, role = Role.Checkbox, onValueChange = { checked ->
                            if (checked && selected.size < 3) selected.add(option.id)
                            else if (!checked) selected.remove(option.id)
                        }).padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(option.id in selected, null)
                        Text(option.label, Modifier.weight(1f))
                    }
                }
                Text("已选 ${selected.size} 个（2–3 个）", style = MaterialTheme.typography.labelSmall)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({
                if (selected.size !in 2..3) { error = "请保留 2–3 个快捷入口"; return@TextButton }
                saving = true; error = ""
                vm.actResult({ vm.repo.putRecord("home-shortcuts", HomeShortcutConfig(selected.toList())) }) { err ->
                    saving = false
                    if (err == null) close() else error = err
                }
            }, enabled = !saving) { Text(if (saving) "保存中" else "保存") }
        },
        dismissButton = { TextButton(close) { Text("取消") } }
    )
}

// ---------------------------------------------------------------------------
// C01 我只有15分钟
// ---------------------------------------------------------------------------

@Composable
fun Quick15Dialog(s: StudySnapshot, close: () -> Unit, openTask: (String) -> Unit) {
    val step = remember(s.tasks, s.sessions) { s.quick15(LocalDateTime.now()) }
    AlertDialog(
        close,
        title = { Text("我只有15分钟") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step.task == null) {
                    Text("现在没有合适的一小步。", style = MaterialTheme.typography.titleMedium)
                    Text(step.reason, style = MaterialTheme.typography.bodyMedium)
                    Text("没有临时生成新任务，也没有把内容塞进上课或不足的空档。", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(step.task.title, style = MaterialTheme.typography.titleMedium)
                    Text(step.stepText, style = MaterialTheme.typography.bodyMedium)
                    Text("约 ${step.minutes} 分钟。${step.reason}", style = MaterialTheme.typography.bodySmall)
                    Text("打开后不会自动计时；需要时由你按“开始专注”。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            if (step.task != null) TextButton({ openTask(step.task.id); close() }) { Text("打开这一小步") }
            else TextButton(close) { Text("知道了") }
        },
        dismissButton = { if (step.task != null) TextButton(close) { Text("先不开始") } }
    )
}

// ---------------------------------------------------------------------------
// C05 个人易错提醒
// ---------------------------------------------------------------------------

@Composable
fun MistakeReminderCard(s: StudySnapshot, task: LearningTask, openTask: (String) -> Unit) {
    if (task.finished() || task.status == "已延期") return
    val wrong = s.mistakeReminder(task) ?: return
    var hidden by rememberSaveable(task.id, wrong.id) { mutableStateOf(false) }
    if (hidden) return
    SurfaceCard {
        Text("开始前看一眼 · 同类题的一个旧错因", style = MaterialTheme.typography.titleMedium)
        Text("${s.nodes.find { it.id == wrong.nodeId }?.title ?: "这个知识点"} · ${wrong.errorType}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Text(wrong.reason.take(180), style = MaterialTheme.typography.bodyMedium)
        Text("只提醒这一条；答案和解析不在这里展开，避免提前泄露当前小测。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ openTask(wrong.taskId) }) { Text("查看原记录") }
            TextButton({ hidden = true }) { Text("先开始") }
        }
    }
}

// ---------------------------------------------------------------------------
// C03 卡住了
// ---------------------------------------------------------------------------

@Composable
fun StuckDialog(
    vm: StudyViewModel,
    s: StudySnapshot,
    task: LearningTask,
    close: () -> Unit,
    // 必传回调：W01 要求"按钮存在即能进入真实入口"，用可空类型避免默认空函数掩盖漏接。
    // 调用方若没有真实入口就传 null，本对话框就不会显示对应按钮。
    onOpenFormula: (() -> Unit)? = null,
    onOpenBookmark: (() -> Unit)? = null,
    onOpenVocab: (() -> Unit)? = null,
    onOpenHub: (() -> Unit)? = null
) {
    val kinds = listOf("概念不清", "题不会", "材料找不到", "精力不足")
    var kind by rememberSaveable(task.id) { mutableStateOf<String?>(null) }
    val prefs = s.motivationPreferences()
    val voice = runCatching { Voice.valueOf(prefs.stuck) }.getOrDefault(Voice.ENCOURAGEMENT)
    val step = kind?.let { s.stuckStep(task, it) }
    var saving by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    val node = s.nodes.find { it.id == task.nodeId }
    val fields = StudyMaterials.fields(task.customSource)
    val book = fields["书籍"].orEmpty().ifBlank { OwnedBooks.book(task.nodeId) }
    val section = fields["章节"].orEmpty().ifBlank { OwnedBooks.location(task.nodeId, s.progress(task.nodeId).sectionIndex + 1).orEmpty() }
    val hasLocal = node?.subjectId == "cs" && runCatching {
        node.id.substringAfterLast('-').toIntOrNull() in 118..128
    }.getOrDefault(false) &&
        vm.repo.localStudyLibrary.forNode(node.id).isNotEmpty()
    val isEnglish = node?.subjectId == "english"
    AlertDialog(
        close,
        title = { Text("卡住了？先分清是哪一种") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (kind == null) {
                    Text("选一个最接近的，不用写长段说明。", style = MaterialTheme.typography.bodySmall)
                    kinds.forEach { k -> OutlinedButton({ kind = k }, Modifier.fillMaxWidth()) { Text(k) } }
                } else if (step != null) {
                    Text(step.title, style = MaterialTheme.typography.titleMedium)
                    Text(step.detail, style = MaterialTheme.typography.bodyMedium)
                    // 材料找不到时直接给资料/公式/词汇/书签入口；从对话框内可达，不需关闭再去找。
                    if (kind == "材料找不到") {
                        Text("直达材料入口：", style = MaterialTheme.typography.labelLarge)
                        // W01：没有回调就不显示对应按钮，避免点了无事发生。
                        if (hasLocal) {
                            Text("• 本任务已挂载本地资料；点下面按钮回到材料区。", style = MaterialTheme.typography.bodySmall)
                            if (onOpenBookmark != null) {
                                OutlinedButton({ close(); onOpenBookmark() }, Modifier.fillMaxWidth()) { Text("查看本地资料与书签") }
                            }
                        } else if (book.isNotBlank() || section.isNotBlank()) {
                            Text("纸书任务：请按下方提示翻到《${book.ifBlank { "对应书名" }}》${section.ifBlank { "对应章节" }}。", style = MaterialTheme.typography.bodySmall)
                            if (onOpenBookmark != null) {
                                OutlinedButton({ close(); onOpenBookmark() }, Modifier.fillMaxWidth()) { Text("打开书签与下次位置") }
                            }
                        } else {
                            // W01 设备实测发现：任务还没记录书名/章节时，这里原本一个入口都不给。
                            // 但任务页的书签区正是用来补全书名/章节和接着读的位置的，必须给入口。
                            Text("这条任务还没有记录书名/章节。下面可直接到书签区补全，再继续学。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (onOpenBookmark != null) {
                                OutlinedButton({ close(); onOpenBookmark() }, Modifier.fillMaxWidth()) { Text("去书签区补全书名与位置") }
                            }
                        }
                        if (onOpenFormula != null) {
                            OutlinedButton({ close(); onOpenFormula() }, Modifier.fillMaxWidth()) { Text("打开公式速查（辅助）") }
                        } else {
                            Text("公式速查暂不可用；可以返回任务页底部的「公式速查（辅助）」入口。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isEnglish && onOpenVocab != null) {
                            OutlinedButton({ close(); onOpenVocab() }, Modifier.fillMaxWidth()) { Text("查看英语生词") }
                        }
                        if (onOpenHub != null) {
                            OutlinedButton({ close(); onOpenHub() }, Modifier.fillMaxWidth()) { Text("去学习工具盒") }
                        }
                    }
                    if (s.stuckHelp(task.id) == null) {
                        Text("这次用了提示，会留在本机；完成时请按实际选择独立程度。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    MotivationPanel(vm, voice)
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    TextButton({ kind = null }) { Text("换一个类别") }
                }
            }
        },
        confirmButton = {
            if (step != null) TextButton({
                saving = true
                vm.actResult({ vm.repo.putRecord("stuck-help:${task.id}", StuckHelp(kind!!)) }) { err ->
                    saving = false
                    if (err == null) { error = ""; close() } else error = err
                }
            }, enabled = !saving) { Text(if (saving) "保存中" else "按这个下一步做") }
            else TextButton(close) { Text("先不选") }
        },
        dismissButton = { TextButton(close) { Text("关闭") } }
    )
}

// ---------------------------------------------------------------------------
// F06 难度反馈
// ---------------------------------------------------------------------------

@Composable
fun DifficultyFeedbackPanel(vm: StudyViewModel, s: StudySnapshot, task: LearningTask) {
    val saved = s.difficultyFeedback(task.id)
    val effective = (s.sessions.filter { it.taskId == task.id }.sumOf { it.seconds } / 60).toInt()
    val latest = s.attempts.filter { it.taskId == task.id }.maxByOrNull { it.date }
    var level by remember(task.id, saved?.level) { mutableStateOf(saved?.level) }
    var saving by remember { mutableStateOf(false) }
    var error by rememberSaveable(task.id) { mutableStateOf("") }
    SurfaceCard {
        Text("这次做起来怎样？", style = MaterialTheme.typography.titleMedium)
        Text("轻点一个感受，立即保存；重开任务仍能看到。", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("轻松", "刚好", "吃力").forEach { option ->
                FilterChip(
                    selected = level == option,
                    onClick = {
                        if (saving) return@FilterChip
                        saving = true; error = ""; level = option
                        vm.actResult({
                            vm.repo.putRecord("difficulty:${task.id}", DifficultyFeedback(
                                taskId = task.id,
                                date = LocalDate.now().toString(),
                                level = option,
                                effectiveMinutes = effective,
                                accuracy = latest?.accuracy
                            ))
                        }) { err ->
                            saving = false
                            if (err != null) { error = err; level = saved?.level }
                        }
                    },
                    label = { Text(option) }
                )
            }
        }
        if (saved != null) {
            Text("已记录：${saved.level} · 有效 ${saved.effectiveMinutes} 分钟${saved.accuracy?.let { " · 最近正确率 $it%" } ?: ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(difficultyAdvice(saved.level, saved.effectiveMinutes, task.minutes, saved.accuracy), style = MaterialTheme.typography.bodySmall)
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------------------
// C13 纸书练习快速记结果
// ---------------------------------------------------------------------------

@Composable
fun PaperResultsPanel(vm: StudyViewModel, s: StudySnapshot, task: LearningTask) {
    val batches = s.paperBatches(task.id)
    var open by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PaperResultBatch?>(null) }
    SurfaceCard {
        Text("纸书练习 · 快速记结果", style = MaterialTheme.typography.titleMedium)
        Text("继承当前书籍和小节，只记题号与结果；全部是自评，不冒充自动判分，也不推进小节完成游标。", style = MaterialTheme.typography.bodySmall)
        if (batches.isNotEmpty()) {
            batches.take(3).forEach { batch ->
                Text("${batch.date} · ${batch.entries.size} 题 · ${batch.book.ifBlank { "当前材料" }}", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ editing = batch; open = true }) { Text("修改") }
                    TextButton({
                        vm.actResult({ vm.repo.putRecord("paper-results:${task.id}", batches.filterNot { it.id == batch.id }) }) { err ->
                            if (err == null) vm.message.value = "这次纸书记录已撤回" else vm.message.value = err
                        }
                    }) { Text("撤回") }
                }
            }
        }
        OutlinedButton({ editing = null; open = true }) { Text("记一组纸书结果") }
    }
    if (open) PaperResultsDialog(vm, s, task, editing) { open = false; editing = null }
}

@Composable
private fun PaperResultsDialog(vm: StudyViewModel, s: StudySnapshot, task: LearningTask, editing: PaperResultBatch?, close: () -> Unit) {
    val progress = s.progress(task.nodeId)
    val fields = StudyMaterials.fields(task.customSource)
    val book = fields["书籍"].orEmpty().ifBlank { progress.book }.ifBlank { OwnedBooks.book(task.nodeId) }
    val section = fields["章节"].orEmpty().ifBlank { OwnedBooks.location(task.nodeId, progress.sectionIndex + 1).orEmpty() }
    val minNumber = editing?.entries?.minOfOrNull { it.number } ?: 1
    val maxNumber = editing?.entries?.maxOfOrNull { it.number } ?: 10
    var start by rememberSaveable(editing?.id) { mutableStateOf(minNumber.toString()) }
    var end by rememberSaveable(editing?.id) { mutableStateOf(maxNumber.toString()) }
    var wrongText by rememberSaveable(editing?.id) { mutableStateOf(editing?.entries?.filter { it.outcome == "错" }?.joinToString(",") { it.number.toString() } ?: "") }
    var guessText by rememberSaveable(editing?.id) { mutableStateOf(editing?.entries?.filter { it.outcome == "蒙对" }?.joinToString(",") { it.number.toString() } ?: "") }
    var unsureText by rememberSaveable(editing?.id) { mutableStateOf(editing?.entries?.filter { it.outcome == "不会" }?.joinToString(",") { it.number.toString() } ?: "") }
    var restCorrect by rememberSaveable(editing?.id) { mutableStateOf(editing?.entries?.any { it.outcome == "对" } == true) }
    var error by rememberSaveable(editing?.id) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        close,
        title = { Text(if (editing == null) "记一组纸书结果" else "修改纸书记录") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("材料：${book.ifBlank { "未记录书名" }}${section.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                Text("只填错、蒙对、不会的题号；其余题号要由你明确确认才记为做对。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("从第几题", start, { start = it }, Modifier.weight(1f), numeric = true)
                    Field("做到第几题", end, { end = it }, Modifier.weight(1f), numeric = true)
                }
                Field("做错的题号（逗号分隔）", wrongText, { wrongText = it })
                Field("蒙对的题号", guessText, { guessText = it })
                Field("不会 / 空着的题号", unsureText, { unsureText = it })
                fun parseNumbers(raw:String):List<Int> = raw.split(',', '，', '、', ' ').mapNotNull{it.trim().toIntOrNull()}.distinct().sorted()
                fun editList(raw:String, number:Int, add:Boolean):String {
                    val set=parseNumbers(raw).filter{it!=number}.toMutableSet()
                    if(add)set.add(number)
                    return set.sorted().joinToString(",")
                }
                val wrongSet=parseNumbers(wrongText).toSet()
                val guessSet=parseNumbers(guessText).toSet()
                val unsureSet=parseNumbers(unsureText).toSet()
                fun cycle(number:Int){
                    val current=when(number){in wrongSet->"错";in guessSet->"蒙对";in unsureSet->"不会";else->null}
                    val next=when(current){null->"错";"错"->"蒙对";"蒙对"->"不会";else->null}
                    wrongText=editList(wrongText,number,next=="错")
                    guessText=editList(guessText,number,next=="蒙对")
                    unsureText=editList(unsureText,number,next=="不会")
                }
                val firstTyped=start.toIntOrNull();val lastTyped=end.toIntOrNull()
                if(firstTyped!=null && lastTyped!=null && firstTyped>=1 && lastTyped>=firstTyped && lastTyped-firstTyped<=200){
                    Text("点题号切换：错 → 蒙对 → 不会 → 清除",style=MaterialTheme.typography.labelSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        (firstTyped..lastTyped).forEach{number->
                            val mark=when(number){in wrongSet->"错";in guessSet->"蒙对";in unsureSet->"不会";else->""}
                            FilterChip(mark.isNotBlank(),{cycle(number)},label={Text(if(mark.isBlank())"$number" else "$number $mark")})
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().toggleable(restCorrect, role = Role.Checkbox, onValueChange = { restCorrect = it }), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(restCorrect, null)
                    Text("其余题号按做对记录（自评）")
                }
                Text("保存后会标为自评；不改小测成绩、掌握度，也不把这一节标完成。", style = MaterialTheme.typography.labelSmall)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({
                val first = start.toIntOrNull()
                val last = end.toIntOrNull()
                if (first == null || last == null || first < 1 || last < first || last - first > 200) {
                    error = "题号范围请填写有效整数，且不超过200题"; return@TextButton
                }
                fun parse(raw: String): List<Int> = raw.split(',', '，', '、', ' ').mapNotNull { it.trim().toIntOrNull() }.distinct()
                val wrong = parse(wrongText)
                val guess = parse(guessText)
                val unsure = parse(unsureText)
                val all = wrong + guess + unsure
                if (all.any { it !in first..last }) { error = "有些题号不在 $first–$last 范围内"; return@TextButton }
                if ((wrong.size + guess.size + unsure.size) != all.distinct().size) { error = "同一个题号只能记一种结果"; return@TextButton }
                val entries = buildList {
                    wrong.sorted().forEach { add(PaperResultEntry(it, "错")) }
                    guess.sorted().forEach { add(PaperResultEntry(it, "蒙对")) }
                    unsure.sorted().forEach { add(PaperResultEntry(it, "不会")) }
                    if (restCorrect) {
                        (first..last).filter { it !in all }.forEach { add(PaperResultEntry(it, "对")) }
                    }
                }
                if (entries.isEmpty()) { error = "至少记录一个题号，或勾选“其余按做对”"; return@TextButton }
                saving = true; error = ""
                val batch = PaperResultBatch(
                    id = editing?.id ?: UUID.randomUUID().toString(),
                    taskId = task.id,
                    nodeId = task.nodeId,
                    date = LocalDate.now().toString(),
                    book = book,
                    section = section,
                    entries = entries,
                    createdAt = editing?.createdAt ?: System.currentTimeMillis()
                )
                val updated = (s.paperBatches(task.id).filterNot { it.id == batch.id } + batch).sortedByDescending { it.createdAt }
                vm.actResult({ vm.repo.putRecord("paper-results:${task.id}", updated) }) { err ->
                    saving = false
                    if (err == null) close() else error = err
                }
            }, enabled = !saving) { Text(if (saving) "保存中" else "保存这组结果") }
        },
        dismissButton = { TextButton(close) { Text("取消") } }
    )
}

// ---------------------------------------------------------------------------
// C59 可延后休息提醒
// ---------------------------------------------------------------------------

@Composable
fun BreakReminderBar(vm: StudyViewModel, s: StudySnapshot, task: LearningTask, seconds: Long, timing: Boolean) {
    val settings = s.breakSettings()
    if (!settings.enabled || !timing) return
    val snooze = s.breakSnooze(task.id)
    val dueAt = settings.intervalMinutes * 60L
    if (seconds < dueAt) return
    if (snooze != null && seconds < snooze.remindAtSeconds) return
    var saving by remember { mutableStateOf(false) }
    SurfaceCard {
        Text("已经专注 ${seconds / 60} 分钟", style = MaterialTheme.typography.titleMedium)
        Text("可以休息一下，也可以做完这一步再提醒。提醒本身不会暂停计时、扣时或解除管控。", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ vm.pauseTimer() }) { Text("休息一下") }
            TextButton({
                saving = true
                vm.actResult({ vm.repo.putRecord("break-snooze:${task.id}", BreakSnooze(task.id, seconds + 600)) }) { err ->
                    saving = false
                    if (err != null) vm.message.value = err
                }
            }, enabled = !saving) { Text(if (saving) "保存中" else "做完这一步再提醒") }
        }
    }
}

// ---------------------------------------------------------------------------
// C60 主线与临时查阅
// ---------------------------------------------------------------------------

@Composable
fun MainlinePanel(vm: StudyViewModel, s: StudySnapshot, task: LearningTask, openTask: (String) -> Unit) {
    val mainline = s.mainline()
    SurfaceCard {
        Text("学习主线", style = MaterialTheme.typography.titleMedium)
        if (mainline == null) {
            Text("还没有记主线。学习中临时翻别的资料或旧错题时，先把当前任务记成主线，回来就不用重新找位置。", style = MaterialTheme.typography.bodySmall)
        } else {
            Text("${mainline.title}${mainline.locator.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodyMedium)
            Text("只记住任务和书签，不另开计时，也不改完成游标。PDF 的具体页码不会自动恢复；回来时以任务和文字书签为准。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (mainline.taskId != task.id) TextButton({ openTask(mainline.taskId) }) { Text("回到主线") }
            else Text("当前就在主线任务上。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        TextButton({
            val progress = s.progress(task.nodeId)
            vm.act("已记下学习主线") {
                val fields = StudyMaterials.fields(task.customSource)
                vm.repo.putRecord("mainline-bookmark", MainlineBookmark(
                    taskId = task.id,
                    nodeId = task.nodeId,
                    title = task.title,
                    locator = progress.locator,
                    book = fields["书籍"].orEmpty().ifBlank { progress.book },
                    edition = progress.edition
                ))
            }
        }) { Text(if (mainline?.taskId == task.id) "更新主线位置" else "把当前任务设为学习主线") }
    }
}

// ---------------------------------------------------------------------------
// C40 提问卡片
// ---------------------------------------------------------------------------

@Composable
fun QuestionCardDialog(vm: StudyViewModel, s: StudySnapshot, wrong: WrongQuestion, close: () -> Unit) {
    var text by remember(wrong.id) { mutableStateOf(s.questionCardText(wrong)) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val image = wrong.evidenceId?.let { id -> s.images.find { it.id == id } }
    var copied by remember { mutableStateOf(false) }
    var shareError by remember { mutableStateOf("") }
    AlertDialog(
        close,
        title = { Text("提问卡片 · 先预览再决定") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("默认只带这道题的题面、我的作答和疑点；不带任务笔记、其他错题或任何自动消息。可以改。", style = MaterialTheme.typography.bodySmall)
                image?.let { img ->
                    Text("题图预览（只有你主动分享时才会离开本机）", style = MaterialTheme.typography.labelSmall)
                    EvidenceThumbnail(vm, img) { }
                }
                OutlinedTextField(text, { text = it; copied = false }, Modifier.fillMaxWidth().heightIn(min = 220.dp), label = { Text("预览 / 编辑") }, shape = RoundedCornerShape(14.dp))
                if (copied) Text("已复制到剪贴板。不会自动发给任何人。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                if (shareError.isNotBlank()) Text(shareError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton({
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("研序提问卡片", text))
                    copied = true
                }) { Text("复制文字") }
                if (image != null) TextButton({
                    runCatching {
                        val file = java.io.File(vm.repo.evidenceDir, image.fileName)
                        require(file.isFile) { "题图文件已不在本机" }
                        // R21：分享受控导出副本，不把整个 files/ 或 evidence/ 暴露给 FileProvider。
                        val shareDir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
                        val copy = java.io.File(shareDir, "question-${java.util.UUID.randomUUID()}.${file.extension.ifBlank { "jpg" }}")
                        file.copyTo(copy, overwrite = false)
                        shareDir.listFiles()?.filter { it.isFile && it.lastModified() < System.currentTimeMillis() - 24 * 60 * 60 * 1000L }?.forEach { it.delete() }
                        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", copy)
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                            .setType(image.mime.ifBlank { "image/jpeg" })
                            .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            .putExtra(android.content.Intent.EXTRA_TEXT, text)
                            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(android.content.Intent.createChooser(send, "主动分享提问卡片"))
                    }.onFailure { shareError = it.message ?: "无法准备分享" }
                }) { Text("主动分享题图与文字") }
            }
        },
        dismissButton = { TextButton(close) { Text("关闭") } }
    )
}
