package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class CppTraceTest {
    @Test fun `for loop trace accumulates exactly`() {
        val trace = CppTracer.forSum(5)
        assertEquals("15", trace.expected)
        assertEquals("15", trace.steps.last().output)
        assertTrue(trace.steps.any { it.variables["i"] == "3" && it.variables["sum"] == "6" })
        assertTrue(trace.safe)
    }

    @Test fun `value and reference passing differ`() {
        val value = CppTracer.valueInc(3)
        val reference = CppTracer.referenceInc(3)
        assertEquals("3", value.expected)
        assertEquals("4", reference.expected)
        assertTrue(reference.steps.any { it.variables["x→a"] == "4" })
    }

    @Test fun `pointer trace writes through address`() {
        val trace = CppTracer.pointerWrite(3, 7)
        assertEquals("7", trace.expected)
        assertTrue(trace.steps.any { it.variables["p"] == "&a" })
        assertTrue(trace.note.contains("空指针"))
    }

    @Test fun `recursion trace sums and expands to base case`() {
        assertEquals("6", CppTracer.recursionSum(3).expected)
        assertTrue(CppTracer.recursionSum(3).steps.any { it.text.contains("sum(0)") })
        assertEquals("0", CppTracer.recursionSum(0).expected)
    }

    @Test fun `negative recursion is undefined not a fake result`() {
        val trace = CppTracer.recursionSum(-1)
        assertFalse(trace.safe)
        assertTrue(trace.undefinedBehavior.contains("n<0"))
        assertTrue(trace.steps.isEmpty())
    }

    @Test fun `array bounds are refused instead of guessed`() {
        val trace = CppTracer.arrayOutOfBounds(listOf(2, 4, 6), 3)
        assertFalse(trace.safe)
        assertEquals("未定义", trace.expected)
        assertTrue(trace.undefinedBehavior.contains("0…2"))
    }

    @Test fun `array sum trace uses only legal indices`() {
        val trace = CppTracer.arraySum(listOf(2, 4, 6))
        assertEquals("12", trace.expected)
        assertTrue(trace.steps.all { (it.variables["i"]?.toIntOrNull() ?: -1) in 0..2 })
    }
}
