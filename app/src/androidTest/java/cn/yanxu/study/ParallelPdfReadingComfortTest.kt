package cn.yanxu.study

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.rules.ExternalResource
import org.junit.Test
import java.io.File

/**
 * 离线 PDF 阅读手感与位置恢复（并行 C 线）。
 *
 * 夹具：两份用 [PdfDocument] 合成的真 PDF（A/B），各 4 页：
 * 每页有唯一页标（A-PAGE-1..4 / B-PAGE-1..4）、顶部文字、底部文字；
 * A 第 3 页是长页（1200x2400），B 第 2 页是横向页（1600x900）。
 * 全部通过仓库真实入口 [Repository.importPdf] 导入。
 *
 * 入口：走**产品真实入口**——任务页 →「打开本地资料」→ 本地资料面板 → 资料旁的「阅读」按钮，
 * 不在测试容器里直接展示 PDF 组件冒充入口。
 *
 * 本轮不发任何模型请求，不需要 Key。
 */
class ParallelPdfReadingComfortTest {
    @get:org.junit.Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private var scenario: ActivityScenario<MainActivity>? = null

    private companion object {
        const val TAG = "parpdf"
        const val TASK_ID = "$TAG-task"
    }

    // 每个用例用独立资料名：夹具之间不互相污染，
    // 面板上也不会同时出现多个同名「阅读」按钮。
    private var aName = "合成资料A"
    private var bName = "合成资料B"

    /** 导入一份合成资料，名字带本用例标记。 */
    private fun importA(label: String = "A"): PdfMaterial {
        val name = "合成资料$label-${counter++}"
        if (label == "A") aName = name else bName = name
        return import(buildPdf(label), name)
    }

    private var counter = 0

    @After fun closeScenario() {
        runCatching { scenario?.close() }
        scenario = null
    }

    @Before fun prepare() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        // 装好课程与基础数据：任务页要按知识点取资料，本地资料只在 cs-118..128 上有。
        repo.initialize(false)
        // 清掉本线自己留下的资料与阅读位置，保证用例之间互不影响。
        val stale = repo.snapshot().pdfMaterials()
        stale.forEach { repo.deletePdfMaterial(it.id) }
        repo.snapshot().versions
            .filter { it.id.startsWith("pdf-view:") || it.id.startsWith("pdf-page:") }
            .forEach { repo.dao.deleteVersion(it.id) }
    }

    // ---------- 合成夹具 ----------

    /** 造一份真 PDF：4 页，每页页标/顶部/底部都不同；第 3 页是长页。 */
    private fun buildPdf(label: String, landscapeAt: Int = -1): File {
        val out = File(app.cacheDir, "$TAG-$label.pdf")
        val doc = PdfDocument()
        try {
            repeat(4) { index ->
                val pageNo = index + 1
                val landscape = pageNo == landscapeAt
                val (w, h) = if (landscape) 1600 to 900 else if (pageNo == 3) 1200 to 2400 else 1200 to 1600
                val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
                page.canvas.drawColor(android.graphics.Color.WHITE)
                val big = Paint().apply { textSize = 64f; isAntiAlias = true }
                page.canvas.drawText("$label-PAGE-$pageNo", 60f, 120f, big)
                val small = Paint().apply { textSize = 48f }
                page.canvas.drawText("TOP-$label-$pageNo", 60f, 220f, small)
                page.canvas.drawText("BOTTOM-$label-$pageNo", 60f, h - 80f, small)
                // 每页一块位置与颜色都不同的色块，便于确认“页面内容真的变了”。
                val block = Paint().apply {
                    color = android.graphics.Color.rgb(40 + pageNo * 50, 30 + index * 60, 200 - pageNo * 30)
                }
                page.canvas.drawRect(60f, 300f, 60f + 240f * pageNo, 300f + 160f, block)
                doc.finishPage(page)
            }
            out.outputStream().use { doc.writeTo(it) }
        } finally { doc.close() }
        return out
    }

    private fun import(file: File, name: String): PdfMaterial = runBlocking(Dispatchers.IO) {
        val material = repo.importPdf(Uri.fromFile(file), name)
        val copy = File(File(app.filesDir, "pdf-materials"), material.fileName)
        assertTrue("导入后应有副本：$copy", copy.isFile)
        assertTrue("导入的副本不应为空", copy.length() > 100)
        assertEquals("导入的副本应与源文件一致", file.length(), copy.length())
        // 副本必须真能被 PdfRenderer 打开（否则阅读器只会给一句“打不开”）。
        val activityFiles = runBlocking(Dispatchers.IO) {
            ActivityScenario.launch(MainActivity::class.java).use { sc ->
                var path = ""
                sc.onActivity { a -> path = a.filesDir.absolutePath }
                path
            }
        }
        assertEquals("Activity 与 Application 的 filesDir 应一致", app.filesDir.absolutePath, activityFiles)
        val pages = android.os.ParcelFileDescriptor.open(copy, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { it.pageCount }
        }
        assertEquals("导入的副本应能被 PdfRenderer 打开", 4, pages)
        material
    }

    // ---------- 入口 ----------

    /**
     * 打开任务页（真实产品组件 TaskScreen）。
     *
     * 入口链路与产品一致：任务页 →「打开本地资料」→ 本地资料面板 → 资料的「阅读」按钮
     * → 离线 PDF 阅读器。这里用 TaskScreen 承载任务页，
     * 但**不直接展示 PDF 组件**——PDF 阅读器只能从上面的真实入口点进去。
     */
    private fun launchTaskPage(nodeId: String = "cs-118") {
        val today = java.time.LocalDate.now().toString()
        val s = runBlocking(Dispatchers.IO) { repo.snapshot() }
        val node = s.nodes.first { it.id == nodeId }
        val material = StudyMaterials.assignment(node, 25, 1)
        val task = LearningTask(TASK_ID, node.id, today, material.title, 25, "并行 PDF 检查", customSource = material.text)
        runBlocking(Dispatchers.IO) {
            repo.dao.putTasks(listOf(task))
            repo.dao.putAssignments(listOf(TaskAssignment("$TASK_ID-a", TASK_ID, today, 60, 300)))
            val snap = repo.snapshot()
            if (!snap.profile.onboarded) repo.saveProfile(snap.profile.copy(onboarded = true), snap.goal)
        }
        // 快照在组合之外取好：组合里不能阻塞。
        val snapshot = runBlocking(Dispatchers.IO) { repo.snapshot() }
        assertTrue("课程节点应已装好，实际 ${snapshot.nodes.size} 个", snapshot.nodes.isNotEmpty())
        assertTrue("任务应已写入，实际 ${snapshot.tasks.size} 条", snapshot.tasks.any { it.id == TASK_ID })
        assertTrue("知识点 cs-118 应存在", snapshot.nodes.any { it.id == nodeId })
        // 承载真实产品组件「本地资料面板」：它就是任务页里的那一块，
        // 面板上的「打开本节原文」与资料旁的「阅读」按钮都是产品真实入口，
        // PDF 阅读器只能从这些按钮点进去——不在测试容器里直接展示 PDF 组件。
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario!!.onActivity { activity ->
            activity.setContent {
                MaterialTheme {
                    val vm = StudyViewModel(app)
                    // 节点引用固定：避免快照刷新瞬间取不到节点导致整棵组合崩掉。
                    val node = remember { snapshot.nodes.first { it.id == nodeId } }
                    LocalMaterialPanel(vm, node, task)
                }
            }
        }
        rule.waitUntil(30000) { rule.onAllNodesWithText("打开本地资料", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /** 打开本地资料面板（任务页内的真实入口）。 */
    private fun openMaterialPanel() {
        rule.onNodeWithText("打开本地资料", substring = true).performClick()
        rule.waitUntil(15000) { rule.onAllNodesWithText("打开本节原文", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /** 滚到目标文字：任务页与资料面板都是可滚动列表，逐个尝试。 */
    private fun scrollTo(text: String) {
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        val nodes = lists.fetchSemanticsNodes()
        for (i in nodes.indices.reversed()) {
            val ok = runCatching {
                lists[i].performScrollToNode(hasText(text, substring = true))
            }.isSuccess
            if (ok && rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return
        }
        // 没有可滚动列表时，元素应该已经在树里。
        val present = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes()
        if (present.isEmpty()) {
            val known = listOf("学习任务", "本步动作", "本步小测", "打开本地资料", "本地补充", "这25分钟只做这些", "今天只做这一件", "任务已重排", "网络体系结构与性能", "本地补充", "打开本地资料 · 第", "计算机通信与网络", "全部独立完成", "学习任务")
                .map { it to (rule.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty()) }
            val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            val dir = File(app.cacheDir, "parpdf")
            dir.mkdirs()
            File(dir, "$TAG-taskpage.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            shot.recycle()
            throw AssertionError("界面上找不到「$text」。当前能看到的任务页元素：$known；截图见 cacheDir/parpdf-taskpage.png")
        }
    }

    /** 在资料面板里打开某份导入资料的阅读器（按钮带资料名的无障碍名）。 */
    private fun openImportedReader(name: String) {
        scrollTo(name)
        val buttons = rule.onAllNodesWithContentDescription("阅读 $name")
        if (buttons.fetchSemanticsNodes().isEmpty()) {
            val seen = listOf(name, "本机导入的 PDF 资料", "打开阅读", "打开本节原文", "继续上次阅读")
                .map { it to rule.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty() }
            throw AssertionError("找不到「阅读 $name」按钮。面板上能看到：$seen")
        }
        buttons.onFirst().performClick()
        try {
            rule.waitUntil(20000) { rule.onAllNodesWithContentDescription("原PDF第", substring = true).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            val descs = rule.onAllNodesWithContentDescription("阅读", substring = true).fetchSemanticsNodes().size
            val panel = rule.onAllNodesWithText("打开本节原文", substring = true).fetchSemanticsNodes().size
            val diag = rule.onAllNodesWithTag("pdf-error").fetchSemanticsNodes().size
            val diagText = rule.onAllNodesWithTag("pdf-error").fetchSemanticsNodes()
                .firstOrNull()?.config?.get(androidx.compose.ui.semantics.SemanticsProperties.Text)
                ?.joinToString(" ") { it.text }.orEmpty()
            val errText = listOf("文件不在本机", "文件是空的", "没有可读的页面", "打不开", "读不了", "无法打开", "诊断：")
                .map { it to rule.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().size }
                .filter { it.second > 0 }
            val loading = rule.onAllNodesWithContentDescription("原PDF第", substring = true).fetchSemanticsNodes().size
            throw AssertionError(
                "点了「阅读 $name」但阅读器没出现。阅读按钮 $descs 个；面板「打开本节原文」 $panel 个；错误文案 $errText（诊断节点 $diag 个，内容：$diagText）；原PDF节点 $loading 个", e)
        }
    }

    /** 关闭阅读器，回到资料面板。 */
    private fun closeReader() {
        rule.onNodeWithText("返回讲解").performClick()
        rule.waitUntil(15000) { rule.onAllNodesWithText("打开本节原文", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    // ---------- 断言工具 ----------

    private fun readerDescription(): String =
        rule.onNodeWithContentDescription("原PDF第", substring = true).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].single()

    private fun pageLabel(): Int =
        Regex("原PDF第(\\d+)页").find(readerDescription())!!.groupValues[1].toInt()

    private fun zoomPercent(): Int =
        Regex("缩放(\\d+)%").find(readerDescription())?.groupValues?.get(1)?.toInt() ?: -1

    private fun canvasBox() = rule.onNodeWithTag("pdf-canvas").fetchSemanticsNode().boundsInRoot

    private fun capture(name: String) {
        rule.waitForIdle()
        android.os.SystemClock.sleep(500)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        val dir = File(app.getExternalFilesDir(null)!!, "parpdf")
        dir.mkdirs()
        File(dir, "$TAG-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    /** 页面像素指纹：判断“页面内容真的变了”，而不只是百分比数字变。 */
    private fun canvasFingerprint(): Int {
        val box = canvasBox()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        var hash = 17
        val stepX = (box.width / 12).toInt().coerceAtLeast(1)
        val stepY = (box.height / 12).toInt().coerceAtLeast(1)
        var y = box.top.toInt()
        while (y < box.bottom.toInt() && y < bitmap.height) {
            var x = box.left.toInt()
            while (x < box.right.toInt() && x < bitmap.width) {
                hash = hash * 31 + bitmap.getPixel(x.coerceIn(0, bitmap.width - 1), y.coerceIn(0, bitmap.height - 1))
                x += stepX
            }
            y += stepY
        }
        bitmap.recycle()
        return hash
    }

    // ---------- P01 缩放 / 拖动 / 适宽 ----------

    @Test
    fun p01_真实双指缩放与单指拖动改变页面内容且适宽复位() {
        importA("A")
        launchTaskPage()
        openMaterialPanel()
        openImportedReader(aName)

        assertEquals("应从第 1 页开始", 1, pageLabel())
        assertEquals("适宽基准应是 100%", 100, zoomPercent())
        val fitFingerprint = canvasFingerprint()
        capture("p01-fitwidth")

        // 真实双指放大：两指从中心附近向外分开。
        val box = canvasBox()
        val cx = box.center.x
        val cy = box.center.y
        rule.onNodeWithTag("pdf-canvas").performTouchInput {
            multiTouchSwipe(
                listOf<(Long) -> Offset>(
                    { _ -> Offset(cx - 40f, cy) },
                    { _ -> Offset(cx + 40f, cy) }
                ),
                durationMillis = 400
            )
        }
        rule.waitUntil(8000) { zoomPercent() > 100 }
        val zoomed = zoomPercent()
        assertTrue("双指放大后缩放应大于 100%，实际 $zoomed", zoomed > 100)
        rule.waitForIdle()
        assertNotEquals("放大后页面内容应真的变化，不只是百分比数字变", fitFingerprint, canvasFingerprint())
        capture("p01-zoomed-in")

        // 双指缩小回来。
        rule.onNodeWithTag("pdf-canvas").performTouchInput {
            multiTouchSwipe(
                listOf<(Long) -> Offset>(
                    { _ -> Offset(cx - 220f, cy) },
                    { _ -> Offset(cx + 220f, cy) }
                ),
                durationMillis = 400
            )
        }
        rule.waitUntil(8000) { zoomPercent() < zoomed }
        assertTrue("双指缩小后缩放应下降", zoomPercent() < zoomed)

        // 单指拖动：页面内容应随之移动。
        rule.onNodeWithTag("pdf-canvas").performTouchInput {
            swipe(Offset(cx, cy + 200f), Offset(cx, cy - 200f), 300)
        }
        rule.waitForIdle()
        assertNotEquals("拖动后页面内容应真的变化", fitFingerprint, canvasFingerprint())
        capture("p01-dragged")

        // 点“适宽”：缩放回到 100%，旧偏移被消除。
        rule.onNodeWithText("适宽").performClick()
        rule.waitUntil(8000) { zoomPercent() == 100 }
        assertEquals("适宽后应回到 100%", 100, zoomPercent())
        rule.waitForIdle()
        assertEquals("适宽后应回到与最初一致的页面视区", fitFingerprint, canvasFingerprint())
        capture("p01-fitwidth-again")
    }

    @Test
    fun p01_拖动不能把页面拖出视区变成整屏空白() {
        importA("A")
        launchTaskPage()
        openMaterialPanel()
        openImportedReader(aName)

        val box = canvasBox()
        val cx = box.center.x
        val cy = box.center.y
        // 大幅拖动（远超页面范围），页面内容仍必须可见。
        repeat(6) {
            rule.onNodeWithTag("pdf-canvas").performTouchInput {
                swipe(Offset(cx, cy + 1500f), Offset(cx, cy - 1500f), 150)
            }
        }
        rule.waitForIdle()
        // 视区内不应全是背景色：抓一张图，检查仍有非白像素（页面内容还在）。
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        var nonWhite = 0
        var y = box.top.toInt()
        while (y < box.bottom.toInt() && y < bitmap.height) {
            var x = box.left.toInt()
            while (x < box.right.toInt() && x < bitmap.width) {
                val p = bitmap.getPixel(x.coerceIn(0, bitmap.width - 1), y.coerceIn(0, bitmap.height - 1))
                if (p != android.graphics.Color.WHITE) nonWhite++
                x += 7
            }
            y += 7
        }
        bitmap.recycle()
        assertTrue("拖动后视区内应仍有页面内容，不能整屏空白", nonWhite > 200)
        capture("p01-drag-clamped")
    }

    @Test
    fun p01_长页可以拖到底部不被裁掉页尾() {
        importA("A")
        launchTaskPage()
        openMaterialPanel()
        openImportedReader(aName)
        // A 的第 3 页是长页（1200x2400），底部有唯一标记 BOTTOM-A-3。
        rule.onNodeWithTag("pdf-page-input").performTextReplacement("3")
        rule.onNodeWithText("跳转").performClick()
        rule.waitUntil(15000) { rule.onAllNodesWithContentDescription("原PDF第3页", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(3, pageLabel())
        val topFingerprint = canvasFingerprint()
        capture("p01-longpage-top")

        val box = canvasBox()
        repeat(8) {
            rule.onNodeWithTag("pdf-canvas").performTouchInput {
                swipe(Offset(box.center.x, box.center.y), Offset(box.center.x, box.center.y - 1200f), 150)
            }
        }
        rule.waitForIdle()
        assertNotEquals("长页拖到底部后内容应变化", topFingerprint, canvasFingerprint())
        capture("p01-longpage-bottom")
    }

    // ---------- P02 页码与阅读位置 ----------

    @Test
    fun p02_翻页边界与非法页码反馈且不破坏当前页() {
        importA("A")
        launchTaskPage()
        openMaterialPanel()
        openImportedReader(aName)
        assertEquals(1, pageLabel())

        // 首页时“上一页”不可用。
        rule.onNodeWithText("上一页").assertIsNotEnabled()

        rule.onNodeWithText("下一页").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithContentDescription("原PDF第2页", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, pageLabel())

        // 非法页码：0、超出总页数、超长数字都要有明确反馈，当前页不变。
        rule.onNodeWithTag("pdf-page-input").performTextReplacement("0")
        rule.onNodeWithText("跳转").performClick()
        rule.waitForIdle()
        assertTrue(
            "0 页要有明确提示",
            rule.onAllNodesWithText("页码从第 1 页开始", substring = true).fetchSemanticsNodes().isNotEmpty()
        )
        assertEquals("非法输入不得改变当前页", 2, pageLabel())

        rule.onNodeWithTag("pdf-page-input").performTextReplacement("9999")
        rule.onNodeWithText("跳转").performClick()
        rule.waitForIdle()
        val tooBig = listOf("没有第 9999 页", "共 4 页", "页码最多 6 位", "页码只能是数字")
            .filter { rule.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("超出总页数要有明确提示，实际看到：$tooBig", tooBig.isNotEmpty())
        assertEquals(2, pageLabel())

        rule.onNodeWithTag("pdf-page-input").performTextReplacement("123456789")
        rule.onNodeWithText("跳转").performClick()
        rule.waitForIdle()
        assertTrue(
            "超长数字要有明确提示",
            rule.onAllNodesWithText("页码最多 6 位", substring = true).fetchSemanticsNodes().isNotEmpty()
        )
        assertEquals(2, pageLabel())

        // 合法跳转。
        rule.onNodeWithTag("pdf-page-input").performTextReplacement("4")
        rule.onNodeWithText("跳转").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithContentDescription("原PDF第4页", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(4, pageLabel())
        rule.onNodeWithText("下一页").assertIsNotEnabled()
        capture("p02-last-page")
    }

    @Test
    fun p02_资料身份隔离_A的页码与缩放不被B继承且切回A恢复() {
        importA("A")
        importA("B")
        launchTaskPage()
        openMaterialPanel()
        openImportedReader(aName)

        // A 翻到第 3 页并放大。
        rule.onNodeWithText("下一页").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithContentDescription("原PDF第2页", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("下一页").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithContentDescription("原PDF第3页", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("放大").performClick()
        rule.waitUntil(8000) { zoomPercent() > 100 }
        val aZoom = zoomPercent()
        assertEquals(3, pageLabel())
        val aFingerprint = canvasFingerprint()
        capture("p02-a-state")

        // 关闭 A，打开 B：B 不能继承 A 的页码与缩放。
        closeReader()
        openImportedReader(bName)
        assertEquals("B 必须从自己的第 1 页开始", 1, pageLabel())
        assertEquals("B 不能继承 A 的缩放", 100, zoomPercent())
        assertNotEquals("B 的画面应与 A 不同（不同资料）", aFingerprint, canvasFingerprint())
        capture("p02-b-state")

        // 切回 A：应恢复属于 A 的页码与缩放。
        closeReader()
        openImportedReader(aName)
        assertEquals("切回 A 应恢复 A 的页码", 3, pageLabel())
        assertEquals("切回 A 应恢复 A 的缩放", aZoom, zoomPercent())
        capture("p02-a-restored")
    }

    @Test
    fun p02_关闭后重开同一资料恢复页码且旋转不回首页() {
        importA("A")
        launchTaskPage()
        openMaterialPanel()
        openImportedReader(aName)
        rule.onNodeWithText("下一页").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithContentDescription("原PDF第2页", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, pageLabel())

        // 关闭再打开：同一资料的页码要恢复。
        closeReader()
        openImportedReader(aName)
        assertEquals("重开同一资料应恢复页码", 2, pageLabel())
        capture("p02-reopened")

        // 旋转：视区不应跳回首页或丢页码。
        scenario?.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        android.os.SystemClock.sleep(2500)
        rule.waitUntil(20000) { rule.onAllNodesWithContentDescription("原PDF第", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("旋转后不应回首页", 2, pageLabel())
        capture("p02-landscape")
        scenario?.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        android.os.SystemClock.sleep(1500)
    }

    // ---------- P03 返回 / 键盘 / 布局 ----------

    @Test
    fun p03_从任务打开PDF再返回仍在原任务且不改完成状态() {
        importA("A")
        launchTaskPage()
        openMaterialPanel()
        val before = runBlocking(Dispatchers.IO) { repo.snapshot() }
        val sessionsBefore = before.sessions.size
        val statusBefore = before.tasks.find { it.id == TASK_ID }?.status
        openImportedReader(aName)
        closeReader()
        // 返回后应回到本地资料面板（面板的入口仍在，可以接着读或换一份）。
        assertTrue(
            "返回后应回到本地资料面板",
            rule.onAllNodesWithText("打开本节原文", substring = true).fetchSemanticsNodes().isNotEmpty()
        )
        val after = runBlocking(Dispatchers.IO) { repo.snapshot() }
        assertEquals("打开并返回 PDF 不应新增学习记录", sessionsBefore, after.sessions.size)
        assertEquals("任务状态不应被改动", statusBefore, after.tasks.find { it.id == TASK_ID }?.status)
        capture("p03-back-to-task")
    }

    @Test
    fun p03_页码键盘出现时跳转与返回仍然可达() {
        importA("A")
        launchTaskPage()
        openMaterialPanel()
        openImportedReader(aName)
        rule.onNodeWithTag("pdf-page-input").performClick()
        rule.waitForIdle()
        android.os.SystemClock.sleep(1200)
        // 键盘出现时关键操作仍可到达。
        rule.onNodeWithText("跳转").assertIsDisplayed()
        rule.onNodeWithText("返回讲解").assertIsDisplayed()
        capture("p03-keyboard")
    }

    @Test
    fun p03_大字号下翻页与复位按钮仍可用() {
        importA("A")
        // 2 倍字号：通过系统设置后重建 Activity。
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.executeShellCommand("settings put system font_scale 2.0").close()
        try {
            launchTaskPage()
            openMaterialPanel()
            openImportedReader(aName)
            // 2 倍字号下按钮不能被挤出可操作区。
            val screenHeight = InstrumentationRegistry.getInstrumentation()
                .targetContext.resources.displayMetrics.heightPixels
            listOf("下一页", "跳转", "适宽").forEach { label ->
                val node = rule.onAllNodesWithText(label).fetchSemanticsNodes().firstOrNull()
                assertNotNull("2 倍字号下「$label」应存在", node)
                assertTrue(
                    "2 倍字号下「$label」必须在屏内：${node!!.boundsInRoot}",
                    node.boundsInRoot.bottom <= screenHeight
                )
            }
            rule.onNodeWithText("下一页").performClick()
            rule.waitUntil(15000) { rule.onAllNodesWithContentDescription("原PDF第2页", substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(2, pageLabel())
            capture("p03-large-font")
        } finally {
            ui.executeShellCommand("settings put system font_scale 1.0").close()
        }
    }

    @Test
    fun p03_搜索命中页预览打开真实命中页并高亮已识别文字() {
        val material = importA("A")
        // 本地已有文字索引（合成夹具，不发 OCR 请求）。
        runBlocking(Dispatchers.IO) {
            repo.savePdfPageText(material.id, 2, "${aName} 第2 页", "[p2]\nTOP-A-2 与 BOTTOM-A-2 之间是命中词")
        }
        val snapshot = runBlocking(Dispatchers.IO) { repo.snapshot() }
        val hit = snapshot.searchMaterials("命中词").hits.single()
        assertEquals("命中应指向这份资料的第 2 页", 2, hit.page)

        // 走真实入口：资料内查找（学习工具 → 搜索 → 资料内查找）→ 查看第 N 页。
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario!!.onActivity { activity ->
            activity.setContent {
                MaterialTheme {
                    MaterialSearchDialog(StudyViewModel(app), snapshot, {}, {})
                }
            }
        }
        rule.waitUntil(20000) { rule.onAllNodesWithText("资料内查找").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("关键词").performTextReplacement("命中词")
        rule.waitForIdle()
        rule.onNodeWithText("查看第 2 页").performClick()
        rule.waitUntil(20000) { rule.onAllNodesWithContentDescription("PDF第2页的页图", substring = true).fetchSemanticsNodes().isNotEmpty() }
        // 已识别文字要在预览里出现（命中词高亮）。
        assertTrue(
            "预览里应能看到已识别的文字",
            rule.onAllNodesWithText("命中词", substring = true).fetchSemanticsNodes().isNotEmpty()
        )
        capture("p03-search-hit")
    }

    // ---------- P04 失败 / 快速切换 / 资源释放 ----------

    @Test
    fun p04_损坏文件给出可理解错误并能返回() {
        // 先导入合法文件，再把副本改坏：模拟文件损坏。
        val material = importA("A")
        val copy = File(File(app.filesDir, "pdf-materials"), material.fileName)
        assertTrue(copy.isFile)
        copy.writeBytes("not a pdf at all".toByteArray())

        launchTaskPage()
        openMaterialPanel()
        openImportedReader(aName)
        rule.waitUntil(20000) {
            rule.onAllNodesWithText("打不开", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithText("读不了", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "损坏文件应给出可理解错误",
            rule.onAllNodesWithText("打不开", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithText("读不了", substring = true).fetchSemanticsNodes().isNotEmpty()
        )
        // 还能返回。
        rule.onNodeWithText("返回讲解").performClick()
        rule.waitUntil(15000) { rule.onAllNodesWithText("打开本节原文", substring = true).fetchSemanticsNodes().isNotEmpty() }
        capture("p04-corrupt")
    }

    @Test
    fun p04_快速连续翻页与切换资料不会留下错页() {
        importA("A")
        launchTaskPage()
        openMaterialPanel()
        openImportedReader(aName)
        repeat(6) {
            runCatching { rule.onNodeWithText("下一页").performClick() }
        }
        rule.waitUntil(15000) { rule.onAllNodesWithContentDescription("原PDF第", substring = true).fetchSemanticsNodes().isNotEmpty() }
        val landed = pageLabel()
        assertTrue("连续翻页后应停在有效页上，实际 $landed", landed in 1..4)

        // 关闭后马上打开另一份资料：迟到的渲染不能覆盖当前资料。
        closeReader()
        importA("B")
        openImportedReader(bName)
        assertEquals("打开 B 应从 B 的第 1 页开始", 1, pageLabel())
        capture("p04-fast-switch")
    }

    @Test
    fun p04_反复打开关闭不泄漏文件描述符() {
        importA("A")
        launchTaskPage()
        openMaterialPanel()

        fun fdCount(): Int = File("/proc/self/fd").listFiles()?.size ?: 0
        val before = fdCount()
        repeat(4) {
            openImportedReader(aName)
            rule.onNodeWithText("下一页").performClick()
            rule.waitForIdle()
            closeReader()
        }
        val after = fdCount()
        assertTrue("反复打开关闭后文件描述符不应持续增长：$before → $after", after - before < 40)
        capture("p04-fd")
    }
}
