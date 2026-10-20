package cn.yanxu.study.data

import androidx.room.withTransaction

/** 辅助证据独立于答题草稿，迟到的草稿保存不能将它清掉。 */
data class QuizAssistance(val paperSeal: String, val source: String)

suspend fun Repository.recordActiveQuizAssistance(source: String, taskId: String? = null) = db.withTransaction {
    val s = snapshot()
    val candidate = s.versions.filter { it.id.startsWith("quiz-draft:") }
        .sortedByDescending { it.createdAt }
        .firstOrNull { row ->
            val id = row.id.removePrefix("quiz-draft:")
            val draft = s.record<QuizDraft>(row.id)
            (taskId == null || taskId == id) && draft?.active == true && draft.questions.size == 5
        } ?: return@withTransaction
    val id = candidate.id.removePrefix("quiz-draft:")
    val draft = s.record<QuizDraft>(candidate.id) ?: return@withTransaction
    val binding = s.record<TaskQuizBinding>("task-quiz:$id") ?: return@withTransaction
    val task = s.tasks.find { it.id == id } ?: return@withTransaction
    val paper = taskQuiz(s, task)
    if (paper.stale || !sameOrderedPaper(draft.questions, paper.questions)) return@withTransaction
    putRecord("quiz-assistance:$id", QuizAssistance(quizPaperSeal(binding.assessmentId, draft.questions), source))
}
