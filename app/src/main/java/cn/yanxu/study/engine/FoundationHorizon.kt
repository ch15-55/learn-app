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
    val opens: String,
    /**
     * 2026-10-22：这一支还剩多少**基础分钟**（真实工作量口径的估计）。
     * 旧记录没有这个字段，按 0 读，不动历史数据。
     */
    val remainingMinutes: Int = 0,
    /** 2026-10-22：这一支在最近一周实际分到的分钟。 */
    val weeklyMinutes: Int = 0,
    /** 2026-10-22：估时里有没有用到保守默认（教材没写可数的练习条目）。 */
    val estimated: Boolean = false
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

/**
 * 2026-10-22：逐基础单元的**工时守恒**台账。
 *
 * 独立复核发现：同一份交付数据里，七支模型剩余 17327 分钟，实际只排入 15577 分钟，
 * 少 1750 分钟，而 268 个单元却全部被记成「已安排」。根因是配额裁短与空档裁短之后，
 * 整个 [UnitSpec.id] 仍然进了 `ready`，剩余分钟没有身份、没有被继续排。
 *
 * 这一行让「模型还剩多少」可以被外部脚本逐单元复算：
 * 未被真实完成的单元恒满足 `placedMinutes + keptMinutes + residualMinutes == blockMinutes`。
 * `residualMinutes` 是**明确内部待排**的分钟，不是完成、不是丢弃。
 */
data class UnitLedger(
    val unitId: String,
    val track: String,
    val blockMinutes: Int,
    /** 真实完成（纸书小节结束或已做完的任务）：不计入剩余工作量。 */
    val realDone: Boolean,
    /** 本轮真正排进计划的基础分钟。整步放置后它要么等于 blockMinutes，要么为 0。 */
    val placedMinutes: Int,
    /** 沿用计划里已有的未完成任务占住的分钟（保留，不重排）。 */
    val keptMinutes: Int,
    /** 明确内部待排的剩余分钟。 */
    val residualMinutes: Int,
    val reason: String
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
    val audit: List<ScopeRow> = emptyList(),
    /**
     * 本轮确定的学习日类型：日期 → "math" / "cs"。
     *
     * 集成者把它持久化到 [IntensiveSchedule.DAY_KIND_RECORD]，
     * 以后重开 App、19 点重排、重新生成时同一天不会突然变成另一类学习日。
     * 旧记录没有这个字段时按空 map 读，行为退回锚点逐日交替。
     */
    val dayKinds: Map<String, String> = emptyMap(),
    /**
     * 2026-10-22：逐单元工时守恒台账。见 [UnitLedger]。
     * 旧调用方没有这个字段时按空表读，不影响历史数据。
     */
    val unitLedger: List<UnitLedger> = emptyList()
)

/**
 * 全程基础投影。只读快照，用内存游标排到最后一条学习线的基础单元。
 * 不写书签、掌握、成绩或已学清单。近程 7/84 天生成器保持原样。
 *
 * 2026-10-21 高强度双主线：
 * - 取消 `lateTracks`（线代/概率/数据结构/操作系统的学期末推迟）：七条主学习线都从学习起点开放。
 * - 取消 C++ 整线替代：C++ 融入 408 的材料与代码练习，不再单独占主线块。
 * - 日结构由 [IntensiveSchedule] 决定：数学日排高数/线代/概率三支，408 日排数据结构/操作系统/计组/计网四支，
 *   每天都排英语（词汇与阅读都要有实质安排，实际学习分钟 ≥ 30）。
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
    /**
     * 一批词汇的内容分钟（估计）。
     *
     * 词表范围确认后才知道批数，但每批多少词没有核对过，
     * 所以按一轮"选词 + 回忆 + 对照"估 30 分钟，标成估计，不编造词数。
     */
    const val VOCAB_BATCH_CONTENT_MINUTES = 30

    /**
     * 基础块的两种任务类型。
     *
     * 2026-10-22：同一小节的后续步（这一节的第 2 步、第 3 步）可以排在**同一天**，
     * 接着上一块做完——这是"当天按先后排多块"的前提。
     * 但数据库的唯一索引是 date+nodeId+kind，同一个知识点同一天只能有一条同类型任务，
     * 所以续块用另一种任务类型区分。续块仍然是**基础**，不是二轮。
     */
    const val FOUNDATION_KIND = "基础"
    const val FOUNDATION_CONTINUE_KIND = "基础续"

    /** 基础轮次：首块与续块都算基础。 */
    fun isFoundationRound(round: String) = round == FOUNDATION_KIND || round == FOUNDATION_CONTINUE_KIND

    /** 基础已结束的支，今天留一块必要的二轮/巩固复习。 */
    const val REVIEW_BLOCK_MINUTES = 30

    /**
     * 2026-10-23：二轮巩固块自己的分钟上限。
     *
     * 巩固是把**已经排完**的二轮内容再过一遍：它没有可数的练习条目可以按内容估时，
     * 也没有剩余工作量要完成，所以它的长度只能由它自己的性质决定，不能跟着 want 走。
     *
     * 原来的路径里，主线给已完成的支传进来的 `want` 就是**当天剩余的全部容量**
     * （"放得下整步就排，放不下就巩固"），于是 2026-10-22 与 10-23 各生成一条
     * 755 分钟的计组二轮巩固：一条假任务吃掉整天，还在学的计网基础整天拿不到容量，
     * 24 节只排进 12 节。单任务上限是 [cn.yanxu.study.data.TaskLimits.MAX] 120 分钟，
     * 巩固却能排到它的六倍以上——那不是复习，是把容量记成已完成。
     *
     * 巩固按一个复习块排：一节内容的回看 + 定制五题小测 + 订正，上限 60 分钟。
     */
    const val MAX_KEEP_MINUTES = 60

    /** 本阶段的主学习线：数学三支 + 408 四支。 */
    private val mainTracks = listOf("math", "linear", "probability", "co", "net", "ds", "os")
    /** 408 四支。C++ 的最小代码练习融入这四支的材料。 */
    private val csTracks = setOf("co", "net", "ds", "os")
    /** 英语两条基础线：词汇与阅读。每天都要有实质安排。 */
    private val englishTracks = listOf("english-vocabulary", "english-reading")
    /** 融入 408 的代码练习，不再作为独立主科。 */
    private val supportTracks = setOf("cpp")
    /** 同一支学习线一天最多几块。块长 45–90 分钟，拆太碎反而做不完。 */
    private const val MAX_BLOCKS_PER_TRACK = 2
    /**
     * 2026-10-22 新口径下同一支一天最多几块。
     *
     * 4 块会在当天还放得下整步时把后续小节留到明天：容量审计里出现过
     * 「目标 645 分钟、实排 566 分钟，因为同一支已经排满 4 块」。
     * 提到 6 块只是去掉这道人为上限。一支仍然不能吃完整天：
     * 份额按剩余工作量分，放不下的整步（例如 95 分钟的内容对 45 分钟的空档）继续留待排。
     * 同一知识点同一天同一种任务仍只有一条，章节顺序不因为多排一块而打乱。
     */
    private const val MAX_BLOCKS_PER_TRACK_NEW = 6
    private val tracksBySubject = mapOf(
        "math" to listOf("math", "linear", "probability"),
        "cs" to listOf("co", "net", "ds", "os"),
        "english" to listOf("english-vocabulary", "english-reading"),
        "politics" to listOf("politics")
    )
    private val known = linkedSetOf<String>().apply {
        addAll(mainTracks)
        addAll(englishTracks)
        add("politics")
    }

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
            (round == "全部" || round.isBlank() || roundMatches(sourceField(t.customSource, "轮次"), round))
    }

    /**
     * 轮次筛选。
     *
     * 2026-10-22：基础有首块与续块两种任务类型（同一小节的后续步），
     * 按"基础"筛选时两类都要出现；按其它轮次筛选时按字面匹配。
     */
    fun roundMatches(taskRound: String, wanted: String): Boolean = when (wanted) {
        FOUNDATION_KIND -> isFoundationRound(taskRound)
        else -> taskRound == wanted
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

    /**
     * @param probeOnly 2026-10-23：只用来判断「这次投影会不会一条任务都排不出来」。
     *
     * `Repository.planFoundation` 在事务里投影两次：一次是清理前快照的**预检**，
     * 只有"空计划且未完成"才走早退分支；另一次是续学占用后的真正投影。
     * 预检那份结果在正常路径上会被整份丢掉，可它当时跑的是完整程投影
     * （真实目录约 1.4 秒），等于每次排程白付一次全程代价。
     *
     * 为 true 时，一旦排进第一条任务就停止：此刻"会不会空"已经有答案，
     * 而调用方在非空时也不再读这份结果。**空计划分支必须跑完整程**，
     * 因为那里的 summary 与 audit 会被写回记录。判定口径因此与全程完全一致，
     * 由 `probeProjectionAgreesWithFullProjection` 锁住。
     */
    fun project(
        source: StudySnapshot,
        from: LocalDate,
        notBeforeMinute: Int = 0,
        policy: SchedulePolicy = SchedulePolicy.current,
        probeOnly: Boolean = false
    ): FoundationProjection {
        val nodes = source.nodes.filterNot { it.id.startsWith(WeekendCourses.NODE_PREFIX) }.sortedBy { it.order }
        val nodeById = nodes.associateBy { it.id }
        val blockers = mutableListOf<String>()
        nodes.forEach { n ->
            n.prerequisites.split(',').filter { it.isNotBlank() }.forEach { p ->
                if (nodeById[p] == null) blockers += "前置知识不存在：$p（${n.title}）"
            }
        }
        // C++ 融入 408，不再是独立主科：它不占主线块，也不按"没有归入学习线"报缺口。
        val gaps = nodes.filter { trackId(it) !in known && trackId(it) !in supportTracks }.map { n ->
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
                        explicitId = "${n.id}#vocab#$batch", stepIndex = 0, stepCount = 1,
                        contentMinutes = VOCAB_BATCH_CONTENT_MINUTES, estimated = true
                    )
                }
            } else {
                // 2026-10-22（排程均衡）：单元粒度按**真实工作量**切分。
                // 旧口径把"线代整章"当成一个小节、把高数按半讲细分，
                // 估时因此失真，剩下的分钟数不是真的。新的切法只用教材里真实的
                // 小节目录与练习条目，见 [TrackWorkload]。
                val plan = workloadPlan(n, sections, policy)
                plan.sections.forEachIndexed { index, steps ->
                    val label = labels.getOrNull(index) ?: labels.first()
                    steps.forEachIndexed { step, content ->
                        foundation += UnitSpec(
                            n.id, track, index, label, pageNote(n, label, sections != null),
                            stepIndex = step, stepCount = steps.size, contentMinutes = content,
                            estimated = plan.estimated
                        )
                    }
                }
            }
            // 二轮是这一知识点各小节的纸书练习和订正，做完就结束。
            // 分钟只取练习条目，不再把理解和例题重算一遍，也不把整节压成一块 60 分钟。
            // 第一节的第一块仍用「节点#r2」，已有的二轮卷不用改身份。
            // 旧口径不拆小节，仍只留一块空的二轮占位，避免对照实验改变历史任务数。
            if (!policy.splitTopicUnits) {
                round2 += UnitSpec(
                    n.id, track, -1, n.title, pageNote(n, n.title, false), round = "二轮"
                )
            } else {
                val sectionCount = labels.size.coerceAtLeast(1)
                val practiceEach = TrackWorkload.sectionPracticeMinutes(n, sectionCount)
                val estimatedPractice = TrackWorkload.exerciseItems(n.exercises) <= 0
                labels.forEachIndexed { index, label ->
                    val chunks = TrackWorkload.splitIntoSessions(practiceEach)
                    chunks.forEachIndexed { step, content ->
                        round2 += UnitSpec(
                            n.id, track, index, label, pageNote(n, label, sections != null), round = "二轮",
                            explicitId = if (index == 0 && step == 0) null else "${n.id}#r2#$index#$step",
                            stepIndex = step, stepCount = chunks.size, contentMinutes = content,
                            estimated = estimatedPractice
                        )
                    }
                }
            }
        }
        // C++ 的去向：内部留一条说明，说明它去了哪里，不进前台缺口清单。
        val supportNotes = nodes.filter { trackId(it) in supportTracks }.map { n ->
            ScopeRow(
                "${n.id}:folded", "cpp", n.id, n.title, "已融入408",
                "C++ 本阶段不作为独立主科：最小代码练习已融入 408 的材料与代码练习，不单独占用主线块；整本 C++ 不在一轮目标内。"
            )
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
        /**
         * 每一支基础**排到了哪一天**。
         *
         * 二轮与巩固必须排在它之后的一天：同一天既学新内容又"复习"这一节，
         * 等于把还没学完的东西当成学过了。
         */
        val foundationEnd = mutableMapOf<String, LocalDate>()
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

        /**
         * 2026-10-22：一支还剩多少**基础**分钟（真实工作量口径）。
         *
         * 只算还没排进计划的单元：已经排好的块在计划里占着位置，不该再分一次份额。
         * 已完成的内容本来就不在 [ready] 之外——完成即扣除。
         */
        fun remainingMinutesOf(track: String): Int =
            foundation.filter { it.trackId == track && it.id !in ready }.sumOf { it.blockMinutes }

        /** 一组学习线剩下的基础分钟。 */
        fun remainingMinutesOf(tracks: Collection<String>): Int =
            foundation.filter { it.trackId in tracks && it.id !in ready }.sumOf { it.blockMinutes }

        /** 基础还在时只按基础分钟加权。基础排完后按这一支还没排的二轮整步加权，不再把二轮当成 0。 */
        fun roundRemainingMinutes(track: String): Int =
            round2.filter { it.trackId == track && it.id !in ready && it.id !in occupied }.sumOf { it.blockMinutes }

        fun live() = source.copy(tasks = scheduledTasks, assignments = scheduledAssignments)

        /**
         * 2026-10-23：周末拓展线的推进游标。
         *
         * 每门课记"下一节该排第几节"：初值取**真实完成**的小节数（做完的任务 / 已掌握），
         * 排进计划一次就前进一格。真实完成与"本轮已排"分开记，前置判断因此能区分
         * "学过"（无标注）与"排在前面"（标成预测依赖），不把排过写成学过。
         */
        val weekendPlanned = mutableSetOf<String>()

        /** 某门课当前进度：真实完成的小节数 + 本轮已排的小节数。 */
        fun weekendProgress(courseId: String): Int =
            WeekendCourses.completedSections(source, courseId) +
                weekendPlanned.count { it.startsWith("weekend-$courseId#") }

        /**
         * 前置是否可依赖。
         *
         * 真完成 → 直接依赖；只是排在前面 → 依赖成立但材料里标成**预测依赖**，
         * 和考研二轮/巩固的标注口径一致，不把"排过"写成"学过"。
         */
        fun weekendPrerequisiteMet(ref: String): Boolean {
            val unit = WeekendCourses.sectionUnit(ref.substringBefore('#'), ref.substringAfter('#').toIntOrNull() ?: 0)
            val courseId = unit.substringAfter("weekend-").substringBefore('#')
            val section = unit.substringAfter("#").substringBefore('#').toIntOrNull() ?: 0
            val course = WeekendCourses.byId[courseId] ?: return false
            if (course.prerequisite != null && weekendProgress(course.prerequisite) == 0) return false
            return weekendProgress(courseId) > section
        }

        /**
         * 六门拓展课里是否还有**可排**的内容没排完。
         *
         * 只有正文齐备的小节才排得进去，所以判断"还有没有下文"时也只看这些小节：
         * 否则剩下的全是没写正文的小节，会让全程投影一直以为还有课要排，白跑很多天。
         */
        fun weekendPending(): Boolean = WeekendCourses.courses.any { course ->
            course.sections.withIndex().any { (index, section) ->
                index >= weekendProgress(course.id) && WeekendCourses.hasReadableContent(section)
            }
        }
        val roundLimit = LocalDate.parse(ROUND_ONE_END)
        val blocksRound = if ("english-vocabulary:scope" in scopeNotes.map { it.id }) setOf("english-vocabulary") else emptySet()
        val vocabNode = nodeById.values.firstOrNull { trackId(it) == "english-vocabulary" }
        var vocabBatch = baseTasks.mapNotNull { t ->
            Regex("""#practice#(\d+)$""").find(unitIdOf(t))?.groupValues?.get(1)?.toIntOrNull()
        }.maxOrNull() ?: 0

        // ---------- 本轮确定的学习日类型 ----------
        val dayKinds = linkedMapOf<String, String>()
        val dayNotes = mutableListOf<String>()
        val keepSeq = mutableMapOf<String, Int>()
        val trackUnplaced = mutableMapOf<String, String>()
        val capacityRows = mutableListOf<ScopeRow>()
        val infeasibleDays = mutableListOf<String>()
        // 2026-10-23：周末拓展课当天没排上的原因。课程排不下时这里必须有可复算的原因，
        // 否则"这一天为什么少一节"只能靠猜——前置未达、空档不够、板卡/凭据没到位都写清楚。
        val weekendUnplacedToday = mutableListOf<Pair<String, String>>()
        val codeNodes = nodes.filter { trackId(it) in supportTracks }
        // 2026-10-22：最小代码练习按轮转取节点，不把某一个 C++ 知识点反复钉在同一天。
        var codeCursorTmp = 0

        // 连续同类学习日的上限：两条主线都要保持出现频率，不把另一条整段忘掉。
        val maxSameKindRun = 2
        // 数学组与 408 组的剩余量之比超过这个数就多排数学日，少于它的倒数就多排 408 日。
        val adaptiveRatioHigh = 1.25
        val adaptiveRatioLow = 0.8
        var lastKind: IntensiveSchedule.DayKind? = null
        var lastKindDate: LocalDate? = null
        var sameKindRun = 0

        /**
         * 当天是数学日还是 408 日。
         *
         * 2026-10-22（排程均衡）：已经定下来的日类型不换 ——
         * 持久化过的、今天已经开始的，都保持原样；
         * 还没定下来的**未来**日按**剩余工作量**选：数学组剩得多就多排数学日。
         * 连续同类日最多 [maxSameKindRun] 天，不把另一条主线整段忘掉。
         */
        fun kindOf(date: LocalDate): IntensiveSchedule.DayKind {
            // 2026-10-23（缺陷修复）：周六、周日固定是拓展日，**优先于任何已定下来的日类型**。
            // 否则"哪组剩得多就多排哪天"会把周末算成数学日或 408 日，六门新课就没有位置；
            // 旧版本写下的 math / cs 记录也不能再把周末钉成主线日。
            if (WeekendCourses.isWeekend(date)) return IntensiveSchedule.DayKind.EXTEND
            dayKinds[date.toString()]?.let { code -> IntensiveSchedule.DayKind.of(code)?.let { return it } }
            if (!policy.adaptiveDayKinds) return IntensiveSchedule.dayKind(source, date)
            val persisted = IntensiveSchedule.dayKindOverrides(source)
            IntensiveSchedule.DayKind.of(persisted[date.toString()])?.let { return it }
            if (date <= from) return IntensiveSchedule.dayKind(source, date)
            // 日类型只看基础还剩多少。二轮分钟不参与，否则基础没结束的那一组会被另一组的二轮挤掉。
            val mathLeft = remainingMinutesOf(IntensiveSchedule.MATH_TRACKS)
            val csLeft = remainingMinutesOf(IntensiveSchedule.CS_TRACKS)
            // 一组已经没有基础内容了：这一天的日类型跟着还有内容的那组走。
            // 否则会把一整天排给没有内容的支——那天就白过了，
            // 而真正还有内容的那一支也没有安排。
            val preferred = when {
                mathLeft <= 0 && csLeft > 0 -> IntensiveSchedule.DayKind.CS
                csLeft <= 0 && mathLeft > 0 -> IntensiveSchedule.DayKind.MATH
                mathLeft <= 0 || csLeft <= 0 -> IntensiveSchedule.dayKind(source, date)
                else -> {
                    val ratio = mathLeft.toDouble() / csLeft.toDouble()
                    when {
                        ratio > adaptiveRatioHigh -> IntensiveSchedule.DayKind.MATH
                        ratio < adaptiveRatioLow -> IntensiveSchedule.DayKind.CS
                        else -> IntensiveSchedule.dayKind(source, date)
                    }
                }
            }
            // 连续同类学习日不超过 [maxSameKindRun] 天：这条限制对**所有**选法都成立，
            // 不能因为"某组没有内容了"就一串单科把另一条整段忘掉。
            val run = if (lastKindDate == date.minusDays(1) && lastKind != null) sameKindRun else 0
            if (run >= maxSameKindRun && preferred == lastKind) {
                return if (preferred == IntensiveSchedule.DayKind.MATH) IntensiveSchedule.DayKind.CS else IntensiveSchedule.DayKind.MATH
            }
            return preferred
        }

        /**
         * 二轮巩固的调度身份：`<学习线>#keep#年-周#序号`。
         * 序号让同一支学习线在一周里可以多次巩固（内容身份仍是 `<节点>#<小节>#keep`），
         * 身份里不带日期，任务改期时 id 不变。
         */
        fun keepId(track: String, date: LocalDate): String {
            val week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
            val year = date.get(IsoFields.WEEK_BASED_YEAR)
            return "$track#keep#$year-W$week#${keepSeq[track] ?: 0}"
        }

        /** 这一支还有没有二轮或巩固可排。基础没排完时不算，基础结束后必须继续出现。 */
        fun roundWorkLeft(track: String): Boolean {
            if (track in blocksRound) return false
            val units = foundation.filter { it.trackId == track }
            if (units.isEmpty() || units.any { it.id !in ready }) return false
            if (round2.any { it.trackId == track && it.id !in ready && it.id !in occupied }) return true
            val id = keepId(track, day)
            return id !in ready && id !in occupied
        }

        fun moreWork(): Boolean {
            if (schedulableLeft()) return true
            if (known.any { roundWorkLeft(it) }) return true
            // 2026-10-23：周末拓展线还有内容没排完时，往期排程不能提前结束。
            if (weekendPending()) return true
            if (vocabNode != null) return true
            return false
        }

        while (!day.isAfter(lastAllowed) && !day.isAfter(roundLimit) && moreWork()) {
            // 预检只需要"会不会空"这个答案：已经排进第一条任务就不可能再是空计划，
            // 这时立刻停止，不把剩余全程白跑一遍。非空路径上调用方本来也不读这份结果。
            if (probeOnly && placed.isNotEmpty()) break
            holds.filter { !it.date.isAfter(day) }.forEach { ready += it.unitId }
            val today = mutableSetOf<String>()
            val perTrack = mutableMapOf<String, Int>()
            weekendUnplacedToday.clear()
            val usedTrack = mutableMapOf<String, Int>()
            var placedToday = 0
            var nodeBusyBlocked = false
            val memory = live()
            val usedToday = memory.tasks.dayTotalMinutes(day.toString())
            var kind = kindOf(day)
            val earliestToday = if (day == from) notBeforeMinute else 0
            val target = IntensiveSchedule.targetMinutes(source, day, earliestToday)
            var left = (target - usedToday).coerceAtLeast(0)
            if (target <= 0) {
                // 容量不足 30 分钟：当天放不下英语保底。不伪造安排，只记内部原因。
                infeasibleDays += day.toString()
                day = day.plusDays(1)
                continue
            }
            // 2026-10-22（排程均衡）：份额按**各支剩下的真实工作量**分，
            // 不再用固定的数学 3:2:2、408 2.5:2.5:2:2。
            // 基础已经排完的支不进权重分配：它们今天做的是二轮/巩固，另留一块复习。
            fun tracksFor(k: IntensiveSchedule.DayKind) = priority(source, day, k).filter { it in mainTracks }
            fun allocateWith(minutes: Int, k: IntensiveSchedule.DayKind): IntensiveSchedule.Allocation {
                val ts = tracksFor(k)
                if (!policy.workloadWeights) return IntensiveSchedule.allocate(minutes, k)
                val w = ts.associateWith { remainingMinutesOf(it) }
                return IntensiveSchedule.allocate(minutes, k, ts.filter { (w[it] ?: 0) > 0 }, w)
            }
            var allocation = allocateWith(left, kind)
            // 相邻两天的学习日类型可以交换：当天放不下整组内容、次日容量更大时，
            // 把当天的类型让给次日。交换只发生在相邻两天之间，两条主线仍然逐日均衡。
            // 自适应日类型（按剩余量选主线）时不做这个交换：否则会把刚按工作量选好的主线打乱。
            if (!policy.adaptiveDayKinds && allocation.missingTracks.isNotEmpty() && !day.plusDays(1).isAfter(roundLimit)) {
                val nextTarget = IntensiveSchedule.targetMinutes(source, day.plusDays(1))
                if (nextTarget > target) {
                    val other = if (kind == IntensiveSchedule.DayKind.CS) IntensiveSchedule.DayKind.MATH else IntensiveSchedule.DayKind.CS
                    dayKinds[day.toString()] = other.code
                    dayKinds[day.plusDays(1).toString()] = kind.code
                    dayNotes += "${day} 与 ${day.plusDays(1)} 交换学习日类型：当天可排容量 $target 分钟放不下 ${allocation.missingTracks.joinToString("、")}，次日 $nextTarget 分钟。"
                    kind = other
                    allocation = allocateWith(left, kind)
                }
            }
            dayKinds[day.toString()] = kind.code
            if (lastKindDate == day.minusDays(1) && lastKind == kind) sameKindRun++ else { lastKind = kind; sameKindRun = 1 }
            lastKindDate = day
            val dayTracks = tracksFor(kind)
            val trackWeights = dayTracks.associateWith { remainingMinutesOf(it) }
            val foundationTracks = dayTracks.filter { (trackWeights[it] ?: 0) > 0 }
            val reviewTracks = dayTracks.filter { it !in foundationTracks && roundWorkLeft(it) }
            // 2026-11-02（A18）：考试周只减新学 —— 复习/巩固支的份额不打折，
            // 新学份额按系数缩减。合同："期间调低新学目标，复习、错题和已保留任务不动"。
            allocation = allocation.withExamFactor(source.examFactor(day), reviewTracks.toSet())
            // 2026-11-02（A18 续修）：当天**新学总额度**。
            //
            // 以前只有"第一次分配"用了考试周系数，追加、补位、兜底与余量二次分配都还在用
            // 全部剩余分钟 —— 减掉的新学被自己填了回去。现在每一份新学分钟都要从这一份额度里扣：
            // 额度用完就是用完，任何路径都不能绕过它。
            //
            // 正常日的额度等于当天剩余容量，任何路径都碰不到它（保持既有行为）；
            // 考试周按系数缩减。
            //
            // 英语不计入这一份：每天英语 ≥30 分钟是产品底线（[IntensiveSchedule.ENGLISH_MIN_MINUTES]），
            // 英语的份额在 [IntensiveSchedule.allocate] 里已经钉住保底，不能被减量再压一次。
            var newLearningAllowance = examAdjustedMinutes(left, source.examFactor(day))

            fun nodeBusy(nodeId: String, kindTag: String) =
                scheduledTasks.any { it.date == day.toString() && it.nodeId == nodeId && it.kind == kindTag && it.status != "已延期" }

            fun codeExerciseFor(track: String): String {
                if (track !in csTracks || codeNodes.isEmpty()) return ""
                val node = codeNodes[codeCursorTmp % codeNodes.size]
                codeCursorTmp++
                return "最小代码练习（C++ 已融入 408，不另排整天）：\n${CppExamples.forNode(node.id)}"
            }

            fun placeUnit(
                unit: UnitSpec,
                node: SyllabusNode,
                kindTag: String,
                want: Int,
                earliest: Int,
                keep: KeepTarget? = null,
                /**
                 * 2026-10-22：整步放置。
                 *
                 * true 时这一块必须是这**一个单元的完整内容**：份额不够、空档不够都返回 false，
                 * 由调用方换下一个能完整排下的单元，绝不把 95 分钟的内容塞进 45 分钟，
                 * 再把整步记成已覆盖——那正是 1750 分钟凭空消失的地方。
                 */
                whole: Boolean = false
            ): Boolean {
                if (left < BlockPolicy.MIN_ANY) return false
                // 同一天同一个知识点同一种任务只能有一条（数据库唯一索引就是 date+nodeId+kind）。
                // 2026-10-22：同一小节的**续块**（这一节的第 2 步、第 3 步）可以接在当天上一块后面，
                // 前提是它已经排在后面（earliest 由上一块的结束时间决定），并且用另一种任务类型，
                // 否则撞唯一索引。续块仍然是基础，不是二轮。
                val continuation = kindTag == FOUNDATION_KIND && policy.sameDayContinuation && nodeBusy(node.id, FOUNDATION_KIND)
                val kind = if (continuation) FOUNDATION_CONTINUE_KIND else kindTag
                if (nodeBusy(node.id, kind)) {
                    nodeBusyBlocked = true
                    return false
                }
                val subject = subjectOf(node.id, nodeById)
                val need = unit.blockMinutes
                // 整步放置：目标就是这一步自己的工作量，不看当天份额还剩多少。
                val targetMinutes = if (whole) need else min(want, left)
                if (targetMinutes < BlockPolicy.MIN_ANY) return false
                if (whole && targetMinutes < need) return false
                val chosen = chooseSlot(live(), day, targetMinutes, anchorOf(subject), earliest) ?: return false
                // 整步放置：空档必须装得下整步，否则这一步整体留到后面。
                if (whole && chosen.second < need) return false
                if (!BlockPolicy.fitsWholeBlock(targetMinutes, chosen.second, unit.stepCount > 1)) return false
                val minutes = (if (whole) need else min(targetMinutes, chosen.second)).coerceAtMost(left)
                // 单任务上限：TaskLimits.MAX（120）是所有入口共用的不变量，编辑、平移、导入、恢复都按它校验，
                // 排程自己生成的任务也不能越过它。整步单元的 blockMinutes 本来就封顶在 120，不会因此被裁短。
                .coerceAtMost(TrackWorkload.MAX_UNIT_MINUTES)
                if (minutes < BlockPolicy.MIN_ANY) return false
                if (whole && minutes < need) return false
                // 2026-11-02（A18 续修）：新学分钟从**当天的新学总额度**里出。
                // 复习/巩固/错题与已保留任务不受这条约束（合同："复习、错题和已保留任务不动"）。
                // 英语不计入（见上面新学总额度的说明）。
                val newLearningTask = ExamLoadPolicy.isNewLearningKind(kind) && unit.trackId !in englishTracks
                if (newLearningTask && minutes > newLearningAllowance) return false
                val task = if (kindTag == "二轮巩固" && keep != null) emitKeep(source, node, unit, day, minutes, keep)
                else emit(source, node, unit, day, minutes, kind, foundation, if (isFoundationRound(kind)) codeExerciseFor(unit.trackId) else "", continuation)
                val assignment = TaskAssignment(task.id, task.id, day.toString(), chosen.first, chosen.first + minutes)
                placed += task
                slots += assignment
                today += unit.id
                if (isFoundationRound(kind)) {
                    val prev = foundationEnd[unit.trackId]
                    if (prev == null || prev.isBefore(day)) foundationEnd[unit.trackId] = day
                }
                // 排完这一步，它的后续步与下一个知识点立刻变成可排：
                // 当天可以按先后接排后续的实质步骤，不必等第二天。
                // 旧口径（前后对照）保持原来的"隔天再推进"。
                if (policy.sameDayContinuation) ready += unit.id
                scheduledTasks = scheduledTasks + task
                scheduledAssignments = scheduledAssignments + assignment
                left -= minutes
                if (newLearningTask) newLearningAllowance -= minutes
                perTrack[unit.trackId] = (perTrack[unit.trackId] ?: 0) + 1
                usedTrack[unit.trackId] = (usedTrack[unit.trackId] ?: 0) + minutes
                if (kindTag == "二轮巩固") keepSeq[unit.trackId] = (keepSeq[unit.trackId] ?: 0) + 1
                placedToday++
                return true
            }

            fun nodeHeld(nodeId: String) = holds.any { hold -> foundation.any { it.id == hold.unitId && it.nodeId == nodeId } }

            fun roundUnitFor(track: String, skipRoundUnits: Boolean = false): Pair<UnitSpec, KeepTarget?>? {
                val pending = if (skipRoundUnits) null else round2.firstOrNull {
                    it.trackId == track && it.id !in ready && it.id !in occupied && it.id !in today && !nodeHeld(it.nodeId)
                }
                if (pending != null) return pending to null
                val id = keepId(track, day)
                if (id in ready || id in occupied) return null
                val keep = keepTarget(source, track, foundation, nodeById) ?: return null
                return keepUnit(track, keep, day, id) to keep
            }

            /** 这一支今天为什么没排上：前置未达、内容用完，还是当天容量用完。 */
            fun reasonFor(track: String): String {
                val pending = foundation.filter { it.trackId == track && it.id !in ready }
                if (pending.isNotEmpty()) {
                    val head = pending.minWithOrNull(compareBy({ nodeById[it.nodeId]?.order ?: 0 }, { it.sectionIndex }, { it.stepIndex }))
                    val node = head?.let { nodeById[it.nodeId] }
                    val prereq = node?.prerequisites?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
                    return if (prereq.isNotEmpty())
                        "前置未完成：先学「${node?.title ?: head?.sectionLabel}」的前置 ${prereq.joinToString("、")}"
                    else "这一支暂时没有可执行的小节"
                }
                return "这一支的内容已经排完，没有更多可排的单元"
            }

            /**
             * 2026-10-22：这一支里前置真的到了、当天还没占的单元，按真实先后排序。
             *
             * 只在这里做重分配：份额或空档放不下整步时换下一个能**完整**排下的单元，
             * 而不是把第一步裁短充数。候选必须过 [readyUnit]，所以重分配不绕过前置。
             */
            fun wholeCandidates(track: String): List<UnitSpec> {
                val list = foundation.filter {
                    it.trackId == track && it.id !in ready && it.id !in today && it.id !in occupied &&
                        readyUnit(it, foundation, ready, nodeById)
                }
                return list.sortedWith(
                    compareBy({ nodeById[it.nodeId]?.order ?: 0 }, { it.sectionIndex }, { it.stepIndex })
                )
            }

            /**
             * 给一条学习线排一个块：先排基础；基础排完了继续排它的二轮或二轮巩固。
             *
             * [fullRound] 为真时，二轮必须整步放入。放不下就留下这一单元，不把 80 分钟写成 30 分钟再标记已覆盖。
             */
            fun placeForTrack(track: String, want: Int, fullRound: Boolean = false): Boolean {
                val head = nextReady(track, foundation, ready, today, nodeById, occupied)
                if (policy.splitTopicUnits) {
                    // 整步放置：一块就是这一个单元的完整内容。份额不足或空档不足就换同支的下一个单元，
                    // 换不到就如实留待排——不裁短、不把整步记成已覆盖。
                    //
                    // 重分配只在**同一个知识点**内进行：跳到后面章节再回头补前面的，
                    // 会让「先学完第 9 章再学第 10 章」这条产品保证失效（实测 net 排出 9,10,9,10,10）。
                    // 同一小节的后续步、同一知识点的下一节都算同一个知识点内，顺序仍然严格。
                    val anchor = head ?: wholeCandidates(track).firstOrNull()
                    val ordered = anchor?.let {
                        listOf(it) + wholeCandidates(track).filter { c -> c.nodeId == it.nodeId && c.id != it.id }
                    }.orEmpty()
                    for (candidate in ordered) {
                        val node = nodeById[candidate.nodeId] ?: continue
                        val earliest = earliestMinute(candidate, day, from, notBeforeMinute, holds, slots, foundation, nodeById)
                        if (placeUnit(candidate, node, FOUNDATION_KIND, candidate.blockMinutes, earliest, whole = true)) return true
                    }
                } else if (head != null) {
                    val node = nodeById[head.nodeId] ?: return false
                    val earliest = earliestMinute(head, day, from, notBeforeMinute, holds, slots, foundation, nodeById)
                    // 旧口径（前后对照）保持原来的按份额排，这里不改历史行为。
                    if (placeUnit(head, node, FOUNDATION_KIND, want, earliest)) return true
                }
                // 基础没排完就不能跳到二轮：真正的知识前置仍然要遵守。
                if (foundation.any { it.trackId == track && it.id !in ready }) return false
                // 二轮必须排在基础完成之后的一天，不能和基础同一天。
                val baseEnd = foundationEnd[track]
                if (baseEnd != null && !day.isAfter(baseEnd)) {
                    trackUnplaced[track] = "二轮要排在基础完成之后的一天（这一支的基础排到 $baseEnd）"
                    return false
                }
                // 范围还没核实的学习线（词汇）不排二轮：范围没确认就不算基础结束。
                if (track in blocksRound) return false
                val pendingRound = round2.firstOrNull {
                    it.trackId == track && it.id !in ready && it.id !in occupied && it.id !in today && !nodeHeld(it.nodeId)
                }
                // 份额只有 30 分钟时不裁开更大的二轮单元；改放巩固，这一单元留到放得下的日子。
                val skipRound = !fullRound && pendingRound != null && policy.splitTopicUnits && pendingRound.blockMinutes > want
                val round = roundUnitFor(track, skipRoundUnits = skipRound) ?: return false
                val (runit, keep) = round
                val node = nodeById[runit.nodeId] ?: return false
                val earliest = earliestMinute(runit, day, from, notBeforeMinute, holds, slots, foundation, nodeById)
                val kindTag = if (keep != null) "二轮巩固" else "二轮"
                val whole = fullRound && keep == null && policy.splitTopicUnits
                // 整步二轮按它自己的内容量排；巩固没有可估的内容，按 MAX_KEEP_MINUTES 封顶，
                // 不跟着 want（= 当天剩余容量）扩张。二轮整步放不下时仍如实留待排。
                val minutes = when {
                    whole -> runit.blockMinutes
                    keep != null -> min(want, MAX_KEEP_MINUTES)
                    else -> want
                }
                return placeUnit(runit, node, kindTag, minutes, earliest, keep, whole = whole)
            }

            fun placeVocabPractice(node: SyllabusNode, minutes: Int): Boolean {
                if (day.isBefore(opensOn(source, "english-vocabulary"))) return false
                if (left < BlockPolicy.MIN_ANY) return false
                if (scheduledTasks.any { it.date == day.toString() && it.nodeId == node.id && it.kind == "复习" && it.status != "已延期" }) return false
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
                val target = min(minutes, left)
                if (target < BlockPolicy.MIN_ANY) return false
                val chosen = chooseSlot(live(), day, target, anchorOf("english"), earliestToday) ?: return false
                val minutesUsed = min(target, chosen.second).coerceAtMost(left)
                if (minutesUsed < BlockPolicy.MIN_ANY) return false
                val task = LearningTask("h6:${spec.id}", node.id, day.toString(), "词汇练习 · 第${n}批", minutesUsed, "复习", difficulty = 1, customSource = text)
                val assignment = TaskAssignment(task.id, task.id, day.toString(), chosen.first, chosen.first + minutesUsed)
                placed += task
                slots += assignment
                today += spec.id
                scheduledTasks = scheduledTasks + task
                scheduledAssignments = scheduledAssignments + assignment
                left -= minutesUsed
                perTrack["english-vocabulary"] = (perTrack["english-vocabulary"] ?: 0) + 1
                usedTrack["english-vocabulary"] = (usedTrack["english-vocabulary"] ?: 0) + minutesUsed
                vocabBatch = n
                placedToday++
                return true
            }

            /** 词汇：范围确认了就按词书批次推进，没确认就只排真实的选词与复习，不假装词表已经背完。 */
            fun placeVocab(node: SyllabusNode, minutes: Int): Boolean {
                val head = nextReady("english-vocabulary", foundation, ready, today, nodeById, occupied)
                if (head != null) {
                    if (policy.splitTopicUnits) {
                        // 整步放置：英语词汇同样不裁短。放不下整块就换同轨下一个能整块排下的单元，
                        // 都放不下就退回真实的选词/复习块，保住每天英语 ≥ 30 分钟的底线。
                        val ordered = head?.let{ listOf(it) + wholeCandidates("english-vocabulary").filter{ c->c.nodeId==it.nodeId && c.id!=it.id } }.orEmpty()
                        for (candidate in ordered) {
                            val target = nodeById[candidate.nodeId] ?: continue
                            val earliest = earliestMinute(candidate, day, from, notBeforeMinute, holds, slots, foundation, nodeById)
                            if (placeUnit(candidate, target, "基础", candidate.blockMinutes, earliest, whole = true)) return true
                        }
                    } else {
                        val target = nodeById[head.nodeId] ?: return false
                        val earliest = earliestMinute(head, day, from, notBeforeMinute, holds, slots, foundation, nodeById)
                        if (placeUnit(head, target, "基础", minutes, earliest)) return true
                    }
                }
                return placeVocabPractice(node, minutes)
            }

            fun hhmm(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

            /**
             * 这一课今天能用的一块**完整**空档。
             *
             * 先用模板时段；模板时段被个人挡期或午休切开、放不下整块时，
             * 按用户规则「按合法空档顺延」退到当天其它合法空档（仍然整天不动、不顺延到工作日），
             * 取最靠前的一段。找不到就返回 null：不裁短、不空标题占位。
             *
             * 候选来自当天的剩余空档：当天已经落地的块（英语、主线、上一门拓展课）先按
             * Planner.BREAK_MINUTES 连休息一起扣掉，否则两门课会排到同一段时间上。
             */
            fun freeSlotInside(date: LocalDate, startMinute: Int, endMinute: Int, minutes: Int): Pair<Int, Int>? {
                if (minutes < BlockPolicy.MIN_ANY) return null
                val earliest = if (date == from) maxOf(startMinute, notBeforeMinute) else startMinute
                val open = slots.filter { it.date == date.toString() }
                    .fold(Planner.freeSlots(live(), date)) { rest, used ->
                        Planner.subtract(rest, MinuteSlot(used.startMinute - Planner.BREAK_MINUTES, used.endMinute + Planner.BREAK_MINUTES))
                    }
                // 模板时段：整块落在 [startMinute, endMinute] 里，落点贴模板起点。
                val inTemplate = open.mapNotNull { slot ->
                    val start = maxOf(slot.start, earliest)
                    val stop = minOf(slot.end, endMinute)
                    if (stop - start < minutes) null else (start to stop).let { (s, _) -> s to s + minutes }
                }.minByOrNull { it.first }
                if (inTemplate != null) return inTemplate
                // 模板时段放不下整块：只往后顺延，不从模板时段往回抢。
                return open.mapNotNull { slot ->
                    val start = maxOf(slot.start, earliest)
                    if (start + minutes > slot.end) null else start to start + minutes
                }.minByOrNull { it.first }
            }

            /** 周末拓展任务的材料：与 GentlePlanner 共用 [WeekendCourses.material]，两条路径同一口径。 */
            fun emitWeekend(
                course: WeekendCourses.Course,
                section: WeekendCourses.Section,
                sectionIndex: Int,
                unit: String,
                date: LocalDate,
                startMinute: Int,
                minutes: Int,
                predicted: List<String>,
                shiftedFromTemplate: Boolean
            ): LearningTask {
                val text = WeekendCourses.material(
                    course, section, sectionIndex, unit, startMinute, predicted,
                    if (shiftedFromTemplate) startMinute else null,
                    WeekendEnvironment.read(source)
                )
                return LearningTask(
                    "h6:$unit", course.nodeId, date.toString(),
                    "${course.name} · ${section.label}", minutes, WeekendCourses.KIND,
                    difficulty = 2, customSource = text
                )
            }

            /**
             * 2026-10-23：把一门周末拓展课排进它自己的模板时段。
             *
             * 整步放置：一次只排**一节**，块长就是模板给这门课的专注时间（60 或 90 分钟，
             * 已包含学习、练习、这一份五题小测与订正）。放不下就**这一段不排**，
             * 不裁成几分钟、不空标题占位、不拉长凑利用率，顺延到下一个有容量的周末。
             *
             * 三条硬约束：
             * 1. 时段被个人挡期或已有任务占住 → 不排，记内部原因；
             * 2. 前置没真完成 → 不排，不用"预测依赖"伪造硬件/知识前置已完成；
             * 3. 需要板卡或模型凭据的段落没有环境时 → 仍然排，但材料写明依赖与替代做法，
             *    不把模拟说成真实实验（是否已配置由用户在应用里确认）。
             */
            fun placeWeekendCourse(course: WeekendCourses.Course): Boolean {
                val sectionIndex = weekendProgress(course.id)
                if (sectionIndex >= course.sections.size) {
                    trackUnplaced[course.id] = "这一门的${course.sections.size}节都已排进计划，等待真实完成后再排下一轮"
                    return false
                }
                val section = course.sections[sectionIndex]
                // 缺可读正文的小节整节不排（"缺材料仅内部保留"）：正文还没写出来就排进计划，
                // 用户点进去只有一句标题，没有可读的东西。理由只进内部审计，不进前台缺口清单。
                if (!WeekendCourses.hasReadableContent(section)) {
                    trackUnplaced[course.id] = "这一节还没有可读正文与配套题卷，本轮不排"
                    return false
                }
                val unmet = section.requires.filterNot { weekendPrerequisiteMet(it) }
                if (unmet.isNotEmpty()) {
                    val reason = "前置未完成：${unmet.joinToString("、")}（本轮排在前面也只能算预测依赖，不当成已学）"
                    trackUnplaced[course.id] = reason
                    weekendUnplacedToday += course.name to reason
                    return false
                }
                val window = freeSlotInside(day, course.startMinute, course.endMinute, course.minutes)
                if (window == null) {
                    val reason = "${day} 的 ${hhmm(course.startMinute)}–${hhmm(course.endMinute)} 没有 ${course.minutes} 分钟连续空档" +
                        (if (section.needsBoard) "；这一段还需要真实板卡与已配置工程" else "")
                    trackUnplaced[course.id] = reason
                    weekendUnplacedToday += course.name to reason
                    return false
                }
                if (scheduledTasks.any { it.date == day.toString() && it.nodeId == course.nodeId && it.kind == WeekendCourses.KIND && it.status != "已延期" }) {
                    trackUnplaced[course.id] = "这一天已经有同一门课的安排"
                    return false
                }
                val unit = course.unitId(sectionIndex)
                val predicted = section.requires.filterNot { WeekendCourses.prerequisiteMet(source, WeekendCourses.sectionUnit(it.substringBefore('#'), it.substringAfter('#').toIntOrNull() ?: 0)) }
                // 落点不在模板时段里就是顺延过的：把这件事写进材料，用户才知道为什么不是模板时间。
                val start = window.first
                val shifted = start != course.startMinute
                val task = emitWeekend(course, section, sectionIndex, unit, day, start, window.second - start, predicted, shifted)
                val assignment = TaskAssignment(task.id, task.id, day.toString(), start, window.second)
                placed += task
                slots += assignment
                today += unit
                scheduledTasks = scheduledTasks + task
                scheduledAssignments = scheduledAssignments + assignment
                left -= course.minutes
                weekendPlanned += course.sectionUnitId(sectionIndex)
                perTrack[course.id] = (perTrack[course.id] ?: 0) + 1
                usedTrack[course.id] = (usedTrack[course.id] ?: 0) + course.minutes
                placedToday++
                return true
            }

            // ---------- 1) 英语先行：词汇与阅读都要有实质安排，实际学习分钟 ≥ 30 ----------
            // 2026-10-23：英语锚在 19:00，先排也不会挡住周末上午的课程时段；
            // 课程放在它后面排（见 2.5 之前的这一段），保证模板时段先被课程占住。
            val englishShare = allocation.minutes["english"] ?: 0
            if (englishShare >= BlockPolicy.MIN_ANY) {
                // 预算够两块就词汇、阅读各一块；只够一块时先保阅读，并如实记下词汇没落位。
                val splitBoth = englishShare >= 2 * BlockPolicy.MIN_ANY
                val readingMinutes = if (splitBoth) (englishShare / 2).coerceAtLeast(BlockPolicy.MIN_ANY) else englishShare
                val vocabMinutes = if (splitBoth) (englishShare - readingMinutes).coerceAtLeast(BlockPolicy.MIN_ANY) else 0
                val readingNode = nodeById.values.firstOrNull { trackId(it) == "english-reading" }
                if (readingNode == null) {
                    trackUnplaced["english-reading"] = "没有配置阅读范围，凑不满每天 ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟英语"
                } else if (!placeForTrack("english-reading", readingMinutes)) {
                    trackUnplaced["english-reading"] = reasonFor("english-reading")
                }
                if (vocabMinutes >= BlockPolicy.MIN_ANY && vocabNode != null) {
                    if (!placeVocab(vocabNode, vocabMinutes)) {
                        trackUnplaced["english-vocabulary"] = reasonFor("english-vocabulary")
                    }
                } else {
                    trackUnplaced["english-vocabulary"] = "当天英语只剩 $englishShare 分钟，放不下词汇与阅读各一块"
                }
            }

            // ---------- 1.5) 周末拓展日：六门课按模板时段整步放置 ----------
            // 2026-10-23 用户要求："周内正常排考研，周末排这些课程。"
            // 放在英语之后、主线之前：英语锚在 19:00 不会挡住上午的课程时段，
            // 而课程一旦排完，周末剩下的空档也不会被考研主线回填（见第 4 段的开关）。
            if (kind == IntensiveSchedule.DayKind.EXTEND) {
                WeekendCourses.coursesOn(day.dayOfWeek).forEach { course -> placeWeekendCourse(course) }
            }

            // ---------- 2) 主线：数学日三支、408 日四支，每支至少一个可执行内容块 ----------
            // 当天要覆盖哪些学习线由"数学日 / 408 日"决定，不由学期进度决定。
            // 周末拓展日没有主线学习线（tracksOf 返回的是六门课），这里自然为空，
            // 周末的内容全部由下面的 placeWeekendCourses 负责，不用考研主线回填空档。
            val tracks = dayTracks.filter { it in mainTracks && kind != IntensiveSchedule.DayKind.EXTEND }
            val missingToday = mutableListOf<String>()
            // 2026-10-22：新口径下，一支一天能排的块数由**它自己的份额**决定，
            // 不再被固定的 2 块 / 4 块卡住 —— 落后最远的支要能把当天的容量用掉。
            // 旧口径（前后对照）保持原来的 2 块。
            val maxBlocksPerTrack = if (policy.splitTopicUnits) MAX_BLOCKS_PER_TRACK_NEW else MAX_BLOCKS_PER_TRACK
            // 七支基础都已结束的日子：按还没排的二轮整步分当天剩余容量。
            // 基础还没结束时，已完成的支仍只留一小块，不把二轮排到基础前面。
            val pureReview = policy.splitTopicUnits && foundationTracks.isEmpty() && reviewTracks.isNotEmpty()
            if (pureReview) {
                val weights = reviewTracks.associateWith { roundRemainingMinutes(it) }
                val active = reviewTracks.filter { (weights[it] ?: 0) > 0 }
                if (active.isNotEmpty()) allocation = IntensiveSchedule.allocate(left, kind, active, weights, englishMinutes = 0)
            }
            // 份额小的先挑时段：容量紧的日子也不会漏掉一支。
            val byShare = tracks.sortedBy { allocation.minutes[it] ?: 0 }
            for (track in byShare) {
                if (left < BlockPolicy.MIN_ANY) {
                    missingToday += track
                    trackUnplaced[track] = "当天可排容量用完"
                    continue
                }
                val share = allocation.minutes[track] ?: 0
                if (track in reviewTracks && !pureReview) {
                    // 基础还没全部结束：能放下整步二轮就排整步，放不下再留 30 分钟巩固。
                    // 不把更长的二轮裁短后记成已覆盖，也不把这一支的二轮排到还在基础的支前面占满全天。
                    // `left` 只决定"整步二轮放不放得下"；二轮排完以后落到巩固时按 MAX_KEEP_MINUTES 封顶，
                    // 不会再把当天剩余容量并成一条假任务——2026-10-23 审计实测那正是 755 分钟巩固的成因。
                    if (placeForTrack(track, left, fullRound = true)) continue
                    if (placeForTrack(track, min(REVIEW_BLOCK_MINUTES, left))) continue
                    missingToday += track
                    trackUnplaced[track] = reasonFor(track)
                    continue
                }
                if (track in reviewTracks) {
                    val want = max(share, BlockPolicy.MIN_ANY)
                    if (placeForTrack(track, want, fullRound = true)) continue
                    if (placeForTrack(track, min(REVIEW_BLOCK_MINUTES, left))) continue
                    missingToday += track
                    trackUnplaced[track] = reasonFor(track)
                    continue
                }
                if (share <= 0) {
                    missingToday += track
                    trackUnplaced[track] = reasonFor(track)
                    continue
                }
                val want = if (policy.splitTopicUnits) max(share, BlockPolicy.MIN_ANY)
                else min(max(share, BlockPolicy.MIN_ANY), BlockPolicy.target(subjectOfTrack(track), "基础"))
                if (placeForTrack(track, want)) continue
                missingToday += track
                trackUnplaced[track] = reasonFor(track)
            }

            // 重试一轮：刚才没排上的那一支，可能只是因为它的**前置**还没有被排进计划。
            // 前置一旦排完，后面的支就能接上——不绕过前置，只是把顺序摆对。
            // 旧口径（前后对照）没有这一轮，保持历史行为。
            if (policy.sameDayContinuation) {
                for (track in byShare.filter { it in missingToday }) {
                    if (left < BlockPolicy.MIN_ANY) break
                    val share = allocation.minutes[track] ?: 0
                    val want = when {
                        track in reviewTracks && !pureReview -> min(REVIEW_BLOCK_MINUTES, left)
                        share > 0 -> max(share, BlockPolicy.MIN_ANY)
                        else -> 0
                    }
                    if (want < BlockPolicy.MIN_ANY) continue
                    if (placeForTrack(track, want, fullRound = pureReview && track in reviewTracks)) missingToday -= track
                }
            }

            // ---------- 2.5) 周末之后的收尾：政治与余量都不参与 ----------
            // 政治与余量两段各自带 kind != EXTEND 的开关，见下文；这里只留一个锚点，
            // 方便读代码时看清周末这一天的顺序：英语 → 六门拓展课 → （没有主线）。

            // ---------- 3) 政治：开放后单独一块，不挤掉两条主线 ----------
            // 周末拓展日不排政治：这两天已经排了拓展课程，政治顺延到工作日。
            if (kind != IntensiveSchedule.DayKind.EXTEND && !day.isBefore(opensOn(source, "politics")) && left >= BlockPolicy.MIN_ANY) {
                val want = min(BlockPolicy.target("politics", "基础"), left)
                if (!placeForTrack("politics", want)) trackUnplaced["politics"] = reasonFor("politics")
            }

            // ---------- 4) 余量：各支在自己份额内继续排块；用不完的分钟按剩余量再分 ----------
            // 2026-10-22：份额是按剩余工作量算出来的**当天该占的分钟**，
            // 落后最远的支要能把这份份额用完（多排几块实质内容），否则当天的容量会白扔。
            // 2026-10-23：周末拓展日不走这一段——周末的空档留给正常作息，
            // 不因为旧容量口径把拓展内容拉长，也不把考研主线塞回周末。
            var extra = kind != IntensiveSchedule.DayKind.EXTEND
            while (extra && left >= BlockPolicy.MIN_ANY) {
                extra = false
                // 4a) 份额内继续排：这一支今天该占的分钟还没用完，就接着排下一块实质内容。
                val byNeed = tracks.sortedByDescending { (allocation.minutes[it] ?: 0) - (usedTrack[it] ?: 0) }
                for (track in byNeed) {
                    if (left < BlockPolicy.MIN_ANY) break
                    val share = allocation.minutes[track] ?: 0
                    val used = usedTrack[track] ?: 0
                    if (used >= share) continue
                    if ((perTrack[track] ?: 0) >= maxBlocksPerTrack) continue
                    val room = share - used
                    if (room < BlockPolicy.MIN_ANY) continue
                    if (placeForTrack(track, room, fullRound = pureReview && track in reviewTracks)) extra = true
                }
                if (extra) continue
                // 4b) 某支用不完自己的份额（前置未达、块长限制）：多出来的分钟按**剩余工作量**
                // 再分给还排得下的支，不白白空着。
                val leftWeights = tracks.associateWith { track ->
                    val base = remainingMinutesOf(track)
                    if (base > 0) base else if (pureReview) roundRemainingMinutes(track) else 0
                }
                val canTake = tracks.filter { (leftWeights[it] ?: 0) > 0 && (perTrack[it] ?: 0) < maxBlocksPerTrack }
                if (canTake.isEmpty()) break
                // 2026-11-02（A18 续修）：二次分配只能用**当天分配里还没用完的份额**，
                // 不能拿全部剩余容量重新分一遍 —— 考试周减掉的新学额度会在这里被自己填回去。
                // 正常日这份"未用完的份额"就等于剩余容量（分配总量 = 当天目标），
                // 所以既有行为不变；考试周它小于剩余容量，减量守得住。
                val englishLeft = maxOf(0, (allocation.minutes["english"] ?: 0) -
                    (usedTrack["english-vocabulary"] ?: 0) - (usedTrack["english-reading"] ?: 0))
                val unusedShare = tracks.sumOf { maxOf(0, (allocation.minutes[it] ?: 0) - (usedTrack[it] ?: 0)) } + englishLeft
                val second = IntensiveSchedule.allocate(
                    min(left, unusedShare), kind, canTake,
                    if (policy.workloadWeights) leftWeights else null,
                    englishMinutes = 0
                )
                if (second.minutes.isEmpty()) break
                val order = canTake.sortedBy { second.minutes[it] ?: 0 }
                for (track in order) {
                    if (left < BlockPolicy.MIN_ANY) break
                    if ((perTrack[track] ?: 0) >= maxBlocksPerTrack) continue
                    val share = second.minutes[track] ?: 0
                    if (share < BlockPolicy.MIN_ANY) continue
                    if (placeForTrack(track, share, fullRound = pureReview && track in reviewTracks)) extra = true
                }
            }

            ready += today
            if (!schedulableLeft() && end == null) end = day

            // 满容量日没排满时，内部记录真实原因：是块长约束、前置未达，还是内容用完。
            val placedMinutes = placed.filter { it.date == day.toString() }.sumOf { it.minutes } + usedToday
            if (placedMinutes < target) {
                val longest = Planner.freeSlots(live(), day).maxOfOrNull { it.duration } ?: 0
                val reason = when {
                    longest < BlockPolicy.MIN_MAIN ->
                        "块长约束：当天目标 $target 分钟，实际排入 $placedMinutes 分钟，剩余最长连续空档只有 $longest 分钟，放不下一个 ${BlockPolicy.MIN_MAIN} 分钟的连续块"
                    missingToday.isNotEmpty() ->
                        "前置/内容约束：${missingToday.joinToString("、")} 今天没有可执行的小节（${missingToday.map { trackUnplaced[it] ?: "未知" }.joinToString("；")}）"
                    nodeBusyBlocked ->
                        "块数约束：同一支一天最多排 $maxBlocksPerTrack 块（当天目标 $target 分钟，实际排入 $placedMinutes 分钟），剩下的实质内容要等下一个学习日"
                    else ->
                        "内容已排完：当天各学习线可排的内容都已落位，剩余 ${target - placedMinutes} 分钟没有对应的可执行单元"
                }
                capacityRows += ScopeRow("capacity:$day", "容量审计", "", day.toString(), "容量未达目标", reason)
            }
            // 2026-10-23：周末拓展课当天没排上的原因也进内部说明（课程已排完不算缺口）。
            weekendUnplacedToday.forEachIndexed { index, (name, reason) ->
                capacityRows += ScopeRow("weekend:$day#$index", "周末拓展", "", day.toString(), "本节未排入", "$name：$reason")
            }

            if (placedToday == 0 && waiting(source, day, foundation, ready, nodeById, occupied)) {
                val next = nextGate(source, day)
                if (next != null && next.isAfter(day) && !next.isAfter(roundLimit)) {
                    day = next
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
        val endText = (end ?: placed.filter { isFoundationRound(sourceField(it.customSource, "轮次")) }.maxOfOrNull { it.date }?.let { LocalDate.parse(it) })?.toString().orEmpty()
        val capacity = "第20周（${semesterEnd(source)}）之后的大学课表还没确认。这段时间按当前每周学习窗口估算容量，时段标为预计，每日目标分钟没有提高。可在课表与时间里修改。" +
            "每天按真实可排容量的 90% 安排：英语保底 ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟，数学日排高数、线代、概率三支，408 日排数据结构、操作系统、计组、计网四支；C++ 融入 408 的材料与代码练习，不单独占主线块。"
        val kept = baseTasks.filter { it.date >= from.toString() && it.status != "已延期" }
        // 2026-10-22：逐单元工时守恒台账。未被真实完成的单元恒满足
        // placedMinutes + keptMinutes + residualMinutes == blockMinutes。
        // 整步放置保证 placedMinutes 要么是 blockMinutes，要么是 0，不再有中间值。
        val placedByUnit = placed.groupBy { it.id.removePrefix("h6:") }.mapValues { (_, list) -> list.sumOf { it.minutes } }
        val keptByUnit = kept.mapNotNull { t -> unitIdOf(t).takeIf { it.isNotBlank() }?.let { it to t.minutes } }.groupBy({ it.first }, { it.second })
        val ledger = foundation.map { unit ->
            val isRealDone = unit.id in done || unit.id in consumed
            val placedMinutes = placedByUnit[unit.id] ?: 0
            val keptMinutes = keptByUnit[unit.id]?.sum() ?: 0
            val residual = if (isRealDone) 0 else max(0, unit.blockMinutes - placedMinutes - keptMinutes)
            val reason = when {
                isRealDone -> "真实完成（纸书小节结束或已做完的任务），不计入剩余工作量"
                placedMinutes > 0 && residual == 0 -> "整块排入计划：${placedMinutes} 分钟"
                keptMinutes > 0 && residual == 0 -> "沿用计划里已有的未完成任务，未重排"
                keptMinutes > 0 -> "沿用已有任务占住 ${keptMinutes} 分钟，剩余 $residual 分钟明确内部待排"
                else -> trackUnplaced[unit.trackId]?.let { "内部待排 $residual 分钟：$it" }
                    ?: "内部待排 $residual 分钟：一轮目标 $ROUND_ONE_END 前没有找到能完整放下它的合法时段"
            }
            UnitLedger(unit.id, unit.trackId, unit.blockMinutes, isRealDone, placedMinutes, keptMinutes, residual, reason)
        }
        val trackRows = known.mapNotNull { id ->
            val units = foundation.filter { it.trackId == id }
            if (units.isEmpty()) null else {
                val (name, parent, _) = meta(id)
                val real = units.count { it.id in done }
                val endDates = placed.filter { sourceField(it.customSource, "学习线") == id && isFoundationRound(sourceField(it.customSource, "轮次")) }.map { it.date } +
                    kept.mapNotNull { t -> source.identity(t).parentId.takeIf { pid -> units.any { it.id == pid } }?.let { t.date } }
                val r2Dates = placed.filter { sourceField(it.customSource, "学习线") == id && it.kind == "二轮" }.map { it.date }
                val pageGaps = units.map { it.pageNote }.filter { "待核实" in it }.distinct()
                val blockedRound = id in blocksRound
                val status = when {
                    !blockedRound && real == units.size -> "已完成"
                    real > 0 -> "进行中"
                    else -> "尚未开始"
                }
                // 2026-10-22：这一支还剩多少基础分钟（真实工作量口径）与这一周实际分到多少分钟。
                // 已完成的内容要扣掉：已完成的小节（书签）**和**已经做完的任务都算完成，
                // 不能因为书签没更新就把学过的内容又算成"还要学一遍"。
                val plannedMinutes = placed.filter { sourceField(it.customSource, "学习线") == id && isFoundationRound(sourceField(it.customSource, "轮次")) }.sumOf { it.minutes }
                val remainingMinutes = units.filter { it.id !in done && it.id !in consumed }.sumOf { it.blockMinutes }
                // 这一支**自己**最后一周分到的分钟：按它自己最后一块基础块的位置算，
                // 不用整份计划的最后一周（那会让先完成的支显示 0）。
                val foundationDates = placed.filter {
                    sourceField(it.customSource, "学习线") == id && isFoundationRound(sourceField(it.customSource, "轮次"))
                }.map { it.date }
                val weeklyMinutes = if (foundationDates.isEmpty()) 0 else {
                    val weekStart = LocalDate.parse(foundationDates.max()).minusDays(6)
                    placed.filter {
                        sourceField(it.customSource, "学习线") == id &&
                            isFoundationRound(sourceField(it.customSource, "轮次")) &&
                            !LocalDate.parse(it.date).isBefore(weekStart)
                    }.sumOf { it.minutes }
                }
                val estimated = units.any { it.estimated }
                TrackSummary(
                    id, name, parent, real, units.size,
                    if (!blockedRound && real == units.size) 2 else 1,
                    if (blockedRound) "" else if (real == units.size && endDates.isEmpty()) "已完成" else endDates.maxOrNull().orEmpty(),
                    if (blockedRound) "" else r2Dates.minOrNull().orEmpty(),
                    if (blockedRound) 0 else r2Dates.size,
                    status,
                    pageGaps,
                    opensOn(source, id).toString(),
                    remainingMinutes,
                    weeklyMinutes,
                    estimated
                )
            }
        }.filter { it.total > 0 }
        val shownEnd = end ?: placed.filter { isFoundationRound(sourceField(it.customSource, "轮次")) }.maxOfOrNull { it.date }?.let { LocalDate.parse(it) }
        val audit = foundation.map { unit ->
            val state = when {
                unit.id in done -> "已完成"
                unit.id in ready -> "已安排"
                else -> "暂未安排"
            }
            val reason = when (state) {
                "已完成" -> "纸书小节已结束"
                "已安排" -> if (unit.id in occupied) "保留的未完成任务占着这一步" else "已排入当前计划"
                else -> trackUnplaced[unit.trackId]?.let { "一轮目标 $ROUND_ONE_END 前没有排入：$it" }
                    ?: "一轮目标 $ROUND_ONE_END 前没有排入"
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
                else -> "二轮待排：当天没有排到这一支的巩固位"
            }
            ScopeRow(unit.id, unit.trackId, unit.nodeId, unit.sectionLabel, state, reason)
        } + scopeNotes + gaps.map { ScopeRow(it.nodeId, "未归类", it.nodeId, it.title, "范围缺失", it.reason) } + supportNotes +
            capacityRows +
            (if (infeasibleDays.isEmpty()) emptyList() else listOf(
                ScopeRow(
                    "capacity:infeasible", "容量审计", "", "容量不足的日子", "暂未安排",
                    "这些日子真实可排容量不足 ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟，放不下英语保底：${infeasibleDays.joinToString("、")}"
                )
            )) +
            (if (dayNotes.isEmpty()) emptyList() else dayNotes.mapIndexed { index, note ->
                ScopeRow("daykind:$index", "排程说明", "", "学习日类型", "已调整", note)
            })
        return FoundationProjection(
            placed, slots,
            FoundationSummary(endText, complete, blockers.distinct(), capacity, examNote(source, shownEnd, complete), "", 0, unfinished, trackRows),
            audit,
            dayKinds.toMap(),
            ledger
        )
    }

    private fun empty(source: StudySnapshot, blockers: List<String>, gaps: List<Gap>, from: LocalDate, scopeNotes: List<ScopeRow> = emptyList()) = FoundationProjection(
        emptyList(), emptyList(),
        FoundationSummary("", false, blockers.distinct(), "", examNote(source, null, false), "", 0, gaps.map { it.nodeId } + scopeNotes.map { it.id }, emptyList()),
        scopeNotes,
        emptyMap()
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

    private fun emit(
        source: StudySnapshot,
        node: SyllabusNode,
        unit: UnitSpec,
        day: LocalDate,
        minutes: Int,
        round: String,
        foundation: List<UnitSpec>,
        codeExercise: String = "",
        continuation: Boolean = false
    ): LearningTask {
        val progress = source.progress(node.id)
        val isFoundation = isFoundationRound(round)
        val sameSection = isFoundation && unit.sectionIndex == completedSections(source, node.id)
        val planned = progress.copy(
            sectionIndex = unit.sectionIndex.coerceAtLeast(0),
            locator = if (sameSection && progress.locatorSection == progress.sectionIndex) progress.locator else "",
            nextExercise = if (sameSection) progress.nextExercise else "",
            sectionFinished = false
        )
        val material = StudyMaterials.assignment(node, minutes, max(1, unit.sectionIndex + 1), planned)
        val deps = if (isFoundation) node.prerequisites.ifBlank { "无" } else foundation.filter { it.nodeId == node.id }.joinToString(",") { it.id }.ifBlank { "无" }
        val split = isFoundation && unit.stepCount > 1
        // 书签上记着的下一道题：续块也要带上它，否则用户接着做时不知道从哪题开始。
        val nextCue = planned.nextExercise.takeIf { it.isNotBlank() }?.let { "从第${it}题继续，" }.orEmpty()
        var practice = when {
            !isFoundation -> {
                val drills = node.exercises.trim().take(180).ifBlank { "这一节教材没有单独列出的练习条目" }
                "做「${unit.sectionLabel}」的纸书练习并订正：$drills。这一遍做完就结束，不把同一题排进下一天再刷。真实错题出现后只替换尚未开始的错题回访，这里不预写会错的题号。这是预计进入二轮，只有该学习线基础真正完成后才算实际二轮。"
            }
            continuation -> "接着上一块做完「${unit.sectionLabel}」剩下的部分：${nextCue}把这一节没做完的例题与配套习题做完，核对后记一个错因。"
            split && unit.stepIndex == 0 -> "这一步只核对讲解里的定义，不做本节习题。习题留到下一步。"
            else -> material.practice
        }
        var read = when {
            !isFoundation -> "回看「${unit.sectionLabel}」的适用条件和易混点。这是预计进入二轮，只有该学习线基础真正完成后才算实际二轮。"
            continuation -> "接着上一块继续读「${unit.sectionLabel}」剩下的部分，不重读已经读过的段落。"
            split && unit.stepIndex == 0 -> "只读「${unit.sectionLabel}」的讲解或例题。这一步结束不等于本节结束。"
            split -> "不重复上一小步已经读过的部分。沿书签继续「${unit.sectionLabel}」。"
            else -> material.read
        }
        // C++ 不再是独立主科：最小代码练习直接落在 408 的材料里，不另排整天的主线块。
        if (isFoundation && unit.trackId in csTracks && codeExercise.isNotBlank()) {
            read = "$read\n$codeExercise"
            practice = "$practice\n跑一次上面的最小代码练习并写下一句结论；C++ 融入 408，不另开一条语言学习线。"
        }
        val text = sourceText(material.book, if (isFoundation) material.step else 1, "${node.chapter} → ${unit.sectionLabel}", read, practice, round, unit, deps, node.objective)
        val title = if (isFoundation) material.title else "二轮 · ${unit.sectionLabel}"
        return LearningTask("h6:${unit.id}", node.id, day.toString(), title, minutes, round, difficulty = if (isFoundation) 1 else 2, customSource = text)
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

    /**
     * 这一支下一份可执行的小节。
     *
     * 严格按顺序取：同一知识点今天已经有任务时不往后跳，
     * 章节顺序不能因为"今天多排一块"而乱掉。
     */
    private fun nextReady(
        track: String,
        foundation: List<UnitSpec>,
        ready: Set<String>,
        today: Set<String>,
        nodes: Map<String, SyllabusNode>,
        occupied: Set<String> = emptySet()
    ): UnitSpec? {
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

    private fun keepUnit(track: String, target: KeepTarget, day: LocalDate, id: String) = UnitSpec(
        nodeId = target.nodeId,
        trackId = track,
        sectionIndex = target.sectionIndex,
        sectionLabel = target.sectionLabel,
        pageNote = target.pageNote,
        round = "二轮巩固",
        explicitId = id,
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
        // 主学习线都从学习起点开放，这里只剩政治这类有明确开始日的内容。
        val gates = listOf(opensOn(source, "politics")).filter { it.isAfter(day) }
        return gates.minOrNull()
    }

    private fun open(source: StudySnapshot, track: String, day: LocalDate, foundation: List<UnitSpec>, ready: Set<String>): Boolean {
        if (track !in known) return false
        val started = foundation.any { it.trackId == track && it.id in ready && completedSections(source, it.nodeId) > 0 }
        return !day.isBefore(opensOn(source, track)) || started
    }

    /**
     * 学习线的开放日。
     *
     * 2026-10-21：取消线代、概率、数据结构、操作系统的学期末推迟 ——
     * 七条主学习线都从学习起点开放，当天是数学日还是 408 日只决定当天排哪几支。
     */
    fun opensOn(source: StudySnapshot, track: String): LocalDate {
        val start = LocalDate.parse(source.profile.startDate)
        val configured = when (track) {
            "politics" -> LocalDate.parse(source.profile.politicsStart)
            else -> start
        }
        if (track == "politics" && source.profile.politicsStart == "2027-07-01" && configured.isAfter(LocalDate.parse(ROUND_ONE_END))) {
            val gate = semesterEnd(source)
            val limit = LocalDate.parse(ROUND_ONE_END)
            return if (!gate.isAfter(limit)) gate else start
        }
        return configured
    }

    /**
     * 当天要覆盖的学习线。
     *
     * 2026-10-21：不再按学期进度分两套列表。数学日排高数、线代、概率三支，
     * 408 日排数据结构、操作系统、计组、计网四支，英语两条基础线每天都排。
     */
    private fun priority(source: StudySnapshot, day: LocalDate, kind: IntensiveSchedule.DayKind): List<String> {
        val order = LinkedHashSet<String>()
        order += IntensiveSchedule.tracksOf(kind)
        order += englishTracks
        if (!day.isBefore(opensOn(source, "politics"))) order += "politics"
        return order.toList()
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

    /** 子学习线对应的主科科目。块长与锚点按主科算，覆盖按子学习线算。 */
    private fun subjectOfTrack(track: String) = when (track) {
        "math", "linear", "probability" -> "math"
        "co", "net", "ds", "os" -> "cs"
        "english-vocabulary", "english-reading" -> "english"
        "politics" -> "politics"
        else -> "cs"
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
        val plan = workloadPlan(node, listed, SchedulePolicy.current)
        val steps = plan.sections.getOrNull(sectionIndex) ?: plan.sections.firstOrNull().orEmpty()
        return steps.size.coerceAtLeast(1)
    }

    /**
     * 一个知识点的步计划。
     *
     * 2026-10-22：新口径按教材真实的小节目录与练习条目估工作量
     * （见 [TrackWorkload]）；旧口径（`SchedulePolicy.legacy`）保留原来的粒度，
     * 只用于前后对照。
     */
    private fun workloadPlan(node: SyllabusNode, sections: List<String>?, policy: SchedulePolicy): TrackWorkload.Plan {
        if (policy.splitTopicUnits) return TrackWorkload.planFor(node, sections)
        val labels = sections ?: listOf(node.title)
        val planned = labels.mapIndexed { index, label ->
            val text = sections?.getOrNull(index) ?: label
            if (sections != null) {
                if (("讲解" in text && "习题" in text) || node.id.startsWith("math-")) listOf(45, 45)
                else listOf(60)
            } else {
                listOf(60)
            }
        }
        return TrackWorkload.Plan(planned, "旧口径：按固定块长估计，不反映真实题量", true)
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
         * 2026-10-22：这个单元的**内容**分钟（不含定制五题小测与订正）。
         *
         * 由 [TrackWorkload] 按教材真实的小节目录与练习条目估出来。
         * 旧口径没有这个数：所有单元被当成等长的一块，于是"线代整章一小节"和
         * "高数半讲一小节"被当成同样的工作量，分配比例也就失去依据。
         */
        val contentMinutes: Int = 0,
        /**
         * 这一步的估时是不是**保守默认**（教材没有可数的练习条目）。
         * 标出来是为了让用户知道"这个数是估的"，不是假装精确。
         */
        val estimated: Boolean = false,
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

        /** 这一块的总分钟：内容 + 定制五题小测 + 订正。 */
        val blockMinutes: Int get() = TrackWorkload.blockMinutes(contentMinutes)
    }
}
