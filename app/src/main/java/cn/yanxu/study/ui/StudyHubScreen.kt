package cn.yanxu.study.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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

@Composable
fun StudyHubScreen(
    vm: StudyViewModel,
    s: StudySnapshot,
    initialTab: Int,
    openTask: (String) -> Unit,
    onAskAi: (String, String, Int) -> Unit = { _, _, _ -> },
    back: () -> Unit
) {
    var tab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 5)) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
            Column(Modifier.weight(1f)) {
                Text("学习工具", style = MaterialTheme.typography.titleLarge)
                Text("搜索、卡片、书架、里程碑、用书与本地工具", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ScrollableTabRow(tab, edgePadding = 12.dp, containerColor = MaterialTheme.colorScheme.background, divider = {}) {
            listOf("搜索", "概念卡", "书架", "里程碑", "今日用书", "工具").forEachIndexed { i, title ->
                Tab(tab == i, { tab = i }, text = { Text(title) })
            }
        }
        PageContent(tab, Modifier.weight(1f).fillMaxWidth()) { page ->
            when (page) {
                0 -> SearchTab(vm, s, openTask, onAskAi)
                1 -> ConceptCardsTab(vm, s)
                2 -> BookshelfTab(vm, s, openTask)
                3 -> MilestonesTab(s, openTask)
                4 -> TodayBooksTab(s, openTask)
                else -> StudyToolsTab(vm)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 搜索
// ---------------------------------------------------------------------------

@Composable
private fun SearchTab(vm: StudyViewModel, s: StudySnapshot, openTask: (String) -> Unit, onAskAi: (String, String, Int) -> Unit = { _, _, _ -> }) {
    var query by rememberSaveable { mutableStateOf("") }
    var detailCard by remember { mutableStateOf<ConceptCard?>(null) }
    var detailWrong by remember { mutableStateOf<WrongQuestion?>(null) }
    var detailReflection by remember { mutableStateOf<DailyReflection?>(null) }
    var materialOpen by rememberSaveable { mutableStateOf(false) }
    val hits = remember(query, s.tasks, s.versions, s.wrong, s.images, s.reflections) {
        if (query.isBlank()) emptyList() else s.searchAll(query)
    }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Field("搜索任务、笔记、书签、照片说明、错题、复盘、概念卡", query, { query = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (query.isNotBlank()) TextButton({ query = "" }) { Text("清除") }
                TextButton({ materialOpen = true }) { Text("资料内查找") }
                Text("只搜本机已有记录；照片/扫描页没有文本层时不会猜位置。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (query.isNotBlank() && hits.isEmpty()) item {
            SurfaceCard {
                Text("没有匹配的记录", style = MaterialTheme.typography.titleMedium)
                Text("换一个更短的关键词，或清除搜索。没有为了凑结果跨出已有记录。", style = MaterialTheme.typography.bodySmall)
            }
        }
        items(hits, key = { it.kind + "|" + it.title + "|" + it.taskId + "|" + it.cardId + "|" + it.wrongId }) { hit ->
            SurfaceCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
                        Text(hit.kind, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
                    }
                    if (hit.taskId != null) TextButton({ openTask(hit.taskId) }) { Text("打开原记录") }
                }
                Text(hit.title, style = MaterialTheme.typography.titleMedium)
                if (hit.snippet.isNotBlank()) Text(hit.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 4)
                when (hit.kind) {
                    "概念卡" -> TextButton({
                        detailCard = hit.cardId?.let { id -> s.conceptCards().find { it.id == id } }
                    }) { Text("查看完整卡片") }
                    "错题" -> TextButton({
                        detailWrong = hit.wrongId?.let { id -> s.wrong.find { it.id == id } }
                    }) { Text("查看错题对照") }
                    "复盘" -> TextButton({
                        detailReflection = s.reflections.find { it.date == hit.title }
                    }) { Text("查看完整复盘") }
                }
            }
        }
    }
    detailCard?.let { card -> ConceptCardDetail(card) { detailCard = null } }
    detailWrong?.let { wrong -> WrongDetailDialog(vm, s, wrong, { detailWrong = null }, openTask) }
    detailReflection?.let { r ->
        AlertDialog({ detailReflection = null }, title = { Text("复盘 · ${r.date}") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("理解：${r.understanding}")
                Text("困难：${r.difficulty}")
                Text("调整：${r.adjustment}")
                Text("精力：${r.energy} / 5")
            }
        }, confirmButton = { TextButton({ detailReflection = null }) { Text("关闭") } })
    }
    if(materialOpen)MaterialSearchDialog(vm,s,{materialOpen=false},openTask,onAskAi)
}

// ---------------------------------------------------------------------------
// C17 概念卡
// ---------------------------------------------------------------------------

@Composable
private fun ConceptCardsTab(vm: StudyViewModel, s: StudySnapshot) {
    val cards = s.conceptCards()
    var editing by remember { mutableStateOf<ConceptCard?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ConceptCard?>(null) }
    var filter by rememberSaveable { mutableStateOf("") }
    // W02：聊天结果携带的概念卡 ID，进概念卡 tab 时直接打开详情/编辑。
    val pendingFocus by vm.pendingFocus.collectAsState()
    var focusMissing by remember { mutableStateOf(false) }
    LaunchedEffect(pendingFocus) {
        val pf = pendingFocus
        if (pf?.kind == "note") {
            val card = cards.firstOrNull { it.id == pf.id }
            vm.consumeFocus()
            if (card != null) editing = card else focusMissing = true
        }
    }
    val visible = cards.filter {
        filter.isBlank() || (it.title + it.explanation + it.example + it.confusion).contains(filter, ignoreCase = true)
    }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("自己的解释、例子和易混点", style = MaterialTheme.typography.titleMedium)
            Text("保存失败会保留输入；卡片进入现有 ZIP 备份，不会默认生成复习任务。", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ adding = true }) { Text("新建卡片") }
                if (filter.isNotBlank()) TextButton({ filter = "" }) { Text("清除筛选") }
            }
            Field("筛选卡片", filter, { filter = it })
        }
        if (visible.isEmpty()) item { SurfaceCard { Text(if (cards.isEmpty()) "还没有个人概念卡。" else "没有匹配的卡片。") } }
        items(visible, key = { it.id }) { card ->
            SurfaceCard {
                Text(card.title, style = MaterialTheme.typography.titleMedium)
                s.nodes.find { it.id == card.nodeId }?.let { Text(it.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                if (card.explanation.isNotBlank()) Text("解释：${card.explanation}", style = MaterialTheme.typography.bodySmall, maxLines = 3)
                if (card.example.isNotBlank()) Text("例子：${card.example}", style = MaterialTheme.typography.bodySmall, maxLines = 3)
                if (card.confusion.isNotBlank()) Text("易混：${card.confusion}", style = MaterialTheme.typography.bodySmall, maxLines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ editing = card }) { Text("编辑") }
                    TextButton({ deleting = card }) { Text("删除") }
                }
            }
        }
    }
    if (adding || editing != null) ConceptCardEditor(vm, s, editing) { adding = false; editing = null }
    // W02：目标概念卡已被删除/撤回时如实说明，不静默开同名其它卡片。
    if (focusMissing) {
        AlertDialog(
            onDismissRequest = { focusMissing = false },
            title = { Text("这张概念卡已经不在了") },
            text = { Text("它可能已被删除或撤回。下面仍是现有的概念卡。") },
            confirmButton = { TextButton({ focusMissing = false }) { Text("知道了") } }
        )
    }
    deleting?.let { card ->
        Confirm("删除这张概念卡？", "只删除你自己写的这张卡；不会改任务、错题或掌握度。", { deleting = null }, {
            vm.actResult({ vm.repo.dao.deleteVersion("concept-card:${card.id}") }) { err ->
                if (err == null) vm.message.value = "概念卡已删除" else vm.message.value = err
            }
            deleting = null
        })
    }
}

@Composable
private fun ConceptCardDetail(card: ConceptCard, close: () -> Unit) {
    AlertDialog(
        close,
        title = { Text(card.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (card.explanation.isNotBlank()) Text("解释\n${card.explanation}")
                if (card.example.isNotBlank()) Text("例子\n${card.example}")
                if (card.confusion.isNotBlank()) Text("易混点\n${card.confusion}")
                if (card.nodeId.isNotBlank()) Text("关联知识点：${card.nodeId}", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(close) { Text("关闭") } }
    )
}

@Composable
private fun ConceptCardEditor(vm: StudyViewModel, s: StudySnapshot, existing: ConceptCard?, close: () -> Unit) {
    val key = existing?.id ?: "new"
    var title by rememberSaveable(key) { mutableStateOf(existing?.title.orEmpty()) }
    var explanation by rememberSaveable(key) { mutableStateOf(existing?.explanation.orEmpty()) }
    var example by rememberSaveable(key) { mutableStateOf(existing?.example.orEmpty()) }
    var confusion by rememberSaveable(key) { mutableStateOf(existing?.confusion.orEmpty()) }
    var nodeId by rememberSaveable(key) { mutableStateOf(existing?.nodeId.orEmpty()) }
    var nodeQuery by rememberSaveable(key) { mutableStateOf("") }
    var error by rememberSaveable(key) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val matches = if (nodeQuery.isBlank()) emptyList() else s.nodes.filter {
        it.title.contains(nodeQuery, ignoreCase = true) || it.chapter.contains(nodeQuery, ignoreCase = true)
    }.take(6)
    AlertDialog(
        close,
        title = { Text(if (existing == null) "新建概念卡" else "编辑概念卡") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("标题（必填）", title, { title = it })
                Field("我的解释", explanation, { explanation = it }, single = false)
                Field("我的例子", example, { example = it }, single = false)
                Field("易混点 / 与什么区分", confusion, { confusion = it }, single = false)
                Text("关联现有知识点（可选）", style = MaterialTheme.typography.labelLarge)
                if (nodeId.isNotBlank()) Text("已关联：${s.nodes.find { it.id == nodeId }?.title ?: nodeId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Field("搜索知识点", nodeQuery, { nodeQuery = it })
                matches.forEach { node ->
                    TextButton({ nodeId = node.id; nodeQuery = "" }) { Text(node.title) }
                }
                if (nodeId.isNotBlank()) TextButton({ nodeId = "" }) { Text("取消关联") }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({
                if (title.isBlank()) { error = "标题不能为空"; return@TextButton }
                saving = true; error = ""
                val now = System.currentTimeMillis()
                val card = ConceptCard(
                    id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                    title = title.trim(),
                    explanation = explanation.trim(),
                    example = example.trim(),
                    confusion = confusion.trim(),
                    nodeId = nodeId,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now
                )
                vm.actResult({ vm.repo.putRecord("concept-card:${card.id}", card) }) { err ->
                    saving = false
                    if (err == null) close() else error = err
                }
            }, enabled = !saving) { Text(if (saving) "保存中" else "保存") }
        },
        dismissButton = { TextButton(close) { Text("取消") } }
    )
}

// ---------------------------------------------------------------------------
// C51 书架
// ---------------------------------------------------------------------------

@Composable
private fun BookshelfTab(vm: StudyViewModel, s: StudySnapshot, openTask: (String) -> Unit) {
    val books = s.shelfBooks()
    var tocOpen by rememberSaveable { mutableStateOf(false) }
    var tocBook by rememberSaveable { mutableStateOf("") }
    var tocEdition by rememberSaveable { mutableStateOf("") }
    // W02：聊天携带的书签 nodeId 进来后展开该书目录/进度；不能解析时不强行打开。
    val pendingFocus by vm.pendingFocus.collectAsState()
    LaunchedEffect(pendingFocus) {
        val pf = pendingFocus
        if (pf?.kind == "bookmark") {
            val nodeId = pf.id
            vm.consumeFocus()
            // 书签对应的是节点，不是概念卡；优先按节点找书，没有时再消费。
            val book = books.firstOrNull { b -> b.nodes.any { it.nodeId == nodeId } } ?: books.firstOrNull()
            if (book != null) {
                tocBook = book.book
                tocEdition = book.edition
                tocOpen = true
            }
        }
    }
    val tocs = s.bookTocs()
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("我的书架进度", style = MaterialTheme.typography.titleMedium)
            Text("按实际书籍汇总已有书签、练习和错题入口。读过、练过、客观验证分开显示；不编总页数，也不混用不同版本页码。", style = MaterialTheme.typography.bodySmall)
            Button({ tocBook = ""; tocEdition = ""; tocOpen = true }) { Text("教材目录索引") }
            Text("可拍封面/目录页做识别，再逐行校正；页码只保存已核实值。", style = MaterialTheme.typography.labelSmall)
        }
        if (tocs.isNotEmpty()) item { Text("已建目录", style = MaterialTheme.typography.titleSmall) }
        items(tocs, key = { "toc|" + it.book + "|" + it.edition }) { toc ->
            SurfaceCard {
                Text("${toc.book} · ${toc.edition}", style = MaterialTheme.typography.titleSmall)
                Text("${toc.entries.size} 行 · 照片 ${toc.sourcePhotoCount} 张（本机）", style = MaterialTheme.typography.labelSmall)
                toc.entries.take(4).forEach { e -> Text("${e.chapter} ${e.title} · ${tocPageLabel(e)}", style = MaterialTheme.typography.bodySmall) }
                TextButton({ tocBook = toc.book; tocEdition = toc.edition; tocOpen = true }) { Text("查看 / 校正") }
            }
        }
        if (books.isEmpty()) item { SurfaceCard { Text("还没有可汇总的书架记录。完成一次带书名的任务后会出现。") } }
        items(books, key = { it.book + "|" + it.edition }) { book ->
            SurfaceCard {
                Text(book.book, style = MaterialTheme.typography.titleMedium)
                if (book.edition.isNotBlank()) Text("版本：${book.edition}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("读过 ${book.readCount} 个知识点 · 练过 ${book.practiceCount} 次 · 客观验证 ${book.verifiedCount} 个知识点 · 未解决错题 ${book.wrongCount}", style = MaterialTheme.typography.bodySmall)
                DetailDisclosure("查看这本书里的知识点") {
                    book.nodes.forEach { node ->
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(node.title, style = MaterialTheme.typography.bodyMedium)
                            val where = listOf(node.section, node.locator).filter { it.isNotBlank() }.joinToString(" · ")
                            if (where.isNotBlank()) Text(where, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text("读过 ${if (node.read) "有记录" else "未记录"} · 练习 ${node.practiceCount} 次 · 客观验证 ${node.verifiedCount} 次", style = MaterialTheme.typography.labelSmall)
                            node.latestTaskId?.let { id -> TextButton({ openTask(id) }) { Text("打开最近任务") } }
                        }
                    }
                }
                Text("这里只汇总已有记录，不显示没排下的内容，也不把书签当成掌握。", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    if(tocOpen)BookTocDialog(vm,s,tocBook,tocEdition){tocOpen=false}
}

// ---------------------------------------------------------------------------
// C18 里程碑
// ---------------------------------------------------------------------------

@Composable
private fun MilestonesTab(s: StudySnapshot, openTask: (String) -> Unit) {
    val all = s.milestoneNodes()
    var subject by rememberSaveable { mutableStateOf("all") }
    val rows = if (subject == "all") all else all.filter { it.subject == subject }
    var detail by remember { mutableStateOf<MilestoneNode?>(null) }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("阶段里程碑", style = MaterialTheme.typography.titleMedium)
            Text("读过、练过、客观验证分别呈现，不合成一个百分比。这里的“验证”只指真实客观作答，不等于整章掌握。", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("读过 ${all.count { it.read }}", style = MaterialTheme.typography.labelMedium)
                Text("练过 ${all.count { it.practiced }}", style = MaterialTheme.typography.labelMedium)
                Text("客观验证 ${all.count { it.verified }}", style = MaterialTheme.typography.labelMedium)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(subject == "all", { subject = "all" }, label = { Text("全部") })
                subjectNames.forEach { (id, name) -> FilterChip(subject == id, { subject = id }, label = { Text(name) }) }
            }
        }
        if (rows.isEmpty()) item { SurfaceCard { Text("当前筛选下还没有读过/练过/验证过的知识点。") } }
        items(rows, key = { it.nodeId }) { row ->
            SurfaceCard {
                Text(row.title, style = MaterialTheme.typography.titleMedium)
                Text(subjectNames[row.subject] ?: row.subject, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text("读过：${if (row.read) row.readEvidence else "尚无记录"}", style = MaterialTheme.typography.bodySmall)
                Text("练过：${row.practiceEvidence}", style = MaterialTheme.typography.bodySmall)
                Text("客观验证：${row.verifyEvidence}", style = MaterialTheme.typography.bodySmall, color = if (row.verified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton({ detail = row }) { Text("查看依据") }
            }
        }
    }
    detail?.let { row ->
        AlertDialog({ detail = null }, title = { Text(row.title) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("读过：${if (row.read) row.readEvidence else "尚无记录"}")
                Text("练过：${row.practiceEvidence}")
                Text("客观验证：${row.verifyEvidence}")
                if (row.evidence.isEmpty()) Text("还没有实际作答记录；不编解释。", style = MaterialTheme.typography.bodySmall)
                row.evidence.take(12).forEach { e ->
                    Column(Modifier.fillMaxWidth()) {
                        Text("${e.date} · ${e.mode} · ${e.accuracy}% · ${e.independenceText}${if (e.objective) " · 客观" else " · 自评/非客观"}", style = MaterialTheme.typography.bodySmall)
                        Text(e.taskTitle, style = MaterialTheme.typography.labelSmall)
                        TextButton({ openTask(e.taskId) }) { Text("打开原记录") }
                    }
                }
            }
        }, confirmButton = { TextButton({ detail = null }) { Text("关闭") } })
    }
}

// ---------------------------------------------------------------------------
// C58 今日用书
// ---------------------------------------------------------------------------

@Composable
private fun TodayBooksTab(s: StudySnapshot, openTask: (String) -> Unit) {
    val today = LocalDate.now().toString()
    val books = s.todayBooks(today)
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("今日用书 · $today", style = MaterialTheme.typography.titleMedium)
            Text("从今天实际可执行的任务提取书册、章节和资料入口；去重后列出。不列未排下内容，勾选也不算学习完成。", style = MaterialTheme.typography.bodySmall)
        }
        if (books.isEmpty()) item { SurfaceCard { Text("今天没有可执行任务，或任务还没有记录书名。") } }
        items(books, key = { it.book + "|" + it.edition }) { book ->
            SurfaceCard {
                Text(book.book, style = MaterialTheme.typography.titleMedium)
                if (book.edition.isNotBlank()) Text("版本：${book.edition}", style = MaterialTheme.typography.labelSmall)
                if (book.locations.isNotEmpty()) Text(book.locations.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                if (book.read.isNotBlank()) Text("今天只读：${book.read}", style = MaterialTheme.typography.bodySmall)
                if (book.practice.isNotBlank()) Text("今天只做：${book.practice}", style = MaterialTheme.typography.bodySmall)
                book.taskIds.forEach { id -> TextButton({ openTask(id) }) { Text("打开对应任务") } }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// C61 内置学习工具
// ---------------------------------------------------------------------------

@Composable
private fun StudyToolsTab(vm: StudyViewModel) {
    var tool by rememberSaveable { mutableIntStateOf(0) }
    var formulaOpen by rememberSaveable { mutableStateOf(false) }
    fun used(source: String) { vm.act { vm.repo.recordActiveQuizAssistance(source) } }
    // 这两页打开即呈现推导/追踪结果；计算器和过程图在实际生成成功后记录。
    LaunchedEffect(tool) { if (tool == 3 || tool == 4) used(if (tool == 3) "高数直观图" else "C++ 追踪") }
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("本地学习工具", style = MaterialTheme.typography.titleMedium)
            Text("工具在本机运行。小测续答期间使用会记为辅助作答，客观得分不变。", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("四则计算", "进制换算", "单位换算", "高数图", "C++追踪", "计组计网图").forEachIndexed { i, label ->
                    FilterChip(tool == i, { tool = i }, label = { Text(label) })
                }
            }
            OutlinedButton({ used("公式速查"); formulaOpen = true }) { Text("打开公式速查") }
        }
        item {
            when (tool) {
                0 -> CalculatorPanel { used("计算器") }
                1 -> BaseConverterPanel { used("进制换算") }
                2 -> UnitConverterPanel { used("单位换算") }
                3 -> MathVisualPanel()
                4 -> CppTracePanel()
                else -> HardwareVisualPanel { used("计组计网过程图") }
            }
        }
    }
    if (formulaOpen) AlertDialog(
        onDismissRequest = { formulaOpen = false },
        title = { Text("公式定理条件速查") },
        text = { Box(Modifier.heightIn(max = 520.dp)) { FormulaPanel() } },
        confirmButton = { TextButton({ formulaOpen = false }) { Text("关闭") } }
    )
}

@Composable
private fun CalculatorPanel(onUsed: () -> Unit) {
    var expr by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    fun calculate() {
        error = ""; result = ""
        runCatching { StudyCalculator.evaluate(expr) }
            .onSuccess { result = StudyCalculator.format(it); onUsed() }
            .onFailure { error = it.message ?: "算式无法计算" }
    }
    SurfaceCard {
        Field("算式（支持 + − × ÷、括号、小数和负数）", expr, { expr = it })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("+", "-", "*", "/", "(", ")").forEach { symbol ->
                OutlinedButton({ expr += symbol }) { Text(symbol) }
            }
            OutlinedButton({ expr = expr.dropLast(1) }) { Text("退格") }
            OutlinedButton({ expr = ""; result = ""; error = "" }) { Text("清空") }
        }
        Button({ calculate() }, Modifier.fillMaxWidth()) { Text("计算") }
        if (result.isNotBlank()) Text("= $result", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        Text("除零、括号不闭合、空算式或无法识别的字符会直接说明，不返回一个猜的结果。", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun BaseConverterPanel(onUsed: () -> Unit) {
    var value by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableIntStateOf(10) }
    var to by rememberSaveable { mutableIntStateOf(2) }
    var result by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    SurfaceCard {
        Field("要换算的数", value, { value = it })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2, 8, 10, 16).forEach { base -> FilterChip(from == base, { from = base }, label = { Text("从 $base 进制") }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2, 8, 10, 16).forEach { base -> FilterChip(to == base, { to = base }, label = { Text("到 $base 进制") }) }
        }
        Button({
            error = ""; result = ""
            runCatching { StudyCalculator.convertBase(value, from, to) }
                .onSuccess { result = it; onUsed() }
                .onFailure { error = it.message ?: "无法换算" }
        }, Modifier.fillMaxWidth()) { Text("换算") }
        if (result.isNotBlank()) Text("= $result", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        Text("只做 2/8/10/16 进制整数换算；数字不符合所选进制时会明确报错。", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun UnitConverterPanel(onUsed: () -> Unit) {
    val categories = StudyCalculator.unitCategories()
    var category by rememberSaveable { mutableStateOf(categories.first()) }
    val names = StudyCalculator.unitNames(category)
    var from by rememberSaveable(category) { mutableStateOf(names.first()) }
    var to by rememberSaveable(category) { mutableStateOf(names.last()) }
    var value by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    SurfaceCard {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.forEach { c -> FilterChip(category == c, { category = c; from = StudyCalculator.unitNames(c).first(); to = StudyCalculator.unitNames(c).last(); result = ""; error = "" }, label = { Text(c) }) }
        }
        Field("数值", value, { value = it }, decimal = true)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            names.forEach { name -> FilterChip(from == name, { from = name }, label = { Text(name) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            names.forEach { name -> FilterChip(to == name, { to = name }, label = { Text(name) }) }
        }
        Button({
            error = ""; result = ""
            val number = value.trim().toDoubleOrNull()
            if (number == null) error = "请输入有效数值" else runCatching {
                StudyCalculator.convertUnit(number, category, from, to)
            }.onSuccess { result = StudyCalculator.format(it); onUsed() }.onFailure { error = it.message ?: "无法换算" }
        }, Modifier.fillMaxWidth()) { Text("换算") }
        if (result.isNotBlank()) Text("= $result", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        Text("只支持常见的长度、时间、数据和质量单位；同一类内换算，不混用。", style = MaterialTheme.typography.labelSmall)
    }
}
