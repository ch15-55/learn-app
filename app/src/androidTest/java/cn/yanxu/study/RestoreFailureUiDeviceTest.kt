package cn.yanxu.study

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyTimerService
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

private const val D2_TAG = "d2-ui"

/**
 * D2：恢复失败后不能让人继续操作那个已经失效的确认框。
 *
 * 走真实 UI 入口：「恢复前安全副本：…」按钮 → 真实恢复预览 → 真实「恢复备份？」确认框 → 真实确认。
 * 夹具是合成数据：可解码的小 JPEG、可用 PdfRenderer 打开的单页 PDF、会话附件、中文草稿、书签、作答记录。
 * 不清真实用户库、不填满真实磁盘、不破坏用户目录——只在自建模拟器上跑（DeviceGuard 要求显式声明归属 AVD）。
 *
 * 覆盖：
 * - 受控恢复失败后：确认框关闭、给出失败原因与「重新选择备份」的下一步、不出现「备份已恢复」；
 *   领域数据与原附件不变、预览暂存已释放（B 线 D1 的释放修复仍然保留）。
 * - 重复点击确认不会启动第二次恢复（不会重复生成安全副本，也不会留下「预览已失效」的二次报错）。
 * - 重新选择同一份合法备份、生成新预览后可以完成恢复（不靠复用旧预览）。
 * - 「计时未暂停」的前置拒绝与真实恢复失败分得开：预览仍然有效、确认框保留并给暂停指引。
 */
@RunWith(AndroidJUnit4::class)
class RestoreFailureUiDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val context: Context = app
    private val day = LocalDate.now()
    private val taskId = "$D2_TAG-task"
    private val stateBTaskId = "$D2_TAG-state-b"
    private val nodeId = "math-008"
    private var imageName = ""
    private var pdfName = ""
    private var chatName = ""
    private var secondClickLanded = false
    private lateinit var originalSafetyId: String

    private fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun snapshot() = runBlocking(Dispatchers.IO) { app.repository.snapshot() }

    /** 让界面重新读一次刚写入的合成数据（activity 由规则启动，@Before 的数据在它之后才写入）。 */
    private fun reloadUi() {
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
    }

    private fun waitText(text: String, substring: Boolean = false) {
        try {
            rule.waitUntil(30000) {
                if (substring) rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
                else rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            val roots = rule.onAllNodes(isRoot())
            val dump = (0 until roots.fetchSemanticsNodes().size).joinToString("\n") { roots[it].printToString() }
            throw AssertionError("界面上找不到「$text」；当前语义树：\n$dump", e)
        }
    }

    private fun textPresent(text: String, substring: Boolean = false): Boolean =
        if (substring) rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        else rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun tap(text: String, substring: Boolean = false) {
        waitText(text, substring)
        val matcher = if (substring) hasText(text, substring = true) else hasText(text)
        val clickable = rule.onAllNodes(matcher and hasClickAction())
        if (clickable.fetchSemanticsNodes().isNotEmpty()) clickable.onFirst().performClick()
        else if (substring) rule.onAllNodesWithText(text, substring = true).onFirst().performClick()
        else rule.onAllNodesWithText(text).onFirst().performClick()
        rule.waitForIdle()
    }

    /** 按这一轮安全副本文件名里的时间戳点，不靠同一分钟里 mtime 相同的另一份。 */
    private fun openSafetyCopy(id: String) {
        scrollTo(id, substring = true)
        tap(id, substring = true)
        try {
            waitText("恢复备份？")
        } catch (e: Throwable) {
            val fault = runBlocking(Dispatchers.IO) { app.repository.snapshot().record<FaultEntry>("last-fault") }
            throw AssertionError(
                "点安全副本 $id 后没有出现「恢复备份？」。最近失败：${fault?.source} ${fault?.message} @ ${fault?.at}",
                e
            )
        }
    }

    /**
     * 「我的」→「安全副本」：恢复前安全副本列表现在在独立页面 me/safety，
     * 旧的单页「数据备份与恢复」入口已在页面迁移时拆掉。
     */
    private fun openSafetyList() {
        backToTop()
        tap("我的")
        scrollTo("安全副本")
        tap("安全副本")
    }

    /** 子页面没有底部导航：按页头的返回箭头退回有底部导航的顶层页面。 */
    private fun backToTop() {
        repeat(4) {
            if (rule.onAllNodesWithText("我的").fetchSemanticsNodes().isNotEmpty()) return
            val back = rule.onAllNodesWithContentDescription("返回")
            if (back.fetchSemanticsNodes().isEmpty()) return
            back.onFirst().performClick()
            rule.waitForIdle()
        }
    }

    /** 「我的」→「恢复备份」：恢复失败的说明显示在这一页。 */
    private fun openRestoreNotePage() {
        backToTop()
        scrollTo("恢复备份")
        tap("恢复备份")
    }

    /** 把 LazyColumn 滚到目标文本。列表项没被合成前 onAllNodesWithText 找不到它，所以必须先滚。 */
    private fun scrollTo(text: String, substring: Boolean = false) {
        rule.waitForIdle()
        val matcher = if (substring) hasText(text, substring = true) else hasText(text)
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        for (i in lists.fetchSemanticsNodes().indices.reversed()) {
            val ok = runCatching { lists[i].performScrollToNode(matcher) }.isSuccess
            if (ok) { rule.waitForIdle(); return }
        }
        throw AssertionError("界面里滚不到「$text」")
    }

    /** 点「确认」。返回是否真的点到了（对话框已经关掉时返回 false）。 */
    private fun tapConfirm(): Boolean {
        val nodes = rule.onAllNodesWithText("确认").fetchSemanticsNodes()
        if (nodes.isEmpty()) return false
        rule.onAllNodesWithText("确认").onLast().performClick()
        return true
    }

    /**
     * 合成夹具自己的领域值（按内容比对，不只比数量）。
     * 注意：整库任务集合会被 App 自己的排程在 Activity 重新创建时补出新的轮次任务（正常后台行为，与恢复无关），
     * 所以这里只固定夹具自身的记录，任务集合另用「一个都不能少」来对照。
     */
    private fun domainValues(): Map<String, String> {
        val s = snapshot()
        return linkedMapOf(
            "task.title" to (s.tasks.firstOrNull { it.id == taskId }?.title ?: ""),
            "task.status" to (s.tasks.firstOrNull { it.id == taskId }?.status ?: ""),
            "task.minutes" to (s.tasks.firstOrNull { it.id == taskId }?.minutes?.toString() ?: ""),
            "task.nodeId" to (s.tasks.firstOrNull { it.id == taskId }?.nodeId ?: ""),
            "attempt.accuracy" to (s.attempts.firstOrNull { it.id == "$D2_TAG-attempt" }?.accuracy?.toString() ?: ""),
            "attempt.comment" to (s.attempts.firstOrNull { it.id == "$D2_TAG-attempt" }?.comment ?: ""),
            "session.seconds" to (s.sessions.firstOrNull { it.id == "$D2_TAG-session" }?.seconds?.toString() ?: ""),
            "image.name" to (s.images.firstOrNull { it.fileName == imageName }?.fileName ?: ""),
            "pdf.name" to (s.pdfMaterials().firstOrNull { it.fileName == pdfName }?.fileName ?: ""),
            "chat.attachments" to s.chatAttachmentNames().sorted().joinToString(","),
            "draft" to (s.chatSessions().firstOrNull { it.draft.isNotBlank() }?.draft ?: ""),
            "bookmark" to (s.record<BookProgress>("book-progress:$nodeId")?.locator ?: ""),
            "stateB.present" to s.tasks.any { it.id == stateBTaskId }.toString()
        )
    }

    /** 全部任务 id（用来确认「一个都没少」）。 */
    private fun taskIds(): List<String> = snapshot().tasks.map { it.id }.sorted()

    private fun evidenceFiles(): List<String> =
        app.repository.evidenceDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList()

    private fun pdfFiles(): List<String> =
        File(context.filesDir, "pdf-materials").listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList()

    private fun chatFiles(): List<String> =
        File(context.filesDir, "chat-files").listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList()

    /** 恢复预览暂存目录（全部附件的解压副本）。 */
    private fun cacheRestoreDirs(): List<String> =
        app.cacheDir.listFiles()?.filter { it.isDirectory && it.name.startsWith("restore-") }?.map { it.name }?.sorted() ?: emptyList()

    /** 应用自己的「恢复前安全副本」。 */
    private fun safetyCopies(): List<String> =
        app.repository.context.filesDir.listFiles()
            ?.filter { it.name.startsWith("before-restore-") && it.extension == "zip" }
            ?.map { it.name }?.sorted() ?: emptyList()

    /** 忙碌指示条（Root 顶部的 LinearProgressIndicator）是否还在。 */
    private fun busyIndicatorPresent(): Boolean =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .fetchSemanticsNodes().isNotEmpty()

    @Before fun setUp() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo = automation.serviceInfo.also {
            it.flags = it.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        app.stopService(Intent(app, StudyTimerService::class.java)); delay(250)
        StudyTimerService.task.value = null; StudyTimerService.seconds.value = 0
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        // 先给通知权限：否则首次启动的系统权限弹窗会把 Activity 挡在 PAUSED，界面驱动跑不下去。
        shell("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS")

        // 上一轮遗留的安全副本先清掉，保证界面里列出的就是本轮这一份。
        app.repository.context.filesDir.listFiles()
            ?.filter { it.name.startsWith("before-restore-") && it.extension == "zip" }
            ?.forEach { it.delete() }

        val r = app.repository
        app.database.clearAllTables()
        r.initialize(false)
        val s = r.snapshot()
        r.saveProfile(s.profile.copy(onboarded = true, startDate = day.toString()), s.goal)
        r.dao.clearTasks(); r.dao.clearCourses()

        // 状态 A：任务、作答、计时、书签、题图、PDF、会话草稿与会话附件。
        r.dao.putTasks(listOf(LearningTask(taskId, nodeId, day.toString(), "合成 D2 夹具任务", 25, "基础", status = "已完成")))
        r.dao.putAssignments(listOf(TaskAssignment(taskId, taskId, day.toString(), 540, 570)))
        r.dao.putSessions(listOf(LearningSession("$D2_TAG-session", taskId, day.toString(), 1800L, System.currentTimeMillis())))
        r.dao.putAttempts(listOf(PracticeAttempt("$D2_TAG-attempt", taskId, nodeId, day.toString(), 75, 1, "基础", "合成 D2 作答记录")))
        r.putRecord("book-progress:$nodeId", BookProgress(nodeId, book = "合成 D2 书册", edition = "2027版", locator = "第2讲第3段", nextExercise = "8", completedUnits = 2))

        val jpeg = writeSyntheticJpeg(File(app.cacheDir, "$D2_TAG-source.jpg"), seed = 5)
        val imageId = r.attach(taskId, Uri.fromFile(jpeg), "合成 D2 题图", false)
        assertTrue("合成题图应已写入", imageId.isNotBlank())
        imageName = r.snapshot().images.first { it.id == imageId }.fileName

        val pdf = writeSyntheticPdf(File(app.cacheDir, "$D2_TAG-source.pdf"), "合成 D2 PDF 第 1 页")
        pdfName = r.importPdf(Uri.fromFile(pdf), "合成 D2 PDF").fileName

        val chatSrc = writeSyntheticJpeg(File(app.cacheDir, "$D2_TAG-chat-source.jpg"), seed = 13)
        val attachment = r.prepareChatAttachment(Uri.fromFile(chatSrc), "合成 D2 会话附件")
        chatName = attachment.fileName
        val session = r.newChatSession(ChatContext("task", taskId, "合成 D2 夹具任务"))
        r.saveChatSession(session.copy(
            draft = "未发送的 D2 中文草稿「引号」\n第二行",
            draftAttachments = listOf(attachment),
            messages = listOf(ChatMessage("$D2_TAG-msg", ChatMessage.USER, "合成 D2 消息正文", attachments = listOf(attachment)))
        ))

        // 导出状态 A，再把库改成状态 B（多一项任务），然后恢复状态 A：
        // 这一步会真实生成「恢复前安全副本」（内容是状态 B），界面随后就能列出它。
        val manager = BackupManager(r)
        val zip = File(app.cacheDir, "$D2_TAG-state-a.zip")
        manager.export(Uri.fromFile(zip))
        r.dao.putTasks(listOf(
            LearningTask(taskId, nodeId, day.toString(), "合成 D2 夹具任务", 25, "基础", status = "已完成"),
            LearningTask(stateBTaskId, "cs-101", day.toString(), "状态 B 专属任务", 20, "基础")
        ))
        manager.restore(manager.preview(Uri.fromFile(zip)))
        assertEquals("本轮只应存在一份恢复前安全副本", 1, safetyCopies().size)
        originalSafetyId = safetyCopies().single().removePrefix("before-restore-").removeSuffix(".zip")

        // 恢复是「替换」语义：附件文件会被改名成新的 UUID，所以夹具标识要在恢复之后重新读一次。
        val restored = r.snapshot()
        imageName = restored.images.first { it.id == imageId }.fileName
        pdfName = restored.pdfMaterials().first().fileName
        chatName = restored.chatAttachmentNames().first()
        assertTrue("题图应仍在", File(r.evidenceDir, imageName).isFile)
        assertTrue("PDF 应仍在", File(File(context.filesDir, "pdf-materials"), pdfName).isFile)
    }

    @After fun tearDown() {
        runCatching { app.repository.evidenceDir.setWritable(true, false) }
        runCatching { StudyTimerService.task.value = null }
        runCatching { File(app.cacheDir, "$D2_TAG-source.jpg").delete() }
        runCatching { File(app.cacheDir, "$D2_TAG-source.pdf").delete() }
        runCatching { File(app.cacheDir, "$D2_TAG-chat-source.jpg").delete() }
        runCatching { File(app.cacheDir, "$D2_TAG-state-a.zip").delete() }
    }

    // ------------------------------------------------------------------

    @Test fun restoreFailureClosesConfirmShowsReasonAndAllowsReselect() {
        val stateA = domainValues()
        val beforeFiles = evidenceFiles()
        val beforePdfs = pdfFiles()
        val beforeChats = chatFiles()
        val beforeRestoreDirs = cacheRestoreDirs()
        val beforeSafety = safetyCopies()
        val beforeTaskIds = taskIds()
        assertEquals("状态 A 不应含状态 B 任务", "false", stateA["stateB.present"])

        reloadUi()
        waitText("今日")
        openSafetyList()
        openSafetyCopy(originalSafetyId)
        val stagingDuringPreview = cacheRestoreDirs()
        assertEquals("预览后应恰好多出一份恢复暂存", beforeRestoreDirs.size + 1, stagingDuringPreview.size)
        val staleStaging = stagingDuringPreview.first { it !in beforeRestoreDirs }

        // 受控 I/O 失败：题图目录不可写，附件复制在中途失败（只在本轮模拟器上，不动真实目录）。
        // 确认是异步的。目录必须保持不可写，直到失败说明出现；提前改回可写会让这次恢复直接成功。
        val evidenceDir = app.repository.evidenceDir
        evidenceDir.setWritable(false, false)
        try {
            assertTrue("第一次「确认」必须点得到", tapConfirm())
            // 连点第二次：不能再起一次恢复。
            secondClickLanded = runCatching { tapConfirm() }.getOrDefault(false)
            openRestoreNotePage()
            waitText("重新选择备份", substring = true)
            waitText("恢复失败", substring = true)
        } finally {
            evidenceDir.setWritable(true, false)
        }
        assertTrue("恢复失败时不得显示「备份已恢复」", !textPresent("备份已恢复"))
        if (secondClickLanded) {
            assertTrue(
                "重复点击不得再起一次恢复（否则会出现「预览已经失效」的二次报错）",
                !textPresent("预览已经失效", substring = true)
            )
        }

        // 失败后确认框必须关闭，不能留着让人反复确认同一个失效预览。
        rule.waitUntil(20000) { rule.onAllNodesWithText("恢复备份？").fetchSemanticsNodes().isEmpty() }
        assertTrue("恢复失败后确认框必须关闭", !textPresent("恢复备份？"))
        rule.waitUntil(20000) { !busyIndicatorPresent() }
        assertTrue("恢复失败后必须结束忙碌状态", !busyIndicatorPresent())

        // 失败后：领域数据、附件文件都不变；预览暂存已释放。
        assertEquals("恢复失败后领域值必须保持不变", stateA, domainValues())
        assertTrue("恢复失败后原有任务一个都不能少", taskIds().containsAll(beforeTaskIds))
        assertEquals("恢复失败后题图文件必须保持不变", beforeFiles, evidenceFiles())
        assertEquals("恢复失败后 PDF 文件必须保持不变", beforePdfs, pdfFiles())
        assertEquals("恢复失败后会话附件必须保持不变", beforeChats, chatFiles())
        assertEquals("恢复失败后预览暂存必须释放", beforeRestoreDirs, cacheRestoreDirs())
        assertTrue("失败的预览暂存目录应已删除", !File(app.cacheDir, staleStaging).exists())
        // 一次确认只能生成一份安全副本。
        assertEquals("一次确认只能生成一份恢复前安全副本", beforeSafety.size + 1, safetyCopies().size)

        // 附件仍然可用：题图能解码、PDF 能打开。
        val image = app.repository.evidenceDir.listFiles()?.firstOrNull { it.name == imageName }
        assertNotNull("题图文件应仍在", image)
        assertNotNull("题图应仍能解码", BitmapFactory.decodeFile(image!!.absolutePath))
        val pdf = File(File(context.filesDir, "pdf-materials"), pdfName)
        assertTrue("PDF 应仍在", pdf.isFile)
        assertEquals("PDF 应仍能打开", 1, pdfPageCount(pdf))

        // 重新选择同一份合法备份（界面里的「恢复前安全副本」列表）→ 生成新预览 → 完成恢复。
        openSafetyList()
        val entries = rule.onAllNodes(hasText("恢复前安全副本：", substring = true) and hasClickAction()).fetchSemanticsNodes()
        assertEquals("失败尝试自己也会留下一份安全副本，列表里应有两份", 2, entries.size)
        // 重新选回本轮最初那份（内容是状态 B）。文件名里的时间戳唯一，不按 mtime 猜最后一条。
        openSafetyCopy(originalSafetyId)

        val stagingBeforeSuccess = cacheRestoreDirs()
        assertEquals("重新选择后应生成新的预览暂存", beforeRestoreDirs.size + 1, stagingBeforeSuccess.size)
        assertTrue("新预览必须是新对象，不能复用已失效的旧暂存", stagingBeforeSuccess.none { it == staleStaging })

        assertTrue("「确认」必须点得到", tapConfirm())
        waitText("备份已恢复")
        rule.waitUntil(20000) { rule.onAllNodesWithText("恢复备份？").fetchSemanticsNodes().isEmpty() }

        // 恢复真的生效了：库里出现了状态 B 专属的那一项。
        val after = domainValues()
        assertEquals("重新选择后恢复应真的生效", "true", after["stateB.present"])
        // 恢复是「替换」语义：附件文件会被改名成新的 UUID，所以这里对照「附件还在、还能用」，
        // 而不是对照旧文件名。
        val afterSnapshot = snapshot()
        assertEquals("恢复后题图应保留", 1, afterSnapshot.images.size)
        val afterImage = File(app.repository.evidenceDir, afterSnapshot.images.first().fileName)
        assertTrue("恢复后题图文件应存在", afterImage.isFile)
        assertNotNull("恢复后题图应仍能解码", BitmapFactory.decodeFile(afterImage.absolutePath))
        assertEquals("恢复后 PDF 应保留", 1, afterSnapshot.pdfMaterials().size)
        val afterPdf = File(File(context.filesDir, "pdf-materials"), afterSnapshot.pdfMaterials().first().fileName)
        assertTrue("恢复后 PDF 文件应存在", afterPdf.isFile)
        assertEquals("恢复后 PDF 应仍能打开", 1, pdfPageCount(afterPdf))
        assertEquals("恢复后会话附件应保留", 1, afterSnapshot.chatAttachmentNames().size)
        assertTrue("恢复后会话附件文件应存在", File(File(context.filesDir, "chat-files"), afterSnapshot.chatAttachmentNames().first()).isFile)
        assertEquals("恢复后预览暂存必须释放", beforeRestoreDirs, cacheRestoreDirs())
    }

    // ------------------------------------------------------------------

    @Test fun timerNotPausedKeepsPreviewValidAndDoesNotStartRestore() {
        val stateA = domainValues()
        val beforeSafety = safetyCopies()
        val beforeRestoreDirs = cacheRestoreDirs()

        reloadUi()
        waitText("今日")
        openSafetyList()
        openSafetyCopy(originalSafetyId)
        val stagingDuringPreview = cacheRestoreDirs()
        assertEquals("预览后应恰好多出一份恢复暂存", beforeRestoreDirs.size + 1, stagingDuringPreview.size)

        // 模拟「计时未暂停」的前置条件（用计时状态流模拟，不真的启动计时服务）。
        StudyTimerService.task.value = taskId
        assertTrue("「确认」必须点得到", tapConfirm())

        // 前置拒绝：确认框保留（预览仍然有效），并给出暂停指引。
        waitText("请先暂停学习计时", substring = true)
        rule.waitUntil(20000) { rule.onAllNodesWithText("恢复备份？").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("前置拒绝时确认框应保留（预览仍然有效）", textPresent("恢复备份？"))
        assertTrue("前置拒绝不得当成恢复失败", !textPresent("恢复失败", substring = true))
        assertEquals("前置拒绝不得启动恢复（不该生成安全副本）", beforeSafety, safetyCopies())
        // 前置拒绝时预览仍然有效：暂存既没被释放，也没被换掉。
        assertEquals("前置拒绝时预览暂存必须仍然存在", beforeRestoreDirs.size + 1, cacheRestoreDirs().size)
        assertTrue("前置拒绝时预览暂存必须仍然可用", File(app.cacheDir, stagingDuringPreview.first { it !in beforeRestoreDirs }).isDirectory)
        assertEquals("前置拒绝不得改动领域值", stateA, domainValues())

        // 暂停计时后，同一个仍然有效的预览可以直接完成恢复。
        StudyTimerService.task.value = null
        assertTrue("「确认」必须点得到", tapConfirm())
        waitText("备份已恢复")
        rule.waitUntil(20000) { rule.onAllNodesWithText("恢复备份？").fetchSemanticsNodes().isEmpty() }
        assertEquals("恢复后应真的生效", "true", domainValues()["stateB.present"])
    }
}
