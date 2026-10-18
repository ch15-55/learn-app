package cn.yanxu.study.data

/**
 * 任务时长的唯一合法范围。
 *
 * 自动计划已经能生成 90 分钟数学块，但恢复、编辑、平移、导入各自还留着旧的 5–60 限制，
 * 于是"自己生成的长任务，自己的备份恢复不了"。所有入口统一走这里，历史短任务仍然合法。
 */
object TaskLimits {
    const val MIN = 5
    const val MAX = 120

    fun valid(minutes: Int) = minutes in MIN..MAX

    fun reason(minutes: Int) = "任务时长需在 ${MIN}–${MAX} 分钟之间（当前 $minutes）"
}
