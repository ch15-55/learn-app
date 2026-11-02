package cn.yanxu.study.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.guard.endExternalPicker
import cn.yanxu.study.guard.launchExternalPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.UUID

/**
 * F01 的界面闭环：拍照/选图先落本地 → 校正题干 → 可选 AI 指出问题 → 多维分类 →
 * 筛选/随机复习（不泄答案、排除已会）→ 连续有效答对后按用户确认的规则归档。
 */
@Composable
fun WrongBankScreen(vm: StudyViewModel, s: StudySnapshot, openTask: (String) -> Unit, close: () -> Unit, onOpenAiSettings: ()->Unit = {}, onAskAi: (String)->Unit = {}, pendingDetailId: String? = null) {
    var captureOpen by rememberSaveable { mutableStateOf(false) }
    var ruleOpen by rememberSaveable { mutableStateOf(false) }
    // W02：聊天助手结果携带的错题 ID 直接打开详情，不退回到第一项。
    var detailId by rememberSaveable { mutableStateOf<String?>(pendingDetailId) }
    // 焦点在这里消费：对话框真的打开了才消费，避免在组合期被提前清掉。
    LaunchedEffect(pendingDetailId) {
        val id = pendingDetailId
        if (id.isNullOrBlank()) return@LaunchedEffect
        detailId = id
        vm.consumeFocus()
    }
    var reviewOpen by rememberSaveable { mutableStateOf(false) }
    var reviewIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var statusTab by rememberSaveable { mutableIntStateOf(0) }
    var subjectFilter by rememberSaveable { mutableStateOf(listOf<String>()) }
    var errorFilter by rememberSaveable { mutableStateOf(listOf<String>()) }
    var difficultyFilter by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var nodeFilter by rememberSaveable { mutableStateOf(listOf<String>()) }
    var filterExpanded by rememberSaveable { mutableStateOf(false) }
    var basketOpen by rememberSaveable { mutableStateOf(false) }
    var printOpen by rememberSaveable { mutableStateOf(false) }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    // W04：知识点选择不再静默截断；展开完整可滚动/可搜索的对话框。
    var nodePickerOpen by rememberSaveable { mutableStateOf(false) }
    // W05：保存当前筛选（规则而非题目集合）。
    var saveFilterOpen by rememberSaveable { mutableStateOf(false) }
    EntryResult("wrong-node-filter"){value->nodeFilter=readEntryArgs(value,Array<String>::class.java)?.toList().orEmpty();filterExpanded=true}
    val rule = s.wrongRule()
    val status = when (statusTab) { 1 -> "archived"; 2 -> "disputed"; 3 -> "all"; 4 -> "due"; 5 -> "new"; else -> "unresolved" }
    // 引擎本来就支持 nodeIds（N6：考前篮子可按节点挑），本轮把同一维度补进主筛选面板。
    // 保存筛选 / 随机复习 / 考前篮子 / 打印都共用同一个 filter，空结果不跨范围补题。
    val filter = WrongFilter(
        subjectIds = subjectFilter.toSet(), nodeIds = nodeFilter.toSet(),
        errorTypes = errorFilter.toSet(), personalDifficulty = difficultyFilter.toSet(),
        status = status
    )
    val timedIds=if(statusTab in 4..5)s.filterWrongQuestions("all",status,"all",LocalDate.now().toString()).map{it.id}.toSet() else null
    val pool = s.wrongPool(if(timedIds!=null)filter.copy(status="all") else filter, includeArchived = statusTab in listOf(1,3,4,5)).filter{timedIds==null || it.wrong.id in timedIds}
    val allItems = s.wrong.map { s.wrongItem(it) }
    val openCount = allItems.count { it.meta.dueForReview }
    val archivedCount = allItems.count { it.meta.archived || it.wrong.resolved }
    val disputedCount = allItems.count { it.meta.pausedForDispute }

    PagePortal("wrong/bank",close) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    EntryBackButton(close)
                    Column(Modifier.weight(1f)) {
                        Text("错题本", style = MaterialTheme.typography.titleLarge)
                        Text("未会 $openCount · 已会 $archivedCount · 争议 $disputedCount", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton({ ruleOpen = true }) { Text(if (rule.active) "归档规则已启用" else "归档规则未启用") }
                }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        SurfaceCard {
                            Text(if (rule.active) "自动归档：${rule.summary}" else "自动归档未启用：连续有效答对只累计，不会自动移出随机池。")
                            Text("题目已会只代表这道题达到你确认的条件，不代表整个知识点掌握。", style = MaterialTheme.typography.bodySmall)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button({ captureOpen = true }) { Text("拍题/选图收进来") }
                                OutlinedButton({
                                    val pick = s.pickWrong(filter, 1)
                                    if (pick.items.isEmpty()) vm.message.value = pick.message
                                    else { reviewIds = pick.items.map { it.wrong.id }; reviewOpen = true }
                                }, enabled = openCount > 0) { Text("随机复习 1 题") }
                                OutlinedButton({
                                    val pick = s.pickWrong(filter, 5)
                                    if (pick.items.isEmpty()) vm.message.value = pick.message
                                    else { reviewIds = pick.items.map { it.wrong.id }; reviewOpen = true }
                                }, enabled = openCount > 0) { Text("随机 5 题") }
                                OutlinedButton({ basketOpen = true }, enabled = allItems.isNotEmpty()) { Text("考前篮子") }
                                OutlinedButton({ printOpen = true }, enabled = allItems.isNotEmpty()) { Text("打印复习版") }
                                OutlinedButton({ queueOpen = true }) { Text("连续拍题") }
                            }
                        }
                    }
                    item {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("未会", "已会", "争议", "全部", "到期", "今天新增").forEachIndexed { i, label ->
                                FilterChip(statusTab == i, { statusTab = i }, label = { Text(label) })
                            }
                            FilterChip(filterExpanded, { filterExpanded = !filterExpanded }, label = { Text(if (filter.active) "筛选 · 已选" else "多维筛选") }, modifier = Modifier.testTag("wrong-bank-filter-toggle"))
                        }
                    }
                    if (filterExpanded) item {
                        SurfaceCard {
                            Text("同一维度多选取并集，不同维度取交集；清空即不限制。", style = MaterialTheme.typography.bodySmall)
                            Text("科目", style = MaterialTheme.typography.labelLarge)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                s.subjects.forEach { subject ->
                                    FilterChip(subject.id in subjectFilter, {
                                        subjectFilter = subjectFilter.toggle(subject.id)
                                    }, label = { Text(subject.name) }, modifier = Modifier.testTag("wrong-bank-subject-${subject.id}"))
                                }
                            }
                            // 知识点维度：只展示已挂错题的节点；和考前篮子的节点维度共用一份数据，行为一致。
                            // W04：主面板不静默截断前 N 个；提供快捷 chip 预览前几个常用节点，
                            // 其余通过"选择知识点"对话框（可滚动/可搜索）扩展。
                            Text("知识点", style = MaterialTheme.typography.labelLarge)
                            val nodesWithWrong = remember(s.nodes, s.wrong) {
                                s.nodes.filter { n -> s.wrong.any { it.nodeId == n.id } }.sortedBy { it.order }
                            }
                            val selectedNodesText = if (nodeFilter.isEmpty()) "未选"
                                else "${nodeFilter.size} 个已选 · " + nodeFilter.take(3).mapNotNull { id -> nodesWithWrong.firstOrNull { it.id == id }?.title?.take(8) }.joinToString("、")
                            if (nodesWithWrong.isEmpty()) {
                                Text("还没有错题挂到具体知识点；先拍题或导入后会自动出现。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                // 当前已选节点直接显示 chip，方便取消单选；其余走"选择知识点"对话框。
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    nodesWithWrong.filter { it.id in nodeFilter }.forEach { n ->
                                        FilterChip(
                                            selected = true,
                                            onClick = { nodeFilter = nodeFilter - n.id },
                                            label = { Text("${n.title.take(10)}  ✕") }
                                        )
                                    }
                                    OutlinedButton({ nodePickerOpen = true }, modifier = Modifier.testTag("wrong-bank-node-picker")) { Text("选择知识点（${nodesWithWrong.size} 项可选）") }
                                }
                                if (nodeFilter.isEmpty()) {
                                    Text("点击「选择知识点」勾选要复习的范围；不勾选表示不限知识点。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    Text("已选：$selectedNodesText", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Text("错因", style = MaterialTheme.typography.labelLarge)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                WrongTags.errorTypes.forEach { type ->
                                    FilterChip(type in errorFilter, { errorFilter = errorFilter.toggle(type) }, label = { Text(type) }, modifier = Modifier.testTag("wrong-bank-error-$type"))
                                }
                            }
                            Text("个人难度（这次做起来）", style = MaterialTheme.typography.labelLarge)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                (1..5).forEach { value ->
                                    FilterChip(value in difficultyFilter, { difficultyFilter = difficultyFilter.toggle(value) }, label = { Text("$value") })
                                }
                            }
                            TextButton({
                                subjectFilter = emptyList(); nodeFilter = emptyList(); errorFilter = emptyList(); difficultyFilter = emptyList()
                            }, modifier = Modifier.testTag("wrong-bank-clear-filter")) { Text("清除筛选") }
                            Text("当前筛选结果 ${pool.size} 题。没有结果时不跨筛选补题。", style = MaterialTheme.typography.bodySmall)
                            // W05：保存当前筛选 / 一键应用保存的筛选。保存的是规则不是题目副本。
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton({ saveFilterOpen = true }, modifier = Modifier.testTag("wrong-bank-save-filter")) { Text("保存当前筛选") }
                                s.savedReviewFilters().forEach { saved ->
                                    val norm = saved.normalized()
                                    AssistChip(
                                        onClick = {
                                            subjectFilter = norm.subjectIds
                                            nodeFilter = norm.nodeIds
                                            errorFilter = norm.errorTypes
                                            difficultyFilter = norm.personalDifficulty
                                            statusTab = when (norm.status) { "archived" -> 1; "disputed" -> 2; "all" -> 3; "due" -> 4; "new" -> 5; else -> 0 }
                                            filterExpanded = true
                                        },
                                        label = { Text(saved.name) },
                                        // 复盘页也有同名的一键应用 chip，按文案点会点到背景那一处；
                                        // 这里按保存记录的 id 给一个稳定标识，定位唯一。
                                        modifier = Modifier.testTag("wrong-bank-saved-filter-${saved.id}")
                                    )
                                }
                            }
                            if (s.savedReviewFilters().isNotEmpty()) {
                                Text("已保存的筛选按规则重算；题目状态变化后结果随之更新。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (pool.isEmpty()) item {
                        SurfaceCard {
                            Text("这里没有符合条件的错题", style = MaterialTheme.typography.titleMedium)
                            Text(if (openCount == 0) "先拍一张错题或手动收进来。图片会先保存在本机，没网也能复习。" else "换一个筛选或先处理争议；不会用已会题凑数。", style = MaterialTheme.typography.bodySmall)
                            Button({ captureOpen = true }) { Text("去收一道错题") }
                        }
                    }
                    items(pool, key = { it.wrong.id }) { item ->
                        WrongBankRow(vm, s, item, rule, onClick = { detailId = item.wrong.id }, openTask = openTask)
                    }
                }
            }
        }
    }
    if (captureOpen) WrongCaptureDialog(vm, s, onClose = { captureOpen = false }) { id ->
        captureOpen = false
        detailId = id
    }
    if (ruleOpen) WrongRuleDialog(vm, rule) { ruleOpen = false }
    detailId?.let { id ->
        s.wrong.find { it.id == id }?.let { wrong ->
            WrongBankDetail(vm, s, wrong, openTask = openTask, close = { detailId = null }, onOpenAiSettings = onOpenAiSettings, onAskAi = onAskAi)
        }
    }
    if (reviewOpen && reviewIds.isNotEmpty()) {
        ReviewRoundDialog(vm, s, reviewIds, onClose = { reviewOpen = false })
    }
    if (basketOpen) ExamBasketDialog(vm, s, onClose = { basketOpen = false }, onStart = { ids ->
        basketOpen = false
        reviewIds = ids
        reviewOpen = true
    }, currentFilter = filter)
    if (printOpen) PrintSheetDialog(vm, s, pool.map { it.wrong.id }, onClose = { printOpen = false })
    // W04：节点选择器替代静默 take(40)。
    // 2.0.12 修复：点「确定」原来只写筛选、不关对话框，选择器会一直挡在筛选面板前面。
    if (nodePickerOpen) NodePickerDialog(s, nodeFilter, onConfirm = { nodeFilter = it; nodePickerOpen = false }, onClose = { nodePickerOpen = false })
    // W05：保存当前筛选。
    if (saveFilterOpen) SaveWrongFilterDialog(
        vm = vm, s = s,
        subjectIds = subjectFilter, nodeIds = nodeFilter, errorTypes = errorFilter,
        personalDifficulty = difficultyFilter, status = status,
        onClose = { saveFilterOpen = false }
    )
    if (queueOpen) CaptureQueueDialog(vm, s, onClose = { queueOpen = false }) { ids ->
        queueOpen = false
        if (ids.isNotEmpty()) vm.message.value = "已归档 ${ids.size} 道连续拍题；没有自动发起 AI"
    }
}

@Composable
fun ExamBasketDialog(
    vm: StudyViewModel,
    s: StudySnapshot,
    onClose: () -> Unit,
    onStart: (List<String>) -> Unit,
    // W05：错题本主筛选条件传入；进入时已选即按主筛选框定，未选则不限制。
    // 子节点、错因、个人难度仍允许用户在对话框内调整，但调整必须显式标出范围变更。
    currentFilter: WrongFilter? = null
) {
    PagePortal("wrong/basket?args="+entryArgs(currentFilter ?: WrongFilter()),onClose) {
    var nodeSel by rememberSaveable { mutableStateOf(currentFilter?.nodeIds?.toList().orEmpty()) }
    var errorSel by rememberSaveable { mutableStateOf(currentFilter?.errorTypes?.toList().orEmpty()) }
    EntryResult("basket-node-filter"){value->nodeSel=readEntryArgs(value,Array<String>::class.java)?.toList().orEmpty()}
    // W04：篮子里也用同一个可搜索的知识点选择器，不再静默截断。
    var nodePickerOpen by rememberSaveable { mutableStateOf(false) }
    var minutes by rememberSaveable { mutableIntStateOf(15) }
    var includeArchived by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(setOf<String>()) }
    val plan = remember(nodeSel, errorSel, minutes, includeArchived, currentFilter) {
        // 2026-11-02（A10）：把界面上宣称沿用的其余维度（科目、个人难度、状态）真正传给篮子。
        val inherited = currentFilter?.copy(nodeIds = emptySet(), errorTypes = emptySet()) ?: WrongFilter()
        s.buildBasket(nodeSel.toSet(), errorSel.toSet(), minutes, includeArchived, inherited)
    }
    LaunchedEffect(plan.items.map { it.wrong.id }) {
        selected = plan.items.map { it.wrong.id }.toSet()
    }
    val baskets = s.examBaskets()
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("考前复习篮子") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("从已有错题里选一小组，可调整。不会生成多套任务卷，也不默认追加每日必做。", style = MaterialTheme.typography.bodySmall)
                // W05：把当前错题本的筛选范围显式告诉用户；调整即修改，不静默切换。
                if (currentFilter != null) {
                    val inherited = buildList {
                        if (currentFilter.nodeIds.isNotEmpty()) add("节点 ${currentFilter.nodeIds.size} 个")
                        if (currentFilter.errorTypes.isNotEmpty()) add("错因 ${currentFilter.errorTypes.size} 个")
                        if (currentFilter.personalDifficulty.isNotEmpty()) add("难度 ${currentFilter.personalDifficulty.toList().sorted().joinToString(",")}")
                        if (currentFilter.status != "unresolved") add("状态 ${currentFilter.status}")
                    }.joinToString(" · ")
                    if (inherited.isNotBlank()) {
                        Text("已沿用错题本当前范围：$inherited", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    } else {
                        Text("当前错题本未设范围；下方选项即生效。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("章节", style = MaterialTheme.typography.labelLarge)
                // W04：不再静默截断。常用节点做快捷 chip，其余用同一个可搜索的知识点选择器挑。
                val nodesWithWrong = remember(s.nodes, s.wrong) {
                    s.nodes.filter { n -> s.wrong.any { it.nodeId == n.id } }.sortedBy { it.order }
                }
                val preview = nodesWithWrong.take(20)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    preview.forEach { n ->
                        FilterChip(n.id in nodeSel, { nodeSel = nodeSel.toggle(n.id) }, label = { Text(n.title.take(8)) })
                    }
                }
                if (nodesWithWrong.isEmpty()) {
                    Text("还没有错题挂到具体知识点；不选表示不限知识点。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(
                        "共 ${nodesWithWrong.size} 个知识点可选，上面只列了前 ${preview.size} 个；其余用下面的选择器挑。",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton({ nodePickerOpen = true }) { Text("选择知识点（${nodesWithWrong.size} 项可选）") }
                }
                Text("错因", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WrongTags.errorTypes.forEach { t ->
                        FilterChip(t in errorSel, { errorSel = errorSel.toggle(t) }, label = { Text(t) })
                    }
                }
                Text("可用时间", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15, 20, 30).forEach { m ->
                        FilterChip(minutes == m, { minutes = m }, label = { Text("$m 分钟") })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(includeArchived, { includeArchived = it })
                    Text("也回看已会题（仅回看，不计入连续答对）", style = MaterialTheme.typography.bodySmall)
                }
                Text(plan.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                plan.items.forEach { item ->
                    val archived = item.meta.archived || item.wrong.resolved
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(item.wrong.id in selected, { checked ->
                            selected = if (checked) selected + item.wrong.id else selected - item.wrong.id
                        })
                        Column(Modifier.weight(1f)) {
                            Text(item.meta.statement.ifBlank { item.wrong.reason }.take(60), style = MaterialTheme.typography.bodySmall)
                            Text(
                                (item.node?.title ?: "未归类") + if (archived) " · 已会，仅回看" else "",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
                if (baskets.isNotEmpty()) {
                    HorizontalDivider()
                    Text("已保存的篮子", style = MaterialTheme.typography.labelLarge)
                    baskets.forEach { b ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${b.name} · ${b.wrongIds.size} 题", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton({ onStart(b.wrongIds) }) { Text("复习") }
                            TextButton({ vm.act("篮子已删除，错题和任务未改") { vm.repo.deleteExamBasket(b.id) } }) { Text("删除") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton({
                    if (selected.isEmpty()) return@TextButton
                    val basket = ExamBasket(
                        id = examBasketId(), name = "考前 $minutes 分钟", minutes = minutes,
                        nodeIds = nodeSel, errorTypes = errorSel, wrongIds = selected.toList(), includeArchived = includeArchived
                    )
                    vm.act("篮子已保存 · ${selected.size} 题") { vm.repo.saveExamBasket(basket) }
                    onStart(selected.toList())
                }, enabled = selected.isNotEmpty()) { Text("保存并开始复习") }
                TextButton(onClose) { Text("取消") }
            }
        }
    )
    // W04：知识点选择器与错题本主面板共用同一个，可搜索、可滚动，不截断。
    if (nodePickerOpen) {
        NodePickerDialog(s, nodeSel, onConfirm = { picked -> nodeSel = picked; nodePickerOpen = false }, onClose = { nodePickerOpen = false },replyKey="basket-node-filter")
    }
    }
}

/**
 * W05：保存错题本当前多维筛选。保存的是规则（科目/节点/错因/难度/状态），
 * 不是当时的题目集合；题目状态变化后按规则重算。
 * 兼容旧格式：SavedReviewFilter 的旧字段只有 subject/errorType，normalized() 会归一化。
 */
@Composable
fun SaveWrongFilterDialog(
    vm: StudyViewModel,
    s: StudySnapshot,
    subjectIds: List<String>,
    nodeIds: List<String>,
    errorTypes: List<String>,
    personalDifficulty: List<Int>,
    status: String,
    onClose: () -> Unit
) {
    PagePortal("wrong/save-filter?args="+entryArgs(WrongFilter(subjectIds=subjectIds.toSet(),nodeIds=nodeIds.toSet(),status=status,errorTypes=errorTypes.toSet(),personalDifficulty=personalDifficulty.toSet())),onClose) {
    val summary = buildString {
        append("科目 ${subjectIds.size} 项")
        append(" · 节点 ${nodeIds.size} 项")
        append(" · 错因 ${errorTypes.size} 项")
        append(" · 难度 ${personalDifficulty.size} 项")
        append(" · 状态 $status")
    }
    var name by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("保存这组筛选") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("保存规则而不是复制题目。之后题目状态变化，结果会按新状态更新。", style = MaterialTheme.typography.bodySmall)
                Field("名称", name, { name = it })
                Text("规则：$summary", style = MaterialTheme.typography.labelSmall)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({
                if (name.isBlank()) { error = "请填写名称"; return@TextButton }
                saving = true; error = ""
                val row = SavedReviewFilter(
                    id = java.util.UUID.randomUUID().toString(),
                    name = name.trim(),
                    subject = subjectIds.firstOrNull() ?: "all",
                    status = status,
                    errorType = errorTypes.firstOrNull() ?: "all",
                    subjectIds = subjectIds,
                    errorTypes = errorTypes,
                    nodeIds = nodeIds,
                    personalDifficulty = personalDifficulty
                ).normalized()
                vm.actResult({ vm.repo.putRecord("saved-review-filters", s.savedReviewFilters() + row) }) { err ->
                    saving = false
                    if (err == null) onClose() else error = err
                }
            }, enabled = !saving) { Text(if (saving) "保存中" else "保存") }
        },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
    }
}

/**
 * W04：替换主面板的 `nodesWithWrong.take(40)` 静默截断。
 * 让用户通过可滚动 + 可搜索的对话框挑选任意数量的知识点；空选表示不限知识点。
 * 学科分组显示完整节点标题，避免长标题被 .take(8) 截短后看不出区别。
 */
@Composable
fun NodePickerDialog(
    s: StudySnapshot,
    initial: List<String>,
    onConfirm: (List<String>) -> Unit,
    onClose: () -> Unit,
    replyKey:String="wrong-node-filter"
) {
    PagePortal("wrong/nodes?args="+entryArgs(NodePickerArgs(initial,replyKey)),onClose) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(initial) }
    val nodesWithWrong = remember(s.nodes, s.wrong) {
        s.nodes.filter { n -> s.wrong.any { it.nodeId == n.id } }.sortedBy { it.order }
    }
    val visible = remember(query, nodesWithWrong) {
        if (query.isBlank()) nodesWithWrong
        else nodesWithWrong.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.resource.contains(query, ignoreCase = true) ||
                s.subjects.firstOrNull { sub -> sub.id == it.subjectId }?.name?.contains(query, ignoreCase = true) == true
        }
    }
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("选择知识点（${nodesWithWrong.size} 项可选 · 已选 ${selected.size}）") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                // 搜索框给明确标签：读屏能听出用途，自动化也能唯一定位到这一处输入框。
                Field(
                    "按标题/书名/科目搜索", query, { query = it },
                    modifier = Modifier.semantics { contentDescription = "知识点搜索框" }
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton({
                        selected = visible.map { it.id }.toSet().let { sel -> if (sel == selected.toSet()) selected else (selected + sel).distinct() }
                    }, enabled = visible.isNotEmpty()) { Text("本页加选") }
                    OutlinedButton({ selected = emptyList() }) { Text("清空") }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (visible.isEmpty()) {
                        item {
                            Text(
                                if (nodesWithWrong.isEmpty()) "还没有错题挂到具体知识点；先拍题或导入。"
                                else "没有匹配「$query」的知识点。",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        items(visible, key = { it.id }) { n ->
                            val subjectName = s.subjects.firstOrNull { it.id == n.subjectId }?.name ?: ""
                            val on = n.id in selected
                            // 整行可点。原来只有复选框能点，点标题没反应。
                            // 选中状态只由这一处管理：复选框传 null 变成纯展示，
                            // 点击冒泡到行的 toggleable，**不会**父子各切一次。
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .toggleable(
                                        value = on,
                                        role = Role.Checkbox,
                                        onValueChange = { checked ->
                                            selected = if (checked) selected + n.id else selected - n.id
                                        }
                                    )
                                    .testTag("node-picker-row-${n.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 复选框自己带明确标签：读屏能听出是哪个知识点，自动化也能唯一定位。
                                Checkbox(
                                    on, null,
                                    modifier = Modifier.semantics { contentDescription = "选择知识点 ${n.title}" }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text("${n.title}${if (subjectName.isNotBlank()) "  · $subjectName" else ""}", style = MaterialTheme.typography.bodyMedium)
                                    Text(if (n.resource.isNotBlank()) "来源：${n.resource.take(40)}" else "未挂书册来源", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onConfirm(selected) }) { Text("确定（${selected.size}）") } },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
}

}

private fun List<String>.toggle(value: String) = if (value in this) this - value else this + value
private fun List<Int>.toggle(value: Int) = if (value in this) this - value else this + value

@Composable
private fun WrongBankRow(
    vm: StudyViewModel,
    s: StudySnapshot,
    item: WrongPoolItem,
    rule: WrongRuleSettings,
    onClick: () -> Unit,
    openTask: (String) -> Unit
) {
    val node = item.node
    val meta = item.meta
    SurfaceCard(Modifier.testTag("wrong-row:"+item.wrong.id).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(node?.title ?: "未归类", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(if (meta.archived || item.wrong.resolved) "已会" else if (meta.pausedForDispute) "争议暂停" else "未会", style = MaterialTheme.typography.labelLarge)
        }
        Text(
            (meta.statement.ifBlank { item.wrong.reason }).take(120).ifBlank { "（只有原图，没有文字题干）" },
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Text(
            "${WrongTags.errorTypesOf(item.wrong, meta).joinToString("、").ifBlank { "未分类" }} · ${WrongTags.pair(meta.baseDifficulty, meta.personalDifficulty)}" +
                if (meta.sourceBook.isNotBlank()) " · ${meta.sourceBook}" else "",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(item.progress?.reason ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton({ openTask(item.wrong.taskId) }) { Text("原记录") }
            TextButton({ onClick() }) { Text("查看/复习") }
        }
    }
}

@Composable
internal fun RoleThumb(vm: StudyViewModel, s: StudySnapshot, imageId: String, label: String, maxHeight: Int = 140, crop: CropRect? = null) {
    val image = s.images.find { it.id == imageId } ?: return
    val file = File(vm.repo.evidenceDir, image.fileName)
    val bitmap by produceState<android.graphics.Bitmap?>(null, image.fileName, crop?.serialize()) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val full = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })
                if (full != null && crop != null) {
                    val x = (crop.left * full.width).toInt().coerceIn(0, full.width - 1)
                    val y = (crop.top * full.height).toInt().coerceIn(0, full.height - 1)
                    val w = ((crop.right - crop.left) * full.width).toInt().coerceIn(1, full.width - x)
                    val h = ((crop.bottom - crop.top) * full.height).toInt().coerceIn(1, full.height - y)
                    android.graphics.Bitmap.createBitmap(full, x, y, w, h)
                } else full
            }.getOrNull()
        }
    }
    Column(Modifier.width(160.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        bitmap?.let { Image(it.asImageBitmap(), "错题附件", Modifier.fillMaxWidth().heightIn(max = maxHeight.dp), contentScale = ContentScale.Fit) }
    }
}

@Composable
fun WrongCaptureDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit, onSaved: (String) -> Unit) {
    PagePortal("wrong/capture",onClose) {
    val context = LocalContext.current
    val candidates = remember(s.tasks) {
        s.tasks.filter { !it.finished() && it.status != "已延期" }
            .sortedWith(compareBy<LearningTask> { it.date }.thenBy { it.id }).take(12)
    }
    var taskId by rememberSaveable { mutableStateOf(candidates.firstOrNull { it.date == LocalDate.now().toString() }?.id ?: candidates.firstOrNull()?.id.orEmpty()) }
    val task = candidates.find { it.id == taskId }
    var statement by rememberSaveable { mutableStateOf("") }
    var correction by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf("") }
    var baseDifficulty by rememberSaveable { mutableIntStateOf(0) }
    var personalDifficulty by rememberSaveable { mutableIntStateOf(0) }
    var errorTypes by rememberSaveable { mutableStateOf(listOf<String>()) }
    var roles by rememberSaveable(stateSaver=entryListSaver(Array<ImageRole>::class.java)) { mutableStateOf(listOf<ImageRole>()) }
    var pendingRole by rememberSaveable { mutableStateOf(ImageRoles.ORIGINAL) }
    var photoUri by rememberSaveable { mutableStateOf<String?>(null) }
    var lastQuality by remember { mutableStateOf<PhotoQuality?>(null) }
    var savedId by remember { mutableStateOf<String?>(null) }
    var splitOpen by rememberSaveable { mutableStateOf(false) }
    var duplicates by remember { mutableStateOf<List<WrongQuestion>>(emptyList()) }
    var error by rememberSaveable { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        context.endExternalPicker()
        if (uri != null && taskId.isNotBlank()) {
            vm.attachRole(taskId, uri, pendingRole, ImageRoles.label(pendingRole), pendingRole == ImageRoles.CORRECTION) { id, quality ->
                roles = roles + ImageRole(id, pendingRole)
                lastQuality = quality
            }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        context.endExternalPicker()
        val text = photoUri ?: return@rememberLauncherForActivityResult
        val uri = text.toUri()
        if (success && taskId.isNotBlank()) {
            vm.attachRole(taskId, uri, pendingRole, ImageRoles.label(pendingRole), pendingRole == ImageRoles.CORRECTION) { id, quality ->
                roles = roles + ImageRole(id, pendingRole)
                lastQuality = quality
            }
        } else runCatching { context.contentResolver.delete(uri, null, null) }
        photoUri = null
    }

    fun addImage(role: String, cameraFirst: Boolean) {
        if (taskId.isBlank()) { error = "先选一道任务，题目会自动继承它的科目和书册"; return }
        pendingRole = role
        if (cameraFirst) {
            val file = File(context.cacheDir, "wrong-${UUID.randomUUID()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            photoUri = uri.toString()
            context.launchExternalPicker { camera.launch(uri) }
        } else {
            context.launchExternalPicker {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
    }

    EntryForm(
        onDismissRequest = { if (savedId == null) onClose() },
        title = { Text("收一道错题") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("先保存在本机：没网、识别失败也能稍后复习。", style = MaterialTheme.typography.bodySmall)
                Text("来自哪项任务", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    candidates.forEach { t ->
                        FilterChip(taskId == t.id, { taskId = t.id }, label = { Text(t.title.take(14)) })
                    }
                }
                task?.let {
                    val node = s.nodes.find { n -> n.id == it.nodeId }
                    Text("继承：${s.subjects.find { sub -> sub.id == node?.subjectId }?.name ?: ""} · ${node?.resource?.substringBefore('：') ?: ""} · ${it.title}", style = MaterialTheme.typography.bodySmall)
                }
                roles.groupBy { it.role }.forEach { (role, list) ->
                    Text("${ImageRoles.label(role)}（${list.size}）", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        list.forEach { RoleThumb(vm, s, it.imageId, ImageRoles.label(role)) }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton({ addImage(ImageRoles.ORIGINAL, false) }) { Text("+ 原题图") }
                    OutlinedButton({ addImage(ImageRoles.ORIGINAL, true) }) { Text("拍原题") }
                    OutlinedButton({ addImage(ImageRoles.ANSWER, false) }) { Text("+ 我的作答") }
                    OutlinedButton({ addImage(ImageRoles.CORRECTION, false) }) { Text("+ 参考答案/订正") }
                }
                lastQuality?.let { q ->
                    Text("图片检查：${if (q.issues.isEmpty()) "未发现明显问题" else q.issues.joinToString("；")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Text(PhotoQualityCheck.note, style = MaterialTheme.typography.labelSmall)
                }
                if (roles.any { it.role == ImageRoles.ORIGINAL }) {
                    TextButton({ splitOpen = true }) { Text("这张/这组图里有多道题 · 拆分收录") }
                }
                OutlinedTextField(
                    statement, { statement = it; error = "" }, Modifier.fillMaxWidth(),
                    label = { Text("题干文字（可只写关键条件，留空也能靠原图保存）") }, minLines = 3
                )
                Text("错因（可多选；没有过程时选“待确认”，不编造错在某一步）", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WrongTags.errorTypes.forEach { type ->
                        FilterChip(type in errorTypes, { errorTypes = errorTypes.toggle(type) }, label = { Text(type) })
                    }
                }
                Text("题目本身难度", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..5).forEach { value ->
                        FilterChip(baseDifficulty == value, { baseDifficulty = value }, label = { Text(if (value == 0) "未标" else "$value") })
                    }
                }
                Text("这次做起来对我的难度", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..5).forEach { value ->
                        FilterChip(personalDifficulty == value, { personalDifficulty = value }, label = { Text(if (value == 0) "未标" else "$value") })
                    }
                }
                Field("题型/方法（可留空）", method, { method = it })
                OutlinedTextField(correction, { correction = it }, Modifier.fillMaxWidth(), label = { Text("参考答案或订正（可留空，稍后再补）") }, minLines = 2)
                Text(
                    if (statement.isBlank() || correction.isBlank())
                        "题干或参考答案还不完整：保存图片、作答和复习状态，标为待确认，不记客观成绩。没有网络、也没配置 AI 一样能保存。"
                    else
                        "参考答案已写下。自由文本不自动判分，也不会把模型猜测写成客观成绩。保存后进同一错题本，可按知识点筛选和随机复习。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                duplicates.takeIf { it.isNotEmpty() }?.let { list ->
                    Text("疑似已有记录 ${list.size} 题（相似题不会自动合并）：", color = MaterialTheme.colorScheme.primary)
                    list.take(3).forEach { old ->
                        Text("· ${(s.wrongMeta(old.id)?.statement ?: old.reason).take(60)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("重拍不会增加答对次数，也不会继承已会状态。", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton({ savedId?.let { onSaved(it) } }) { Text("保留为独立题并查看") }
                        TextButton({
                            val newId = savedId
                            val oldId = list.first().id
                            if (newId != null) {
                                vm.act("已关联到旧题，但保留独立记录") { vm.repo.updateWrongMeta(newId) { it.copy(duplicateOf = oldId) } }
                                onSaved(newId)
                            }
                        }) { Text("关联到这道旧题") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                if (task == null) { error = "请选择这道题来自哪项任务"; return@TextButton }
                if (roles.isEmpty() && statement.isBlank()) { error = "至少保留一张原题图，或写下可核对的题干"; return@TextButton }
                vm.captureWrong(
                    task, statement, statement, roles, baseDifficulty, personalDifficulty, errorTypes, method,
                    correction, "任务拍照", s.nodes.find { it.id == task.nodeId }?.resource.orEmpty().substringBefore('：'), ""
                ) { result ->
                    savedId = result.wrongId
                    duplicates = result.duplicates
                    if (result.duplicates.isEmpty()) onSaved(result.wrongId)
                }
            }, enabled = savedId == null) { Text(if (savedId == null) "保存在本机" else "已保存") }
        },
        dismissButton = { TextButton({ onClose() }) { Text("取消") } }
    )
    if (splitOpen && task != null) {
        SplitCaptureDialog(
            vm, s, task, roles, baseDifficulty, personalDifficulty, errorTypes, method, correction,
            onClose = { splitOpen = false }
        ) { ids ->
            splitOpen = false
            if (ids.isNotEmpty()) onSaved(ids.first())
        }
    }
    }
}

@Composable
fun SplitCaptureDialog(
    vm: StudyViewModel, s: StudySnapshot, task: LearningTask, roles: List<ImageRole>,
    baseDifficulty: Int, personalDifficulty: Int, errorTypes: List<String>, method: String, correction: String,
    onClose: () -> Unit, onSaved: (List<String>) -> Unit
) {
    PagePortal("wrong/split?args="+entryArgs(SplitEntryArgs(task.id,roles,baseDifficulty,personalDifficulty,errorTypes,method,correction)),onClose) {
    var count by rememberSaveable { mutableIntStateOf(2) }
    var statements by rememberSaveable { mutableStateOf(List(6) { "" }) }
    var cropOn by rememberSaveable { mutableStateOf(List(6) { false }) }
    var rects by rememberSaveable(stateSaver=entryListSaver(Array<CropRect>::class.java)) { mutableStateOf(List(6) { CropRect(0.05f, 0.05f, 0.95f, 0.95f) }) }
    var sharedMaterial by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable(roles) { mutableStateOf(List(6) { roles.map { it.imageId }.toSet() }) }
    var error by rememberSaveable { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }
    var aiNote by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val imageId = roles.firstOrNull { it.role == ImageRoles.ORIGINAL }?.imageId
    val book = s.nodes.find { it.id == task.nodeId }?.resource.orEmpty().substringBefore('：')
    EntryForm(
        onDismissRequest = onClose,
        title = { Text("一页多题 · 拆分收录") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("共用：${task.title} · $book。每题单独保存；可给每题勾选不同的图（跨页/同题多图），组内用同一批注材料。", style = MaterialTheme.typography.bodySmall)
                Field("这组题共用的材料/跨页说明（可留空）", sharedMaterial, { sharedMaterial = it }, single = false)
                Button({
                    aiBusy = true; aiNote = ""
                    scope.launch {
                        val images = withContext(Dispatchers.IO) {
                            roles.distinctBy { it.imageId }.mapNotNull { role ->
                                val image = s.images.find { it.id == role.imageId } ?: return@mapNotNull null
                                val file = File(vm.repo.evidenceDir, image.fileName)
                                if (!file.isFile) return@mapNotNull null
                                AiWireImage(image.mime.ifBlank { "image/jpeg" }, file.readBytes())
                            }
                        }
                        if (images.isEmpty()) {
                            aiBusy = false; aiNote = "没有可发送的本地图片"
                            return@launch
                        }
                        vm.aiSplitQuestions(images, s.nodes.find { it.id == task.nodeId }?.subjectId.orEmpty(), book) { result ->
                            aiBusy = false
                            when (result) {
                                is AiSplitResult.Success -> {
                                    val qs = result.questions.take(6)
                                    count = qs.size.coerceAtLeast(2)
                                    statements = List(6) { qs.getOrNull(it)?.statement.orEmpty() }
                                    cropOn = List(6) { i -> qs.getOrNull(i)?.crop?.isNotBlank() == true }
                                    rects = List(6) { i -> qs.getOrNull(i)?.crop?.let { CropRect.parse(it) } ?: CropRect(0.05f, 0.05f, 0.95f, 0.95f) }
                                    aiNote = "AI 提取 ${qs.size} 题草稿；请逐题核对题干、边界与图，准确率不作承诺"
                                }
                                is AiSplitResult.Failure -> aiNote = result.message
                            }
                        }
                    }
                }, enabled = !aiBusy) { Text(if (aiBusy) "识别中…" else "AI 识别多题（需配置 Key）") }
                if (aiNote.isNotBlank()) Text(aiNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (2..6).forEach { n -> FilterChip(count == n, { count = n }, label = { Text("$n 题") }) }
                }
                repeat(count) { i ->
                    Text("第 ${i + 1} 题", style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        statements[i], { value -> statements = statements.replaceAt(i, value); error = "" },
                        Modifier.fillMaxWidth(), minLines = 2, label = { Text("这道题的题干/关键条件") }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(cropOn[i], { on -> cropOn = cropOn.replaceAt(i, on) })
                        Text("调整这道题在图里的边界", style = MaterialTheme.typography.bodySmall)
                    }
                    if (cropOn[i] && imageId != null) {
                        val r = rects[i]
                        Text("左 ${(r.left * 100).toInt()}% · 上 ${(r.top * 100).toInt()}% · 右 ${(r.right * 100).toInt()}% · 下 ${(r.bottom * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                        Slider(r.left, { v -> rects = rects.replaceAt(i, r.copy(left = v.coerceAtMost(r.right - 0.05f))) }, valueRange = 0f..0.95f)
                        Slider(r.top, { v -> rects = rects.replaceAt(i, r.copy(top = v.coerceAtMost(r.bottom - 0.05f))) }, valueRange = 0f..0.95f)
                        Slider(r.right, { v -> rects = rects.replaceAt(i, r.copy(right = v.coerceAtLeast(r.left + 0.05f))) }, valueRange = 0.05f..1f)
                        Slider(r.bottom, { v -> rects = rects.replaceAt(i, r.copy(bottom = v.coerceAtLeast(r.top + 0.05f))) }, valueRange = 0.05f..1f)
                        RoleThumb(vm, s, imageId, "边界预览", 140, rects[i])
                    }
                    if (roles.size > 1) {
                        Text("这题直接用到哪些图（跨页题可只选本页）", style = MaterialTheme.typography.labelSmall)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            roles.forEachIndexed { r, role ->
                                FilterChip(role.imageId in selected[i], {
                                    selected = selected.replaceAt(i, if (role.imageId in selected[i]) selected[i] - role.imageId else selected[i] + role.imageId)
                                }, label = { Text("${ImageRoles.label(role.role)} #${r + 1}") })
                            }
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                Text("先全部保存在本机；批量 AI 不会自动发起，需要到每题详情里明确点分析。", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            TextButton({
                val questions = (0 until count).map { i ->
                    SplitQuestionInput(statements[i].trim(), if (cropOn[i]) rects[i].serialize() else "", selected[i].toList())
                }
                if (questions.any { it.statement.isBlank() }) {
                    error = "每道题都写一句可核对的题干；只有一张图时请用普通收录"
                    return@TextButton
                }
                if (questions.any { it.imageIds.isNullOrEmpty() }) {
                    error = "每题至少选一张图，或改用普通收录"
                    return@TextButton
                }
                vm.captureWrongBatch(
                    task, questions, roles, baseDifficulty, personalDifficulty, errorTypes, method,
                    correction, "任务拍照", book, sharedMaterial
                ) { ids -> onSaved(ids) }
            }) { Text("保存 $count 题到本机") }
        },
        dismissButton = { TextButton(onClose) { Text("取消") } }
    )
    }
}

private fun <T> List<T>.replaceAt(index: Int, value: T): List<T> = toMutableList().also { it[index] = value }

@Composable
fun WrongBankDetail(vm: StudyViewModel, s: StudySnapshot, wrong: WrongQuestion, openTask: (String) -> Unit, close: () -> Unit, onOpenAiSettings: ()->Unit = {}, onAskAi: (String)->Unit = {}) {
    val meta = s.wrongMeta(wrong.id) ?: s.synthesizedWrongMeta(wrong)
    val events = s.wrongEvents(wrong.id)
    val progress = evaluateWrong(wrong, meta, events, s.wrongRule())
    val ai = s.aiRequest(wrong.id)
    var editTags by rememberSaveable { mutableStateOf(false) }
    var showAnswer by rememberSaveable { mutableStateOf(false) }
    var scopeOpen by rememberSaveable { mutableStateOf(false) }
    var wantFull by rememberSaveable { mutableStateOf(false) }
    var followScope by rememberSaveable { mutableStateOf(false) }
    var explainOpen by rememberSaveable { mutableStateOf(false) }
    var pendingKind by rememberSaveable { mutableStateOf(FollowUpKinds.WHY) }
    var pendingQuestion by rememberSaveable { mutableStateOf("") }
    var followText by rememberSaveable { mutableStateOf("") }
    val followBusy by vm.followBusy.collectAsState()
    val followUps = s.followUps(wrong.id)
    var disputeOpen by rememberSaveable { mutableStateOf(false) }
    var statementEdit by rememberSaveable { mutableStateOf(meta.statement) }
    var errorTypes by rememberSaveable { mutableStateOf(meta.errorTypes) }
    var baseDifficulty by rememberSaveable { mutableIntStateOf(meta.baseDifficulty) }
    var personalDifficulty by rememberSaveable { mutableIntStateOf(meta.personalDifficulty) }
    var method by rememberSaveable { mutableStateOf(meta.method) }
    var nodeChoice by rememberSaveable { mutableStateOf(meta.nodeId) }
    // 2026-11-02（A08 复核）：编辑框里是**用户自己写的订正**。
    // 小测错题的 solution 是题面快照（内部 JSON），不能灌进编辑框；用户订正独立存在 meta.userAnswer。
    var answerEdit by rememberSaveable { mutableStateOf(meta.userAnswer.ifBlank { if (parseWrongSnapshot(wrong.solution) == null) wrong.solution else meta.aiAnswer }) }
    var userWork by rememberSaveable { mutableStateOf("") }
    val images = s.images.filter { it.id in meta.tags.map { t -> t.imageId } }

    PagePortal("wrong/bank-detail/"+RouteIds.encode(wrong.id),close) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    EntryBackButton(close)
                    Column(Modifier.weight(1f)) {
                        Text(s.nodes.find { it.id == wrong.nodeId }?.title ?: "错题", style = MaterialTheme.typography.titleLarge)
                        Text("${meta.sourceBook.ifBlank { "来源未记" }} · ${meta.sourceType.ifBlank { "未分类" }}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    EntryRow("wrong/detail/"+RouteIds.encode(wrong.id),title="原题 / 我的作答 / 订正",onOpen=LocalEntryNavigation.current?.open ?: {})
                    EntryRow("wrong/material/"+RouteIds.encode(wrong.id),title="回到基础材料",onOpen=LocalEntryNavigation.current?.open ?: {})
                    EntryRow("wrong/question-card/"+RouteIds.encode(wrong.id),title="整理成提问卡片",onOpen=LocalEntryNavigation.current?.open ?: {})
                    EntryRow("node/evidence/"+RouteIds.encode(wrong.nodeId),title="掌握度依据",onOpen=LocalEntryNavigation.current?.open ?: {})
                    EntryRow("wrong/repractice/"+RouteIds.encode(wrong.id),title="记录重新练习结果",onOpen=LocalEntryNavigation.current?.open ?: {})
                    Text(meta.statement.ifBlank { wrong.reason }.ifBlank { "（只有原图）" }, style = MaterialTheme.typography.titleMedium)
                    if (meta.originalRecognition.isNotBlank() && meta.originalRecognition != meta.statement) {
                        DetailDisclosure("最初识别/输入（保留原样）") { Text(meta.originalRecognition) }
                    }
                    if (images.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            images.forEach { img ->
                                val role = meta.tags.firstOrNull { it.imageId == img.id }?.role.orEmpty()
                                RoleThumb(vm, s, img.id, ImageRoles.label(role), 180, if (role == ImageRoles.ORIGINAL) CropRect.parse(meta.crop) else null)
                            }
                        }
                    }
                    SurfaceCard {
                        Text(WrongTags.pair(meta.baseDifficulty, meta.personalDifficulty), style = MaterialTheme.typography.labelLarge)
                        Text("错因：${WrongTags.errorTypesOf(wrong, meta).joinToString("、").ifBlank { "未分类" }}", style = MaterialTheme.typography.bodySmall)
                        if (meta.method.isNotBlank()) Text("方法：${meta.method}", style = MaterialTheme.typography.bodySmall)
                        if (meta.sourceLocator.isNotBlank()) Text("出处：${meta.sourceBook} ${meta.sourceLocator}", style = MaterialTheme.typography.bodySmall)
                        val tocTitle = s.nodes.find { it.id == wrong.nodeId }?.title.orEmpty()
                        s.tocLocate(meta.sourceBook, tocTitle)?.let { Text("目录定位：${it.chapter} ${it.title} · ${tocPageLabel(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                        if (meta.sharedGroup.isNotBlank()) {
                            Text("同组题：${if (meta.sharedMaterial.isBlank()) "同一页/材料" else meta.sharedMaterial}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Row {
                            TextButton({ editTags = !editTags }) { Text(if (editTags) "收起标签" else "更正标签") }
                            TextButton({ openTask(wrong.taskId) }) { Text("打开原记录") }
                            TextButton({ explainOpen = true }) { Text("我来讲这道题") }
                        }
                    }
                    if (meta.aiSuggestedMethod.isNotBlank() || meta.aiSuggestedErrorTypes.isNotEmpty() ||
                        meta.aiSuggestedKnowledgeIds.isNotEmpty() || meta.aiSuggestedBaseDifficulty > 0 ||
                        meta.aiSuggestedPersonalDifficulty > 0) {
                        SurfaceCard {
                            Text("AI 建议（未自动应用）", style = MaterialTheme.typography.titleMedium)
                            if (meta.aiSuggestedErrorTypes.isNotEmpty()) Text("错因建议：${meta.aiSuggestedErrorTypes.joinToString("、")}", style = MaterialTheme.typography.bodySmall)
                            if (meta.aiSuggestedBaseDifficulty > 0 || meta.aiSuggestedPersonalDifficulty > 0) {
                                Text("难度建议：题目 ${meta.aiSuggestedBaseDifficulty} · 个人 ${meta.aiSuggestedPersonalDifficulty}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (meta.aiSuggestedMethod.isNotBlank()) Text("方法建议：${meta.aiSuggestedMethod}", style = MaterialTheme.typography.bodySmall)
                            if (meta.aiSuggestedKnowledgeIds.isNotEmpty()) {
                                Text("知识点候选（点选后才能改归属）：", style = MaterialTheme.typography.bodySmall)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    meta.aiSuggestedKnowledgeIds.forEach { id ->
                                        val title = s.nodes.find { it.id == id }?.title ?: id
                                        FilterChip(nodeChoice == id, { nodeChoice = id }, label = { Text(title) })
                                    }
                                }
                            }
                            Text("置信度 ${"%.2f".format(meta.aiConfidence)}；置信度高也不代表已掌握，不会改成绩或归档。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton({
                                errorTypes = meta.aiSuggestedErrorTypes.ifEmpty { errorTypes }
                                if (meta.aiSuggestedBaseDifficulty > 0) baseDifficulty = meta.aiSuggestedBaseDifficulty
                                if (meta.aiSuggestedPersonalDifficulty > 0) personalDifficulty = meta.aiSuggestedPersonalDifficulty
                                if (meta.aiSuggestedMethod.isNotBlank()) method = meta.aiSuggestedMethod
                                editTags = true
                            }) { Text("把建议带入下方更正") }
                        }
                    }
                    if (editTags) SurfaceCard {
                        OutlinedTextField(statementEdit, { statementEdit = it }, Modifier.fillMaxWidth(), label = { Text("校正题干") }, minLines = 2)
                        Text("错因", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WrongTags.errorTypes.forEach { type ->
                                FilterChip(type in errorTypes, { errorTypes = errorTypes.toggle(type) }, label = { Text(type) })
                            }
                        }
                        Text("题目难度 / 个人难度", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (0..5).forEach { value -> FilterChip(baseDifficulty == value, { baseDifficulty = value }, label = { Text("题$value") }) }
                            (0..5).forEach { value -> FilterChip(personalDifficulty == value, { personalDifficulty = value }, label = { Text("我$value") }) }
                        }
                        Field("题型/方法", method, { method = it })
                        OutlinedTextField(answerEdit, { answerEdit = it }, Modifier.fillMaxWidth(), label = { Text("参考答案/订正") }, minLines = 2)
                        TextButton({
                            // 2026-11-02（A08）：参考答案/订正也要传给保存回调，否则改了不会落库。
                            vm.confirmWrongClassification(wrong.id, nodeChoice, errorTypes, baseDifficulty, personalDifficulty, method, statementEdit, answerEdit) {
                                editTags = false
                            }
                        }) { Text("保存更正") }
                        if (meta.originalRecognition.isNotBlank() && meta.originalRecognition != statementEdit &&
                            meta.originalRecognition.length <= 30 && statementEdit.length <= 30
                        ) {
                            TextButton({
                                vm.act("已把这次校正加入纠错词典；原始识别保留") {
                                    vm.repo.saveCorrection(meta.originalRecognition, statementEdit, "term")
                                }
                            }) { Text("把这次校正加入纠错词典") }
                        }
                    }
                    SurfaceCard {
                        Text("掌握进度", style = MaterialTheme.typography.titleMedium)
                        Text(progress.reason)
                        Text("连续有效 ${progress.consecutive} 次 · 涉及 ${progress.distinctDays} 个日期 · 规则${if (progress.ruleActive) "已启用" else "未启用"}", style = MaterialTheme.typography.bodySmall)
                        if (events.isNotEmpty()) {
                            DetailDisclosure("这次题的作答历史（${events.size}）") {
                                events.takeLast(12).reversed().forEach { e ->
                                    Text(
                                        "${e.date} · ${when (e.kind) {
                                            WrongEvent.ATTEMPT -> if (e.source == "self") "自评" else "作答"
                                            WrongEvent.ARCHIVE -> "归档"
                                            WrongEvent.RESTORE -> "移回未会"
                                            WrongEvent.DISPUTE -> "争议"
                                            else -> e.kind
                                        }} ${if (e.correct) "答对" else "答错"}${if (e.usedHint) " · 用了提示" else ""}${if (e.guessed) " · 蒙对" else ""} · ${if (effectiveWrongEvent(e, s.wrongRule())) "有效" else "不计入"}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            // 2026-11-02（A04）：这四个按钮只记用户自述，不收选项，
                            // 因此按**自评**记录，并且同一天同一题只记一次，不能靠连点刷连续次数。
                            val manualKey = "manual:${wrong.id}:${LocalDate.now()}"
                            TextButton({ vm.reviewWrong(wrong.id, true, source = "self", attemptKey = "$manualKey:right") }) { Text("这次独立答对（自评）") }
                            TextButton({ vm.reviewWrong(wrong.id, false, source = "self", attemptKey = "$manualKey:wrong") }) { Text("这次答错") }
                            TextButton({ vm.reviewWrong(wrong.id, true, usedHint = true, source = "self", attemptKey = "$manualKey:hint") }) { Text("用了提示后答对") }
                            TextButton({ vm.reviewWrong(wrong.id, true, guessed = true, source = "self", attemptKey = "$manualKey:guess") }) { Text("蒙对") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton({
                                vm.act {
                                    val decision = vm.repo.setWrongArchived(wrong.id, !(meta.archived || wrong.resolved))
                                    if (decision.reason.isNotBlank()) vm.message.value = decision.reason
                                }
                            }) { Text(if (meta.archived || wrong.resolved) "移回未会" else "标为已会") }
                            TextButton({ disputeOpen = true }) { Text(if (meta.pausedForDispute) "核实争议" else "标记争议") }
                        }
                    }
                    SurfaceCard {
                        Text("AI 指出的问题（先看问题，再看答案）", style = MaterialTheme.typography.titleMedium)
                        Text(AiRequestMachine.describe(ai), style = MaterialTheme.typography.bodySmall)
                        if (ai?.status == AiRequestState.RUNNING) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            TextButton({ vm.cancelAi(wrong.id) }) { Text("取消这次请求") }
                        }
                        if (ai?.status == AiRequestState.UNKNOWN) {
                            Text("超时或服务端结果未知：可能已经执行并计费。确认后才会允许再次发送。", color = MaterialTheme.colorScheme.error)
                            TextButton({ vm.acknowledgeUnknownAi(wrong.id) }) { Text("我确认上次结果未知") }
                        }
                        if (meta.aiIssue.isNotBlank()) {
                            Text("问题：${meta.aiIssue}")
                            Text("依据：${meta.aiBasis}", style = MaterialTheme.typography.bodySmall)
                            if (meta.aiNeeds.isNotEmpty()) Text("还需要确认：${meta.aiNeeds.joinToString("；")}", style = MaterialTheme.typography.bodySmall)
                            if (meta.aiUnclear.isNotEmpty()) Text("看不清/不确定：${meta.aiUnclear.joinToString("；")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            if (meta.aiHint.isNotBlank()) DetailDisclosure("提示") { Text(meta.aiHint) }
                            if (meta.aiSteps.isNotBlank()) DetailDisclosure("关键步骤") { Text(meta.aiSteps) }
                            if (meta.aiAnswer.isNotBlank()) DetailDisclosure("完整答案") { Text(meta.aiAnswer) }
                        }
                        OutlinedTextField(userWork, { userWork = it }, Modifier.fillMaxWidth(), label = { Text("我的思路/作答（可留空；留空时不会编造你错在哪一步）") }, minLines = 2)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton({
                                if (!vm.hasAiKey()) { onOpenAiSettings(); return@TextButton }
                                wantFull = false; scopeOpen = true
                            }, enabled = ai?.status != AiRequestState.RUNNING) { Text("只指出问题") }
                            TextButton({
                                if (!vm.hasAiKey()) { onOpenAiSettings(); return@TextButton }
                                wantFull = true; scopeOpen = true
                            }, enabled = ai?.status != AiRequestState.RUNNING) { Text("并展开答案") }
                            TextButton({ onOpenAiSettings() }) { Text("AI 与 DeepSeek 设置") }
                            TextButton({ onAskAi(wrong.id) }) { Text("继续问 AI（多轮）") }
                        }
                        Text("AI 建议可更正，不会直接改成绩、书签、掌握状态、计划或删除记录。", style = MaterialTheme.typography.labelSmall)
                    }
                    SurfaceCard {
                        Text("快捷追问（只带这道题的必要上下文）", style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(FollowUpKinds.WHY, FollowUpKinds.CONDITION, FollowUpKinds.REPHRASE).forEach { k ->
                                TextButton({
                                    if (!vm.hasAiKey()) { onOpenAiSettings(); return@TextButton }
                                    pendingKind = k
                                    pendingQuestion = FollowUpPrompt.defaultQuestion(k)
                                    followScope = true
                                }, enabled = !followBusy.contains(wrong.id)) { Text(FollowUpKinds.label(k)) }
                            }
                        }
                        OutlinedTextField(followText, { followText = it }, Modifier.fillMaxWidth(), label = { Text("自己问（可选）") }, minLines = 2)
                        TextButton({
                            if (followText.isBlank()) return@TextButton
                            if (!vm.hasAiKey()) { onOpenAiSettings(); return@TextButton }
                            pendingKind = FollowUpKinds.CUSTOM
                            pendingQuestion = followText
                            followScope = true
                        }, enabled = followText.isNotBlank() && !followBusy.contains(wrong.id)) { Text("发送这个问题") }
                        if (followBusy.contains(wrong.id)) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (followUps.isNotEmpty()) {
                            followUps.take(4).forEach { rec ->
                                Text("${FollowUpKinds.label(rec.kind)} · ${rec.question.take(80)}", style = MaterialTheme.typography.labelLarge)
                                if (rec.status == "failed") Text("失败：${rec.error}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                else DetailDisclosure("回答（参考，不是判分）") {
                                    Text(rec.answer)
                                    Text("输入 ${rec.inputTokens} / 输出 ${rec.outputTokens} tokens" + if (rec.model.isBlank()) "" else " · ${rec.model}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        Text("只发送本题题干、订正、已有问题和这次追问；不附带整本书、任务笔记或无关历史。回答不改掌握状态。", style = MaterialTheme.typography.labelSmall)
                    }
                    if (meta.disputeHistory.isNotEmpty()) {
                        SurfaceCard {
                            Text("争议记录", style = MaterialTheme.typography.titleMedium)
                            meta.disputeHistory.reversed().forEach { d ->
                                Text("${if (d.open) "处理中" else "已核实"} · ${d.target}：${d.reason}", style = MaterialTheme.typography.bodySmall)
                                if (d.resolution.isNotBlank()) Text("结论：${d.resolution}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
    if (scopeOpen) {
        val imageCount = meta.roles(ImageRoles.ORIGINAL).size + meta.roles(ImageRoles.CORRECTION).size
        AlertDialog(
            onDismissRequest = { scopeOpen = false },
            title = { Text("发送前确认") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("服务：DeepSeek · https://api.deepseek.com · ${AiWire.DEFAULT_MODEL}")
                    Text(AiWire.scopeDescription(imageCount, meta.statement.length))
                    Text("请求通过设备网络直接发出；本项目没有自建后端，也没有服务端删除/零留存的承诺。", style = MaterialTheme.typography.bodySmall)
                    if (imageCount > 0) Text("图片会以 base64 发送；单张不超过 32MiB。", style = MaterialTheme.typography.bodySmall)
                    Text("失败会保留本地原稿；超时后不会自动重发。", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton({
                    scopeOpen = false
                    vm.analyzeWrong(wrong.id, wantFull, userWork = userWork, statementOverride = meta.statement, correctionOverride = answerEdit, includeImages = imageCount > 0)
                }) { Text("发送分析") }
            },
            dismissButton = { TextButton({ scopeOpen = false }) { Text("取消") } }
        )
    }
    if (followScope) {
        AlertDialog(
            onDismissRequest = { followScope = false },
            title = { Text("发送追问前确认") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("服务：DeepSeek · https://api.deepseek.com · ${AiWire.DEFAULT_MODEL}", style = MaterialTheme.typography.bodySmall)
                    Text("将发送：本题题干 ${meta.statement.length} 字、订正 ${wrong.solution.length} 字、已有问题/依据 ${(meta.aiIssue + meta.aiBasis).length} 字，以及下面这个问题。图片不会随追问发送。", style = MaterialTheme.typography.bodySmall)
                    Text("回答是参考，不是判分；超时/失败不会自动重发。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(pendingQuestion, { pendingQuestion = it }, Modifier.fillMaxWidth(), label = { Text("这次要问的") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton({
                    if (pendingQuestion.isBlank()) return@TextButton
                    followScope = false
                    vm.askFollowUp(wrong.id, pendingKind, pendingQuestion) { }
                }, enabled = !followBusy.contains(wrong.id)) { Text("发送追问") }
            },
            dismissButton = { TextButton({ followScope = false }) { Text("取消") } }
        )
    }

    if (disputeOpen) DisputeDialog(vm, wrong, meta) { disputeOpen = false }
    if (explainOpen) ExplainDialog(vm, s, wrong, meta) { explainOpen = false }
}

@Composable
private fun KeyDialog(vm: StudyViewModel, close: () -> Unit) {
    var key by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("本机 AI 密钥") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("密钥用 Android Keystore 加密后只保存在本机，不进入学习 ZIP、源码或日志，也不会上传。换机或恢复出厂后需要重新填写。", style = MaterialTheme.typography.bodySmall)
                Text("请自己到 DeepSeek 开放平台创建密钥；不要把它贴到聊天或提交到 Git。", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("API Key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Row {
                    TextButton({ vm.saveAiKey(key); key = ""; close() }, enabled = key.trim().length >= 8) { Text("保存到本机") }
                    if (vm.hasAiKey()) TextButton({ vm.clearAiKey(); close() }) { Text("移除") }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("关闭") } }
    )
}

@Composable
fun DisputeDialog(vm: StudyViewModel, wrong: WrongQuestion, meta: WrongMeta, close: () -> Unit) {
    PagePortal("wrong/dispute/"+RouteIds.encode(wrong.id),close) {
    var target by rememberSaveable { mutableStateOf("题干") }
    var reason by rememberSaveable { mutableStateOf("") }
    var resolution by rememberSaveable { mutableStateOf("") }
    val open = meta.pausedForDispute
    EntryForm(
        onDismissRequest = close,
        title = { Text(if (open) "核实争议" else "标记题目争议") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("争议期间暂停随机抽取与掌握判断；不会算已会，也不会删除记录。", style = MaterialTheme.typography.bodySmall)
                if (!open) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("题干", "答案", "AI分析").forEach { t -> FilterChip(target == t, { target = t }, label = { Text(t) }) }
                    }
                    OutlinedTextField(reason, { reason = it }, Modifier.fillMaxWidth(), label = { Text("争议点") }, minLines = 2)
                } else {
                    Text("当前争议：${meta.disputed?.target} · ${meta.disputed?.reason}", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(resolution, { resolution = it }, Modifier.fillMaxWidth(), label = { Text("核实结论（可更正）") }, minLines = 2)
                }
            }
        },
        confirmButton = {
            TextButton({
                if (open) { if (resolution.isNotBlank()) { vm.act("争议已核实") { vm.repo.resolveWrongDispute(wrong.id, resolution) }; close() } }
                else if (reason.isNotBlank()) { vm.act("已标记争议并暂停抽取") { vm.repo.openWrongDispute(wrong.id, target, reason) }; close() }
            }) { Text(if (open) "保存结论并恢复" else "标记争议") }
        },
        dismissButton = { TextButton(close) { Text("取消") } }
    )
    }
}

@Composable
fun WrongRuleDialog(vm: StudyViewModel, rule: WrongRuleSettings, close: () -> Unit) {
    PagePortal("wrong/rules",close) {
    var enabled by rememberSaveable { mutableStateOf(rule.autoArchive) }
    var consecutive by rememberSaveable { mutableIntStateOf(rule.consecutive) }
    var distinctDays by rememberSaveable { mutableStateOf(rule.distinctDays) }
    var allowSelf by rememberSaveable { mutableStateOf(rule.allowSelfReport) }
    var resetOnHint by rememberSaveable { mutableStateOf(rule.resetOnHint) }
    EntryForm(
        onDismissRequest = close,
        title = { Text("错题自动归档规则") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("清单里的“3 次、不同日期”只是建议，不是已经批准的算法。只有你在这里确认后才启用自动归档。", style = MaterialTheme.typography.bodySmall)
                Text("关闭时：连续有效答对只累计，题目始终留在随机池。", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(enabled, { enabled = it }); Text("启用自动移入已会")
                }
                Text("连续有效答对次数：$consecutive", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { value -> FilterChip(consecutive == value, { consecutive = value }, label = { Text("$value") }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(distinctDays, { distinctDays = it }); Text("要求来自不同日期")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(allowSelf, { allowSelf = it }); Text("纸书自评可计入（始终标自评来源）")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(resetOnHint, { resetOnHint = it }); Text("用了提示/看答案/蒙对会中断连续")
                }
                Text(
                    "答错归零；提示、看答案、蒙对不计入有效次数；同一次提交只记一次。" +
                        "题目已会只说明这道题达到条件，不等于整个知识点掌握。",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton({
                vm.act(if (enabled) "已按你确认的规则启用自动归档" else "已关闭自动归档") {
                    vm.repo.saveWrongRule(WrongRuleSettings(enabled, consecutive, distinctDays, allowSelf, resetOnHint))
                }
                close()
            }) { Text(if (enabled) "确认并启用" else "保存为关闭") }
        },
        dismissButton = { TextButton(close) { Text("取消") } }
    )
    }
}

@Composable
fun ReviewRoundDialog(vm: StudyViewModel, s: StudySnapshot, ids: List<String>, onClose: () -> Unit) {
    PagePortal("wrong/review/"+RouteIds.encode(ids.joinToString(",")),onClose) {
    val sessionKey = rememberSaveable { UUID.randomUUID().toString().take(8) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var usedHint by rememberSaveable { mutableStateOf(false) }
    var guessed by rememberSaveable { mutableStateOf(false) }
    var recorded by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var revealAnswer by rememberSaveable { mutableStateOf(false) }
    val id = ids.getOrNull(index)
    val wrong = id?.let { w -> s.wrong.find { it.id == w } }
    val meta = wrong?.let { s.wrongMeta(it.id) ?: s.synthesizedWrongMeta(it) }
    val finished = index >= ids.size

    EntryForm(
        onDismissRequest = onClose,
        title = { Text(if (finished) "这一轮结束" else "随机复习 ${index + 1} / ${ids.size}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (finished) {
                    Text("本轮记录了 ${recorded.size} 题。没有重复抽题，也没有用已会题补足。", style = MaterialTheme.typography.bodySmall)
                    Text("题目已会只说明达到约定条件，不等于整个知识点掌握。", style = MaterialTheme.typography.bodySmall)
                } else if (wrong != null && meta != null) {
                    Text(s.nodes.find { it.id == wrong.nodeId }?.title ?: "错题", style = MaterialTheme.typography.titleMedium)
                    Text("先自己作答。旧答案、订正和 AI 分析默认不展开。", style = MaterialTheme.typography.bodySmall)
                    meta.roles(ImageRoles.ORIGINAL).forEach { RoleThumb(vm, s, it, ImageRoles.label(ImageRoles.ORIGINAL), 220, CropRect.parse(meta.crop)) }
                    val node = s.nodes.find { it.id == wrong.nodeId }
                    Text(meta.statement.ifBlank { "（这道题只有原图，请按原图作答）" })
                    if (meta.statement.isBlank()) Text("原图里如果已经写了答案，请先遮住再作答；这里不会替你裁图。", style = MaterialTheme.typography.labelSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(usedHint, { usedHint = it }); Text("我用了提示/笔记")
                        Checkbox(guessed, { guessed = it }); Text("有蒙的成分")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (meta.paperBatchId.isBlank() && meta.sourceType != "纸书自评") {
                            // 2026-11-02（A04）：这一轮不收选项，判定只来自用户自述，
                            // 因此按**自评**记录；不能冒充客观判分去累计自动归档。
                            Button({
                                vm.reviewWrong(wrong.id, true, usedHint, false, guessed, source = "self", attemptKey = "round:$sessionKey:$index") {
                                    recorded = recorded + wrong.id; usedHint = false; guessed = false
                                }
                            }) { Text("这次做出来了（自评）") }
                            Button({
                                vm.reviewWrong(wrong.id, false, usedHint, false, guessed, source = "self", attemptKey = "round:$sessionKey:$index") {
                                    recorded = recorded + wrong.id; usedHint = false; guessed = false
                                }
                            }) { Text("这次没做出来（自评）") }
                        } else {
                            Text("这道题来自纸书自评：只记自评，不冒充客观判分。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    TextButton({ vm.reviewWrong(wrong.id, true, true, true, false, source = "self", attemptKey = "paper:$sessionKey:$index") { recorded = recorded + wrong.id } }) { Text("纸书自评：这题做出来了（不算客观答对）") }
                    TextButton({ vm.reviewWrong(wrong.id, false, false, false, false, source = "self", attemptKey = "paper:$sessionKey:$index:no") { recorded = recorded + wrong.id } }) { Text("纸书自评：这次还没做出来") }
                    if (recorded.contains(wrong.id)) {
                        DetailDisclosure("记录之后再看旧订正/AI 分析") {
                            if (meta.aiIssue.isNotBlank()) {
                                Text("AI 问题：${meta.aiIssue}")
                                Text("依据：${meta.aiBasis}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (meta.aiAnswer.isNotBlank()) Text(meta.aiAnswer) else if (meta.userAnswer.isNotBlank()) Text(meta.userAnswer) else if (wrong.solution.isNotBlank()) Text(wrong.solution)
                        }
                    } else Text("先记录这次结果，再看旧订正和 AI 分析；不提前泄答案。", style = MaterialTheme.typography.labelSmall)
                    if (s.wrongRule().active) Text("当前规则：${s.wrongRule().summary}", style = MaterialTheme.typography.labelSmall)
                } else {
                    Text("这道题已不在记录里。")
                }
            }
        },
        confirmButton = {
            if (finished) TextButton(onClose) { Text("完成") }
            // 2026-11-02（A04）：记录之后这一题进入订正区，由用户自己决定何时下一题；
            // 没记录时才是"跳过这题"。
            else TextButton({ if (index + 1 < ids.size) { index++; revealAnswer = false } else index = ids.size }) {
                Text(if (wrong != null && recorded.contains(wrong.id)) "下一题" else "跳过这题")
            }
        },
        dismissButton = { TextButton(onClose) { Text("结束本轮") } }
    )
    }
}
