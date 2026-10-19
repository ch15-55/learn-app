package cn.yanxu.study.data

/** C06：任务移动前的任务与时段快照；只在没有学习记录时允许撤回。 */
data class TaskMoveUndo(
    val task: LearningTask,
    val assignment: TaskAssignment?,
    val at: Long = System.currentTimeMillis()
)
