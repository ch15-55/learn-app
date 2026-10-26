package cn.yanxu.study.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * 本机离线 PDF 阅读器。
 *
 * 对外承诺（组件内行为，测试按此断言）：
 * - 100% 就是“适宽”：页面宽度铺满可视宽度，高度按原始比例；长页可以拖到底部，不裁掉页尾。
 * - 缩放围绕手势中心，不跳到无关角落；拖动被限制在页面范围内，不会拖进整屏空白。
 * - 翻页清掉上一页的偏移，新页从可见位置开始，不会被旧偏移藏起来。
 * - 页码只接受 1..总页数；非法输入给出明确提示，并且不动当前页。
 * - 对外回报的页码一定是真正渲染出来的页码（越界请求先被规范化）。
 * - 视区由调用方按资料身份持有：换资料、旋转、重建后的表现是明确可预期的。
 *
 * 纯逻辑（页码规范化、缩放与偏移边界、位置编解码）在 [PdfReadingLogic.kt]。
 */

/** 渲染分辨率：够看清正文，又不会因为一屏大图把内存吃光。 */
private const val RENDER_MAX_WIDTH = 1200
private const val RENDER_MAX_HEIGHT = 2400

/** 视区存档：旋转或重建后回到原来的页码、缩放与偏移。 */
internal val pdfViewerStateSaver: Saver<PdfViewerState, Any> = listSaver(
    save = { listOf(it.page, it.zoom, it.offsetX, it.offsetY) },
    restore = {
        PdfViewerState(
            page = it[0] as Int,
            zoom = it[1] as Float,
            offsetX = it[2] as Float,
            offsetY = it[3] as Float
        )
    }
)

/** 多份资料的视区存档：每份资料各自一份，互不继承。 */
internal val pdfViewerStatesSaver: Saver<Map<String, PdfViewerState>, Any> = listSaver(
    save = { map -> map.flatMap { (id, s) -> listOf(id, s.page, s.zoom, s.offsetX, s.offsetY) } },
    restore = { list ->
        val out = HashMap<String, PdfViewerState>()
        var i = 0
        while (i + 4 < list.size) {
            out[list[i] as String] = PdfViewerState(
                page = list[i + 1] as Int,
                zoom = list[i + 2] as Float,
                offsetX = list[i + 3] as Float,
                offsetY = list[i + 4] as Float
            )
            i += 5
        }
        out
    }
)

private data class RenderedPage(
    val bitmap: Bitmap,
    val count: Int,
    val page: Int
)

private sealed interface RenderState {
    data object Loading : RenderState
    data class Ready(val value: RenderedPage) : RenderState
    data class Failed(val message: String) : RenderState
}

/**
 * 渲染一页。IO 线程执行；文件描述符与 PdfRenderer 一定关闭。
 * 失败时给出可理解的中文原因，调用方据此显示错误而不是假装成功。
 */
private suspend fun renderPdfPage(file: File, requested: Int): RenderedPage = withContext(Dispatchers.IO) {
    if (!file.isFile) throw IllegalStateException("这份资料的文件不在本机，无法打开")
    if (file.length() <= 0L) throw IllegalStateException("这份资料的文件是空的，无法打开")
    // PdfRenderer 自己会关掉这个描述符，不能再交给 use 二次关闭（会抛异常）。
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    try {
        PdfRenderer(descriptor).use { pdf ->
            if (pdf.pageCount <= 0) throw IllegalStateException("这份资料里没有可读的页面")
            val index = (requested - 1).coerceIn(0, pdf.pageCount - 1)
            pdf.openPage(index).use { source ->
                // 保持原始长宽比：长页按高度收缩，不把内容压扁，也不裁掉页尾。
                val scale = minOf(
                    RENDER_MAX_WIDTH.toDouble() / source.width.toDouble(),
                    RENDER_MAX_HEIGHT.toDouble() / source.height.toDouble()
                ).coerceAtLeast(0.01)
                val width = (source.width * scale).toInt().coerceAtLeast(1)
                val height = (source.height * scale).toInt().coerceAtLeast(1)
                // PdfRenderer 只接受 ARGB_8888；用 RGB_565 会直接抛 "Unsupported pixel format"。
                val bitmap = createBitmap(width, height)
                bitmap.eraseColor(AndroidColor.WHITE)
                source.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                RenderedPage(bitmap, pdf.pageCount, index + 1)
            }
        }
    } catch (e: IllegalStateException) {
        throw e
    } catch (e: Throwable) {
        throw IllegalStateException("这份资料打不开（文件可能已损坏），可以返回讲解继续学习")
    } finally {
        // PdfRenderer 正常会关掉描述符；这里只补关一次，且不因为重复关闭而掩盖真实错误。
        runCatching { descriptor.close() }
    }
}

/**
 * 本机 PDF 阅读器。
 *
 * @param file 要读的 PDF。
 * @param materialId 资料身份：不同资料的阅读状态互不继承。
 * @param initialState 打开时的视区（页码、缩放、偏移），由调用方按资料身份保存。
 * @param onStateChanged 视区变化时回报，供调用方保存（换资料、旋转后据此恢复）。
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PdfMaterialDialog(
    file: File,
    materialId: String,
    initialState: PdfViewerState,
    close: () -> Unit,
    onStateChanged: (PdfViewerState) -> Unit = {},
    title: String = "计网原资料 · 离线PDF"
) {
    // 视区在对话框内维护（手势时逐帧更新，不会被重组延迟拖慢），
    // 同时回报给调用方按资料身份保存；换资料时整块重建，不继承上一份的状态。
    var view by rememberSaveable(materialId, stateSaver = pdfViewerStateSaver) { mutableStateOf(initialState) }
    var jumpInput by remember { mutableStateOf("") }
    var jumpError by remember { mutableStateOf<String?>(null) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var render by remember { mutableStateOf<RenderState>(RenderState.Loading) }
    val latestView = rememberUpdatedState(view)
    val latestFile = rememberUpdatedState(file)

    // 渲染在 IO 线程；换页或换资料后，迟到的旧结果不写回。
    LaunchedEffect(file, view.page) {
        render = RenderState.Loading
        val next = try {
            RenderState.Ready(renderPdfPage(file, view.page))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RenderState.Failed(e.message ?: "这一页无法读取")
        }
        // 迟到的结果必须同时对得上页码和文件，否则会覆盖当前资料/页面。
        if (latestView.value.page == view.page && latestFile.value.absolutePath == file.absolutePath) render = next
    }

    val ready = (render as? RenderState.Ready)?.value
    // 越界请求先被规范化，再回报；不会把没渲染过的页码写进阅读进度。
    LaunchedEffect(ready?.page) {
        val shown = ready?.page ?: return@LaunchedEffect
        if (shown != view.page) {
            val updated = view.copy(page = shown)
            view = updated
            onStateChanged(updated)
        }
    }
    // 不再显示的位图及时回收；正在显示的那一张不回收，避免画出已释放的位图。
    DisposableEffect(ready?.bitmap) {
        val bitmap = ready?.bitmap
        onDispose { if (bitmap != null && !bitmap.isRecycled) bitmap.recycle() }
    }

    val density = LocalDensity.current

    // 关闭时先把当前视区交出去：调用方当场落盘，
    // 免得“刚翻到某页就退出”把位置丢掉。
    val closeWithState: () -> Unit = {
        onStateChanged(view)
        close()
    }

    Dialog(if (render is RenderState.Ready) closeWithState else close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding()
                    .padding(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(if (render is RenderState.Ready) closeWithState else close) { Text("返回讲解") }
                }
                when (val current = render) {
                    is RenderState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    is RenderState.Failed -> Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(current.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("pdf-error"))
                        Text("可以返回讲解与例题继续学习；这份资料暂时读不了。", style = MaterialTheme.typography.bodySmall)
                        TextButton(close) { Text("返回讲解") }
                    }
                    is RenderState.Ready -> {
                        val rendered = current.value
                        val total = rendered.count
                        // 适宽基准：页面宽度铺满视区，高度按原始比例。
                        val baseWidth = viewport.width.toFloat().coerceAtLeast(1f)
                        val baseHeight = if (rendered.bitmap.width > 0) {
                            baseWidth * rendered.bitmap.height / rendered.bitmap.width
                        } else {
                            baseWidth
                        }
                        fun clampOffsets(zoom: Float, tx: Float, ty: Float): Pair<Float, Float> =
                            clampOffset(tx, baseWidth * zoom, viewport.width) to
                                clampOffset(ty, baseHeight * zoom, viewport.height)
                        fun commit(next: PdfViewerState) {
                            view = next
                            onStateChanged(next)
                        }
                        LaunchedEffect(rendered.bitmap, viewport, view.zoom) {
                            if (viewport.width <= 0 || viewport.height <= 0) return@LaunchedEffect
                            val (cx, cy) = clampOffsets(view.zoom, view.offsetX, view.offsetY)
                            val next = view.copy(offsetX = cx, offsetY = cy)
                            if (next != view) commit(next)
                        }
                        fun goTo(target: Int) {
                            // 换页时清掉旧偏移：新页从看得见的位置开始。
                            commit(view.copy(page = target, offsetX = 0f, offsetY = 0f))
                        }
                        // 翻页与缩放放在一个可换行的行里：2 倍字号或窄屏时按钮换行，
                        // 不会被横向滚动挤出可操作区，也不会把按钮压成零高。
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TextButton(
                                { goTo((rendered.page - 1).coerceAtLeast(1)) },
                                enabled = rendered.page > 1,
                                modifier = Modifier.widthIn(min = 64.dp)
                            ) { Text("上一页", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            Text("${rendered.page} / $total", Modifier.padding(horizontal = 4.dp), maxLines = 1)
                            TextButton(
                                { goTo((rendered.page + 1).coerceAtMost(total)) },
                                enabled = rendered.page < total,
                                modifier = Modifier.widthIn(min = 64.dp)
                            ) { Text("下一页", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            OutlinedTextField(
                                jumpInput,
                                { jumpInput = it.filter { ch -> ch.isDigit() }.take(12); jumpError = null },
                                Modifier.width(88.dp).testTag("pdf-page-input"),
                                label = { Text("页码") },
                                singleLine = true,
                                isError = jumpError != null,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                                )
                            )
                            TextButton(
                                {
                                    val parsed = parsePageInput(jumpInput, total)
                                    if (parsed.page == null) {
                                        jumpError = parsed.error
                                    } else {
                                        jumpError = null
                                        goTo(parsed.page)
                                    }
                                },
                                modifier = Modifier.widthIn(min = 64.dp)
                            ) { Text("跳转", maxLines = 1, softWrap = false) }
                            TextButton(
                                {
                                    val old = view.zoom
                                    val next = clampZoom(old - 0.25f)
                                    val (cx, cy) = if (next <= 1.01f) 0f to 0f
                                    else {
                                        val center = viewport.width / 2f
                                        val tx = zoomOffsetAround(view.offsetX, center, old, next, 0f)
                                        clampOffsets(next, tx, view.offsetY)
                                    }
                                    commit(view.copy(zoom = next, offsetX = cx, offsetY = cy))
                                },
                                modifier = Modifier.widthIn(min = 56.dp)
                            ) { Text("缩小", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            Text("${(view.zoom * 100).toInt()}%", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                            TextButton(
                                {
                                    val old = view.zoom
                                    val next = clampZoom(old + 0.25f)
                                    val center = viewport.width / 2f
                                    val tx = zoomOffsetAround(view.offsetX, center, old, next, 0f)
                                    val (cx, cy) = clampOffsets(next, tx, view.offsetY)
                                    commit(view.copy(zoom = next, offsetX = cx, offsetY = cy))
                                },
                                modifier = Modifier.widthIn(min = 56.dp)
                            ) { Text("放大", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            TextButton(
                                { commit(view.copy(zoom = PDF_MIN_ZOOM, offsetX = 0f, offsetY = 0f)) },
                                modifier = Modifier.widthIn(min = 56.dp)
                            ) { Text("适宽", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        jumpError?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                        Box(
                            Modifier.weight(1f)
                                .fillMaxWidth()
                                .clipToBounds()
                                .onSizeChanged { viewport = it }
                                .testTag("pdf-viewport")
                                .pointerInput(materialId, rendered.bitmap, viewport) {
                                    // 手势里重新算页面基准尺寸：旋转或重建后不能沿用旧的宽高，
                                    // 否则缩放中心与边界会按上一套视区计算。
                                    detectTransformGestures { centroid, pan, zoomChange, _ ->
                                        val baseW = viewport.width.toFloat().coerceAtLeast(1f)
                                        val baseH = if (rendered.bitmap.width > 0) {
                                            baseW * rendered.bitmap.height / rendered.bitmap.width
                                        } else {
                                            baseW
                                        }
                                        fun clampFor(zoom: Float, tx: Float, ty: Float): Pair<Float, Float> =
                                            clampOffset(tx, baseW * zoom, viewport.width) to
                                                clampOffset(ty, baseH * zoom, viewport.height)
                                        val old = view
                                        val next = clampZoom(old.zoom * zoomChange)
                                        val tx = zoomOffsetAround(old.offsetX, centroid.x, old.zoom, next, pan.x)
                                        val ty = zoomOffsetAround(old.offsetY, centroid.y, old.zoom, next, pan.y)
                                        val (cx, cy) = clampFor(next, tx, ty)
                                        commit(old.copy(zoom = next, offsetX = cx, offsetY = cy))
                                    }
                                }
                        ) {
                            // 只绘制视区里真正看得见的那一块，目标尺寸永远不超过视区。
                            // 直接把整页放大到 4 倍（4064×5420）会超过 GPU 纹理上限，
                            // 文字会整片消失、只剩网格线；裁剪后放大由采样完成，文字保持清晰。
                            val pageImage = rendered.bitmap.asImageBitmap()
                            androidx.compose.foundation.Canvas(
                                Modifier
                                    .fillMaxSize()
                                    .testTag("pdf-canvas")
                                    .semantics {
                                        contentDescription = "原PDF第${rendered.page}页，" +
                                            "缩放${(view.zoom * 100).toInt()}%，可双指缩放、单指拖动"
                                    }
                            ) {
                                val contentW = baseWidth * view.zoom
                                val contentH = baseHeight * view.zoom
                                val left = -clampOffset(view.offsetX, contentW, size.width.roundToInt())
                                val top = -clampOffset(view.offsetY, contentH, size.height.roundToInt())
                                val visW = minOf(size.width, contentW - left)
                                val visH = minOf(size.height, contentH - top)
                                if (visW > 0f && visH > 0f) {
                                    // 内容坐标已经是放大后的坐标，换算回源位图要按内容尺寸除。
                                    val kx = rendered.bitmap.width / contentW
                                    val ky = rendered.bitmap.height / contentH
                                    val srcX = (left * kx).toInt().coerceIn(0, (rendered.bitmap.width - 1).coerceAtLeast(0))
                                    val srcY = (top * ky).toInt().coerceIn(0, (rendered.bitmap.height - 1).coerceAtLeast(0))
                                    drawImage(
                                        image = pageImage,
                                        srcOffset = IntOffset(srcX, srcY),
                                        srcSize = IntSize(
                                            (visW * kx).toInt().coerceIn(1, rendered.bitmap.width - srcX),
                                            (visH * ky).toInt().coerceIn(1, rendered.bitmap.height - srcY)
                                        ),
                                        dstOffset = IntOffset.Zero,
                                        dstSize = IntSize(visW.roundToInt(), visH.roundToInt()),
                                        filterQuality = FilterQuality.Low
                                    )
                                }
                            }
                        }
                        Text(
                            if (view.zoom > 1.01f) "双指缩放，单指拖动；点“适宽”回到整页宽度"
                            else "100% 即适宽：整页宽度铺满，长页可上下拖到底",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}
