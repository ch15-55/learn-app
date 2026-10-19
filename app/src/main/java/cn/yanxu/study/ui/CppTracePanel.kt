package cn.yanxu.study.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import cn.yanxu.study.engine.CppTrace
import cn.yanxu.study.engine.CppTracer

/** C27：限定片段内的 C++ 逐步追踪；看到变量/循环/调用/引用指针，不冒充完整调试器。 */
@Composable
fun CppTracePanel() {
    var example by rememberSaveable { mutableIntStateOf(0) }
    var n by rememberSaveable { mutableIntStateOf(5) }
    var value by rememberSaveable { mutableIntStateOf(7) }
    val trace: CppTrace = remember(example, n, value) {
        runCatching {
            when (example) {
                0 -> CppTracer.forSum(n)
                1 -> CppTracer.valueInc(value)
                2 -> CppTracer.referenceInc(value)
                3 -> CppTracer.pointerWrite(value, 7)
                4 -> CppTracer.recursionSum(n.coerceAtMost(8))
                5 -> CppTracer.arraySum(listOf(2, 4, 6))
                else -> CppTracer.arrayOutOfBounds(listOf(2, 4, 6), 3)
            }
        }.getOrElse { e -> CppTrace("无法追踪", "", emptyList(), "—", e.message ?: "参数超出限定范围") }
    }
    SurfaceCard {
        Text("C++ 逐步追踪", style = MaterialTheme.typography.titleMedium)
        Text("只执行下面这组固定短片段，展示变量、循环、调用、引用和指针。不是完整 C++ 解释器，也不会执行任意代码。", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("循环求和", "值传递", "引用传递", "指针写入", "递归", "数组", "越界").forEachIndexed { i, label ->
                FilterChip(example == i, { example = i }, label = { Text(label) })
            }
        }
        if (example == 0 || example == 4) {
            Text("n = $n", style = MaterialTheme.typography.labelLarge)
            Slider(n.toFloat(), { n = it.toInt() }, valueRange = 0f..8f)
        }
        if (example in 1..3) {
            Text("a = $value", style = MaterialTheme.typography.labelLarge)
            Slider(value.toFloat(), { value = it.toInt() }, valueRange = 0f..20f)
        }
        if (trace.code.isNotBlank()) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.small) {
                Text(trace.code, Modifier.padding(10.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!trace.safe) {
            Text(trace.undefinedBehavior, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Text("这里不给出“运行结果”，因为未定义行为没有可移植的确定值。", style = MaterialTheme.typography.labelSmall)
        } else {
            Text("预期输出：${trace.expected}", style = MaterialTheme.typography.titleSmall)
            Text(trace.note, style = MaterialTheme.typography.bodySmall)
            trace.steps.forEach { step ->
                Text("第${step.line}行 · ${step.text}", style = MaterialTheme.typography.bodySmall)
                if (step.variables.isNotEmpty()) {
                    Text(step.variables.entries.joinToString("  ") { "${it.key}=${it.value}" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (step.output.isNotBlank()) Text("输出：${step.output}", style = MaterialTheme.typography.labelSmall)
            }
        }
        Text("追踪由本地确定性规则生成，不用模型猜测执行过程；只覆盖这里列出的片段。", style = MaterialTheme.typography.labelSmall)
    }
}
