package cn.yanxu.study.ui

/**
 * 离线 PDF 阅读的纯逻辑：页码规范化、缩放与偏移边界、阅读位置的编解码。
 *
 * 这些函数不碰 Android 与 Compose，可以单独验证，
 * 设备测试再验证真实的渲染、位置与手势。
 */

/** 适宽（100%）与最大放大比例。 */
internal const val PDF_MIN_ZOOM = 1f
internal const val PDF_MAX_ZOOM = 4f

/** 页码输入的解析结果。page 为 null 表示不跳转；error 为空表示输入本身没问题。 */
internal data class PageInput(val page: Int?, val error: String?)

/** 纯逻辑：把用户输入的页码解析成合法页码；total<=0 表示总页数还不知道。 */
internal fun parsePageInput(raw: String, total: Int): PageInput {
    val text = raw.trim()
    if (text.isEmpty()) return PageInput(null, "请输入要跳转的页码")
    if (text.length > 6) return PageInput(null, "页码最多 6 位，请重新输入")
    if (text.any { !it.isDigit() }) return PageInput(null, "页码只能是数字，请重新输入")
    val value = text.toIntOrNull() ?: return PageInput(null, "页码格式不对，请重新输入")
    if (value < 1) return PageInput(null, "页码从第 1 页开始")
    if (total > 0 && value > total) return PageInput(null, "这份资料共 $total 页，没有第 $value 页")
    return PageInput(value, null)
}

/** 纯逻辑：缩放比例限制在适宽到 4 倍之间。 */
internal fun clampZoom(value: Float): Float = value.coerceIn(PDF_MIN_ZOOM, PDF_MAX_ZOOM)

/**
 * 纯逻辑：把偏移限制在页面范围内。
 * 页面比视区小（例如横向页）时固定为 0；页面比视区大时只能在“露出右边/底边”的范围内移动，
 * 不会拖进整屏空白，也不会把页面拖出视区。
 */
internal fun clampOffset(offset: Float, contentSize: Float, viewportSize: Int): Float {
    if (viewportSize <= 0) return 0f
    if (contentSize <= viewportSize) return 0f
    return offset.coerceIn(-(contentSize - viewportSize), 0f)
}

/**
 * 纯逻辑：缩放后的新偏移。
 *
 * 屏幕坐标 = 内容坐标 × 缩放 + 偏移，所以要让手势中心下的那个内容点原地不动：
 * 新偏移 = (旧偏移 − 手势中心) × 缩放比 + 手势中心 + 手势平移。
 */
internal fun zoomOffsetAround(
    offset: Float,
    centroid: Float,
    oldZoom: Float,
    newZoom: Float,
    pan: Float
): Float {
    if (oldZoom <= 0f) return offset + pan
    val scale = newZoom / oldZoom
    return (offset - centroid) * scale + centroid + pan
}

/** 阅读视区：页码、缩放与拖动偏移。 */
data class PdfViewerState(
    val page: Int = 1,
    val zoom: Float = PDF_MIN_ZOOM,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

/**
 * 纯逻辑：阅读位置的持久化编码。
 * 一条记录只描述一份资料在一个知识点下的阅读位置，换资料不会串。
 */
internal fun encodeViewerState(state: PdfViewerState): String =
    "${state.page}|${state.zoom}|${state.offsetX}|${state.offsetY}"

/** 纯逻辑：解析持久化的阅读位置；坏数据当作没有记录，不影响当前页。 */
internal fun decodeViewerState(raw: String?): PdfViewerState? {
    val parts = raw?.split('|') ?: return null
    if (parts.size != 4) return null
    val page = parts[0].toIntOrNull() ?: return null
    if (page < 1) return null
    val zoom = parts[1].toFloatOrNull() ?: return null
    val offsetX = parts[2].toFloatOrNull() ?: return null
    val offsetY = parts[3].toFloatOrNull() ?: return null
    if (!zoom.isFinite() || !offsetX.isFinite() || !offsetY.isFinite()) return null
    return PdfViewerState(page, clampZoom(zoom), offsetX, offsetY)
}

