package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * C15：换个科目学。只交换两项已经排进计划、尚未开始的任务的日期/时段，
 * 保留 taskId、笔记、附件和身份；不新增任务、不复制作答、不额外加量。
 */
data class SwapPlan(
    val aTaskId: String,
    val bTaskId: String,
    val aDate: String,
    val bDate: String,
    val aStart: Int,
    val aEnd: Int,
    val bStart: Int,
    val bEnd: Int,
    val explanation: String
)

data class SwapCheck(val ok: Boolean, val reason: String, val plan: SwapPlan? = null)

fun StudySnapshot.checkSwap(a: LearningTask, b: LearningTask, today: LocalDate = LocalDate.now()): SwapCheck {
    if (a.id == b.id) return SwapCheck(false, "请选择另一项任务")
    val rows = listOf(a, b)
    if (rows.any { it.finished() || it.status == "已延期" }) return SwapCheck(false, "已完成或已顺延的任务不能交换")
    if (rows.any { it.status != "未开始" }) return SwapCheck(false, "已经开始的任务不能换走，避免丢作答和计时")
    if (rows.any { it.date < today.toString() }) return SwapCheck(false, "过去日期的任务不能交换")
    if (rows.any { !canMove(it) }) return SwapCheck(false, "任务已有笔记、草稿、照片或作答，先保留原记录")
    val aAssign = assignments.find { it.taskId == a.id } ?: return SwapCheck(false, "「${a.title}」还没有具体时段")
    val bAssign = assignments.find { it.taskId == b.id } ?: return SwapCheck(false, "「${b.title}」还没有具体时段")
    if (aAssign.manuallyMoved || bAssign.manuallyMoved) return SwapCheck(false, "手动挪过的任务不自动交换，请再确认后手动调整")
    val aNode = nodes.find { it.id == a.nodeId }
    val bNode = nodes.find { it.id == b.nodeId }
    if (aNode != null && !Planner.prerequisitesMet(aNode, mastery)) return SwapCheck(false, "「${a.title}」的前置还没满足")
    if (bNode != null && !Planner.prerequisitesMet(bNode, mastery)) return SwapCheck(false, "「${b.title}」的前置还没满足")

    val newAStart = bAssign.startMinute
    val newBStart = aAssign.startMinute
    val newAEnd = newAStart + a.minutes
    val newBEnd = newBStart + b.minutes
    if (newAEnd > 1440 || newBEnd > 1440) return SwapCheck(false, "交换后有一项会超过当天 24:00")

    // 2026-11-02（A21）：交换后的整段必须落在当天真实可学习时段内。
    // 只避开其它任务和课程还不够；越出可用窗口的长任务会把学习排到不能学的时间。
    fun outsideAvailability(date: String, start: Int, end: Int): String? {
        val day = LocalDate.parse(date)
        val windows = availability.filter { it.dayOfWeek == day.dayOfWeek.value && !it.rest }
        if (windows.isEmpty()) return null
        if (windows.none { start >= it.startMinute && end <= it.endMinute })
            return "交换后会落到当天可学习时段之外"
        return null
    }
    outsideAvailability(b.date, newAStart, newAEnd)?.let { return SwapCheck(false, it) }
    outsideAvailability(a.date, newBStart, newBEnd)?.let { return SwapCheck(false, it) }

    fun blocked(date: String, start: Int, end: Int, selfId: String): String? {
        val day = LocalDate.parse(date)
        // 第零节：手工重排与默认生成、实时顺延共用同一排程口径，课程不再在忽略模式下挡回时段。
        courses.filter { courseActiveOn(it, day) }.filter { ExamFocusMode.occupies(this, it) }.forEach { c ->
            if (start < c.endMinute + Planner.COURSE_BUFFER && end > c.startMinute - Planner.COURSE_BUFFER) {
                return "与课程「${c.name}」冲突"
            }
        }
        assignments.filter { it.date == date && it.taskId != selfId && it.taskId != a.id && it.taskId != b.id }.forEach { other ->
            if (start < other.endMinute && end > other.startMinute) return "与当天其他任务时段重叠"
        }
        return null
    }
    blocked(b.date, newAStart, newAEnd, a.id)?.let { return SwapCheck(false, it) }
    blocked(a.date, newBStart, newBEnd, b.id)?.let { return SwapCheck(false, it) }

    fun beforeTotal(date: String): Int = tasks.filter { it.date == date && it.status != "已延期" }.distinctBy { it.id }.sumOf { it.minutes }
    (setOf(a.date, b.date)).forEach { date ->
        val before = beforeTotal(date)
        val others = tasks.filter { it.date == date && it.status != "已延期" && it.id != a.id && it.id != b.id }
            .distinctBy { it.id }.sumOf { it.minutes }
        val after = others +
            (if (b.date == date) a.minutes else 0) +
            (if (a.date == date) b.minutes else 0)
        val budget = Planner.suggestedMinutes(this, LocalDate.parse(date))
        if (after > maxOf(before, budget)) return SwapCheck(false, "$date 交换后超过当天预算，不加量")
    }

    val explanation = buildString {
        appendLine("「${a.title}」${a.date} ${clock(aAssign.startMinute)} → ${b.date} ${clock(newAStart)}–${clock(newAEnd)}")
        appendLine("「${b.title}」${b.date} ${clock(bAssign.startMinute)} → ${a.date} ${clock(newBStart)}–${clock(newBEnd)}")
        append("两项都保留原 taskId、笔记、照片和身份；不新增任务，也不复制作答。")
    }
    return SwapCheck(true, "可以交换", SwapPlan(a.id, b.id, b.date, a.date, newAStart, newAEnd, newBStart, newBEnd, explanation))
}

private fun clock(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

/** 交换前保存的原位，用于安全撤回；只恢复这两项，不碰后来产生的学习记录。 */
data class SwapUndo(
    val aId: String,
    val bId: String,
    val aDate: String,
    val aStart: Int,
    val aEnd: Int,
    val bDate: String,
    val bStart: Int,
    val bEnd: Int,
    val at: Long = System.currentTimeMillis()
)
