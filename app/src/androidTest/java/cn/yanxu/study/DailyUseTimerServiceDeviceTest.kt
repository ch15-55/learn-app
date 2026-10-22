package cn.yanxu.study

import android.app.NotificationManager
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.LearningSession
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.engine.TIMER_KEEP_NOTICE
import cn.yanxu.study.ui.StudyTimerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * R2：真实前台服务和任务表。秒数增长靠轮询两次落盘，不用固定睡眠决定先后。
 * 跑在当前安装的 debug 包上，不是已发布的 2.0.19，也不是冻结后的正式包。
 */
@RunWith(AndroidJUnit4::class)
class DailyUseTimerServiceDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val today = LocalDate.now().toString()
    private val taskA = "r2-a"
    private val finished = "r2-finished"
    private val deleted = "r2-deleted"
    private val deferred = "r2-deferred"
    private val legal = "r2-legal"

    private fun task(id: String, status: String) =
        LearningTask(id, "math-008", today, id, 25, "基础", status = status)

    private fun sessions(taskId: String): List<LearningSession> = runBlocking(Dispatchers.IO) {
        app.repository.dao.sessions().filter { it.taskId == taskId }
    }

    private fun awaitSession(taskId: String, atLeast: Long, sameId: String? = null, timeoutMs: Long = 30000): LearningSession {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var last = ""
        while (SystemClock.elapsedRealtime() < deadline) {
            val rows = sessions(taskId)
            last = rows.joinToString { "${it.id}=${it.seconds}" }
            val hit = rows.firstOrNull { it.seconds >= atLeast && (sameId == null || it.id == sameId) }
            if (hit != null) return hit
            Thread.sleep(200)
        }
        throw AssertionError("$taskId 在 ${timeoutMs}ms 内没有达到 $atLeast 秒。最后：$last")
    }

    private fun awaitValue(timeoutMs: Long = 10000, read: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (read()) return
            Thread.sleep(100)
        }
        throw AssertionError("条件在 ${timeoutMs}ms 内没有成立")
    }

    private fun start(taskId: String) {
        ContextCompat.startForegroundService(app, Intent(app, StudyTimerService::class.java).putExtra("task", taskId))
    }

    private fun stop() {
        app.startService(Intent(app, StudyTimerService::class.java).setAction("stop"))
    }

    private fun assertUiMatches(taskId: String, row: LearningSession) {
        awaitValue { StudyTimerService.task.value == taskId }
        val shown = StudyTimerService.seconds.value
        assertTrue("界面 $shown 秒，会话 ${row.seconds} 秒", kotlin.math.abs(shown - row.seconds) <= 5)
        val manager = app.getSystemService(NotificationManager::class.java)
        assertTrue(manager.activeNotifications.any { it.id == 3 && it.packageName == app.packageName })
    }

    private fun growTwice(taskId: String, sessionId: String, floor: Long): LearningSession {
        val second = awaitSession(taskId, floor + 5, sessionId)
        return awaitSession(taskId, second.seconds + 5, sessionId)
    }

    @Before fun setUp() {
        DeviceGuard.requireOwnedEmulator()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        stop()
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        StudyTimerService.task.value = null
        StudyTimerService.seconds.value = 0
        StudyTimerService.switchError.value = null
        runBlocking(Dispatchers.IO) {
            app.database.clearAllTables()
            app.repository.initialize(false)
            app.repository.dao.clearTasks()
            // (日期, 知识点, 类型) 有唯一索引。同一种类会挤成一行，后面的任务根本不在表里。
            app.repository.dao.putTasks(listOf(
                task(taskA, "未开始").copy(kind = "基础"),
                task(finished, "已完成").copy(kind = "复习"),
                task(deleted, "未开始").copy(kind = "巩固"),
                task(deferred, "已延期").copy(kind = "练习"),
                task(legal, "未开始").copy(kind = "理解"),
            ))
            app.repository.dao.deleteTask(deleted)
            val ids = app.repository.dao.tasks().map { it.id }.toSet()
            assertEquals(setOf(taskA, finished, deferred, legal), ids.filter { it.startsWith("r2-") }.toSet())
            assertNull(app.repository.dao.tasks().find { it.id == deleted })
        }
    }

    @After fun tearDown() {
        stop()
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        StudyTimerService.task.value = null
    }

    @Test(timeout = 180000) fun invalidTaskKeepsSessionAcrossTwoFlushes() {
        start(taskA)
        val first = awaitSession(taskA, 5)
        listOf(finished, deleted, deferred).forEach { other ->
            start(other)
            awaitValue { StudyTimerService.switchError.value == TIMER_KEEP_NOTICE }
            val before = sessions(taskA).first { it.id == first.id }
            val after = growTwice(taskA, first.id, before.seconds)
            assertEquals(first.id, after.id)
            assertEquals(taskA, app.getSharedPreferences("study-timer", 0).getString("task", null))
            assertUiMatches(taskA, after)
        }
    }

    @Test(timeout = 120000) fun legalTaskSwitchesOnce() {
        start(taskA)
        val saved = awaitSession(taskA, 5)
        start(legal)
        val switchDeadline = SystemClock.elapsedRealtime() + 30000
        var switchState = ""
        while (SystemClock.elapsedRealtime() < switchDeadline) {
            val shown = StudyTimerService.task.value
            val notice = StudyTimerService.switchError.value
            val pref = app.getSharedPreferences("study-timer", 0).getString("task", null)
            switchState = "界面=$shown 偏好=$pref 提示=$notice"
            if (shown == legal && notice == null && pref == legal) break
            Thread.sleep(100)
        }
        if (StudyTimerService.task.value != legal || StudyTimerService.switchError.value != null) {
            val rows = runBlocking(Dispatchers.IO) {
                app.repository.dao.tasks().filter { it.id.startsWith("r2-") }.joinToString { "${it.id}:${it.status}" }
            }
            switchState += " 表=$rows"
        }
        assertTrue("合法任务没有切过去。$switchState", StudyTimerService.task.value == legal && StudyTimerService.switchError.value == null)
        val switched = awaitSession(legal, 5)
        val frozen = sessions(taskA).first { it.id == saved.id }
        val again = awaitSession(legal, switched.seconds + 5, switched.id)
        start(legal)
        val kept = awaitSession(legal, again.seconds + 5, switched.id)
        assertEquals(switched.id, kept.id)
        assertEquals(1, sessions(legal).count { it.seconds > 0 })
        assertEquals(frozen.seconds, sessions(taskA).first { it.id == saved.id }.seconds)
        assertUiMatches(legal, kept)
    }

    @Test(timeout = 120000) fun pauseThenReenterDoesNotCountTheGap() {
        start(taskA)
        awaitSession(taskA, 5)
        stop()
        awaitValue { StudyTimerService.task.value == null && app.getSharedPreferences("study-timer", 0).getString("task", null) == null }
        val frozen = sessions(taskA).maxBy { it.seconds }
        val stoppedAt = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - stoppedAt < 8000) {
            assertEquals(frozen.seconds, sessions(taskA).first { it.id == frozen.id }.seconds)
            Thread.sleep(200)
        }
        StudyTimerService.switchError.value = null
        start(taskA)
        val restartDeadline = SystemClock.elapsedRealtime() + 30000
        var restarted: LearningSession? = null
        while (SystemClock.elapsedRealtime() < restartDeadline) {
            restarted = sessions(taskA).firstOrNull { it.id != frozen.id && it.seconds >= 5 }
            if (restarted != null) break
            Thread.sleep(200)
        }
        assertNotNull("暂停后再进入应另起会话。现有：${sessions(taskA).joinToString { "${it.id}=${it.seconds}" }}", restarted)
        assertEquals(frozen.seconds, sessions(taskA).first { it.id == frozen.id }.seconds)
        val resumed = restarted!!
        assertTrue("新会话 ${resumed.seconds} 秒不应包含停掉的 8 秒", resumed.seconds < 8)
        assertUiMatches(taskA, resumed)
        assertNull(StudyTimerService.switchError.value)
    }
}
