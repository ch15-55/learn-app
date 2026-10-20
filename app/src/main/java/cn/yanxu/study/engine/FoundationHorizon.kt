package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class TrackSummary(
    val id: String,
    val name: String,
    val parent: String,
    val realDone: Int,
    val total: Int,
    val actualRound: Int,
    val projectedFoundationEnd: String,
    val projectedRound2Start: String,
    val round2Placed: Int,
    val status: String,
    val gaps: List<String>,
    val opens: String
)

data class FoundationSummary(
    val foundationEnd: String,
    val complete: Boolean,
    val blockers: List<String>,
    val capacityNote: String,
    val examNote: String,
    val previousEnd: String,
    val changedTasks: Int,
    val unfinished: List<String>,
    val tracks: List<TrackSummary>
)

data class ScopeRow(
    val id: String,
    val trackId: String,
    val nodeId: String,
    val label: String,
    val state: String,
    val reason: String
)

data class FoundationProjection(
    val tasks: List<LearningTask>,
    val assignments: List<TaskAssignment>,
    val summary: FoundationSummary,
    val audit: List<ScopeRow> = emptyList()
)

/**
 * 全程基础投影。只读快照，用内存游标排到最后一条学习线的基础单元。
 * 不写书签、掌握、成绩或已学清单。近程 7/84 天生成器保持原样。
 */
object FoundationHorizon {
    const val RECORD = "foundation-horizon:v1"
    const val AUDIT = "foundation-horizon:audit"
    const val ORIGIN = "horizon"
    const val SAFETY_DAYS = 900
    const val ROUND_ONE_END = "2027-03-31"
    /** 学习线维持间隔。这是产品配置，不是记忆规律。 */
    const val MAINTAIN_INTERVAL_DAYS = 14
    /** 词汇与阅读是英语主项。正常周大约每 7 天有一次可执行的词汇练习，不靠把间隔放到 28 天才补一次。 */
    const val VOCAB_GAP_DAYS = 7
    private val lateTracks = setOf("linear", "probability", "ds", "os")
    private val tracksBySubject = mapOf(
        "math" to listOf("math", "linear", "probability"),
        "cs" to listOf("co", "net", "ds", "os"),
        "cpp" to listOf("cpp"),
        "english" to listOf("english-vocabulary", "english-reading"),
        "politics" to listOf("politics")
    )
    private val known = linkedSetOf(
        "math", "linear", "probability", "co", "net", "ds", "os", "cpp", "english-vocabulary", "english-reading", "politics"
    )

    fun replaces(s: StudySnapshot, t: LearningTask, from: LocalDate) =
        s.replaceable(t, from) && s.identity(t).origin in setOf("generated", ORIGIN)

    fun sourceField(text: String, key: String) =
        text.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("$key：") }?.substringAfter('：').orEmpty()

    fun semesterEnd(s: StudySnapshot) = LocalDate.parse(s.profile.semesterStart).plusWeeks(20)

    /** 第20周结束前沿用已录入课表；之后的时段只是按当前学习窗口估算。 */
    fun slotLabel(s: StudySnapshot, date: LocalDate) = if (date.isBefore(semesterEnd(s))) "已确认" else "预计"

    fun filterTasks(tasks: List<LearningTask>, month: String, track: String, round: String) = tasks.filter { t ->
        (month == "全部" || month.isBlank() || t.date.startsWith(month)) &&
            (track == "全部" || track.isBlank() || sourceField(t.customSource, "学习线") == track) &&
            (round == "全部" || round.isBlank() || sourceField(t.customSource, "轮次") == round)
    }

    fun parentProgress(summary: FoundationSummary, parent: String): Pair<Int, Int> {
        val rows = summary.tracks.filter { it.parent == parent }
        return rows.sumOf { it.realDone } to rows.sumOf { it.total }
    }

    fun exportPlanTasks(s: StudySnapshot): JsonArray {
        val rows = JsonArray()
        s.tasks.filter { s.identity(it).origin == ORIGIN && s.shownInCurrentPlan(it) }.sortedWith(compareBy({ it.date }, { it.id })).forEach { t ->
            val o = JsonObject()
            o.addProperty("id", t.id)
            o.addProperty("nodeId", t.nodeId)
            o.addProperty("date", t.date)
            o.addProperty("title", t.title)
            o.addProperty("minutes", t.minutes)
            o.addProperty("startMinute", s.assignments.find { it.taskId == t.id }?.startMinute ?: 0)
            o.addProperty("difficulty", t.difficulty)
            o.addProperty("source", t.customSource)
            o.addProperty("kind", t.kind)
            rows.add(o)
        }
        return rows
    }

    fun project(source: StudySnapshot, from: LocalDate, notBeforeMinute: Int = 0): FoundationProjection {
        val nodes = source.nodes.sortedBy { it.order }
        val nodeById = nodes.associateBy { it.id }
        val blockers = mutableListOf<String>()
        nodes.forEach { n ->
            n.prerequisites.split(',').filter { it.isNotBlank() }.forEach { p ->
                if (nodeById[p] == null) blockers += "前置知识不存在：$p（${n.title}）"
            }
        }
        val gaps = nodes.filter { trackId(it) !in known }.map { n ->
            Gap(n.id, n.title, "未归入独立学习线，没有排进全程，也不能算已完成")
        }
        val closed = closedTracks(source)
        val required = requiredTracks(source, closed)
        val foundation = mutableListOf<UnitSpec>()
        val round2 = mutableListOf<UnitSpec>()
        val scopeNotes = mutableListOf<ScopeRow>()
        nodes.filter { trackId(it) in known && trackId(it) !in closed }.forEach { n ->
            val track = trackId(n)
            val sections = OwnedBooks.sections(n.id)
            val labels = sections ?: listOf(n.title.ifBlank { n.chapter.ifBlank { n.id } })
            // 2.0.11：词汇线在用户确认了词书范围后，按词书真实的单元数排；
            // 未确认时仍只按配置样本排，范围待核实。
            val vocabScope = if (track == "english-vocabulary") source.vocabularyScope()?.takeIf { it.isUsable() } else null
            if (vocabScope != null) {
                val batches = (vocabScope.unitCount ?: 0).coerceIn(1, 200)
                for (batch in 1..batches) {
                    foundation += UnitSpec(
                        n.id, track, -1, "第${batch}批词（${vocabScope.unitLabel()}）", "页码待核实",
                        explicitId = "${n.id}#vocab#$batch", stepIndex = 0, stepCount = 1
                    )
                }
            } else {
                labels.forEachIndexed { index, label ->
                    val count = stepCount(n, index, label)
                    for (step in 0 until count) {
                        foundation += UnitSpec(n.id, track, index, label, pageNote(n, label, sections != null), stepIndex = step, stepCount = count)
                    }
                }
            }
            round2 += UnitSpec(n.id, track, -1, n.title, pageNote(n, n.title, false), round = "二轮")
        }
        // C11：自报起点之前的单元不再排入新学，但绝不标记完成，也不写掌握。
        val calibratedStarts = source.startCalibrations()
        if (calibratedStarts.isNotEmpty()) {
            foundation.removeAll { calibrationSkips(it.sectionIndex, calibratedStarts[it.nodeId]) }
        }
        if ("english-vocabulary" in required && !scopeKnown(source, "vocabulary-scope")) {
            scopeNotes += ScopeRow("english-vocabulary:scope", "english-vocabulary", "english-129", "词汇范围", "范围待核实", "没有可核对的完整词表。已排任务只覆盖配置样本，不能当作词汇基础结束。")
        }
        if ("english-reading" in required && !scopeKnown(source, "reading-passages")) {
            scopeNotes += ScopeRow("english-reading:scope", "english-reading", "", "阅读篇目", "范围待核实", "没有可核对的篇目清单。已排任务是配置的阅读技能，不能当作真题篇目已经覆盖。")
        }
        required.filter { foundation.none { unit -> unit.trackId == it } }.forEach { id ->
            val name = meta(id).first
            blockers += "$name：启用的学习线没有基础范围"
            scopeNotes += ScopeRow("$id:missing", id, "", name, "范围缺失", "启用的学习线没有基础节点")
        }
        if (foundation.isEmpty() && gaps.isEmpty() && scopeNotes.none { it.state == "范围缺失" }) {
            blockers += "没有配置基础范围"
            return empty(source, blockers, gaps, from, scopeNotes)
        }
        val dropIds = source.tasks.filter { replaces(source, it, from) }.map { it.id }.toSet()
        val baseTasks = source.tasks.filter { it.id !in dropIds }
        val baseAssignments = source.assignments.filter { it.taskId !in dropIds }
        fun unitIdOf(t: LearningTask): String {
            val ident = source.identity(t)
            if (ident.parentId.isNotBlank() && (ident.origin == ORIGIN || t.id.startsWith("h6:"))) return ident.parentId
            val written = sourceField(t.customSource, "单元")
            if (written.isNotBlank() && t.id.startsWith("h6:")) return written
            if (t.id.startsWith("h6:")) return t.id.removePrefix("h6:")
            return ""
        }
        val consumed = mutableSetOf<String>()
        source.tasks.filter { it.finished() }.forEach { t ->
            val unit = unitIdOf(t)
            if (unit.isNotBlank()) consumed += unit
        }
        // 已保留的后续小步不在最初的小节步数里。先放回单元表，才能占住进行中的那一步，或在它完成后继续下一步。
        val knownUnitIds = foundation.map { it.id }.toMutableSet()
        source.tasks.filter { !replaces(source, it, from) }.forEach { t ->
            val unit = unitIdOf(t)
            if (unit.isBlank() || unit in knownUnitIds) return@forEach
            val parts = unit.split('#')
            if (parts.size != 3) return@forEach
            val section = parts[1].toIntOrNull() ?: return@forEach
            val step = parts[2].toIntOrNull() ?: return@forEach
            if (step < 1) return@forEach
            val sample = foundation.find { it.nodeId == parts[0] && it.sectionIndex == section } ?: return@forEach
            val revived = sample.copy(stepIndex = step, stepCount = step + 1, explicitId = null)
            foundation += revived
            knownUnitIds += revived.id
        }
        val holds = mutableListOf<Hold>()
        baseTasks.filter { it.date >= from.toString() && it.status != "已延期" && !it.finished() }.sortedBy { it.date }.forEach { t ->
            val endMinute = source.assignments.find { it.taskId == t.id }?.endMinute ?: t.minutes
            val bound = unitIdOf(t)
            val unit = if (bound.isNotBlank()) foundation.find { it.id == bound } else null
            if (unit != null) holds += Hold(unit.id, LocalDate.parse(t.date), endMinute)
            else if (bound.isBlank() && t.kind != "二轮" && t.kind != "二轮巩固") {
                foundation.filter { it.nodeId == t.nodeId && it.id !in consumed && holds.none { hold -> hold.unitId == it.id } }
                    .minWithOrNull(compareBy<UnitSpec>({ it.sectionIndex }, { it.stepIndex }))
                    ?.let { holds += Hold(it.id, LocalDate.parse(t.date), endMinute) }
            }
        }
        val extras = mutableListOf<UnitSpec>()
        foundation.groupBy { it.nodeId to it.sectionIndex }.forEach { (key, units) ->
            val (nodeId, sectionIndex) = key
            if (sectionIndex < 0 || sectionIndex < completedSections(source, nodeId)) return@forEach
            val doneSteps = units.map { it.stepIndex }.filter { units.first { unit -> unit.stepIndex == it }.id in consumed }
            if (doneSteps.isEmpty()) return@forEach
            val maxDone = doneSteps.max()
            val maxPlanned = units.maxOf { it.stepIndex }
            val waitingOnHold = holds.any { hold -> units.any { it.id == hold.unitId && it.stepIndex >= maxDone } }
            if (maxDone >= maxPlanned && !waitingOnHold) {
                val sample = units.first()
                val next = maxPlanned + 1
                extras += sample.copy(stepIndex = next, stepCount = next + 1, explicitId = null)
            }
        }
        foundation += extras
        val done = mutableSetOf<String>()
        foundation.groupBy { it.nodeId to it.sectionIndex }.forEach { (key, units) ->
            if (key.second >= 0 && key.second < completedSections(source, key.first)) units.forEach { done += it.id }
        }
        // 开始日之前还留着的未完成任务不会被这次重排删掉。它们不能算做完，也不能再生成同一个 id。
        val keptEarlier = baseTasks.filter { it.date < from.toString() && !it.finished() && it.status != "已延期" }
            .map { unitIdOf(it) }.filter { it.isNotBlank() }.toSet()
        val occupied = (holds.map { it.unitId } + keptEarlier).toSet()
        val ready = (done + consumed).toMutableSet()
        val placed = mutableListOf<LearningTask>()
        val slots = mutableListOf<TaskAssignment>()
        var scheduledTasks = baseTasks
        var scheduledAssignments = baseAssignments
        var day = from
        val lastAllowed = from.plusDays((SAFETY_DAYS - 1).toLong())
        var end: LocalDate? = null
        var idle = 0
        fun leftOf(track: String) = foundation.filter { it.trackId == track && it.id !in ready }
        fun schedulableLeft() = known.any { leftOf(it).isNotEmpty() }
        fun live() = source.copy(tasks = scheduledTasks, assignments = scheduledAssignments)
        val roundLimit = LocalDate.parse(ROUND_ONE_END)
        val blocksRound = if ("english-vocabulary:scope" in scopeNotes.map { it.id }) setOf("english-vocabulary") else emptySet()
        val vocabNode = nodeById.values.firstOrNull { trackId(it) == "english-vocabulary" }
        var vocabBatch = baseTasks.mapNotNull { t ->
            Regex("""#practice#(\d+)$""").find(unitIdOf(t))?.groupValues?.get(1)?.toIntOrNull()
        }.maxOrNull() ?: 0
        fun hasRound(track: String) = scheduledTasks.any { sourceField(it.customSource, "学习线") == track && it.kind == "二轮" }
        fun needsFirstRound(track: String, readyNow: Set<String>): Boolean {
            if (track in blocksRound) return false
            val units = foundation.filter { it.trackId == track }
            return units.isNotEmpty() && units.all { it.id in readyNow } && !hasRound(track)
        }
        fun vocabGap(on: LocalDate): Int {
            val dates = scheduledTasks.filter { sourceField(it.customSource, "学习线") == "english-vocabulary" }.map { LocalDate.parse(it.date) }
            val last = dates.maxOrNull() ?: return ChronoUnit.DAYS.between(LocalDate.parse(source.profile.startDate), on).toInt().coerceAtLeast(0)
            return ChronoUnit.DAYS.between(last, on).toInt().coerceAtLeast(0)
        }
        fun vocabOwed(): Boolean {
            if (vocabNode == null) return false
            val last = scheduledTasks.filter { sourceField(it.customSource, "学习线") == "english-vocabulary" }.map { LocalDate.parse(it.date) }.maxOrNull()
            val fromDate = last ?: LocalDate.parse(source.profile.startDate)
            return ChronoUnit.DAYS.between(fromDate, roundLimit) >= VOCAB_GAP_DAYS.toLong()
        }
        var maintain = !schedulableLeft() || holds.any { it.date >= from }
        // 基础排完的当天，二轮名额已经用过。下一天仍要留下首次衔接和词汇练习，不能把循环条件提前关掉。
        while (!day.isAfter(lastAllowed) && !day.isAfter(roundLimit) && (schedulableLeft() || maintain || known.any { needsFirstRound(it, ready) } || vocabOwed())) {
            holds.filter { !it.date.isAfter(day) }.forEach { ready += it.unitId }
            maintain = false
            val memory = live()
            val today = mutableSetOf<String>()
            val budget = Planner.suggestedMinutes(source, day)
            val usedToday = memory.tasks.dayTotalMinutes(day.toString())
            var left = (budget - usedToday).coerceAtLeast(0)
            val perSubject = mutableMapOf<String, Int>()
            memory.tasks.filter { it.date == day.toString() && it.status != "已延期" }.forEach { t ->
                val sub = subjectOf(t.nodeId, nodeById)
                perSubject[sub] = (perSubject[sub] ?: 0) + 1
            }
            val opened = priority(source, day).filter { open(source, it, day, foundation, ready) }
            val needFoundation = opened.filter { nextReady(it, foundation, ready, today, nodeById, occupied) != null }
            val needRound = known.filter { track ->
                val units = foundation.filter { it.trackId == track }
                track !in blocksRound && units.isNotEmpty() && units.all { it.id in ready } &&
                    (round2.any { it.trackId == track && it.id !in ready && it.id !in occupied } || needsKeep(source, track, day, round2, ready, occupied))
            }
            val overdue = needRound.any { gapDays(it, day, placed, holds, foundation) >= MAINTAIN_INTERVAL_DAYS }
            val fitsBoth = left >= BlockPolicy.MIN_ANY * 2
            val vocabHold = if (vocabNode != null && vocabGap(day) >= VOCAB_GAP_DAYS) min(20, left) else 0
            val reserve = when {
                overdue && needRound.isNotEmpty() -> min(30, left)
                needFoundation.isNotEmpty() && needRound.isNotEmpty() && fitsBoth -> BlockPolicy.MIN_ANY
                else -> 0
            }
            val protectedMinutes = min(left, reserve + vocabHold)
            // 一天只够一块时，偶数天继续基础，奇数天补最久未排的二轮。选哪一条仍按欠期，不用日期轮转科目。
            val tight = needFoundation.isNotEmpty() && needRound.isNotEmpty() && !fitsBoth
            val serial = ChronoUnit.DAYS.between(LocalDate.parse(source.profile.startDate), day).toInt().coerceAtLeast(0)
            val tail = !schedulableLeft() && known.none { needsFirstRound(it, ready) }
            val placeRoundToday = needRound.isNotEmpty() && (overdue || (!tail && (!tight || serial % 2 == 1)))
            val placeFoundationToday = needFoundation.isNotEmpty() && left - protectedMinutes >= BlockPolicy.MIN_ANY && (!tight || serial % 2 == 0)
            var placedToday = 0
            fun placeVocabPractice(minGap: Int) {
                val node = vocabNode ?: return
                if (day.isBefore(opensOn(source, "english-vocabulary"))) return
                if (vocabGap(day) < minGap || left < BlockPolicy.MIN_ANY) return
                if (scheduledTasks.any { it.date == day.toString() && it.nodeId == node.id && it.kind == "复习" && it.status != "已延期" }) return
                val count = perSubject["english"] ?: 0
                if (count >= BlockPolicy.MAX_BLOCKS_PER_SUBJECT) return
                if (count >= 1 && left < BlockPolicy.MIN_ANY) return
                val recorded = (source.record<List<String>>("vocabulary-history").orEmpty() + source.progress(node.id).wordPairs().map { it.first })
                    .map { it.trim() }.filter { it.isNotBlank() }.distinct()
                val n = vocabBatch + 1
                val spec = UnitSpec(node.id, "english-vocabulary", -1, "第${n}批词", "页码待核实", "复习", "${node.id}#practice#$n", 0, 1)
                val read = if (recorded.isEmpty()) "先在手头的文章或词书里标出这一小批词。完整词表尚未核对，这一步不代表词汇基础结束。"
                    else "回看已记录词的语境义。还没记下来的词不算已经背过。"
                val practice = if (recorded.isEmpty()) "从当前阅读里圈出10个还没记过的词，写下词性和一句语境义。没有词表时这一步只是选词，不把它们记成已经背完。"
                    else "只复习已经记录的这些词：${recorded.take(8).joinToString("、")}。没有新的真实记录就不增加已学词数。"
                val book = OwnedBooks.book(node.id).ifBlank { node.resource.ifBlank { "词汇" } }
                val text = sourceText(book, n, "英语 → 词汇练习", read, practice, "复习", spec, "无", "选词或复习已记录的词")
                val target = min(30, left)
                val chosen = chooseSlot(live(), day, target, anchorOf("english"), if (day == from) notBeforeMinute else 0) ?: return
                val minutes = min(target, chosen.second).coerceAtMost(left)
                if (minutes < BlockPolicy.MIN_ANY) return
                vocabBatch = n
                val task = LearningTask("h6:${spec.id}", node.id, day.toString(), "词汇练习 · 第${n}批", minutes, "复习", difficulty = 1, customSource = text)
                val assignment = TaskAssignment(task.id, task.id, day.toString(), chosen.first, chosen.first + minutes)
                placed += task
                slots += assignment
                today += spec.id
                scheduledTasks = scheduledTasks + task
                scheduledAssignments = scheduledAssignments + assignment
                left -= minutes
                perSubject["english"] = count + 1
                placedToday++
            }
            if (placeFoundationToday) {
                val neverPlaced = opened.filter { track ->
                    placed.none { sourceField(it.customSource, "学习线") == track } &&
                        holds.none { hold -> foundation.any { it.id == hold.unitId && it.trackId == track } }
                }
                val foundationOrder = (neverPlaced + opened).distinct()
                for (track in foundationOrder) {
                    if (left < BlockPolicy.MIN_ANY) break
                    val unit = nextReady(track, foundation, ready, today, nodeById, occupied) ?: continue
                    val node = nodeById[unit.nodeId] ?: continue
                    val subject = subjectOf(node.id, nodeById)
                    val count = perSubject[subject] ?: 0
                    if (count >= BlockPolicy.MAX_BLOCKS_PER_SUBJECT) continue
                    if (count >= 1 && left < BlockPolicy.MIN_MAIN) continue
                    if (scheduledTasks.any { it.date == day.toString() && it.nodeId == node.id && it.kind == "基础" && it.status != "已延期" }) continue
                    val hold = if (placeRoundToday && needRound.isNotEmpty()) protectedMinutes else vocabHold
                    if (left - hold < BlockPolicy.MIN_ANY) continue
                    val target = examAdjustedMinutes(min(BlockPolicy.target(subject, "基础"), left - hold), source.examFactor(day))
                    val chosen = chooseSlot(live(), day, target, anchorOf(subject), earliestMinute(unit, day, from, notBeforeMinute, holds, slots, foundation, nodeById)) ?: continue
                    if (!BlockPolicy.fitsWholeBlock(target, chosen.second, unit.stepCount > 1)) continue
                    val minutes = min(target, chosen.second).coerceAtMost(left - hold)
                    if (minutes < BlockPolicy.MIN_ANY) continue
                    val task = emit(source, node, unit, day, minutes, "基础", foundation)
                    val assignment = TaskAssignment(task.id, task.id, day.toString(), chosen.first, chosen.first + minutes)
                    placed += task
                    slots += assignment
                    today += unit.id
                    scheduledTasks = scheduledTasks + task
                    scheduledAssignments = scheduledAssignments + assignment
                    left -= minutes
                    perSubject[subject] = count + 1
                    placedToday++
                }
            }
            if (vocabGap(day) >= VOCAB_GAP_DAYS) placeVocabPractice(VOCAB_GAP_DAYS)
            if (placeRoundToday && left >= BlockPolicy.MIN_ANY) {
                val options = needRound.filter { track ->
                    val sample = round2.firstOrNull { it.trackId == track } ?: foundation.firstOrNull { it.trackId == track } ?: return@filter false
                    val subject = subjectOf(sample.nodeId, nodeById)
                    val count = perSubject[subject] ?: 0
                    count < BlockPolicy.MAX_BLOCKS_PER_SUBJECT && (count == 0 || left >= BlockPolicy.MIN_MAIN)
                }
                if (options.isNotEmpty()) {
                    val ordered = options.sortedWith(compareByDescending<String> { if (needsFirstRound(it, ready)) 1 else 0 }.thenByDescending { gapDays(it, day, placed, holds, foundation) })
                    fun nodeHeld(nodeId: String) = holds.any { hold -> foundation.any { it.id == hold.unitId && it.nodeId == nodeId } }
                    for (track in ordered) {
                        val pendingRound = round2.firstOrNull { it.trackId == track && it.id !in ready && it.id !in occupied && it.id !in today && !nodeHeld(it.nodeId) }
                        // 2.0.10：二轮巩固先解析出**具体复习范围**，再排任务；
                        // 不再用「这一条学习线」这种泛指范围顶替内容范围。
                        val keep = if (pendingRound == null) keepTarget(source, track, foundation, nodeById) else null
                        val node = when {
                            pendingRound != null -> nodeById[pendingRound.nodeId] ?: continue
                            keep != null -> nodeById[keep.nodeId] ?: continue
                            else -> continue
                        }
                        val unit = pendingRound ?: keepUnit(track, keep ?: continue, day)
                        val kind = if (pendingRound == null) "二轮巩固" else "二轮"
                        if (scheduledTasks.any { it.date == day.toString() && it.nodeId == node.id && it.kind == kind && it.status != "已延期" }) continue
                        if (unit.id in ready || unit.id in occupied || unit.id in today) continue
                        val subject = subjectOf(node.id, nodeById)
                        val baseTarget = min(BlockPolicy.target(subject, if (pendingRound == null) "复习" else "二轮"), left)
                        val target = if (gapDays(track, day, placed, holds, foundation) >= MAINTAIN_INTERVAL_DAYS) min(baseTarget, 30) else baseTarget
                        val gateMinute = holds.filter { it.date == day && foundation.any { unit -> unit.id == it.unitId && unit.trackId == track } }.maxOfOrNull { it.endMinute } ?: 0
                        val chosen = chooseSlot(source.copy(tasks = scheduledTasks, assignments = scheduledAssignments), day, target, anchorOf(subject), max(if (day == from) notBeforeMinute else 0, gateMinute)) ?: continue
                        val minutes = min(target, chosen.second).coerceAtMost(left)
                        if (minutes < BlockPolicy.MIN_ANY) continue
                        val task = if (pendingRound == null) emitKeep(source, node, unit, day, minutes, keep ?: continue) else emit(source, node, unit, day, minutes, "二轮", foundation)
                        val assignment = TaskAssignment(task.id, task.id, day.toString(), chosen.first, chosen.first + minutes)
                        placed += task
                        slots += assignment
                        today += unit.id
                        scheduledTasks = scheduledTasks + task
                        scheduledAssignments = scheduledAssignments + assignment
                        left -= minutes
                        perSubject[subject] = (perSubject[subject] ?: 0) + 1
                        placedToday++
                        break
                    }
                }
            }
            placeVocabPractice(VOCAB_GAP_DAYS)
            ready += today
            if (!schedulableLeft() && end == null) end = day
            val continueHandoff = known.any { needsFirstRound(it, ready) }
            if (!schedulableLeft() && !continueHandoff && !vocabOwed()) break
            if (placedToday == 0 && waiting(source, day, foundation, ready, nodeById, occupied)) {
                val next = nextGate(source, day)
                if (next != null && next.isAfter(day) && !next.isAfter(roundLimit)) {
                    day = next
                    idle = 0
                    continue
                }
            }
            if (placedToday == 0) {
                val leftIds = foundation.filter { it.id !in ready }.map { it.id }.toSet()
                val nextHold = holds.filter { it.unitId in leftIds && it.date.isAfter(day) }.minOfOrNull { it.date }
                if (leftIds.isNotEmpty() && leftIds.all { it in occupied } && nextHold != null && !nextHold.isAfter(roundLimit)) {
                    day = nextHold
                    idle = 0
                    continue
                }
            }
            if (placedToday == 0) idle++ else idle = 0
            if (idle >= 60) {
                blockers += "连续60天没有可用学习时段或可推进的基础单元"
                break
            }
            day = day.plusDays(1)
        }
        if (schedulableLeft() && end == null && day.isAfter(lastAllowed)) blockers += "排到第${SAFETY_DAYS}天仍有基础单元未安排"
        val unscheduled = foundation.filter { it.id !in ready }.map { it.id }
        val unfinished = unscheduled + gaps.map { it.nodeId } + scopeNotes.map { it.id }
        if (gaps.isNotEmpty()) blockers += gaps.map { "${it.title}：${it.reason}" }
        val structural = blockers.none { it.startsWith("前置知识不存在") || it.startsWith("连续") || it.startsWith("排到") || it.startsWith("没有配置") || it.endsWith("没有基础范围") }
        val complete = unscheduled.isEmpty() && scopeNotes.isEmpty() && gaps.isEmpty() && end != null && structural
        val endText = (end ?: placed.filter { sourceField(it.customSource, "轮次") == "基础" }.maxOfOrNull { it.date }?.let { LocalDate.parse(it) })?.toString().orEmpty()
        val capacity = "第20周（${semesterEnd(source)}）之后的大学课表还没确认。这段时间按当前每周学习窗口估算容量，时段标为预计，每日目标分钟没有提高。可在课表与时间里修改。"
        val kept = baseTasks.filter { it.date >= from.toString() && it.status != "已延期" }
        val trackRows = known.mapNotNull { id ->
            val units = foundation.filter { it.trackId == id }
            if (units.isEmpty()) null else {
                val (name, parent, _) = meta(id)
                val real = units.count { it.id in done }
                val endDates = placed.filter { sourceField(it.customSource, "学习线") == id && sourceField(it.customSource, "轮次") == "基础" }.map { it.date } +
                    kept.mapNotNull { t -> source.identity(t).parentId.takeIf { pid -> units.any { it.id == pid } }?.let { t.date } }
                val r2Dates = placed.filter { sourceField(it.customSource, "学习线") == id && it.kind == "二轮" }.map { it.date }
                val pageGaps = units.map { it.pageNote }.filter { "待核实" in it }.distinct()
                val blockedRound = id in blocksRound
                val status = when {
                    !blockedRound && real == units.size -> "已完成"
                    real > 0 -> "进行中"
                    else -> "尚未开始"
                }
                TrackSummary(
                    id, name, parent, real, units.size,
                    if (!blockedRound && real == units.size) 2 else 1,
                    if (blockedRound) "" else if (real == units.size && endDates.isEmpty()) "已完成" else endDates.maxOrNull().orEmpty(),
                    if (blockedRound) "" else r2Dates.minOrNull().orEmpty(),
                    if (blockedRound) 0 else r2Dates.size,
                    status,
                    pageGaps,
                    opensOn(source, id).toString()
                )
            }
        }.filter { it.total > 0 }
        val shownEnd = end ?: placed.filter { sourceField(it.customSource, "轮次") == "基础" }.maxOfOrNull { it.date }?.let { LocalDate.parse(it) }
        val audit = foundation.map { unit ->
            val state = when {
                unit.id in done -> "已完成"
                unit.id in ready -> "已安排"
                else -> "暂未安排"
            }
            val reason = when (state) {
                "已完成" -> "纸书小节已结束"
                "已安排" -> if (unit.id in occupied) "保留的未完成任务占着这一步" else "已排入当前计划"
                else -> "一轮目标 $ROUND_ONE_END 前没有排入"
            }
            ScopeRow(unit.id, unit.trackId, unit.nodeId, unit.sectionLabel, state, reason)
        } + round2.map { unit ->
            // 二轮单元也要有去向：重排时可能被换成别的二轮，也可能被当天空档或轮次窗口挤掉，
            // 没有这一行，内容就会在计划里无声消失（用户看不到它去了哪里）。
            val state = when {
                unit.id in consumed -> "已完成"
                unit.id in ready -> "已安排"
                else -> "暂未安排"
            }
            val reason = when (state) {
                "已完成" -> "这一节二轮已经学过"
                "已安排" -> "已排入当前计划"
                else -> "二轮待排：当天空档或轮次窗口不够，还没有排进去"
            }
            ScopeRow(unit.id, unit.trackId, unit.nodeId, unit.sectionLabel, state, reason)
        } + scopeNotes + gaps.map { ScopeRow(it.nodeId, "未归类", it.nodeId, it.title, "范围缺失", it.reason) }
        return FoundationProjection(
            placed, slots,
            FoundationSummary(endText, complete, blockers.distinct(), capacity, examNote(source, shownEnd, complete), "", 0, unfinished, trackRows),
            audit
        )
    }

    private fun empty(source: StudySnapshot, blockers: List<String>, gaps: List<Gap>, from: LocalDate, scopeNotes: List<ScopeRow> = emptyList()) = FoundationProjection(
        emptyList(), emptyList(),
        FoundationSummary("", false, blockers.distinct(), "", examNote(source, null, false), "", 0, gaps.map { it.nodeId } + scopeNotes.map { it.id }, emptyList()),
        scopeNotes
    )

    private fun examNote(source: StudySnapshot, end: LocalDate?, fullyScheduled: Boolean): String {
        val exam = runCatching { LocalDate.parse(source.goal.examDate) }.getOrNull()
        val provisional = if (source.goal.provisional) "考试日期本身是预计。" else "考试日期按当前配置计算。"
        if (!fullyScheduled || end == null) {
            val until = end?.toString() ?: ROUND_ONE_END
            return "当前计划排到 $until，一轮目标 $ROUND_ONE_END。$provisional"
        }
        if (exam == null) return "预计基础结束 $end。$provisional"
        val late = ChronoUnit.DAYS.between(exam, end)
        return if (late > 0) "预计基础结束 $end，比考试日期 $exam 晚 $late 天。范围没有删减，每日时长没有提高。$provisional"
        else "预计基础结束 $end，不晚于考试日期 $exam。$provisional"
    }

    private fun emit(source: StudySnapshot, node: SyllabusNode, unit: UnitSpec, day: LocalDate, minutes: Int, round: String, foundation: List<UnitSpec>): LearningTask {
        val progress = source.progress(node.id)
        val sameSection = round == "基础" && unit.sectionIndex == completedSections(source, node.id)
        val planned = progress.copy(
            sectionIndex = unit.sectionIndex.coerceAtLeast(0),
            locator = if (sameSection && progress.locatorSection == progress.sectionIndex) progress.locator else "",
            nextExercise = if (sameSection) progress.nextExercise else "",
            sectionFinished = false
        )
        val material = StudyMaterials.assignment(node, minutes, max(1, unit.sectionIndex + 1), planned)
        val deps = if (round == "基础") node.prerequisites.ifBlank { "无" } else foundation.filter { it.nodeId == node.id }.joinToString(",") { it.id }.ifBlank { "无" }
        val split = round == "基础" && unit.stepCount > 1
        val practice = when {
            round != "基础" -> "沿「${unit.sectionLabel}」做配套强化或综合练习。真实错题出现后只替换尚未开始的这一项，这里不预写会错的题号。"
            split && unit.stepIndex == 0 -> "这一步只核对讲解里的定义，不做本节习题。习题留到下一步。"
            else -> material.practice
        }
        val read = when {
            round != "基础" -> "回看「${unit.sectionLabel}」的适用条件和易混点。这是预计进入二轮，只有该学习线基础真正完成后才算实际二轮。"
            split && unit.stepIndex == 0 -> "只读「${unit.sectionLabel}」的讲解或例题。这一步结束不等于本节结束。"
            split -> "不重复上一小步已经读过的部分。沿书签继续「${unit.sectionLabel}」。"
            else -> material.read
        }
        val text = sourceText(material.book, if (round == "基础") material.step else 1, "${node.chapter} → ${unit.sectionLabel}", read, practice, round, unit, deps, node.objective)
        val title = if (round == "基础") material.title else "二轮 · ${node.title}"
        return LearningTask("h6:${unit.id}", node.id, day.toString(), title, minutes, round, difficulty = if (round == "基础") 1 else 2, customSource = text)
    }

    /**
     * 2.0.10：二轮巩固任务写清**具体范围**。
     *
     * 原来这里写的是「本周回看这一学习线已经学过的范围」，单元也只有 `学习线#keep#年-周`，
     * 配卷时解析不出小节与节点，于是这一类任务全部落到「无范围」。
     * 现在材料点名到具体知识点与小节、写明复习目标、轮次和依赖；
     * 没有真实依据时明确标成预测依赖，不把「排过了」写成「学过了」。
     */
    private fun emitKeep(source: StudySnapshot, node: SyllabusNode, unit: UnitSpec, day: LocalDate, minutes: Int, target: KeepTarget): LearningTask {
        val book = OwnedBooks.book(node.id).ifBlank { node.resource.ifBlank { meta(unit.trackId).first } }
        val objective = node.objective.ifBlank { "复看${meta(unit.trackId).first}这一节已学内容" }
        val read = if (target.planned) {
            "回看「${target.sectionLabel}」这一节：$objective。这一节按计划还没完成，属于预测依赖；真正开始前先把它学完，再回来复看同一节。"
        } else {
            "回看「${target.sectionLabel}」这一节：$objective。依据是${target.basis}，复看同一节，不换小节。"
        }
        val practice = "复看这一节的薄弱点和已有错题。没有真实错题就只复述要点，不编造错题，也不升级三轮，不重复排一份新学任务。"
        val deps = keepDependencies(source, node)
        val text = sourceText(
            book, 1, "${node.chapter} → ${target.sectionLabel}", read, practice,
            "二轮巩固", unit, deps, objective, unit.contentId ?: unit.id
        )
        return LearningTask("h6:${unit.id}", node.id, day.toString(), "二轮巩固 · ${target.sectionLabel}", minutes, "二轮巩固", difficulty = 1, customSource = text)
    }

    /**
     * 二轮巩固的前置：写实际完成依据。
     * 还没完成的前置标成「预测依赖」，不让未来的计划冒充已经学过。
     */
    private fun keepDependencies(source: StudySnapshot, node: SyllabusNode): String {
        val prereq = node.prerequisites.split(',').map { it.trim() }.filter { it.isNotBlank() }
        if (prereq.isEmpty()) return "无"
        return prereq.joinToString(",") { pid ->
            val learned = source.tasks.any { it.nodeId == pid && it.finished() } ||
                source.mastery.any { it.nodeId == pid && it.state in 2..4 }
            if (learned) pid else "$pid（预测依赖：尚未完成）"
        }
    }

    private fun sourceText(book: String, step: Int, chapter: String, read: String, practice: String, round: String, unit: UnitSpec, deps: String, objective: String, scopeId: String = unit.id) = buildString {
        appendLine("书籍：$book")
        appendLine("小步序号：$step")
        appendLine("章节：$chapter")
        appendLine("今天只读：$read")
        appendLine("今天只做：$practice")
        appendLine("收尾：完成对应5题小测；时间到了可以停，不追加整章任务。")
        appendLine("轮次：$round")
        appendLine("单元：$scopeId")
        appendLine("学习线：${unit.trackId}")
        appendLine("小节：${unit.sectionLabel}")
        appendLine("范围：${unit.sectionLabel} · 第${unit.stepIndex + 1}/${unit.stepCount.coerceAtLeast(1)}步")
        appendLine("依赖：$deps")
        appendLine("页码：${unit.pageNote}")
        appendLine("目标：$objective")
        append("绑定：task-quiz:h6:${unit.id}")
    }

    private fun nextReady(track: String, foundation: List<UnitSpec>, ready: Set<String>, today: Set<String>, nodes: Map<String, SyllabusNode>, occupied: Set<String> = emptySet()): UnitSpec? {
        val list = foundation.filter { it.trackId == track && it.id !in ready && it.id !in today && it.id !in occupied }
        val head = list.minWithOrNull(compareBy<UnitSpec>({ nodes[it.nodeId]?.order ?: 0 }, { it.sectionIndex }, { it.stepIndex })) ?: return null
        if (readyUnit(head, foundation, ready, nodes)) return head
        val prereq = nodes[head.nodeId]?.prerequisites?.split(',')?.filter { it.isNotBlank() }?.toSet().orEmpty()
        return list.filter { it.nodeId in prereq && readyUnit(it, foundation, ready, nodes) }
            .minWithOrNull(compareBy<UnitSpec>({ nodes[it.nodeId]?.order ?: 0 }, { it.sectionIndex }, { it.stepIndex }))
    }

    private fun readyUnit(unit: UnitSpec, foundation: List<UnitSpec>, ready: Set<String>, nodes: Map<String, SyllabusNode>): Boolean {
        val node = nodes[unit.nodeId] ?: return false
        val earlier = foundation.filter { it.nodeId == unit.nodeId && it.sectionIndex == unit.sectionIndex && it.stepIndex < unit.stepIndex }
        if (earlier.any { it.id !in ready }) return false
        return node.prerequisites.split(',').filter { it.isNotBlank() }.all { pid ->
            val prior = foundation.filter { it.nodeId == pid }
            prior.isNotEmpty() && prior.all { it.id in ready }
        }
    }

    private fun needsKeep(source: StudySnapshot, track: String, day: LocalDate, round2: List<UnitSpec>, ready: Set<String>, reserved: Set<String>): Boolean {
        if (round2.any { it.trackId == track && it.id !in ready && it.id !in reserved }) return false
        val id = keepId(track, day)
        return id !in ready && id !in reserved
    }

    private fun keepUnit(track: String, target: KeepTarget, day: LocalDate) = UnitSpec(
        nodeId = target.nodeId,
        trackId = track,
        sectionIndex = target.sectionIndex,
        sectionLabel = target.sectionLabel,
        pageNote = target.pageNote,
        round = "二轮巩固",
        explicitId = keepId(track, day),
        contentId = keepContentId(target.nodeId, target.sectionIndex)
    )

    /** 二轮巩固的内容单元：节点 + 小节 + 轮次。与讲解步、练习步、二轮单元都不同，卷不能互相借。 */
    fun keepContentId(nodeId: String, sectionIndex: Int) = "$nodeId#$sectionIndex#keep"

    /**
     * 2.0.10：二轮巩固要复习的**具体范围**。
     *
     * 优先用真实学过的依据（真实错题 > 已完成的任务 > 掌握度 > 复习安排），
     * 同级按知识点顺序取，排出来的结果确定、可解释、可重放。
     * 完全没有真实依据时退回本学习线已排到的最后一节，并标成**预测依赖**，
     * 不能把「排过了」写成「学过了」。
     */
    private data class KeepTarget(
        val nodeId: String,
        val sectionIndex: Int,
        val sectionLabel: String,
        val pageNote: String,
        val basis: String,
        val planned: Boolean
    )

    private fun keepTarget(
        source: StudySnapshot,
        track: String,
        foundation: List<UnitSpec>,
        nodeById: Map<String, SyllabusNode>
    ): KeepTarget? {
        val units = foundation.filter { it.trackId == track }
        if (units.isEmpty()) return null
        val nodeOrder = { id: String -> nodeById[id]?.order ?: 0 }
        val evidence = units.mapNotNull { unit ->
            val node = nodeById[unit.nodeId] ?: return@mapNotNull null
            val wrongCount = source.wrong.count { it.nodeId == node.id && !it.resolved }
            val done = source.tasks.any { it.nodeId == node.id && it.finished() }
            val mastered = source.mastery.any { it.nodeId == node.id && it.state in 2..4 }
            val review = source.reviews.any { it.nodeId == node.id }
            val rank = when {
                wrongCount > 0 -> 0
                done -> 1
                mastered -> 2
                review -> 3
                else -> return@mapNotNull null
            }
            Triple(rank, -wrongCount, unit)
        }.minWithOrNull(compareBy({ it.first }, { it.second }, { nodeOrder(it.third.nodeId) }))
        val chosen = evidence?.third
        if (chosen != null) {
            val node = nodeById[chosen.nodeId] ?: return null
            val section = reviewedSection(source, node.id)
            return KeepTarget(
                nodeId = node.id,
                sectionIndex = section,
                sectionLabel = sectionLabelOf(node, section),
                pageNote = "页码待核实",
                basis = when {
                    source.wrong.any { it.nodeId == node.id && !it.resolved } -> "真实错题"
                    source.tasks.any { it.nodeId == node.id && it.finished() } -> "已完成的任务"
                    source.mastery.any { it.nodeId == node.id && it.state in 2..4 } -> "掌握度记录"
                    else -> "复习安排"
                },
                planned = false
            )
        }
        // 没有真实依据：退回本学习线排到最后的单元，并明确这是预测依赖。
        val last = units.maxWithOrNull(compareBy({ nodeOrder(it.nodeId) }, { it.sectionIndex }, { it.stepIndex })) ?: return null
        val node = nodeById[last.nodeId] ?: return null
        val section = last.sectionIndex.coerceAtLeast(0)
        return KeepTarget(
            nodeId = node.id,
            sectionIndex = section,
            sectionLabel = sectionLabelOf(node, section),
            pageNote = "页码待核实",
            basis = "预测依赖：这一节按计划还没完成",
            planned = true
        )
    }

    /** 学生真正走到的那一节：书签已完成的小节数减一；没有进度就取第一节。 */
    private fun reviewedSection(source: StudySnapshot, nodeId: String): Int {
        val total = OwnedBooks.sectionCount(nodeId)
        val done = completedSections(source, nodeId)
        return (done - 1).coerceIn(0, maxOf(0, total - 1))
    }

    private fun sectionLabelOf(node: SyllabusNode, sectionIndex: Int): String =
        OwnedBooks.sections(node.id)?.getOrNull(sectionIndex) ?: node.title

    private fun keepId(track: String, day: LocalDate): String {
        val week = day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        val year = day.get(IsoFields.WEEK_BASED_YEAR)
        return "$track#keep#$year-W$week"
    }

    private fun waiting(source: StudySnapshot, day: LocalDate, foundation: List<UnitSpec>, ready: Set<String>, nodes: Map<String, SyllabusNode>, occupied: Set<String> = emptySet()): Boolean {
        val pending = known.filter { foundation.any { u -> u.trackId == it && u.id !in ready } && !open(source, it, day, foundation, ready) }
        if (pending.isEmpty()) return false
        val finished = known.any { track ->
            val units = foundation.filter { it.trackId == track }
            units.isNotEmpty() && units.all { it.id in ready }
        }
        // 已有学完的学习线还要排二轮或巩固，不能跳过中间的日子。
        if (finished) return false
        return known.none { track ->
            open(source, track, day, foundation, ready) && nextReady(track, foundation, ready, emptySet(), nodes, occupied) != null
        }
    }

    private fun nextGate(source: StudySnapshot, day: LocalDate): LocalDate? {
        val gates = listOf(semesterEnd(source), opensOn(source, "politics")).filter { it.isAfter(day) }
        return gates.minOrNull()
    }

    private fun open(source: StudySnapshot, track: String, day: LocalDate, foundation: List<UnitSpec>, ready: Set<String>): Boolean {
        if (track !in known) return false
        val started = foundation.any { it.trackId == track && it.id in ready && completedSections(source, it.nodeId) > 0 }
        return !day.isBefore(opensOn(source, track)) || started
    }

    fun opensOn(source: StudySnapshot, track: String): LocalDate {
        val start = LocalDate.parse(source.profile.startDate)
        val configured = when (track) {
            "politics" -> LocalDate.parse(source.profile.politicsStart)
            in lateTracks -> semesterEnd(source)
            else -> start
        }
        if (track == "politics" && source.profile.politicsStart == "2027-07-01" && configured.isAfter(LocalDate.parse(ROUND_ONE_END))) {
            val gate = semesterEnd(source)
            val limit = LocalDate.parse(ROUND_ONE_END)
            return if (!gate.isAfter(limit)) gate else start
        }
        return configured
    }

    private fun priority(source: StudySnapshot, day: LocalDate): List<String> {
        val priorities = if (day.isBefore(semesterEnd(source)))
            listOf("math", "co", "math", "net", "english-reading", "cpp", "english-vocabulary")
        else listOf("math", "co", "linear", "net", "english-reading", "ds", "probability", "os", "cpp", "english-vocabulary")
        val serial = ChronoUnit.DAYS.between(LocalDate.parse(source.profile.startDate), day).toInt().coerceAtLeast(0)
        val rotated = (0 until priorities.size).map { priorities[(serial + it) % priorities.size] }.distinct().toMutableList()
        if (!day.isBefore(opensOn(source, "politics"))) rotated.add(0, "politics")
        val startedLate = lateTracks.filter { id ->
            id !in rotated && source.nodes.any { trackId(it) == id && completedSections(source, it.id) > 0 }
        }
        return (rotated + startedLate).distinct()
    }

    private fun chooseSlot(memory: StudySnapshot, day: LocalDate, target: Int, anchor: Int, earliest: Int): Pair<Int, Int>? {
        val raw = Planner.freeSlots(memory, day).map { MinuteSlot(max(it.start, earliest), it.end) }.filter { it.duration >= BlockPolicy.MIN_ANY }
        if (raw.isEmpty() || target < BlockPolicy.MIN_ANY) return null
        val fitting = raw.filter { it.duration >= target }.map { slot ->
            val start = min(max(anchor, slot.start), slot.end - target)
            start to target
        }
        if (fitting.isNotEmpty()) return fitting.minBy { abs(it.first - anchor) }
        val best = raw.maxBy { it.duration }
        val minutes = min(target, best.duration)
        if (minutes < BlockPolicy.MIN_ANY) return null
        val start = min(max(anchor, best.start), best.end - minutes)
        return start to minutes
    }

    private fun anchorOf(subject: String) = when (subject) {
        "math" -> 540
        "english" -> 1140
        else -> 840
    }

    private fun subjectOf(nodeId: String, nodes: Map<String, SyllabusNode>): String {
        nodes[nodeId]?.subjectId?.let { return it }
        val node = nodes.values.firstOrNull { it.id == nodeId } ?: return "math"
        return meta(trackId(node)).third
    }

    fun trackId(n: SyllabusNode): String {
        val raw = GentlePlanner.track(n)
        return when {
            raw == "preparation" -> "math"
            raw == "english" && n.id == "english-129" -> "english-vocabulary"
            raw == "english" -> "english-reading"
            else -> raw
        }
    }

    private fun meta(id: String) = when (id) {
        "math" -> Triple("高等数学", "数学", "math")
        "linear" -> Triple("线性代数", "数学", "math")
        "probability" -> Triple("概率论与数理统计", "数学", "math")
        "co" -> Triple("计算机组成原理", "408", "cs")
        "net" -> Triple("计算机网络", "408", "cs")
        "ds" -> Triple("数据结构", "408", "cs")
        "os" -> Triple("操作系统", "408", "cs")
        "cpp" -> Triple("C++", "编程基础", "cpp")
        "english-vocabulary" -> Triple("词汇", "英语", "english")
        "english-reading" -> Triple("阅读", "英语", "english")
        "politics" -> Triple("基础学习", "政治", "politics")
        else -> Triple("未归类", "未归类", "cs")
    }

    fun completedSections(s: StudySnapshot, nodeId: String): Int {
        val total = OwnedBooks.sectionCount(nodeId)
        if (s.versions.none { it.id == "book-progress:$nodeId" }) return 0
        val p = s.progress(nodeId)
        return when {
            p.sectionFinished && p.sectionIndex >= total -> total
            p.sectionFinished && p.sectionIndex >= total - 1 && total > 0 -> total
            else -> p.sectionIndex.coerceIn(0, total)
        }
    }

    private fun pageNote(n: SyllabusNode, label: String, listed: Boolean): String {
        if (n.subjectId == "politics") return "教材版本与页码待核实，范围来自已配置知识点，没有编造章节"
        val number = n.id.substringAfterLast('-').toIntOrNull()
        if (listed && n.id.startsWith("cs-") && number in 118..128 && (label.contains("讲解p") || label.contains("· p"))) return label
        return "页码待核实"
    }

    /**
     * 供任务范围解析复用的小步数。与生成全程任务时使用同一规则，
     * 避免「任务说第1步、题卷按第2步出题」这种两套进度。
     */
    fun stepsOf(node: SyllabusNode, sectionIndex: Int): Int {
        val listed = OwnedBooks.sections(node.id)
        val label = listed?.getOrNull(sectionIndex) ?: node.title
        return stepCount(node, sectionIndex, label)
    }

    private fun stepCount(node: SyllabusNode, sectionIndex: Int, label: String): Int {
        val listed = OwnedBooks.sections(node.id)
        if (listed != null) {
            val text = listed.getOrNull(sectionIndex) ?: label
            if (("讲解" in text && "习题" in text) || node.id.startsWith("math-")) return 2
            return 1
        }
        val perSession = (BlockPolicy.target(node.subjectId, "基础") / 7).coerceAtLeast(4)
        if (node.count <= perSession) return 1
        return (node.count + perSession - 1) / perSession
    }

    private fun closedTracks(source: StudySnapshot) = source.versions.mapNotNull { version ->
        if (version.id.startsWith("track-closed:") && version.description.contains("closed")) version.id.removePrefix("track-closed:") else null
    }.toSet()

    private fun requiredTracks(source: StudySnapshot, closed: Set<String>): Set<String> {
        val fromSubjects = source.subjects.flatMap { tracksBySubject[it.id].orEmpty() }.toSet()
        val fromNodes = source.nodes.map { trackId(it) }.filter { it in known }.toSet()
        return (if (source.subjects.isEmpty()) fromNodes else fromSubjects) - closed
    }

    /**
     * 2.0.11：英语范围不再是「字符串长度 > 2」就算数。
     *
     * 空 JSON、任意文本、只填了书名、残缺的目录、未经用户确认的草稿，
     * 都不能把英语基础标成已覆盖；旧记录缺字段时保守按「未覆盖」处理，不删除原内容。
     */
    private fun scopeKnown(source: StudySnapshot, recordId: String): Boolean = when (recordId) {
        cn.yanxu.study.data.VOCABULARY_SCOPE_RECORD -> source.vocabularyScope()?.isUsable() == true
        cn.yanxu.study.data.READING_SCOPE_RECORD -> source.readingScope()?.isUsable() == true
        else -> false
    }

    private fun gapDays(track: String, day: LocalDate, placed: List<LearningTask>, holds: List<Hold>, foundation: List<UnitSpec>): Int {
        val dates = placed.filter { sourceField(it.customSource, "学习线") == track }.map { LocalDate.parse(it.date) } +
            holds.filter { hold -> foundation.any { it.id == hold.unitId && it.trackId == track } }.map { it.date }
        val last = dates.maxOrNull() ?: return 999
        return ChronoUnit.DAYS.between(last, day).toInt().coerceAtLeast(0)
    }

    private fun earliestMinute(
        unit: UnitSpec,
        day: LocalDate,
        from: LocalDate,
        notBeforeMinute: Int,
        holds: List<Hold>,
        slots: List<TaskAssignment>,
        foundation: List<UnitSpec>,
        nodes: Map<String, SyllabusNode>
    ): Int {
        var minute = if (day == from) notBeforeMinute else 0
        val node = nodes[unit.nodeId]
        val priorNodes = node?.prerequisites?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        val priors = foundation.filter { prior ->
            (prior.nodeId == unit.nodeId && prior.sectionIndex == unit.sectionIndex && prior.stepIndex < unit.stepIndex) || prior.nodeId in priorNodes
        }
        priors.forEach { prior ->
            holds.find { it.unitId == prior.id && it.date == day }?.let { minute = max(minute, it.endMinute) }
            slots.find { it.date == day.toString() && it.taskId == "h6:${prior.id}" }?.let { minute = max(minute, it.endMinute) }
        }
        return minute
    }

    private data class Hold(val unitId: String, val date: LocalDate, val endMinute: Int)
    private data class Gap(val nodeId: String, val title: String, val reason: String)
    private data class UnitSpec(
        val nodeId: String,
        val trackId: String,
        val sectionIndex: Int,
        val sectionLabel: String,
        val pageNote: String,
        val round: String = "基础",
        val explicitId: String? = null,
        val stepIndex: Int = 0,
        val stepCount: Int = 1,
        /**
         * 2.0.10：二轮巩固的**内容范围**单元。
         * 调度身份仍是 [id]（按学习线和周次排期），内容身份是这个：
         * `<节点>#<小节>#keep`。两者分开，周次才不会冒充内容范围。
         */
        val contentId: String? = null
    ) {
        val id: String = explicitId ?: when {
            round == "二轮" -> "$nodeId#r2"
            stepIndex <= 0 -> "$nodeId#$sectionIndex"
            else -> "$nodeId#$sectionIndex#$stepIndex"
        }
    }
}
