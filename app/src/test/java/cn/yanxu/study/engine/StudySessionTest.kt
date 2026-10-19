package cn.yanxu.study.engine

import cn.yanxu.study.data.BreakSettings
import cn.yanxu.study.data.BreakSnooze
import org.junit.Assert.*
import org.junit.Test

class StudySessionTest {
    private val settings = BreakSettings(enabled = true, intervalMinutes = 45)

    @Test fun `timing without accessibility says guard is not effective`() {
        val status = focusStatus("t1", "t1", guardEnabled = false, guardRemainingMs = 0, messagingAllowed = true, seconds = 60, breakSettings = settings, snooze = null, now = 1000)
        assertTrue(status.sameTask)
        assertEquals("计时中", status.title)
        assertTrue(status.detail.contains("管控未生效"))
        assertEquals("去开启无障碍", status.action)
    }

    @Test fun `guard active is stated with remaining time`() {
        val status = focusStatus("t1", "t1", true, 30 * 60_000L, false, 60, settings, null, 1000)
        assertTrue(status.guardActive)
        assertTrue(status.detail.contains("剩余"))
        assertTrue(status.detail.contains("严格专注"))
    }

    @Test fun `another task timing offers a switch instead of double counting`() {
        val status = focusStatus("t2", "t1", true, 1000, true, 60, settings, null, 1000)
        assertFalse(status.sameTask)
        assertEquals("切换到这项任务", status.action)
        assertTrue(status.detail.contains("不会重复累计"))
    }

    @Test fun `no timer does not pretend the guard is study time`() {
        val status = focusStatus("t1", null, true, 30 * 60_000L, true, 0, settings, null, 1000)
        assertEquals("还未开始计时", status.title)
        assertTrue(status.detail.contains("不视为开始"))
    }

    @Test fun `break reminder fires after interval and respects snooze`() {
        val due = focusStatus("t1", "t1", true, 1000, true, 46 * 60, settings, null, now = 10_000)
        assertTrue(due.breakDue)
        val snoozed = focusStatus("t1", "t1", true, 1000, true, 46 * 60, settings,
            BreakSnooze("t1", remindAtSeconds = 47 * 60, at = 10_000), now = 10_000)
        assertFalse(snoozed.breakDue)
        val afterSnooze = focusStatus("t1", "t1", true, 1000, true, 48 * 60, settings,
            BreakSnooze("t1", remindAtSeconds = 47 * 60, at = 10_000), now = 10_000)
        assertFalse(afterSnooze.breakDue)
    }

    @Test fun `save failure is visible and session is not reset`() {
        val status = focusStatus("t1", "t1", false, 0, true, 120, settings, null, 1000, saveError = true)
        assertTrue(status.title.contains("保存暂时失败"))
        assertTrue(status.detail.contains("计时中"))
    }
}
