package cn.yanxu.study.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import cn.yanxu.study.engine.MathVisuals
import kotlin.math.abs
import kotlin.math.min

/** C35：高数直观图。函数和公式是固定的已验证集合；图只帮助理解，不冒充证明。 */
@Composable
fun MathVisualPanel() {
    var function by rememberSaveable { mutableIntStateOf(0) }
    var mode by rememberSaveable { mutableIntStateOf(1) }
    var a by rememberSaveable { mutableFloatStateOf(1f) }
    var h by rememberSaveable { mutableFloatStateOf(0.8f) }
    var n by rememberSaveable { mutableIntStateOf(20) }
    var b by rememberSaveable { mutableFloatStateOf(2f) }
    val kind = MathVisuals.Function.entries[function]
    val xMin = -3.0
    val xMax = 3.0
    val yRange = remember(function) { MathVisuals.yWindow(kind, xMin, xMax) }
    val curveColor = MaterialTheme.colorScheme.primary
    val secantColor = MaterialTheme.colorScheme.tertiary
    val tangentColor = MaterialTheme.colorScheme.error
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    SurfaceCard {
        Text("高数直观图", style = MaterialTheme.typography.titleMedium)
        Text("极限、割线/切线、积分累积的直观演示；函数固定为已验证的 x²、sin x、1/x，不联网、不读你的题干。", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MathVisuals.Function.entries.forEachIndexed { i, f ->
                FilterChip(function == i, { function = i }, label = { Text(f.label) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("看极限", "割线 / 切线", "积分累积").forEachIndexed { i, label ->
                FilterChip(mode == i, { mode = i }, label = { Text(label) })
            }
        }
        Text("x = ${"%.2f".format(a)}", style = MaterialTheme.typography.labelLarge)
        Slider(a, { a = it }, valueRange = -2f..2f)
        when (mode) {
            0 -> {
                val lim = MathVisuals.limit(kind, a.toDouble())
                if (lim == null) Text("在这个点附近无定义、发散或左右不一致：图中不画伪极限。", color = MaterialTheme.colorScheme.error)
                else Text("数值观察：x → ${"%.2f".format(a)} 时，函数值趋近 ${"%.4f".format(lim)}。这只是数值观察，不是证明。", style = MaterialTheme.typography.bodyMedium)
            }
            1 -> {
                Text("h = ${"%.2f".format(h)}", style = MaterialTheme.typography.labelLarge)
                Slider(h, { h = it }, valueRange = 0.05f..2f)
                val secant = MathVisuals.secantSlope(kind, a.toDouble(), h.toDouble())
                val tangent = MathVisuals.tangentSlope(kind, a.toDouble())
                if (secant == null || tangent == null) Text("在这个点无法定义割线或切线。", color = MaterialTheme.colorScheme.error)
                else Text("割线斜率 ${"%.4f".format(secant)} · 切线斜率 ${"%.4f".format(tangent)}。h 越小，割线越接近切线。", style = MaterialTheme.typography.bodyMedium)
            }
            else -> {
                Text("区间 [${"%.2f".format(a)}, ${"%.2f".format(b)}] · 矩形数 $n", style = MaterialTheme.typography.labelLarge)
                Slider(b, { b = it }, valueRange = (a + 0.2f)..3f)
                Slider(n.toFloat(), { n = it.toInt() }, valueRange = 1f..100f, steps = 98)
                val sum = MathVisuals.riemannMidpoint(kind, a.toDouble(), b.toDouble(), n)
                if (sum == null) Text("这个区间里有未定义点，不能直接做黎曼和。", color = MaterialTheme.colorScheme.error)
                else Text("中点黎曼和 ≈ ${"%.4f".format(sum)}（$n 个矩形）。矩形越多越接近积分，但这里不宣称精确值。", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(240.dp)) {
            val w = size.width
            val hgt = size.height
            val pad = 24f
            fun sx(x: Double) = pad + ((x - xMin) / (xMax - xMin) * (w - 2 * pad)).toFloat()
            fun sy(y: Double): Float {
                val lo = yRange.start
                val hi = yRange.endInclusive
                val clamped = y.coerceIn(lo, hi)
                return (hgt - pad - ((clamped - lo) / (hi - lo) * (hgt - 2 * pad))).toFloat()
            }
            drawLine(axisColor, Offset(pad, sy(0.0)), Offset(w - pad, sy(0.0)), 1.5f)
            drawLine(axisColor, Offset(sx(0.0), pad), Offset(sx(0.0), hgt - pad), 1.5f)
            // 积分矩形
            if (mode == 2) {
                val left = min(a, b).toDouble(); val right = maxOf(a, b).toDouble()
                val dx = (right - left) / n
                for (i in 0 until n) {
                    val mid = left + (i + 0.5) * dx
                    val y = MathVisuals.value(kind, mid) ?: continue
                    if (!y.isFinite()) continue
                    val x0 = sx(left + i * dx); val x1 = sx(left + (i + 1) * dx)
                    val y0 = sy(0.0); val y1 = sy(y)
                    drawRect(
                        color = curveColor.copy(alpha = 0.18f),
                        topLeft = Offset(x0, min(y0, y1)),
                        size = androidx.compose.ui.geometry.Size(abs(x1 - x0), abs(y1 - y0))
                    )
                }
            }
            // 曲线
            val path = Path()
            var started = false
            val samples = 400
            for (i in 0..samples) {
                val x = xMin + (xMax - xMin) * i / samples
                val y = MathVisuals.value(kind, x)
                if (y == null || !y.isFinite()) { started = false; continue }
                val px = sx(x); val py = sy(y)
                if (!started) { path.moveTo(px, py); started = true } else path.lineTo(px, py)
            }
            drawPath(path, curveColor, style = Stroke(width = 3f))
            // 割线/切线
            if (mode == 1) {
                val fa = MathVisuals.value(kind, a.toDouble())
                val secant = MathVisuals.secantSlope(kind, a.toDouble(), h.toDouble())
                val tangent = MathVisuals.tangentSlope(kind, a.toDouble())
                if (fa != null && fa.isFinite()) {
                    if (secant != null) {
                        drawLine(secantColor, Offset(sx(a - 1.0), sy(fa - secant)), Offset(sx(a + 1.0), sy(fa + secant)), 3f)
                        drawCircle(secantColor, 5f, Offset(sx(a.toDouble()), sy(fa)))
                        val fb = MathVisuals.value(kind, a + h.toDouble())
                        if (fb != null && fb.isFinite()) drawCircle(secantColor, 5f, Offset(sx(a + h.toDouble()), sy(fb)))
                    }
                    if (tangent != null) {
                        drawLine(tangentColor, Offset(sx(a - 1.0), sy(fa - tangent)), Offset(sx(a + 1.0), sy(fa + tangent)), 2f)
                        drawCircle(tangentColor, 4f, Offset(sx(a.toDouble()), sy(fa)))
                    }
                }
            }
        }
        Text("图只使用固定函数和公式做直观演示，不读取你的题目条件，也不能代替证明或答案。", style = MaterialTheme.typography.labelSmall)
        Text(MathVisuals.examples[kind].orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
