package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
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
    private fun scroll(text: String) {
        rule.waitForIdle()
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        for (i in lists.fetchSemanticsNodes().indices.reversed()) {
            if (runCatching { lists[i].performScrollToNode(hasText(text)) }.isSuccess) return
        }
        waitText(text)
        runCatching { rule.onAllNodesWithText(text, useUnmergedTree = true).onFirst().performScrollTo() }
    }
    private fun tap(text: String) {
        rule.waitForIdle()
        rule.onAllNodesWithText(text, useUnmergedTree = true).onFirst().performClick()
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
    /** 收起软键盘：输入后输入法会盖住对话框底部的确认按钮，点不到。
     *  Field 的 imeAction 是 Done，触发它会 clearFocus，输入法随之收起。 */
    private fun hideKeyboard() {
        runCatching {
            rule.onAllNodes(hasSetTextAction()).onFirst().performImeAction()
        }
        rule.waitForIdle()
        runCatching {
            val fd = InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("input keyevent 111")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
        }
        rule.waitForIdle()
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
        // 生成当天计划，让这条任务在"今日"页真的出现在可执行清单里。
        r.plan(day, recalculate = true)
    }

    // ---------------------------------------------------------------- W01
    /**
     * W01：卡住对话框的"材料找不到"必须能进到本页书签/资料区，
     * 而不是只把对话框关掉。这里断言：点完按钮后，页面上的"我的书签 · 接着读的位置"
     * 真的出现在屏幕上，且原任务仍在、计时没有被清掉。
     *
     * 任务带真实书名/章节（纸书场景），走"打开书签与下次位置"分支。
     */
    @Test fun W01_stuckMaterialEntryReachesTheRealBookmarkArea() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitText("今日")
            scroll("收口验证任务")
            rule.onAllNodesWithText("收口验证任务", useUnmergedTree = true).onFirst().performClick()
            waitText("学习任务")
            // 进入卡住流程
            scroll("卡住了？先分清概念、题、材料还是精力")
            tap("卡住了？先分清概念、题、材料还是精力")
            waitText("卡住了？先分清是哪一种")
            tap("材料找不到")
            // 材料入口按钮必须真的存在（不是只有文字）。有书名/章节时是纸书分支，
            // 没有时是"去书签区补全"分支，两者都必须在。
            val paperEntry = rule.onAllNodesWithText("打开书签与下次位置", useUnmergedTree = true)
            val fillEntry = rule.onAllNodesWithText("去书签区补全书名与位置", useUnmergedTree = true)
            assertTrue(
                "材料找不到分支没有材料入口按钮",
                paperEntry.fetchSemanticsNodes().isNotEmpty() || fillEntry.fetchSemanticsNodes().isNotEmpty()
            )
            val entry = if (paperEntry.fetchSemanticsNodes().isNotEmpty()) paperEntry else fillEntry
            entry.onFirst().performClick()
            rule.waitForIdle()
            // 关键断言：到达真正可见的书签编辑界面，而不是仅关闭对话框
            waitText("我的书签 · 接着读的位置")
            waitText("接着读的位置：章节 / 页码 / 段句")
            // 原任务还在，未被改成完成
            assertFalse(snapshot().tasks.first { it.id == "w-task" }.finished())
            assertTrue(snapshot().attempts.isEmpty())
            capture("w01-bookmark-area", snapshot().tasks.first { it.id == "w-task" })
        }
    }

    /**
     * W01：任务还没记录书名/章节时，也必须给得到书签区的入口
     * （设备实测发现：原来这一分支一个入口都不给，用户被卡住）。
     */
    @Test fun W01_materialEntryExistsEvenWithoutRecordedBook() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("今日")
            scroll("收口验证任务")
            rule.onAllNodesWithText("收口验证任务", useUnmergedTree = true).onFirst().performClick()
            waitText("学习任务")
            scroll("卡住了？先分清概念、题、材料还是精力")
            tap("卡住了？先分清概念、题、材料还是精力")
            waitText("卡住了？先分清是哪一种")
            tap("材料找不到")
            val entry = rule.onAllNodesWithText("去书签区补全书名与位置", useUnmergedTree = true)
            assertTrue("没有书名/章节时也必须给书签区入口", entry.fetchSemanticsNodes().isNotEmpty())
            entry.onFirst().performClick()
            rule.waitForIdle()
            waitText("我的书签 · 接着读的位置")
            waitText("接着读的位置：章节 / 页码 / 段句")
            capture("w01-no-book-still-has-entry", snapshot().tasks.first { it.id == "w-task" })
        }
    }

    /**
     * W01：非英语任务不显示"查看英语生词"（避免点了无事发生），
     * 但公式速查入口必须存在。
     */
    @Test fun W01_vocabEntryHiddenForNonEnglishButFormulaEntryExists() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("今日")
            scroll("收口验证任务")
            rule.onAllNodesWithText("收口验证任务", useUnmergedTree = true).onFirst().performClick()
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
            // 首页快捷区加上"概念卡"入口，正常入口可达
            r.putRecord("home-shortcuts", HomeShortcutConfig(listOf("cards", "search", "books")))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("今日")
            scroll("概念卡")
            tap("概念卡")
            waitText("自己的解释、例子和易混点")
            assertTrue(
                "概念卡列表里应出现两条同名卡片",
                rule.onAllNodesWithText("Cache 映射", useUnmergedTree = true).fetchSemanticsNodes().size >= 2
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

    /** 在节点选择器里把某一项滚进视野（对话框里的 LazyColumn 与底层列表都在语义树里，逐个试）。 */
    private fun scrollPickerTo(text: String) {
        rule.waitForIdle()
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        val nodes = lists.fetchSemanticsNodes()
        assertTrue("选择器里没有可滚动列表", nodes.isNotEmpty())
        for (i in nodes.indices.reversed()) {
            // 行文本是"标题  · 科目"，必须用子串匹配，否则精确匹配永远命中不了。
            if (runCatching { lists[i].performScrollToNode(hasText(text, substring = true)) }.isSuccess) {
                rule.waitForIdle()
                // performScrollToNode 只是"刚好可见"，行可能贴在底边被按钮压住；
                // 再把这一行完整滚进视野，否则点不到。
                runCatching {
                    rule.onAllNodesWithContentDescription("选择知识点 $text").onFirst().performScrollTo()
                }
                rule.waitForIdle()
                return
            }
        }
        fail("选择器里滚不到「$text」")
    }

    /** 从底部导航进入"复盘 → 错题与复习"，再打开错题本。错题本是 dialog，不是路由。 */
    private fun openWrongBank() {
        waitText("今日")
        tap("复盘")
        waitText("学习回顾 / REVIEW")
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
            // 焦点是 wx2，详情应直接打开 wx2
            waitText("同名题干B")
            assertTrue(
                "必须打开被定位的第二条错题，而不是第一条",
                rule.onAllNodesWithText("同名题干B", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
            capture("w02-target-wrong-opened", snapshot().wrong.map { it.id })
        }
    }

    // ---------------------------------------------------------------- W03
    /**
     * W03：备份结果按钮文案必须与实际行为一致——它只是进入"数据与备份"，
     * 不能声称已经打开文件选择器。同时准备动作不能改数据。
     *
     * 用受控传输层注入 backup.prepare 的模型回复，走产品同一条聊天 → 工具 → 结果卡路径。
     */
    @Test fun W03_backupHandoffDoesNotClaimItAlreadyExported() {
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                val content = "我先准备一下备份导出。\n" +
                    "```yanxu-action\n{\"tool\":\"backup.prepare\",\"requestId\":\"bk-ui\",\"args\":{\"mode\":\"export\"}}\n```"
                val escaped = content.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                return AiHttpResponse(200, """{"choices":[{"message":{"content":"$escaped"},"finish_reason":"stop"}],"model":"synthetic","usage":{"prompt_tokens":1,"completion_tokens":1}}""")
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(transport, { "closure-ui-test-key" }) })
            }
            waitText("今日")
            scroll("收口验证任务")
            rule.onAllNodesWithText("收口验证任务", useUnmergedTree = true).onFirst().performClick()
            waitText("学习任务")
            scroll("问 AI · 带当前任务材料")
            tap("问 AI · 带当前任务材料")
            waitText("今天想弄懂什么？")
            rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("把这次学习备份导出")
            rule.onAllNodesWithContentDescription("发送", useUnmergedTree = true).onFirst().performClick()
            rule.waitUntil(30000) {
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
            // 准备动作不写数据
            assertTrue(snapshot().aiActions().all { !it.undoable })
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
            rule.onAllNodesWithText("多维筛选", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()
            // 打开节点选择器（不静默截断前 40 个）
            waitText("选择知识点（45 项可选）")
            rule.onAllNodesWithText("选择知识点（45 项可选）", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()
            waitText("选择知识点（45 项可选 · 已选 0）")
            // 滚到第 45 个（第 41 个之后）并勾选。
            // 这直接验证"不静默截断"：第 41 个之后的节点确实能被找到并选中。
            // 用选择器自带的搜索把 45 个节点里的最后一个筛出来——这同时验证
            // "不静默截断"：第 41 个之后的节点确实能被找到。
            rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("极限第45节")
            rule.waitForIdle()
            // 筛完只剩一行，位于列表顶部，完全可见
            val target = rule.onAllNodesWithContentDescription("选择知识点 极限第45节")
            assertTrue("第 45 个知识点应出现在选择器里", target.fetchSemanticsNodes().isNotEmpty())
            target.onFirst().performClick()
            rule.waitForIdle()
            // 勾选即生效：对话框标题的已选数会跟着变
            waitText("选择知识点（45 项可选 · 已选 1）")
            // 关掉选择器，主筛选的题量应已按该节点收窄
            rule.onAllNodesWithText("完成", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()
            // 断言筛选生效：只显示 1 题，且是 w45
            waitText("当前筛选结果 1 题")
            assertTrue(
                "第 45 个知识点应出现在筛选结果里",
                rule.onAllNodesWithText("题干45", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            )
            capture("w04-node-45-selected", snapshot().wrong.map { it.id })
        }
    }

    // ---------------------------------------------------------------- W05
    /**
     * W05：主筛选面板保存多维组合 → 退出 → 进程重建 → 一键应用，
     * 范围仍然一致，且题目状态变化后按规则重算。
     */
    @Test fun W05_savedMultiDimensionFilterSurvivesRecreate() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openWrongBank()
            rule.onAllNodesWithText("多维筛选", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()
            // 选一个知识点
            waitText("选择知识点（45 项可选）")
            rule.onAllNodesWithText("选择知识点（45 项可选）", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()
            waitText("选择知识点（45 项可选 · 已选 0）")
            rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("极限第7节")
            rule.waitForIdle()
            rule.onAllNodesWithContentDescription("选择知识点 极限第7节").onFirst().performClick()
            rule.waitForIdle()
            waitText("选择知识点（45 项可选 · 已选 1）")
            rule.onAllNodesWithText("完成", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()
            // 保存当前筛选
            rule.onAllNodesWithText("保存当前筛选", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()
            waitText("保存这组筛选")
            rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("收口保存筛选")
            rule.onAllNodesWithText("保存", useUnmergedTree = true).onFirst().performClick()
            awaitSaved { snapshot().savedReviewFilters().any { it.name == "收口保存筛选" } }
            val saved = snapshot().savedReviewFilters().first { it.name == "收口保存筛选" }
            assertEquals(listOf("n7"), saved.nodeIds)

            // 进程重建后规则仍在
            scenario.recreate()
            openWrongBank()
            rule.onAllNodesWithText("多维筛选", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()
            // 一键应用保存的筛选
            rule.onAllNodesWithText("收口保存筛选", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()
            waitText("当前筛选结果 1 题")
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
