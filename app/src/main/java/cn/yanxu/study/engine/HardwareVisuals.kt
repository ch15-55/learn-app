package cn.yanxu.study.engine

/**
 * C31：计组/计网过程图解。只对明确参数做确定性计算：直接映射 Cache、TCP/IP 封装、理想五段流水线。
 * 数值与时序由公式算出，范围写清楚；不是完整模拟器，也不猜题目里没有的条件。
 */
data class CacheConfig(
    val addressBits: Int = 32,
    val cacheBytes: Int = 1024,
    val blockBytes: Int = 64,
    val addresses: List<Long> = emptyList()
)

data class CacheStep(
    val address: Long,
    val tag: Long,
    val index: Int,
    val offset: Int,
    val hit: Boolean,
    val evictedTag: Long? = null
)

data class CacheResult(
    val tagBits: Int,
    val indexBits: Int,
    val offsetBits: Int,
    val steps: List<CacheStep>,
    val hits: Int,
    val misses: Int,
    val finalTags: Map<Int, Long>
) {
    val hitRate: Double get() = if (steps.isEmpty()) 0.0 else hits.toDouble() / steps.size
}

fun simulateDirectMappedCache(config: CacheConfig): CacheResult {
    require(config.addressBits in 4..64) { "地址位数请限定在 4–64" }
    require(config.cacheBytes > 0 && config.blockBytes > 0) { "容量和块大小必须为正" }
    require(Integer.bitCount(config.cacheBytes) == 1 && Integer.bitCount(config.blockBytes) == 1) { "容量和块大小必须是 2 的幂" }
    require(config.cacheBytes % config.blockBytes == 0) { "容量必须能被块大小整除" }
    val blocks = config.cacheBytes / config.blockBytes
    require(Integer.bitCount(blocks) == 1) { "块数必须是 2 的幂" }
    val indexBits = Integer.numberOfTrailingZeros(blocks)
    val offsetBits = Integer.numberOfTrailingZeros(config.blockBytes)
    require(indexBits + offsetBits < config.addressBits) { "地址位数不足以容纳 tag/index/offset" }
    require(config.addresses.size in 1..64) { "地址序列请限定在 1–64 个" }
    config.addresses.forEach {
        require(it >= 0 && it < (1L shl config.addressBits)) { "地址 $it 超出 ${config.addressBits} 位范围" }
    }
    val tagBits = config.addressBits - indexBits - offsetBits
    val cache = mutableMapOf<Int, Long>()
    val steps = mutableListOf<CacheStep>()
    var hits = 0
    var misses = 0
    config.addresses.forEach { address ->
        val tag = address ushr (indexBits + offsetBits)
        val index = ((address ushr offsetBits) and ((1L shl indexBits) - 1).toLong()).toInt()
        val offset = (address and ((1L shl offsetBits) - 1)).toInt()
        val old = cache[index]
        val hit = old == tag
        if (hit) hits++ else {
            misses++
            cache[index] = tag
        }
        steps += CacheStep(address, tag, index, offset, hit, if (!hit && old != null) old else null)
    }
    return CacheResult(tagBits, indexBits, offsetBits, steps, hits, misses, cache.toMap())
}

data class PacketPlan(
    val payloadBytes: Int,
    val mtu: Int,
    val tcpHeader: Int = 20,
    val ipHeader: Int = 20,
    val ethernetHeader: Int = 14
) {
    val mss: Int get() = mtu - tcpHeader - ipHeader
    val segments: Int get() = if (payloadBytes <= 0) 0 else (payloadBytes + mss - 1) / mss
    val headersBytes: Int get() = segments * (tcpHeader + ipHeader + ethernetHeader)
    val frameBytes: Int get() = payloadBytes + headersBytes
    val overheadRatio: Double get() = if (frameBytes == 0) 0.0 else headersBytes.toDouble() / frameBytes
}

fun planPacket(payloadBytes: Int, mtu: Int): PacketPlan {
    require(payloadBytes in 1..10_000_000) { "载荷请限定在 1 B–10 MB" }
    require(mtu in 68..9000) { "MTU 请限定在 68–9000" }
    require(mtu > 40) { "MTU 必须大于 TCP+IP 头" }
    return PacketPlan(payloadBytes, mtu)
}

/** 理想五段流水线：无结构/数据/控制冒险，n 条指令共 n+4 个周期。 */
fun idealPipelineCycles(instructions: Int): Int {
    require(instructions in 0..10_000) { "指令数请限定在 0–10000" }
    return if (instructions == 0) 0 else instructions + 4
}

val pipelineStages = listOf("取指 IF", "译码 ID", "执行 EX", "访存 MEM", "写回 WB")
