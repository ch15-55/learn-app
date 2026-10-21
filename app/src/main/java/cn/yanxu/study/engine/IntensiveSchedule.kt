package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/**
 * 高强度双主线日程（取代旧的"25 分钟起步、每天 +2 分钟、180 分钟封顶"）。
 *
 * 新规则：
 * - 每天英语实际学习时间至少 [ENGLISH_MIN_MINUTES] 分钟，不是提醒、不是打卡、不是题目标题。
 * - 另一条主线在数学日与 408 日之间逐日交替：
 *   - 数学日：高数、线性代数、概率论与数理统计三支都学；
 *   - 408 日：数据结构、操作系统、计算机组成原理、计算机网络四支都学。
 * - 强度按真实可排专注容量兑现：目标 = 合法容量的 [TARGET_UTILIZATION]，
 *   容量分母是按 [ExamFocusMode] 口径扣完课程、换课缓冲、用户挡期、已排任务与已过去时间后的
 *   真实可排专注分钟（默认「每天没有课」，所以不再用课程压低分母）。
 * - 没有"无论多空都最多 180 分钟"的旧封顶；周末与普通工作日按同一套真实窗口计算。
 * - 放不下的内容只在内部记录（unplaced / infeasible），前台不展示缺口清单，也不误记完成。
 *
 * 本文件是"日结构"的唯一定义处。近程生成器（GentlePlanner / DailyPlanner）、
 * 全程基础计划（FoundationHorizon）、实时顺延（LiveSchedule）与 Repository 入口共用这里的解释。
 */
object IntensiveSchedule {
    /** 每天英语的最低实际学习分钟。 */
    const val ENGLISH_MIN_MINUTES = 30

    /** 目标利用率：可排专注容量的 90%。 */
    const val TARGET_UTILIZATION = 0.9

    /** 任何内容块的最小时长。低于此值不构成"一个可执行内容块"。 */
    const val MIN_BLOCK = 15

    /** 学习日类型（数学日 / 408 日）的持久化记录键。 */
    const val DAY_KIND_RECORD = "intensive-day-kind:v1"

    /** 数学日三支：高数、线代、概率。 */
    val MATH_TRACKS = listOf("math", "linear", "probability")

    /** 408 日四支：计组、计网、数据结构、操作系统。 */
    val CS_TRACKS = listOf("co", "net", "ds", "os")

    /** 本阶段不再作为独立第三主科的内容（C++ 融入 408 的材料与代码练习）。 */
    val DEMOTED_TRACKS = setOf("cpp", "politics")

    enum class DayKind(val code: String) {
        MATH("math"),
        CS("cs");

        companion object {
            fun of(code: String?): DayKind? = when (code) {
                "math" -> MATH
                "cs" -> CS
                else -> null
            }
        }
    }

    /** 一天的分配结果：分钟表 + 放不下的分支 + 原因。 */
    data class Allocation(
        val minutes: Map<String, Int>,
        val missingTracks: List<String>,
        val note: String
    ) {
        val total: Int get() = minutes.values.sum()
    }

    /**
     * 知识点所属子学习线。三支数学与四支 408 按子学习线识别，
     * 不因为共用同一个 subjectId 就把三支/四支合并成"一项已覆盖"。
     *
     * 与 [FoundationHorizon.trackId] 同一套口径：数学预备段归入"math"，
     * 英语按词汇 / 阅读两条基础线拆开。
     */
    fun trackOf(n: SyllabusNode): String {
        val raw = trackRaw(n)
        return when {
            raw == "preparation" -> "math"
            raw == "english" && n.id == "english-129" -> "english-vocabulary"
            raw == "english" -> "english-reading"
            else -> raw
        }
    }

    /** 未归一的学习线原始名（数学预备段、英语整体、C++）。 */
    fun trackRaw(n: SyllabusNode): String {
        val tagged = n.parentId.removePrefix("custom:").takeIf { n.parentId.startsWith("custom:") }
        if (tagged == "unclassified") return "unclassified-cs"
        if (tagged != null && tagged in setOf("co", "net", "os", "ds", "math", "linear", "probability", "preparation")) return tagged
        val number = n.id.substringAfterLast('-').toIntOrNull()
            ?: return if (n.subjectId == "cs") inferCsTrack(n) else n.subjectId
        return when (n.subjectId) {
            "math" -> when (number) {
                in 8..48 -> "math"
                in 49..56 -> "linear"
                in 1..7 -> "preparation"
                else -> "probability"
            }
            "cs" -> when (number) {
                in 97..107 -> "co"
                in 118..128 -> "net"
                in 108..117 -> "os"
                else -> "ds"
            }
            else -> n.subjectId
        }
    }

    fun inferCsTrack(n: SyllabusNode): String {
        val text = "${n.title} ${n.chapter} ${n.resource}"
        return when {
            listOf("计网", "网络", "物理层", "链路层", "传输层", "应用层").any { it in text } -> "net"
            listOf("计组", "组成原理", "存储器", "指令系统", "中央处理器", "总线").any { it in text } -> "co"
            listOf("操作系统", "进程", "线程", "死锁", "文件系统", "虚拟内存").any { it in text } -> "os"
            listOf("数据结构", "线性表", "二叉树", "排序", "查找").any { it in text } -> "ds"
            else -> "unclassified-cs"
        }
    }

    /** 英语两条基础线：词汇与阅读。 */
    fun englishTracks(): List<String> = listOf("english-vocabulary", "english-reading")

    fun tracksOf(kind: DayKind): List<String> = when (kind) {
        DayKind.MATH -> MATH_TRACKS
        DayKind.CS -> CS_TRACKS
    }

    /** 交替锚点：学习起始日。锚点稳定，日类型就不会因为重开或重排而跳变。 */
    fun anchor(s: StudySnapshot): LocalDate =
        runCatching { LocalDate.parse(s.profile.startDate) }.getOrDefault(LocalDate.now())

    /**
     * 某天的学习日类型。
     *
     * 先看持久化记录（生成阶段按真实课表交换过相邻日类型时写入），
     * 没有记录时按锚点逐日交替：锚点当天是数学日，之后数学日 / 408 日交替。
     */
    fun dayKind(s: StudySnapshot, date: LocalDate): DayKind {
        val saved = runCatching { s.record<Map<String, String>>(DAY_KIND_RECORD) }.getOrNull()
        return dayKindWith(saved.orEmpty(), anchor(s), date)
    }

    /**
     * 日类型判定的唯一实现：[dayKind] 与实时顺延共用这一份，不复制第二套奇偶日期算法。
     *
     * @param overrides 已持久化的日类型覆盖表（日期 → "math" / "cs"），可为空。
     * @param anchorDate 交替锚点：锚点当天是数学日，之后数学日 / 408 日交替。
     */
    fun dayKindWith(overrides: Map<String, String>, anchorDate: LocalDate, date: LocalDate): DayKind {
        DayKind.of(overrides[date.toString()])?.let { return it }
        val offset = ChronoUnit.DAYS.between(anchorDate, date)
        return if (floor(offset.toDouble() / 2.0) * 2.0 == offset.toDouble()) DayKind.MATH else DayKind.CS
    }

    /** 读取已持久化的日类型覆盖表（日期 → "math" / "cs"）。 */
    fun dayKindOverrides(s: StudySnapshot): Map<String, String> =
        runCatching { s.record<Map<String, String>>(DAY_KIND_RECORD) }.getOrNull().orEmpty()

    /**
     * 当天**剩余**可排专注容量（分钟）。
     *
     * 已经扣掉：用户明确挡期、已经排进去的任务、今天已经过去的分钟；
     * 学校课程与课前课后缓冲按 [ExamFocusMode] 的口径处理（默认忽略课程占用，挡期始终保留）。
     * 吃饭、睡眠、正常休息由用户的可用时间窗口（StudyAvailability）承担，不在这里重复扣；
     * 块与块之间的休息按 [Planner.BREAK_MINUTES] 单独占时，不计入本容量。
     */
    fun capacityMinutes(
        s: StudySnapshot,
        date: LocalDate,
        notBeforeMinute: Int = 0,
        extraOccupied: List<MinuteSlot> = emptyList()
    ): Int {
        var slots = Planner.freeSlots(s, date)
        if (notBeforeMinute > 0) {
            slots = slots.map { MinuteSlot(maxOf(it.start, notBeforeMinute), it.end) }
                .filter { it.duration >= MIN_BLOCK }
        }
        extraOccupied.forEach { slots = Planner.subtract(slots, it) }
        return slots.sumOf { it.duration }
    }

    /**
     * 当天**总**可排专注容量（分钟）：课程、换课缓冲、用户挡期、休息日都已经按
     * [ExamFocusMode] 的口径处理（默认忽略课程占用，挡期保留），但**不扣**已经排进去的任务。
     *
     * 90% 利用率的分母必须是它：用"扣掉已排任务后的剩余容量"做分母，等于
     * 拿剩下的空间去要求填满 90%，会永远填不满。
     */
    fun grossCapacityMinutes(s: StudySnapshot, date: LocalDate, notBeforeMinute: Int = 0): Int {
        var slots = Planner.freeSlots(s, date, ignoreAssignments = true)
        if (notBeforeMinute > 0) {
            slots = slots.map { MinuteSlot(maxOf(it.start, notBeforeMinute), it.end) }
                .filter { it.duration >= MIN_BLOCK }
        }
        return slots.sumOf { it.duration }
    }

    /**
     * 当天目标专注分钟：总容量的 90%，向下取整到 5 分钟。
     *
     * 容量不足 [ENGLISH_MIN_MINUTES] 分钟时返回 0 —— 那种情况不是"时间少"，
     * 而是"当天放不下英语保底"，调用方必须按不可行记录精确原因，不能伪造安排。
     *
     * 2026-10-21 (R217-03)：英语每天 30 分钟是硬要求，90% 利用率不能把它压回去——
     * 容量恰为 30 时，原来 [floor(30*0.9/5)*5] = 25；现改为
     * `max(ENGLISH_MIN_MINUTES, floor(capacity*0.9/5)*5)`。
     * 仍受 capacity 上限钳制，无法在越窗或虚构时长下硬撑。
     */
    fun targetMinutes(s: StudySnapshot, date: LocalDate, notBeforeMinute: Int = 0): Int {
        val capacity = grossCapacityMinutes(s, date, notBeforeMinute)
        if (capacity < ENGLISH_MIN_MINUTES) return 0
        val soft = ((capacity * TARGET_UTILIZATION).toInt() / 5) * 5
        return maxOf(ENGLISH_MIN_MINUTES, soft).coerceAtMost(capacity)
    }

    /**
     * 把当天目标分钟分给各学习线。
     *
     * 英语先保底 [ENGLISH_MIN_MINUTES]；其余按配比分给当天的分支：
     * - 数学日：高数 3 份、线代 2 份、概率 2 份；
     * - 408 日：计组 2.5 份、计网 2.5 份、数据结构 2 份、操作系统 2 份。
     *
     * 2026-10-21 (R217-04)：旧实现按顺序给支分配，但每次循环都从已扣减的 rest 取 share、
     * 分母却仍用原始 sum，后面支的份额被递减的分子压低；最后把剩余 rest 全部塞给首支。
     * 新算法用**单趟最大余数法**：
     *   1. 同份 rest + sum 算每支的精确浮点份额；
     *   2. 向下取整得到 floor 份额；
     *   3. 把每个余数 (≤ tracks) 派给当前小数部分最大的支；小数相同时轮转派发，
     *      避免同权重的支被稳定排序抢光余量。
     * 同权重在无其它约束时只差 1 分钟。容量较小时按合法容量收敛，分不到一个完整内容块
     * （< [MIN_BLOCK]）的分支放进 missingTracks，由调用方记内部原因，不伪造安排。
     *
     * [availableTracks]：当天**确实还有内容可排**的支。只有这些支参与分配：
     * 没有内容的支拿到的份额会被白白浪费，把真正有内容的那一支挤掉。
     * 传 null 表示按学习日类型的全部支分配（旧的默认行为）。
     */
    fun allocate(target: Int, kind: DayKind, availableTracks: List<String>? = null): Allocation {
        val tracks = tracksOf(kind)
        if (target <= 0) {
            return Allocation(emptyMap(), listOf("english") + tracks, "当天没有可排的专注容量")
        }
        val english = when {
            target >= 300 -> 60
            target >= 180 -> 45
            else -> ENGLISH_MIN_MINUTES
        }.coerceAtMost(target)
        val rest = target - english
        val minutes = linkedMapOf<String, Int>("english" to english)
        val missing = mutableListOf<String>()
        if (rest <= 0) {
            return Allocation(minutes, tracks, "只够安排英语，今天没有主线支的份额")
        }
        // 当天确实有内容可排的支；没有内容的支不参与分配，也不记成"排不下"。
        val eligible = (availableTracks?.filter { it in tracks }?.distinct() ?: tracks)
        if (eligible.isEmpty()) {
            return Allocation(minutes, emptyList(), "当天没有可排的主线内容")
        }
        val allWeights = when (kind) {
            DayKind.MATH -> mapOf("math" to 3.0, "linear" to 2.0, "probability" to 2.0)
            DayKind.CS -> mapOf("co" to 2.5, "net" to 2.5, "ds" to 2.0, "os" to 2.0)
        }
        val weights = eligible.associateWith { allWeights.getValue(it) }
        val sum = weights.values.sum()
        // 1) 各支精确浮点份额（共一份 rest + sum）。
        val exact = eligible.associateWith { rest.toDouble() * weights.getValue(it) / sum }
        // 2) 向下取整得到 floor 份额，剩余整数按小数部分从大到小循环派发。
        val placed = exact.mapValues { it.value.toInt() }.toMutableMap()
        var leftover = rest - placed.values.sum()
        // round-robin over the sorted key list so that ties between branches don't pile on the first.
        val order = eligible.sortedWith(
            compareByDescending<String> { exact.getValue(it) - placed.getValue(it).toDouble() }
                .thenBy { eligible.indexOf(it) }
        )
        var roundIdx = 0
        while (leftover > 0) {
            val t = order[roundIdx % order.size]
            placed[t] = placed.getValue(t) + 1
            leftover -= 1
            roundIdx += 1
        }
        // 3) 记录没达到 MIN_BLOCK 的支为 missing；下面把缺的如实写进分配。
        placed.forEach { (t, m) -> if (m < MIN_BLOCK) missing += t }
        placed.forEach { (t, m) -> if (m > 0) minutes[t] = m }
        val note = if (missing.isEmpty()) ""
        else "容量不足以给 ${missing.joinToString("、")} 各安排一个完整内容块（每支至少 ${MIN_BLOCK} 分钟）"
        return Allocation(minutes, missing, note)
    }
}
