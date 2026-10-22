package cn.yanxu.study

import android.content.Intent
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.StudyMaterials
import cn.yanxu.study.ui.SCHEDULE_PENDING_NOTICE
import cn.yanxu.study.ui.StudyViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.Collections

/**
 * R3：从「确认并完成」进入，成绩、完成和书签读表。排程失败由 ViewModel 上的空注入换成异常。
 * 生产注入保持 null。重开是同一个数据库上的 Activity 重建，不是新建 Repository，也不是 force-stop。
 */
class DailyUseCompletionDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val today = LocalDate.now()
    private val taskId = "r3-finish"
    private val nodeId = "cs-118"
    private val crashes = Collections.synchronizedList(mutableListOf<Throwable>())
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    @Before fun seed() {
        DeviceGuard.requireOwnedEmulator()
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            crashes += error
            previousHandler?.uncaughtException(thread, error)
        }
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        runBlocking(Dispatchers.IO) {
            app.stopService(Intent(app, cn.yanxu.study.ui.StudyTimerService::class.java))
            app.database.clearAllTables()
            val repo = app.repository
            repo.initialize()
            val snapshot = repo.snapshot()
            repo.saveProfile(snapshot.profile.copy(startDate = today.toString(), onboarded = true), snapshot.goal)
            repo.dao.clearAvailability()
            repo.dao.putAvailability((1..7).map { StudyAvailability("r3-$it", it, 0, 1440) })
            val node = snapshot.nodes.first { it.id == nodeId }
            val material = StudyMaterials.assignment(node, 25, 1)
            repo.dao.putTasks(listOf(LearningTask(taskId, node.id, today.toString(), material.title, 25, "理解", customSource = material.text)))
            repo.dao.putAttempts(listOf(PracticeAttempt("r3-quiz", taskId, node.id, today.toString(), 80, 0, "知识点小测")))
        }
    }

    @After fun clearHooks() {
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        crashes.clear()
    }

    private fun openTask(): ActivityScenario<MainActivity> {
        val intent = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK, taskId)
        val scenario = ActivityScenario.launch<MainActivity>(intent)
        rule.waitUntil(30000) { rule.onAllNodesWithText("完成这一小步", substring = true).fetchSemanticsNodes().isNotEmpty() }
        return scenario
    }

    private fun viewModel(scenario: ActivityScenario<MainActivity>): StudyViewModel {
        lateinit var found: StudyViewModel
        scenario.onActivity { found = ViewModelProvider(it)[StudyViewModel::class.java] }
        found.restoreBeforeRun = null
        found.schedulePlanOverride = null
        found.scheduleRetryOverride = null
        found.scheduleStateOverride = null
        found.scheduleWidgetOverride = null
        return found
    }

    private fun confirm() {
        // 快捷按钮在首卡底部。performScrollToNode 只把整卡算进列表，按钮仍在屏幕外；
        // performClick 是真实触摸，点不到就不会打开完成框。
        val shortcut = hasText("完成这一小步", substring = true)
        rule.onNode(shortcut).performScrollTo()
        rule.waitForIdle()
        rule.onNode(shortcut).performSemanticsAction(SemanticsActions.OnClick)
        try {
            rule.waitUntil(10000) { rule.onAllNodesWithText("本次最后完成的题号（未做填0）").fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            val roots = rule.onAllNodes(isRoot())
            val dump = (0 until roots.fetchSemanticsNodes().size).joinToString("\n") { roots[it].printToString(maxDepth = 8) }
            throw AssertionError("确认框没有出现题号输入。\n$dump", e)
        }
        rule.onNodeWithText("本次最后完成的题号（未做填0）").performTextReplacement("2")
        rule.onNodeWithText("下次接着读的章节 / 页码 / 段句").performTextReplacement("1.2 p22")
        rule.onNodeWithText("确认并完成").performClick()
    }

    private fun stored(): Triple<PracticeAttempt, LearningTask, BookProgress> = runBlocking(Dispatchers.IO) {
        val snapshot = app.repository.snapshot()
        val attempt = snapshot.attempts.single { it.taskId == taskId && it.mode == "基础" }
        val task = snapshot.tasks.single { it.id == taskId }
        Triple(attempt, task, snapshot.progress(nodeId))
    }

    private fun assertSavedOnce() {
        val (attempt, task, progress) = stored()
        assertEquals(80, attempt.accuracy)
        assertEquals(0, attempt.independence)
        assertEquals("等待复习", task.status)
        assertEquals("1.2 p22", progress.locator)
        assertEquals(1, progress.completedUnits)
        val audit = runBlocking(Dispatchers.IO) {
            app.repository.snapshot().record<List<CompletionAuditEntry>>("completion-audit").orEmpty()
        }
        assertEquals(1, audit.count { it.taskId == taskId && it.action == "完成" })
    }

    private fun rejectSecondComplete() {
        val task = runBlocking { app.repository.dao.tasks().first { it.id == taskId } }
        val progress = runBlocking { app.repository.snapshot().progress(nodeId) }
        val error = runCatching {
            runBlocking { app.repository.complete(task, 80, 0, "", "基础", "", progress) }
        }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("已经提交"))
        assertSavedOnce()
    }

    private fun unexpectedCrashes(): List<Throwable> =
        crashes.filterNot { it is kotlinx.coroutines.CancellationException }

    @Test(timeout = 180000) fun confirmCommitsBeforePlanFailureAndReopenReadsIt() {
        openTask().use { scenario ->
            val vm = viewModel(scenario)
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            vm.schedulePlanOverride = {
                entered.complete(Unit)
                release.await()
                throw IllegalStateException("注入排程失败")
            }
            confirm()
            val deadline = SystemClock.elapsedRealtime() + 20000
            while (!entered.isCompleted && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50)
            assertTrue("排程注入没有被调用", entered.isCompleted)
            rule.waitUntil(15000) { rule.onAllNodesWithText("学习已记录", substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertFalse(rule.onAllNodesWithText("保存中…").fetchSemanticsNodes().isNotEmpty())
            assertFalse(vm.busy.value)
            release.complete(Unit)
            rule.waitUntil(15000) { rule.onAllNodesWithText(SCHEDULE_PENDING_NOTICE).fetchSemanticsNodes().isNotEmpty() }
            assertSavedOnce()
            val retry = runBlocking { app.repository.snapshot().record<String>("schedule-retry") }
            assertEquals(today.plusDays(1).toString(), retry)
            vm.schedulePlanOverride = null
            scenario.recreate()
            rule.waitForIdle()
            assertSavedOnce()
            rejectSecondComplete()
        }
        assertTrue(unexpectedCrashes().isEmpty())
    }

    @Test(timeout = 180000) fun planAndMarkerFailureKeepTheSavedLearning() {
        openTask().use { scenario ->
            val vm = viewModel(scenario)
            vm.schedulePlanOverride = { throw IllegalStateException("注入排程失败") }
            vm.scheduleRetryOverride = { throw IllegalStateException("注入重试标记失败") }
            confirm()
            // 排程立刻失败时，成功提示会被下一条「排程尚未更新」盖掉，两条不会同时留在界面上。
            rule.waitUntil(20000) {
                rule.onAllNodesWithText("学习已记录", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    rule.onAllNodesWithText(SCHEDULE_PENDING_NOTICE).fetchSemanticsNodes().isNotEmpty()
            }
            rule.waitUntil(15000) { rule.onAllNodesWithText(SCHEDULE_PENDING_NOTICE).fetchSemanticsNodes().isNotEmpty() }
            assertSavedOnce()
            assertNull(runBlocking { app.repository.snapshot().record<String>("schedule-retry") })
            vm.schedulePlanOverride = null
            vm.scheduleRetryOverride = null
            scenario.recreate()
            rule.waitForIdle()
            assertSavedOnce()
        }
        assertTrue(unexpectedCrashes().joinToString { it.javaClass.simpleName + ":" + it.message }, unexpectedCrashes().isEmpty())
    }

    @Test(timeout = 180000) fun snapshotAndWidgetFailureAreNotReportedAsReplanFailure() {
        openTask().use { scenario ->
            val vm = viewModel(scenario)
            val snapshotFailed = CompletableDeferred<Unit>()
            vm.schedulePlanOverride = { }
            vm.scheduleStateOverride = {
                snapshotFailed.complete(Unit)
                throw IllegalStateException("注入快照失败")
            }
            confirm()
            val deadline = SystemClock.elapsedRealtime() + 20000
            while (!snapshotFailed.isCompleted && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50)
            assertTrue(snapshotFailed.isCompleted)
            rule.waitUntil(15000) { rule.onAllNodesWithText("学习已记录", substring = true).fetchSemanticsNodes().isNotEmpty() }
            val until = SystemClock.elapsedRealtime() + 1500
            while (SystemClock.elapsedRealtime() < until) {
                assertFalse(rule.onAllNodesWithText(SCHEDULE_PENDING_NOTICE).fetchSemanticsNodes().isNotEmpty())
                Thread.sleep(50)
            }
            assertSavedOnce()
            vm.scheduleStateOverride = null
            val widgetFailed = CompletableDeferred<Unit>()
            vm.scheduleWidgetOverride = {
                widgetFailed.complete(Unit)
                throw IllegalStateException("注入小组件失败")
            }
            vm.refreshScheduleAfterSave()
            val widgetDeadline = SystemClock.elapsedRealtime() + 20000
            while (!widgetFailed.isCompleted && SystemClock.elapsedRealtime() < widgetDeadline) Thread.sleep(50)
            assertTrue("小组件注入没有被调用", widgetFailed.isCompleted)
            val widgetUntil = SystemClock.elapsedRealtime() + 1500
            while (SystemClock.elapsedRealtime() < widgetUntil) {
                assertFalse(rule.onAllNodesWithText(SCHEDULE_PENDING_NOTICE).fetchSemanticsNodes().isNotEmpty())
                Thread.sleep(50)
            }
            assertSavedOnce()
            vm.schedulePlanOverride = null
            vm.scheduleWidgetOverride = null
            rejectSecondComplete()
        }
        assertTrue(unexpectedCrashes().isEmpty())
    }

    @Test(timeout = 180000) fun cancellationPropagatesWithoutARetryMarker() {
        openTask().use { scenario ->
            val vm = viewModel(scenario)
            val entered = CompletableDeferred<Unit>()
            vm.schedulePlanOverride = {
                entered.complete(Unit)
                throw kotlinx.coroutines.CancellationException("注入取消")
            }
            confirm()
            val deadline = SystemClock.elapsedRealtime() + 20000
            while (!entered.isCompleted && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50)
            assertTrue(entered.isCompleted)
            rule.waitUntil(15000) { rule.onAllNodesWithText("学习已记录", substring = true).fetchSemanticsNodes().isNotEmpty() }
            val until = SystemClock.elapsedRealtime() + 1500
            while (SystemClock.elapsedRealtime() < until) {
                assertFalse(rule.onAllNodesWithText(SCHEDULE_PENDING_NOTICE).fetchSemanticsNodes().isNotEmpty())
                Thread.sleep(50)
            }
            assertSavedOnce()
            assertNull(runBlocking { app.repository.snapshot().record<String>("schedule-retry") })
            scenario.recreate()
            rule.waitForIdle()
            assertSavedOnce()
        }
        assertTrue(unexpectedCrashes().isEmpty())
    }
}
