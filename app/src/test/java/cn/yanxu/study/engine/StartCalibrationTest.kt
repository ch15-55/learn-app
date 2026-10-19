package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class StartCalibrationTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private val node = SyllabusNode("math-001", "math", "", "极限", "", "", "", "", 0, "", "", 1)

    @Test fun `calibration map only accepts self reported levels at section two or later`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            versions = listOf(rec("start-calibrations", listOf(
                StartCalibration("math-001", 2, 1),
                StartCalibration("math-001", 2, 3)
            )))
        )
        assertEquals(mapOf("math-001" to 2), s.startCalibrations())
        assertEquals(3, s.startCalibration("math-001")?.level)
    }

    @Test fun `zero section or low level does not move the start`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            versions = listOf(rec("start-calibrations", listOf(
                StartCalibration("math-001", 0, 3),
                StartCalibration("math-001", 3, 0)
            )))
        )
        assertTrue(s.startCalibrations().isEmpty())
    }

    @Test fun `skips only earlier sections and never the calibrated one`() {
        assertTrue(calibrationSkips(0, 2))
        assertTrue(calibrationSkips(1, 2))
        assertFalse(calibrationSkips(2, 2))
        assertFalse(calibrationSkips(3, 2))
        assertFalse(calibrationSkips(0, null))
        assertFalse(calibrationSkips(-1, 2))
    }

    @Test fun `calibration remains self reported`() {
        val c = StartCalibration("math-001", 2, 3, "书 p10", "暂无客观掌握")
        assertTrue(c.selfReported)
        assertTrue(c.objectiveEvidence.contains("暂无"))
    }
}
