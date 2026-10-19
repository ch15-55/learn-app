package cn.yanxu.study.engine

import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.record

/**
 * C11：已学起点校准。用户按材料定位自报从哪一节开始；自报不等于客观掌握，
 * 只用于把后续排程的起点移到该节，不写 MasteryRecord，也不把整段标记完成。
 */
data class StartCalibration(
    val nodeId: String,
    val sectionIndex: Int,
    val level: Int,
    val locator: String = "",
    val objectiveEvidence: String = "",
    val note: String = "",
    val at: Long = System.currentTimeMillis()
) {
    val selfReported get() = true
}

val startLevels = listOf("没学过", "学过基础", "能做基础题", "能独立应用")

fun StudySnapshot.startCalibrations(): Map<String, Int> =
    record<List<StartCalibration>>("start-calibrations").orEmpty()
        .filter { it.level >= 2 && it.sectionIndex > 0 }
        .associate { it.nodeId to it.sectionIndex }

fun StudySnapshot.startCalibration(nodeId: String): StartCalibration? =
    record<List<StartCalibration>>("start-calibrations").orEmpty().lastOrNull { it.nodeId == nodeId }

/** 单元是否落在已校准起点之前；这些单元不再排入新学，但不标记完成。 */
fun calibrationSkips(sectionIndex: Int, calibratedStart: Int?): Boolean =
    calibratedStart != null && sectionIndex >= 0 && sectionIndex < calibratedStart
