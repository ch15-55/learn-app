package cn.yanxu.study.data

import androidx.room.withTransaction

/** 辅助证据独立于答题草稿，迟到的草稿保存不能将它清掉。 */
data class QuizAssistance(val paperSeal: String, val source: String)

/** D05：打开作答即登记的会话身份，与是否已选答案无关；独立于可能未落盘的草稿，进程恢复后仍在。 */
data class QuizSessionOpen(val taskId: String, val paperSeal: String, val openedAt: Long)

/** 打开作答即登记：记录这份卷的印章。同一份卷重做会在提交后清掉，新一轮重新判断，不继承上一轮的辅助标记。 */
suspend fun Repository.openQuizSession(taskId: String) = db.withTransaction {
    val s = snapshot()
    val task = s.tasks.find { it.id == taskId } ?: return@withTransaction
    val binding = s.record<TaskQuizBinding>("task-quiz:$taskId") ?: return@withTransaction
    val paper = taskQuiz(s, task)
    if (paper.stale || paper.questions.size != 5)return@withTransaction
    putRecord("quiz-session:$taskId", QuizSessionOpen(taskId, quizPaperSeal(binding.assessmentId, paper.questions), System.currentTimeMillis()))
}

/**
 * 把这次工具/提示/AI 的使用记到当前真正在作答的那份卷上。
 * 候选按新到旧逐个校验卷身份：过期或与当前卷不一致的候选跳过继续找，
 * 不先选无效项再提前返回，也不把无关旧草稿或其他任务全体降级。
 */
suspend fun Repository.recordActiveQuizAssistance(source: String, taskId: String? = null) = db.withTransaction {
    val s = snapshot()
    val drafts = s.versions.filter { it.id.startsWith("quiz-draft:") }
        .sortedByDescending { it.createdAt }
        .filter { taskId == null || it.id == "quiz-draft:$taskId" }
    for (row in drafts) {
        val id = row.id.removePrefix("quiz-draft:")
        val draft = s.record<QuizDraft>(row.id) ?: continue
        if (draft.active != true || draft.questions.size != 5)continue
        val binding = s.record<TaskQuizBinding>("task-quiz:$id") ?: continue
        val task = s.tasks.find { it.id == id } ?: continue
        val paper = taskQuiz(s, task)
        if (paper.stale || !sameOrderedPaper(draft.questions, paper.questions))continue
        putRecord("quiz-assistance:$id", QuizAssistance(quizPaperSeal(binding.assessmentId, draft.questions), source))
        return@withTransaction
    }
    // 尚未作答、草稿还没落时，用打开作答时登记的会话身份兜底；同样先校验当前卷再绑定。
    val sessions = s.versions.filter { it.id.startsWith("quiz-session:") }
        .mapNotNull { row -> s.record<QuizSessionOpen>(row.id) }
        .filter { taskId == null || it.taskId == taskId }
        .sortedByDescending { it.openedAt }
    for (session in sessions) {
        val task = s.tasks.find { it.id == session.taskId } ?: continue
        val binding = s.record<TaskQuizBinding>("task-quiz:${session.taskId}") ?: continue
        val paper = taskQuiz(s, task)
        if (paper.stale || paper.questions.size != 5)continue
        val seal = quizPaperSeal(binding.assessmentId, paper.questions)
        if (session.paperSeal != seal)continue
        putRecord("quiz-assistance:${session.taskId}", QuizAssistance(seal, source))
        return@withTransaction
    }
}
