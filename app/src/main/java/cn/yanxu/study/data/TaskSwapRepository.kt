package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.SwapUndo
import cn.yanxu.study.engine.checkSwap
import cn.yanxu.study.engine.checkSwapUndo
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
        bDate = currentB.date, bStart = assignB.startMinute, bEnd = assignB.endMinute,
        // 2026-11-02（A22）：落一份交换**之后**的快照。撤回前要逐项比对当前状态，
        // 否则旧快照会覆盖后来手动改过的日期或时段。
        afterADate = plan.aDate, afterAStart = plan.aStart, afterAEnd = plan.aEnd,
        afterBDate = plan.bDate, afterBStart = plan.bStart, afterBEnd = plan.bEnd
    ))
    appendOperation("swap", "${a.id}|${b.id}", plan.explanation)
    plan.explanation
}

/**
 * 2026-11-02（A22）：撤回换科。
 *
 * 撤回前必须逐项比对当前状态与交换后的快照，并重新检查课程、个人挡期、
 * 可学习窗口和当天其它任务。后来手动改过的安排一律保留，不被旧快照覆盖；
 * 有新冲突时拒绝撤回并说明原因，不制造重叠。
 */
suspend fun Repository.undoSwap(): String = db.withTransaction {
    val s = snapshot()
    val undo = s.record<SwapUndo>("swap-last") ?: error("没有可撤回的换科记录")
    val check = s.checkSwapUndo(undo)
    require(check.ok) { check.reason }
    val a = s.tasks.first { it.id == undo.aId }
    val b = s.tasks.first { it.id == undo.bId }
    val assignA = s.assignments.first { it.taskId == undo.aId }
    val assignB = s.assignments.first { it.taskId == undo.bId }
    dao.putTasks(listOf(a.copy(date = undo.aDate), b.copy(date = undo.bDate)))
    dao.putAssignments(listOf(
        assignA.copy(date = undo.aDate, startMinute = undo.aStart, endMinute = undo.aEnd),
        assignB.copy(date = undo.bDate, startMinute = undo.bStart, endMinute = undo.bEnd)
    ))
    dao.deleteVersion("swap-last")
    appendOperation("swap-undo", "${a.id}|${b.id}", "恢复交换前日期与时段；之后的学习记录未动")
    "已撤回换科，两项回到原日期和时段；之后产生的学习记录保留。"
}
