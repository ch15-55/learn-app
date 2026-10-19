package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.StartCalibration
import cn.yanxu.study.engine.startLevels
import java.time.LocalDate

/** C11：保存自报起点并重排；只移动后续起点，不写掌握、不把前面标完成。 */
suspend fun Repository.saveStartCalibration(
    nodeId: String,
    sectionIndex: Int,
    level: Int,
    locator: String,
    objectiveEvidence: String,
    note: String
) = db.withTransaction {
    require(level in startLevels.indices) { "起点级别不合法" }
    require(sectionIndex >= 0) { "起点小节不合法" }
    val s = snapshot()
    val list = s.record<List<StartCalibration>>("start-calibrations").orEmpty()
        .filter { it.nodeId != nodeId } + StartCalibration(nodeId, sectionIndex, level, locator, objectiveEvidence, note)
    putRecord("start-calibrations", list)
    plan(LocalDate.now(), recalculate = true)
    appendOperation("start-calibration", nodeId, "自报起点：第${sectionIndex + 1}节，级别 $level，不写掌握")
    Unit
}
