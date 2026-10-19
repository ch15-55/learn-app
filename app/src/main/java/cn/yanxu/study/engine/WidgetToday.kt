package cn.yanxu.study.engine

import cn.yanxu.study.data.*

/** C29：桌面卡片只根据当前计划选一项，不另建任务，也不展示未排内容。 */
data class WidgetToday(
    val taskId: String?,
    val title: String,
    val detail: String,
    val action: String,
    val running: Boolean
)

fun StudySnapshot.widgetToday(today: String, timerTaskId: String?, privacy: Boolean): WidgetToday {
    val timerTask = timerTaskId?.let { id -> tasks.find { it.id == id && !it.finished() } }
    val task = timerTask ?: tasks.filter {
        it.date == today && !it.finished() && it.status != "已延期" && shownInCurrentPlan(it)
    }.minByOrNull { t -> assignments.find { it.taskId == t.id }?.startMinute ?: 1440 }
    if (task == null) return WidgetToday(
        null, "今天没有排上的任务", "打开研序看下一步；不放未排进计划的内容。", "打开研序 →", false
    )
    val node = nodes.find { it.id == task.nodeId }
    val subject = subjects.find { it.id == node?.subjectId }?.name.orEmpty()
    val material = node?.resource.orEmpty().substringBefore('：')
    val running = timerTaskId == task.id
    return WidgetToday(
        taskId = task.id,
        title = if (privacy) "学习安排" else task.title,
        detail = if (privacy) "已遮挡标题与材料；打开后继续。"
        else listOf(subject, material, "${task.minutes} 分钟", if (running) "计时中" else task.status)
            .filter { it.isNotBlank() }.joinToString(" · "),
        action = if (running) "回到专注 →" else "进入专注 →",
        running = running
    )
}
