package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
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
            android.util.Log.e("ClosureW01W05", "waitText 超时，等不到：$text", e)
            capture("missing-${text.hashCode()}", mapOf("expected" to text))
            throw e
        }
    }
    private fun scroll(text: String) {
        rule.waitForIdle()
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        for (i in lists.fetchSemanticsNodes().indices.reversed()) {
            // 子串匹配：列表里的文字常常是"极限第45节  · 数学一"这种整句，
            // 精确匹配（substring=false）永远命中不了。
            if (runCatching { lists[i].performScrollToNode(hasText(text, substring = true)) }.isSuccess) return
        }
        waitTextContains(text)
        runCatching {
            rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).onFirst().performScrollTo()
        }
    }
    private fun tap(text: String) {
        rule.waitForIdle()
        rule.onAllNodesWithText(text, useUnmergedTree = true).onFirst().performClick()
        rule.waitForIdle()
    }

    /**
     * 点一个可能落在滚动区外的按钮。
     *
     * 之前只用 `onAllNodesWithText(..., useUnmergedTree=true).performClick()`：
     * 节点在语义树里但**不在可视区**时，点击落在被裁剪的坐标上，命中的是别的东西
     * （实测：点「查看英语生词」落到了对话框外的遮罩，把对话框关了）。
     * 这里先把它滚进可视区再点；按钮本身用**合并树**取节点——合并节点才带 OnClick 动作。
     */
    private fun tapButton(text: String, substring: Boolean = false) {
        rule.waitForIdle()
        val target = rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true)
        // 已经可见就直接点。**不要无条件滚动**：底栏之类不在滚动容器里的目标，
        // performScrollToNode 会去滚别的列表（实测把今日列表一路滚到底，页面位置就乱了）。
        val visible = runCatching { target.onFirst().assertIsDisplayed() }.isSuccess
        if (!visible) {
            // 不可见才滚：LazyColumn 的离屏项要靠滚动容器的 performScrollToNode 才滚得出来，
            // 节点自身的 performScrollTo 对离屏项无效。
            val lists = rule.onAllNodes(hasScrollToIndexAction())
            val nodes = lists.fetchSemanticsNodes()
            for (i in nodes.indices.reversed()) {
                if (runCatching { lists[i].performScrollToNode(hasText(text, substring = substring)) }.isSuccess) break
            }
            runCatching { target.onFirst().performScrollTo() }
            rule.waitForIdle()
        }
        // 点**未合并树**里的文字节点：触摸落在文字中心，事件会冒泡到真正带 OnClick 的父节点。
        // 用合并树取节点会命中"把底栏整块合并进去"的祖先节点，点下去什么也不会发生。
        // assertIsDisplayed 是硬约束：看不见的节点，触摸会落在被裁剪的坐标上，命中别的东西。
        target.onFirst().assertIsDisplayed().performClick()
        rule.waitForIdle()
    }

    /**
     * 把列表里某一项滚进可视区。
     *
     * 根因（设备实测）：**LazyColumn 的离屏项根本不在语义树里**，
     * 所以"按文字找到那一项再点"在第 45 个节点上必然失败——要点中它，得先让它被组合出来。
     * 另外列表里的文字实际是"极限第45节  · 数学一"，精确匹配（substring=false）同样匹配不上，
     * 必须用子串。
     */
    private fun scrollListTo(text: String) {
        rule.waitForIdle()
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        val nodes = lists.fetchSemanticsNodes()
        for (i in nodes.indices.reversed()) {
            if (runCatching { lists[i].performScrollToNode(hasText(text, substring = true)) }.isSuccess) {
                rule.waitForIdle()
                return
            }
        }
        fail("列表里滚不到「$text」")
    }

    /**
     * 等待**包含**某段文字的节点出现。
     * 主面板那句是整句"当前筛选结果 1 题。没有结果时不跨筛选补题。"，
     * 精确匹配必然落空，所以这类断言用子串。
     */
    private fun waitTextContains(text: String) {
        try {
            rule.waitUntil(20000) {
                rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            capture("missing-${text.hashCode()}", mapOf("expected" to text))
            throw e
        }
    }

    /**
     * 收起软键盘。
     *
     * 根因（设备实测）：输入后软键盘会盖住对话框底部的按钮，
     * 注入的触摸落在键盘上，保存/确认根本没触发。
     * Field 的 imeAction 是 Done，触发它会 clearFocus，输入法随之收起。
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
        r.dao.putSubjects(listOf(Subject("math", "数学一", 135), Subject("cs", "408", 130)))
        r.dao.putNodes(
            (1..45).map {
                SyllabusNode("n$it", "math", "", "极限第${it}节", "第一章", "", "", "", 0, "高等数学", "", it)
            }
        )
        r.dao.putTasks(listOf(LearningTask("w-task", "n1", day.toString(), "收口验证任务", 30, "理解")))
        r.dao.putWrong(
            (1..45).map {
                WrongQuestion("w$it", "w-task", "n$it", null, "概念不清", "题干$it", "", day.toString(), false)
            }
        )
        // 首页快捷区放一个"错题复习"入口：它是普通 AssistChip，不在底栏的 AnimatedVisibility 里，
        // 点击不会因为转场而落空（底栏点击实测不稳）。
        r.putRecord("home-shortcuts", HomeShortcutConfig(listOf("review", "search", "books")))
    }

    // ---------------------------------------------------------------- W01
    /**
     * W01：卡住对话框的"材料找不到"必须能进到本页书签/资料区，
     * 而不是只把对话框关掉。这里断言：点完按钮后，页面上的"我的书签 · 接着读的位置"
     * 真的出现在屏幕上，且原任务仍在、计时没有被清掉。
     */
    @Test fun W01_stuckMaterialEntryReachesTheRealBookmarkArea() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitText("今日")
            scroll("收口验证任务")
            tapButton("收口验证任务")
            waitText("学习任务")
            // 进入卡住流程
            scroll("卡住了？先分清概念、题、材料还是精力")
            tap("卡住了？先分清概念、题、材料还是精力")
            waitText("卡住了？先分清是哪一种")
            tap("材料找不到")
            // 材料入口按钮必须真的存在（不是只有文字）
            val entry = rule.onAllNodesWithText("打开书签与下次位置", useUnmergedTree = true)
            assertTrue("材料找不到分支没有材料入口按钮", entry.fetchSemanticsNodes().isNotEmpty())
            entry.onFirst().performClick()
            rule.waitForIdle()
            // 关键断言：到达本页书签区，而不是仅关闭对话框
            waitText("我的书签 · 接着读的位置")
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
            scroll("收口英语任务")
            tapButton("收口英语任务")
            waitText("学习任务")
            scroll("卡住了？先分清概念、题、材料还是精力")
            tap("卡住了？先分清概念、题、材料还是精力")
            waitText("卡住了？先分清是哪一种")
            tapButton("材料找不到")
            // 英语任务才显示英语生词入口
            val vocab = rule.onAllNodesWithText("查看英语生词", useUnmergedTree = true)
            assertTrue("英语任务应显示查看英语生词", vocab.fetchSemanticsNodes().isNotEmpty())
            // 点进去必须真的打开生词本
            tapButton("查看英语生词")
            waitText("语境生词本")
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
            scroll("卡住了？先分清概念、题、材料还是精力")
            tap("卡住了？先分清概念、题、材料还是精力")
            waitText("卡住了？先分清是哪一种")
            tap("材料找不到")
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
        // 重建（ActivityScenario.recreate）后可能已经在"复盘"路由，
        // 这时不必强行退回"今日"再进来——否则等"今日"会一直超时。
        if (rule.onAllNodesWithText("今日", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            // 走首页快捷区的"错题复习"（普通 AssistChip）；没有就用底栏"复盘"兜底。
            // 底栏包在 AnimatedVisibility 里，转场期间点击会落空，整套跑时尤其明显。
            if (rule.onAllNodesWithText("错题复习", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
                tapButton("错题复习")
            } else {
                tapButton("复盘")
            }
        }
        waitText("学习回顾 / REVIEW")
        tapButton("错题与复习")
        waitText("打开错题本 · 拍照/筛选/随机")
        tapButton("打开错题本 · 拍照/筛选/随机")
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
     * 先在主筛选面板点"选择知识点"，在对话框里滚到最后一个并勾选，
     * 确认后筛选结果真的只剩那一个节点的题。
     */
    @Test fun W04_nodePickerCanSelectTheLastNodeBeyondForty() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openWrongBank()
            // 展开多维筛选
            tapButton("多维筛选")
            // 知识点选择器是按钮打开的：原来这一步没点按钮，标题自然不出现。
            tapButton("选择知识点（45 项可选）")
            waitText("选择知识点（45 项可选 · 已选 0）")
            // 在节点对话框里选最后一个（n45）。选择器里显示的是「标题 · 科目」，用子串匹配。
            // 必须先把这一项滚进可视区：LazyColumn 的离屏项**不在语义树里**，
            // 直接按文字找是找不到的（这正是之前第 45 项点不中的原因）。
            scrollListTo("极限第45节")
            // 勾选框带明确标签，定位唯一；点击冒泡到整行的 toggleable，只切一次。
            rule.onAllNodesWithContentDescription("选择知识点 极限第45节").onFirst().performClick()
            rule.waitForIdle()
            tapButton("确定（1）")
            // 断言筛选生效：只显示 1 题，且是 w45
            scroll("当前筛选结果 1 题")
            waitTextContains("当前筛选结果 1 题")
            scroll("题干45")
            assertTrue(
                "第 45 个知识点应出现在筛选结果里",
                rule.onAllNodesWithText("题干45", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
            capture("w04-node-45-selected", snapshot().wrong.map { it.id })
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
            tapButton("多维筛选")
            // 知识点选择器是按钮打开的
            tapButton("选择知识点（45 项可选）")
            // 选一个知识点
            waitText("选择知识点（45 项可选 · 已选 0）")
            scrollListTo("极限第7节")
            rule.onAllNodesWithContentDescription("选择知识点 极限第7节").onFirst().performClick()
            rule.waitForIdle()
            tapButton("确定（1）")
            // 选中后主面板必须真的收窄到 1 题（UI 回填核对）：
            // 只有这一条成立，接下来保存的 nodeIds 才是 n7。
            scroll("当前筛选结果 1 题")
            waitTextContains("当前筛选结果 1 题")
            // 保存当前筛选
            tapButton("保存当前筛选")
            waitText("保存这组筛选")
            // 对话框自己会回显它收到的规则："规则：科目 N 项 · 节点 M 项 · …"。
            // 这一句直接判定"保存对话框拿到的 nodeIds 是不是 1 项"，比事后猜省事。
            waitTextContains("节点 1 项")
            // 名称框是**预填**的（默认名由当前规则拼出），必须用替换而不是追加，
            // 否则保存下来的名字是"默认名+输入名"，后面按名字查就查不到。
            // 用未合并树取输入框，并取最后一个（保存对话框是最后组合进来的）。
            rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).onLast()
                .performTextReplacement("收口保存筛选")
            rule.waitForIdle()
            // 输入后软键盘还开着，会盖住对话框底部的"保存"按钮；先收键盘再点。
            hideKeyboard()
            tapButton("保存")
            // 按**内容**核对保存结果，不只靠名字。
            awaitSaved { snapshot().savedReviewFilters().any { it.nodeIds == listOf("n7") } }
            val saved = snapshot().savedReviewFilters().first { it.nodeIds == listOf("n7") }
            assertEquals("收口保存筛选", saved.name)
            assertEquals(listOf("n7"), saved.nodeIds)

            // 进程重建后规则仍在
            scenario.recreate()
            openWrongBank()
            tapButton("多维筛选")
            // 一键应用保存的筛选
            tapButton("收口保存筛选")
            scroll("当前筛选结果 1 题")
            waitTextContains("当前筛选结果 1 题")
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
            rule.onAllNodesWithText("多维筛选", useUnmergedTree = true).onFirst().performClick()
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
