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
            return holidayAdjustedMinutes(base, s.inHoliday(day), s.academicCalendar()?.holidayMinutes ?: 0)
        }

        val placed = mutableListOf<Pair<LearningTask, TaskAssignment>>()
        var cursorDay = today
        var cursorMinute = notBefore
        for (t in candidates) {
            var day = maxOf(today, cursorDay, LocalDate.parse(t.date))
            var found = false
            while (day <= end) {
                val date = day.toString()
                // 今天已经过去的任务不占用"此刻之后"的额度，避免把早上的时间和现在的额度算两遍。
                val endedBefore = if (day == today)
                    memory.assignments.filter { it.date == date && it.endMinute <= notBefore }.map { it.taskId }.toSet()
                else emptySet()
                val used = memory.tasks.filter { it.date == date && it.status != "已延期" && it.id !in endedBefore }
                    .sumOf { it.minutes }
                val collision = memory.tasks.any { it.date == date && it.nodeId == t.nodeId && it.kind == t.kind }
                val floor = if (day == cursorDay) cursorMinute else 0
                val daySlots = memory.assignments.filter { it.date == date }
                val assignedIds = daySlots.map { it.taskId }.toSet()
                val dayMemory = memory.copy(tasks = memory.tasks.filter { it.id in assignedIds }, assignments = daySlots)
                val slot = if (collision || t.minutes > budget(day) - used) null else
                    Planner.freeSlots(dayMemory, day).map { MinuteSlot(maxOf(it.start, floor), it.end) }
                        .firstOrNull { it.duration >= t.minutes }
                if (slot != null) {
                    val task = t.copy(date = date)
                    val assignment = slotsByTask[t.id]?.copy(date = date, startMinute = slot.start, endMinute = slot.start + t.minutes)
                        ?: TaskAssignment(t.id, t.id, date, slot.start, slot.start + t.minutes)
                    placed += task to assignment
                    memory = memory.copy(tasks = memory.tasks + task, assignments = memory.assignments + assignment)
                    cursorDay = day
                    cursorMinute = assignment.endMinute + Planner.BREAK_MINUTES
                    found = true
                    break
                }
                day = day.plusDays(1)
            }
            // Keep the existing learning order: later prerequisites cannot jump an unplaced step.
            if (!found) break
        }
        // Unplaced records remain intact in Room. Avoid colliding with their original unique
        // (date,node,kind) keys if an earlier task was moved onto one of those dates.
        while (placed.isNotEmpty()) {
            val unplacedKeys = candidates.drop(placed.size).map { Triple(it.date, it.nodeId, it.kind) }.toSet()
            val conflict = placed.indexOfFirst { (t, _) -> Triple(t.date, t.nodeId, t.kind) in unplacedKeys }
            if (conflict < 0) break
            placed.subList(conflict, placed.size).clear()
        }
        return LiveScheduleResult(placed.map { it.first }, placed.map { it.second }, candidates.drop(placed.size).map { it.id })
    }
}
