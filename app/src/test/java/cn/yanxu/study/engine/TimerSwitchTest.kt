package cn.yanxu.study.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 计时切换的账本。服务先调用 [timerIntake]，再决定是否取消 ticker。
 * 落盘用的是正式的 [sessionSlices]，读回的是 [cn.yanxu.study.data.LearningSession]。
 * 已完成、已删除、已延期在 StudyTimerService.taskCheck 里都变成 [TimerTaskCheck.Ended]，这里不重复那次数据库读取。
 * 没有启动前台服务，也没有通知管理器。
 */
class TimerSwitchTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val start = Instant.parse("2026-10-22T12:00:00Z")

    private fun running(task: String, session: String) = TimerBook(task, session, 0, true, emptyList(), 0, null)

    @Test fun invalidTaskLeavesTheRunningSessionGrowingAcrossTwoFlushes() {
        var book = running("A", "sess-a")
        book = timerBookFlush(book, 4, start, zone, 10)
        book = timerBookFlush(book, 9, start, zone, 11)
        val before = book.rows.single()
        assertEquals("sess-a:2026-10-22", before.id)
        assertEquals("A", before.taskId)
        assertEquals(9L, before.seconds)
        val intake = timerIntake(false, "B", book.taskId, TimerTaskCheck.Ended, TimerTaskCheck.Runnable)
        assertTrue(intake is TimerIntake.Keep)
        assertEquals(TIMER_KEEP_NOTICE, (intake as TimerIntake.Keep).notice)
        book = applyTimerIntake(book, intake, "sess-b")
        book = timerBookFlush(book, 14, start, zone, 12)
        book = timerBookFlush(book, 21, start, zone, 13)
        assertEquals(1, book.rows.size)
        val row = book.rows.single()
        assertEquals("sess-a:2026-10-22", row.id)
        assertEquals("A", row.taskId)
        assertEquals(21L, row.seconds)
        assertEquals(13L, row.recordedAt)
        assertTrue(row.seconds > before.seconds)
        assertEquals("sess-a", book.sessionId)
        assertEquals("A", book.taskId)
        assertTrue(book.running)
        assertEquals(0, book.switches)
        assertEquals(TIMER_KEEP_NOTICE, book.notice)
    }

    @Test fun databaseMissDoesNotStopTheRunningSession() {
        var book = running("A", "sess-a")
        book = timerBookFlush(book, 6, start, zone, 1)
        val intake = timerIntake(false, "B", "A", TimerTaskCheck.Ended, TimerTaskCheck.Unchecked)
        assertTrue(intake is TimerIntake.Keep)
        book = applyTimerIntake(book, intake, "sess-b")
        book = timerBookFlush(book, 11, start, zone, 2)
        assertEquals("sess-a", book.sessionId)
        assertEquals(11L, book.rows.single().seconds)
        assertEquals("sess-a:2026-10-22", book.rows.single().id)
        assertEquals(TIMER_KEEP_NOTICE, book.notice)
    }

    @Test fun legalSwitchPersistsTheOldSessionOnce() {
        var book = running("A", "sess-a")
        book = timerBookFlush(book, 40, start, zone, 1)
        val intake = timerIntake(false, "B", "A", TimerTaskCheck.Runnable, TimerTaskCheck.Runnable)
        assertTrue(intake is TimerIntake.Begin)
        assertTrue((intake as TimerIntake.Begin).freshSession)
        book = applyTimerIntake(book, intake, "sess-b")
        assertEquals(1, book.switches)
        assertEquals("sess-b", book.sessionId)
        val kept = book.rows.single()
        assertEquals("sess-a:2026-10-22", kept.id)
        assertEquals("A", kept.taskId)
        assertEquals(40L, kept.seconds)
        book = timerBookFlush(book, 15, start, zone, 2)
        assertEquals(1, book.switches)
        val oldRow = book.rows.single { it.taskId == "A" }
        val newRow = book.rows.single { it.taskId == "B" }
        assertEquals(40L, oldRow.seconds)
        assertEquals("sess-a:2026-10-22", oldRow.id)
        assertEquals(15L, newRow.seconds)
        assertEquals("sess-b:2026-10-22", newRow.id)
        val repeat = timerIntake(false, "B", book.taskId, TimerTaskCheck.Runnable, TimerTaskCheck.Runnable)
        assertTrue(repeat is TimerIntake.Keep)
        book = applyTimerIntake(book, repeat, "sess-other")
        assertEquals(1, book.switches)
        assertEquals("sess-b", book.sessionId)
        assertEquals(40L, book.rows.single { it.taskId == "A" }.seconds)
    }

    @Test fun invalidStartWithoutASessionWritesNoLearningRow() {
        var book = TimerBook(null, null, 0, false, emptyList(), 0, null)
        val intake = timerIntake(false, "B", null, TimerTaskCheck.Ended, TimerTaskCheck.Ended)
        assertTrue(intake is TimerIntake.Halt)
        val halt = intake as TimerIntake.Halt
        assertEquals(TIMER_STOP_NOTICE, halt.notice)
        assertFalse(halt.flushFirst)
        book = applyTimerIntake(book, halt, "sess-b")
        book = timerBookFlush(book, 50, start, zone, 1)
        assertTrue(book.rows.isEmpty())
        assertFalse(book.running)
        assertNull(book.sessionId)
        assertNull(book.taskId)
        assertEquals(0L, book.elapsedSeconds)
        assertEquals(TIMER_STOP_NOTICE, book.notice)
    }

    @Test fun pauseKeepsTheWrittenRowAndReentryStartsANewSession() {
        var book = running("A", "sess-a")
        book = timerBookFlush(book, 25, start, zone, 1)
        val pause = timerIntake(true, "A", book.taskId, TimerTaskCheck.Unchecked, TimerTaskCheck.Runnable)
        assertTrue(pause is TimerIntake.Halt)
        assertTrue((pause as TimerIntake.Halt).flushFirst)
        assertNull(pause.notice)
        book = applyTimerIntake(book, pause, "ignored")
        book = timerBookFlush(book, 100, start, zone, 2)
        assertEquals(1, book.rows.size)
        assertEquals(25L, book.rows.single().seconds)
        assertEquals("sess-a:2026-10-22", book.rows.single().id)
        assertEquals("A", book.rows.single().taskId)
        assertFalse(book.running)
        val again = timerIntake(false, "A", null, TimerTaskCheck.Runnable, TimerTaskCheck.Ended)
        assertTrue(again is TimerIntake.Begin)
        assertTrue((again as TimerIntake.Begin).freshSession)
        book = applyTimerIntake(book, again, "sess-a2")
        book = timerBookFlush(book, 8, start, zone, 3)
        assertEquals(25L, book.rows.single { it.id == "sess-a:2026-10-22" }.seconds)
        assertEquals(8L, book.rows.single { it.id == "sess-a2:2026-10-22" }.seconds)
        assertEquals("A", book.rows.single { it.id == "sess-a2:2026-10-22" }.taskId)
        assertEquals("sess-a2", book.sessionId)
        assertEquals(1, book.switches)
    }

    @Test fun repeatedFlushAcrossMidnightReplacesBothDayRows() {
        val crossing = Instant.parse("2026-10-22T15:50:00Z")
        var book = running("A", "sess-a")
        book = timerBookFlush(book, 600, crossing, zone, 1)
        assertEquals(listOf("sess-a:2026-10-22"), book.rows.map { it.id })
        assertEquals(600L, book.rows.single().seconds)
        book = timerBookFlush(book, 1200, crossing, zone, 2)
        val expectedIds = listOf("sess-a:2026-10-22", "sess-a:2026-10-23")
        assertEquals(expectedIds, book.rows.map { it.id })
        assertEquals(listOf(600L, 600L), book.rows.map { it.seconds })
        book = timerBookFlush(book, 1200, crossing, zone, 3)
        assertEquals(expectedIds, book.rows.map { it.id })
        assertEquals(listOf(600L, 600L), book.rows.map { it.seconds })
        assertEquals(1200L, book.rows.sumOf { it.seconds })
        assertTrue(book.rows.all { it.taskId == "A" && it.recordedAt == 3L })
        assertEquals("A", book.taskId)
        assertEquals("sess-a", book.sessionId)
        assertEquals(1200L, book.elapsedSeconds)
        assertEquals(0, book.switches)
        assertTrue(book.running)
    }
}
