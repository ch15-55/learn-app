package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class HardwareVisualsTest {
    @Test fun `direct mapped cache splits address bits and counts hits`() {
        val result = simulateDirectMappedCache(CacheConfig(32, 1024, 64, listOf(0x0, 0x0, 0x40)))
        assertEquals(22, result.tagBits)
        assertEquals(4, result.indexBits)
        assertEquals(6, result.offsetBits)
        assertEquals(1, result.hits)
        assertEquals(2, result.misses)
        assertEquals(0, result.steps[0].index)
        assertEquals(1, result.steps[2].index)
    }

    @Test fun `same index different tag conflicts and evicts`() {
        val result = simulateDirectMappedCache(CacheConfig(32, 1024, 64, listOf(0x0, 0x400)))
        assertEquals(0, result.hits)
        assertEquals(0, result.steps[1].index)
        assertEquals(0L, result.steps[1].evictedTag)
        assertFalse(result.steps[1].hit)
    }

    @Test fun `cache rejects non power of two and too large addresses`() {
        assertTrue(runCatching { simulateDirectMappedCache(CacheConfig(32, 1000, 64, listOf(0))) }.isFailure)
        assertTrue(runCatching { simulateDirectMappedCache(CacheConfig(8, 1024, 64, listOf(0))) }.isFailure)
        assertTrue(runCatching { simulateDirectMappedCache(CacheConfig(32, 1024, 64, listOf(1L shl 40))) }.isFailure)
    }

    @Test fun `tcp ip framing counts per-segment headers`() {
        val small = planPacket(100, 1500)
        assertEquals(1460, small.mss)
        assertEquals(1, small.segments)
        assertEquals(154, small.frameBytes)
        val large = planPacket(2000, 1500)
        assertEquals(2, large.segments)
        assertEquals(2000 + 2 * 54, large.frameBytes)
        assertTrue(large.overheadRatio > 0.04)
    }

    @Test fun `packet parameters are bounded`() {
        assertTrue(runCatching { planPacket(0, 1500) }.isFailure)
        assertTrue(runCatching { planPacket(100, 40) }.isFailure)
        assertTrue(runCatching { planPacket(100, 20) }.isFailure)
    }

    @Test fun `ideal pipeline cycles are n plus four`() {
        assertEquals(0, idealPipelineCycles(0))
        assertEquals(5, idealPipelineCycles(1))
        assertEquals(14, idealPipelineCycles(10))
        assertEquals(5, pipelineStages.size)
    }
}
