package cn.yanxu.study.data

/**
 * 可用时间模板 v2（高强度双主线排程）。
 *
 * 旧版内置的默认可用时段只有 09:00–12:00、14:00–17:00、19:00–21:00，合计每天 180 分钟。
 * 那正是"每天最多 180 分钟"的来源之一：不是用户真的只有 3 小时，而是默认模板把无课白天
 * 排除在外了。用户最新要求是"取消阶梯，从第一天采用高强度双主线排程"，所以默认模板必须
 * 在正常作息（吃饭、午休、晚餐、睡眠）之外，**把无课白天真正变成可用学习时间**。
 *
 * 迁移只做两件事：
 * 1. 旧方案内置播种的短窗口行（id 形如 `1-a`…`7-c`）被新模板行替换 —— 只增不减，
 *    每天可排时间只会变多，不会变少；
 * 2. 用户自己设定的行（`window-3-0`、`rest-6` 或任何其它 id）原样保留：
 *    用户明确写下的"不可学习时段"和休息日都不会被自动扩掉。
 *
 * 迁移是幂等的：同样的输入重复执行得到同样的输出，不重复加行、不丢用户设置。
 * 迁移标记 [VERSION] 由集成者写进 `versions` 表，用于追溯这次模板升级。
 */
object AvailabilityTemplate {

    /** 迁移标记：由集成者写进 versions 表（`StudyPlanVersion.id`）。 */
    const val VERSION = "availability-template:v2"

    /** 新模板行的 id 前缀。 */
    const val TEMPLATE_ID_PREFIX = "default-v2-"

    /** 旧模板每天只有 180 分钟。 */
    const val LEGACY_DAILY_MINUTES = 180

    /** 旧方案内置播种行的 id 形如 `1-a` / `2-b` / `7-c`。 */
    private val LEGACY_ID = Regex("^[1-7]-[abc]$")

    /** 排序用：按星期几、开始时间、结束时间、id 排，保证输出稳定可复现。 */
    private val ORDER = compareBy<StudyAvailability>({ it.dayOfWeek }, { it.startMinute }, { it.endMinute }, { it.id })

    /** 旧方案内置播种的默认短窗口行（迁移时会被新模板替换）。 */
    fun isLegacySeeded(id: String): Boolean = LEGACY_ID.matches(id)

    /** 新模板行。 */
    fun isTemplate(id: String): Boolean = id.startsWith(TEMPLATE_ID_PREFIX)

    /**
     * 新默认模板（按星期几）。
     *
     * - 工作日（周一至周五）：08:00–12:00、13:30–17:30、19:00–22:30，合计 690 分钟；
     * - 周末（周六、周日）：08:30–12:00、13:00–17:30、19:00–23:00，合计 720 分钟。
     *
     * 吃饭、午休、晚餐与睡眠由这些空档承担；课程、换课缓冲和用户挡期由排程另外扣掉。
     * 模板里**不含任何整天休息的行**：默认不替用户决定休息日，休息日由用户明确标出。
     */
    fun defaults(): List<StudyAvailability> = (1..7).flatMap { day ->
        val windows = if (day <= 5) listOf(480 to 720, 810 to 1050, 1140 to 1350)
        else listOf(510 to 720, 780 to 1050, 1140 to 1380)
        windows.mapIndexed { index, (start, end) ->
            StudyAvailability("$TEMPLATE_ID_PREFIX$day-${'a' + index}", day, start, end)
        }
    }

    /** 默认模板里某一天的可学习分钟数。 */
    fun dailyMinutes(day: Int): Int =
        defaults().filter { it.dayOfWeek == day }.sumOf { it.endMinute - it.startMinute }

    /**
     * 迁移：返回迁移后**应当存在的全部可用时段行**。
     *
     * - 旧模板行（`1-a`…`7-c`）被新模板行替换；
     * - 用户自己设定的行原样保留（id、时段、rest 都不动），同一天可以与新模板并存；
     * - 已经是新模板的行不重复添加。
     *
     * 幂等：`migrate(migrate(x)) == migrate(x)`。
     * 当前库一行都没有时返回空列表（不替用户凭空塞一套时间）。
     */
    fun migrate(current: List<StudyAvailability>): List<StudyAvailability> {
        if (current.isEmpty()) return emptyList()
        val legacy = current.filter { isLegacySeeded(it.id) }
        if (legacy.isEmpty()) return current.sortedWith(ORDER)
        val legacyDays = legacy.map { it.dayOfWeek }.toSet()
        val kept = current.filterNot { isLegacySeeded(it.id) }
        val template = defaults().filter { it.dayOfWeek in legacyDays }
        return (kept + template).distinctBy { it.id }.sortedWith(ORDER)
    }

    /**
     * 把迁移结果写回数据库：只删除旧模板行，用户行一行不动，再写入需要新增或更新的行。
     *
     * 重复执行安全（幂等），可以在每次启动时调用。
     * 返回是否真的改动了数据。
     */
    suspend fun apply(dao: StudyDao, current: List<StudyAvailability>): Boolean {
        val desired = migrate(current)
        val legacy = current.filter { isLegacySeeded(it.id) }
        val before = current.associateBy { it.id }
        val toWrite = desired.filter { row -> before[row.id] != row }
        if (legacy.isEmpty() && toWrite.isEmpty()) return false
        legacy.forEach { dao.deleteAvailability(it.id) }
        if (toWrite.isNotEmpty()) dao.putAvailability(toWrite)
        return true
    }

    /**
     * 某一天合并相邻/重叠窗口后的可学习分钟数。
     *
     * 休息日返回 0：用户明确标的休息日当天不排学习。
     */
    fun mergedMinutes(rows: List<StudyAvailability>, day: Int): Int {
        val dayRows = rows.filter { it.dayOfWeek == day }
        if (dayRows.any { it.rest }) return 0
        return merge(dayRows.filterNot { it.rest }).sumOf { it.endMinute - it.startMinute }
    }

    /** 合并相邻或重叠的窗口，避免同一段时间被重复计时。 */
    private fun merge(rows: List<StudyAvailability>): List<StudyAvailability> {
        val sorted = rows.sortedWith(ORDER)
        val merged = mutableListOf<StudyAvailability>()
        for (row in sorted) {
            val last = merged.lastOrNull()
            if (last != null && last.endMinute >= row.startMinute) {
                merged[merged.size - 1] = last.copy(endMinute = maxOf(last.endMinute, row.endMinute))
            } else merged += row
        }
        return merged
    }
}
