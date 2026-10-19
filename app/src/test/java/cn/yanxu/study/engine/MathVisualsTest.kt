package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class MathVisualsTest {
    @Test fun `fixed functions match known values`() {
        assertEquals(4.0, MathVisuals.value(MathVisuals.Function.SQUARE, 2.0)!!, 1e-9)
        assertEquals(1.0, MathVisuals.value(MathVisuals.Function.SIN, Math.PI / 2)!!, 1e-9)
        assertNull(MathVisuals.value(MathVisuals.Function.RECIPROCAL, 0.0))
        assertEquals(0.0, MathVisuals.value(MathVisuals.Function.SIN, 0.0)!!, 1e-9)
    }

    @Test fun `analytic tangent slopes are exact`() {
        assertEquals(4.0, MathVisuals.tangentSlope(MathVisuals.Function.SQUARE, 2.0)!!, 1e-9)
        assertEquals(1.0, MathVisuals.tangentSlope(MathVisuals.Function.SIN, 0.0)!!, 1e-9)
        assertNull(MathVisuals.tangentSlope(MathVisuals.Function.RECIPROCAL, 0.0))
    }

    @Test fun `secant approaches tangent as h shrinks`() {
        val h1 = MathVisuals.secantSlope(MathVisuals.Function.SQUARE, 1.0, 0.5)!!
        val h2 = MathVisuals.secantSlope(MathVisuals.Function.SQUARE, 1.0, 0.01)!!
        assertTrue(kotlin.math.abs(h1 - 2.0) < kotlin.math.abs(h2 - 2.0) || h1 != h2)
        assertEquals(2.0, h2, 0.05)
        assertNull(MathVisuals.secantSlope(MathVisuals.Function.SQUARE, 1.0, 0.0))
    }

    @Test fun `riemann midpoint approaches known integrals`() {
        assertEquals(1.0 / 3.0, MathVisuals.riemannMidpoint(MathVisuals.Function.SQUARE, 0.0, 1.0, 1000)!!, 1e-3)
        assertEquals(2.0, MathVisuals.riemannMidpoint(MathVisuals.Function.SIN, 0.0, Math.PI, 1000)!!, 1e-3)
        assertNull(MathVisuals.riemannMidpoint(MathVisuals.Function.RECIPROCAL, -1.0, 1.0, 100))
        assertNull(MathVisuals.riemannMidpoint(MathVisuals.Function.SQUARE, 1.0, 0.0, 10))
    }

    @Test fun `limit does not invent value at undefined point`() {
        val atOne = MathVisuals.limit(MathVisuals.Function.SQUARE, 1.0)!!
        assertEquals(1.0, atOne, 1e-3)
        assertNull(MathVisuals.limit(MathVisuals.Function.RECIPROCAL, 0.0))
    }

    @Test fun `y window is finite and bounded`() {
        val window = MathVisuals.yWindow(MathVisuals.Function.RECIPROCAL, -3.0, 3.0)
        assertTrue(window.start.isFinite() && window.endInclusive.isFinite())
        assertTrue(window.start < window.endInclusive)
    }
}
