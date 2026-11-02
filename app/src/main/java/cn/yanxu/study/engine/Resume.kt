package cn.yanxu.study.engine

import cn.yanxu.study.data.*

/**
 * C02：中断后的一张续学卡。
 * 只恢复真实存在的位置、草稿、计时和下一步；重进不重复计时、不新建第二个任务、不推进完成游标。
 */
data class ResumeCard(
    val taskId: String,
    val title: String,
    val reason: String,
    val detail: String,
    val timerSeconds: Long,
    val quizDraftSelected: Int,
    val nextStep: String
)

fun StudySnapshot.resumeCard(date: String, timerTaskId: String?): ResumeCard? {
    val today = tasks.filter { it.date == date && it.status != "已延期" && shownInCurrentPlan(it) }
    val timerTask = timerTaskId?.let { id -> tasks.find { it.id == id } }
    if (timerTask != null && !timerTask.finished() && timerTask.date == date) {
        val seconds = sessions.filter { it.taskId == timerTask.id }.sumOf { it.seconds }
        return ResumeCard(
            taskId = timerTask.id, title = timerTask.title, reason = "计时还在进行",
            detail = "已保存 ${seconds / 60} 分钟；返回不会重开会话，也不会重复累计。",
            timerSeconds = seconds, quizDraftSelected = 0,
            nextStep = taskNextStep(timerTask)
        )
    }
    val candidates = today.filter { !it.finished() }
    candidates.forEach { t ->
        val draft = record<QuizDraft>("quiz-draft:${t.id}")
        val selected = draft?.selections?.count { it != 0 } ?: 0
        if (selected > 0) {
            return ResumeCard(
                taskId = t.id, title = t.title, reason = "小测草稿还在",
                detail = "已选 $selected 题，尚未提交；答案和成绩没有提交。",
                timerSeconds = sessions.filter { it.taskId == t.id }.sumOf { it.seconds },
                quizDraftSelected = selected, nextStep = "从第 ${(draft?.page ?: 0) + 1} 题继续"
            )
        }
    }
    candidates.forEach { t ->
        val note = record<String>("task-note-draft:${t.id}")
        if (!note.isNullOrBlank() && note != t.note) {
            return ResumeCard(
                taskId = t.id, title = t.title, reason = "笔记草稿还在",
                detail = "写了 ${note.length} 字的笔记草稿，尚未并入正式记录。",
                timerSeconds = sessions.filter { it.taskId == t.id }.sumOf { it.seconds },
                quizDraftSelected = 0, nextStep = "接着写，或先看材料位置"
            )
        }
    }
    val pending = pendingWork().firstOrNull { it.dueDate <= date && tasks.any { t -> t.id == it.taskId && t.date == date && !t.finished() } }
    if (pending != null) {
        val t = tasks.first { it.id == pending.taskId }
        return ResumeCard(
            taskId = t.id, title = t.title, reason = "上次没有做完",
            detail = "还剩 ${pending.remainingMinutes} 分钟，沿原记录继续；不会生成第二份任务。",
            timerSeconds = sessions.filter { it.taskId == t.id }.sumOf { it.seconds },
            quizDraftSelected = 0, nextStep = taskNextStep(t)
        )
    }
    return null
}

/** 每个任务固定五步（见 TaskGuide）。steps 是**位图**，不是完成数量。 */
private const val GUIDE_STEP_COUNT = 5

private fun taskNextStep(t: LearningTask): String = when {
    t.status == "学习中" -> "接着上次的步骤，先看材料位置"
    t.steps == 0 -> "从第一步开始，先看材料"
    else -> {
        // 2026-11-02（A25）：按位图找第一个没完成的步骤。
        // 只完成第 1、3 步（0b00101）不能说"收尾"，也不能跳到第 5 步。
        val next = (0 until GUIDE_STEP_COUNT).firstOrNull { t.steps and (1 shl it) == 0 }
        if (next == null) "收尾并记录这次结果" else "下一步：第 ${next + 1} 步"
    }
}
