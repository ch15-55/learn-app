package cn.yanxu.study.engine

import cn.yanxu.study.data.StudyPlanVersion
import cn.yanxu.study.data.StudySnapshot

/**
 * 旧课程避让用例的显式模式声明。
 *
 * 2026-10-21 第零节起，排程默认口径是「每天没有课」（[ExamFocusMode.DEFAULT_IGNORE_COURSES]），
 * 课程不再挡排程。**旧的课程避让用例不作废、不改断言**，而是显式钉在「避开上课时间」模式下继续验证；
 * 新口径另有一组对照断言（见 [ScheduleExamFocusTest]）。
 *
 * 这样两种口径各有明确归属：任何一条"必须避开课程"的断言，都必须写明自己跑的是哪种口径，
 * 不会被默认值悄悄改掉。
 */
fun StudySnapshot.pinAvoidCourses(): StudySnapshot = copy(
    versions = versions.filterNot { it.id == ExamFocusMode.RECORD } +
        StudyPlanVersion(ExamFocusMode.RECORD, 0, Planner.RULE_VERSION,
            com.google.gson.Gson().toJson(ExamFocus(false)))
)

/** 显式钉在「忽略课程占用」模式下（默认口径，写出来是为了让用例自证口径）。 */
fun StudySnapshot.pinIgnoreCourses(): StudySnapshot = copy(
    versions = versions.filterNot { it.id == ExamFocusMode.RECORD } +
        StudyPlanVersion(ExamFocusMode.RECORD, 0, Planner.RULE_VERSION,
            com.google.gson.Gson().toJson(ExamFocus(true)))
)
