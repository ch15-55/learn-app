package cn.yanxu.study

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.net.Uri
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

/**
 * 并行 B 线 B02：两种取消都不改用户数据。
 *
 * 这里只走真实系统入口：
 * - 「导出完整 ZIP 备份」会真的打开系统创建文档选择器，然后按返回取消；
 * - 「恢复前安全副本」按钮会真的生成恢复预览，然后点「取消」丢弃。
 * 只调用 discard() 不算系统选择器取消；仓库层的丢弃另在 ParallelBackupRecoveryDeviceTest 里单独记账。
 */
@RunWith(AndroidJUnit4::class)
class ParallelBackupCancelUiDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val context: Context = app
    private val day = LocalDate.now()
    private val taskId = "par-b-ui-task"
    private val nodeId = "math-008"
    private var exportZip: File? = null

    private fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** 当前前台 Activity 的包名。 */
    private fun foregroundPackage(): String {
        val text = shell("dumpsys activity activities")
        val line = text.lineSequence().firstOrNull { it.contains("topResumedActivity") }
            ?: text.lineSequence().firstOrNull { it.contains("mResumedActivity") }
            ?: return ""
        return Regex("u\\d+ ([A-Za-z0-9_.]+)/").find(line)?.groupValues?.get(1) ?: ""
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

    private fun tap(text: String, substring: Boolean = false) {
        waitText(text, substring)
        val matcher = if (substring) hasText(text, substring = true) else hasText(text)
        val clickable = rule.onAllNodes(matcher and hasClickAction())
        if (clickable.fetchSemanticsNodes().isNotEmpty()) clickable.onFirst().performClick()
        else if (substring) rule.onAllNodesWithText(text, substring = true).onFirst().performClick()
        else rule.onAllNodesWithText(text).onFirst().performClick()
        rule.waitForIdle()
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

    private fun openEntry(route:String) {
        val matcher=hasTestTag("entry:$route")
        val lists=rule.onAllNodes(hasScrollToIndexAction())
        if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())lists.onLast().performScrollToNode(matcher)
        rule.onNode(matcher).performScrollTo().performClick()
        rule.waitUntil(15000){rule.onAllNodesWithTag("destination:$route").fetchSemanticsNodes().isNotEmpty()}
    }

    private fun capture(label:String) {
        rule.waitForIdle()
        val config=app.resources.configuration
        val shot=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        assertNotNull("必须取得实际页面截图",shot)
        val file=File(app.getExternalFilesDir(null),"rel-$label-f${config.fontScale}-o${config.orientation}.png")
        file.outputStream().use{assertTrue(shot.compress(Bitmap.CompressFormat.PNG,100,it))}
        shot.recycle()
    }

    @Before fun setUp() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        InstrumentationRegistry.getArguments().getString("layoutOrientation")?.let{layout->
            require(layout in setOf("portrait","landscape"))
            val landscape=layout=="landscape"
            rule.activityRule.scenario.onActivity{it.requestedOrientation=if(landscape)ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}
            rule.waitUntil(15000){app.resources.configuration.orientation==if(landscape)Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT}
        }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo = automation.serviceInfo.also {
            it.flags = it.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        app.stopService(Intent(app, StudyTimerService::class.java)); delay(250)
        StudyTimerService.task.value = null; StudyTimerService.seconds.value = 0
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        shell("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS")
        val r = app.repository
        app.database.clearAllTables()
        r.initialize(false)
        val s = r.snapshot()
        r.saveProfile(s.profile.copy(onboarded = true, startDate = day.toString()), s.goal)
        r.dao.clearTasks(); r.dao.clearCourses()
        r.dao.putTasks(listOf(LearningTask(taskId, nodeId, day.toString(), "合成 UI 夹具任务", 25, "基础", status = "已完成")))
        r.dao.putAttempts(listOf(PracticeAttempt("par-b-ui-attempt", taskId, nodeId, day.toString(), 75, 1, "基础", "合成 UI 作答")))
        r.putRecord("book-progress:$nodeId", BookProgress(nodeId, book = "合成 UI 书册", locator = "第1讲第2段"))
        val session = r.newChatSession(ChatContext("task", taskId, "合成 UI 夹具任务"))
        r.saveChatSession(session.copy(draft = "未发送的 UI 中文草稿"))
        val jpeg = writeSyntheticJpeg(File(app.cacheDir, "par-b-ui-source.jpg"), seed = 5)
        val imageId = r.attach(taskId, Uri.fromFile(jpeg), "合成 UI 题图", false)
        assertTrue("合成题图应已写入", imageId.isNotBlank())
    }

    @After fun tearDown() {
        runCatching { exportZip?.delete() }
        runCatching { File(app.cacheDir, "par-b-ui-source.jpg").delete() }
    }

    private fun domainValues(): Map<String, String> {
        val s = snapshot()
        return linkedMapOf(
            "task.title" to (s.tasks.firstOrNull { it.id == taskId }?.title ?: ""),
            "task.status" to (s.tasks.firstOrNull { it.id == taskId }?.status ?: ""),
            "attempt.accuracy" to (s.attempts.firstOrNull { it.id == "par-b-ui-attempt" }?.accuracy?.toString() ?: ""),
            "attempt.comment" to (s.attempts.firstOrNull { it.id == "par-b-ui-attempt" }?.comment ?: ""),
            "draft" to (s.chatSessions().firstOrNull { it.draft.isNotBlank() }?.draft ?: ""),
            "bookmark" to (s.record<BookProgress>("book-progress:$nodeId")?.locator ?: ""),
            "image.count" to s.images.count { it.taskId == taskId }.toString()
        )
    }

    private fun evidenceFiles(): List<String> =
        app.repository.evidenceDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList()

    private fun heldExports(): List<String> =
        File(app.repository.context.filesDir, "exports").listFiles()?.filter { isHeldExport(it) }?.map { it.name } ?: emptyList()

    private fun cacheRestoreDirs(): List<String> =
        app.cacheDir.listFiles()?.filter { it.isDirectory && it.name.startsWith("restore-") }?.map { it.name }?.sorted() ?: emptyList()

    private fun cacheExportTemps(): List<String> =
        app.cacheDir.listFiles()?.filter { it.isFile && it.name.startsWith("export-") }?.map { it.name } ?: emptyList()

    // ------------------------------------------------------------------ B02-a

    @Test fun b02SystemCreateDocumentCancelLeavesLibraryUnchanged() {
        val before = domainValues()
        val beforeFiles = evidenceFiles()
        val beforeHeld = heldExports()
        val beforeRestoreDirs = cacheRestoreDirs()
        val beforeExportTemps = cacheExportTemps()
        val beforeBackupMark = snapshot().record<Long>("last-external-backup")

        reloadUi()
        waitText("今日")
        tap("我的")
        openEntry("me/backup-export")
        scrollTo("导出完整 ZIP 备份")
        capture("backup-export")
        tap("导出完整 ZIP 备份")

        // 系统创建文档选择器必须真的在前台。
        rule.waitUntil(15000) {
            val pkg = foregroundPackage()
            pkg.isNotBlank() && pkg != app.packageName && pkg.contains("documentsui")
        }
        capture("system-create-document")
        // 用户按返回取消。
        shell("input keyevent 4")
        rule.waitUntil(10000){foregroundPackage()==app.packageName}
        rule.waitForIdle()

        // 取消后：领域值、附件文件、偏好与外部备份时间都必须与取消前一致。
        assertEquals("取消导出不得改动任务/成绩/草稿/书签", before, domainValues())
        assertEquals("取消导出不得改动附件文件", beforeFiles, evidenceFiles())
        assertEquals("取消导出不得留下应用内半成品备份", beforeHeld, heldExports())
        assertEquals("取消导出不得留下恢复暂存", beforeRestoreDirs, cacheRestoreDirs())
        assertEquals("取消导出不得留下临时导出文件", beforeExportTemps, cacheExportTemps())
        assertEquals("取消导出不得记下外部备份时间", beforeBackupMark, snapshot().record<Long>("last-external-backup"))
    }

    // ------------------------------------------------------------------ B02-c

    @Test fun b02RestorePreviewCancelFromUiLeavesLibraryUnchanged() {
        val stateA: Map<String, String>
        val beforeFiles: List<String>
        val beforeRestoreDirs: List<String>
        runBlocking(Dispatchers.IO) {
            val r = app.repository
            val manager = BackupManager(r)
            // 先导出状态 A，再把库改成状态 B，然后恢复 A —— 这一步会真实生成"恢复前安全副本"。
            exportZip = File(app.cacheDir, "par-b-ui-state-a.zip")
            manager.export(Uri.fromFile(exportZip!!))
            r.dao.putTasks(listOf(LearningTask("par-b-ui-state-b", "cs-101", day.toString(), "状态 B 任务", 20, "基础")))
            val state = domainValues()
            assertTrue("状态 A 应含合成 UI 任务", state["task.title"] == "合成 UI 夹具任务")
            val previewA = manager.preview(Uri.fromFile(exportZip!!))
            manager.restore(previewA)
            assertEquals("恢复后应回到状态 A", state, domainValues())
            stateA = state
            beforeFiles = evidenceFiles()
            beforeRestoreDirs = cacheRestoreDirs()
        }
        reloadUi()
        waitText("今日")
        tap("我的")
        openEntry("me/safety")
        scrollTo("恢复前安全副本：", substring = true)
        tap("恢复前安全副本：", substring = true)
        // 真的弹出恢复确认框。
        waitText("恢复备份？")
        capture("restore-preview")
        // 点「取消」丢弃预览。
        rule.onAllNodesWithText("取消").onLast().performClick()
        rule.waitForIdle()
        rule.waitUntil(20000) {
            rule.onAllNodesWithText("恢复备份？").fetchSemanticsNodes().isEmpty()
        }

        assertEquals("取消恢复预览不得改动领域值", stateA, domainValues())
        assertEquals("取消恢复预览不得改动附件文件", beforeFiles, evidenceFiles())
        assertEquals("取消恢复预览必须释放预览暂存", beforeRestoreDirs, cacheRestoreDirs())
    }
}
