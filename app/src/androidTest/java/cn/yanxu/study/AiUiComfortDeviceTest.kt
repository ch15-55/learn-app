package cn.yanxu.study

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.VocabEntry
import cn.yanxu.study.engine.vocabEntries
import cn.yanxu.study.ui.StudyTimerService
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * 助手结果卡的**实际按钮点击**与操作舒适度（U01 / U02 / U03）。
 *
 * 本轮**不调用任何模型**：预置的会话与操作记录都用合成资料，经**真实仓库入口**
 * （Repository.runAiAction）生成真实的预览/完成记录，再挂到一条合成聊天消息上。
 * 这是**本地 UI 夹具**，不声称模型再次生成了这些操作。
 *
 * 走的是正式 App 的真实入口：首页「AI 助手」→「历史会话」→ 打开这条合成会话 →
 * 在真实聊天页上点结果卡自己的按钮。**不**直接调用 confirmAiAction / undoAiAction /
 * 导航回调来代替本轮要验证的点击。
 *
 * 三组旅程：
 * - U01 预览 → 确认执行 → 真实读回 → 撤回；另外走一次「取消」；重复快速点击不得重复写入。
 * - U02 「查看概念卡」打开真实目标ID → 返回仍是同一会话；任务笔记不能串路由。
 * - U03 键盘、长内容与大字号：四种代表布局下输入/发送/附件入口与卡片按钮都可达。
 *
 * 按钮定位方式：每张结果卡都带一个固定的「助手操作」表头，本文件用
 * 「本卡表头顶 → 下一张卡表头顶」的纵向区间锁定**这张卡自己的**按钮，
 * 并在展开差异后核对卡上的「操作编号」确实���本轮这条记录；
 * 不用全屏同名按钮的第一个，也不在屏外直接执行回调。
 */
@RunWith(AndroidJUnit4::class)
class AiUiComfortDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val context: Context = app
    private val repo: Repository get() = app.repository
    private val day = LocalDate.now()

    private companion object {
        const val TAG = "uic"
        const val SESSION_TITLE = "合成 UI 舒适度夹具会话"
        const val CARD_SAME_TITLE = "合成同名概念卡 · 舒适度"
        const val CARD_DELETE_TITLE = "合成待删概念卡 · 舒适度"
        const val EXPLAIN_C1 = "第一条合成解释（未改动）"
        const val EXPLAIN_C2_BEFORE = "第二条合成解释（本次目标）"
        const val EXPLAIN_C2_AFTER = "第二条合成解释（已修订）"
        const val EXPLAIN_C3 = "第三条合成解释（将被删除）"
        const val VOCAB_A_OLD = "旧释义 A"
        const val VOCAB_A_NEW = "新释义 A"
        const val VOCAB_B_OLD = "旧释义 B"
        const val TASK_TITLE = "合成任务 · 舒适度"
        const val TASK_NOTE_OLD = "合成任务笔记（旧）"
        const val TASK_NOTE_NEW = "合成任务笔记（已整理）"
        const val DRAFT = "合成草稿：未发送的中文草稿，不要丢"

        /** 三张预览卡的摘要（data.update / notes.delete / data.delete）。 */
        const val SUM_UPDATE_PREVIEW = "将修改语境生词，确认后才写入"
        const val SUM_DELETE_NOTE_PREVIEW = "将删除概念卡「$CARD_DELETE_TITLE」，可在这条记录里恢复。"
        const val SUM_DELETE_VOCAB_PREVIEW = "将删除语境生词，确认后才写入"

        /** 附件入口的无障碍名称（上限取自真实常量，界面文案随它变）。 */
        const val ATTACH_LABEL = "添加图片（可多选，最多 ${cn.yanxu.study.engine.AiWire.MAX_IMAGES} 张）"

        /** 确认/取消之后的摘要（由仓库层真实回写，不是猜的）。 */
        const val SUM_UPDATE_DONE = "已保存语境生词"
        const val SUM_DELETE_VOCAB_DONE = "已删除语境生词"
        const val SUM_CANCELLED = "已取消，没有改动任何数据"
        const val SUM_NOTE_DONE = "已修改概念卡「$CARD_SAME_TITLE」"
        const val SUM_TASK_DONE = "已更新「$TASK_TITLE」的笔记"

        val LONG_TEXT = "这是一段用于检查长内容布局的合成回答。" +
            "内容会一直重复直到足够长，用来观察大字号与横屏下卡片与输入区是否还能操作。".repeat(18)
    }

    private val c1 = "$TAG-c1"
    private val c2 = "$TAG-c2"
    private val c3 = "$TAG-c3"
    private val vocabA = "$TAG-vocab-a"
    private val vocabB = "$TAG-vocab-b"
    private val taskId = "$TAG-task"
    private val sessionId = "$TAG-session"

    /**
     * 任务夹具挂在一个**快照里真实存在的知识点**上。
     *
     * LearningTask.nodeId 有指向 SyllabusNode 的外键（级联删除），知识点一旦被重排/迁移
     * 清掉，合成任务行会跟着消失——那是夹具问题，不是产品缺陷，所以这里取真实知识点。
     */
    private var taskNodeId = "math-008"

    private var actUpdate = ""      // data.update 预览（语境生词 A）
    private var actDeleteNote = ""  // notes.delete 预览（概念卡 c3）
    private var actDeleteVocab = "" // data.delete 预览（语境生词 B）
    private var actNote = ""         // notes.update 完成（概念卡 c2 → 查看概念卡）
    private var actTask = ""         // tasknotes.update 完成（任务 → 打开任务）

    private var originalVocab: List<VocabEntry>? = null
    private var originalVocabPresent = false
    private var originalProfile: UserProfile? = null
    private var originalGoal: ExamGoal? = null
    private var originalOperationLog: List<OperationEntry>? = null
    private var profileTouched = false
    private var originalSessionIds: Set<String> = emptySet()
    private lateinit var draftAttachment: ChatAttachment
    private val createdFiles = mutableListOf<File>()

    // ------------------------------------------------------------------ 设备辅助

    private fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /**
     * 窗口尺寸（不是 app 兼容区）。
     *
     * App 走的是 edge-to-edge（enableEdgeToEdge），Compose 根节点铺满整块屏，
     * 语义树里的 boundsInRoot 是**屏幕坐标**；而 targetContext 的 displayMetrics 给的是
     * 扣掉状态栏/导航栏的 app 区（2138px），拿它当可见高度会把正常的输入框误判成出屏。
     */
    private fun screenWidthPx(): Int = rule.activity.window.decorView.width

    private fun screenHeightPx(): Int = rule.activity.window.decorView.height

    /** 等原生窗口确实收到 IME insets；不能用 InputMethodManager 的请求状态代替已展示。 */
    private fun imeTopPx(): Int {
        var top: Int? = null
        rule.activityRule.scenario.onActivity { activity ->
            val view = activity.window.decorView
            val insets = ViewCompat.getRootWindowInsets(view)
            val bottom = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true && bottom > 0) {
                val location = IntArray(2); view.getLocationOnScreen(location)
                top = location[1] + view.height - bottom
            }
        }
        return requireNotNull(top) { "窗口尚未收到可见键盘的实际边界" }
    }

    private fun snapshot() = runBlocking(Dispatchers.IO) { repo.snapshot() }

    /** 截图证据：写到本测试包的外部目录，结束后由本机 adb 拉回仓库。 */
    private fun shot(name: String) {
        rule.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(400)
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        val dir = app.getExternalFilesDir(null) ?: return
        runCatching {
            File(dir, "uic-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        bmp.recycle()
    }

    // ------------------------------------------------------------------ 夹具

    @Before
    fun setUp(): Unit = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo = automation.serviceInfo.also {
            it.flags = it.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        app.stopService(Intent(app, StudyTimerService::class.java)); delay(200)
        StudyTimerService.task.value = null; StudyTimerService.seconds.value = 0
        shell("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS")
        shell("settings put system font_scale 1.0")
        shell("settings put system accelerometer_rotation 0")
        shell("settings put system user_rotation 0")

        val s = repo.snapshot()
        originalProfile = s.profile
        originalGoal = s.goal
        originalOperationLog = s.record<List<OperationEntry>>("operation-log")
        originalSessionIds = s.chatSessions().map { it.id }.toSet()
        if (!s.profile.onboarded) {
            // 只是为了让正式入口能走到今天的页面；结束后原样恢复。
            repo.saveProfile(s.profile.copy(onboarded = true), s.goal)
            profileTouched = true
        }

        originalVocabPresent = s.versions.any { it.id == "vocab-book" }
        originalVocab = s.vocabEntries()
        taskNodeId = s.nodes.firstOrNull { it.id == "math-008" }?.id
            ?: s.nodes.firstOrNull { it.id.startsWith("math-") }?.id
            ?: s.nodes.firstOrNull()?.id
            ?: "math-008"
        val now = System.currentTimeMillis()
        repo.putRecord("concept-card:$c1", ConceptCard(c1, CARD_SAME_TITLE, EXPLAIN_C1, "", "", "", now, now))
        repo.putRecord("concept-card:$c2", ConceptCard(c2, CARD_SAME_TITLE, EXPLAIN_C2_BEFORE, "", "", "", now, now))
        repo.putRecord("concept-card:$c3", ConceptCard(c3, CARD_DELETE_TITLE, EXPLAIN_C3, "", "", "", now, now))
        val keep = repo.snapshot().vocabEntries().filterNot { it.id == vocabA || it.id == vocabB }
        repo.putRecord(
            "vocab-book", keep + listOf(
                VocabEntry(vocabA, "acceptance-cache-a", "Synthetic sentence A.", VOCAB_A_OLD),
                VocabEntry(vocabB, "acceptance-cache-b", "Synthetic sentence B.", VOCAB_B_OLD)
            )
        )
        repo.dao.putTasks(
            listOf(
                LearningTask(
                    taskId, taskNodeId, day.plusDays(200).toString(), TASK_TITLE, 25, "合成",
                    note = TASK_NOTE_OLD
                )
            )
        )
        assertNotNull(
            "夹具任务写入后就不在库里：${repo.snapshot().tasks.size} 条任务；知识点 $taskNodeId 是否存在=" +
                repo.snapshot().nodes.any { it.id == taskNodeId },
            repo.snapshot().tasks.firstOrNull { it.id == taskId }
        )

        // 会话附件：真实落盘，供「附件引用保持」检查。
        val chatSrc = writeSyntheticJpeg(File(app.cacheDir, "$TAG-chat.jpg"), seed = 41)
        createdFiles += chatSrc
        draftAttachment = repo.prepareChatAttachment(Uri.fromFile(chatSrc), "合成会话附件")

        seedSession()
    }

    /** 合成会话 + 真实仓库入口生成的预览/完成记录。 */
    private suspend fun seedSession() {
        val m1 = "$TAG-msg-1"
        val m2 = "$TAG-msg-2"
        val m3 = "$TAG-msg-3"
        val m4 = "$TAG-msg-4"
        val m5 = "$TAG-msg-5"
        val m6 = "$TAG-msg-6"

        // 真实仓库入口：预览类工具得到真实 PREVIEW 记录（含真实差异与指纹），非预览类直接完成。
        actUpdate = repo.runAiAction(
            call("data.update", "$TAG-req-1", """{"type":"vocab","id":"$vocabA","fields":{"meaning":"$VOCAB_A_NEW"}}"""),
            sessionId, m2, 0
        ).id
        actDeleteNote = repo.runAiAction(
            call("notes.delete", "$TAG-req-2", """{"id":"$c3"}"""),
            sessionId, m2, 1
        ).id
        actDeleteVocab = repo.runAiAction(
            call("data.delete", "$TAG-req-3", """{"type":"vocab","id":"$vocabB"}"""),
            sessionId, m2, 2
        ).id
        actNote = repo.runAiAction(
            call("notes.update", "$TAG-req-4", """{"id":"$c2","explanation":"$EXPLAIN_C2_AFTER"}"""),
            sessionId, m4, 0
        ).id
        actTask = repo.runAiAction(
            call("tasknotes.update", "$TAG-req-5", """{"taskId":"$taskId","note":"$TASK_NOTE_NEW"}"""),
            sessionId, m4, 1
        ).id

        val session = ChatSession(
            id = sessionId,
            title = SESSION_TITLE,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            messages = listOf(
                ChatMessage(m1, ChatMessage.USER, "合成 UI 舒适度夹具会话 · 第 1 条"),
                ChatMessage(m2, ChatMessage.ASSISTANT, "第 1 条回复：这三张卡先看看差异。", actionIds = listOf(actUpdate, actDeleteNote, actDeleteVocab)),
                ChatMessage(m3, ChatMessage.USER, "第 2 条：再把任务笔记整理一下"),
                ChatMessage(m4, ChatMessage.ASSISTANT, "第 2 条回复：任务笔记与概念卡分开处理。", actionIds = listOf(actNote, actTask)),
                ChatMessage(m5, ChatMessage.USER, "第 3 条：这些内容都请确认一遍"),
                ChatMessage(m6, ChatMessage.ASSISTANT, LONG_TEXT)
            ),
            draft = DRAFT,
            draftAttachments = listOf(draftAttachment)
        )
        repo.saveChatSession(session)
        assertNotNull("会话种子写完后夹具任务不在库里：${taskDump()}", repo.snapshot().tasks.firstOrNull { it.id == taskId })
    }

    private fun call(tool: String, requestId: String, argsJson: String): AiActionCall {
        val args = JsonParser.parseString(argsJson).asJsonObject
        val raw = JsonObject().apply {
            addProperty("tool", tool)
            addProperty("requestId", requestId)
            add("args", args)
        }.toString()
        return AiActionCall(tool, requestId, args, raw)
    }

    @After
    fun tearDown(): Unit = runBlocking(Dispatchers.IO) {
        shell("settings put system font_scale 1.0")
        shell("settings put system accelerometer_rotation 1")
        shell("settings put system user_rotation 0")
        listOf(c1, c2, c3).forEach { repo.dao.deleteVersion("concept-card:$it") }
        if (originalVocabPresent) repo.putRecord("vocab-book", originalVocab.orEmpty())
        else repo.dao.deleteVersion("vocab-book")
        runCatching { repo.dao.deleteTask(taskId) }
        runCatching { repo.deleteChatSession(sessionId) }
        // 本轮在正式入口点过「AI 助手」时可能新建了空会话，一并清掉，别留合成数据。
        repo.snapshot().chatSessions()
            .filter { it.id !in originalSessionIds && it.id != sessionId }
            .forEach { runCatching { repo.deleteChatSession(it.id) } }
        val actions = repo.snapshot().aiActions().filter { it.sessionId == sessionId }
        actions.forEach { record ->
            repo.dao.deleteVersion("ai-action:${record.id}")
            if (record.requestId.isNotBlank()) repo.dao.deleteVersion("ai-action-req:${record.requestId}")
        }
        val kept = repo.snapshot().aiActions()
        repo.putRecord(
            "ai-action-index",
            kept.map { AiActionIndexEntry(it.id, it.requestId, it.tool, it.status, it.createdAt, it.summary) }
        )
        originalOperationLog?.let { repo.putRecord("operation-log", it) }
        if (profileTouched) {
            originalProfile?.let { p -> originalGoal?.let { g -> runCatching { repo.saveProfile(p, g) } } }
        }
        createdFiles.forEach { runCatching { it.delete() } }
        File(repo.context.filesDir, "chat-files").listFiles()
            ?.filter { it.name.startsWith(TAG) }?.forEach { it.delete() }
    }

    // ------------------------------------------------------------------ 语义辅助

    private fun screenText(): String {
        rule.waitForIdle()
        return rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes().mapNotNull { node ->
            try {
                node.config[SemanticsProperties.Text]?.joinToString(" ") { it.text }
            } catch (e: Throwable) { null }
        }.joinToString("\n")
    }

    /** 诊断：屏上所有文本 + 它们的可视区位置，用来区分「没渲染」与「滚出视口」。 */
    private fun dumpScreen(): String {
        rule.waitForIdle()
        val vp = listViewport()
        val rows = rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes().mapNotNull { node ->
            val t = node.config[SemanticsProperties.Text]?.joinToString(" ") { it.text } ?: return@mapNotNull null
            val b = node.boundsInRoot
            if (t.isBlank()) return@mapNotNull null
            "${if (b.height > 0f) "VIS" else "OFF"} ${b.left.toInt()},${b.top.toInt()}-${b.right.toInt()},${b.bottom.toInt()} | ${t.take(70)}"
        }
        return "viewport=$vp\n" + rows.joinToString("\n")
    }

    /** 本文件自己的「屏上有没有这段文字」，与 compose 的 hasText(matcher) 区分开。 */
    private fun screenHasText(text: String, substring: Boolean = false): Boolean =
        if (substring) rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        else rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitText(text: String, substring: Boolean = false, timeoutMs: Long = 20000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            rule.waitForIdle()
            if (screenHasText(text, substring)) return
            Thread.sleep(200)
        }
        fail("等待「$text」超时。屏幕文本：\n${screenText().take(2500)}")
    }

    private fun waitUntil(what: String, timeoutMs: Long = 30000, cond: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (cond()) return
            Thread.sleep(200)
        }
        fail("等待条件超时：$what")
    }

    /** 节点上的文字（没有 Text 属性时返回空列表，不用 ?. 触发异常）。 */
    private fun nodeTexts(node: SemanticsNode): List<String> =
        if (node.config.contains(SemanticsProperties.Text))
            node.config[SemanticsProperties.Text].map { it.text } else emptyList()

    /** 节点上可编辑的文本。 */
    private fun nodeEditable(node: SemanticsNode): String? =
        if (node.config.contains(SemanticsProperties.EditableText))
            node.config[SemanticsProperties.EditableText].text else null

    /** 可编辑文本框当前的内容（TextField 只给 EditableText，不给 Text）。 */
    private fun editableTexts(): List<String> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .mapNotNull { nodeEditable(it) }

    /** 节点是否在**可操作区域**内（可操作区域 = 键盘上沿以上，键盘没弹就是整屏）。 */
    private fun reachable(b: Rect, bottomLimit: Int = screenHeightPx()): Boolean {
        if (b.height <= 0f || b.width <= 0f) return false
        val center = (b.top + b.bottom) / 2f
        return b.top >= 0f && center <= bottomLimit.toFloat()
    }

    /** 节点完全落在可操作区域里（不被键盘/边缘切掉）。 */
    private fun fullyReachable(b: Rect, bottomLimit: Int = screenHeightPx()): Boolean =
        b.height > 0f && b.width > 0f && b.top >= 0f && b.bottom <= bottomLimit.toFloat() + 1f

    private fun onScreen(b: Rect): Boolean =
        b.width > 0f && b.height > 0f && b.left >= -1f && b.right <= screenWidthPx() + 1f &&
            b.top >= -1f && b.bottom <= screenHeightPx() + 1f

    /** 聊天列表（LazyColumn）的可视区。 */
    private fun listViewport(): Rect? =
        rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .lastOrNull { it.boundsInRoot.height > 0f }
            ?.boundsInRoot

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

    private fun interactionFor(node: SemanticsNode): SemanticsNodeInteraction =
        rule.onNode(SemanticsMatcher("node#${node.id}") { it.id == node.id }, useUnmergedTree = true)

    private fun scrollListsBy(pixels: Float): Boolean {
        val lists = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
        val nodes = lists.fetchSemanticsNodes()
        for (i in nodes.indices.reversed()) {
            val node = nodes[i]
            val before = node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke() ?: continue
            val accepted = runCatching {
                var result = false
                lists[i].performSemanticsAction(SemanticsActions.ScrollBy) { action -> result = action(0f, pixels) }
                result
            }.getOrDefault(false)
            if (!accepted) continue
            rule.waitForIdle()
            val afterNode = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
                .fetchSemanticsNodes().firstOrNull { it.id == node.id }
            val after = afterNode?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke()
            // ScrollBy 返回 true 只是接受了动作；只有轴值变化才表示真正移动。
            if (after != null && after != before) return true
        }
        rule.waitForIdle()
        return false
    }
    /** 把文本节点滚进可视区（懒加载先滚出来，已在树里但屏外的按差值滚）。 */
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
            while (node == null && guard++ < 15) {
                if (!scrollListsBy(400f)) break
                node = laidOut()
            }
            guard = 0
            while (node == null && guard++ < 15) {
                if (!scrollListsBy(-400f)) break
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
                runCatching { interactionFor(scroller).performSemanticsAction(SemanticsActions.ScrollBy) { action -> consumed = action(0f, delta) } }
                rule.waitForIdle()
                val after = laidOut() ?: continue
                if (after.boundsInRoot != b) { current = after; moved = true; break }
            }
            if (!moved) {
                scrollListsBy(400f)
                current = laidOut() ?: current
            }
        }
        assertTrue("「$text」没有滚进可视区：${current.boundsInRoot}（屏幕 ${screenWidthPx()}x${screenHeightPx()}）", reachable(current.boundsInRoot))
    }

    private fun tapButton(text: String, substring: Boolean = false) {
        scrollIntoView(text, substring)
        val target = rule.onAllNodesWithText(text, substring = substring)
        assertTrue("「$text」没有可点击的节点", target.fetchSemanticsNodes().isNotEmpty())
        target.onFirst().performClick()
        rule.waitForIdle()
    }

    private fun tapContentDescription(desc: String) {
        rule.waitForIdle()
        val nodes = rule.onAllNodesWithContentDescription(desc)
        assertTrue("没有 contentDescription=$desc 的节点", nodes.fetchSemanticsNodes().isNotEmpty())
        nodes.onFirst().performClick()
        rule.waitForIdle()
    }

    // ------------------------------------------------------------------ 结果卡定位

    /** 用真实操作 ID 标记卡片，避免重组时语义节点 ID 顺序发生变化。 */
    private fun cardTag(summary: String): String = "ai-action:" + when (summary) {
        SUM_UPDATE_PREVIEW, SUM_UPDATE_DONE -> actUpdate
        SUM_DELETE_NOTE_PREVIEW, SUM_CANCELLED -> actDeleteNote
        SUM_DELETE_VOCAB_PREVIEW, SUM_DELETE_VOCAB_DONE -> actDeleteVocab
        SUM_NOTE_DONE -> actNote
        SUM_TASK_DONE -> actTask
        else -> error("未知操作卡摘要：$summary")
    }

    private fun cardText(summary: String): String =
        rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and hasAnyAncestor(hasTestTag(cardTag(summary))),
            useUnmergedTree = true
        ).fetchSemanticsNodes().mapNotNull { nodeTexts(it).takeIf { texts -> texts.isNotEmpty() }?.joinToString(" ") }
            .joinToString(" | ")

    /** 合成会话的六条消息是稳定夹具；先跳到目标操作所属的消息，再在该消息里找按钮。 */
    private fun scrollToCardMessage(summary: String): Boolean {
        val index = when (summary) {
            SUM_UPDATE_PREVIEW, SUM_UPDATE_DONE, SUM_DELETE_NOTE_PREVIEW, SUM_CANCELLED,
            SUM_DELETE_VOCAB_PREVIEW, SUM_DELETE_VOCAB_DONE -> 1
            SUM_NOTE_DONE, SUM_TASK_DONE -> 3
            else -> return false
        }
        val node = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
            .fetchSemanticsNodes().lastOrNull { it.boundsInRoot.height > 0f } ?: return false
        return runCatching {
            interactionFor(node).performScrollToIndex(index)
            rule.waitForIdle()
            true
        }.getOrDefault(false)
    }

    /** 按卡片祖先定位控件；裁剪时沿列表双向小步滚动，直到真实进入视口。 */
    private fun ensureCardNodeVisible(summary: String, text: String, substring: Boolean = false): SemanticsNode {
        val tag = cardTag(summary)
        fun current(): SemanticsNode? = rule.onAllNodes(
            hasText(text, substring = substring) and hasAnyAncestor(hasTestTag(tag)),
            useUnmergedTree = true
        ).fetchSemanticsNodes().firstOrNull { node ->
            val b = node.boundsInRoot
            val vp = listViewport()
            vp != null && b.width > 0f && b.height > 0f && b.top >= vp.top - 2f && b.bottom <= vp.bottom + 2f
        }
        rule.waitForIdle()
        current()?.let { return it }
        val jumped = scrollToCardMessage(summary)
        current()?.let { return it }
        val deadline = android.os.SystemClock.elapsedRealtime() + 30_000L
        for (direction in if (jumped) listOf(1f, -1f) else listOf(-1f, 1f)) {
            for (step in 0 until 80) {
                if (android.os.SystemClock.elapsedRealtime() >= deadline) break
                if (!scrollListsBy(direction * scrollStepPx())) break
                current()?.let { return it }
            }
        }
        shot("card-node-not-visible")
        throw AssertionError("这张卡（$summary / $tag）里的「$text」没有滚进可视区；" + describeCards(text) +
            "；跳到消息=$jumped；视口=${listViewport()}；该卡现有文字=${runCatching { cardText(summary) }.getOrElse { "(取不到)" }}")
    }

    /** 滚动步长：取视口高度的一部分，保证不会一步跨过目标节点。 */
    private fun scrollStepPx(): Float {
        val h = listViewport()?.height ?: 0f
        return if (h > 0f) (h * 0.35f).coerceAtLeast(16f) else 120f
    }

    /** 取**这张卡自己的**按钮节点（合并树里按钮自带文字与点击动作）。 */
    private fun cardButton(summary: String, button: String): SemanticsNode {
        ensureCardComposed(summary)
        return ensureCardNodeVisible(summary, button)
    }

    /** 确认具体操作卡存在，必要时沿列表双向搜索。 */
    private fun ensureCardComposed(summary: String) {
        val tag = cardTag(summary)
        fun found() = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        rule.waitForIdle()
        if (found()) return
        val jumped = scrollToCardMessage(summary)
        if (found()) return
        val deadline = android.os.SystemClock.elapsedRealtime() + 30_000L
        for (direction in if (jumped) listOf(1f, -1f) else listOf(-1f, 1f)) {
            for (step in 0 until 80) {
                if (android.os.SystemClock.elapsedRealtime() >= deadline) break
                if (!scrollListsBy(direction * scrollStepPx())) break
                if (found()) return
            }
        }
        assertTrue("这条会话里找不到结果卡：$summary / $tag；跳到消息=$jumped；视口=${listViewport()}", found())
    }

    /** 失败时的现场信息：卡片表头位置 + 两棵树里同名节点的位置。 */
    private fun describeCards(button: String): String {
        val headers = rule.onAllNodesWithText("助手操作", useUnmergedTree = true).fetchSemanticsNodes()
            .map { "${it.boundsInRoot}@${it.id}" }
        val merged = rule.onAllNodesWithText(button).fetchSemanticsNodes().map { "${it.boundsInRoot}@${it.id}" }
        val unmerged = rule.onAllNodesWithText(button, useUnmergedTree = true).fetchSemanticsNodes()
            .map { "${it.boundsInRoot}@${it.id}" }
        val sums = listOf(SUM_UPDATE_DONE, SUM_UPDATE_PREVIEW, SUM_DELETE_NOTE_PREVIEW, SUM_DELETE_VOCAB_PREVIEW, SUM_CANCELLED, SUM_NOTE_DONE, SUM_TASK_DONE)
            .map { s -> s.take(8) + "=" + rule.onAllNodesWithText(s, useUnmergedTree = true).fetchSemanticsNodes().map { "${it.boundsInRoot}@${it.id}" } }
        return "表头=$headers；合并树同名=$merged；未合并树同名=$unmerged；摘要=$sums；屏幕=${screenWidthPx()}x${screenHeightPx()}"
    }

    /** 展开这张卡的差异，并核对卡上的「操作编号」确实是本轮这条记录。 */
    private fun expandAndCheckOperationId(summary: String, actionId: String) {
        val disclosure = ensureCardNodeVisible(summary, "查看具体差异与影响")
        interactionFor(disclosure).performClick()
        rule.waitForIdle()
        val marker = "操作编号 ${actionId.take(8)}"
        val markerNode = ensureCardNodeVisible(summary, marker, substring = true)
        assertTrue("卡片上显示的操作编号不是本轮这条记录（应为 $marker）", nodeTexts(markerNode).any { it.contains(marker) })
    }

    // ------------------------------------------------------------------ 领域读回

    private fun meaningOf(id: String): String? = snapshot().vocabEntries().firstOrNull { it.id == id }?.meaning
    private fun cardOf(id: String): ConceptCard? = snapshot().conceptCards().firstOrNull { it.id == id }
    private fun taskNote(): String? = snapshot().tasks.firstOrNull { it.id == taskId }?.note

    /** 夹具任务行的现状（排程可能后台改任务，排查用）。 */
    private fun taskDump(): String =
        snapshot().tasks.filter { it.id == taskId || it.title == TASK_TITLE }
            .joinToString { "${it.id}|${it.date}|${it.nodeId}|${it.kind}|${it.status}|note=${it.note}" }
            .ifBlank { "(没有这一行)" }
    private fun actionStatus(id: String): String? = snapshot().aiAction(id)?.status
    private fun actionRequestId(id: String): String = snapshot().aiAction(id)?.requestId.orEmpty()
    private fun actionCountForRequest(id: String): Int {
        val requestId = actionRequestId(id)
        if (requestId.isBlank()) return 0
        return snapshot().aiActions().count { it.requestId == requestId }
    }

    // ------------------------------------------------------------------ 入口与导航

    private fun onChatScreen(): Boolean =
        rule.onAllNodesWithContentDescription("历史会话").fetchSemanticsNodes().isNotEmpty()

    private fun onTodayScreen(): Boolean = screenHasText("今日") && !onChatScreen()

    private fun pressBack() {
        shell("input keyevent 4")
        rule.waitForIdle()
        Thread.sleep(350)
        rule.waitForIdle()
    }

    /** 一直按返回，直到回到今天的首页（键盘会先吃掉一次返回）。 */
    private fun backToToday(maxPresses: Int = 4) {
        repeat(maxPresses) {
            if (onTodayScreen()) return
            pressBack()
        }
        assertTrue("没有回到今天的首页", onTodayScreen())
    }

    /** 一直按返回，直到回到刚才那一个 AI 会话。 */
    private fun backToChat(maxPresses: Int = 4) {
        repeat(maxPresses) {
            if (onChatScreen() && screenHasText(SESSION_TITLE)) return
            pressBack()
        }
        assertTrue("没有回到刚才的 AI 会话", onChatScreen() && screenHasText(SESSION_TITLE))
    }

    /** 正式入口：首页 → AI 助手 → 历史会话 → 打开这条合成会话。 */
    private fun openSyntheticSession() {
        waitText("今日")
        tapButton("AI 助手")
        waitText("今天想弄懂什么？")
        tapContentDescription("历史会话")
        waitText("历史会话")
        val lists = rule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)
        for (i in lists.fetchSemanticsNodes().indices.reversed()) {
            if (runCatching { lists[i].performScrollToNode(hasText(SESSION_TITLE)) }.isSuccess) break
        }
        rule.waitForIdle()
        val row = rule.onAllNodesWithText(SESSION_TITLE)
        assertTrue("历史会话里找不到「$SESSION_TITLE」", row.fetchSemanticsNodes().isNotEmpty())
        row.onFirst().performClick()
        rule.waitForIdle()
        waitUntil("进入合成会话") { onChatScreen() && screenHasText(SESSION_TITLE) && !screenHasText("今天想弄懂什么？") }
        rule.waitForIdle()
    }

    // ================================================================== U01

    @Test
    fun u01PreviewConfirmReadBackUndoAndCancelOnRealCards() {
        openSyntheticSession()

        // --- 预览卡：能看清对象、字段、前后差异与「尚未写入」状态；点前数据不变。
        ensureCardComposed(SUM_UPDATE_PREVIEW)
        val before = cardText(SUM_UPDATE_PREVIEW)
        assertTrue("预览卡应说明还没有改动数据，实际：$before", before.contains("待确认") && before.contains("还没有改动数据"))
        assertTrue("预览卡应看得到改动字段的前后差异：$before", before.contains("修改前") && before.contains("修改后"))
        assertTrue("预览卡应看得到目标对象：$before", before.contains(vocabA))
        assertEquals("点击前数据不得改变", VOCAB_A_OLD, meaningOf(vocabA))
        assertEquals("另一条记录（生词 B）不得被波及", VOCAB_B_OLD, meaningOf(vocabB))
        assertNotNull("另一张概念卡不得被波及", cardOf(c3))
        shot("u01-01-preview")

        // 按操作编号确认自己点的是哪张卡。
        expandAndCheckOperationId(SUM_UPDATE_PREVIEW, actUpdate)

        // --- 点「确认执行」：读回正确对象的新值，其他对象原样。
        val confirm = cardButton(SUM_UPDATE_PREVIEW, "确认执行")
        assertTrue("「确认执行」必须可见可点：${confirm.boundsInRoot}", reachable(confirm.boundsInRoot))
        interactionFor(confirm).performClick()
        rule.waitForIdle()
        waitUntil("生词 A 的释义写入") { meaningOf(vocabA) == VOCAB_A_NEW }
        waitUntil("卡片状态变为已完成") { cardText(SUM_UPDATE_DONE).contains("已完成") }
        assertEquals("确认后释义应改变", VOCAB_A_NEW, meaningOf(vocabA))
        assertEquals("另一条生词必须原样", VOCAB_B_OLD, meaningOf(vocabB))
        assertNotNull("另一张概念卡必须原样", cardOf(c3))
        assertEquals("确认执行后不得出现第二条操作记录", 1, actionCountForRequest(actUpdate))
        assertEquals("操作状态应为完成", AiActionRecord.DONE, actionStatus(actUpdate))
        assertFalse("未成功时不得显示已撤回", cardText(SUM_UPDATE_DONE).contains("已撤回"))
        assertFalse("不得卡在执行中", cardText(SUM_UPDATE_DONE).contains("正在执行"))
        shot("u01-02-confirmed")

        // --- 重复快速点击：不得重复写入、不得产生第二条操作。
        val vocabBefore = snapshot().vocabEntries().count { it.id == vocabB }
        assertEquals("删除前生词 B 应当在", 1, vocabBefore)
        val doubleTap = cardButton(SUM_DELETE_VOCAB_PREVIEW, "确认执行")
        interactionFor(doubleTap).performTouchInput { click(); click() }
        rule.waitForIdle()
        waitUntil("生词 B 被删除") { meaningOf(vocabB) == null }
        assertEquals("重复点击不得产生第二条操作记录", 1, actionCountForRequest(actDeleteVocab))
        assertEquals("重复点击后操作状态应为完成", AiActionRecord.DONE, actionStatus(actDeleteVocab))
        assertEquals("生词 B 只应被删掉一条", 0, snapshot().vocabEntries().count { it.id == vocabB })
        assertEquals("另一条生词不能被波及", VOCAB_A_NEW, meaningOf(vocabA))

        // --- 「撤回」：读回原值，卡片状态同步。
        val undoRec = snapshot().aiAction(actUpdate)
        assertEquals(
            "撤回前该操作记录必须可撤回（实际 status=${undoRec?.status} undoable=${undoRec?.undoable} " +
                "truncated=${undoRec?.truncated} undoneAt=${undoRec?.undoneAt}）",
            AiActionRecord.DONE,
            undoRec?.status
        )
        assertTrue("撤回前该操作记录必须 undoable", undoRec?.undoable == true)
        val undo = cardButton(SUM_UPDATE_DONE, "撤回")
        assertTrue("「撤回」必须可见可点：${undo.boundsInRoot}", reachable(undo.boundsInRoot))
        interactionFor(undo).performClick()
        rule.waitForIdle()
        waitUntil("撤回后释义读回原值") { meaningOf(vocabA) == VOCAB_A_OLD }
        assertEquals("撤回后必须读回原值", VOCAB_A_OLD, meaningOf(vocabA))
        waitUntil("卡片状态变为已撤回") { cardText(SUM_UPDATE_DONE).contains("已撤回") }
        assertEquals("撤回后操作状态应为已撤回", AiActionRecord.REVERTED, actionStatus(actUpdate))
        shot("u01-03-undone")

        // --- 「取消」：本地未写入，其他卡不被误取消。
        val cancel = cardButton(SUM_DELETE_NOTE_PREVIEW, "取消")
        interactionFor(cancel).performClick()
        rule.waitForIdle()
        waitUntil("卡片状态变为已取消") { cardText(SUM_CANCELLED).contains("已取消") }
        assertNotNull("取消后概念卡不得被删除", cardOf(c3))
        assertEquals("取消后概念卡内容不得改变", EXPLAIN_C3, cardOf(c3)?.explanation)
        assertEquals("取消不得影响别的卡的撤回结果", VOCAB_A_OLD, meaningOf(vocabA))
        assertEquals("取消不得影响别的卡的完成结果", AiActionRecord.DONE, actionStatus(actDeleteVocab))
        assertEquals("取消不得影响别的卡的撤回状态", AiActionRecord.REVERTED, actionStatus(actUpdate))
        shot("u01-04-cancelled")
    }

    // ================================================================== U02

    @Test
    fun u02ViewTargetOpensRealIdAndReturnKeepsSameSession() {
        val sessionsBefore = snapshot().chatSessions().size
        assertNotNull("夹具任务行在开跑前就不存在：${taskDump()}", taskNote())
        openSyntheticSession()
        assertNotNull("进入会话后夹具任务行不见了：${taskDump()}", taskNote())

        // --- 「查看概念卡」：打开真实目标ID（同名卡不能靠标题区分）。
        val view = cardButton(SUM_NOTE_DONE, "查看概念卡")
        val beforeViewport = requireNotNull(listViewport()) { "打开前无法取得聊天列表视口" }
        val beforeButton = view.boundsInRoot
        assertTrue("打开前目标按钮必须在聊天视口内：$beforeButton / $beforeViewport",
            beforeButton.width > 0f && beforeButton.height > 0f &&
                beforeButton.top >= beforeViewport.top - 2f && beforeButton.bottom <= beforeViewport.bottom + 2f)
        interactionFor(view).performClick()
        rule.waitForIdle()
        waitText("编辑概念卡")
        waitUntil("打开的是本次修改的那张概念卡") { editableTexts().any { it.contains(EXPLAIN_C2_AFTER) } }
        assertFalse("不能打开另一张同名卡", editableTexts().any { it.contains(EXPLAIN_C1) })
        assertFalse("任务笔记不能串路由到概念卡", screenHasText(TASK_TITLE))
        shot("u02-01-concept-card")

        // --- 返回：仍是刚才的会话，消息/操作卡/草稿/附件引用都在，不新建会话、不重复执行。
        backToChat()
        waitUntil("回到原会话") { screenHasText(SESSION_TITLE) }
        assertEquals("返回不得新建会话", sessionsBefore + 1, snapshot().chatSessions().size)
        assertEquals("返回后操作状态不得被再次执行", AiActionRecord.DONE, actionStatus(actNote))
        assertEquals("返回后任务笔记不得被重复写入（任务行：${taskDump()}）", TASK_NOTE_NEW, taskNote())
        assertTrue("返回后草稿必须还在", screenHasText(DRAFT, substring = true))
        assertTrue("返回后附件引用必须还在", screenHasText("已添加 1/", substring = true))
        // 区分「数据丢了」和「只是滚出视口」：先读会话数据，再看屏。
        val backSession = snapshot().chatSessions().firstOrNull { it.id == sessionId }
        val backCardIds = backSession?.messages?.firstOrNull { it.id == "$TAG-msg-4" }?.actionIds.orEmpty()
        assertTrue(
            "返回后会话数据里这张卡必须还在（实际 actionIds=$backCardIds）",
            backCardIds.contains(actNote) && backCardIds.contains(actTask)
        )
        assertTrue(
            "返回后会话数据里全部 6 条消息必须还在（实际 ${backSession?.messages?.size} 条）",
            backSession?.messages?.size == 6
        )
        assertTrue(
            "返回后消息内容必须还在（实际：${backSession?.messages?.map { it.text.take(12) }}）",
            backSession?.messages?.any { it.text.contains("第 3 条：这些内容都请确认一遍") } == true
        )
        // 任何主动滚动前，检查同一操作 ID 的原按钮及聊天视口；预合成的零 bounds 不算可见。
        rule.waitForIdle()
        val afterViewport = requireNotNull(listViewport()) { "返回后无法取得聊天列表视口" }
        val returnedNodes = rule.onAllNodes(
            hasText("查看概念卡") and hasAnyAncestor(hasTestTag(cardTag(SUM_NOTE_DONE))),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        val restoredButton = returnedNodes.firstOrNull { node ->
            val b = node.boundsInRoot
            b.width > 0f && b.height > 0f && b.top >= afterViewport.top - 2f && b.bottom <= afterViewport.bottom + 2f
        }
        assertNotNull("返回后原按钮必须直接在聊天视口内；打开前=$beforeButton / $beforeViewport；返回后=${returnedNodes.map { it.boundsInRoot }} / $afterViewport\n${dumpScreen()}", restoredButton)
        val beforeRelativeTop = beforeButton.top - beforeViewport.top
        val afterRelativeTop = restoredButton!!.boundsInRoot.top - afterViewport.top
        val tolerance = 24f * InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        assertTrue("返回后位置偏移过大：打开前=$beforeRelativeTop，返回后=$afterRelativeTop，容差=$tolerance",
            kotlin.math.abs(beforeRelativeTop - afterRelativeTop) <= tolerance)
        shot("u02-02-returned")

        // 独立验证滚走后仍能找到同一个操作卡，不把预合成节点当作可见。
        fun targetInViewport(): Boolean {
            val viewport = requireNotNull(listViewport())
            return rule.onAllNodes(
                hasText("查看概念卡") and hasAnyAncestor(hasTestTag(cardTag(SUM_NOTE_DONE))),
                useUnmergedTree = true
            ).fetchSemanticsNodes().any { node ->
                val b = node.boundsInRoot
                b.width > 0f && b.height > 0f && b.bottom > viewport.top && b.top < viewport.bottom
            }
        }
        var moved = false
        for (direction in listOf(1f, -1f)) {
            for (step in 0 until 120) {
                if (!scrollListsBy(direction * scrollStepPx())) break
                moved = true
                if (!targetInViewport()) break
            }
            if (moved && !targetInViewport()) break
        }
        assertTrue("必须先滚离原位置，才能验证滚回", moved)
        assertFalse("有界双向滚动后目标按钮应离开视口；视口=${listViewport()}", targetInViewport())
        val foundAgain = ensureCardNodeVisible(SUM_NOTE_DONE, "查看概念卡")
        val foundViewport = requireNotNull(listViewport())
        assertTrue("滚回后原按钮必须进入聊天视口：${foundAgain.boundsInRoot} / $foundViewport",
            foundAgain.boundsInRoot.top >= foundViewport.top - 2f && foundAgain.boundsInRoot.bottom <= foundViewport.bottom + 2f)

        // --- 任务笔记卡片：必须走任务详情，不与概念卡串路由。
        val openTask = cardButton(SUM_TASK_DONE, "打开任务")
        interactionFor(openTask).performClick()
        rule.waitForIdle()
        waitText(TASK_TITLE)
        assertFalse("任务页不得显示概念卡编辑器", screenHasText(EXPLAIN_C2_AFTER))
        shot("u02-02-task")
        backToChat()
        assertTrue("从任务页返回仍是同一会话", screenHasText(SESSION_TITLE))
        assertEquals("从任务页返回不得新建会话", sessionsBefore + 1, snapshot().chatSessions().size)
        assertEquals("从任务页返回不得重复执行任务笔记", TASK_NOTE_NEW, taskNote())
    }

    // ================================================================== U03

    @Test
    fun u03KeyboardLongContentAndLargeFontKeepActionsReachable() {
        val layouts = listOf(
            Triple("正常字号竖屏", 1.0f, 0),
            Triple("1.3 倍竖屏", 1.3f, 0),
            Triple("2 倍竖屏", 2.0f, 0),
            Triple("约 400dp 横屏", 1.0f, 1)
        )
        for ((label, scale, rotation) in layouts) {
            applyLayout(scale, rotation)
            // 重建 Activity 后导航状态会保留，上一轮可能停在聊天页；先回到今日页再走正式入口。
            backToToday()
            openSyntheticSession()

            // 输入区：输入框、发送、附件入口都还在屏幕内。
            val input = rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue("[$label] 聊天输入框不存在", input.isNotEmpty())
            val inputBox = input.first()
            assertTrue("[$label] 输入框必须可见：${inputBox.boundsInRoot}", fullyReachable(inputBox.boundsInRoot))
            val send = rule.onAllNodesWithContentDescription("发送").fetchSemanticsNodes()
            assertTrue("[$label] 发送按钮不存在", send.isNotEmpty())
            assertTrue("[$label] 发送按钮必须可见：${send.first().boundsInRoot}", fullyReachable(send.first().boundsInRoot))
            val attach = rule.onAllNodesWithContentDescription(ATTACH_LABEL).fetchSemanticsNodes()
            assertTrue("[$label] 附件入口不存在", attach.isNotEmpty())
            assertTrue("[$label] 附件入口必须可见：${attach.first().boundsInRoot}", fullyReachable(attach.first().boundsInRoot))

            // 关键按钮的无障碍名称与点击区域（只看语义树，不声称 TalkBack 读屏通过）。
            val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
            val minTouch = 48f * density
            listOf("发送" to send.first(), ATTACH_LABEL to attach.first()).forEach { (name, node) ->
                val b = node.boundsInRoot
                assertTrue("[$label] 「$name」缺少无障碍名称", node.config[SemanticsProperties.ContentDescription]?.any { it.isNotBlank() } == true)
                assertTrue("[$label] 「$name」点击区域过小：$b（要求不小于 ${minTouch.toInt()}px）", b.width >= minTouch - 2f && b.height >= minTouch - 2f)
            }

            // 预览卡的「确认执行」可达。
            val confirm = cardButton(SUM_UPDATE_PREVIEW, "确认执行")
            assertTrue("[$label] 「确认执行」必须可见：${confirm.boundsInRoot}", reachable(confirm.boundsInRoot))
            assertTrue("[$label] 「确认执行」必须横向放得下：${confirm.boundsInRoot}", onScreen(confirm.boundsInRoot))

            // 已完成卡的按钮（撤回 / 查看概念卡 / 操作记录）也要能点到。
            val view = cardButton(SUM_NOTE_DONE, "查看概念卡")
            assertTrue("[$label] 「查看概念卡」必须可见：${view.boundsInRoot}", reachable(view.boundsInRoot))
            assertTrue("[$label] 「查看概念卡」必须横向放得下：${view.boundsInRoot}", onScreen(view.boundsInRoot))
            val history = cardButton(SUM_NOTE_DONE, "操作记录")
            assertTrue("[$label] 「操作记录」必须可见：${history.boundsInRoot}", reachable(history.boundsInRoot))
            assertTrue("[$label] 「操作记录」必须横向放得下：${history.boundsInRoot}", onScreen(history.boundsInRoot))

            // 整屏不得横向溢出。
            val overflow = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .filter { it.boundsInRoot.width > 0f && it.boundsInRoot.right > screenWidthPx() + 2f }
            assertTrue("[$label] 出现横向溢出：${overflow.map { it.boundsInRoot }}", overflow.isEmpty())

            // 键盘弹出时，输入、发送、附件入口仍然可达（以键盘上沿为可操作区上界）。
            val imeUp = showIme()
            assertTrue("[$label] 键盘没有弹出，无法核对键盘遮挡", imeUp)
            val imeTop = imeTopPx()
            println("AI_UI_IME label=$label top=$imeTop screenHeight=${screenHeightPx()}")
            val inputWithIme = rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue("[$label] 键盘弹起后输入框仍在", inputWithIme.isNotEmpty())
            assertTrue(
                "[$label] 键盘弹起后输入框必须可见：${inputWithIme.first().boundsInRoot}（键盘上沿 $imeTop）",
                fullyReachable(inputWithIme.first().boundsInRoot, imeTop)
            )
            val sendWithIme = rule.onAllNodesWithContentDescription("发送").fetchSemanticsNodes()
            assertTrue(
                "[$label] 键盘弹起后发送按钮必须可见：${sendWithIme.firstOrNull()?.boundsInRoot}（键盘上沿 $imeTop）",
                sendWithIme.isNotEmpty() && fullyReachable(sendWithIme.first().boundsInRoot, imeTop)
            )
            val attachWithIme = rule.onAllNodesWithContentDescription(ATTACH_LABEL).fetchSemanticsNodes()
            assertTrue(
                "[$label] 键盘弹起后附件入口必须可见：${attachWithIme.firstOrNull()?.boundsInRoot}（键盘上沿 $imeTop）",
                attachWithIme.isNotEmpty() && fullyReachable(attachWithIme.first().boundsInRoot, imeTop)
            )
            assertTrue("[$label] 键盘弹起后输入框不得被挤成细线", inputWithIme.first().boundsInRoot.height >= minTouch - 2f)
            listOf("发送" to sendWithIme.first(), ATTACH_LABEL to attachWithIme.first()).forEach { (name, node) ->
                val bounds = node.boundsInRoot
                assertTrue("[$label] 键盘弹起后 $name 必须保留完整触摸区：$bounds", bounds.width >= minTouch - 2f && bounds.height >= minTouch - 2f)
            }
            println("AI_UI_IME_BOUNDS label=$label input=${inputWithIme.first().boundsInRoot} send=${sendWithIme.first().boundsInRoot} attach=${attachWithIme.first().boundsInRoot}")
            shot("u03-${layoutSlug(label)}-ime")

            // 输入中文草稿 → 立刻返回 → 再进入原会话：草稿与附件不丢，不误发送。
            val typed = "合成草稿[$label] 中文输入"
            rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).onFirst().performTextReplacement(typed)
            rule.waitForIdle()
            assertTrue("[$label] 输入后草稿应可见", screenHasText(typed, substring = true))
            waitUntil("[$label] 草稿已落盘") { snapshot().chatSession(sessionId)?.draft == typed }
            val sessionsBefore = snapshot().chatSessions().size
            backToToday()
            openSyntheticSession()
            assertTrue("[$label] 重新进入后草稿不得丢", screenHasText(typed, substring = true))
            assertTrue("[$label] 重新进入后附件引用不得丢", screenHasText("已添加 1/", substring = true))
            assertTrue("[$label] 重新进入不得新建会话", snapshot().chatSessions().size <= sessionsBefore + 1)
            assertEquals("[$label] 草稿输入不得触发任何工具执行", AiActionRecord.PREVIEW, actionStatus(actUpdate))
            assertEquals("[$label] 重新进入后生词 A 不得被改动", VOCAB_A_OLD, meaningOf(vocabA))
            shot("u03-${layoutSlug(label)}-draft")
        }
        applyLayout(1.0f, 0)
    }

    /** 证据文件名用 ASCII（中文名在 adb pull 时编码不稳，拉不回来）。 */
    private fun layoutSlug(label: String): String = when (label) {
        "正常字号竖屏" -> "normal-portrait"
        "1.3 倍竖屏" -> "scale13-portrait"
        "2 倍竖屏" -> "scale2-portrait"
        "约 400dp 横屏" -> "landscape-400dp"
        else -> label.replace(Regex("[^A-Za-z0-9-]"), "_")
    }

    private fun showIme(): Boolean {
        rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).onFirst().performClick()
        rule.waitForIdle()
        val deadline = System.currentTimeMillis() + 8000
        while (System.currentTimeMillis() < deadline) {
            if (runCatching { imeTopPx() in 1 until screenHeightPx() }.getOrDefault(false)) {
                rule.waitForIdle()
                return true
            }
            Thread.sleep(250)
        }
        return false
    }

    private fun applyLayout(scale: Float, rotation: Int) {
        shell("settings put system font_scale $scale")
        shell("settings put system accelerometer_rotation 0")
        shell("settings put system user_rotation $rotation")
        rule.activityRule.scenario.onActivity{it.requestedOrientation=if(rotation==1)ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}
        rule.activityRule.scenario.recreate()
        rule.waitUntil(15000){
            val config=app.resources.configuration
            kotlin.math.abs(config.fontScale-scale)<0.01f && config.orientation==if(rotation==1)Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        }
        println("AI_UI_LAYOUT requestedScale=$scale actualScale=${app.resources.configuration.fontScale} orientation=${app.resources.configuration.orientation}")
        rule.waitForIdle()
        Thread.sleep(900)
        rule.waitForIdle()
    }
}
