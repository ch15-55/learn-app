package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.validateBlockedPeriod
import java.time.LocalDate
import java.util.UUID

/** C56：把临时挡期写成一天内的一次性占用，沿用现有课程避让和重排规则。 */
suspend fun Repository.applyBlockedTime(date: String, startMinute: Int, endMinute: Int, note: String): String = db.withTransaction {
    validateBlockedPeriod(date, startMinute, endMinute)?.let { error(it) }
    val day = LocalDate.parse(date)
    val id = "block:${UUID.randomUUID().toString().take(8)}"
    dao.putCourses(listOf(CourseSchedule(
        id = id, name = "临时有事", dayOfWeek = day.dayOfWeek.value,
        startMinute = startMinute, endMinute = endMinute, firstWeek = 1, lastWeek = 60,
        parity = 0, exactDate = date,
        category = "临时挡期" + if (note.isBlank()) "" else " · ${note.trim().take(40)}"
    )))
    plan(LocalDate.now(), recalculate = true)
    appendOperation("blocked-time", id, "${day} ${startMinute}–${endMinute} ${note.take(40)}")
    "已挡出 $date 的这段时间；受影响的未来任务按现有预算、课程和休息规则重排。有事不算失败，之后可从课表删除这条挡期。"
}

suspend fun Repository.removeBlockedTime(id: String): String = db.withTransaction {
    dao.deleteCourse(id)
    plan(LocalDate.now(), recalculate = true)
    appendOperation("blocked-time-remove", id, "移除临时挡期并重排未来")
    "已移除挡期，未来安排重新排回可用时段；之后产生的学习记录保留。"
}
