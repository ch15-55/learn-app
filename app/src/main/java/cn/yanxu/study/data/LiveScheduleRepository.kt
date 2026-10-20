package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.LiveSchedule
import java.time.LocalDateTime

/** Move only dates/slots; keep task IDs, quiz bindings, drafts, evidence and results intact. */
suspend fun Repository.refreshLiveSchedule(now: LocalDateTime = LocalDateTime.now()): Boolean = db.withTransaction {
    val before = snapshot()
    val running = context.getSharedPreferences("study-timer", 0).getString("task", null)
    val result = LiveSchedule.reflow(before, now, running) ?: return@withTransaction false
    val oldTasks = before.tasks.associateBy { it.id }
    val oldSlots = before.assignments.associateBy { it.taskId }
    val moved = result.tasks.filter { it != oldTasks[it.id] }
    val slots = result.assignments.filter { it != oldSlots[it.taskId] }
    val removed = result.unplaced.filter { it in oldSlots }
    val pendingChanged = before.record<List<String>>(LiveSchedule.UNPLACED).orEmpty() != result.unplaced
    if (moved.isEmpty() && slots.isEmpty() && removed.isEmpty() && !pendingChanged) return@withTransaction false

    removeCommitments((moved.mapNotNull { oldTasks[it.id] } + result.unplaced.mapNotNull { oldTasks[it] }).distinctBy { it.id })
    // All dates move forward; update the later rows first to respect Room's unique day/node/kind key.
    dao.putTasks(moved.sortedByDescending { it.date })
    removed.forEach { dao.deleteAssignment(it) }
    dao.putAssignments(slots)
    if (pendingChanged) putRecord(LiveSchedule.UNPLACED, result.unplaced)
    val day = now.toLocalDate().toString()
    val carried = moved.filter { oldTasks[it.id]?.date == day && it.date > day }.map { it.id } +
        result.unplaced.filter { oldTasks[it]?.date == day }
    if (carried.isNotEmpty()) {
        val prior = before.record<List<String>>("live-schedule-moved:$day").orEmpty()
        putRecord("live-schedule-moved:$day", (prior + carried).distinct())
    }
    confirmDay(now.toLocalDate())
    true
}
