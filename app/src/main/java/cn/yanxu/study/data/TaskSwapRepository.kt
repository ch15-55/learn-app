package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.SwapUndo
import cn.yanxu.study.engine.checkSwap
import java.time.LocalDate

/** C15：交换两项未开始任务的日期/时段，保留 taskId、笔记、照片、作答和身份。 */
suspend fun Repository.swapTasks(a: LearningTask, b: LearningTask): String = db.withTransaction {
    val s = snapshot()
    val check = s.checkSwap(a, b, LocalDate.now())
    require(check.ok) { check.reason }
    val plan = check.plan ?: error("交换计划没有生成")
    val currentA = s.tasks.first { it.id == a.id }
    val currentB = s.tasks.first { it.id == b.id }
    val assignA = s.assignments.first { it.taskId == a.id }
    val assignB = s.assignments.first { it.taskId == b.id }
    dao.putTasks(listOf(currentA.copy(date = plan.aDate), currentB.copy(date = plan.bDate)))
    dao.putAssignments(listOf(
        assignA.copy(date = plan.aDate, startMinute = plan.aStart, endMinute = plan.aEnd),
        assignB.copy(date = plan.bDate, startMinute = plan.bStart, endMinute = plan.bEnd)
    ))
    putRecord("swap-last", SwapUndo(
        aId = a.id, bId = b.id,
        aDate = currentA.date, aStart = assignA.startMinute, aEnd = assignA.endMinute,
        bDate = currentB.date, bStart = assignB.startMinute, bEnd = assignB.endMinute
    ))
    appendOperation("swap", "${a.id}|${b.id}", plan.explanation)
    plan.explanation
}

suspend fun Repository.undoSwap(): String = db.withTransaction {
    val s = snapshot()
    val undo = s.record<SwapUndo>("swap-last") ?: error("没有可撤回的换科记录")
    val a = s.tasks.find { it.id == undo.aId } ?: error("原任务已不在记录里，不能撤回")
    val b = s.tasks.find { it.id == undo.bId } ?: error("原任务已不在记录里，不能撤回")
    require(a.status == "未开始" && b.status == "未开始") { "交换后已经开始学习，保留真实记录，不能整段撤回" }
    val assignA = s.assignments.find { it.taskId == a.id }
    val assignB = s.assignments.find { it.taskId == b.id }
    dao.putTasks(listOf(a.copy(date = undo.aDate), b.copy(date = undo.bDate)))
    if (assignA != null && assignB != null) {
        dao.putAssignments(listOf(
            assignA.copy(date = undo.aDate, startMinute = undo.aStart, endMinute = undo.aEnd),
            assignB.copy(date = undo.bDate, startMinute = undo.bStart, endMinute = undo.bEnd)
        ))
    }
    dao.deleteVersion("swap-last")
    appendOperation("swap-undo", "${a.id}|${b.id}", "恢复交换前日期与时段；之后的学习记录未动")
    "已撤回换科，两项回到原日期和时段；之后产生的学习记录保留。"
}
