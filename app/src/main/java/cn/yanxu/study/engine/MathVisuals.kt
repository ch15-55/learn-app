package cn.yanxu.study.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * C35：高数图形辅助。只使用已核验的初等函数和公式，展示极限、割线/切线、积分累积；
 * 图是直观辅助，不冒充证明；不在无定义点画伪极限。
 */
object MathVisuals {
    enum class Function(val label: String) {
        SQUARE("y = x²"),
        SIN("y = sin x"),
        RECIPROCAL("y = 1/x")
    }

    fun value(kind: Function, x: Double): Double? = when (kind) {
        Function.SQUARE -> x * x
        Function.SIN -> sin(x)
        Function.RECIPROCAL -> if (abs(x) < 1e-9) null else 1.0 / x
    }

    /** 解析导数，不用数值猜。 */
    fun derivative(kind: Function, x: Double): Double? = when (kind) {
        Function.SQUARE -> 2 * x
        Function.SIN -> cos(x)
        Function.RECIPROCAL -> if (abs(x) < 1e-9) null else -1.0 / (x * x)
    }

    fun secantSlope(kind: Function, a: Double, h: Double): Double? {
        if (abs(h) < 1e-6) return null
        val fa = value(kind, a) ?: return null
        val fb = value(kind, a + h) ?: return null
        return (fb - fa) / h
    }

    fun tangentSlope(kind: Function, a: Double): Double? = derivative(kind, a)

    /** 中点黎曼和；只对有限个矩形求和，不用它宣称精确积分。 */
    fun riemannMidpoint(kind: Function, a: Double, b: Double, n: Int): Double? {
        if (n !in 1..2000 || b <= a) return null
        // 1/x 在跨过 0 的区间上不连续，不能直接做黎曼和。
        if (kind == Function.RECIPROCAL && a < 0 && b > 0) return null
        val dx = (b - a) / n
        var sum = 0.0
        for (i in 0 until n) {
            val mid = a + (i + 0.5) * dx
            sum += value(kind, mid) ?: return null
        }
        return sum * dx
    }

    /** 数值观察极限；遇到无定义或发散返回 null，并给出原因由 UI 说明。 */
    fun limit(kind: Function, a: Double, h: Double = 1e-4): Double? {
        val left = value(kind, a - h) ?: return null
        val right = value(kind, a + h) ?: return null
        if (!left.isFinite() || !right.isFinite() || abs(left - right) > 0.05) return null
        return (left + right) / 2
    }

    fun isDifferentiable(kind: Function, a: Double): Boolean = derivative(kind, a) != null

    /** 在给定窗口里取 y 的显示范围，保证有限且不过度拉伸。 */
    fun yWindow(kind: Function, xMin: Double, xMax: Double, samples: Int = 120): ClosedFloatingPointRange<Double> {
        val values = (0..samples).mapNotNull { i ->
            value(kind, xMin + (xMax - xMin) * i / samples)
        }.filter { it.isFinite() }
        if (values.isEmpty()) return -5.0..5.0
        val lo = values.min().coerceIn(-20.0, 20.0)
        val hi = values.max().coerceIn(-20.0, 20.0)
        return (lo - 0.5)..(hi + 0.5)
    }

    val examples = mapOf(
        Function.SQUARE to "在 x=1 处割线斜率随 h→0 趋近切线斜率 2；积分 ∫₀¹x²dx=1/3。",
        Function.SIN to "在 x=0 处切线斜率 cos0=1；∫₀^π sinx dx=2。",
        Function.RECIPROCAL to "x=0 处无定义；不要把它画成有限极限。"
    )
}
