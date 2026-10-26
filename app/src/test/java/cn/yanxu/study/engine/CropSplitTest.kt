package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class CropSplitTest {
    @Test fun `narrow valid crop survives serialization without rounding to an empty box`() {
        listOf(CropRect(0.1001f, 0f, 0.1002f, 1f), CropRect(0f, 0.5001f, 1f, 0.5002f)).forEach { rect ->
            assertEquals(rect, CropRect.parse(rect.serialize()))
        }
    }

    @Test fun `crop round trip is independent of the default locale`() {
        val previous = Locale.getDefault()
        try {
            val rect = CropRect(0.05f, 0.1f, 0.95f, 0.9f)
            listOf(Locale.US, Locale.GERMANY, Locale.FRANCE).forEach { locale ->
                Locale.setDefault(locale)
                assertEquals(locale.toString(), "0.050,0.100,0.950,0.900", rect.serialize())
                assertEquals(locale.toString(), rect, CropRect.parse(rect.serialize()))
            }
        } finally { Locale.setDefault(previous) }
    }

    @Test fun `crop parser rejects extra invalid fields rather than shifting coordinates`() {
        listOf("abc,0.05,0.1,0.95,0.9", "0.05,0.1,abc,0.95,0.9", "0.05,0.1,0.95,0.9,abc",
            "0.05,0.1,0.95,0.9,", "0.05,0.1,NaN,0.9", "0.05,0.1,Infinity,0.9").forEach { raw ->
            assertNull(raw, CropRect.parse(raw))
        }
        assertEquals(CropRect(0.05f, 0.1f, 0.95f, 0.9f), CropRect.parse(" 0.05, 0.1, 0.95, 0.9 "))
    }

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
