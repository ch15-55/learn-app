package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.ui.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

/**
 * W01–W05 定向修复的设备 UI 用例。
 *
 * 与上一轮的区别：这里**不**只测实体类型映射或按钮是否存在，而是从正常入口
 * 真正点进去，断言目标内容出现在屏幕上、上下文没被换掉、数据没被改写。
 *
 * 破坏性用例，需要 -e ownedAvd yanxu-<本轮名字>，只在自有的合成 AVD 上跑。
 */
class ClosureW01W05UiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val day = LocalDate.now()
    private val tag = "closure-w0105"

    private fun snapshot() = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
    private fun waitText(text: String) {
        try {
            rule.waitUntil(20000) { rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            capture("missing-${text.hashCode()}", mapOf("expected" to text))
            throw e
        }
    }
    private fun waitTextContaining(text: String) {
        try {
            rule.waitUntil(20000) { rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            capture("missing-contains-${text.hashCode()}", mapOf("expected" to text))
            throw AssertionError("等待包含「$text」的节点超时", e)
        }
    }
    /** 屏幕高度（像素）。 */
    private fun screenHeightPx(): Int =
        InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.heightPixels

    /**
     * 把文本节点滚进屏幕可见区，并用真实 bounds 复核它确实落在屏幕内。
     *
     * 旧实现只认带 ScrollToIndex 的 LazyColumn，再调用 performScrollToNode：
     *  1) 列表项比视口还高时，performScrollToNode 认为“已经在视口里”，其实根本没滚；
     *  2) 对话框里的 verticalScroll 容器没有 ScrollToIndex，直接被跳过。
     * 结果是节点明明在语义树里，却停在屏幕外；performClick 把触摸打在屏幕外，
     * 什么都没点到（实测：「卡住了」按钮在 y=2496，屏幕只有 2400 高）。
     * 现在改成：按差值滚动最近的 ScrollBy 祖先，再核对坐标。
     */
    /**
     * 点一个带稳定 testTag 的控件。
     *
     * 复盘页与错题本页都有「保存当前筛选」「数学一」「概念不清」，两个窗口的语义节点会同时出现，
     * 按文案点会点到背景那一处；这里用产品侧给的稳定 tag 精确定位（不改变任何用户可见行为）。
     */
    private fun tapTag(tag: String) {
        // 面板里的按钮可能在可视区之外：先按差值把它滚进来（performScrollTo 对超大列表项无效），
        // 否则触摸注入会失败。
        var current = findTagged(tag)
        val screenH = screenHeightPx().toFloat()
        // 注意：break/continue 只能跳出真正的循环，repeat 不是循环，这里用标志位。
        var done = false
        var attempts = 0
        while (!done && attempts++ < 6) {
            val b = current.boundsInRoot
            if (reachable(b)) {
                done = true
                break
            }
            var moved = false
            for (scroller in scrollableAncestors(current)) {
                val vpTop = maxOf(0f, scroller.boundsInRoot.top)
                val vpBottom = minOf(screenH, scroller.boundsInRoot.bottom)
                val delta = if (b.top < vpTop) b.top - vpTop - 24f else b.bottom - vpBottom + 24f
                runCatching {
                    interactionFor(scroller).performSemanticsAction(SemanticsActions.ScrollBy) { action ->
                        action(0f, delta)
                    }
                }
                rule.waitForIdle()
                val after = runCatching { rule.onNodeWithTag(tag).fetchSemanticsNode() }.getOrNull() ?: break
                if (after.boundsInRoot != b) { current = after; moved = true; break }
            }
            if (!moved) done = true
        }
        // 用语义动作而不是坐标触摸：对话框窗口的触摸注入在测试框架里不稳，
        // 真实触摸的证据由任务页那条用例提供。
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.waitForIdle()
    }

    /**
     * 找到带这个 tag 的节点；还没被布局出来就先把它滚出来。
     *
     * 懒加载列表里的行一开始就不在语义树里，直接 fetch 会报
     * "could not find any node that satisfies: (TestTag = ...)"。
     */
    private fun findTagged(tag: String): SemanticsNode {
        runCatching { rule.onNodeWithTag(tag).fetchSemanticsNode() }.getOrNull()?.let { return it }
        val lists = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
        for (i in lists.fetchSemanticsNodes().indices.reversed()) {
            if (runCatching { lists[i].performScrollToNode(hasTestTag(tag)) }.isSuccess) {
                rule.waitForIdle()
                runCatching { rule.onNodeWithTag(tag).fetchSemanticsNode() }.getOrNull()?.let { return it }
            }
        }
        throw AssertionError("找不到 testTag=$tag 的节点")
    }

    /**
     * 把文本节点滚进屏幕可见区，并用真实 bounds 复核。
     *
     * 旧实现只认带 ScrollToIndex 的 LazyColumn 并调用 performScrollToNode：
     *  1) 列表项比视口还高时，performScrollToNode 认为“已经在视口里”，其实根本没滚；
     *  2) 对话框里的 verticalScroll 容器没有 ScrollToIndex，直接被跳过。
     * 结果是节点明明在语义树里，却停在屏幕外；performClick 把触摸打在屏幕外，
     * 什么都没点到（实测：「卡住了」按钮在 y=2496，屏幕只有 2400 高）。
     *
     * 现在分两步：懒加载项先用 performScrollToNode 滚出来；已经在树里但停在屏幕外的，
     * 按方向找对应轴的可滚动祖先，用 ScrollBy 语义按差值滚动。
     */
    private fun scrollIntoView(text: String, substring: Boolean = false) {
        rule.waitForIdle()
        val screenH = screenHeightPx().toFloat()
        // 合并树与未合并树都查：同一段文字在两棵树里的坐标有时不一致，
        // 只取"真正摆了布局"的节点，避免把零尺寸节点当成已经在屏幕内。
        fun candidates(): List<SemanticsNode> =
            rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes() +
                rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = false).fetchSemanticsNodes()
        fun laidOut(): SemanticsNode? =
            candidates().firstOrNull { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
        var node = laidOut()
        if (node == null) {
            // 目标还没被布局出来：先精确滚到它，再一小步一小步往下找。
            val lists = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
            for (i in lists.fetchSemanticsNodes().indices.reversed()) {
                if (runCatching {
                        lists[i].performScrollToNode(hasText(text, substring = substring))
                    }.isSuccess) break
            }
            rule.waitForIdle()
            node = laidOut()
            var guard = 0
            while (node == null && guard++ < 8) {
                scrollListsBy(300f)
                node = laidOut()
            }
        }
        var current = node ?: throw AssertionError("找不到文本节点：$text")
        repeat(6) {
            val b = current.boundsInRoot
            if (reachable(b)) return
            // 按差值滚动最近的滚动祖先；横向滚动条也带 ScrollBy，滚不动就换下一个。
            var moved = false
            for (scroller in scrollableAncestors(current)) {
                val vpTop = maxOf(0f, scroller.boundsInRoot.top)
                val vpBottom = minOf(screenH, scroller.boundsInRoot.bottom)
                val delta = if (b.top < vpTop) b.top - vpTop - 24f else b.bottom - vpBottom + 24f
                var consumed = false
                runCatching {
                    interactionFor(scroller).performSemanticsAction(SemanticsActions.ScrollBy) { action ->
                        consumed = action(0f, delta)
                    }
                }
                rule.waitForIdle()
                val after = laidOut() ?: continue
                if (after.boundsInRoot != b) { current = after; moved = true; break }
            }
            if (!moved) {
                scrollListsBy(400f)
                current = laidOut() ?: current
            }
        }
        val b = current.boundsInRoot
        assertTrue(
            "「$text」没有滚进可视区：$b（屏幕高 $screenH）；祖先链=${ancestorChain(current)}",
            reachable(b)
        )
    }

    /**
     * 这个节点现在点得到吗？
     * 判据是"点击点（中心）在屏幕可用区内"：底边压到固定底栏下面 1 像素也照样能点，
     * 但完全落到屏幕外就点不到。
     */
    private fun reachable(b: androidx.compose.ui.geometry.Rect): Boolean {
        val center = (b.top + b.bottom) / 2f
        return b.top >= 0f && center <= screenHeightPx().toFloat()
    }

    /** 把可滚动容器往下滚一段（用于把还没布局出来的目标滚出来）。 */
    private fun scrollListsBy(pixels: Float) {
        val lists = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
        for (i in lists.fetchSemanticsNodes().indices.reversed()) {
            var consumed = false
            runCatching {
                lists[i].performSemanticsAction(SemanticsActions.ScrollBy) { action ->
                    consumed = action(0f, pixels)
                }
            }
            if (consumed) { rule.waitForIdle(); return }
        }
        rule.waitForIdle()
    }

    /** 按语义节点 id 找回对应的交互对象（语义树里 id 唯一）。 */
    private fun interactionFor(node: SemanticsNode): SemanticsNodeInteraction =
        rule.onNode(SemanticsMatcher("node#${node.id}") { it.id == node.id }, useUnmergedTree = true)

    /** 祖先链诊断：节点号与坐标。 */
    private fun ancestorChain(node: SemanticsNode): String = generateSequence(node.parent) { it.parent }
        .take(12)
        .joinToString(" > ") { "#${it.id}${it.boundsInRoot}" }

    /** 可滚动祖先当前的轴范围。 */
    private fun axisRangeOf(node: SemanticsNode): String = try {
        val v = node.config[SemanticsProperties.VerticalScrollAxisRange]
        val h = node.config[SemanticsProperties.HorizontalScrollAxisRange]
        "v=$v h=$h"
    } catch (e: Throwable) {
        "<none>"
    }

    /**
     * 离目标最近、且带滚动语义（ScrollBy）的祖先，按近到远排列。
     * 横向滚动条和纵向滚动条都带 ScrollBy 语义，由调用方逐个试到内容真的移动为止。
     */
    private fun scrollableAncestors(node: SemanticsNode): List<SemanticsNode> {
        val out = mutableListOf<SemanticsNode>()
        var p: SemanticsNode? = node.parent
        var depth = 0
        while (p != null && depth < 12) {
            if (p.config.contains(SemanticsActions.ScrollBy)) out += p
            p = p.parent; depth++
        }
        return out
    }
    private fun scroll(text: String) = scrollIntoView(text)
    private fun tap(text: String) {
        rule.waitForIdle()
        rule.onAllNodesWithText(text, useUnmergedTree = true).onFirst().performClick()
        rule.waitForIdle()
    }

    /**
     * 点一个可能落在滚动区外的按钮。
     *
     * 先把它滚进可视区再点；按钮本身用**合并树**取节点——合并节点才带 OnClick 动作。
     * performClick 走的是真实触摸注入，因此这里同时也是“普通用户能不能点到”的证据。
     */
    /**
     * 点一个可能落在滚动区外的按钮。
     *
     * 先把它滚进可视区再点；点击用**未合并树**的第一个匹配节点：
     * 复盘页与错题本页都有「保存当前筛选」「多维筛选」，未合并树里对话框（在上层）排在前面，
     * 用合并树会点到背景那一处。
     */
    private fun tapButton(text: String, substring: Boolean = false) {
        scrollIntoView(text, substring)
        rule.waitForIdle()
        val target = rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true)
        assertTrue("「$text」没有可点击的节点", target.fetchSemanticsNodes().isNotEmpty())
        // 等布局稳定：连续两帧位置相同再点，避免点到还在动的元素（结果卡展开动画）。
        var previous: androidx.compose.ui.geometry.Rect? = null
        var stable = false
        repeat(12) {
            val bounds = target.onFirst().fetchSemanticsNode().boundsInRoot
            if (bounds == previous) { stable = true; return@repeat }
            previous = bounds
            rule.waitForIdle()
            Thread.sleep(120)
        }
        if (!stable) Thread.sleep(200)
        target.onFirst().performClick()
        rule.waitForIdle()
    }

    /**
     * 用系统级 MotionEvent 真的点一下（不走 Compose 语义动作）。
     * 用来交叉验证：普通用户在真机上能不能点到同一个坐标。
     */
    private fun realTap(x: Float, y: Float) {
        val downTime = android.os.SystemClock.uptimeMillis()
        fun touch(action: Int, at: Long) = android.view.MotionEvent.obtain(
            downTime, at, action, x, y, 0
        ).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
        val down = touch(android.view.MotionEvent.ACTION_DOWN, downTime)
        val up = touch(android.view.MotionEvent.ACTION_UP, downTime + 60)
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.injectInputEvent(down, true)
        ui.injectInputEvent(up, true)
        down.recycle(); up.recycle()
        rule.waitForIdle()
    }

    /** 读节点上的文本。 */
    private fun textOf(node: SemanticsNode): String = try {
        node.config[SemanticsProperties.Text]?.joinToString(" ") { it.text }.orEmpty()
    } catch (e: Throwable) {
        ""
    }

    /**
     * 读一个可能不存在的语义属性。
     * SemanticsConfiguration 在缺键时 get 会抛异常，这里读成 null；
     * contains 与 get 的判定口径并不一致，所以只用 get+异常兜底这一条路。
     */
    private fun scrollByOf(node: SemanticsNode): ((Float, Float) -> Boolean)? = try {
        node.config[SemanticsActions.ScrollBy]?.action
    } catch (e: Throwable) {
        null
    }

    private fun onClickOf(node: SemanticsNode): (() -> Boolean)? = try {
        node.config[SemanticsActions.OnClick]?.action
    } catch (e: Throwable) {
        null
    }

    private fun hasVerticalScroll(node: SemanticsNode): Boolean = try {
        node.config[SemanticsProperties.VerticalScrollAxisRange] != null
    } catch (e: Throwable) {
        false
    }

    private fun hasHorizontalScroll(node: SemanticsNode): Boolean = try {
        node.config[SemanticsProperties.HorizontalScrollAxisRange] != null
    } catch (e: Throwable) {
        false
    }

    /** 读 Role。 */
    private fun roleOf(node: SemanticsNode): Role? = try {
        node.config[SemanticsProperties.Role]
    } catch (e: Throwable) {
        null
    }

    /** 读输入框当前内容。 */
    private fun editableTextOf(node: SemanticsNode): String? = try {
        node.config[SemanticsProperties.EditableText]?.text
    } catch (e: Throwable) {
        null
    }

    /** 读 SetText 动作。 */
    private fun setTextOf(node: SemanticsNode): ((androidx.compose.ui.text.AnnotatedString) -> Boolean)? = try {
        node.config[SemanticsActions.SetText]?.action
    } catch (e: Throwable) {
        null
    }

    /**
     * 把选择器列表滚到指定行。
     *
     * 选择器是懒加载列表：第 45 行一开始根本不在语义树里，
     * 按文案找会报 "There are no existing nodes for that selector"。
     * 这里先滚到它，再按行上的稳定 testTag 定位。
     */
    private fun scrollPickerTo(tag: String, title: String) {
        rule.waitForIdle()
        val lists = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
        val nodes = lists.fetchSemanticsNodes()
        for (i in nodes.indices.reversed()) {
            if (runCatching { lists[i].performScrollToNode(hasTestTag(tag)) }.isSuccess) {
                rule.waitForIdle()
                return
            }
        }
        fail("选择器列表里滚不到「$title」（tag=$tag）")
    }

    /**
     * 在知识点选择器里勾选指定标题的那一行。
     *
     * 整行才是唯一的点击目标：行带 Role.Checkbox 与 OnClick 语义动作，
     * 行里的复选框是纯展示（点它不改状态），所以必须点行本身。
     * 行有稳定 testTag（node-picker-row-<id>），不靠文案定位。
     */
    private fun checkRowInPicker(title: String, nodeId: String) {
        val tag = "node-picker-row-$nodeId"
        val node = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
            ?: throw AssertionError("选择器里找不到「$title」这一行（tag=$tag）")
        val onClick = onClickOf(node)
            ?: throw AssertionError("「$title」这一行没有点击动作")
        // 选择器在独立对话框窗口里，语义树坐标相对对话框窗口而不是屏幕，
        // 直接按坐标注入触摸会点偏；这里走这一行自己的点击动作。
        onClick()
        rule.waitForIdle()
    }

    /**
     * 核对筛选结果题数。
     * 错题本列表很长，筛选面板可能被滚出可视区（懒加载列表里就不再是语义节点），
     * 所以先把面板滚回来再核对题数。
     */
    private fun waitFilterCount(n: Int) {
        scrollIntoView("当前筛选结果", substring = true)
        waitTextContaining("当前筛选结果 $n 题")
    }

    /**
     * 在知识点选择器里用搜索把列表缩到目标项，再勾选它。
     *
     * 搜索框有稳定标签（contentDescription="知识点搜索框"），
     * 不用按"唯一输入框"碰运气——保存对话框打开时输入框会变两个。
     */
    private fun pickNodeInPicker(query: String, title: String, nodeId: String) {
        tapTag("wrong-bank-node-picker")
        waitText("选择知识点（45 项可选 · 已选 0）")
        val search = rule.onAllNodesWithContentDescription("知识点搜索框", useUnmergedTree = true)
        assertEquals("选择器里应当只有一个搜索框", 1, search.fetchSemanticsNodes().size)
        search.onFirst().performTextInput(query)
        rule.waitForIdle()
        waitTextContaining(title)
        checkRowInPicker(title, nodeId)
    }
    /**
     * 收起软键盘。
     *
     * 输入框的 imeAction 是 Done，收起后输入法不会把残留的组合文本再吐给下一个输入框，
     * 也不会盖住对话框底部的按钮。
     */
    private fun hideKeyboard() {
        runCatching {
            rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).onLast().performImeAction()
        }
        rule.waitForIdle()
    }

    private fun capture(name: String, value: Any) {
        val roots = rule.onAllNodes(isRoot())
        val semantics = runCatching {
            (0 until roots.fetchSemanticsNodes().size).joinToString("\n") { roots[it].printToString() }
        }.getOrElse { "<no compose root: ${it.message}>" }
        File(app.getExternalFilesDir(null), "$tag-$name.txt").writeText(semantics)
        File(app.getExternalFilesDir(null), "$tag-$name.json")
            .writeText(app.repository.gson.toJson(value))
        runCatching {
            val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
            File(app.getExternalFilesDir(null), "$tag-$name.png").outputStream()
                .use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
    }
    private fun awaitSaved(predicate: () -> Boolean) {
        runBlocking(Dispatchers.IO) {
            withTimeout(15000) {
                while (!predicate()) delay(120)
            }
        }
    }

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.stopService(Intent(app, StudyTimerService::class.java))
        delay(250)
        StudyTimerService.task.value = null
        StudyTimerService.seconds.value = 0
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        val r = app.repository
        app.database.clearAllTables()
        r.initialize(false)
        r.restorePreferences(
            """{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false,"theme":"light"},"motivation":{"notification-asked":true}}"""
        )
        val s = r.snapshot()
        r.saveProfile(s.profile.copy(onboarded = true, startDate = day.toString()), s.goal)
        r.saveProgram(StudyProgram(startDate = day.toString(), initialMinutes = 30, ceilingMinutes = 180), false)
        r.dao.putSubjects(listOf(Subject("math", "数学一", 135), Subject("cs", "408", 130), Subject("english", "英语", 130)))
        r.dao.putNodes(
            (1..45).map {
                SyllabusNode("n$it", "math", "", "极限第${it}节", "第一章", "", "", "", 0, "高等数学", "", it)
            } + listOf(
                // 英语节点：W01 的"查看英语生词"只对 subjectId=english 的节点出现，
                // 库里没有这个节点的话，isEnglish 恒为 false，用例永远走不到生词本。
                SyllabusNode("english-129", "english", "", "词汇第129节", "第二章", "", "", "", 0, "黄皮书", "", 129)
            )
        )
        r.dao.putTasks(listOf(LearningTask("w-task", "n1", day.toString(), "收口验证任务", 30, "理解")))
        r.dao.putWrong(
            (1..45).map {
                WrongQuestion("w$it", "w-task", "n$it", null, "概念不清", "题干$it", "", day.toString(), false)
            }
        )
    }

    // ---------------------------------------------------------------- W01
    /**
     * W01：卡住对话框的"材料找不到"必须能进到本页书签/资料区，
     * 而不是只把对话框关掉。
     *
     * 断言分三层，缺一层就等于没测：
     * 1. **真的进去了**：书签面板的标题出现（说明页面切到了书签区，不是把对话框关了）；
     * 2. **内容已展开**：折叠状态下只有一行标题，
     *    所以还要断言只有展开后才有的字段出现——标题出现不能算到达内容；
     * 3. **内容对应当前知识点**：夹具给 w-task 的知识点 n1 写一条真实书签，
     *    同时给另一个知识点 n2 写一条不同的书签；
     *    面板里必须出现 n1 的实际位置与下次题号，且不能出现 n2 的位置。
     *
     * 全程走真实入口（今日页 → 任务页 → 卡住了 → 材料找不到 → 打开书签与下次位置），
     * 不调用任何私有状态直接打开书签面板。
     */
    @Test fun W01_stuckMaterialEntryReachesTheRealBookmarkArea() {
        // 合法书签夹具：写真实的书签记录，不靠内部状态绕过入口。
        runBlocking(Dispatchers.IO) {
            app.repository.putRecord(
                "book-progress:n1",
                BookProgress("n1", book = "高数上册", locator = "第3章 第42页 极限定义", nextExercise = "7")
            )
            app.repository.putRecord(
                "book-progress:n2",
                BookProgress("n2", book = "另一本教材", locator = "第9章 第99页 别的知识点", nextExercise = "3")
            )
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitText("今日")
            scroll("收口验证任务")
            tapButton("收口验证任务")
            waitText("学习任务")
            // 进入卡住流程
            tapButton("卡住了？先分清概念、题、材料还是精力")
            waitText("卡住了？先分清是哪一种")
            tapButton("材料找不到")
            // 材料入口按钮必须真的存在（不是只有文字）
            val entry = rule.onAllNodesWithText("打开书签与下次位置", useUnmergedTree = true)
            assertTrue("材料找不到分支没有材料入口按钮", entry.fetchSemanticsNodes().isNotEmpty())
            entry.onFirst().performClick()
            rule.waitForIdle()
            // 1) 到达本页书签区，而不是仅关闭对话框。
            waitText("我的书签 · 接着读的位置")
            // 2) 面板必须**展开**：折叠时只有一行标题，
            //    "校准已学起点"与书签字段都在展开区里，看得到才算到达内容。
            waitText("校准已学起点")
            scrollIntoView("接着读的位置：章节 / 页码 / 段句")
            scrollIntoView("下次从第几题开始")
            // 3) 实际内容可见，且对应当前知识点 n1（不是 n2）。
            val fieldValues = rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true)
                .fetchSemanticsNodes().mapNotNull { editableTextOf(it) }.filter { it.isNotBlank() }
            assertTrue("书签面板里没有读到任何输入框内容：$fieldValues", fieldValues.isNotEmpty())
            assertTrue(
                "书签面板没有显示当前知识点 n1 的实际位置：$fieldValues",
                fieldValues.any { it.contains("第3章 第42页") }
            )
            assertTrue(
                "书签面板没有显示当前知识点 n1 的下次题号：$fieldValues",
                fieldValues.any { it.trim() == "7" }
            )
            assertFalse(
                "书签面板显示了别的知识点 n2 的书签：$fieldValues",
                fieldValues.any { it.contains("第9章 第99页") }
            )
            // 原任务还在，未被改成完成
            assertFalse(snapshot().tasks.first { it.id == "w-task" }.finished())
            assertTrue(snapshot().attempts.isEmpty())
            capture("w01-bookmark-area", snapshot().tasks.first { it.id == "w-task" })
        }
    }

    /**
     * W01：英语任务才显示"查看英语生词"，且点击后真的打开词汇本对话框。
     * 非英语任务不应出现这个按钮（避免点了无事发生）。
     */
    @Test fun W01_vocabEntryOnlyShownForEnglishAndOpensTheVocabBook() {
        runBlocking(Dispatchers.IO) {
            // 唯一键是 (date,nodeId,kind)：原来的种子用 n1，和 w-task 撞键，
            // @Upsert 会把 w-task 顶掉。这里改用真正的英语节点 english-129，
            // 与 w-task 互不冲突，并断言实际落盘的任务身份。
            app.repository.dao.putTasks(
                listOf(LearningTask("w-eng", "english-129", day.toString(), "收口英语任务", 30, "理解"))
            )
        }
        val persisted = snapshot().tasks.associate { it.id to it.nodeId }
        assertEquals("英语任务应真实落盘在 english-129 上", "english-129", persisted["w-eng"])
        assertTrue("原有数学任务不应被顶掉", persisted.containsKey("w-task"))
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("今日")
            scrollIntoView("收口英语任务")
            tapButton("收口英语任务")
            waitText("学习任务")
            // 英语任务页比数学任务页长（书签区展开着生词本），
            // 「卡住了」入口落在首屏之外；旧实现不滚动，点击落在屏幕外，什么都没点到。
            scrollIntoView("卡住了？先分清概念、题、材料还是精力")
            // 交叉验证：先用系统级 MotionEvent 点同一个坐标（独立于 Compose 语义动作），
            // 确认普通用户在真机上也能点到；这台机器若不接收系统级注入，退回真实触摸注入，
            // 并把结果记下来，不把工具限制当成产品缺陷。
            val stuckMerged = rule
                .onAllNodesWithText("卡住了？先分清概念、题、材料还是精力", useUnmergedTree = false)
                .onFirst()
            val b = stuckMerged.fetchSemanticsNode().boundsInRoot
            assertTrue("卡住了入口必须真的在屏幕内：$b", reachable(b))
            var systemTapWorked = false
            try {
                realTap(b.center.x, b.center.y)
                rule.waitUntil(4000) {
                    rule.onAllNodesWithText("卡住了？先分清是哪一种", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                systemTapWorked = true
            } catch (e: Throwable) {
                systemTapWorked = false
            }
            if (!systemTapWorked) {
                stuckMerged.performTouchInput { click() }
            }
            waitText("卡住了？先分清是哪一种")
            capture("w01-stuck-entry-tap", mapOf("systemTapWorked" to systemTapWorked, "bounds" to b.toString()))
            tapButton("材料找不到")
            // 英语任务才显示英语生词入口；
            // 这一条同时证明进的是英语任务 w-eng，不是同屏的数学任务 w-task。
            val vocab = rule.onAllNodesWithText("查看英语生词", useUnmergedTree = true)
            assertTrue("英语任务应显示查看英语生词", vocab.fetchSemanticsNodes().isNotEmpty())
            // 点进去必须真的打开生词本（"先看原句"这句只出现在生词本对话框里，
            // 不能只靠"语境生词本"这个标题——复盘页也有同名按钮）
            tapButton("查看英语生词")
            waitText("语境生词本")
            waitTextContaining("先看原句")
            // 关掉生词本要回到原任务，原任务没有被改成完成
            tapButton("关闭")
            waitText("学习任务")
            assertFalse("打开生词本不应把任务算完成", snapshot().tasks.first { it.id == "w-eng" }.finished())
            assertTrue("打开生词本不该产生作答记录", snapshot().attempts.isEmpty())
            // 计时也不能被这次查看动过：任务页开着的仍然只有那一个计时，
            // 而且查看生词本没有多记一条学习记录。
            assertTrue(
                "打开生词本不该产生学习计时记录",
                snapshot().sessions.none { it.taskId == "w-eng" }
            )
            assertEquals("唯一计时应仍在这个英语任务上", "w-eng", StudyTimerService.task.value)
            capture("w01-english-vocab-opened", mapOf("task" to "w-eng"))
        }
    }

    /**
     * W01：非英语任务不应出现英语生词入口（避免点了无事发生）。
     */
    @Test fun W01_nonEnglishTaskHasNoVocabEntry() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("今日")
            scroll("收口验证任务")
            tapButton("收口验证任务")
            waitText("学习任务")
            tapButton("卡住了？先分清概念、题、材料还是精力")
            waitText("卡住了？先分清是哪一种")
            tapButton("材料找不到")
            assertTrue(
                "非英语任务不应显示查看英语生词",
                rule.onAllNodesWithText("查看英语生词", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "材料找不到分支应有公式速查入口",
                rule.onAllNodesWithText("打开公式速查（辅助）", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
            capture("w01-non-english-entries", mapOf("task" to "w-task"))
        }
    }

    // ---------------------------------------------------------------- W02
    /**
     * W02：同名不同 ID 的两条概念卡，点第二条的操作结果，打开的必须是第二条。
     * 这里走真实入口：任务页 → AI 助手 → 结果卡 → 查看概念卡。
     * 若导航只跳大类页面或取第一条，这里会失败。
     */
    @Test fun W02_sameTitleDifferentIdOpensTheSecondRecord() {
        runBlocking(Dispatchers.IO) {
            val r = app.repository
            r.putRecord("concept-card:c1", ConceptCard("c1", "Cache 映射", "第一条解释", "", "", "n1", 1L, 1L))
            r.putRecord("concept-card:c2", ConceptCard("c2", "Cache 映射", "第二条解释", "", "", "n2", 2L, 2L))
        }
        // 本地替身传输：让助手真的执行一次 notes.update，目标就是第二条卡片。
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                val content = "我改的是第二条。\n" +
                    "```yanxu-action\n{\"tool\":\"notes.update\",\"requestId\":\"w02-n2\",\"args\":{\"id\":\"c2\",\"title\":\"Cache 映射（已更正）\"}}\n```"
                val escaped = content.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                return AiHttpResponse(200, """{"choices":[{"message":{"content":"$escaped"},"finish_reason":"stop"}],"model":"synthetic","usage":{"prompt_tokens":1,"completion_tokens":1}}""")
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(transport, { "w02-test-key" }) })
            }
            waitText("今日")
            scroll("收口验证任务")
            tapButton("收口验证任务")
            waitText("学习任务")
            scroll("问 AI · 带当前任务材料")
            tap("问 AI · 带当前任务材料")
            waitText("今天想弄懂什么？")
            rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("把第二条 Cache 映射的标题改一下")
            rule.onAllNodesWithContentDescription("发送", useUnmergedTree = true).onFirst().performClick()
            waitText("助手操作")
            // 从真正结果卡发起：点「查看概念卡」必须直达第二条，不能取列表第一项。
            tapButton("查看概念卡")
            waitText("自己的解释、例子和易混点")
            waitText("第二条解释")
            assertTrue(
                "必须打开被定位的第二条概念卡，而不是第一条",
                rule.onAllNodesWithText("第一条解释", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            capture("w02-two-same-title-cards", snapshot().conceptCards().map { it.id to it.explanation })
        }
    }

    /**
     * W02：PendingFocus 定位契约——写一次、消费一次；消费后不再残留，
     * 避免下次误触到上一次的实体。真正的定位效果在 W02_navigationOpensTheTargetWrong 验证。
     */
    @Test fun W02_pendingFocusIsConsumedExactlyOnce() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                vm.setFocus("note", "c2")
                assertEquals("c2", vm.pendingFocus.value?.id)
                assertEquals("note", vm.pendingFocus.value?.kind)
                val first = vm.consumeFocus()
                assertEquals("c2", first?.id)
                assertNull("消费后不应残留", vm.pendingFocus.value)
                assertNull("第二次消费应为空", vm.consumeFocus())
            }
        }
    }

    /** 从底部导航进入"复盘 → 错题与复习"，再打开错题本。错题本是 dialog，不是路由。 */
    private fun openWrongBank() {
        rule.waitForIdle()
        // Activity 重建后可能已经停在复盘页；先看这一页在不在。
        if (rule.onAllNodesWithText("学习回顾 / REVIEW", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) {
            waitText("今日")
            tap("复盘")
            waitText("学习回顾 / REVIEW")
        }
        tap("错题与复习")
        waitText("打开错题本 · 拍照/筛选/随机")
        tap("打开错题本 · 拍照/筛选/随机")
        waitText("错题本")
    }

    /**
     * W02：同名不同 ID 的两条错题，定位到第二条时打开的必须是第二条。
     * 这里验证的是"结果卡 → 错题详情"的定位效果，不是列表第一项。
     */
    @Test fun W02_navigationOpensTheTargetWrongNotTheFirstOne() {
        runBlocking(Dispatchers.IO) {
            val r = app.repository
            r.dao.putWrong(
                listOf(
                    WrongQuestion("wx1", "w-task", "n1", null, "概念不清", "同名题干A", "答A", day.toString(), false),
                    WrongQuestion("wx2", "w-task", "n2", null, "概念不清", "同名题干B", "答B", day.toString(), false)
                )
            )
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                vm.setFocus("wrong", "wx2")
            }
            openWrongBank()
            // 焦点是 wx2：详情应直接打开 wx2，而不是第一条。
            // 答案默认不展开，所以先用**题干**验证目标身份；展开后再看答案。
            waitText("同名题干B")
            assertTrue(
                "必须打开被定位的第二条错题，而不是第一条",
                rule.onAllNodesWithText("同名题干A", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            capture("w02-target-wrong-opened", snapshot().wrong.map { it.id })
        }
    }

    // ---------------------------------------------------------------- W03
    /**
     * W03：备份结果按钮文案必须与实际行为一致——它只是进入"数据与备份"，
     * 不能声称已经打开文件选择器。同时准备动作不能改数据。
     */
    @Test fun W03_backupHandoffDoesNotClaimItAlreadyExported() {
        // 本地替身传输：不需要真实 Key，也不发付费请求，只回一条 backup.prepare 的预览操作。
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                val content = "准备导出备份。\n" +
                    "```yanxu-action\n{\"tool\":\"backup.prepare\",\"requestId\":\"w03-b1\",\"args\":{}}\n```"
                val escaped = content.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                return AiHttpResponse(200, """{"choices":[{"message":{"content":"$escaped"},"finish_reason":"stop"}],"model":"synthetic","usage":{"prompt_tokens":1,"completion_tokens":1}}""")
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(transport, { "w03-test-key" }) })
            }
            waitText("今日")
            scroll("收口验证任务")
            tapButton("收口验证任务")
            waitText("学习任务")
            scroll("问 AI · 带当前任务材料")
            tap("问 AI · 带当前任务材料")
            waitText("今天想弄懂什么？")
            val input = rule.onAllNodes(hasSetTextAction()).onFirst()
            input.performTextInput("把这次学习备份导出")
            rule.onAllNodesWithContentDescription("发送", useUnmergedTree = true).onFirst().performClick()
            // 等待助手回复（替身/无 Key 时会给出错误或提示）
            rule.waitUntil(20000) {
                rule.onAllNodesWithText("助手操作", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            // 按钮文案必须是"打开数据与备份"，不能是"去选择备份位置"
            assertTrue(
                "备份按钮不得声称已打开选择器",
                rule.onAllNodesWithText("去选择备份位置", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "备份结果应有打开数据与备份入口",
                rule.onAllNodesWithText("打开数据与备份", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
            capture("w03-backup-button-label", snapshot().aiActions().map { it.tool to it.summary })
        }
    }

    // ---------------------------------------------------------------- W04
    /**
     * W04：41 个以上有错题的知识点时，第 41 个之后的知识点必须仍可被选中。
     *
     * 选择器是懒加载列表：第 45 项一开始并不在语义树里
     * （实测 performScrollToNode 报 "There are no existing nodes for that selector"）。
     * 所以这里先**滚动**到第 45 行（证明它滚动可达），
     * 再用搜索把它缩到唯一一行，然后点这一行。
     * 确认后按最终语义关闭选择器，筛选结果真的只剩那一个节点的题。
     */
    @Test fun W04_nodePickerCanSelectTheLastNodeBeyondForty() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openWrongBank()
            // 展开多维筛选
            tapTag("wrong-bank-filter-toggle")
            rule.waitForIdle()
            tapTag("wrong-bank-node-picker")
            waitText("选择知识点（45 项可选 · 已选 0）")
            // ① 滚动可达：第 45 行滚出来就能拿到
            scrollPickerTo("node-picker-row-n45", "极限第45节")
            assertTrue(
                "滚动后第 45 行应当在语义树里",
                rule.onAllNodesWithTag("node-picker-row-n45", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
            // ② 搜索也能定位到同一行（不依赖滚动位置）
            val search = rule.onAllNodesWithContentDescription("知识点搜索框", useUnmergedTree = true)
            search.onFirst().performTextInput("45")
            rule.waitForIdle()
            waitTextContaining("极限第45节")
            // ③ 点实际的行：选中状态必须真的变化
            checkRowInPicker("极限第45节", "n45")
            waitText("选择知识点（45 项可选 · 已选 1）")
            // ④ 按最终语义关闭：点「确定」后选择器必须消失
            tapButton("确定（1）")
            rule.waitForIdle()
            assertTrue(
                "确认后知识点选择器应当关闭",
                rule.onAllNodesWithText("选择知识点（45 项可选 · 已选 1）", useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty()
            )
            // 断言筛选生效：只显示 1 题，且是 w45
            waitFilterCount(1)
            // 列表过滤后要滚一下，懒加载列表才会把这一条组合出来
            scrollIntoView("题干45", substring = true)
            assertTrue(
                "第 45 个知识点应出现在筛选结果里",
                rule.onAllNodesWithText("题干45", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
            assertTrue(
                "其他节点的题不应出现在筛选结果里",
                rule.onAllNodesWithText("题干1", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            capture("w04-node-45-selected", snapshot().wrong.map { it.id })
        }
    }

    /**
     * W04：选择器的边界——多选、无匹配、清空、取消。
     * 取消不应改主面板的筛选；无匹配要有明确提示；多选要能同时勾两项。
     *
     * 两次搜索都用不与错题本列表同名的项（列表里可见的是前几行），
     * 避免“同名两处”造成的定位歧义。
     */
    @Test fun W04_nodePickerHandlesMultiSelectNoMatchAndCancel() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openWrongBank()
            tapTag("wrong-bank-filter-toggle")
            rule.waitForIdle()
            tapTag("wrong-bank-node-picker")
            waitText("选择知识点（45 项可选 · 已选 0）")
            val search = rule.onAllNodesWithContentDescription("知识点搜索框", useUnmergedTree = true)
            assertEquals("选择器里应当只有一个搜索框", 1, search.fetchSemanticsNodes().size)
            // 多选：两次搜索各勾一项
            search.onFirst().performTextInput("45")
            rule.waitForIdle()
            checkRowInPicker("极限第45节", "n45")
            waitText("选择知识点（45 项可选 · 已选 1）")
            search.onFirst().performTextReplacement("44")
            rule.waitForIdle()
            checkRowInPicker("极限第44节", "n44")
            waitText("选择知识点（45 项可选 · 已选 2）")
            // 清空
            tapButton("清空")
            waitText("选择知识点（45 项可选 · 已选 0）")
            // 无匹配：必须给出明确提示，不能静默空列表
            search.onFirst().performTextInput("不存在的知识点")
            rule.waitForIdle()
            waitTextContaining("没有匹配")
            // 勾一项后取消：主面板的筛选必须保持原样
            search.onFirst().performTextReplacement("45")
            rule.waitForIdle()
            checkRowInPicker("极限第45节", "n45")
            tapButton("取消")
            rule.waitForIdle()
            assertTrue(
                "取消后不应留下已选节点",
                rule.onAllNodesWithText("已选：", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            waitFilterCount(45)
            capture("w04-picker-cancelled", snapshot().wrong.size)
        }
    }

    // ---------------------------------------------------------------- W05
    /**
     * W05：主筛选面板保存多维组合 → **Activity 重建** → 一键应用，范围仍然一致。
     *
     * 注意：`ActivityScenario.recreate()` 只证明 Activity 重建，**不等于进程重启**。
     * 真正的进程重启验证在另一个类 `ClosureW05RestartCheck` 里分两阶段做，
     * 中间由外部真正 force-stop 并重新拉起，不在同一次 instrumentation 里自杀。
     */
    @Test fun W05_savedMultiDimensionFilterSurvivesRecreate() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openWrongBank()
            tapTag("wrong-bank-filter-toggle")
            rule.waitForIdle()
            // 多维组合：科目 + 错因 + 知识点（复盘页也有同名 chip，只点错题本里的）
            tapTag("wrong-bank-subject-math")
            tapTag("wrong-bank-error-概念不清")
            capture("w05-filter-chips", mapOf("note" to "科目/错因 chip 点击后的状态"))
            pickNodeInPicker("45", "极限第45节", "n45")
            waitText("选择知识点（45 项可选 · 已选 1）")
            tapButton("确定（1）")
            rule.waitForIdle()
            waitFilterCount(1)
            // 保存当前筛选（复盘页与错题本页同名，只点错题本对话框里的那个）
            tapTag("wrong-bank-save-filter")
            waitText("保存这组筛选")
            // 确认后选择器必须已经关闭，否则它会留在栈上继续占着输入框。
            assertTrue(
                "确认后知识点选择器应当关闭",
                rule.onAllNodesWithText("选择知识点（45 项可选 · 已选 1）", useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty()
            )
            // 名称框：错题本主面板本身没有输入框，此时全树里唯一的输入框就是保存对话框的名称框；
            // 取最后一个（对话框是最后组合进来的窗口），并把它当前内容记下来做诊断。
            val fields = rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
            capture("w05-save-dialog", mapOf("fields" to fields.size, "texts" to fields.map { editableTextOf(it) }))
            val nameField = fields.lastOrNull()
                ?: throw AssertionError("保存对话框里没有名称输入框（共 ${fields.size} 个输入框）")
            // 先收掉软键盘：上一个搜索框残留的输入法组合文本可能已经落到这个框里，
            // 不收键盘就写入，后面会拿到"旧名+新名"。
            hideKeyboard()
            // 用**替换**而不是追加：名称框里可能已经有内容（预填名或输入法残留），
            // 追加会得到"旧名+新名"，后面按名字查就查不到。
            rule.onNode(SemanticsMatcher("名称输入框") { it.id == nameField.id }, useUnmergedTree = true)
                .performTextReplacement("收口保存筛选")
            rule.waitForIdle()
            // 输入后软键盘还开着，会盖住对话框底部的「保存」按钮；先收键盘再点。
            hideKeyboard()
            tapButton("保存")
            awaitSaved { snapshot().savedReviewFilters().any { it.name == "收口保存筛选" } }
            val saved = snapshot().savedReviewFilters().first { it.name == "收口保存筛选" }
            // 名称必须是替换后的完整名字，不能是"预填文字+新名字"拼出来的
            assertEquals("收口保存筛选", saved.name)
            assertEquals(listOf("n45"), saved.nodeIds)
            assertEquals(listOf("math"), saved.subjectIds)
            assertEquals(listOf("概念不清"), saved.errorTypes)
            assertEquals("unresolved", saved.status)

            // Activity 重建后规则仍在
            scenario.recreate()
            openWrongBank()
            // 筛选面板是 rememberSaveable 的，重建后可能**仍然是展开的**；
            // 不看状态就再点一次开关，会把它折叠掉，后面的「清除筛选」就没了。
            val panelExpanded = rule.onAllNodesWithTag("wrong-bank-clear-filter", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
            if (!panelExpanded) {
                tapTag("wrong-bank-filter-toggle")
                rule.waitForIdle()
            }
            // 先把当前条件清空，证明应用保存的规则时没有残留上一组条件
            tapTag("wrong-bank-clear-filter")
            rule.waitForIdle()
            waitFilterCount(45)
            // 一键应用保存的筛选（复盘页背景里也有同名 chip，按保存记录 id 精确定位）
            val savedId = snapshot().savedReviewFilters().first { it.name == "收口保存筛选" }.id
            tapTag("wrong-bank-saved-filter-$savedId")
            rule.waitForIdle()
            waitFilterCount(1)
            // 列表被过滤成一条后，懒加载列表要滚一下才把这条题组合出来
            scrollIntoView("题干45", substring = true)
            assertTrue(
                "应用保存的筛选后应只剩第 45 项的题",
                rule.onAllNodesWithText("题干45", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
            assertTrue(
                "应用保存的筛选后不应出现别的节点的题",
                rule.onAllNodesWithText("题干1", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            capture("w05-saved-filter-applied", saved)
        }
    }

    /**
     * W05：旧格式筛选记录必须能读、能用、不丢原数据。
     */
    @Test fun W05_legacySavedFilterStillApplies() {
        runBlocking(Dispatchers.IO) {
            val legacy = """
                {"id":"legacy-1","name":"旧格式计组","subject":"cs","status":"unresolved","errorType":"概念不清","createdAt":1}
            """.trimIndent()
            app.repository.putRecord("saved-review-filters", listOf(
                app.repository.gson.fromJson(legacy, SavedReviewFilter::class.java)
            ))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openWrongBank()
            tapTag("wrong-bank-filter-toggle")
            rule.waitForIdle()
            assertTrue(
                "旧格式筛选应仍出现在可应用列表里",
                rule.onAllNodesWithText("旧格式计组", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
            val saved = snapshot().savedReviewFilters().first { it.id == "legacy-1" }
            assertEquals(listOf("cs"), saved.normalized().subjectIds)
            assertEquals(listOf("概念不清"), saved.normalized().errorTypes)
            capture("w05-legacy-filter", saved.normalized())
        }
    }
}
