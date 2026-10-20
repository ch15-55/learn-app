package cn.yanxu.study.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.engine.CacheConfig
import cn.yanxu.study.engine.CacheResult
import cn.yanxu.study.engine.PacketPlan
import cn.yanxu.study.engine.idealPipelineCycles
import cn.yanxu.study.engine.pipelineStages
import cn.yanxu.study.engine.planPacket
import cn.yanxu.study.engine.simulateDirectMappedCache

/** C31：计组/计网过程图解。只在用户给出参数后计算，先看输入，按“生成过程”才出现解答相关图。 */
@Composable
fun HardwareVisualPanel(onUsed: () -> Unit = {}) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var cacheKb by rememberSaveable { mutableIntStateOf(1) }
    var blockBytes by rememberSaveable { mutableIntStateOf(64) }
    var seq by rememberSaveable { mutableStateOf("0x0, 0x40, 0x400, 0x440") }
    var cacheResult by remember { mutableStateOf<CacheResult?>(null) }
    var cacheError by remember { mutableStateOf("") }
    var payload by rememberSaveable { mutableStateOf("100") }
    var mtu by rememberSaveable { mutableIntStateOf(1500) }
    var packet by remember { mutableStateOf<PacketPlan?>(null) }
    var packetError by remember { mutableStateOf("") }
    var instructions by rememberSaveable { mutableIntStateOf(10) }
    var showPipeline by remember { mutableStateOf(false) }
    SurfaceCard {
        Text("计组 / 计网过程图解", style = MaterialTheme.typography.titleMedium)
        Text("直接映射 Cache、TCP/IP 封装、理想五段流水线；数值由公式算出，范围写清楚。不读取题目图片，不猜条件。", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Cache", "报文封装", "流水线").forEachIndexed { i, label ->
                FilterChip(mode == i, { mode = i; cacheResult = null; packet = null; showPipeline = false }, label = { Text(label) })
            }
        }
        when (mode) {
            0 -> {
                Text("直接映射 Cache", style = MaterialTheme.typography.labelLarge)
                Text("容量", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 4, 8).forEach { kb ->
                        FilterChip(cacheKb == kb, { cacheKb = kb; cacheResult = null }, label = { Text("${kb}KB") })
                    }
                }
                Text("块大小", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(16, 32, 64, 128).forEach { b ->
                        FilterChip(blockBytes == b, { blockBytes = b; cacheResult = null }, label = { Text("${b}B") })
                    }
                }
                Field("地址序列（十六进制，逗号分隔）", seq, { seq = it; cacheResult = null })
                Button({
                    cacheError = ""
                    runCatching {
                        val addresses = seq.split(',', ' ', '\n').filter { it.isNotBlank() }.map { raw ->
                            val text = raw.trim().removePrefix("0x").removePrefix("0X")
                            text.toLong(16)
                        }
                        simulateDirectMappedCache(CacheConfig(32, cacheKb * 1024, blockBytes, addresses))
                    }.onSuccess { cacheResult = it; onUsed() }.onFailure { cacheError = it.message ?: "参数无法计算" }
                }) { Text("生成 Cache 过程") }
                if (cacheError.isNotBlank()) Text(cacheError, color = MaterialTheme.colorScheme.error)
                cacheResult?.let { r ->
                    Text("tag ${r.tagBits} 位 · index ${r.indexBits} 位 · offset ${r.offsetBits} 位 · 命中 ${r.hits}/${r.steps.size}（${"%.0f".format(r.hitRate * 100)}%）", style = MaterialTheme.typography.bodyMedium)
                    r.steps.forEach { step ->
                        Text(
                            "0x${step.address.toString(16)} → tag=${step.tag} index=${step.index} offset=${step.offset} · ${if (step.hit) "命中" else "缺失"}" +
                                (step.evictedTag?.let { "（替换旧 tag=$it）" } ?: ""),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text("最终 Cache：", style = MaterialTheme.typography.labelLarge)
                    r.finalTags.toSortedMap().forEach { (index, tag) -> Text("index $index → tag $tag", style = MaterialTheme.typography.bodySmall) }
                    Text("只模拟直接映射；不含多路组相联、替换策略、预取和写策略。", style = MaterialTheme.typography.labelSmall)
                }
            }
            1 -> {
                Text("TCP/IP 封装", style = MaterialTheme.typography.labelLarge)
                Field("应用层载荷（字节）", payload, { payload = it; packet = null })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(576, 1500, 9000).forEach { m ->
                        FilterChip(mtu == m, { mtu = m; packet = null }, label = { Text("MTU $m") })
                    }
                }
                Button({
                    packetError = ""
                    runCatching { planPacket(payload.toInt(), mtu) }
                        .onSuccess { packet = it; onUsed() }.onFailure { packetError = it.message ?: "参数无法计算" }
                }) { Text("生成封装过程") }
                if (packetError.isNotBlank()) Text(packetError, color = MaterialTheme.colorScheme.error)
                packet?.let { p ->
                    Text("MSS = ${p.mss} B · 需要 ${p.segments} 个 TCP 段", style = MaterialTheme.typography.bodyMedium)
                    p.let {
                        Text("应用数据 ${it.payloadBytes} B", style = MaterialTheme.typography.bodySmall)
                        Text("+ TCP 头 ${it.tcpHeader} B × ${it.segments}", style = MaterialTheme.typography.bodySmall)
                        Text("+ IP 头 ${it.ipHeader} B × ${it.segments}", style = MaterialTheme.typography.bodySmall)
                        Text("+ 以太网头 ${it.ethernetHeader} B × ${it.segments}", style = MaterialTheme.typography.bodySmall)
                        Text("= 帧总字节 ${it.frameBytes} B · 头部开销 ${"%.1f".format(it.overheadRatio * 100)}%", style = MaterialTheme.typography.titleSmall)
                    }
                    Text("按 TCP MSS 分段后逐段加 IP/以太网头计算；不含选项字段、VLAN、IP 分片与重传。", style = MaterialTheme.typography.labelSmall)
                }
            }
            else -> {
                Text("理想五段流水线", style = MaterialTheme.typography.labelLarge)
                Text(pipelineStages.joinToString(" → "), style = MaterialTheme.typography.bodyMedium)
                Text("指令数 = $instructions", style = MaterialTheme.typography.labelLarge)
                Slider(instructions.toFloat(), { instructions = it.toInt(); showPipeline = false }, valueRange = 1f..20f)
                Button({ showPipeline = true; onUsed() }) { Text("生成时序") }
                if (showPipeline) {
                    val cycles = idealPipelineCycles(instructions)
                    Text("理想周期数 = $instructions + 4 = $cycles", style = MaterialTheme.typography.titleSmall)
                    Text("第 1 条指令在第 5 周期写回；之后每周期完成一条。", style = MaterialTheme.typography.bodySmall)
                    Text("这里没有计入结构冒险、数据冒险、控制冒险、停顿或旁路；真实流水线会更长。", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text("图解只对上面列出的参数和公式负责，不替代教材推导，也不猜测未给出的题目条件。", style = MaterialTheme.typography.labelSmall)
    }
}
