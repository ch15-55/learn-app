package cn.yanxu.study

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.ui.RestoreCoordinator
import cn.yanxu.study.ui.StudyTimerService
import cn.yanxu.study.ui.StudyViewModel
import kotlinx.coroutines.CompletableDeferred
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
 * 恢复中的系统返回、另一次预览和旋转。暂存目录和恢复次数来自真实安全副本，不是协调器对象计数。
 * 夹具写成已完成课表迁移的已入学库，避免打开页面时导入内置课表并整库重排。
 */
@RunWith(AndroidJUnit4::class)
class DailyUseRestoreRotationDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val context: Context = app
    private val day = LocalDate.now()
    private val taskA = "rot-a"
    private val taskB = "rot-b"
    private var restoreStarts = 0
    private var release: CompletableDeferred<Unit>? = null
    private lateinit var zipA: File
    private lateinit var safetyId: String

    private fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun viewModel(): StudyViewModel {
        lateinit var found: StudyViewModel
        scenario!!.onActivity { found = ViewModelProvider(it)[StudyViewModel::class.java] }
        return found
    }

    private fun waitText(text: String, substring: Boolean = false) {
        try {
            rule.waitUntil(45000) {
                if (substring) rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
                else rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            val roots = rule.onAllNodes(isRoot())
            val dump = (0 until roots.fetchSemanticsNodes().size).joinToString("\n") { roots[it].printToString(maxDepth = 6) }
            throw AssertionError("界面上找不到「$text」。\n$dump", e)
        }
    }

    private fun tap(text: String, substring: Boolean = false) {
        waitText(text, substring)
        val matcher = if (substring) hasText(text, substring = true) else hasText(text)
        val clickable = rule.onAllNodes(matcher and hasClickAction())
        if (clickable.fetchSemanticsNodes().isNotEmpty()) clickable.onFirst().performClick()
        else rule.onAllNodes(matcher).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun scrollTo(text: String, substring: Boolean = false) {
        val matcher = if (substring) hasText(text, substring = true) else hasText(text)
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        for (i in lists.fetchSemanticsNodes().indices.reversed()) {
            if (runCatching { lists[i].performScrollToNode(matcher) }.isSuccess) {
                rule.waitForIdle()
                return
            }
        }
        throw AssertionError("界面里滚不到「$text」")
    }

    private fun stages(): List<String> =
        app.cacheDir.listFiles()?.filter { it.isDirectory && it.name.startsWith("restore-") }?.map { it.name }?.sorted().orEmpty()

    @Before fun setUp() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        shell("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS")
        app.stopService(Intent(app, StudyTimerService::class.java))
        delay(200)
        StudyTimerService.task.value = null
        StudyTimerService.seconds.value = 0
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        app.filesDir.listFiles()?.filter { it.name.startsWith("before-restore-") && it.extension == "zip" }?.forEach { it.delete() }
        val repo = app.repository
        app.database.clearAllTables()
        repo.initialize(false)
        val snapshot = repo.snapshot()
        repo.saveProfile(snapshot.profile.copy(onboarded = true, startDate = day.toString()), snapshot.goal)
        repo.dao.clearTasks()
        repo.dao.putTasks(listOf(LearningTask(taskA, "math-008", day.toString(), "旋转状态A", 25, "基础", status = "已完成")))
        val jpeg = writeSyntheticJpeg(File(app.cacheDir, "rot-a.jpg"), seed = 6)
        val pdf = writeSyntheticPdf(File(app.cacheDir, "rot-a.pdf"), "旋转 PDF")
        repo.attach(taskA, Uri.fromFile(jpeg), "旋转题图", false)
        repo.importPdf(Uri.fromFile(pdf), "旋转 PDF")
        val manager = BackupManager(repo)
        zipA = File(app.cacheDir, "rot-a.zip")
        manager.export(Uri.fromFile(zipA), recordExport = false)
        repo.dao.putTasks(listOf(LearningTask(taskB, "math-008", day.toString(), "旋转状态B", 20, "复习")))
        assertTrue(repo.dao.tasks().any { it.id == taskA })
        assertTrue(repo.dao.tasks().any { it.id == taskB && it.title == "旋转状态B" })
        manager.restore(manager.preview(Uri.fromFile(zipA)))
        val safety = app.filesDir.listFiles()?.filter { it.name.startsWith("before-restore-") && it.extension == "zip" }.orEmpty()
        assertEquals(1, safety.size)
        safetyId = safety.single().name.removePrefix("before-restore-").removeSuffix(".zip")
        assertFalse(repo.dao.tasks().any { it.id == taskB })
        repo.putRecord(FoundationHorizon.RECORD, mapOf("device" to "rotation"))
        // 已入学且没有 personal-timetable:v1 时，打开页面会导入内置课表并 plan(recalculate=true)。
        // 已经迁移过的用户本来就有这一行。补上后启动只做日常刷新，不再整库重排。
        repo.putRecord(PERSONAL_TIMETABLE_VERSION, "测试库已完成课表迁移，打开页面不再整库重排")
        repo.putRecord(StudyProgram.ID, StudyProgram(startDate = day.toString()))
    }

    @After fun tearDown() {
        release?.complete(Unit)
        runCatching { scenario?.onActivity { ViewModelProvider(it)[StudyViewModel::class.java].restoreBeforeRun = null } }
        runCatching { scenario?.close() }
        runCatching { File(app.cacheDir, "rot-a.jpg").delete() }
        runCatching { File(app.cacheDir, "rot-a.pdf").delete() }
        runCatching { zipA.delete() }
    }

    @Test(timeout = 180000) fun backPreviewAndRotationRestoreOnce() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitText("今日")
        tap("我的")
        // 恢复前安全副本列表现在在独立页面 me/safety（旧单页入口已在页面迁移时拆掉）。
        scrollTo("安全副本")
        tap("安全副本")
        scrollTo(safetyId, substring = true)
        tap(safetyId, substring = true)
        waitText("恢复备份？")
        val vm = viewModel()
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        release = gate
        vm.restoreBeforeRun = {
            restoreStarts += 1
            entered.complete(Unit)
            gate.await()
        }
        rule.onAllNodesWithText("确认").onLast().performClick()
        val deadline = android.os.SystemClock.elapsedRealtime() + 60000
        while (!entered.isCompleted && android.os.SystemClock.elapsedRealtime() < deadline) Thread.sleep(50)
        assertTrue("恢复没有进入可卡住的真实调用", entered.isCompleted)
        assertEquals(1, restoreStarts)
        val claimed = vm.restorePreview.value?.staging
        assertNotNull(claimed)
        assertTrue(claimed!!.isDirectory)
        // 系统返回打到对话框窗口。直接调 Activity 的返回分发会绕过对话框，退回「今日」。
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        rule.waitForIdle()
        waitText("不能取消", substring = true)
        assertTrue(claimed.isDirectory)
        assertEquals(RestoreCoordinator.Phase.RESTORING, vm.restorePhase.value)
        val sawSecondStage = java.util.concurrent.atomic.AtomicBoolean(false)
        val watchDeadline = android.os.SystemClock.elapsedRealtime() + 20000
        val watcher = Thread {
            while (android.os.SystemClock.elapsedRealtime() < watchDeadline && !sawSecondStage.get()) {
                if (stages().any { it != claimed.name }) sawSecondStage.set(true)
            }
        }
        watcher.start()
        vm.previewBackup(Uri.fromFile(zipA))
        watcher.join(20000)
        val settleDeadline = android.os.SystemClock.elapsedRealtime() + 20000
        while (android.os.SystemClock.elapsedRealtime() < settleDeadline) {
            if (sawSecondStage.get() && stages() == listOf(claimed.name) && claimed.isDirectory) break
            Thread.sleep(20)
        }
        assertTrue("另一次预览没有出现过自己的暂存", sawSecondStage.get())
        assertEquals(listOf(claimed.name), stages())
        assertTrue(claimed.isDirectory)
        scenario!!.recreate()
        rule.waitForIdle()
        waitText("恢复备份？")
        val again = viewModel()
        assertEquals(1, restoreStarts)
        rule.onAllNodesWithText("确认").onLast().performClick()
        waitText("不能再次确认", substring = true)
        assertEquals(1, restoreStarts)
        assertTrue(claimed.isDirectory)
        gate.complete(Unit)
        waitText("备份已恢复")
        assertEquals(1, restoreStarts)
        val restored = runBlocking { app.repository.dao.tasks() }
        assertTrue(restored.any { it.id == taskB && it.title == "旋转状态B" })
        val image = runBlocking { app.repository.snapshot().images.first { it.taskId == taskA } }
        val bitmap = BitmapFactory.decodeFile(File(app.repository.evidenceDir, image.fileName).absolutePath)
        assertNotNull(bitmap)
        bitmap.recycle()
        assertEquals(RestoreCoordinator.Phase.IDLE, again.restorePhase.value)
        again.restoreBeforeRun = null
    }
}
