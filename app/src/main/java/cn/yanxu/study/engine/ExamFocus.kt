package cn.yanxu.study.engine

import cn.yanxu.study.data.CourseSchedule
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.record

/**
 * 2026-10-21 用户最新排程口径：**默认按「每天没有课」全力考研**。
 *
 * 这条口径覆盖此前「不影响正常上课」「课程冲突必须为零」的排程要求，写在代码里而不是说明里：
 * - 默认值就是"忽略课程占用"，不是新增一个默认关闭的开关；
 * - 记录写在已有的 `versions` 辅助表里，随备份一起导出，重启、重新生成、19 点实时顺延、
 *   手工重排、AI 计划预览/执行与可完成性校验都读同一份，不会出现首页按无课排、确认时又被课程拦回去；
 * - 设置里保留一个简洁的「避开上课时间」入口，用户自己切回去，切完不会被下次启动改回来。
 *
 * **只忽略学校课程，不碰真实个人约束**：睡眠、吃饭、休息由可用时间窗口承担，个人挡期写在同一张
 * 课表里（`category` 以「临时挡期」开头），两种模式下都继续挡；用户明确设置的休息日、任务间隔、
 * 正在计时的任务占用同样照旧。课表数据本身原样保留、可查看，不删除、不清空、不改坏原始导入。
 */
data class ExamFocus(val ignoreCourses: Boolean = ExamFocusMode.DEFAULT_IGNORE_COURSES)

object ExamFocusMode {
    /** 持久化记录键。写入 `versions` 辅助表，随备份导出与恢复。 */
    const val RECORD = "exam-focus-mode:v1"

    /**
     * 新装与无记录时的默认口径：**忽略课程占用**。
     *
     * 用户明确要求「不能只新增一个默认关闭的开关」，所以默认值就是新规则本身；
     * 真要回到避让模式，由用户在设置里显式切换并写进记录。
     */
    const val DEFAULT_IGNORE_COURSES = true

    /** 已保存的口径；没有记录时按 [DEFAULT_IGNORE_COURSES]。 */
    fun focus(s: StudySnapshot): ExamFocus = s.record<ExamFocus>(RECORD) ?: ExamFocus()

    fun ignoresCourses(s: StudySnapshot): Boolean = focus(s).ignoreCourses

    /**
     * 这条占用在当前模式下是否继续挡排程。
     *
     * 学校课程（大学课程 / 导入课表）在忽略模式下不再挡；个人挡期不是课程，任何模式都照挡。
     */
    fun occupies(s: StudySnapshot, course: CourseSchedule): Boolean =
        !ignoresCourses(s) || isPersonalBlock(course)

    /** 用户单独设的挡期：写在课表表里，但不属于"上课"。 */
    fun isPersonalBlock(course: CourseSchedule): Boolean =
        course.category.startsWith(BLOCK_CATEGORY_PREFIX) || course.id.startsWith(BLOCK_ID_PREFIX)

    const val BLOCK_CATEGORY_PREFIX = "临时挡期"
    const val BLOCK_ID_PREFIX = "block:"

    /** 设置页与提示里用的一句话说明，两种模式共用同一句口径。 */
    fun description(ignores: Boolean): String = if (ignores)
        "当前按「每天没有课」全力考研：不再扣学校课程与课前课后缓冲。个人挡期、休息日、可用时间窗口照旧生效。"
    else
        "当前避开上课时间：学习安排会扣掉学校课程与课前课后 15 分钟缓冲。"
}
