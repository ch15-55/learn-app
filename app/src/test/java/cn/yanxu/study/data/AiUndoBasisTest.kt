package cn.yanxu.study.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiUndoBasisTest {
    @Test fun shardsRoundTripChineseText() {
        val before = "甲".repeat(AiUndoBasis.SHARD_CHARS + 20)
        val after = "乙".repeat(50)
        assertTrue(AiUndoBasis.fits(before, after))
        val payload = AiUndoBasis.encode(before, after)
        val parts = AiUndoBasis.split(payload)
        assertTrue(parts.size >= 2)
        val back = AiUndoBasis.decode(AiUndoBasis.join(parts))
        assertEquals(before, back.before)
        assertEquals(after, back.after)
        assertEquals(AiUndoBasis.sha256(payload), AiUndoBasis.sha256(AiUndoBasis.join(parts)))
    }

    @Test fun oversizedBasisDoesNotFit() {
        val old = AiUndoBasis.hardCapBytes
        try {
            AiUndoBasis.hardCapBytes = 64
            assertFalse(AiUndoBasis.fits("甲".repeat(80), "乙".repeat(80)))
        } finally {
            AiUndoBasis.hardCapBytes = old
        }
    }
}
