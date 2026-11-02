package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

// ---------------------------------------------------------------------------
// F03 / C07 每日完成线与收工反馈
// ---------------------------------------------------------------------------

data class DailyLine(
    val date: String,
    val total: Int,
    val completed: Int,
    val pending: Int,
    val plannedMinutes: Int,
    val completedMinutes: Int,
    val actualMinutes: Long,
    val extraMinutes: Long,
    val reached: Boolean,
    val emptyDay: Boolean,
    val completedTasks: List<LearningTask>,
    val pendingTasks: List<LearningTask>
) {
    val titleText: String get() = when {
        emptyDay -> "今天没有排任务"
        reached -> "今天到这里就够了"
        completed == 0 -> "今天还没开始"
        else -> "今天还在进行"
    }
    val lineText: String get() = when {
        emptyDay -> "这一天没有排上学习任务，不计完成量，也不记成已经做完。"
        reached -> "今天排了 $total 项，已经全部完成；到这里就可以结束。"
        completed == 0 -> {
            val next = pendingTasks.firstOrNull()?.let { "下一步：${it.title}。" }.orEmpty()
            "今天排了 $total 项，还没开始；还剩 $pending 项。$next"
        }
        else -> {
            val next = pendingTasks.firstOrNull()?.let { "下一步：${it.title}。" }.orEmpty()
            "今天排了 $total 项，正在进行；已完成 $completed 项，还剩 $pending 项。$next"
        }
    }
}

/**
 * 只统计当天真实排上、仍在当前计划内、未标记延期的任务。
 * 延期父任务、隐藏/超出当前一轮的内容、额外自学都不进入完成线，也不会自动加码。
 */
fun StudySnapshot.dailyLine(date: String): DailyLine {
    val rows = tasks.filter { t ->
        t.date == date && shownInCurrentPlan(t) && t.status != "已延期" &&
            identity(t).origin != "superseded"
    }.distinctBy { it.id }
    val completed = rows.filter { it.finished() }
    val pending = rows.filter { !it.finished() }
    val ids = rows.map { it.id }.toSet()
    val actual = sessions.filter { it.date == date }.sumOf { it.seconds } / 60
    val extra = sessions.filter { it.date == date && it.taskId !in ids }.sumOf { it.seconds } / 60
    return DailyLine(
        date = date,
        total = rows.size,
        completed = completed.size,
        pending = pending.size,
        plannedMinutes = rows.sumOf { it.minutes },
        completedMinutes = completed.sumOf { it.minutes },
        actualMinutes = actual,
        extraMinutes = extra,
        reached = rows.isNotEmpty() && pending.isEmpty(),
        emptyDay = rows.isEmpty(),
        completedTasks = completed,
        pendingTasks = pending
    )
}

data class DayDoneSummary(
    val line: DailyLine,
    val actualMinutes: Long,
    val practiceCount: Int,
    val nextTask: LearningTask?,
    val nextText: String
)

fun StudySnapshot.dayDoneSummary(date: String): DayDoneSummary {
    val line = dailyLine(date)
    val completedIds = line.completedTasks.map { it.id }.toSet()
    // R13：按实际作答日期统计，不把昨天的练习算进今天；旧任务今天复习照实记录。
    val practice = attempts.count { it.taskId in completedIds && it.date == date }
    val next = tasks.filter {
        it.date > date && shownInCurrentPlan(it) && it.status != "已延期" && !it.finished()
    }.sortedWith(compareBy<LearningTask> { it.date }.thenBy {
        assignments.find { a -> a.taskId == it.id }?.startMinute ?: 1440
    }).firstOrNull()
    val nextText = when {
        next != null -> "下次从这里开始：${next.date} ${next.title}"
        line.emptyDay -> "今天没有排任务；下一次有安排时再从真实任务继续。"
        else -> "明天还没有排上任务；书签会在下一次安排时继续。"
    }
    return DayDoneSummary(line, actualMinutes = sessions.filter { it.date == date }.sumOf { it.seconds } / 60,
        practiceCount = practice, nextTask = next, nextText = nextText)
}

// ---------------------------------------------------------------------------
// F06 难度反馈
// ---------------------------------------------------------------------------

fun difficultyAdvice(level: String, effectiveMinutes: Int, plannedMinutes: Int, accuracy: Int?): String {
    val base = when (level) {
        "轻松" -> when {
            accuracy != null && accuracy >= 80 -> "这次小步偏轻，正确率也稳。下次保持同样时长，先做一次独立自测再决定要不要加量。"
            accuracy != null -> "感觉轻松但正确率不高，可能跳过了自检。先回看错因，不因为“轻松”就放宽掌握。"
            else -> "这次记下“轻松”。还没有客观成绩，先不据此加量。"
        }
        "刚好" -> "这个难度与当前小步相称。保持现在的时长和五题小测，不需要临时加任务。"
        "吃力" -> when {
            accuracy != null && accuracy >= 80 -> "虽然吃力但做对了。下次把同类内容再拆小一步，先保住理解，不自动重排整周。"
            else -> "先回到本节定义和一个例题，下一步只做原来的一半；吃力不是失败，也不改客观成绩。"
        }
        else -> "这次难度感受已经记下。"
    }
    val pace = when {
        effectiveMinutes <= 0 -> "有效耗时还没有记录，建议先完成一次计时。"
        plannedMinutes > 0 && effectiveMinutes > plannedMinutes -> "有效 ${effectiveMinutes} 分钟，超过计划的 ${plannedMinutes} 分钟；先按实际结束，不补任务。"
        plannedMinutes > 0 && effectiveMinutes < plannedMinutes / 2 -> "有效 ${effectiveMinutes} 分钟，明显短于计划的 ${plannedMinutes} 分钟；确认不是漏记或跳步。"
        else -> "有效 ${effectiveMinutes} 分钟，计划 ${plannedMinutes} 分钟。"
    }
    return "$base\n$pace\n这次自评只用于建议，不改正确率、掌握、复习或计划。"
}

// ---------------------------------------------------------------------------
// C01 我只有15分钟
// ---------------------------------------------------------------------------

data class QuickStep(
    val task: LearningTask?,
    val stepText: String,
    val minutes: Int,
    val reason: String
)

fun StudySnapshot.quick15(now: LocalDateTime, date: String = now.toLocalDate().toString()): QuickStep {
    val day = runCatching { LocalDate.parse(date) }.getOrNull()
        ?: return QuickStep(null, "", 0, "日期无效，不能推荐任务。")
    val nowMinute = now.hour * 60 + now.minute
    // 第零节：按「每天没有课」的口径，课程不再把当前空档挡回去；个人挡期与可用时间窗口照旧。
    val classes = courses.filter { courseActiveOn(it, day) }.filter { ExamFocusMode.occupies(this, it) }
    if (classes.any { nowMinute >= it.startMinute - Planner.COURSE_BUFFER && nowMinute < it.endMinute + Planner.COURSE_BUFFER }) {
        return QuickStep(null, "", 0, "现在正在上课或处于课前课后缓冲，不把学习塞进这个空档。")
    }
    val windows = availability.filter { it.dayOfWeek == day.dayOfWeek.value && !it.rest }
    if (windows.none { nowMinute >= it.startMinute && nowMinute < it.endMinute }) {
        return QuickStep(null, "", 0, "现在不在你设定的可学习时段内；先休息或调整学习窗口。")
    }
    val active = tasks.filter {
        it.date == date && shownInCurrentPlan(it) && it.status != "已延期" && !it.finished()
    }.distinctBy { it.id }
    // R15：下一节课要为课前缓冲留出 15 分钟；下一项已排任务也不能被挤占。
    val nextStart = buildList {
        classes.filter { it.startMinute - Planner.COURSE_BUFFER > nowMinute }.forEach { add(it.startMinute - Planner.COURSE_BUFFER) }
        assignments.filter { a -> active.any { it.id == a.taskId } && a.startMinute > nowMinute }
            .forEach { add(it.startMinute) }
    }.minOrNull()
    val windowEnd = windows.filter { nowMinute >= it.startMinute && nowMinute < it.endMinute }.minOf { it.endMinute }
    val usedMinutes = tasks.filter { it.date == date && it.status != "已延期" && shownInCurrentPlan(it) }.sumOf { it.minutes }
    val budgetLeft = (Planner.suggestedMinutes(this, day) - usedMinutes).coerceAtLeast(0)
    val candidates = active.mapNotNull { task ->
        val node = nodes.find { it.id == task.nodeId } ?: return@mapNotNull null
        if (!Planner.prerequisitesMet(node, mastery)) return@mapNotNull null
        task to node
    }.sortedWith(compareBy<Pair<LearningTask, SyllabusNode>> { if (it.first.steps != 0) 0 else 1 }
        .thenBy { assignments.find { a -> a.taskId == it.first.id }?.startMinute ?: 1440 })
    val chosen = candidates.firstOrNull()
        ?: return QuickStep(null, "", 0, "今天没有可推进的已排任务；不临时生成新任务，也不虚构可完成性。")
    val (task, node) = chosen
    // 2026-11-02（A26）：推进一项**已经排进计划**的任务不是新增计划，
    // 不能再把它自己的分钟当作预算扣一次；预算只用来限制计划外的新增时间。
    val available = minOf(windowEnd, nextStart ?: windowEnd, nowMinute + budgetLeft + task.minutes) - nowMinute
    if (available < 5) {
        val why = if (budgetLeft < 5) "今日预算只剩 $budgetLeft 分钟" else "离下一项安排只剩 $available 分钟"
        return QuickStep(null, "", 0, "$why，不足一个完整小步，不硬塞。")
    }
    val guide = TaskGuide.forTask(task, node)
    val nextStep = guide.steps.withIndex().firstOrNull { (i, _) -> task.steps and (1 shl i) == 0 }
    val rawText = nextStep?.value?.text ?: "收尾：做本任务固定五题小测中的前几题，核对一个错因"
    val rawMinutes = nextStep?.value?.minutes ?: 5
    val minutes = minOf(15, available, rawMinutes.coerceAtLeast(5))
    val prefix = if (task.steps != 0) "接着" else "打开"
    return QuickStep(task, "$prefix「${task.title}」：$rawText", minutes,
        "现在有 $available 分钟可用；只做这一小步，到点可以停。任务本身、预算和五题小测都不改。")
}

// ---------------------------------------------------------------------------
// C03 卡住了
// ---------------------------------------------------------------------------

data class StuckStep(
    val title: String,
    val detail: String,
    val actionLabel: String,
    val taskId: String
)

fun StudySnapshot.stuckStep(task: LearningTask, kind: String): StuckStep {
    val node = nodes.find { it.id == task.nodeId }
    val progress = progress(task.nodeId)
    val fields = StudyMaterials.fields(task.customSource)
    val book = fields["书籍"].orEmpty().ifBlank { progress.book }.ifBlank { OwnedBooks.book(task.nodeId) }
    val section = fields["章节"].orEmpty().ifBlank { OwnedBooks.location(task.nodeId, progress.sectionIndex + 1).orEmpty() }
    val wrong = wrong.filter { !it.resolved && it.nodeId == task.nodeId }.maxByOrNull { it.dueDate }
    return when (kind) {
        "概念不清" -> StuckStep(
            "先把概念放回材料",
            buildString {
                append("回到「${node?.title ?: task.title}」")
                if (book.isNotBlank()) append("，在《$book》")
                if (section.isNotBlank()) append(" 的 $section")
                append("。只读定义和适用条件，然后用一句话写下「它解决什么问题」。")
                if (node?.pitfalls?.isNotBlank() == true) append("\n常见边界：${node.pitfalls}")
                if (progress.locator.isNotBlank()) append("\n上次书签：${progress.locator}")
            },
            "回到任务材料",
            task.id
        )
        "题不会" -> StuckStep(
            "先做一道可核对的小题",
            buildString {
                if (wrong != null) append("上次同类错题：${wrong.errorType} · ${wrong.reason.take(120)}\n")
                append("从「${node?.title ?: task.title}」的练习里只做 1 道：")
                append(node?.exercises?.take(180).orEmpty().ifBlank { "教材本小节第一道未做题" })
                append("\n先遮住解析，写出已知条件和第一步；不会的步骤留空，不猜答案。")
            },
            "打开原任务",
            task.id
        )
        "材料找不到" -> StuckStep(
            "把材料位置说清楚",
            if (book.isNotBlank() || section.isNotBlank()) {
                "这条任务记录的是：《${book.ifBlank { "书名未记录" }}》${section.ifBlank { "章节未记录" }}。打开下方本地资料或纸书对应位置；找不到同一版本时不要用别的版本页码代替。"
            } else {
                "这条任务没有记录可核对的书名、章节或页码，不能编一个位置。请用下方本地资料，或在任务材料里补充真实书名/章节后再继续。"
            },
            "查看下方材料",
            task.id
        )
        else -> StuckStep(
            "先把精力降下来",
            "暂停计时，离开屏幕 5 分钟，喝水或走动。回来后只做最小动作：读一个定义段，或看一道例题，不要求今天补完。提醒和计时都不会替你自动暂停或延期。",
            "回到任务",
            task.id
        )
    }
}

// ---------------------------------------------------------------------------
// C05 个人易错提醒
// ---------------------------------------------------------------------------

/** 只取一条同知识点、未解决、不是当前任务的旧错题；不展示答案与解析。 */
fun StudySnapshot.mistakeReminder(task: LearningTask): WrongQuestion? =
    wrong.filter { !it.resolved && it.nodeId == task.nodeId && it.taskId != task.id }
        .maxByOrNull { it.dueDate }

// ---------------------------------------------------------------------------
// F07 统一搜索
// ---------------------------------------------------------------------------

data class SearchHit(
    val kind: String,
    val title: String,
    val snippet: String,
    val taskId: String? = null,
    val cardId: String? = null,
    val nodeId: String? = null,
    val wrongId: String? = null,
    /** 稳定记录身份；去重必须用它，不能用展示标题。 */
    val sourceId: String = ""
)

fun StudySnapshot.searchAll(rawQuery: String): List<SearchHit> {
    val query = rawQuery.trim()
    if (query.length < 1) return emptyList()
    val q = query.lowercase()
    fun match(text: String) = text.lowercase().contains(q)
    val hits = mutableListOf<SearchHit>()
    val shownTasks = tasks.filter { shownInCurrentPlan(it) }
    shownTasks.forEach { t ->
        val node = nodes.find { it.id == t.nodeId }
        val base = "${node?.title ?: ""} ${t.title} ${t.note} ${t.customSource}"
        if (match(base)) hits += SearchHit("任务", "${t.date} · ${t.title}", node?.title.orEmpty(), taskId = t.id, nodeId = t.nodeId)
        if (t.note.isNotBlank() && match(t.note)) {
            hits += SearchHit("笔记", "${t.date} · ${t.title}", t.note.take(160), taskId = t.id, nodeId = t.nodeId)
        }
        val draft = record<String>("task-note-draft:${t.id}").orEmpty()
        if (draft.isNotBlank() && draft != t.note && match(draft)) {
            hits += SearchHit("笔记草稿", "${t.date} · ${t.title}", draft.take(160), taskId = t.id, nodeId = t.nodeId)
        }
    }
    images.forEach { img ->
        if (img.caption.isNotBlank() && match(img.caption)) {
            val task = tasks.find { it.id == img.taskId }
            if (task == null || shownInCurrentPlan(task)) {
                hits += SearchHit("照片说明", task?.let { "${it.date} · ${it.title}" } ?: "照片附件", img.caption.take(160), taskId = img.taskId)
            }
        }
    }
    wrong.forEach { w ->
        val text = "${w.errorType} ${w.reason}"
        if (match(text)) {
            val task = tasks.find { it.id == w.taskId }
            val title = nodes.find { it.id == w.nodeId }?.title ?: "错题"
            if (task == null || shownInCurrentPlan(task)) {
                hits += SearchHit("错题", "$title · ${w.errorType}", w.reason.take(160), taskId = w.taskId, nodeId = w.nodeId, wrongId = w.id, sourceId = "wrong:${w.id}")
            }
        }
    }
    versions.filter { it.id.startsWith("book-progress:") }.forEach { v ->
        val p = record<BookProgress>(v.id) ?: return@forEach
        val text = "${p.book} ${p.edition} ${p.locator} ${p.nextExercise}"
        if (match(text)) {
            val node = nodes.find { it.id == p.nodeId }
            val task = shownTasks.filter { it.nodeId == p.nodeId }.maxByOrNull { it.date }
            hits += SearchHit("书签", "${p.book.ifBlank { node?.title ?: "我的书签" }}", listOf(p.edition, p.locator, p.nextExercise.takeIf { it.isNotBlank() }?.let { "下次第${it}题" }).filter { !it.isNullOrBlank() }.joinToString(" · "), taskId = task?.id, nodeId = p.nodeId)
        }
    }
    reflections.forEach { r ->
        val text = "${r.understanding} ${r.difficulty} ${r.adjustment}"
        if (match(text)) hits += SearchHit("复盘", r.date, text.take(160))
    }
    conceptCards().forEach { c ->
        val text = "${c.title} ${c.explanation} ${c.example} ${c.confusion}"
        if (match(text)) {
            val node = nodes.find { it.id == c.nodeId }
            hits += SearchHit("概念卡", c.title, listOf(node?.title, c.explanation).filter { !it.isNullOrBlank() }.joinToString(" · ").take(160), cardId = c.id, nodeId = c.nodeId)
        }
    }
    // R12：有稳定 wrongId/sourceId 时按身份去重；同任务同错因的两道题都保留。
    return hits.distinctBy {
        it.sourceId.ifBlank { it.kind + "|" + it.title + "|" + it.taskId + "|" + it.cardId }
    }.take(80)
}

// ---------------------------------------------------------------------------
// C58 今日用书
// ---------------------------------------------------------------------------

data class TodayBookEntry(
    val book: String,
    val edition: String,
    val locations: List<String>,
    val taskIds: List<String>,
    val read: String,
    val practice: String
)

fun StudySnapshot.todayBooks(date: String): List<TodayBookEntry> {
    val rows = tasks.filter {
        it.date == date && shownInCurrentPlan(it) && it.status != "已延期" && identity(it).origin != "superseded"
    }.distinctBy { it.id }
    val entries = mutableListOf<TodayBookEntry>()
    rows.forEach { task ->
        val fields = StudyMaterials.fields(task.customSource)
        val progress = progress(task.nodeId)
        val book = fields["书籍"].orEmpty().ifBlank { progress.book }
            .ifBlank { OwnedBooks.book(task.nodeId) }.ifBlank { nodes.find { it.id == task.nodeId }?.resource.orEmpty() }
        if (book.isBlank()) return@forEach
        val section = fields["章节"].orEmpty().ifBlank {
            OwnedBooks.location(task.nodeId, progress.sectionIndex + 1).orEmpty()
        }
        val edition = progress.edition.ifBlank { fields["版本"].orEmpty() }
        entries += TodayBookEntry(
            book = book,
            edition = edition,
            locations = listOfNotNull(section.ifBlank { null }, fields["范围"].orEmpty().takeIf { it.isNotBlank() }),
            taskIds = listOf(task.id),
            read = fields["今天只读"].orEmpty(),
            practice = fields["今天只做"].orEmpty()
        )
    }
    return entries.groupBy { it.book + "|" + it.edition }
        .map { (_, group) ->
            group.first().copy(
                locations = group.flatMap { it.locations }.distinct(),
                taskIds = group.flatMap { it.taskIds }.distinct(),
                read = group.map { it.read }.filter { it.isNotBlank() }.distinct().joinToString("\n"),
                practice = group.map { it.practice }.filter { it.isNotBlank() }.distinct().joinToString("\n")
            )
        }
        .sortedBy { it.book }
}

// ---------------------------------------------------------------------------
// C51 个人书架
// ---------------------------------------------------------------------------

data class ShelfNode(
    val nodeId: String,
    val title: String,
    val book: String,
    val locator: String,
    val section: String,
    val edition: String,
    val latestTaskId: String?,
    val read: Boolean,
    val practiceCount: Int,
    val wrongCount: Int,
    val verifiedCount: Int
)

data class ShelfBook(
    val book: String,
    val edition: String,
    val nodes: List<ShelfNode>
) {
    val readCount get() = nodes.count { it.read }
    val practiceCount get() = nodes.sumOf { it.practiceCount }
    val wrongCount get() = nodes.sumOf { it.wrongCount }
    val verifiedCount get() = nodes.sumOf { it.verifiedCount }
}

fun StudySnapshot.shelfBooks(): List<ShelfBook> {
    val shown = tasks.filter { shownInCurrentPlan(it) }
    val involved = mutableSetOf<String>()
    // 书架只汇总已有真实记录，不把尚未开始、也没有书签/练习的未来任务堆成空书。
    shown.filter { it.finished() || it.steps != 0 || it.note.isNotBlank() }.forEach { involved += it.nodeId }
    attempts.forEach { involved += it.nodeId }
    wrong.forEach { involved += it.nodeId }
    versions.filter { it.id.startsWith("book-progress:") }.forEach { involved += it.id.removePrefix("book-progress:") }
    val rows = involved.mapNotNull { nodeId ->
        val node = nodes.find { it.id == nodeId } ?: return@mapNotNull null
        val progress = progress(nodeId)
        val nodeTasks = shown.filter { it.nodeId == nodeId }.sortedByDescending { it.date }
        val fields = nodeTasks.firstOrNull()?.let { StudyMaterials.fields(it.customSource) } ?: emptyMap()
        val book = progress.book.ifBlank { fields["书籍"].orEmpty() }
            .ifBlank { OwnedBooks.book(nodeId) }.ifBlank { node.resource }
        if (book.isBlank()) return@mapNotNull null
        val edition = progress.edition.ifBlank { fields["版本"].orEmpty() }
        val section = fields["章节"].orEmpty().ifBlank {
            OwnedBooks.location(nodeId, progress.sectionIndex + 1).orEmpty()
        }
        // R10：书架的“客观验证”只认独立、客观题型且达到 80% 的作答；自评/低分/提示辅助不算。
        val verified = objectiveEvidence(nodeId).filter { it.objective && it.independence == 0 && it.accuracy >= 80 }
        val read = progress.completedUnits > 0 || progress.sectionIndex > 0 || progress.locator.isNotBlank() ||
            nodeTasks.any { it.finished() }
        ShelfNode(
            nodeId = nodeId,
            title = node.title,
            book = book,
            locator = progress.locator,
            section = section,
            edition = edition,
            latestTaskId = nodeTasks.firstOrNull()?.id,
            read = read,
            practiceCount = attempts.count { it.nodeId == nodeId },
            wrongCount = wrong.count { it.nodeId == nodeId && !it.resolved },
            verifiedCount = verified.size
        )
    }
    return rows.groupBy { it.book + "|" + it.edition }
        .map { (_, group) ->
            val first = group.first()
            ShelfBook(
                book = first.book,
                edition = first.edition,
                nodes = group.sortedBy { it.title }
            )
        }
        .filter { it.book.isNotBlank() }
        .sortedBy { it.book }
}

// ---------------------------------------------------------------------------
// C18 / C45 阶段里程碑与掌握依据
// ---------------------------------------------------------------------------

data class NodeEvidence(
    val date: String,
    val accuracy: Int,
    val mode: String,
    val independence: Int,
    val taskId: String,
    val taskTitle: String,
    val objective: Boolean
) {
    val independenceText get() = when (independence) {
        0 -> "独立"
        1 -> "借助提示"
        2 -> "看答案"
        else -> "未说明"
    }
}

fun StudySnapshot.objectiveEvidence(nodeId: String): List<NodeEvidence> {
    val objectiveModes = setOf("知识点小测", "应用小测", "基础重做", "应用重做")
    return attempts.filter { it.nodeId == nodeId }.map { a ->
        val task = tasks.find { it.id == a.taskId }
        NodeEvidence(
            date = a.date,
            accuracy = a.accuracy,
            mode = a.mode,
            independence = a.independence,
            taskId = a.taskId,
            taskTitle = task?.title ?: "原任务",
            objective = a.mode in objectiveModes
        )
    }.sortedWith(compareByDescending<NodeEvidence> { it.date }.thenByDescending { it.accuracy })
}

data class MilestoneNode(
    val nodeId: String,
    val title: String,
    val subject: String,
    val read: Boolean,
    val readEvidence: String,
    val practiced: Boolean,
    val practiceEvidence: String,
    val verified: Boolean,
    val verifyEvidence: String,
    val evidence: List<NodeEvidence>
)

fun StudySnapshot.milestoneNodes(): List<MilestoneNode> {
    val subjectOrder = mapOf("math" to 0, "cs" to 1, "cpp" to 2, "english" to 3, "politics" to 4)
    return nodes.mapNotNull { node ->
        val progress = progress(node.id)
        val nodeTasks = tasks.filter { it.nodeId == node.id && shownInCurrentPlan(it) }
        val finished = nodeTasks.filter { it.finished() }
        val read = progress.completedUnits > 0 || progress.sectionIndex > 0 || progress.locator.isNotBlank() || finished.isNotEmpty()
        val practice = attempts.filter { it.nodeId == node.id }
        // R14：纸书练习也算“练过”，但只作为练习依据，不进入客观验证。
        val paper = allPaperBatches().filter { it.nodeId == node.id }
        val evidence = objectiveEvidence(node.id)
        val verified = evidence.any { it.objective && it.independence == 0 && it.accuracy >= 80 }
        if (!read && practice.isEmpty() && evidence.isEmpty() && paper.isEmpty()) return@mapNotNull null
        MilestoneNode(
            nodeId = node.id,
            title = node.title,
            subject = node.subjectId,
            read = read,
            readEvidence = when {
                progress.locator.isNotBlank() -> "书签：${progress.locator}"
                progress.completedUnits > 0 -> "完成 ${progress.completedUnits} 个小步"
                finished.isNotEmpty() -> "已完成 ${finished.size} 项任务"
                else -> "还没有读过记录"
            },
            practiced = practice.isNotEmpty() || paper.isNotEmpty(),
            practiceEvidence = when {
                practice.isEmpty() && paper.isEmpty() -> "还没有练习记录"
                paper.isEmpty() -> "${practice.size} 次练习，最近 ${practice.maxOf { it.date }}"
                practice.isEmpty() -> "${paper.size} 次纸书练习（自评），最近 ${paper.maxOf { it.date }}"
                else -> "${practice.size} 次练习 + ${paper.size} 次纸书练习，最近 ${(practice.map { it.date } + paper.map { it.date }).max()}"
            },
            verified = verified,
            verifyEvidence = when {
                evidence.any { it.objective } -> {
                    val good = evidence.filter { it.objective && it.independence == 0 && it.accuracy >= 80 }
                    if (good.isEmpty()) "有客观作答，但还没有独立达到80%的记录" else "${good.size} 次独立客观作答达到80%以上"
                }
                practice.isNotEmpty() -> "只有自评或非客观记录，不能算客观验证"
                else -> "还没有客观验证记录"
            },
            evidence = evidence
        )
    }.sortedWith(compareBy<MilestoneNode> { subjectOrder[it.subject] ?: 9 }.thenBy { it.title })
}

// ---------------------------------------------------------------------------
// C20 回到基础材料
// ---------------------------------------------------------------------------

data class MaterialLink(
    val nodeTitle: String,
    val book: String,
    val section: String,
    val locator: String,
    val taskId: String,
    val found: Boolean,
    val note: String
)

fun StudySnapshot.materialForWrong(w: WrongQuestion): MaterialLink {
    val node = nodes.find { it.id == w.nodeId }
    val task = tasks.find { it.id == w.taskId }
    val progress = progress(w.nodeId)
    val fields = task?.let { StudyMaterials.fields(it.customSource) } ?: emptyMap()
    val meta = wrongMeta(w.id)
    // R11：优先用错题创建时的材料身份/快照；只有当前书签与错题同书同版时才复用其页码。
    val book = meta?.sourceBook.orEmpty().ifBlank { fields["书籍"].orEmpty() }
        .ifBlank { progress.book }.ifBlank { OwnedBooks.book(w.nodeId) }
    val edition = meta?.sourceEdition.orEmpty().ifBlank { fields["版本"].orEmpty() }
        .ifBlank { progress.edition }
    val section = fields["章节"].orEmpty()
        .ifBlank { OwnedBooks.location(w.nodeId, progress.sectionIndex + 1).orEmpty() }
    val metaLocator = meta?.sourceLocator.orEmpty()
    val taskLocator = fields["范围"].orEmpty()
    val sameBookEdition = book.isNotBlank() && progress.book.isNotBlank() && progress.book == book &&
        (edition.isBlank() || progress.edition.isBlank() || progress.edition == edition)
    val locator = metaLocator.ifBlank { taskLocator }.ifBlank { if (sameBookEdition) progress.locator else "" }
    val found = book.isNotBlank() || section.isNotBlank()
    val note = when {
        !found -> "这条错题没有关联到可核对的书名或小节，不编页码；请从原任务记录补上真实材料。"
        metaLocator.isNotBlank() -> "以上位置来自这条错题保存时的出处记录；不同版本页码不混用。"
        locator.isBlank() -> "已定位到书目/小节，但这条记录还没有具体页码或题号；当前书签与错题不是同书同版，不推算页码。"
        else -> "以上位置来自这条错题的原任务与同书同版书签；不同版本页码不混用。"
    }
    return MaterialLink(node?.title ?: "知识点", book, section, locator, w.taskId, found, note)
}

// ---------------------------------------------------------------------------
// C19 / C49 错题对照
// ---------------------------------------------------------------------------

data class WrongCompareItem(
    val wrong: WrongQuestion,
    val question: QuizQuestion?,
    val attempts: List<QuizWrongAttempt>,
    val source: String,
    val taskTitle: String,
    val taskDate: String
)

fun StudySnapshot.filterWrongQuestions(subject: String, status: String, errorType: String, today: String): List<WrongQuestion> {
    return wrong.filter { w ->
        val noted = wrongNotedOn(w, today, record<String>("wrong-noted:${w.id}"))
        val gate = when (status) {
            "all" -> true
            "unresolved" -> !w.resolved
            "new" -> noted
            "due" -> (!w.resolved && w.dueDate <= today) || noted
            else -> true
        }
        gate && (subject == "all" || nodes.find { it.id == w.nodeId }?.subjectId == subject) &&
            (errorType == "all" || w.errorType == errorType)
    }.sortedWith(compareBy<WrongQuestion> { !wrongNotedOn(it, today, record<String>("wrong-noted:${it.id}")) }
        .thenBy { it.resolved }.thenBy { it.dueDate })
}

fun StudySnapshot.wrongCompare(ids: List<String>): List<WrongCompareItem> {    return ids.mapNotNull { id ->
        val w = wrong.find { it.id == id } ?: return@mapNotNull null
        val snap = parseWrongSnapshot(w.solution)
        val task = tasks.find { it.id == w.taskId }
        val progress = progress(w.nodeId)
        val fields = task?.let { StudyMaterials.fields(it.customSource) } ?: emptyMap()
        val book = fields["书籍"].orEmpty().ifBlank { progress.book }.ifBlank { OwnedBooks.book(w.nodeId) }
        val section = fields["章节"].orEmpty().ifBlank { OwnedBooks.location(w.nodeId, progress.sectionIndex + 1).orEmpty() }
        val source = listOf(book, section, progress.locator).filter { it.isNotBlank() }.joinToString(" · ")
            .ifBlank { "材料位置未记录" }
        WrongCompareItem(
            wrong = w,
            question = snap?.question,
            attempts = snap?.allAttempts.orEmpty(),
            source = source,
            taskTitle = task?.title ?: "原任务",
            taskDate = task?.date.orEmpty()
        )
    }
}

fun StudySnapshot.questionCardText(w: WrongQuestion): String {
    val node = nodes.find { it.id == w.nodeId }
    val task = tasks.find { it.id == w.taskId }
    val snap = parseWrongSnapshot(w.solution)
    val material = materialForWrong(w)
    val builder = StringBuilder()
    builder.appendLine("提问卡片")
    builder.appendLine("知识点：${node?.title ?: "未记录"}")
    builder.appendLine("来源：${task?.date.orEmpty()} ${task?.title ?: "原任务"}")
    if (material.book.isNotBlank()) builder.appendLine("材料：${material.book} ${material.section}".trim())
    builder.appendLine()
    if (snap != null) {
        builder.appendLine("题目：")
        builder.appendLine(snap.question.prompt)
        snap.question.options.forEachIndexed { i, option -> builder.appendLine("${'A' + i}. $option") }
    } else {
        builder.appendLine("题目：这条记录没有结构化题面，请从原记录查看；不猜题。")
    }
    builder.appendLine()
    val attempts = snap?.allAttempts.orEmpty()
    if (attempts.isNotEmpty()) {
        builder.appendLine("我的作答：")
        attempts.forEach { a ->
            val selected = a.selected.mapNotNull { i -> a.options?.getOrNull(i) }.joinToString("、")
            builder.appendLine("${a.date}：${selected.ifBlank { "选项文字未保存，只有下标 ${a.selected.joinToString(",")}" }}")
        }
    } else {
        builder.appendLine("我的作答：请从原记录补充，不自动编造。")
    }
    builder.appendLine()
    builder.appendLine("我的疑点：${w.reason.ifBlank { "（请填写卡在哪一步）" }}")
    builder.appendLine()
    builder.appendLine("我想问：")
    builder.appendLine("（题图在原记录中；是否附上由你决定，不会自动发送。）")
    return builder.toString()
}

// ---------------------------------------------------------------------------
// C61 内置学习工具
// ---------------------------------------------------------------------------

object StudyCalculator {
    fun evaluate(input: String): Double {
        val text = input.trim()
        require(text.isNotEmpty()) { "请输入算式" }
        val parser = ExpressionParser(text)
        val value = parser.parse()
        require(value.isFinite()) { "结果超出可显示范围" }
        return value
    }

    fun format(value: Double): String {
        if (!value.isFinite()) return "无结果"
        val decimal = BigDecimal.valueOf(value).setScale(10, java.math.RoundingMode.HALF_UP).stripTrailingZeros()
        val plain = decimal.toPlainString()
        return if (plain.length > 24) decimal.round(java.math.MathContext(12)).toPlainString() else plain
    }

    fun convertBase(input: String, fromBase: Int, toBase: Int): String {
        require(fromBase in 2..16 && toBase in 2..16) { "进制只支持 2–16" }
        val text = input.trim()
        require(text.isNotEmpty()) { "请输入要换算的数" }
        val negative = text.startsWith('-')
        val digits = if (negative) text.substring(1) else text
        require(digits.isNotEmpty() && digits.length <= 64) { "请输入有效数字" }
        val valid = "0123456789abcdef".take(fromBase)
        require(digits.lowercase().all { it in valid }) { "数字不符合 $fromBase 进制" }
        val value = BigInteger(digits, fromBase)
        val out = (if (negative) "-" else "") + value.toString(toBase).uppercase()
        return out
    }

    private val units = mapOf(
        "长度" to mapOf("mm" to 0.001, "cm" to 0.01, "m" to 1.0, "km" to 1000.0),
        "时间" to mapOf("秒" to 1.0, "分钟" to 60.0, "小时" to 3600.0),
        "数据" to mapOf("B" to 1.0, "KB" to 1024.0, "MB" to 1048576.0, "GB" to 1073741824.0),
        "质量" to mapOf("g" to 1.0, "kg" to 1000.0)
    )

    fun unitCategories(): List<String> = units.keys.toList()
    fun unitNames(category: String): List<String> = units[category]?.keys?.toList().orEmpty()

    fun convertUnit(value: Double, category: String, from: String, to: String): Double {
        val table = units[category] ?: throw IllegalArgumentException("未知单位类别")
        val fromFactor = table[from] ?: throw IllegalArgumentException("未知单位：$from")
        val toFactor = table[to] ?: throw IllegalArgumentException("未知单位：$to")
        require(value.isFinite()) { "请输入有效数值" }
        val result = value * fromFactor / toFactor
        require(result.isFinite()) { "结果超出范围" }
        return result
    }
}

private class ExpressionParser(private val text: String) {
    private var index = 0

    fun parse(): Double {
        val value = expression()
        skipSpace()
        require(index == text.length) { "算式里有无法识别的内容" }
        return value
    }

    private fun expression(): Double {
        var value = term()
        while (true) {
            skipSpace()
            when {
                consume('+') -> value += term()
                consume('-') -> value -= term()
                else -> return value
            }
        }
    }

    private fun term(): Double {
        var value = factor()
        while (true) {
            skipSpace()
            when {
                consume('*') -> value *= factor()
                consume('/') -> {
                    val divisor = factor()
                    require(divisor != 0.0) { "不能除以0" }
                    value /= divisor
                }
                else -> return value
            }
        }
    }

    private fun factor(): Double {
        skipSpace()
        if (consume('+')) return factor()
        if (consume('-')) return -factor()
        if (consume('(')) {
            val value = expression()
            skipSpace()
            require(consume(')')) { "括号没有闭合" }
            return value
        }
        return number()
    }

    private fun number(): Double {
        skipSpace()
        val start = index
        var dot = false
        while (index < text.length) {
            val c = text[index]
            when {
                c.isDigit() -> index++
                c == '.' && !dot -> { dot = true; index++ }
                else -> break
            }
        }
        require(index > start) { "这里需要一个数字" }
        val raw = text.substring(start, index)
        require(raw != "." && raw.count { it == '.' } <= 1) { "数字格式不正确" }
        return raw.toDoubleOrNull() ?: error("数字格式不正确")
    }

    private fun consume(c: Char): Boolean {
        skipSpace()
        if (index < text.length && text[index] == c) { index++; return true }
        return false
    }

    private fun skipSpace() {
        while (index < text.length && text[index].isWhitespace()) index++
    }
}

// ---------------------------------------------------------------------------
// C41 存储空间
// ---------------------------------------------------------------------------

data class StorageCategory(
    val key: String,
    val label: String,
    val bytes: Long,
    val clearable: Boolean,
    val detail: String
)

object StorageAudit {
    fun size(file: File?): Long {
        if (file == null || !file.exists()) return 0
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { size(it) } ?: 0
    }

    fun audit(cacheDir: File, filesDir: File, evidenceDir: File, exportsDir: File, dbFile: File): List<StorageCategory> {
        val safety = filesDir.listFiles()?.filter { it.name.startsWith("before-restore-") && it.extension == "zip" }.orEmpty()
        val otherFiles = filesDir.listFiles()?.filter {
            it.canonicalPath != evidenceDir.canonicalPath && it.canonicalPath != exportsDir.canonicalPath &&
                !it.name.startsWith("before-restore-") && it.canonicalPath != dbFile.canonicalPath
        }.orEmpty()
        return listOf(
            StorageCategory("cache", "可重建缓存", size(cacheDir), true, "缩略图、临时解码和预览暂存；清理后按需重建，不影响原图。"),
            StorageCategory("evidence", "学习原始附件", size(evidenceDir), false, "照片与代码附件。不能当缓存清理，只能逐条删除。"),
            StorageCategory("exports", "待导出备份", size(exportsDir), false, "还没有写到设备外的备份副本，清理会丢。"),
            StorageCategory("safety", "恢复前安全副本", safety.sumOf { it.length() }, false, "恢复备份前自动留下的安全副本，保留最近几份。"),
            StorageCategory("database", "学习数据库", size(dbFile) + size(File(dbFile.path + "-wal")) + size(File(dbFile.path + "-shm")), false, "任务、作答、笔记和辅助记录，不能当缓存清理。"),
            StorageCategory("other", "其他应用文件", otherFiles.sumOf { size(it) }, false, "设置、导出暂存和其他应用文件。")
        )
    }

    /** 只有这些名字是确认可重建的缓存；恢复暂存、待导出副本和未知文件一律保留。 */
    private val rebuildableNames = setOf("thumbnails", "thumbs", "image-cache", "pdf-preview-cache", "preview-cache")

    /**
     * R09：白名单清理。未知文件、restore-* 活跃暂存、export-* 待导出副本、
     * capture/ 未提交照片都不默认可删；可通过 activeNames 显式保护正在使用的白名单项。
     */
    fun clearCache(cacheDir: File, activeNames: Set<String> = emptySet()): Long {
        val root = runCatching { cacheDir.canonicalFile }.getOrDefault(cacheDir)
        var freed = 0L
        root.listFiles()?.forEach { file ->
            val name = file.name
            val allowed = name in rebuildableNames || name.startsWith("thumb-")
            if (!allowed || name in activeNames) return@forEach
            val target = runCatching { file.canonicalFile }.getOrNull() ?: return@forEach
            if (!target.path.startsWith(root.path + File.separator)) return@forEach
            freed += size(file)
            runCatching {
                if (target.isDirectory) target.deleteRecursively() else target.delete()
            }
        }
        return freed
    }
}

// ---------------------------------------------------------------------------
// C53 脱敏故障报告
// ---------------------------------------------------------------------------

object FaultReport {
    val categories = listOf("保存失败", "排程与任务", "备份与恢复", "计时与提醒", "其他")

    fun build(
        version: String,
        versionCode: Long,
        manufacturer: String,
        model: String,
        sdk: Int,
        snapshot: StudySnapshot,
        preferences: Map<String, String>,
        lastFault: FaultEntry?,
        category: String,
        note: String
    ): String {
        val root = JsonObject()
        root.addProperty("format", "yanxu-fault-report")
        root.addProperty("version", 1)
        root.addProperty("appVersion", version)
        root.addProperty("versionCode", versionCode)
        root.addProperty("generatedAt", LocalDateTime.now().toString())
        root.add("device", JsonObject().apply {
            addProperty("manufacturer", manufacturer.take(40))
            addProperty("model", model.take(40))
            addProperty("sdk", sdk)
        })
        root.add("counts", JsonObject().apply {
            addProperty("tasks", snapshot.tasks.size)
            addProperty("sessions", snapshot.sessions.size)
            addProperty("attempts", snapshot.attempts.size)
            addProperty("wrongQuestions", snapshot.wrong.size)
            addProperty("images", snapshot.images.size)
            addProperty("conceptCards", snapshot.conceptCards().size)
        })
        root.add("preferences", JsonObject().apply {
            preferences.forEach { (k, v) -> if (k in setOf("theme", "reminders", "reminderHour", "breakReminder")) addProperty(k, v) }
        })
        root.add("operation", JsonObject().apply {
            addProperty("category", if (category in categories) category else "其他")
            addProperty("note", note.take(300))
        })
        if (lastFault != null) {
            // R16：默认报告只导出白名单错误代码/操作类别；异常原文可能夹带私人内容，留在本机单独审查。
            val code = faultCode(lastFault.source)
            root.add("lastFault", JsonObject().apply {
                addProperty("code", code)
                addProperty("category", faultCategory(code))
                addProperty("at", lastFault.at)
            })
        }
        root.add("excluded", JsonArray().apply {
            listOf("题图与原始附件", "学习笔记与任务标题", "账号与 API 密钥", "完整数据库", "助手状态与聊天记录")
                .forEach { add(it) }
        })
        return com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(root)
    }

    private val sourceCodes = mapOf(
        "保存操作" to "save", "导入PDF" to "pdf-import", "保存文字资料" to "text-save",
        "资料OCR" to "ocr", "课表识别" to "timetable-ai", "AI分题" to "split-ai",
        "目录识别" to "toc-ai", "题目追问" to "follow-up", "AI分析" to "analysis-ai",
        "讲题反馈" to "explain-ai", "结束整卷" to "paper-exam-finish", "截图" to "screenshot"
    )

    fun faultCode(source: String): String = sourceCodes[source] ?: "other"

    fun faultCategory(code: String): String = when (code) {
        "save", "text-save", "pdf-import" -> "保存失败"
        "ocr", "analysis-ai", "follow-up", "split-ai", "toc-ai", "explain-ai" -> "其他"
        "timetable-ai" -> "排程与任务"
        "paper-exam-finish" -> "保存失败"
        else -> "其他"
    }
}
