package cn.yanxu.study.engine

/**
 * 单块时长策略：由科目与任务类型决定，不由当天剩余预算决定。
 *
 * 旧规则是"第一个科目吃掉剩余预算，最多 60 分钟"，于是 90 分钟的数学永远排不出来。
 * 现在按目标块长分配：数学 90、408 60、英语/C++ 45、政治 30、复习 30。
 * 预算不足时按剩余量缩小，但同一科目一天最多两块，避免拆成两个 15 分钟。
 */
object BlockPolicy {
    /** 任何任务的最小时长。 */
    const val MIN_ANY = 15

    /** 单个任务的上限，防止一次性堆出无法完成的大块。 */
    const val MAX_TASK = 120

    /** 主科单块的期望下限，仅用于提示与测试，不强制。 */
    const val MIN_MAIN = 45

    /** 同一科目一天最多几块（例如数学 90 + 线代 60）。 */
    const val MAX_BLOCKS_PER_SUBJECT = 2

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
