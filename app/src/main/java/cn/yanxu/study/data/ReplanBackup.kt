package cn.yanxu.study.data

/** C14：一次全程重排前的任务/时段快照，用于安全撤回。 */
data class ReplanBackup(
    val from: String,
    val tasks: List<LearningTask>,
    val assignments: List<TaskAssignment>,
    val acceptedIds: List<String>,
    val at: Long = System.currentTimeMillis()
)
