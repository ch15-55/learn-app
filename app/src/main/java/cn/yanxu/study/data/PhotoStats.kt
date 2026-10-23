package cn.yanxu.study.data

import android.graphics.Bitmap
import androidx.core.graphics.scale
import cn.yanxu.study.engine.PhotoQualityCheck
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * C38：从已解码的位图计算可测的统计量，交给纯规则判断。
 * 只用于提示明显风险，不承诺检出所有模糊、缺边或方向问题。
 */
fun analyzePhoto(source: Bitmap): PhotoQuality {
    val longest = max(source.width, source.height)
    val scale = if (longest <= 320) 1f else 320f / longest
    val w = max(1, (source.width * scale).toInt())
    val h = max(1, (source.height * scale).toInt())
    val small = if (w == source.width && h == source.height) source else source.scale(w, h)
    val pixels = IntArray(w * h)
    small.getPixels(pixels, 0, w, 0, 0, w, h)
    if (small !== source) small.recycle()
    val lum = FloatArray(w * h)
    var mean = 0.0
    for (i in pixels.indices) {
        val p = pixels[i]
        val value = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
        lum[i] = value
        mean += value
    }
    mean /= lum.size.coerceAtLeast(1)
    var variance = 0.0
    for (value in lum) variance += (value - mean) * (value - mean)
    variance /= lum.size.coerceAtLeast(1)
    var laplacian = 0.0
    var count = 0
    for (y in 1 until h - 1) for (x in 1 until w - 1) {
        val i = y * w + x
        val lap = 4 * lum[i] - lum[i - 1] - lum[i + 1] - lum[i - w] - lum[i + w]
        laplacian += lap * lap
        count++
    }
    val sharpness = if (count == 0) 0.0 else laplacian / count
    var borderInk = 0
    var borderCount = 0
    fun border(x: Int, y: Int) {
        borderCount++
        if (lum[y * w + x] < mean - 25) borderInk++
    }
    for (x in 0 until w) { border(x, 0); border(x, h - 1) }
    for (y in 1 until h - 1) { border(0, y); border(w - 1, y) }
    val edgeRisk = borderCount > 0 && borderInk.toDouble() / borderCount > 0.16
    return PhotoQualityCheck.assess(source.width, source.height, sharpness, mean, sqrt(variance), edgeRisk)
}
