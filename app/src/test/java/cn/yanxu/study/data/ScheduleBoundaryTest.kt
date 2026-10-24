package cn.yanxu.study.data

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleBoundaryTest {
    private val now=LocalDateTime.of(2026,10,22,10,0)
    @Test fun originalSlotTriggersAfterItsMinuteRatherThanSkippingTheWholeDay() {
        val s=StudySnapshot(assignments=listOf(TaskAssignment("a","task","2026-10-22",630,660)))
        assertEquals(now.withHour(10).withMinute(31),nextScheduleBoundary(s,now,420))
        assertEquals(now.withHour(11),nextScheduleBoundary(s,now.withMinute(45),420))
    }
    @Test fun windowsAndDayBoundaryRemainRealInputs() {
        val s=StudySnapshot(availability=listOf(StudyAvailability("window",4,640,700)))
        assertEquals(now.withMinute(40),nextScheduleBoundary(s,now,420))
        assertEquals(now.toLocalDate().plusDays(1).atStartOfDay(),nextScheduleBoundary(s,now.withHour(23),420))
    }
    @Test fun rolloverBoundaryIsNotCachedAcrossTheMorningCutoff() {
        val early=now.withHour(6)
        assertEquals(now.withHour(7),nextScheduleBoundary(StudySnapshot(),early,420))
    }
    @Test fun snapshotIndexDoesNotLeakBetweenCopiesAndKeepsFirstMatch() {
        val first=StudyPlanVersion("same",1,1,"first")
        val s=StudySnapshot(versions=listOf(first,first.copy(description="second")))
        assertEquals("first",s.versionIndex["same"]!!.description)
        val json=com.google.gson.Gson().toJson(s)
        org.junit.Assert.assertFalse(json.contains("versionIndex"))
        assertEquals("first",com.google.gson.Gson().fromJson(json,StudySnapshot::class.java).versionIndex["same"]!!.description)
        assertEquals("changed",s.copy(versions=listOf(first.copy(description="changed"))).versionIndex["same"]!!.description)
        assertEquals("first",s.versionIndex["same"]!!.description)
    }
}
