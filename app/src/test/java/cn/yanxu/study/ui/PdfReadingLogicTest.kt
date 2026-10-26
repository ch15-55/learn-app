package cn.yanxu.study.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 离线 PDF 阅读的纯逻辑用例：页码规范化、缩放与偏移边界、资料位置编解码。
 *
 * 这些只覆盖“算得对不对”，不替代设备上的渲染与手势断言。
 */
class PdfReadingLogicTest {

    @Test
    fun 空页码给出明确提示且不跳转() {
        val parsed = parsePageInput("", 100)
        assertNull(parsed.page)
        assertNotNull(parsed.error)
    }

    @Test
    fun 零与负数页码被拒绝() {
        assertNull(parsePageInput("0", 100).page)
        assertNull(parsePageInput("-3", 100).page)
        assertNotNull(parsePageInput("0", 100).error)
    }

    @Test
    fun 超过总页数的请求被拒绝且不破坏当前页() {
        val parsed = parsePageInput("101", 100)
        assertNull(parsed.page)
        assertTrue(parsed.error!!.contains("101"))
    }

    @Test
    fun 超长数字被拒绝() {
        assertNull(parsePageInput("1234567", 100).page)
        assertNotNull(parsePageInput("1234567", 100).error)
    }

    @Test
    fun 合法页码原样通过() {
        assertEquals(1, parsePageInput("1", 100).page)
        assertEquals(42, parsePageInput(" 42 ", 100).page)
        assertEquals(100, parsePageInput("100", 100).page)
    }

    @Test
    fun 缩放被限制在适宽到四倍之间() {
        assertEquals(PDF_MIN_ZOOM, clampZoom(0.2f), 0.0001f)
        assertEquals(PDF_MAX_ZOOM, clampZoom(9f), 0.0001f)
        assertEquals(1.5f, clampZoom(1.5f), 0.0001f)
    }

    @Test
    fun 页面比视区小时偏移固定为零() {
        assertEquals(0f, clampOffset(-500f, 800f, 1000), 0.0001f)
        assertEquals(0f, clampOffset(500f, 800f, 1000), 0.0001f)
    }

    @Test
    fun 偏移不能拖出页面也不能拖进整屏空白() {
        // 内容 2000、视区 1000：合法范围是 -1000..0。
        assertEquals(0f, clampOffset(0f, 2000f, 1000), 0.0001f)
        assertEquals(-1000f, clampOffset(-1000f, 2000f, 1000), 0.0001f)
        assertEquals(-1000f, clampOffset(-9999f, 2000f, 1000), 0.0001f)
        assertEquals(0f, clampOffset(9999f, 2000f, 1000), 0.0001f)
    }

    @Test
    fun 缩放围绕手势中心而不是跳到角落() {
        // 视区中心 500。放大前中心处的内容坐标是 500；放大 2 倍后它必须还在中心。
        val before = 500f
        val next = zoomOffsetAround(offset = 0f, centroid = 500f, oldZoom = 1f, newZoom = 2f, pan = 0f)
        // 屏幕坐标 = 内容坐标 × 缩放 + 偏移 ⇒ 内容坐标 = (屏幕 - 偏移) / 缩放
        assertEquals(before, (500f - next) / 2f, 0.001f)
        // 也就是说：偏移必须变成 -500，而不是 0（0 就等于把内容顶回左上角，跳到了无关角落）。
        assertEquals(-500f, next, 0.001f)
    }

    @Test
    fun 缩放叠加拖动时同时考虑平移量() {
        val next = zoomOffsetAround(offset = -100f, centroid = 500f, oldZoom = 2f, newZoom = 4f, pan = 30f)
        // 缩放前中心处的内容坐标 = (500 - (-100)) / 2 = 300
        // 缩放并拖动 30px 后，同一个内容点应落在 500 + 30 = 530 处
        assertEquals((500f + 100f) / 2f, (530f - next) / 4f, 0.001f)
    }

    @Test
    fun 阅读位置可以原样编解码() {
        val state = PdfViewerState(page = 37, zoom = 1.5f, offsetX = -12f, offsetY = -340f)
        val decoded = decodeViewerState(encodeViewerState(state))
        assertNotNull(decoded)
        assertEquals(state, decoded)
    }

    @Test
    fun 坏的阅读位置记录被当作没有记录() {
        assertNull(decodeViewerState(null))
        assertNull(decodeViewerState(""))
        assertNull(decodeViewerState("12"))
        assertNull(decodeViewerState("a|b|c|d"))
        assertNull(decodeViewerState("0|1|0|0"))
    }

    @Test
    fun 非有限数与溢出数不能恢复为阅读位置() {
        val invalidValues = listOf("NaN", "Infinity", "-Infinity", "1e1000", "-1e1000")
        val accepted = (1..3).flatMap { field ->
            invalidValues.mapNotNull { value ->
                val parts = mutableListOf("2", "1.5", "-12", "-340")
                parts[field] = value
                val raw = parts.joinToString("|")
                raw.takeIf { decodeViewerState(it) != null }
            }
        }
        assertEquals("15 种无效记录都必须拒绝", emptyList<String>(), accepted)
    }

    @Test
    fun 有限缩放越界仍规范化且保留页码和偏移() {
        assertEquals(PdfViewerState(2, PDF_MIN_ZOOM, -12f, -340f), decodeViewerState("2|0.5|-12|-340"))
        assertEquals(PdfViewerState(2, PDF_MAX_ZOOM, -12f, -340f), decodeViewerState("2|9|-12|-340"))
    }
}
