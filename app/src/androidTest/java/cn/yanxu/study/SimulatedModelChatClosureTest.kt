package cn.yanxu.study

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.AiActionIndexEntry
import cn.yanxu.study.data.AiActionRecord
import cn.yanxu.study.data.AiHttpResponse
import cn.yanxu.study.data.AiTransport
import cn.yanxu.study.data.ChatAttachment
import cn.yanxu.study.data.ChatMessage
import cn.yanxu.study.data.ConceptCard
import cn.yanxu.study.data.DeepSeekService
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.aiAction
import cn.yanxu.study.data.aiActions
import cn.yanxu.study.data.chatSession
import cn.yanxu.study.data.chatSessions
import cn.yanxu.study.data.conceptCards
import cn.yanxu.study.data.deleteChatSession
import cn.yanxu.study.data.operations
import cn.yanxu.study.data.putRecord
import cn.yanxu.study.data.saveChatSession
import cn.yanxu.study.engine.VocabEntry
import cn.yanxu.study.engine.vocabEntries
import cn.yanxu.study.ui.StudyViewModel
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * 聊天闭环验收（**受控替身模型**驱动）。
 *
 * 重要且不可省略的限定：
 * 本文件**不构成**真实 DeepSeek 端到端证据。本轮用户明确不提供 API 密钥、并禁止任何付费调用，
 * 因此「模型一侧」由本地脚本替身扮演；被验收的是 **App 自己那一半**：
 * 真实聊天入口 → 真实系统提示词与工具目录 → 真实 yanxu-action 协议解析 → 真实参数校验 →
 * 真实预览/确认 → 真实领域写入 → 真实读回 → 真实撤回 → 真实冲突保护 → 真实操作记录。
 *
 * 替身只替换传输层（AiTransport），不替换任何本地执行逻辑；App 仍然按真实协议校验工具名、
 * 字段、类型与授权范围，任何不合法的工具块都会被真实拒绝。
 */
class SimulatedModelChatClosureTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo: Repository get() = app.repository
    private val model = ScriptedModel()

    private companion object {
        const val CARD1 = "acc-c1"
        const val CARD2 = "acc-c2"
        const val VOCAB_MEANING = "acc-vocab-meaning"
        const val VOCAB_DELETE = "acc-vocab-delete"
        const val CARD_TITLE = "验收概念卡 Cache 映射"
        const val CARD_TITLE_NEW = "验收概念卡 Cache 映射（已更正）"
        const val MEANING_OLD = "缓存"
        const val MEANING_NEW = "缓存（已修订）"
        const val MEANING_MANUAL = "手动改过的释义"

        /** 只用来识别"本轮/历次同标记"合成数据，清理时按这些标记精确删除，不碰其它记录。 */
        val MARKERS = listOf("acc-c1", "acc-c2", "acc-vocab-meaning", "acc-vocab-delete", "验收概念卡", "acceptance-cache", "acceptance-obsolete", "只分析怎么改")
    }

    // ------------------------------------------------------------------ 夹具

    private var originalVocab: List<VocabEntry>? = null
    private var originalVocabPresent = false

    @Before
    fun setUp() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val s = repo.snapshot()
        originalVocabPresent = s.versions.any { it.id == "vocab-book" }
        originalVocab = s.vocabEntries()
        val now = System.currentTimeMillis()
        repo.putRecord("concept-card:$CARD1", ConceptCard(CARD1, CARD_TITLE, "第一条解释", "", "", "", now, now))
        repo.putRecord("concept-card:$CARD2", ConceptCard(CARD2, CARD_TITLE, "第二条解释", "", "", "", now, now))
        seedVocab()
    }

    @After
    fun tearDown() = runBlocking(Dispatchers.IO) {
        // 1) 合成领域记录
        repo.dao.deleteVersion("concept-card:$CARD1")
        repo.dao.deleteVersion("concept-card:$CARD2")
        if (originalVocabPresent) repo.putRecord("vocab-book", originalVocab.orEmpty())
        else repo.dao.deleteVersion("vocab-book")
        // 2) 本轮（或历次同标记）产生的聊天会话
        val snapshot = repo.snapshot()
        snapshot.chatSessions()
            .filter { session ->
                session.messages.any { message -> MARKERS.any { message.text.contains(it) } } ||
                    session.messages.any { message -> message.attachments.any { it.fileName.startsWith("acc-") } }
            }
            .forEach { repo.deleteChatSession(it.id) }
        // 3) 本轮产生的助手操作记录 + 索引
        val actions = snapshot.aiActions().filter { record -> MARKERS.any { record.request.contains(it) } }
        actions.forEach { record ->
            repo.dao.deleteVersion("ai-action:${record.id}")
            if (record.requestId.isNotBlank()) repo.dao.deleteVersion("ai-action-req:${record.requestId}")
        }
        val myIds = actions.map { it.id }.toSet()
        val kept = repo.snapshot().aiActions()
        repo.putRecord("ai-action-index", kept.map {
            AiActionIndexEntry(it.id, it.requestId, it.tool, it.status, it.createdAt, it.summary)
        })
        // 4) 操作记录条目：只删带本轮标记或指向本轮操作记录的
        val ops = repo.snapshot().operations().filter { entry ->
            val hit = MARKERS.any { entry.target.contains(it) || entry.detail.contains(it) }
            val undoOfMine = entry.kind == "ai-undo-local" && entry.target in myIds
            !(hit || undoOfMine)
        }
        repo.putRecord("operation-log", ops)
        // 5) 合成附件文件
        File(repo.context.filesDir, "chat-files").listFiles()
            ?.filter { it.name.startsWith("acc-") }
            ?.forEach { it.delete() }
        Unit
    }

    private suspend fun seedVocab(meaning: String = MEANING_OLD) {
        val keep = repo.snapshot().vocabEntries().filterNot { it.id == VOCAB_MEANING || it.id == VOCAB_DELETE }
        repo.putRecord("vocab-book", keep + listOf(
            VocabEntry(VOCAB_MEANING, "acceptance-cache", "The acceptance cache stores synthetic data only.", meaning),
            VocabEntry(VOCAB_DELETE, "acceptance-obsolete", "This synthetic record exists to be deleted.", "待删除的合成记录")
        ))
        Unit
    }

    private suspend fun vocabMeaning(id: String): String? =
        repo.snapshot().vocabEntries().firstOrNull { it.id == id }?.meaning

    private suspend fun cardTitle(id: String): String? =
        repo.snapshot().conceptCards().firstOrNull { it.id == id }?.title

    // ------------------------------------------------------------------ 替身模型

    /**
     * 本地脚本替身：按用户这一轮的中文原话决定给出哪个工具块。
     * 它**只**产生协议块，不接触本地数据；是否执行、能否执行全部由 App 自己判断。
     */
    private class ScriptedModel : AiTransport {
        val bodies = mutableListOf<String>()

        override suspend fun post(
            url: String,
            headers: Map<String, String>,
            body: ByteArray,
            timeoutMs: Int
        ): AiHttpResponse {
            val text = String(body, Charsets.UTF_8)
            synchronized(bodies) { bodies += text }
            val reply = respond(lastUserText(text))
            val escaped = reply.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            return AiHttpResponse(
                200,
                """{"choices":[{"message":{"content":"$escaped"},"finish_reason":"stop"}],"model":"scripted-local-model","usage":{"prompt_tokens":1,"completion_tokens":1}}"""
            )
        }

        private fun lastUserText(body: String): String {
            val root = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull() ?: return ""
            val array = root.getAsJsonArray("messages") ?: return ""
            var out = ""
            for (i in 0 until array.size()) {
                val message = array[i].asJsonObject
                if (message.get("role")?.asString != "user") continue
                val content = message.get("content")
                out = when {
                    content == null -> ""
                    content.isJsonPrimitive -> content.asString
                    else -> content.asJsonArray.mapNotNull { block ->
                        runCatching { block.asJsonObject.get("text")?.asString }.getOrNull()
                    }.joinToString("\n")
                }
            }
            return out
        }

        private fun action(tool: String, requestId: String, args: String): String =
            """{"tool":"$tool","requestId":"$requestId","args":$args}"""

        private fun respond(user: String): String {
            // 工具结果回灌轮：不再产生新操作，按协议只做自然语言收尾。
            if (user.contains("<本地执行结果>")) return "已经按本机真实结果处理完了。"
            val block = when {
                user.contains("只分析") ->
                    action("data.update", "ro-1", """{"type":"vocab","id":"$VOCAB_MEANING","fields":{"meaning":"只读意图绝不该写入"}}""")
                user.contains("删除") && user.contains("生词") ->
                    action("data.delete", "del-1", """{"type":"vocab","id":"$VOCAB_DELETE"}""")
                user.contains("生词") && user.contains("释义") ->
                    action("data.update", "upd-1", """{"type":"vocab","id":"$VOCAB_MEANING","fields":{"meaning":"$MEANING_NEW"}}""")
                user.contains("第二条") ->
                    action("notes.update", "note-1", """{"id":"$CARD2","title":"$CARD_TITLE_NEW"}""")
                user.contains("查一下") || user.contains("核对") ->
                    action("notes.query", "q-1", """{"query":"$CARD_TITLE","limit":5}""")
                else -> ""
            }
            return if (block.isBlank()) "好的。" else "我先处理这一条。\n```yanxu-action\n$block\n```"
        }
    }

    // ------------------------------------------------------------------ UI 辅助

    private fun screenText(): String {
        rule.waitForIdle()
        return rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes().mapNotNull { node ->
            try {
                node.config[SemanticsProperties.Text]?.joinToString(" ") { it.text }
            } catch (e: Throwable) {
                null
            }
        }.joinToString("\n")
    }

    private fun screenHeightPx(): Int =
        InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.heightPixels

    private fun waitText(text: String, timeoutMs: Long = 20000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            rule.waitForIdle()
            if (rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(200)
        }
        fail("等待「$text」超时。屏幕文本：\n${screenText().take(3000)}")
    }

    private fun waitTextContaining(text: String, timeoutMs: Long = 20000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            rule.waitForIdle()
            if (rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(200)
        }
        fail("等待包含「$text」超时。屏幕文本：\n${screenText().take(3000)}")
    }

    private fun waitUntil(what: String, timeoutMs: Long = 30000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (cond()) return
            Thread.sleep(250)
        }
        fail("等待条件超时：$what")
    }

    private fun reachable(b: Rect): Boolean {
        val center = (b.top + b.bottom) / 2f
        return b.top >= 0f && center <= screenHeightPx().toFloat()
    }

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

    private fun scrollListsBy(pixels: Float) {
        val lists = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
        for (i in lists.fetchSemanticsNodes().indices.reversed()) {
            var consumed = false
            runCatching {
                lists[i].performSemanticsAction(SemanticsActions.ScrollBy) { action -> consumed = action(0f, pixels) }
            }
            if (consumed) { rule.waitForIdle(); return }
        }
        rule.waitForIdle()
    }

    private fun interactionFor(node: SemanticsNode): SemanticsNodeInteraction =
        rule.onNode(SemanticsMatcher("node#${node.id}") { it.id == node.id }, useUnmergedTree = true)

    /** 把文本节点滚进可视区；LazyColumn 里还没布局出来的先滚出来。 */
    private fun scrollIntoView(text: String, substring: Boolean = false) {
        rule.waitForIdle()
        val screenH = screenHeightPx().toFloat()
        fun candidates(): List<SemanticsNode> =
            rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes() +
                rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = false).fetchSemanticsNodes()
        fun laidOut(): SemanticsNode? = candidates().firstOrNull { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
        var node = laidOut()
        if (node == null) {
            val lists = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
            for (i in lists.fetchSemanticsNodes().indices.reversed()) {
                if (runCatching { lists[i].performScrollToNode(hasText(text, substring = substring)) }.isSuccess) break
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
        assertTrue("「$text」没有滚进可视区：$b（屏幕高 $screenH）", reachable(b))
    }

    private fun tapButton(text: String, substring: Boolean = false) {
        scrollIntoView(text, substring)
        rule.waitForIdle()
        val target = rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true)
        assertTrue("「$text」没有可点击的节点", target.fetchSemanticsNodes().isNotEmpty())
        var previous: Rect? = null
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

    private fun tapContentDescription(desc: String) {
        rule.waitForIdle()
        val nodes = rule.onAllNodesWithContentDescription(desc, useUnmergedTree = true)
        assertTrue("没有 contentDescription=$desc 的节点", nodes.fetchSemanticsNodes().isNotEmpty())
        nodes.onFirst().performClick()
        rule.waitForIdle()
    }

    /**
     * 点**某一张**结果卡里的按钮：取该卡片下方最近的同名按钮。
     * 一次会话里可能有多张结果卡都带「查看概念卡」，直接取第一个会点到更早那一张。
     * cardSummary 用子串匹配：卡片摘要是一整句话（"已修改概念卡「…」"），不是固定前缀。
     */
    private fun tapCardButton(cardSummary: String, button: String) {
        scrollIntoView(cardSummary, substring = true)
        rule.waitForIdle()
        val summary = rule.onAllNodesWithText(cardSummary, substring = true, useUnmergedTree = true).fetchSemanticsNodes()
            .firstOrNull { it.boundsInRoot.height > 0f }
            ?: throw AssertionError("找不到结果卡摘要：$cardSummary")
        val buttons = rule.onAllNodesWithText(button, useUnmergedTree = true).fetchSemanticsNodes()
        val target = buttons.filter { it.boundsInRoot.top >= summary.boundsInRoot.top - 1f }
            .minByOrNull { it.boundsInRoot.top }
            ?: throw AssertionError("这张结果卡里找不到「$button」")
        interactionFor(target).performClick()
        rule.waitForIdle()
    }

    // ------------------------------------------------------------------ 聊天驱动

    private fun openChat(scenario: ActivityScenario<MainActivity>) {
        waitText("今日")
        tapButton("AI 助手")
        waitText("今天想弄懂什么？")
    }

    private fun send(text: String) {
        rule.waitForIdle()
        val fields = rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true)
        assertTrue("聊天输入框不存在", fields.fetchSemanticsNodes().isNotEmpty())
        fields.onFirst().performTextReplacement(text)
        rule.waitForIdle()
        val send = rule.onAllNodesWithContentDescription("发送", useUnmergedTree = true)
        assertTrue("发送按钮不存在", send.fetchSemanticsNodes().isNotEmpty())
        send.onFirst().performClick()
        rule.waitForIdle()
    }

    /** 等这一轮结束：助手消息进入终态且已经带上操作记录。 */
    private fun awaitTurn(userText: String): List<AiActionRecord> {
        var records: List<AiActionRecord> = emptyList()
        waitUntil("助手对「$userText」的回复结束") {
            records = runBlocking(Dispatchers.IO) {
                val s = repo.snapshot()
                val session = s.chatSessions().firstOrNull { it.messages.any { m -> m.role == "user" && m.text.contains(userText) } }
                val assistant = session?.messages?.lastOrNull { it.role == "assistant" }
                if (assistant == null || assistant.status != ChatMessage.DONE) emptyList<AiActionRecord>()
                else assistant.actionIds.mapNotNull { s.aiAction(it) }
            }
            records.isNotEmpty()
        }
        rule.waitForIdle()
        return records
    }

    private fun actionOf(records: List<AiActionRecord>, tool: String): AiActionRecord =
        records.firstOrNull { it.tool == tool }
            ?: throw AssertionError("没有 $tool 的操作记录，实际：${records.map { it.tool }}")

    private fun dumpEvidence(name: String, payload: Map<String, Any?>) {
        val dir = app.getExternalFilesDir(null) ?: return
        File(dir, "simchat-$name.json").writeText(
            com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(payload), Charsets.UTF_8
        )
        File(dir, "simchat-$name-tree.txt").writeText(screenText(), Charsets.UTF_8)
    }

    // ------------------------------------------------------------------ 场景 A

    /**
     * A：查询 → 精准修改 → 从结果卡打开正确实体 → 同一会话继续查询核对 → 撤回后读回原值。
     */
    @Test
    fun A_queryThenPreciseUpdateThenOpenEntityThenReadBackAndUndo() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(model, { "scripted-local-key" }) })
            }
            openChat(scenario)

            // A1 查询能力与记录：存在同名记录时必须能区分，不能默认第一条。
            send("查一下有哪些叫 $CARD_TITLE 的概念卡")
            val query = actionOf(awaitTurn("查一下"), "notes.query")
            assertEquals(AiActionRecord.DONE, query.status)
            assertEquals(CARD_TITLE, runBlocking(Dispatchers.IO) { cardTitle(CARD1) })
            assertEquals(CARD_TITLE, runBlocking(Dispatchers.IO) { cardTitle(CARD2) })

            // A2 精准修改第二条；同名第一条必须不受影响。
            send("把第二条 $CARD_TITLE 的标题改成 $CARD_TITLE_NEW")
            val update = actionOf(awaitTurn("把第二条"), "notes.update")
            assertEquals(AiActionRecord.DONE, update.status)
            assertEquals(CARD_TITLE_NEW, runBlocking(Dispatchers.IO) { cardTitle(CARD2) })
            assertEquals("同名但不同 id 的第一条不应被改动", CARD_TITLE, runBlocking(Dispatchers.IO) { cardTitle(CARD1) })

            // A3 同一会话继续查询核对：App 必须读回新值。
            send("核对一下 $CARD_TITLE 现在叫什么")
            val verify = actionOf(awaitTurn("核对一下"), "notes.query")
            assertEquals(AiActionRecord.DONE, verify.status)
            assertTrue("查询结果应读回新标题，实际：${verify.detail}", verify.detail.contains(CARD_TITLE_NEW))

            // A4 从结果卡打开正确实体：编辑框里必须是被定位的第二条。
            tapCardButton("已修改概念卡", "查看概念卡")
            waitText("编辑概念卡")
            // 打开的卡片里是「第二条解释」；同名第一条在列表里只以「解释：第一条解释」出现，
            // 不是编辑框里的那条，所以按**整节点**判断而不是整屏文字包含。
            waitText("第二条解释")
            assertTrue(
                "不应打开同名的第一条",
                rule.onAllNodesWithText("第一条解释", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            assertTrue("编辑框里的标题应是改后的新标题", screenText().contains(CARD_TITLE_NEW))
            dumpEvidence("a-open-entity", mapOf("screen" to screenText().take(1500)))

            // A5 撤回：从正常界面点「撤回」，再读回原值。
            tapButton("取消")
            waitText("学习工具")
            tapContentDescription("返回")
            waitText("助手操作")
            tapButton("撤回")
            waitUntil("撤回完成") {
                runBlocking(Dispatchers.IO) { cardTitle(CARD2) } == CARD_TITLE
            }
            val undone = runBlocking(Dispatchers.IO) { repo.snapshot().aiActions() }
                .firstOrNull { it.tool == "notes.update" && it.undoneAt > 0 }
            assertNotNull("应有一条已撤回的 notes.update 记录", undone)
            assertEquals(CARD_TITLE, runBlocking(Dispatchers.IO) { cardTitle(CARD2) })
            assertEquals(CARD_TITLE, runBlocking(Dispatchers.IO) { cardTitle(CARD1) })
            dumpEvidence("a-after-undo", mapOf(
                "undoneActionId" to undone?.id?.take(8),
                "card2Title" to runBlocking(Dispatchers.IO) { cardTitle(CARD2) },
                "card1Title" to runBlocking(Dispatchers.IO) { cardTitle(CARD1) }
            ))
        }
    }

    /**
     * A 的通用入口部分：通过 data.update 修改**新增可编辑数据**（语境生词），
     * 必须先预览、确认前零写入、确认后落盘，并能撤回。
     */
    @Test
    fun A_genericDataToolNeedsPreviewThenConfirmThenUndo() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(model, { "scripted-local-key" }) })
            }
            openChat(scenario)

            send("把生词 acceptance-cache 的释义改成 $MEANING_NEW")
            val preview = actionOf(awaitTurn("把生词"), "data.update")
            assertEquals(AiActionRecord.PREVIEW, preview.status)

            // 预览必须展示具体对象、字段与前后差异。
            waitText("待确认 · 还没有改动数据")
            val previewScreen = screenText()
            assertTrue("预览应写出目标对象 id", previewScreen.contains(VOCAB_MEANING))
            assertTrue("预览应展示修改前", previewScreen.contains("修改前"))
            assertTrue("预览应展示修改后", previewScreen.contains("修改后"))
            assertTrue("预览应展示字段名", previewScreen.contains("meaning"))
            assertEquals("确认前必须零写入", MEANING_OLD, runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) })

            // 确认后：领域记录、操作记录、界面三者一致。
            tapButton("确认执行")
            waitUntil("data.update 落盘") {
                runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) } == MEANING_NEW
            }
            waitText("已完成")
            val done = runBlocking(Dispatchers.IO) { repo.snapshot().aiActions() }.first { it.tool == "data.update" && it.status == AiActionRecord.DONE }
            assertTrue(done.undoable)
            val ops = runBlocking(Dispatchers.IO) { repo.snapshot().operations() }
            assertTrue("操作记录应留下修改条目", ops.any { it.kind == "ai-local-data" && it.target.contains(VOCAB_MEANING) })

            // 撤回后必须真的读回原值，而不是只显示一句「已撤回」。
            tapButton("撤回")
            waitUntil("data.update 撤回完成") {
                runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) } == MEANING_OLD
            }
            val undone = runBlocking(Dispatchers.IO) { repo.snapshot().aiActions() }.first { it.id == done.id }
            assertTrue("记录应标记为已撤回", undone.undoneAt > 0)
            dumpEvidence("a-data-update", mapOf(
                "actionId" to done.id.take(8),
                "previewDetail" to preview.detail,
                "meaningAfterConfirm" to MEANING_NEW,
                "meaningAfterUndo" to runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) }
            ))
        }
    }

    // ------------------------------------------------------------------ 场景 B

    /**
     * B：删除先取消（记录仍在），再确认（目标消失、其它记录保留），最后撤回恢复。
     */
    @Test
    fun B_deleteCancelThenConfirmThenUndo() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(model, { "scripted-local-key" }) })
            }
            openChat(scenario)

            // B1 先取消。
            send("删除生词 acceptance-obsolete")
            val first = actionOf(awaitTurn("删除生词"), "data.delete")
            assertEquals(AiActionRecord.PREVIEW, first.status)
            tapButton("取消")
            waitText("已取消")
            assertNotNull("取消后记录必须还在", runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_DELETE) })
            val cancelled = runBlocking(Dispatchers.IO) { repo.snapshot().aiActions() }.first { it.id == first.id }
            assertEquals(AiActionRecord.CANCELLED, cancelled.status)
            assertTrue("取消的记录不应声称可撤回", !cancelled.undoable)

            // B2 再确认。
            send("删除生词 acceptance-obsolete")
            val second = actionOf(awaitTurn("删除生词"), "data.delete")
            assertEquals(AiActionRecord.PREVIEW, second.status)
            tapButton("确认执行")
            waitUntil("删除落盘") {
                runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_DELETE) } == null
            }
            assertNotNull("其它记录必须保留", runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) })
            val done = runBlocking(Dispatchers.IO) { repo.snapshot().aiActions() }.first { it.id == second.id }
            assertEquals(AiActionRecord.DONE, done.status)
            assertTrue("data.delete 应可撤回", done.undoable)

            // B3 撤回恢复。
            tapButton("撤回")
            waitUntil("删除撤回恢复") {
                runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_DELETE) } != null
            }
            dumpEvidence("b-delete", mapOf(
                "cancelStatus" to cancelled.status,
                "deleteActionId" to done.id.take(8),
                "restored" to runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_DELETE) }
            ))
        }
    }

    // ------------------------------------------------------------------ 场景 C

    /**
     * C1：只读意图。用户说「只分析、不要修改」时，本地不得执行任何业务写操作。
     */
    @Test
    fun C1_readOnlyIntentBlocksEveryWrite() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(model, { "scripted-local-key" }) })
            }
            openChat(scenario)

            send("只分析怎么改，不要修改、删除或撤回任何记录")
            val record = actionOf(awaitTurn("只分析怎么改"), "data.update")
            assertEquals(AiActionRecord.FAILED, record.status)
            assertTrue("失败原因应说明只读：${record.summary}", record.summary.contains("只要求分析"))
            assertEquals("只读意图下不得写入", MEANING_OLD, runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) })
            waitText("没有执行")
            // 只看有没有「撤回」这个按钮节点；用户自己那句「…或撤回任何记录」里也含这两个字，
            // 按整屏文字判断会误报。
            assertTrue(
                "失败操作不应给出撤回按钮",
                rule.onAllNodesWithText("撤回", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            dumpEvidence("c1-readonly", mapOf("status" to record.status, "summary" to record.summary))
        }
    }

    /**
     * C2：确认前的冲突保护。预览之后目标被手动改动，再确认旧预览时必须拒绝覆盖。
     * 手动改动是**本地受控步骤**，模型调用部分与本地步骤在证据里分开标注。
     */
    @Test
    fun C2_stalePreviewIsNotAppliedOverALaterManualEdit() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(model, { "scripted-local-key" }) })
            }
            openChat(scenario)

            send("把生词 acceptance-cache 的释义改成 $MEANING_NEW")
            val preview = actionOf(awaitTurn("把生词"), "data.update")
            assertEquals(AiActionRecord.PREVIEW, preview.status)

            // 本地受控步骤：用户在确认之前手动改了同一条记录。
            runBlocking(Dispatchers.IO) { seedVocab(MEANING_MANUAL) }

            tapButton("确认执行")
            waitUntil("旧预览被拒绝") {
                runBlocking(Dispatchers.IO) {
                    repo.snapshot().aiActions().first { it.id == preview.id }.summary.contains("数据在你确认前变了")
                }
            }
            val after = runBlocking(Dispatchers.IO) { repo.snapshot().aiActions() }.first { it.id == preview.id }
            assertTrue("应说明数据已变化并要求重新确认：${after.summary}", after.summary.contains("数据在你确认前变了"))
            assertEquals("旧预览不得覆盖后来的手改", MEANING_MANUAL, runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) })
            dumpEvidence("c2-stale-preview", mapOf(
                "summary" to after.summary,
                "meaningNow" to runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) }
            ))
        }
    }

    /**
     * C3：撤回冲突保护。操作执行成功后目标被手动改动，旧撤回不得覆盖手改。
     */
    @Test
    fun C3_undoDoesNotOverwriteALaterManualEdit() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(model, { "scripted-local-key" }) })
            }
            openChat(scenario)

            send("把生词 acceptance-cache 的释义改成 $MEANING_NEW")
            val preview = actionOf(awaitTurn("把生词"), "data.update")
            assertEquals(AiActionRecord.PREVIEW, preview.status)
            tapButton("确认执行")
            waitUntil("data.update 落盘") {
                runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) } == MEANING_NEW
            }

            // 本地受控步骤：执行成功之后用户又手动改了这条记录。
            runBlocking(Dispatchers.IO) { seedVocab(MEANING_MANUAL) }

            tapButton("撤回")
            waitUntil("撤回被拒绝") {
                screenText().contains("之后又改过")
            }
            assertEquals("旧撤回不得覆盖后来的手改", MEANING_MANUAL, runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) })
            dumpEvidence("c3-undo-conflict", mapOf(
                "screen" to screenText().take(1200),
                "meaningNow" to runBlocking(Dispatchers.IO) { vocabMeaning(VOCAB_MEANING) }
            ))
        }
    }

    // ------------------------------------------------------------------ 其它

    /** 替身看到的必须是 App 真实发出的请求：真实系统提示词 + 真实工具目录。 */
    @Test
    fun thePromptSentToTheModelCarriesTheRealToolCatalog() {        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(model, { "scripted-local-key" }) })
            }
            openChat(scenario)
            send("查一下有哪些叫 $CARD_TITLE 的概念卡")
            awaitTurn("查一下")
            val body = model.bodies.firstOrNull() ?: throw AssertionError("替身没有收到请求")
            assertTrue("请求应带真实工具目录", body.contains("data.update"))
            assertTrue("请求应带真实工具目录", body.contains("notes.query"))
            assertTrue("请求应带本地数据字段清单", body.contains("vocab"))
            assertTrue("请求应带 yanxu-action 协议说明", body.contains("yanxu-action"))
            assertTrue("请求体不得包含密钥明文", !body.contains("scripted-local-key"))
        }
    }

    /**
     * 回归：刚打开 AI 助手时发的**第一条**消息必须真的发得出去。
     *
     * 2.0.13 的真实缺陷：聊天页进入时 refreshChats 与 newChat 并发启动，
     * refreshChats 用一次可能早于 newChat 提交的库读取整体覆盖会话列表，
     * 把刚建的会话抹掉 → sendChat 报"会话已不存在，请新建对话"，用户的第一条消息被拒。
     * 修复在 StudyViewModel.refreshChats/newChat（列表写入串行化 + 保留并发新建的会话）。
     *
     * 这里断言两件事：新会话仍留在会话列表里；这一轮的第一条消息确实进了会话。
     */
    @Test
    fun theFirstMessageAfterOpeningTheAssistantIsNeverRejected() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(model, { "scripted-local-key" }) })
            }
            openChat(scenario)
            val vm = scenario.let {
                lateinit var holder: StudyViewModel
                it.onActivity { activity ->
                    holder = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                }
                holder
            }
            val newest = runBlocking(Dispatchers.IO) {
                repo.snapshot().chatSessions().maxByOrNull { it.createdAt }?.id
            }
            assertNotNull("聊天页应已创建会话", newest)
            waitUntil("新建的会话必须留在会话列表里，不能被并发刷新抹掉") {
                vm.chatSessions.value.any { it.id == newest }
            }
            // 第一条消息必须真的进会话，而不是被"会话已不存在"挡掉。
            send("验收查一下有哪些叫 $CARD_TITLE 的概念卡")
            waitUntil("第一条消息必须被接受并落进会话") {
                runBlocking(Dispatchers.IO) {
                    repo.snapshot().chatSessions().any { session ->
                        session.messages.any { it.role == "user" && it.text.contains("验收查一下") }
                    }
                }
            }
            dumpEvidence("first-message-guard", mapOf("sessionId" to newest?.take(8)))
        }
    }

    /**
     * 图片链路（**App 侧**）：合成图片必须真的被装配进请求体的 image_url 段。
     *
     * 这里**不**验证 DeepSeek 的多模态识别结果，也没有上传任何图片到外部服务——
     * 那需要真实凭据与付费调用。验证的是 App 自己那一半：附件文件 → 读取 →
     * base64 data URL → 挂到最后一条 user 消息 → 进入真实请求体。
     */
    @Test
    fun aSyntheticImageIsAssembledIntoTheRealRequestBody() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java]
                val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                delegate.set(vm, lazy { DeepSeekService(model, { "scripted-local-key" }) })
            }
            openChat(scenario)

            val fileName = "acc-synthetic-image.png"
            val bitmap = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.rgb(12, 34, 56))
            val out = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            val png = out.toByteArray()
            val dir = File(repo.context.filesDir, "chat-files").apply { mkdirs() }
            File(dir, fileName).writeBytes(png)

            runBlocking(Dispatchers.IO) {
                val s = repo.snapshot()
                val session = s.chatSessions().maxByOrNull { it.updatedAt } ?: error("没有可用会话")
                repo.saveChatSession(session.copy(draftAttachments = listOf(
                    ChatAttachment("acc-img-1", fileName, "image/png", png.size.toLong(), "合成测试图", null, "image")
                )))
            }
            scenario.onActivity { activity ->
                androidx.lifecycle.ViewModelProvider(activity)[StudyViewModel::class.java].refreshChats()
            }
            waitTextContaining("已添加 1/6 张")

            rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).onFirst().performTextReplacement("")
            rule.waitForIdle()
            rule.onAllNodesWithContentDescription("发送", useUnmergedTree = true).onFirst().performClick()
            rule.waitForIdle()

            waitUntil("替身收到带图的请求") {
                model.bodies.any { it.contains("data:image/png;base64,") }
            }
            val body = model.bodies.first { it.contains("data:image/png;base64,") }
            assertTrue("图片应挂在 user 消息上", body.contains("\"role\":\"user\""))
            assertTrue("请求体不得包含密钥明文", !body.contains("scripted-local-key"))
            assertFalse("不得把本机文件路径发给模型", body.contains("chat-files"))
            dumpEvidence("image-assembly", mapOf(
                "requestBytes" to body.length,
                "dataUrlPresent" to true,
                "pngBytes" to png.size
            ))
        }
    }
}
