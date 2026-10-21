package cn.yanxu.study.engine

/**
 * 单块时长策略：由科目与任务类型决定，不由当天剩余预算决定。
 *
 * 旧规则是"第一个科目吃掉剩余预算，最多 60 分钟"，于是 90 分钟的数学永远排不出来。
 * 现在按目标块长分配：数学 90、408 60、英语/C++ 45、政治 30、复习 30。
 * 预算不足时按剩余量缩小，但同一条**子学习线**一天最多两块，避免拆成两个 15 分钟。
 *
 * 2026-10-21：块数上限改成按**子学习线**计数。数学日的高数/线代/概率、408 日的
 * 数据结构/操作系统/计组/计网各自独立计数，不再因为共用同一个 subjectId 就被当成一项。
 * [MAX_BLOCKS_PER_SUBJECT] 保留给其它调用点，本阶段排程不再用它卡住三支/四支。
 */
object BlockPolicy {
    /** 任何任务的最小时长。 */
    const val MIN_ANY = 15

    /** 单个任务的上限，防止一次性堆出无法完成的大块。 */
    const val MAX_TASK = 120

    /** 主科单块的期望下限，仅用于提示与测试，不强制。 */
    const val MIN_MAIN = 45

    /** 同一科目一天最多几块（按 subjectId 计数，只留给其它调用点）。 */
    const val MAX_BLOCKS_PER_SUBJECT = 2

    /**
     * 同一子学习线一天最多几块（**放置**上限）。
     *
     * 4 块：前 3 块是 45–90 分钟的整块，最后一块可以短（≥15 分钟）。
     * 3 块时"这一支还剩 20–40 分钟 + 当天还剩 ≥15 分钟空档"会被块数上限白白扔掉
     * （实测 2026-10-20：计组还剩 28 分钟、当天还剩 33 分钟空档，却因为排满 3 块排不进去）。
     * 份额封顶是另一个口径，见 [MAX_SHARE_BLOCKS]。
     */
    const val MAX_BLOCKS_PER_TRACK = 4

    /**
     * 单支当天份额按几块封顶：3 块 × [MAX_BLOCK_MINUTES] = 270 分钟。
     *
     * 与 [MAX_BLOCKS_PER_TRACK] 分开：放置块数放宽到 4 块，份额上限不变，
     * 避免某一支吃掉整天的份额。
     */
    const val MAX_SHARE_BLOCKS = 3

    /**
     * 单个内容块的目标上限（分钟）。
     *
     * 与 [MAX_TASK] 区分：[MAX_TASK] 是单个任务的硬上限（120），
     * 这里说的是"理想情况下一个连续内容块排多长"（90），
     * 用来给单支的一天份额封顶：MAX_BLOCKS_PER_TRACK × MAX_BLOCK_MINUTES。
     */
    const val MAX_BLOCK_MINUTES = 90

    /**
     * 按子学习线给出一天的上限。
     *
     * 高数/线代/概率与数据结构/操作系统/计组/计网各自最多 [MAX_BLOCKS_PER_TRACK] 块；
     * 其它学习线（英语等）沿用 [MAX_BLOCKS_PER_SUBJECT] 的旧口径。
     */
    fun maxBlocksFor(track: String): Int =
        if (track in IntensiveSchedule.MATH_TRACKS || track in IntensiveSchedule.CS_TRACKS) MAX_BLOCKS_PER_TRACK
        else MAX_BLOCKS_PER_SUBJECT

    fun target(subject: String, kind: String): Int = when {
        kind == "复习" || kind == "回顾" -> 30
        kind == "补基础" -> 45
        subject == "math" -> 90
        subject == "cs" -> 60
        subject == "english" -> 45
        subject == "cpp" -> 45
        subject == "politics" -> 30
        else -> 45
    }

    /**
     * C16 整块保护：不能拆的单步长内容（推导/整篇阅读）优先等一个完整时段，
     * 不用 20–30 分钟的碎片把它切成半个任务；可拆的多步内容与短任务仍可用碎片。
     */
    fun fitsWholeBlock(target: Int, slot: Int, splittable: Boolean, minWhole: Int = MIN_MAIN): Boolean =
        splittable || target < minWhole || slot >= target
}
