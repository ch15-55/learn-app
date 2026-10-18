package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * 计时与跨天切片的独立测试。此前没有任何覆盖，而它决定"同一晚的学习算哪天"。
 * 日期按本地时区归属，跨午夜必须切成两段，不能把 23:50 的 20 分钟全记到第二天。
 */
class SessionClockTest {
    private val zone=ZoneId.of("Asia/Shanghai")

    private fun instant(date:LocalDate,hour:Int,minute:Int)=date.atTime(hour,minute).atZone(zone).toInstant()

    @Test fun sessionCrossingMidnightIsSplitByLocalDate() {
        val start=instant(LocalDate.of(2026,10,18),23,50)
        val slices=sessionSlices("s1","t1",start,20*60,zone,123L)
        assertEquals(2,slices.size)
        assertEquals("2026-10-18",slices[0].date)
        assertEquals(600,slices[0].seconds)
        assertEquals("2026-10-19",slices[1].date)
        assertEquals(600,slices[1].seconds)
        assertEquals(listOf("s1:2026-10-18","s1:2026-10-19"),slices.map{it.id})
        assertEquals(20*60,slices.sumOf{it.seconds})
        assertTrue(slices.all{it.taskId=="t1" && it.recordedAt==123L})
    }

    @Test fun fullDaySessionSplitsIntoTwoEqualHalves() {
        val slices=sessionSlices("s","t",instant(LocalDate.of(2026,10,18),12,0),86_400,zone,1L)
        assertEquals(2,slices.size)
        assertEquals(43_200,slices[0].seconds)
        assertEquals(43_200,slices[1].seconds)
        assertEquals(86_400,slices.sumOf{it.seconds})
    }

    @Test fun sessionInsideOneDayStaysOneSlice() {
        val slices=sessionSlices("s","t",instant(LocalDate.of(2026,10,18),9,0),1500,zone,1L)
        assertEquals(1,slices.size)
        assertEquals("2026-10-18",slices.single().date)
        assertEquals(1500,slices.single().seconds)
    }

    @Test fun zeroLengthSessionProducesNoSlices() {
        assertTrue(sessionSlices("s","t",instant(LocalDate.of(2026,10,18),9,0),0,zone,1L).isEmpty())
    }

    @Test(expected=IllegalArgumentException::class)
    fun sessionLongerThanADayIsRejected() {
        sessionSlices("s","t",instant(LocalDate.of(2026,10,18),9,0),86_401,zone,1L)
    }

    @Test fun timerAnchorOnlyTrustsTheSameBootAndASaneAnchor() {
        assertTrue(timerAnchorValid(5,5,0,100))
        assertTrue(timerAnchorValid(5,5,100,100))
        assertFalse("重启后单调时钟不再可比",timerAnchorValid(5,6,50,100))
        assertFalse("锚点不能晚于已过去的时间",timerAnchorValid(5,5,101,100))
        assertFalse(timerAnchorValid(5,5,-1,100))
        assertFalse(timerAnchorValid(-1,5,50,100))
    }
}
