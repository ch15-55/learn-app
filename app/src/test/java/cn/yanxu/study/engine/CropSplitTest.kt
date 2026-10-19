package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class CropSplitTest {
    @Test fun `valid crop round trips and keeps bounds`() {
        val rect = CropRect(0.1f, 0.2f, 0.8f, 0.9f)
        val raw = rect.serialize()
        val back = CropRect.parse(raw)!!
        assertEquals(rect.left, back.left, 0.001f)
        assertEquals(rect.bottom, back.bottom, 0.001f)
    }

    @Test fun `invalid or empty crop is rejected instead of silently applied`() {
        assertNull(CropRect.parse(""))
        assertNull(CropRect.parse("0.5,0.5"))
        assertNull(CropRect.parse("0.8,0.1,0.2,0.9"))
        assertNull(CropRect.parse("abc,0,1,1"))
        assertTrue(runCatching { CropRect(0f, 0f, 0f, 1f) }.isFailure)
    }

    @Test fun `crop stays inside normalized image`() {
        val rect = CropRect(0f, 0f, 1f, 1f)
        assertEquals("0.000,0.000,1.000,1.000", rect.serialize())
    }
}
