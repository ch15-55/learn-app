package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import java.time.LocalDateTime

/** Reassign existing work, never regenerate its content or its assessment identity. */
data class LiveScheduleResult(
    val tasks: List<LearningTask>,
    val assignments: List<TaskAssignment>,
    val unplaced: List<String>
)

object LiveSchedule {
    const val UNPLACED = "live-schedule-unplaced"

    fun reflow(s: StudySnapshot, now: LocalDateTime, runningTaskId: String? = null): LiveScheduleResult? {
        if (!s.profile.onboarded) return null
        val today = now.toLocalDate()
        val end = if (s.versions.any { it.id == FoundationHorizon.RECORD })
            LocalDate.parse(FoundationHorizon.ROUND_ONE_END) else today.plusDays(83)
        if (today > end) return null
        val minute = now.hour * 60 + now.minute
        val notBefore = minute + if (now.second > 0 || now.nano > 0) 1 else 0
        val pending = s.record<List<String>>(UNPLACED).orEmpty().toSet()
        val slotsByTask = s.assignments.associateBy { it.taskId }
        val candidates = s.tasks.filter { t ->
            !t.finished() && t.status != "已延期" && t.id != runningTaskId &&
                (t.id in pending || t.date >= today.toString() && t.date <= end.toString()) &&
                !(t.date > today.toString() && slotsByTask[t.id]?.manuallyMoved == true)
        }.sortedWith(compareBy<LearningTask>({ it.date }, { slotsByTask[it.id]?.startMinute ?: 1440 }, { it.id }))
        if (candidates.none { t ->
                t.id in pending || t.date == today.toString() &&
                    (slotsByTask[t.id]?.let { it.date != t.date || it.startMinute < minute } ?: true)
            }) return null

        val ids = candidates.map { it.id }.toSet()
        var memory = s.copy(tasks = s.tasks.filterNot { it.id in ids },
            assignments = s.assignments.filterNot { it.taskId in ids })
        // An active session can outlive its original slot. Reserve its remaining block now,
        // without changing the saved task, assignment, session or timer.
        val running = memory.tasks.find { it.id == runningTaskId && !it.finished() && it.status != "已延期" }
        if (running != null) {
            val learned = (s.sessions.filter { it.taskId == running.id }.sumOf { it.seconds } / 60).toInt()
            val remaining = maxOf(15, running.minutes - learned)
            memory = memory.copy(assignments = memory.assignments.filterNot { it.taskId == running.id } + TaskAssignment(
                "live-running:${running.id}", running.id, today.toString(), notBefore,
                (notBefore + remaining).coerceAtMost(1440)))
        }
        val program = StudyProgram.from(s)?.takeIf { it.enabled }
        // 预算按当天真实可排容量算：今天的分母只算"此刻之后"的部分，已经过去的分钟不计入 90% 的分母。
        // 旧的"起步 25 分钟、每天加 2 分钟、封顶 180 分钟"不再参与。
        fun budget(day: LocalDate): Int {
            val from = if (day == today) notBefore else 0
            val base = if (program == null) Planner.suggestedMinutes(s, day, from)
            else IntensiveSchedule.targetMinutes(s, day, from)
            val holiday = holidayAdjustedMinutes(base, s.inHoliday(day), s.academicCalendar()?.holidayMinutes ?: 0)
            // 2026-11-02（A18）：实时顺延也要按考试周减量。
            // 顺延搬的是**新学**任务；复习/错题类任务不占减量后的额度（见下面的按类型取预算）。
            return examAdjustedMinutes(holiday, s.examFactor(day))
        }

        /**
         * 2026-11-02（A18）：不减量的预算。
         * 复习/错题类任务用这一份：合同是"复习、错题和已保留任务不动"，
         * 只有新学让路 —— 减量不能把复习块挤到别的日子去。
         */
        fun fullBudget(day: LocalDate): Int {
            val from = if (day == today) notBefore else 0
            val base = if (program == null) Planner.suggestedMinutes(s, day, from)
            else IntensiveSchedule.targetMinutes(s, day, from)
            return holidayAdjustedMinutes(base, s.inHoliday(day), s.academicCalendar()?.holidayMinutes ?: 0)
        }

        // R217-02：自动生成任务跨天重排须核对目标日 dayKind 与该任务 track 的兼容性。
        // 英语两条基础线、数学预备段、未归类 cs 与用户手工固定的例外任务不挑日；
        // math/linear/probability 只能进数学日，co/net/ds/os 只能进 408 日。
        val dayKindOverrides = s.record<Map<String, String>>(IntensiveSchedule.DAY_KIND_RECORD).orEmpty()
        val anchorDate = IntensiveSchedule.anchor(s)
        val nodesById = s.nodes.associateBy { it.id }
        // 日类型判定只有一份实现：实时顺延与生成阶段共用 [IntensiveSchedule.dayKindWith]。
        fun dayKindOf(date: LocalDate): IntensiveSchedule.DayKind =
            IntensiveSchedule.dayKindWith(dayKindOverrides, anchorDate, date)
        fun compatibleTrackDay(t: LearningTask, day: LocalDate): Boolean {
            WeekendCourses.courses.firstOrNull { it.nodeId == t.nodeId }?.let { course ->
                return day.dayOfWeek == course.dayOfWeek
            }
            val n = nodesById[t.nodeId] ?: return true
            val track = IntensiveSchedule.trackOf(n)
            when {
                track == "english-vocabulary" || track == "english-reading" -> return true
                track == "preparation" || track == "unclassified-cs" -> return true
                slotsByTask[t.id]?.manuallyMoved == true -> return true
                // 手工放在这一天的任务，以及已经有作答或计时的任务，留在原日。
                // 日类型只约束自动生成的任务，不能把用户正在做的这一项挪走。
                s.identity(t).origin == "manual" -> return true
                s.attempts.any { it.taskId == t.id } || s.sessions.any { it.taskId == t.id } -> return true
            }
            val targetKind = dayKindOf(day)
            return when (track) {
                "math", "linear", "probability" -> targetKind == IntensiveSchedule.DayKind.MATH
                "co", "net", "ds", "os" -> targetKind == IntensiveSchedule.DayKind.CS
                else -> true
            }
        }
        fun isEnglishTrack(t: LearningTask): Boolean {
            val n = nodesById[t.nodeId] ?: return false
            val track = IntensiveSchedule.trackOf(n)
            return track == "english-vocabulary" || track == "english-reading"
        }

        /**
         * 2026-11-02（A18 续修）：这条任务在考试周里算哪一边。
         *
         * 分类只有这一份（[ExamLoadPolicy]），覆盖：复习/回顾/二轮/二轮巩固/巩固这些复习族，
         * 挂着未订正错题的任务，已有作答或计时的"已有任务"，用户手工建的任务，
         * 以及用户手动安排的保留时段。只有真正的新学进减量预算。
         */
        fun loadOf(t: LearningTask): ExamLoad = examLoadOf(
            kind = t.kind,
            hasLearningRecord = s.attempts.any { it.taskId == t.id } || s.sessions.any { it.taskId == t.id },
            hasOpenWrong = s.wrong.any { it.taskId == t.id && !it.resolved },
            manualOrigin = s.identity(t).origin == "manual",
            reservedSlot = slotsByTask[t.id]?.manuallyMoved == true
        )

        // 2026-10-21（R217-01/02）：一个任务放不下，只挡住**真正依赖它的下游**，
        // 不再让"排不下"本身变成全局停止。依赖按知识点前置关系判断，不按处理顺序猜。
        val prereqOf = s.nodes.associate { it.id to it.prerequisites.split(',').map { p -> p.trim() }.filter { p -> p.isNotBlank() } }
        fun dependsOnBlocked(nodeId: String, blocked: Set<String>, seen: Set<String> = emptySet()): Boolean {
            if (nodeId in blocked) return true
            if (nodeId in seen) return false
            return prereqOf[nodeId].orEmpty().any { dependsOnBlocked(it, blocked, seen + nodeId) }
        }

        val placed = mutableListOf<Pair<LearningTask, TaskAssignment>>()
        // 2026-10-22：基础续块（同一小节的后续步）必须排在它前一块之后。
        // 记下每个知识点首块的结束分钟，续块只能排在它后面，不绕过前置。
        val foundationEnd = mutableMapOf<String, Pair<String, Int>>()
        // R217-01：英语优先只用于**争取当前空档的优先权**，不再配合一个只前进的全局游标。
        // 每一项独立任务都从它自己的时间下界（今天或它原本的日期）开始找最早的合法时段：
        // 未来的英语不会把今天的数学顶走，已经移到未来的大块也不会挡住今天能塞下的独立小块。
        val ordered = candidates.sortedWith(compareBy<LearningTask>(
            { if (isEnglishTrack(it)) 0 else 1 },
            { it.date },
            { slotsByTask[it.id]?.startMinute ?: 1440 },
            { it.id }
        ))
        val blockedNodes = mutableSetOf<String>()
        for (t in ordered) {
            // 真正依赖未排进前置的下游不跳过，保持真实学习顺序。
            if (dependsOnBlocked(t.nodeId, blockedNodes)) continue
            var day = maxOf(today, LocalDate.parse(t.date))
            var found = false
            while (day <= end) {
                val date = day.toString()
                // R217-02：日类型与 track 不兼容时，在**计算和接受目标日 slot 之前**就跳到下一天。
                // 有空档的 408 日不会再接收数学自动任务；用户手工固定的例外仍可保留指定日。
                if (!compatibleTrackDay(t, day)) {
                    day = day.plusDays(1)
                    continue
                }
                // 今天已经过去的任务不占用"此刻之后"的额度，避免把早上的时间和现在的额度算两遍。
                val endedBefore = if (day == today)
                    memory.assignments.filter { it.date == date && it.endMinute <= notBefore }.map { it.taskId }.toSet()
                else emptySet()
                // 2026-11-02（A18 续修）：当天已排的分钟按**任务性质**分开记账。
                // 复习/错题/已有记录/保留时段用不减量的预算，新学用减量后的预算，两边各花各的：
                // 复习块不再消费新学被减掉的那份额度，新学也不会反过来挤掉复习。
                val settled = memory.tasks.filter { it.date == date && it.status != "已延期" && it.id !in endedBefore }
                val usedNew = settled.filter { loadOf(it) == ExamLoad.REDUCIBLE }.sumOf { it.minutes }
                val usedProtected = settled.filter { loadOf(it) == ExamLoad.PROTECTED }.sumOf { it.minutes }
                val collision = memory.tasks.any { it.date == date && it.nodeId == t.nodeId && it.kind == t.kind }
                // 已过去的时间不能重新使用：今天的下界始终是"此刻之后"，不是上一次放置的游标。
                var floor = if (day == today) notBefore else 0
                // 基础续块只能排在这一知识点首块之后（同一天才需要压住顺序）。
                if (t.kind == FoundationHorizon.FOUNDATION_CONTINUE_KIND) {
                    foundationEnd[t.nodeId]?.let { (dayOf, end) -> if (dayOf == date) floor = maxOf(floor, end) }
                }
                val daySlots = memory.assignments.filter { it.date == date }
                val assignedIds = daySlots.map { it.taskId }.toSet()
                val dayMemory = memory.copy(tasks = memory.tasks.filter { it.id in assignedIds }, assignments = daySlots)
                // 2026-11-02（A18）：复习/错题类任务用不减量的预算 ——
                // 考试周只减新学，复习块不能因为减量被挤到别的日子。
                // 续修：判据改成统一的任务分类（[loadOf]），不再只认 kind == "复习"，
                // 二轮、二轮巩固、错题、已有记录与用户手动安排的保留时段同样不减量。
                val load = loadOf(t)
                val dayBudget = if (load == ExamLoad.PROTECTED) fullBudget(day) else budget(day)
                val used = if (load == ExamLoad.PROTECTED) usedProtected else usedNew
                val slot = if (collision || t.minutes > dayBudget - used) null else
                    Planner.freeSlots(dayMemory, day).map { MinuteSlot(maxOf(it.start, floor), it.end) }
                        .firstOrNull { it.duration >= t.minutes }
                if (slot != null) {
                    val task = t.copy(date = date)
                    val assignment = slotsByTask[t.id]?.copy(date = date, startMinute = slot.start, endMinute = slot.start + t.minutes)
                        ?: TaskAssignment(t.id, t.id, date, slot.start, slot.start + t.minutes)
                    placed += task to assignment
                    memory = memory.copy(tasks = memory.tasks + task, assignments = memory.assignments + assignment)
                    if (t.kind == FoundationHorizon.FOUNDATION_KIND) {
                        foundationEnd[t.nodeId] = date to maxOf(foundationEnd[t.nodeId]?.second ?: 0, assignment.endMinute)
                    }
                    found = true
                    break
                }
                day = day.plusDays(1)
            }
            // 排不下就记下它的节点，只挡住依赖这条前置的下游；相互独立的任务继续排。
            if (!found) blockedNodes += t.nodeId
        }
        val chronological = placed.sortedWith(
            compareBy<Pair<LearningTask, TaskAssignment>>({ it.second.date }, { it.second.startMinute }, { it.first.id })
        ).toMutableList()
        // Unplaced records remain intact in Room. Avoid colliding with their original unique
        // (date,node,kind) keys if an earlier task was moved onto one of those dates.
        // 允许跳过失败任务后，"已放置"不再等于"有序列表的前缀"，未放入必须按 id 实算。
        while (chronological.isNotEmpty()) {
            val kept = chronological.map { it.first.id }.toSet()
            val unplacedKeys = ordered.filter { it.id !in kept }.map { Triple(it.date, it.nodeId, it.kind) }.toSet()
            val conflict = chronological.indexOfFirst { (t, _) -> Triple(t.date, t.nodeId, t.kind) in unplacedKeys }
            if (conflict < 0) break
            chronological.subList(conflict, chronological.size).clear()
        }
        val keptIds = chronological.map { it.first.id }.toSet()
        return LiveScheduleResult(chronological.map { it.first }, chronological.map { it.second },
            ordered.filter { it.id !in keptIds }.map { it.id })
    }
}
