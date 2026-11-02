package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil

/**
 * 近程生成器（7/84 天）的入口。
 *
 * 2026-10-21：日结构改为高强度双主线，旧的"先 C++ 后 408、整线替代"与
 * "学期末才开放线代/概率/数据结构/操作系统"两条路径都取消了。
 * 具体排法见 [IntensiveDayPlan]，口径全部来自 [IntensiveSchedule]。
 */
internal object GentlePlanner {
    fun generate(s: StudySnapshot, program: StudyProgram, from: LocalDate, days: Int, notBefore: Int, asOf: LocalDate): GeneratedPlan =
        IntensiveDayPlan.generate(s, from, days, notBefore, asOf, program.startDate)

    /**
     * 子学习线。与 [IntensiveSchedule.trackOf] 同义：
     * 数学三支、408 四支按子学习线识别，不因为共用同一个 subjectId 就当成一项。
     */
    fun track(n: SyllabusNode): String = IntensiveSchedule.trackOf(n)

    fun inferCsTrack(n: SyllabusNode): String = IntensiveSchedule.inferCsTrack(n)
}

private const val ANCHOR_ENGLISH = 1140
private const val ANCHOR_MATH = 540
private const val ANCHOR_CS = 840

/**
 * 子学习线。数学三支与 408 四支按 [IntensiveSchedule.trackOf] 识别；
 * 英语拆成词汇与阅读两条基础线。
 */
private fun branchOf(node: SyllabusNode?): String? {
    if (node == null) return null
    return when (val track = IntensiveSchedule.trackOf(node)) {
        "english" -> if (node.id == "english-129") "english-vocabulary" else "english-reading"
        else -> track
    }
}

private fun branchLabel(branch: String): String = when (branch) {
    "math" -> "高数"
    "linear" -> "线代"
    "probability" -> "概率"
    "co" -> "计组"
    "net" -> "计网"
    "ds" -> "数据结构"
    "os" -> "操作系统"
    "english-vocabulary" -> "英语词汇"
    "english-reading" -> "英语阅读"
    else -> branch
}

/** 某条子学习线的知识点，按课程顺序。 */
private fun nodesOf(s: StudySnapshot, branch: String): List<SyllabusNode> =
    s.nodes.filter { branchOf(it) == branch }.sortedBy { it.order }

/**
 * 某条子学习线还没做完的单元：知识点 × 小节。
 *
 * 节点推进规则：**已经在学的小节没做完，就不排后面的节点**（纸书推进）。
 * 判断依据是真实进度记录：某个节点有 book-progress 记录、但它的小节还没做完时，
 * 这一支当天就停在这个节点上，等用户真的把小节做完再进入下一个节点。
 * 还没开始过的节点不受限制（那正是计划要排的内容）。
 */
private fun unitsOf(s: StudySnapshot, branch: String): List<Pair<SyllabusNode, Int>> {
    val out = mutableListOf<Pair<SyllabusNode, Int>>()
    for (node in nodesOf(s, branch)) {
        val total = OwnedBooks.sectionCount(node.id)
        val done = FoundationHorizon.completedSections(s, node.id)
        out += (done until total).map { node to it }
        val inProgress = done < total && s.versions.any { it.id == "book-progress:${node.id}" }
        if (inProgress) break
    }
    return out
}

/**
 * 高强度双主线的近程日结构（GentlePlanner 与 DailyPlanner 共用一套）。
 *
 * 口径全部来自 [IntensiveSchedule]，这里不另立一套容量或日类型：
 * - 英语先保底 [IntensiveSchedule.ENGLISH_MIN_MINUTES] 分钟实质学习，词汇与阅读都要有实质安排；
 * - 数学日给高数/线代/概率各至少一个可执行内容块，408 日给数据结构/操作系统/计组/计网各至少一个；
 * - 目标分钟 = 当天真实可排容量的 90%，没有 25 分钟起步，也没有 180 分钟封顶；
 * - 块与块之间按 [Planner.BREAK_MINUTES] 留休息，休息单独占时；
 * - 放不下的内容只进内部记录（unplaced / infeasible），前台不展示缺口清单，也不误记完成。
 */
internal object IntensiveDayPlan {

    /** 一条子学习线上的一个可执行内容单元：某个知识点的某一个小节。 */
    private data class Unit(val node: SyllabusNode, val section: Int)

    /** 一条子学习线的推进状态：剩下的可排单元按顺序消耗，消耗完转二轮。 */
    private class Track(val units: MutableList<Unit>) {
        fun peek(): Unit? = units.firstOrNull()
        fun drop() { if (units.isNotEmpty()) units.removeAt(0) }

        /**
         * 2026-10-22：这一支还剩多少**内容分钟**（真实工作量口径）。
         *
         * 用的是与全程计划同一套 [TrackWorkload] 估计：近程生成与全程计划
         * 不能对"还剩多少"给出两套答案。
         */
        fun remainingMinutes(): Int = units.sumOf { unit ->
            val plan = TrackWorkload.planFor(unit.node, OwnedBooks.sections(unit.node.id))
            val steps = plan.sections.getOrNull(unit.section) ?: listOf(plan.contentMinutes)
            steps.sumOf { TrackWorkload.blockMinutes(it) }
        }
    }

    /**
     * 生成近程计划。
     *
     * @param startGate 学习方案的开始日，早于这一天的日期不排（GentlePlanner 用）。
     */
    fun generate(
        s: StudySnapshot,
        from: LocalDate,
        days: Int,
        notBefore: Int,
        asOf: LocalDate,
        startGate: String? = null
    ): GeneratedPlan {
        require(days in 1..84 && notBefore in 0..1440)
        val tasks = mutableListOf<LearningTask>()
        val assignments = mutableListOf<TaskAssignment>()
        val notes = mutableListOf<String>()
        val unplaced = mutableListOf<String>()
        val infeasible = mutableListOf<String>()
        val dayKinds = linkedMapOf<String, String>()
    // 2026-10-23：周末拓展课的推进游标，跨天共用，避免同一天/同一周重复排同一节。
    val weekendPlanned = mutableSetOf<String>()

        val dates = (0 until days).map { from.plusDays(it.toLong()) }
            .filter { startGate == null || it.toString() >= startGate }
        if (dates.isEmpty()) return GeneratedPlan(tasks, assignments, notes, unplaced, dayKinds, infeasible)

        val nodes = s.nodes.filterNot { it.id.startsWith(WeekendCourses.NODE_PREFIX) }.associateBy { it.id }
        // 每条子学习线的可排单元：按真实进度裁掉已经做完的小节，剩下的按顺序推进。
        val branches = LinkedHashMap<String, Track>()
        (IntensiveSchedule.MATH_TRACKS + IntensiveSchedule.CS_TRACKS + IntensiveSchedule.englishTracks()).forEach { branch ->
            val units = unitsOf(s, branch).map { (node, section) -> Unit(node, section) }
            if (units.isNotEmpty()) branches[branch] = Track(units.toMutableList())
        }
        // 当天真正可能排到内容的支：**这一支有知识点**（不是"还有没做完的小节"）。
        // 基础小节做完的支当天仍要排二轮巩固，它依旧算有内容；
        // 整条支一个知识点都没有时，它的份额会被白白浪费，把真正有内容的那一支挤掉。
        val tracksWithContent = (IntensiveSchedule.MATH_TRACKS + IntensiveSchedule.CS_TRACKS)
            .filter { branch -> s.nodes.any { branchOf(it) == branch } }

        // 学习日类型：先按锚点逐日交替，必要时按真实课表交换相邻两天（结果写进 dayKinds）。
        val kinds = dates.map { IntensiveSchedule.dayKind(s, it) }.toMutableList()
        swapAdjacentKinds(dates, kinds, s, notBefore, asOf)

        dates.forEachIndexed { index, date ->
            val kind = kinds[index]
            dayKinds[date.toString()] = kind.code
            DayBuilder(s, nodes, date, kind, notBefore, asOf, branches, tracksWithContent, tasks, assignments, unplaced, infeasible, weekendPlanned).run()
        }

        // 自定义节点还没归类时给用户一句说明。这不是缺口清单，不进 unplaced。
        s.nodes.filter { it.id.startsWith("custom-") && branchOf(it) == "unclassified-cs" }.forEach {
            notes += "${it.title} 还没有归入计组、计网、数据结构或操作系统，本学期计划不会静默跳过提示。请在知识树里选择归属。"
        }
        return GeneratedPlan(tasks, assignments, notes, unplaced, dayKinds, infeasible)
    }

    /**
     * 相邻两天的学习日类型可以互换，让放不下一整组内容的那天换到容量更充裕的一天。
     * 只在"当天确实放不下自己那一支、而邻居放得下"时换，两条主线仍然均衡（一次交换不改总数）。
     */
    private fun swapAdjacentKinds(
        dates: List<LocalDate>,
        kinds: MutableList<IntensiveSchedule.DayKind>,
        s: StudySnapshot,
        notBefore: Int,
        asOf: LocalDate
    ) {
        val persisted = IntensiveSchedule.dayKindOverrides(s)
        for (i in 0 until dates.size - 1) {
            val a = kinds[i]
            val b = kinds[i + 1]
            if (a == b) continue
            // 2026-10-23（缺陷修复）：周末是拓展日，不参与相邻两天的日类型交换。
            // 交换会把一条主线挪到周末，那天六门拓展课就没有位置了。
            if (a == IntensiveSchedule.DayKind.EXTEND || b == IntensiveSchedule.DayKind.EXTEND) continue
            // 已经持久化过的学习日类型不换：重开 App、19 点重排后同一天不能变来变去。
            if (persisted.containsKey(dates[i].toString()) || persisted.containsKey(dates[i + 1].toString())) continue
            val capA = capacityOf(s, dates[i], notBefore, asOf)
            val capB = capacityOf(s, dates[i + 1], notBefore, asOf)
            val needA = minFocus(a)
            val needB = minFocus(b)
            if (capA < needA && capB >= needA && capA >= needB && capB >= needB) {
                kinds[i] = b
                kinds[i + 1] = a
            }
        }
    }

    /** 一天放下"英语保底 + 每支一个整块 + 块间休息"至少需要的专注分钟。 */
    private fun minFocus(kind: IntensiveSchedule.DayKind): Int =
        IntensiveSchedule.ENGLISH_MIN_MINUTES +
            IntensiveSchedule.tracksOf(kind).size * (IntensiveSchedule.MIN_BLOCK + Planner.BREAK_MINUTES)

    private fun capacityOf(s: StudySnapshot, date: LocalDate, notBefore: Int, asOf: LocalDate): Int =
        IntensiveSchedule.grossCapacityMinutes(s, date, if (date == asOf) notBefore else 0)

    /** 一天的排程。 */
    private class DayBuilder(
        private val s: StudySnapshot,
        private val nodes: Map<String, SyllabusNode>,
        private val date: LocalDate,
        private val kind: IntensiveSchedule.DayKind,
        private val notBefore: Int,
        private val asOf: LocalDate,
        private val branches: MutableMap<String, Track>,
        private val tracksWithContent: List<String>,
        private val tasks: MutableList<LearningTask>,
        private val assignments: MutableList<TaskAssignment>,
        private val unplaced: MutableList<String>,
        private val infeasible: MutableList<String>,
        /** 本轮已排的拓展单元；六门课共用，保证一周只推进一节。 */
        private val weekendPlanned: MutableSet<String>
    ) {
        private val ds = date.toString()
        private val earliest = if (date == asOf) notBefore else 0
        private var slots: List<MinuteSlot> = Planner.freeSlots(s, date)
            .map { MinuteSlot(maxOf(it.start, earliest), it.end) }
            .filter { it.duration >= BlockPolicy.MIN_ANY }
        private val ids = mutableSetOf<String>()
        private val usedKinds = mutableMapOf<String, MutableSet<String>>()

        fun run() {
            // 用户明确标的休息日：尊重，不排任务，也不记成容量缺口。
            if (s.availability.any { it.dayOfWeek == date.dayOfWeek.value && it.rest }) return
            val target = IntensiveSchedule.targetMinutes(s, date, earliest)
            if (target <= 0) {
                infeasible += "$ds 容量不足：当天没有可排的专注容量（可用时间窗口为空，或已经过去）"
                return
            }
            val existing = s.tasks.filter { it.date == ds && it.status != "已延期" }
            val existingMinutes = existing.sumOf { it.minutes }
            val existingByBranch = mutableMapOf<String, Int>()
            val existingBlocksByBranch = mutableMapOf<String, Int>()
            existing.forEach { t ->
                val branch = branchOf(nodes[t.nodeId])
                if (branch != null) {
                    existingByBranch[branch] = (existingByBranch[branch] ?: 0) + t.minutes
                    // 当天已经排过的块也算数：同一支一天的块数上限是包含已排块的。
                    existingBlocksByBranch[branch] = (existingBlocksByBranch[branch] ?: 0) + 1
                }
                // 重新生成时不能把当天已经排过的任务再排一遍：
                // 已排过的 id 直接跳过（否则会撞 Room 的 (date,nodeId,kind) 唯一索引），
                // 同一节点当天已用过的类型也不重复，接着排下一种类型（理解→例题→练习）。
                ids += t.id
                usedKinds.getOrPut(t.nodeId) { mutableSetOf() } += t.kind
            }
            val budget = (target - existingMinutes).coerceAtLeast(0)
            // 分配按**完整 target** 做：该支当天总共该占多少分钟（含已排的）。
            // 已排的分钟后面按支扣一次就够——在分配时先扣一次、后面再扣一次，
            // 同一段分钟被扣两遍，当天就少排一截。
            // 只有当天确实还能排到内容的支参与分配：整条支一个知识点都没有时，
            // 它的份额会被白白浪费，把真正有内容的那一支挤掉。
            val availableTracks = IntensiveSchedule.tracksOf(kind).filter { it in tracksWithContent }
            // 2026-10-22：份额按各支**剩下的真实工作量**分，不再用固定 3:2:2 / 2.5:2.5:2:2。
            // 基础小节都做完的支按"还要留一块复习"计权，它今天做二轮/巩固。
            val weights = availableTracks.associateWith { branch ->
                val left = branches[branch]?.remainingMinutes() ?: 0
                if (left > 0) left else FoundationHorizon.REVIEW_BLOCK_MINUTES
            }
            // 2026-11-02（A18 续修）：**混合支**按支内实际任务性质分离额度。
            //
            // 以前只把"整支内容都学完了"的支列为受保护：支里还有新学、同时有到期复习或错题时，
            // 整支打折 —— 支里的复习被一起压缩，后面的复习又只能消费缩减后的份额。
            // 现在按支内任务性质分离：这一支里"到期复习/错题"要占的那一份不打折，
            // 剩下的新学部分才按系数缩减。
            //
            // 判据只有一条：这条支今天**真的**有到期复习或未订正错题
            // （[dueReview] 与排程时用的是同一份判据，不另写一份字符串比较）。
            val reviewReserve = availableTracks.associateWith { branch ->
                if (dueReview(branch) != null) FoundationHorizon.REVIEW_BLOCK_MINUTES else 0
            }
            val allocation = IntensiveSchedule.allocate(target, kind, availableTracks, weights)
                // 2026-11-02（A18）：考试周只减新学。基础小节都做完、今天只做复习/巩固的支
                // 份额不打折；其余新学份额按系数缩减。合同："复习、错题和已保留任务不动"。
                .withExamFactor(
                    s.examFactor(date),
                    // 2026-11-02（A18 续修）：受保护支的判据是"**没有待排的新内容单元**"，
                    // 不是"剩余分钟为 0"。
                    // 剩余分钟是**估算**（教材范围没确认时可能是 0），但单元还在的时候，
                    // 这一支仍然是新学支，必须参与减量；按旧判据会把它误当成"内容已学完"，
                    // 结果考试周不减它的量，减量整块落空。
                    // 2026-11-02（A18 续修）：受保护支的判据是"**没有待排的新内容单元**"，
                    // 不再绕道"剩余分钟 ≤ 0"。两者在当前估算口径下等价（估算最小为 1），
                    // 但直接看单元更贴近意图，也不依赖工作量估算。
                    availableTracks.filter { branches[it]?.peek() == null }.toSet(),
                    reviewReserve
                )
            // 2026-11-02（A18 续修）：考试周期间每一支的份额**不得超过它减量后的份额**。
            // 正常日没有上限（保持既有行为）；考试周把上限钉死在减量后的份额上，
            // 追加、补位与"内容已排完的支剩下的份额平摊"都绕不过它。
            val shareCeiling: Map<String, Int>? =
                if (s.examFactor(date) < 1.0) allocation.minutes else null
            val englishDone = (existingByBranch["english-vocabulary"] ?: 0) + (existingByBranch["english-reading"] ?: 0)
            if (budget < IntensiveSchedule.ENGLISH_MIN_MINUTES && englishDone <= 0) {
                infeasible += "$ds 容量不足：当天可排容量 $target 分钟，扣掉已排任务只剩 $budget 分钟，不足英语 ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟"
            }
            // 顺序：英语先行 → 主线各支齐全 → 余量分给下一小节、练习与错题巩固。
            placeEnglish(allocation, existingByBranch)
            // 2026-10-23：周末是拓展日。六门课按各自模板时段整步放置，
            // 排完就收工——不排数学 / 408 主线，也不用主线回填剩下的空档。
            if (kind == IntensiveSchedule.DayKind.EXTEND) {
                WeekendCourses.coursesOn(date.dayOfWeek).forEach { placeWeekendCourse(it) }
                return
            }
            placeMainLines(allocation, existingByBranch, existingBlocksByBranch, shareCeiling)
            allocation.missingTracks.forEach { missing -> recordMissing(missing, allocation) }
        }

        /** 本轮已经排过的拓展单元：跨天推进用，不重复排同一节。 */
        private fun weekendProgress(courseId: String): Int =
            WeekendCourses.completedSections(s, courseId) + weekendPlanned.count { it.startsWith("weekend-$courseId#") }

        private fun weekendPrereqMet(ref: String): Boolean {
            val unit = WeekendCourses.sectionUnit(ref.substringBefore('#'), ref.substringAfter('#').toIntOrNull() ?: 0)
            val courseId = unit.substringAfter("weekend-").substringBefore('#')
            val section = unit.substringAfter('#').substringBefore('#').toIntOrNull() ?: 0
            val course = WeekendCourses.byId[courseId] ?: return false
            if (course.prerequisite != null && weekendProgress(course.prerequisite) == 0) return false
            return weekendProgress(courseId) > section
        }

        /** 一门周末拓展课：整步放进模板时段，放不下就按合法空档顺延，都不行就这一段不排。 */
        private fun placeWeekendCourse(course: WeekendCourses.Course) {
            val sectionIndex = weekendProgress(course.id)
            if (sectionIndex >= course.sections.size) {
                unplaced += "$ds ${course.name}：全部 ${course.sections.size} 节都已排进计划，等真实完成后再排下一轮"
                return
            }
            val section = course.sections[sectionIndex]
            // 缺可读正文的小节整节不排（"缺材料仅内部保留"）：正文还没写出来就排进计划，
            // 用户点进去只有一句标题，没有可读的东西。理由只进内部审计，不进前台缺口清单。
            if (!WeekendCourses.hasReadableContent(section)) {
                unplaced += "$ds ${course.name}：这一节还没有可读正文与配套题卷，本轮不排"
                return
            }
            val unmet = section.requires.filterNot { weekendPrereqMet(it) }
            if (unmet.isNotEmpty()) {
                unplaced += "$ds ${course.name}：前置未完成（${unmet.joinToString("、")}），本轮不排"
                return
            }
            val start = slotForWholeBlock(course.minutes, course.startMinute) ?: run {
                unplaced += "$ds ${course.name}：当天没有 ${course.minutes} 分钟连续空档" +
                    if (section.needsBoard) "；这一段还需要真实板卡与已配置工程" else ""
                return
            }
            val unit = course.unitId(sectionIndex)
            val id = "h6:$unit"
            if (id in ids) return
            val predicted = WeekendCourses.predictedDependencies(s, section)
            val task = LearningTask(
                id, course.nodeId, ds, "${course.name} · ${section.label}", course.minutes,
                WeekendCourses.KIND, difficulty = 2,
                customSource = WeekendCourses.material(
                    course, section, sectionIndex, unit, start, predicted,
                    start.takeIf { it > course.startMinute },
                    WeekendEnvironment.read(s)
                )
            )
            ids += id
            tasks += task
            assignments += TaskAssignment(id, id, ds, start, start + course.minutes)
            slots = Planner.subtract(slots, MinuteSlot(start - Planner.BREAK_MINUTES, start + course.minutes + Planner.BREAK_MINUTES))
            weekendPlanned += course.sectionUnitId(sectionIndex)
        }

        /**
         * 挑一段放得下**整块**拓展课的合法空档。
         *
         * 三条用户规则在这里落地：
         * 1. 模板时段优先：模板空档放得下就贴模板起点落；
         * 2. 放不下（个人挡期切开、午休、已排块占了）就只**往后顺延**到当天别的合法空档，
         *    不往回抢、不裁短、不顺延到工作日；
         * 3. 块长是模板给这门课的整块专注时间：没有放得下整块的空档就返回 null，
         *    由调用方如实记「这一段今天没排」，不裁成几分钟、不空标题占位。
         *
         * 候选只取自当天的剩余空档（[slots] 已经按块长与 Planner.BREAK_MINUTES 扣过已排块），
         * 所以落点必然落在可用窗口内，也不会和当天已有的块重叠。
         */
        private fun slotForWholeBlock(minutes: Int, templateStart: Int): Int? {
            val starts = slots.mapNotNull { slot ->
                val start = maxOf(slot.start, templateStart)
                start.takeIf { start + minutes <= slot.end }
            }
            return starts.minByOrNull { abs(it - templateStart) }
        }

        /**
         * 英语：先保底实质学习，词汇与阅读都在同一个预算里，小测与订正都算在块内。
         *
         * 预算够两块时，词汇与阅读各一块（都 ≥15 分钟，块长按比例）；
         * 预算只够 30 多分钟时只排一块，词汇块的材料里本来就带相邻句精读，不拆成两个 15 分钟碎片。
         */
        private fun placeEnglish(allocation: IntensiveSchedule.Allocation, existingByBranch: Map<String, Int>) {
            val share = (allocation.minutes["english"] ?: 0) -
                (existingByBranch["english-vocabulary"] ?: 0) - (existingByBranch["english-reading"] ?: 0)
            if (share < BlockPolicy.MIN_ANY) return
            val vocabBudget = if (share >= 35) minOf(30, share / 2) else share
            val vocabTrack = branches["english-vocabulary"]
            val vocabUnit = vocabTrack?.peek()
            if (vocabUnit != null) {
                if (place(vocabUnit, "理解", vocabBudget, ANCHOR_ENGLISH, "english-vocabulary", "基础") > 0) vocabTrack.drop()
            } else {
                // 词汇基础结束：每天继续真实选词与回忆，不编词表、不虚构词号。
                val node = s.nodes.firstOrNull { it.id == "english-129" }
                    ?: s.nodes.firstOrNull { branchOf(it) == "english-vocabulary" }
                if (node != null) {
                    val section = s.progress(node.id).sectionIndex.coerceIn(0, maxOf(0, OwnedBooks.sectionCount(node.id) - 1))
                    placeReview(node, section, vocabBudget, ANCHOR_ENGLISH, "english-vocabulary", null, null)
                }
            }
            val readBudget = share - vocabBudget
            if (readBudget >= BlockPolicy.MIN_ANY) {
                val readTrack = branches["english-reading"]
                val readUnit = readTrack?.peek()
                if (readUnit != null) {
                    if (place(readUnit, "理解", readBudget, ANCHOR_ENGLISH, "english-reading", "基础") > 0) readTrack.drop()
                }
            }
        }

        /**
         * 当天各支的份额（当天还能新排多少分钟）。
         *
         * 分配按**完整 target** 做：[IntensiveSchedule.allocate] 给出的是"该支当天总共占多少"，
         * 已排任务的分钟从该支扣掉（当天已经有安排的支不再重复排）；
         * 扣多了（已排超过分配）的那部分平摊给其它支——否则同一段分钟被扣两次，当天少排一截。
         *
         * 再给单支份额封顶：[BlockPolicy.MAX_SHARE_BLOCKS] × [BlockPolicy.MAX_BLOCK_MINUTES] = 270 分钟。
         * 分配结果里权重大的支可能独占大半份额，而它受块数与块长限制，多出来的分钟谁也用不掉，
         * 当天就填不满；封顶后超出的部分按比例平摊给还装得下的支（总量不变）。
         */
        private fun branchBudgets(
            allocation: IntensiveSchedule.Allocation,
            existingByBranch: Map<String, Int>,
            ceiling: Map<String, Int>?
        ): Map<String, Int> {
            val tracks = IntensiveSchedule.tracksOf(kind)
            val out = tracks.associateWith { maxOf(0, (allocation.minutes[it] ?: 0) - (existingByBranch[it] ?: 0)) }
                .toMutableMap()
            val over = tracks.sumOf { maxOf(0, (existingByBranch[it] ?: 0) - (allocation.minutes[it] ?: 0)) }
            if (over > 0) redistribute(out, over, tracks, ceiling = ceiling)
            val cap = BlockPolicy.MAX_SHARE_BLOCKS * BlockPolicy.MAX_BLOCK_MINUTES
            val excess = out.values.filter { it > cap }.sumOf { it - cap }
            out.keys.filter { out.getValue(it) > cap }.forEach { out[it] = cap }
            if (excess > 0) redistribute(out, excess, tracks, cap, ceiling)
            return out
        }

        /**
         * 把 minutes 均分给还装得下的支（总量不变，各支份额仍按原分配比例相差不多）。
         *
         * [ceiling] 是**每一支的份额上限**。考试周期间它等于该支**减量后**的份额：
         * 没有它的时候，"已排超过分配"与"内容已排完的支剩下的份额"会平摊给别的支，
         * 把减量减掉的新学额度又填回去 —— 那正是"只减新学"这条合同被破坏的地方。
         */
        private fun redistribute(
            out: MutableMap<String, Int>,
            minutes: Int,
            tracks: List<String>,
            cap: Int = Int.MAX_VALUE,
            ceiling: Map<String, Int>? = null
        ) {
            var left = minutes
            var guard = 0
            while (left > 0 && guard++ < 24) {
                fun roomOf(branch: String): Int =
                    minOf(cap, ceiling?.get(branch) ?: Int.MAX_VALUE) - (out[branch] ?: 0)
                val receivers = tracks.filter { roomOf(it) > 0 }
                if (receivers.isEmpty()) return
                val each = maxOf(1, left / receivers.size)
                var moved = 0
                receivers.forEach { branch ->
                    val give = minOf(each, roomOf(branch), left - moved)
                    if (give > 0) {
                        out[branch] = (out[branch] ?: 0) + give
                        moved += give
                    }
                }
                if (moved == 0) return
                left -= moved
            }
        }

        /**
         * 当天的主线各支：**先齐全，再分配额外强度**。
         *
         * - 第一轮：每支先保一个 ≥15 分钟的整块。份额小的那支先挑时段（它最难放下），
         *   份额大的后放、允许被压缩。这样满课日也不会漏掉一支。
         * - 后续轮次：这一支还有没排的内容单元、且当天还剩的份额 ≥15 分钟（一个完整内容块的最小值）时，
         *   允许再排一块（同一支当天最多 [BlockPolicy.MAX_BLOCKS_PER_TRACK] 块）。块长取"剩余份额 ÷ 还能排的块数"，
         *   落在 45–90 分钟；真实空档只有 20 分钟时才退到 15–44 分钟并记块长约束。
         */
        private fun placeMainLines(
            allocation: IntensiveSchedule.Allocation,
            existingByBranch: Map<String, Int>,
            existingBlocksByBranch: Map<String, Int>,
            ceiling: Map<String, Int>?
        ) {
            val tracks = IntensiveSchedule.tracksOf(kind)
            val shares = branchBudgets(allocation, existingByBranch, ceiling).toMutableMap()
            val shareCap = BlockPolicy.MAX_SHARE_BLOCKS * BlockPolicy.MAX_BLOCK_MINUTES
            val used = mutableMapOf<String, Int>()
            // 当天已经排过的块算进块数：同一支一天的块数上限是包含已排块的。
            val blocks = existingBlocksByBranch.toMutableMap()
            val contentDone = mutableSetOf<String>()

            val first = tracks.filter { (shares[it] ?: 0) >= BlockPolicy.MIN_ANY }.sortedBy { shares[it] }
            first.forEachIndexed { index, branch ->
                // 后面还有几支没落点，就给它们各留一个 ≥15 分钟的空档：
                // 满课日容量紧时，这一支不能把后面的支挤没。
                val reserve = (first.size - index - 1) * (BlockPolicy.MIN_ANY + 2 * Planner.BREAK_MINUTES)
                placeBranchBlock(branch, shares, used, blocks, contentDone, firstBlock = true, reserve = reserve)
            }

            // 内容已排完的支（当天只剩二轮巩固）剩下的份额没人用：
            // 平摊给还有内容、当天还放得下的支，再走一轮——那截空档不该白留。
            //
            // 2026-11-02（A18 续修）：考试周期间这条平摊**不能越过该支减量后的份额上限**。
            // "内容已排完的支"是复习/巩固族，它的份额没有被打折；
            // 把这份没打折的份额平摊给新学支，等于把复习的额度变成新学的额度，减量被填回去。
            val doneBranches = tracks.filter { it in contentDone }
            val spare = doneBranches.sumOf { maxOf(0, (shares[it] ?: 0) - (used[it] ?: 0)) }
            if (spare > 0) {
                val receivers = tracks.filter {
                    it !in contentDone && (shares[it] ?: 0) - (used[it] ?: 0) >= BlockPolicy.MIN_ANY &&
                        (ceiling?.get(it) ?: Int.MAX_VALUE) > (shares[it] ?: 0)
                }.sortedBy { (shares[it] ?: 0) - (used[it] ?: 0) }
                if (receivers.isNotEmpty()) {
                    var left = spare
                    receivers.forEach { branch ->
                        // 补多少：这一支还剩的份额、封顶还剩下的空间、减量后的份额上限，取小的。
                        val room = maxOf(0, minOf(
                            shareCap - (shares[branch] ?: 0),
                            (shares[branch] ?: 0) - (used[branch] ?: 0),
                            (ceiling?.get(branch) ?: Int.MAX_VALUE) - (shares[branch] ?: 0)
                        ))
                        val give = minOf(left, room)
                        if (give > 0) {
                            shares[branch] = (shares[branch] ?: 0) + give
                            left -= give
                        }
                    }
                    // 给出去的份额从"内容已排完"的支上扣掉，别让内部记录说它们还欠着。
                    var owed = spare - left
                    doneBranches.forEach { branch ->
                        val take = minOf(owed, maxOf(0, (shares[branch] ?: 0) - (used[branch] ?: 0)))
                        if (take > 0) {
                            shares[branch] = (shares[branch] ?: 0) - take
                            owed -= take
                        }
                    }
                }
            }

            var round = 1
            while (round < BlockPolicy.MAX_BLOCKS_PER_TRACK) {
                val again = tracks.filter { branch ->
                    (blocks[branch] ?: 0) < BlockPolicy.maxBlocksFor(branch) &&
                        (shares[branch] ?: 0) - (used[branch] ?: 0) >= BlockPolicy.MIN_ANY &&
                        branch !in contentDone
                }.sortedBy { (shares[it] ?: 0) - (used[it] ?: 0) }
                if (again.isEmpty()) break
                again.forEach { branch -> placeBranchBlock(branch, shares, used, blocks, contentDone, firstBlock = false) }
                round++
            }

            // 没用完的份额：写清楚是"内容已排完""块数上限""块长约束"还是"当天总容量不足"，不混成一句话。
            tracks.forEach { branch ->
                val left = (shares[branch] ?: 0) - (used[branch] ?: 0)
                if (left <= 0) return@forEach
                val free = slots.sumOf { it.duration }
                val count = blocks[branch] ?: 0
                if (left < BlockPolicy.MIN_ANY) {
                    // 碎份额：不足一个整块，当天排不出去——如实记，不悄悄丢掉。
                    unplaced += "$ds 待安排：${branchLabel(branch)} 的收尾（块长约束：这一支只剩 $left 分钟，不足一个 ≥${BlockPolicy.MIN_ANY} 分钟的整块，已排 $count 块，当天剩余空档 $free 分钟）"
                    infeasible += "$ds 块长约束：${branchLabel(branch)} 只剩 $left 分钟，不足一个 ≥${BlockPolicy.MIN_ANY} 分钟的整块（已排 $count 块，当天剩余空档 $free 分钟）"
                    return@forEach
                }
                val reason = when {
                    branch in contentDone -> "内容已排完"
                    count >= BlockPolicy.maxBlocksFor(branch) -> "块数上限"
                    free < BlockPolicy.MIN_MAIN -> "当天总容量不足（$free 分钟）"
                    else -> "块长约束"
                }
                unplaced += "$ds 待安排：${branchLabel(branch)} 的后续内容（$reason：该支还剩 $left 分钟，已排 $count 块，当天剩余空档 $free 分钟）"
                infeasible += "$ds $reason：${branchLabel(branch)} 还剩 $left 分钟没有排进当天（已排 $count 块，当天剩余空档 $free 分钟）"
            }
        }

        /**
         * 给一条分支排一个内容块。返回真正排进去的分钟。
         *
         * @param firstBlock 第一轮：到期复习优先（复习不跨线插队），否则推进本支的新内容。
         * @param reserve 排完这一块之后，当天至少要剩下的空档（给还没落点的支留位置）。
         */
        private fun placeBranchBlock(
            branch: String,
            shares: Map<String, Int>,
            used: MutableMap<String, Int>,
            blocks: MutableMap<String, Int>,
            contentDone: MutableSet<String>,
            firstBlock: Boolean,
            reserve: Int = 0
        ): Int {
            val left = (shares[branch] ?: 0) - (used[branch] ?: 0)
            if (left < BlockPolicy.MIN_ANY) return 0
            val placedBlocks = blocks[branch] ?: 0
            val maxBlocks = BlockPolicy.maxBlocksFor(branch)
            val review = if (firstBlock) dueReview(branch) else null
            val track = branches[branch]
            val unit = track?.peek()
            if (unit == null && review == null) contentDone += branch
            // 还能排几块、这一块多长：优先 45–90 分钟的连续长块。
            // 块数取"刚好把这一支的份额装完"的最少块数：块越多，块间间隔与碎片越多，
            // 末尾那一块就越排不进去（同样的分钟数，装进更少更整的块里才排得完）。
            val canMore = maxBlocks - placedBlocks
            val count = maxOf(1, minOf(canMore, ceil(left / BlockPolicy.MAX_BLOCK_MINUTES.toDouble()).toInt()))
            val desired = if (unit == null && review == null) {
                // 基础排完的支只排一个二轮块：二轮的内容身份唯一，一天不再重复。
                minOf(left, BlockPolicy.MAX_BLOCK_MINUTES)
            } else {
                ceil(left / count.toDouble()).toInt()
                    .coerceIn(BlockPolicy.MIN_MAIN, BlockPolicy.MAX_BLOCK_MINUTES)
                    .coerceAtMost(left)
            }
            val placed = when {
                review != null -> placeReview(review.first, review.second, minOf(desired, 30), anchorOf(branch), branch, null, null, reserve, ANCHOR_ENGLISH)
                unit != null -> {
                    val kind = kindFor(unit.node)
                    // 主线内容块的长度由这一支的份额决定（45–90 分钟），
                    // 不再按旧的 subjectId 目标长度截断（那会让 408 各支的份额排不满）。
                    val want = minOf(desired, BlockPolicy.MAX_BLOCK_MINUTES)
                    // 这一支今天的第一块允许短一点：一天里一支都没有，比一个短块更糟。
                    // 同一支的第二块起必须是 ≥45 分钟的整块，不堆二十分钟的碎片。
                    val minBlock = if (placedBlocks == 0) BlockPolicy.MIN_ANY else BlockPolicy.MIN_MAIN
                    val minutes = place(unit, kind, want, anchorOf(branch), branch, "基础", reserve, left, ANCHOR_ENGLISH, minBlock)
                    if (minutes > 0) track!!.drop()
                    minutes
                }
                else -> placeRoundTwo(branch, desired, anchorOf(branch), reserve, ANCHOR_ENGLISH)
            }
            if (placed <= 0) {
                val free = slots.sumOf { it.duration }
                val reason = if (free < BlockPolicy.MIN_ANY) "当天总容量不足（$free 分钟）" else "块长约束"
                unplaced += "$ds 待安排：${branchLabel(branch)} 的一个内容块（$reason：当天没有能放下 ≥${BlockPolicy.MIN_ANY} 分钟整块的空档，当天剩余空档 $free 分钟）"
                infeasible += "$ds $reason：${branchLabel(branch)} 的一块没有排进当天（当天剩余空档 $free 分钟）"
                return 0
            }
            used[branch] = (used[branch] ?: 0) + placed
            blocks[branch] = placedBlocks + 1
            if (placed < desired) {
                infeasible += "$ds 块长约束：${branchLabel(branch)} 的一块按真实空档缩短到 $placed 分钟（原计划 $desired 分钟）"
            }
            return placed
        }

        /** 分配里没拿到足够分钟的分支：内部记精确原因，不进前台说明。 */
        private fun recordMissing(missing: String, allocation: IntensiveSchedule.Allocation) {
            val given = allocation.minutes[missing] ?: 0
            if (missing == "english") {
                infeasible += "$ds 容量不足：英语没有分到足够分钟，当天的英语学习没有排满 ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟"
                unplaced += "$ds 待安排：英语词汇与阅读（容量不足：当天英语配额只有 $given 分钟）"
                return
            }
            infeasible += "$ds 容量不足：${branchLabel(missing)} 当天只分到 $given 分钟，不足一个完整内容块（至少 ${IntensiveSchedule.MIN_BLOCK} 分钟）"
            unplaced += "$ds 待安排：${branchLabel(missing)} 的下一个内容（容量不足：当天该分支只有 $given 分钟）"
        }

        /** 到期复习（含错题）：按学习线找，不跨线插队。 */
        private fun dueReview(branch: String): Pair<SyllabusNode, Int>? {
            val due = (s.reviews.filter { it.dueDate <= ds }.map { it.nodeId } +
                s.wrong.filter { !it.resolved && it.dueDate <= ds }.map { it.nodeId }).toSet()
            if (due.isEmpty()) return null
            val node = nodesOf(s, branch).firstOrNull { it.id in due } ?: return null
            val total = OwnedBooks.sectionCount(node.id)
            val section = s.progress(node.id).sectionIndex.coerceIn(0, maxOf(0, total - 1))
            return node to section
        }

        /** 二轮巩固的对象：优先有真实依据（错题 > 已完成 > 掌握 > 复习安排）的知识点。 */
        private fun roundTwoTarget(branch: String): Pair<SyllabusNode, Int>? {
            val list = nodesOf(s, branch)
            if (list.isEmpty()) return null
            val ranked = list.mapNotNull { node ->
                val wrong = s.wrong.count { it.nodeId == node.id && !it.resolved }
                val done = s.tasks.any { it.nodeId == node.id && it.finished() }
                val mastered = s.mastery.any { it.nodeId == node.id && it.state in 2..4 }
                val review = s.reviews.any { it.nodeId == node.id }
                val rank = when {
                    wrong > 0 -> 0
                    done -> 1
                    mastered -> 2
                    review -> 3
                    else -> return@mapNotNull null
                }
                Triple(rank, -wrong, node)
            }
            val node = ranked.minWithOrNull(compareBy({ it.first }, { it.second }, { it.third.order }))?.third ?: list.first()
            val total = OwnedBooks.sectionCount(node.id)
            val section = s.progress(node.id).sectionIndex.coerceIn(0, maxOf(0, total - 1))
            return node to section
        }

        /**
         * 同一个知识点当天的任务类型。
         *
         * 数据库对 (日期, 知识点, 类型) 建了唯一索引，同一节点同一天不能有两个同类型任务，
         * 所以这里按"理解 → 例题 → 练习"轮换：读懂 → 做题 → 巩固练习，
         * 三种类型互不重复，第三个块也不会因为类型撞车被直接丢掉。
         */
        private fun kindFor(node: SyllabusNode): String {
            val used = usedKinds[node.id] ?: emptySet<String>()
            return listOf("理解", "例题", "练习").firstOrNull { it !in used } ?: "练习"
        }

        private fun anchorOf(branch: String): Int = when (branch) {
            "english-vocabulary", "english-reading" -> ANCHOR_ENGLISH
            "math", "linear", "probability" -> ANCHOR_MATH
            else -> ANCHOR_CS
        }

        /**
         * 放一个内容块。返回真正排进去的分钟，0 表示放不下。
         *
         * @param shareLeft 排这一块之前，这一支还剩多少份额。用来避免留下排不出去的碎份额。
         */
        private fun place(
            unit: Unit,
            kind: String,
            want: Int,
            anchor: Int,
            branch: String,
            round: String,
            reserve: Int = 0,
            shareLeft: Int = 0,
            before: Int = Int.MAX_VALUE,
            minBlock: Int = BlockPolicy.MIN_ANY
        ): Int {
            if (want < BlockPolicy.MIN_ANY) return 0
            val node = unit.node
            val section = unit.section
            val chosen = chooseSlot(want, anchor, reserve, before) ?: return 0
            val start = chosen.first
            var minutes = chosen.second
            if (minutes < BlockPolicy.MIN_ANY) return 0
            // 按真实空档缩短后，如果这一支会剩下一截 <15 分钟的碎份额，
            // 那一截当天永远排不出去（份额不够一个整块，空档也用不上）。
            // 把这一块再缩一点，让剩下的份额刚好够再排一个 ≥15 分钟的整块。
            if (shareLeft > 0 && minutes < want) {
                val keep = shareLeft - BlockPolicy.MIN_ANY
                val remainder = shareLeft - minutes
                if (remainder in 1 until BlockPolicy.MIN_ANY && keep >= BlockPolicy.MIN_ANY && keep < minutes) {
                    minutes = keep
                }
            }
            // 主线内容块低于 [minBlock] 就不排：20 多分钟的碎片块既做不完，
            // 也不是"一个有意义的学习块"。这一天空着，并在内部记下真实原因。
            if (minutes < minBlock) return 0
            val id = "r${Planner.RULE_VERSION}:$ds:${node.id}:$kind"
            if (id in ids) return 0
            val material = StudyMaterials.assignment(node, minutes, section + 1, plannedProgress(node, section))
            val sectionLabel = OwnedBooks.sections(node.id)?.getOrNull(section) ?: node.title
            val unitId = if (round == "二轮") "${node.id}#$section#keep" else "${node.id}#$section"
            val text = materialText(material, node, round, branch, unitId, sectionLabel, depsOf(node), null, null)
            val title = if (round == "二轮") "二轮 · ${material.title}" else material.title
            val task = LearningTask(id, node.id, ds, title, minutes, kind, difficulty = if (round == "二轮") 2 else 1, customSource = text)
            val assignment = TaskAssignment(id, id, ds, start, start + minutes)
            tasks += task
            assignments += assignment
            ids += id
            usedKinds.getOrPut(node.id) { mutableSetOf() } += kind
            // 休息单独占时：块前后各留 BREAK_MINUTES，不能漏算小测后再把一天排超。
            slots = Planner.subtract(slots, MinuteSlot(start - Planner.BREAK_MINUTES, start + minutes + Planner.BREAK_MINUTES))
            return minutes
        }

        /** 复习或巩固：内容身份仍指向那一节，不冒充新学。 */
        private fun placeReview(
            node: SyllabusNode,
            section: Int,
            want: Int,
            anchor: Int,
            branch: String,
            read: String?,
            practice: String?,
            reserve: Int = 0,
            before: Int = Int.MAX_VALUE
        ): Int {
            if (want < BlockPolicy.MIN_ANY) return 0
            val chosen = chooseSlot(want, anchor, reserve, before) ?: return 0
            val start = chosen.first
            val minutes = chosen.second
            if (minutes < BlockPolicy.MIN_ANY) return 0
            val id = "r${Planner.RULE_VERSION}:$ds:${node.id}:复习"
            if (id in ids) return 0
            val material = StudyMaterials.assignment(node, minutes, section + 1, plannedProgress(node, section))
            val sectionLabel = OwnedBooks.sections(node.id)?.getOrNull(section) ?: node.title
            val defaultRead = "回看「$sectionLabel」已经学过的内容：先自己复述要点，再对照讲解确认条件。"
            val defaultPractice = "重做这一节最容易错的一道题，核对答案并记下一个卡点；没有记录错题就只复述要点，不编题号。"
            val text = materialText(
                material, node, "基础", branch, "${node.id}#$section", sectionLabel, depsOf(node),
                read ?: defaultRead, practice ?: defaultPractice
            )
            val task = LearningTask(id, node.id, ds, material.title, minutes, "复习", difficulty = 2, customSource = text)
            val assignment = TaskAssignment(id, id, ds, start, start + minutes)
            tasks += task
            assignments += assignment
            ids += id
            usedKinds.getOrPut(node.id) { mutableSetOf() } += "复习"
            slots = Planner.subtract(slots, MinuteSlot(start - Planner.BREAK_MINUTES, start + minutes + Planner.BREAK_MINUTES))
            return minutes
        }

        /** 二轮巩固：kind 是"二轮"，范围身份是 <节点>#<小节>#keep。 */
        private fun placeRoundTwo(branch: String, want: Int, anchor: Int, reserve: Int = 0, before: Int = Int.MAX_VALUE): Int {
            if (want < BlockPolicy.MIN_ANY) return 0
            val target = roundTwoTarget(branch) ?: return 0
            val node = target.first
            val section = target.second
            val chosen = chooseSlot(want, anchor, reserve, before) ?: return 0
            val start = chosen.first
            val minutes = chosen.second
            if (minutes < BlockPolicy.MIN_ANY) return 0
            val id = "r${Planner.RULE_VERSION}:$ds:${node.id}:二轮"
            if (id in ids) return 0
            val material = StudyMaterials.assignment(node, minutes, section + 1, plannedProgress(node, section))
            val sectionLabel = OwnedBooks.sections(node.id)?.getOrNull(section) ?: node.title
            val read = "回看「$sectionLabel」这一节的适用条件与易混点，确认公式和条件都记得。"
            val practice = "只重做这一节的一道代表例题并复述要点；没有真实错题就不编题号，也不升级三轮。"
            val text = materialText(
                material, node, "二轮", branch, "${node.id}#$section#keep", sectionLabel, depsOf(node), read, practice
            )
            val task = LearningTask(id, node.id, ds, "二轮 · ${material.title}", minutes, "二轮", difficulty = 2, customSource = text)
            val assignment = TaskAssignment(id, id, ds, start, start + minutes)
            tasks += task
            assignments += assignment
            ids += id
            usedKinds.getOrPut(node.id) { mutableSetOf() } += "二轮"
            slots = Planner.subtract(slots, MinuteSlot(start - Planner.BREAK_MINUTES, start + minutes + Planner.BREAK_MINUTES))
            return minutes
        }

        /**
         * 选时段：先找能放下整块的空档，尽量靠近这条线习惯的时段；
         * 放不下整块时退到最大的空档，块长按真实空档缩短，不虚增。
         *
         * 落点贴着空档的一端排（离习惯时段更近的那一端），不压在习惯时段的锚点上：
         * 压在锚点上会把空档切成前后两段，头尾各留一截装不下整块的碎片，
         * 当天最后一块长块就排不进去。贴边排则剩下的空档仍是一整段。
         */
        private fun chooseSlot(target: Int, anchor: Int, reserve: Int = 0, before: Int = Int.MAX_VALUE): Pair<Int, Int>? {
            if (slots.isEmpty()) return null
            val fitting = slots.filter { it.duration >= target }
            if (fitting.isNotEmpty()) {
                // 英语的晚间时段优先留给英语：主线块先在习惯时段里找落点，
                // 习惯时段里放不下整块时，才退到 [.., before) 之外的空档
                // （"无合适时段才换时段"，不是"永远不许进晚间"）。
                val beforeFitting = fitting.filter { it.end <= before }
                val pool = if (beforeFitting.isNotEmpty()) beforeFitting else fitting
                val slot = pickSlot(pool, target, anchor, reserve) ?: return null
                return edgeStart(slot, target, anchor) to target
            }
            // 放不下整块时：优先留在习惯时段内（哪怕要按真实空档缩短），
            // 习惯时段内没有可用空档时，才退到放得下整块的空档，再不行取最长的。
            val beforePool = slots.filter { it.end <= before && it.duration >= BlockPolicy.MIN_ANY }
            val roomy = slots.filter { it.duration >= BlockPolicy.MIN_MAIN }
            val slot = when {
                beforePool.isNotEmpty() -> beforePool.minByOrNull { abs(it.start - anchor) }
                roomy.isNotEmpty() -> roomy.minByOrNull { abs(it.start - anchor) }
                else -> slots.maxByOrNull { it.duration }
            } ?: return null
            val minutes = minOf(target, slot.duration)
            if (minutes < BlockPolicy.MIN_ANY) return null
            return edgeStart(slot, minutes, anchor) to minutes
        }
        /**
         * 在放得下整块的空档里挑一个：
         * 先保证"排完这一块还留得住后面各支的落点"，再挑靠近习惯时段的。
         * 留不住的时候照样挑最合适的——放不下要如实记原因，不能偷偷不排。
         */
        private fun pickSlot(candidates: List<MinuteSlot>, target: Int, anchor: Int, reserve: Int): MinuteSlot? {
            if (reserve <= 0) return candidates.minByOrNull { abs(it.start - anchor) }
            val free = slots.sumOf { it.duration }
            val keep = candidates.filter { free - it.duration - (target + 2 * Planner.BREAK_MINUTES) >= reserve }
            val pool = if (keep.isNotEmpty()) keep else candidates
            return pool.minByOrNull { abs(it.start - anchor) }
        }

        /** 贴空档的一端排块：取离习惯时段更近的那一端，剩下的空档保持连续。 */
        private fun edgeStart(slot: MinuteSlot, minutes: Int, anchor: Int): Int {
            val atStart = slot.start
            val atEnd = slot.end - minutes
            return if (abs(atStart - anchor) <= abs(atEnd - anchor)) atStart else atEnd
        }

        /** 计划里的小节位置要跟着当天排的这一节走，书签与题号不能串到别的小节。 */
        private fun plannedProgress(node: SyllabusNode, section: Int): BookProgress {
            val p = s.progress(node.id)
            val same = p.locatorSection == section
            return p.copy(
                sectionIndex = section,
                sectionFinished = false,
                locator = if (same) p.locator else "",
                nextExercise = if (same) p.nextExercise else ""
            )
        }

        /** 前置只写实际依据。未完成的前置标成预测依赖，不把"排过了"写成"学过了"。 */
        private fun depsOf(node: SyllabusNode): String {
            val prereq = node.prerequisites.split(',').map { it.trim() }.filter { it.isNotBlank() }
            if (prereq.isEmpty()) return "无"
            return prereq.joinToString(",") { pid ->
                val learned = s.mastery.any { it.nodeId == pid && it.state in 2..4 } ||
                    s.tasks.any { it.nodeId == pid && it.finished() }
                if (learned) pid else "$pid（预测依赖：尚未完成）"
            }
        }

        /** 材料：写明哪一本、哪一册、哪章哪节、做到哪里；小测与订正都算在块内。 */
        private fun materialText(
            material: MaterialAssignment,
            node: SyllabusNode,
            round: String,
            branch: String,
            unitId: String,
            sectionLabel: String,
            deps: String,
            read: String?,
            practice: String?
        ): String = buildString {
            appendLine("书籍：${material.book}")
            appendLine("小步序号：${material.step}")
            appendLine("章节：${material.chapter} → ${material.section}")
            appendLine("今天只读：${read ?: material.read}")
            appendLine("今天只做：${practice ?: material.practice}")
            appendLine("收尾：完成对应5题小测；时间到了可以停，不追加整章任务。")
            appendLine("轮次：$round")
            appendLine("单元：$unitId")
            appendLine("学习线：$branch")
            appendLine("小节：$sectionLabel")
            appendLine("范围：$sectionLabel")
            appendLine("依赖：$deps")
            appendLine("目标：${node.objective}")
        }
    }
}
