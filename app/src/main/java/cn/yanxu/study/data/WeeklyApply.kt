package cn.yanxu.study.data

import androidx.room.withTransaction
import java.time.LocalDate

data class WeeklyMinutesUndo(val previousMinutes: Int, val at: Long = System.currentTimeMillis())

/** C12：应用每周建议只改每日预算，并保留可撤回记录；不改已完成历史。 */
suspend fun Repository.applyWeeklyMinutes(minutes: Int): String = db.withTransaction {
    require(minutes in 25..240) { "每日预算请在 25–240 分钟之间" }
    val s = snapshot()
    if (s.profile.dailyMinutes == minutes) return@withTransaction "当前已经是 $minutes 分钟，没有改动。"
    putRecord("weekly-minutes-undo", WeeklyMinutesUndo(s.profile.dailyMinutes))
    dao.put(s.profile.copy(dailyMinutes = minutes))
    plan(LocalDate.now(), recalculate = true)
    appendOperation("weekly-minutes", "dailyMinutes", "${s.profile.dailyMinutes} → $minutes")
    "每日预算已从 ${s.profile.dailyMinutes} 分钟调整为 $minutes 分钟；只影响后续新安排，已完成记录未改。"
}

suspend fun Repository.undoWeeklyMinutes(): String = db.withTransaction {
    val s = snapshot()
    val undo = s.record<WeeklyMinutesUndo>("weekly-minutes-undo") ?: error("没有可撤回的每周调整")
    dao.put(s.profile.copy(dailyMinutes = undo.previousMinutes))
    dao.deleteVersion("weekly-minutes-undo")
    plan(LocalDate.now(), recalculate = true)
    appendOperation("weekly-minutes-undo", "dailyMinutes", "${s.profile.dailyMinutes} → ${undo.previousMinutes}")
    "已撤回每周调整，每日预算恢复为 ${undo.previousMinutes} 分钟；已完成学习记录保留。"
}
