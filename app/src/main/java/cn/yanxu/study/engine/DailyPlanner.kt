package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate

/**
 * 未开启学习方案时的近程生成器。
 *
 * 2026-10-21：与 [GentlePlanner] 共用同一套高强度双主线日结构（见 [IntensiveDayPlan]）。
 * 旧的"先 C++ 后 408、整线替代 408"和按科目配额切碎时间的两条路径都已取消：
 * 现在每天英语先保底 30 分钟实质学习，数学日与 408 日逐日交替，
 * 当天另一条主线的每一支都排到，目标分钟按真实可排容量的 90% 给。
 */
internal object DailyPlanner {
    fun generate(s: StudySnapshot, from: LocalDate, days: Int, notBeforeMinute: Int, asOfDate: LocalDate): GeneratedPlan =
        IntensiveDayPlan.generate(s, from, days, notBeforeMinute, asOfDate)
}
