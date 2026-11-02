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

    /**
     * 按剩余工作量分配时的**整块门槛**。
     *
     * 剩余量少的支也要保留一次有意义的学习：45 分钟是一个能做完并订正的最小学习块。
     * 低于它的份额要么被抬高到 45（从占比大的支里按比例扣回来），
     * 要么如实记成"排不下"，不生成二十分钟的象征性任务。
     */
    const val MIN_MEANINGFUL_BLOCK = 45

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
        CS("cs"),

        /**
         * 2026-10-23：周末拓展日。
         *
         * 周六、周日改排单片机 / STM32 / FreeRTOS / 数据库 / 编译原理 / AI Agent 六门课
         * （见 [WeekendCourses]），替代这两天原自动的数学 / 408 主线配额。
         * 它是**第三种日类型**，不是把六门课挂在数学或 408 下面伪造承载日。
         * 旧备份里的日类型记录只有 "math" / "cs"，读出来仍然合法，不需要迁移。
         */
        EXTEND("extend");

        companion object {
            fun of(code: String?): DayKind? = when (code) {
                "math" -> MATH
                "cs" -> CS
                "extend" -> EXTEND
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

        /**
         * 2026-11-02（A18）：考试周**只减新学**。
         *
         * [protectedTracks] 是复习/巩固/错题这类支，它们的分钟**不打折**；
         * 其余（新学）按 [factor] 缩减，英语保底不低于 [ENGLISH_MIN_MINUTES]。
         *
         * 合同是"期间调低新学目标，复习、错题和已保留任务不动"——
         * 之前把系数乘在当天**总目标**上，复习块被一并压缩，减量减错了地方。
         *
         * 2026-11-02（A18 续修）：[protectedMinutes] 是**支内**按任务性质分离出来的额度。
         *
         * 混合支（这一支还有新学、同时有到期复习或错题）以前是**整支打折**，
         * 支里的复习被一起压缩；现在把"到期复习/错题要占的那一份"从可缩减的部分里
         * 拿出来（[protectedMinutes]），只有剩下的新学部分按系数缩减。
         */
        fun withExamFactor(
            factor: Double,
            protectedTracks: Set<String> = emptySet(),
            protectedMinutes: Map<String, Int> = emptyMap()
        ): Allocation {
            if (factor >= 1.0) return this
            val scaled = minutes.mapValues { (track, value) ->
                if (track in protectedTracks) value
                else {
                    val keep = (protectedMinutes[track] ?: 0).coerceIn(0, value)
                    val reducible = value - keep
                    val floor = if (track == "english") ENGLISH_MIN_MINUTES else 0
                    (examAdjustedMinutes(reducible, factor, floor) + keep).coerceAtMost(value)
                }
            }
            return copy(minutes = scaled)
        }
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
        // 周末拓展日的学习线在 WeekendCourses 里各自定义（每门课一个稳定身份），
        // 这里返回课程 id 而不是考研主线，避免两套口径混在一起。
        DayKind.EXTEND -> WeekendCourses.courses.map { it.id }
    }

    /** 交替锚点：学习起始日。锚点稳定，日类型就不会因为重开或重排而跳变。 */
    fun anchor(s: StudySnapshot): LocalDate =
        runCatching { LocalDate.parse(s.profile.startDate) }.getOrDefault(LocalDate.now())

    /**
     * 某天的学习日类型。
     *
     * 2026-10-23（缺陷修复）：**周六、周日固定是拓展日**，优先于持久化记录。
     * 旧版本（2.0.20 及更早）把周末记成了 math / cs，升级上来后那份记录会把周末钉成主线日，
     * 六门拓展课一条都排不上；现在周末优先，工作日仍按已持久化的类型走。
     *
     * 其余日期：先看持久化记录（生成阶段按真实课表交换过相邻日类型时写入），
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
        // 2026-10-23（缺陷修复）：周六、周日固定是拓展日，**优先于持久化覆盖**。
        // 旧版本（2.0.20 及更早，还没有周末规则）把周末记成了 math / cs；
        // 升级上来后那份记录会把周末钉死成主线日，六门拓展课一条都排不上。
        // 现在周末优先，历史记录不再压住它；工作日仍然按已持久化的类型走。
        if (WeekendCourses.isWeekend(date)) return DayKind.EXTEND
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
        val base = maxOf(ENGLISH_MIN_MINUTES, soft).coerceAtMost(capacity)
        // 2026-11-02（A18）：考试周系数**不再**乘在当天总目标上。
        // 合同是"期间调低**新学**目标，复习、错题和已保留任务不动"；
        // 乘在总量上会把复习块一起压缩。减量改在**份额层**做
        // （见 [Allocation.withExamFactor]），近程、全程与实时顺延共用这一口径。
        // 假期每日上限仍然是当天的硬上限。
        val holiday = holidayAdjustedMinutes(base, s.inHoliday(date), s.academicCalendar()?.holidayMinutes ?: 0)
        return holiday.coerceAtMost(capacity)
    }

    /**
     * 把当天目标分钟分给各学习线。
     *
     * 英语先保底 [ENGLISH_MIN_MINUTES]；其余分给当天的分支。
     *
     * 2026-10-22（排程均衡）：份额不再用固定比例，而是**按各支剩下的真实工作量分**。
     * 旧口径是数学 3:2:2、408 2.5:2.5:2:2 —— 那套比例和"还剩多少没学"无关，
     * 于是短的支天天拿同样多的分钟、长的支永远追不上。
     * 新口径：
     * - [weights] 给出各支**剩余基础分钟**（由 [TrackWorkload] 估出来），按剩余量比例分；
     * - 有内容的支至少留一个完整块（[MIN_BLOCK]），份额从占比大的支里按比例扣回来；
     * - 份额按 5 分钟取整，分钟总数守恒，不超当天目标；
     * - 分不到一个完整块的支放进 missingTracks，由调用方记内部原因，不伪造安排。
     *
     * [weights] 为空时退回旧的固定比例口径（`SchedulePolicy.legacy`），
     * 只用于**前后对照**，日常排程不再走这条路。
     *
     * [availableTracks]：当天**确实还有内容可排**的支。只有这些支参与分配：
     * 没有内容的支拿到的份额会被白白浪费，把真正有内容的那一支挤掉。
     * 传 null 表示按学习日类型的全部支分配。
     */
    fun allocate(
        target: Int,
        kind: DayKind,
        availableTracks: List<String>? = null,
        weights: Map<String, Int>? = null,
        englishMinutes: Int? = null
    ): Allocation {
        val tracks = tracksOf(kind)
        if (target <= 0) {
            return Allocation(emptyMap(), listOf("english") + tracks, "当天没有可排的专注容量")
        }
        val english = when {
            englishMinutes != null -> englishMinutes.coerceAtMost(target)
            target >= 300 -> 60
            target >= 180 -> 45
            else -> ENGLISH_MIN_MINUTES
        }.coerceAtMost(target)
        val rest = target - english
        val minutes = linkedMapOf<String, Int>()
        if (english > 0) minutes["english"] = english
        val missing = mutableListOf<String>()
        if (rest <= 0) {
            return Allocation(minutes, tracks, "只够安排英语，今天没有主线支的份额")
        }
        // 当天确实有内容可排的支；没有内容的支不参与分配，也不记成"排不下"。
        val eligible = (availableTracks?.filter { it in tracks }?.distinct() ?: tracks)
        if (eligible.isEmpty()) {
            return Allocation(minutes, emptyList(), "当天没有可排的主线内容")
        }
        // 2026-10-23：周末拓展日不分主线的分钟配额。六门拓展课各有自己的模板时段与块长，
        // 由 WeekendCourses / placeWeekendCourse 整步放置；这里给空份额，
        // 主线支也不会被当成"当天没排到"——周末本来就不排主线。
        if (kind == DayKind.EXTEND) {
            return Allocation(minutes, emptyList(), "周末拓展日：考研主线不分配额，六门拓展课按各自模板时段整步放置")
        }
        val fixed = when (kind) {
            DayKind.MATH -> mapOf("math" to 3.0, "linear" to 2.0, "probability" to 2.0)
            DayKind.CS -> mapOf("co" to 2.5, "net" to 2.5, "ds" to 2.0, "os" to 2.0)
            DayKind.EXTEND -> emptyMap()
        }
        // 给了剩余工作量就按剩余量分；没给（前后对照的旧口径）按固定比例。
        val byWorkload = weights != null && weights.isNotEmpty()
        val weightOf: (String) -> Double = { track ->
            if (byWorkload) (weights?.get(track) ?: 0).toDouble() else (fixed[track] ?: 0.0)
        }
        // 权重为 0 的支没有内容可排，不参与分配（也不记成"排不下"）。
        val active = eligible.filter { weightOf(it) > 0 }
        if (active.isEmpty()) {
            return Allocation(minutes, emptyList(), "当天没有可排的主线内容")
        }
        val sum = active.sumOf { weightOf(it) }
        // 1) 各支精确浮点份额（共一份 rest）。
        val exact = active.associateWith { rest.toDouble() * weightOf(it) / sum }
        // 2) 保底：有内容的支至少一个完整块；差额从占比大的支按比例扣回来。
        //    只有"按剩余工作量分配"这一新口径才做保底；旧固定比例口径保持原样，
        //    这样前后对照跑旧口径时拿到的就是当年那套引擎的数字。
        val adjusted = exact.toMutableMap()
        // 有内容的支至少留一个**有意义**的块（[MIN_MEANINGFUL_BLOCK]）：
        // 剩余量少的支不能被按比例分到二十分钟的碎片块，那既做不完也不是一次学习。
        // 差额从占比大的支里按比例扣回来，多出来的份额交给落后最远的支。
        // 当天的容量确实不够每支一个 45 分钟整块时，退回 [MIN_BLOCK] 保底，
        // 并如实记成"排不下"——不能为了凑齐分支就把内容悄悄丢掉。
        // 只有"按剩余工作量分配"这一新口径才做保底；旧固定比例口径保持原样，
        // 这样前后对照跑旧口径时拿到的就是当年那套引擎的数字。
        val floors = if (byWorkload) listOf(MIN_MEANINGFUL_BLOCK, MIN_BLOCK) else listOf(MIN_BLOCK)
        var floor = floors.first()
        for (candidate in floors) {
            floor = candidate
            val needy = active.filter { adjusted.getValue(it) < candidate }
            if (needy.isEmpty()) break
            val deficit = needy.sumOf { candidate - adjusted.getValue(it) }
            val donors = active.filter { adjusted.getValue(it) > candidate }
            val pool = donors.sumOf { adjusted.getValue(it) - candidate }
            if (pool >= deficit && pool > 0) {
                donors.forEach { donor ->
                    val give = (adjusted.getValue(donor) - candidate) * deficit / pool
                    adjusted[donor] = adjusted.getValue(donor) - give
                }
                needy.forEach { adjusted[it] = candidate.toDouble() }
                break
            }
        }
        // 3) 向下取整到整分钟，剩下���分钟按小数部分从大到小派发（总量守恒，每支与
        //    精确配额的偏差不超过 1 分钟）。这里**不用 5 分钟粒度**：5 分钟取整会让
        //    同权重���支凭空差出 5 分钟，把"不偏向任何一支"这条不变量破坏掉。
        //    "不生成几分钟的象征性任务"由每支至少 MIN_BLOCK 的保底与任务块长保证，
        //    不靠把分配精度降到 5 分钟。
        val placed = adjusted.mapValues { (it.value).toInt() }.toMutableMap()
        var leftover = rest - placed.values.sum()
        val order = active.sortedWith(
            compareByDescending<String> { adjusted.getValue(it) - placed.getValue(it).toDouble() }
                .thenBy { active.indexOf(it) }
        )
        var roundIdx = 0
        while (leftover > 0 && order.isNotEmpty()) {
            val t = order[roundIdx % order.size]
            placed[t] = placed.getValue(t) + 1
            leftover -= 1
            roundIdx += 1
        }
        // 4) 记录没达到整块门槛的支为 missing；下面把缺的如实写进分配。
        placed.forEach { (t, m) -> if (m < floor) missing += t }
        placed.forEach { (t, m) -> if (m > 0) minutes[t] = m }
        val note = if (missing.isEmpty()) ""
        else "容量不足以给 ${missing.joinToString("、")} 各安排一个完整内容块（每支至少 $floor 分钟）"
        return Allocation(minutes, missing, note)
    }
}

/**
 * 排程策略。
 *
 * 默认是 2026-10-22 的新口径。旧口径保留下来**只为了前后对照**：
 * 同一份输入、同一时钟、同一起点、同一剩余基础范围与个人窗口，
 * 旧策略跑一遍、新策略跑一遍，差距才能被外部脚本复算。
 */
data class SchedulePolicy(
    /** 按剩余基础分钟分配（false = 旧的数学 3:2:2、408 2.5:2.5:2:2 固定比例）。 */
    val workloadWeights: Boolean = true,
    /** 按真实工作量切分"整章当一个小节"的单元（false = 旧粒度）。 */
    val splitTopicUnits: Boolean = true,
    /** 同一小节的后续步可以排在同一天，后块以完成前块为条件（false = 一天一个知识点一块）。 */
    val sameDayContinuation: Boolean = true,
    /** 未来日类型按剩余工作量比例调整（false = 固定数学日/408 日逐日交替）。 */
    val adaptiveDayKinds: Boolean = true
) {
    companion object {
        /** 2026-10-22 之前的口径，仅供前后对照。 */
        val legacy = SchedulePolicy(workloadWeights = false, splitTopicUnits = false, sameDayContinuation = false, adaptiveDayKinds = false)

        /** 当前口径。 */
        val current = SchedulePolicy()
    }
}
