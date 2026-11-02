package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.*

data class MinuteSlot(val start: Int, val end: Int) { val duration get() = end - start }
data class GeneratedPlan(
    val tasks: List<LearningTask>,
    val assignments: List<TaskAssignment>,
    /** 可以在界面提示的说明（例如自定义节点还没归类）。 */
    val notes: List<String> = emptyList(),
    /**
     * 放不下的内容：只在内部保留，写进内部记录，不进界面（PLAN06）。
     * 与 notes 分开，避免“放不下的清单”被当成普通说明展示到今日页。
     */
    val unplaced: List<String> = emptyList(),
    /**
     * 本轮确定的学习日类型（日期 → "math" / "cs"）。由 Repository 持久化到
     * [IntensiveSchedule.DAY_KIND_RECORD]，保证重开 App、19 点重排、重新生成时
     * 同一天不会突然变成另一类学习日。
     */
    val dayKinds: Map<String, String> = emptyMap(),
    /**
     * 不可行原因（内部审计用）。容量真的放不下完整分支组合时写这里：
     * 精确说明是容量不足、前置未达还是块长约束，前台不展示缺口清单。
     */
    val infeasible: List<String> = emptyList()
)
data class ReviewResult(val mastery: MasteryRecord, val review: ReviewSchedule)

object Planner {
    /** 2026-10-21：日结构改为高强度双主线（英语每天 ≥30 分钟 + 数学日/408 日交替），旧的渐进排程退出。 */
    const val RULE_VERSION = 7
    const val BREAK_MINUTES = 5
    const val COURSE_BUFFER = 15
    val masteryLabels = listOf("未学习", "初步理解", "基础掌握", "可以独立解题", "熟练应用", "需要重新巩固")
    /** 自报的应用题型：用户在完成表单里自己选的类型，不等于系统核验。 */
    val applicationModes = setOf("计算题", "算法题", "综合题")
    /** 客观应用证据：小测中含应用变式，或按原题重做。 */
    val objectiveApplicationModes = setOf("应用小测", "应用重做")

    /** 应用层证据：历史/本次的应试题得分（自报类型也计入证据，但展示时会标注）。 */
    fun hasApplicationEvidence(m: MasteryRecord?): Boolean =
        m != null && (m.calculation > 0 || m.algorithm > 0 || m.comprehensive > 0)

    /** 客观应用测验次数（含应用小测与按原题重做）。 */
    fun objectiveReviewCount(s: StudySnapshot, nodeId: String): Int {
        // 2026-11-02（A06 复核）：完成副本用兼容识别（含升级前的裸 UUID 副本），
        // 否则旧副本会虚高客观复测数与掌握等级。
        val copies = s.attempts.completionCopyIds()
        return s.attempts.filter { it.nodeId == nodeId && it.mode in objectiveApplicationModes && it.id !in copies && it.independence == 0 && applicationAccuracyOf(it) >= 80 }
            .map { it.date }.distinct().size
    }

    /**
     * 2026-11-02（A02）：一次作答能提供的**应用证据**正确率。
     * 混合卷必须按应用题子集算：四道基础题全对、唯一应用题错，整卷 80% 也不构成应用证据。
     * 旧记录没有可解析的卷快照时回退到整卷正确率，保持既有数据语义不变。
     */
    fun applicationAccuracyOf(attempt: PracticeAttempt): Int {
        if (attempt.mode !in objectiveApplicationModes) return attempt.accuracy
        val applied = parseQuizResult(attempt.comment)?.appliedAccuracy() ?: return attempt.accuracy
        return applied
    }

    /**
     * 展示用状态：只对 3/4 的能力声明做证据降级；
     * state 5“需要重新巩固”保留，不能在最该补基础时显示成“基础掌握”。
     */
    fun displayState(m: MasteryRecord?): Int {
        val state = m?.state ?: 0
        return if (state in 3..4 && !hasApplicationEvidence(m)) 2 else state
    }

    /** 30 天没有应用层复测的"会用/熟练"，展示为待验证。 */
    fun needsVerification(s: StudySnapshot, m: MasteryRecord?, today: LocalDate = LocalDate.now()): Boolean {
        if (m == null || m.state !in 3..4 || !hasApplicationEvidence(m)) return false
        val last = s.attempts.filter { it.nodeId == m.nodeId && (it.mode in applicationModes || it.mode in objectiveApplicationModes) }
            .maxOfOrNull { it.date } ?: m.lastDate.takeIf { it.isNotBlank() } ?: return true
        return ChronoUnit.DAYS.between(LocalDate.parse(last), today) > 30
    }

    fun stateLabel(s: StudySnapshot, m: MasteryRecord?, today: LocalDate = LocalDate.now()): String {
        val state = displayState(m)
        val text = masteryLabels[state]
        return when {
            needsVerification(s, m, today) -> "$text（30 天未复测，待验证）"
            // 有应用能力声明、但只有自报类型时，明确标出来。
            state in 3..4 && objectiveReviewCount(s, m!!.nodeId) == 0 -> "$text（自评，无客观应用记录）"
            else -> text
        }
    }

    fun subtract(slots: List<MinuteSlot>, blocked: MinuteSlot): List<MinuteSlot> = slots.flatMap { s ->
        if (blocked.end <= s.start || blocked.start >= s.end) listOf(s)
        else listOf(MinuteSlot(s.start, min(s.end, blocked.start)), MinuteSlot(max(s.start, blocked.end), s.end)).filter { it.duration > 0 }
    }

    fun courseApplies(course: CourseSchedule, day: LocalDate, semesterStart: LocalDate): Boolean {
        if (course.exactDate.isNotEmpty()) return course.exactDate == day.toString()
        val week = Math.floorDiv(ChronoUnit.DAYS.between(semesterStart, day), 7).toInt() + 1
        return course.dayOfWeek == day.dayOfWeek.value && week in course.firstWeek..course.lastWeek &&
            (course.parity == 0 || week % 2 == course.parity % 2)
    }

    /**
     * 当天的空档。
     *
     * `ignoreAssignments=true` 时不扣掉已经排进去的任务，用于算"当天总可排容量"；
     * 默认仍然扣掉已排任务（放置新块时用）。
     *
     * 2026-10-21（第零节）：默认生成、基础全程计划、实时顺延、手工重排、AI 计划与可完成性校验
     * 都经过这一个函数，所以「忽略课程占用」的口径只需在这里读一次。个人挡期
     * （[ExamFocusMode.isPersonalBlock]）不是上课，两种模式都继续扣；课表数据本身不动。
     */
    fun freeSlots(s: StudySnapshot, date: LocalDate, ignoreAssignments: Boolean = false): List<MinuteSlot> {
        val avail = s.availability.filter { it.dayOfWeek == date.dayOfWeek.value }
        if (avail.any { it.rest }) return emptyList()
        var free = avail.sortedBy { it.startMinute }.fold(emptyList<MinuteSlot>()) { acc, a ->
            // Merge touching/overlapping availability windows to prevent double booking.
            val last = acc.lastOrNull()
            if (last != null && last.end >= a.startMinute) acc.dropLast(1) + MinuteSlot(last.start, max(last.end, a.endMinute))
            else acc + MinuteSlot(a.startMinute, a.endMinute)
        }
        s.courses.filter { s.courseActiveOn(it, date) }.filter { ExamFocusMode.occupies(s, it) }.forEach {
            free = subtract(free, MinuteSlot((it.startMinute-COURSE_BUFFER).coerceAtLeast(0), (it.endMinute+COURSE_BUFFER).coerceAtMost(1440)))
        }
        if (!ignoreAssignments) {
            s.assignments.filter { it.date == date.toString() && s.tasks.any { t -> t.id == it.taskId && t.status != "已延期" } }.forEach {
                free = subtract(free, MinuteSlot(it.startMinute-BREAK_MINUTES, it.endMinute+BREAK_MINUTES))
            }
        }
        return free
    }

    /**
     * 当天目标专注分钟。
     *
     * 旧的"起步 25 分钟、每天加 2 分钟、封顶 180 分钟"以及 profile 的日预算阶梯都已经退出：
     * 现在按真实可排容量的 90% 给目标，容量由课表、挡期和正常作息决定。
     */
    fun suggestedMinutes(s: StudySnapshot, date: LocalDate, notBeforeMinute: Int = 0): Int =
        IntensiveSchedule.targetMinutes(s, date, notBeforeMinute)

    fun prerequisitesMet(node: SyllabusNode, records: List<MasteryRecord>): Boolean =
        node.prerequisites.split(',').filter { it.isNotBlank() }.all { id -> records.any { it.nodeId == id && it.state in 2..4 } }

    fun validateGraph(nodes: List<SyllabusNode>) {
        val byId=nodes.associateBy{it.id}
        require(byId.size==nodes.size) { "知识点ID重复" }
        val visiting=mutableSetOf<String>();val done=mutableSetOf<String>()
        fun visit(id: String) {
            if(id in done)return
            require(visiting.add(id)) { "前置知识形成循环" }
            val n=byId[id] ?: error("前置知识不存在：$id")
            n.prerequisites.split(',').filter{it.isNotBlank()}.forEach{visit(it)}
            visiting.remove(id);done.add(id)
        }
        nodes.forEach{visit(it.id)}
    }

    fun generate(s: StudySnapshot, from: LocalDate, days: Int = 7, notBeforeMinute: Int = 0, asOfDate: LocalDate = from): GeneratedPlan {
        val program=StudyProgram.from(s)?.takeIf{it.enabled}
        return if(program!=null)GentlePlanner.generate(s,program,from,days,notBeforeMinute,asOfDate) else DailyPlanner.generate(s,from,days,notBeforeMinute,asOfDate)
    }

    fun review(old: MasteryRecord?, nodeId: String, date: LocalDate, accuracy: Int, independence: Int, intervals: List<Int>, mode: String,
               attempts: List<PracticeAttempt> = emptyList(),
               /** 2026-11-02（A02）：本次作答的应用题子集正确率；混合卷不能用整卷总分代替。 */
               applicationAccuracy: Int = accuracy): ReviewResult {
        require(accuracy in 0..100 && independence in 0..3)
        require(applicationAccuracy in 0..100)
        require(intervals.isNotEmpty() && intervals.all { it in 1..365 })
        val objective = mode in objectiveApplicationModes
        val selfApplied = mode in applicationModes
        val application = objective || selfApplied
        val independent = independence == 0
        val success = accuracy >= 80 && independent
        val appSuccess = application && independent && applicationAccuracy >= 60
        val appMastered = application && independent && applicationAccuracy >= 80
        val repetitions = if (success) {
            if(old?.lastDate==date.toString()) maxOf(1,old.successfulReviews) else (old?.successfulReviews ?: 0)+1
        } else 0
        // 应用证据从实际作答记录统计：只有独立、≥80 的不同日期才计数，不挪用基础达标次数。
        // 2026-11-02（A06 复核）：完成副本按兼容识别排除（含升级前的裸 UUID 副本）。
        val completionCopies = attempts.completionCopyIds()
        val distinctApplicationDates=(attempts.filter{ it.nodeId==nodeId && (it.mode in applicationModes || it.mode in objectiveApplicationModes) && it.id !in completionCopies && it.independence==0 && applicationAccuracyOf(it)>=80 }.map{it.date}
            +(if(appMastered) listOf(date.toString()) else emptyList())).distinct()
        val applicationReviews=distinctApplicationDates.size
        val objectiveReviews=(attempts.filter{ it.nodeId==nodeId && it.mode in objectiveApplicationModes && it.id !in completionCopies && it.independence==0 && applicationAccuracyOf(it)>=80 }.map{it.date}
            +(if(objective && appMastered) listOf(date.toString()) else emptyList())).distinct().size
        val keepOldApplication = !application && old != null && old.state in 3..4 && hasApplicationEvidence(old)
        val state = when {
            independence > 0 || accuracy < 60 -> 5
            appSuccess && accuracy >= 80 && applicationReviews >= 2 -> 4
            appSuccess -> 3
            keepOldApplication -> old!!.state
            // 2026-11-02（A01）：基础掌握与任务页"基础题独立正确率至少80%"统一口径；
            // 80% 以下不记基础掌握，按界面承诺进入巩固（state 5）。
            else -> if (accuracy >= 80) 2 else 5
        }
        val stage = if (success) (repetitions - 1).coerceIn(0,intervals.lastIndex) else 0
        val evidence = when {
            objective -> "客观应用题（$mode）"
            selfApplied -> "自报应用题型（$mode，需客观测验复核）"
            mode == "知识点小测" -> "客观小测"
            else -> "自评"
        }
        val m = MasteryRecord(nodeId, state, accuracy, independence, date.toString(), repetitions,
            "正确率 $accuracy%；${listOf("独立完成", "借助提示", "看答案完成", "尚未学会")[independence]}；连续达标 $repetitions 次；证据：$evidence；应用达标 $applicationReviews 次（客观 $objectiveReviews 次）",
            if (mode == "计算题") accuracy else old?.calculation ?: 0,
            if (mode == "算法题") accuracy else old?.algorithm ?: 0,
            if (mode == "综合题") accuracy else old?.comprehensive ?: 0)
        return ReviewResult(m, ReviewSchedule(nodeId, date.plusDays(intervals[stage].toLong()).toString(), stage))
    }

    fun phase(s: StudySnapshot, date: LocalDate): String {
        val relevant = s.nodes.filter { it.subjectId in listOf("math", "cs", "english", "politics") }
        val done = s.mastery.count { it.state in 2..4 && relevant.any{n->n.id==it.nodeId} }
        val ratio = if (relevant.isEmpty()) 0.0 else done.toDouble() / relevant.size
        val remaining = ChronoUnit.DAYS.between(date, LocalDate.parse(s.goal.examDate))
        return when {
            remaining < 0 -> "复试准备"
            ratio < .15 -> "基础重建"
            ratio < .75 -> "基础一轮"
            remaining < 45 && ratio >= .9 -> "模考冲刺"
            remaining < 130 && ratio >= .8 -> "真题训练"
            else -> "强化"
        }
    }
}
