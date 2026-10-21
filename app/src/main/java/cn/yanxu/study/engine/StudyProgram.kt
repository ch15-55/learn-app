package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import java.time.LocalDate

/**
 * 学习方案设置。
 *
 * 旧版本用 `initialMinutes / dailyStep / ceilingMinutes` 做"25 分钟起步、每天加 2 分钟、封顶 180 分钟"的
 * 渐进排程。用户最新要求是从第一天直接采用较重强度、**不再阶梯上涨**，因此这三个字段现在只作为
 * **旧配置的兼容读取字段**保留：活动排程不再按它们排程，也不会因为历史备份里是旧值就保存失败或回退到渐进策略。
 *
 * 当天的目标专注分钟由 [IntensiveSchedule] 按真实可排容量计算（课程、换课缓冲、用户挡期、
 * 正常作息都先扣掉），不再有 180 分钟封顶。
 */
data class StudyProgram(
    val enabled: Boolean = true,
    val startDate: String,
    /** 旧字段：仅兼容读取，活动排程不再使用。 */
    val initialMinutes: Int = 25,
    /** 旧字段：仅兼容读取，活动排程不再使用。 */
    val dailyStep: Int = 2,
    /** 旧字段：仅兼容读取，活动排程不再使用（旧值 180 不再是封顶）。 */
    val ceilingMinutes: Int = 180
) {
    fun validate() {
        LocalDate.parse(startDate)
        // 旧备份里可能出现 dailyStep=0、ceilingMinutes=0 之类的值，读得进来就算合法，不能因此保存失败。
        require(initialMinutes in 0..600) { "起步时长超出范围" }
        require(dailyStep in 0..60) { "每日增幅超出范围" }
        require(ceilingMinutes in 0..600) { "每日上限超出范围" }
    }

    /**
     * 当天目标专注分钟：按真实可排容量的 90% 计算。
     *
     * `asOf` 只为兼容旧调用保留；渐进策略已经取消，日期不影响结果。
     */
    fun minutes(s: StudySnapshot, date: LocalDate, asOf: LocalDate = LocalDate.now()): Int =
        IntensiveSchedule.targetMinutes(s, date)

    companion object {
        const val ID = "study-program:semester-2026:v1"
        fun from(s: StudySnapshot): StudyProgram? = s.versions.firstOrNull { it.id == ID }
            ?.let { v -> runCatching { Gson().fromJson(v.description, StudyProgram::class.java).also { it.validate() } }.getOrNull() }
    }
}
