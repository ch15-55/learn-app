package cn.yanxu.study

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import cn.yanxu.study.ui.ScheduleAwareReminderWorker
import cn.yanxu.study.ui.settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDateTime

/**
 * 2026-11-02（第四轮）A17 课表提醒队列的设备层回归。
 *
 * 覆盖"并发重建"这一条：启动 / 改小时 / 开关 / AI 设置 / 恢复备份都会重建队列，
 * 而 `enqueueUniqueWork` 是异步的，**重建与 worker 的交接会交错**。
 * 改前在这个交错里，旧 worker 会给一份"已经被重建取消掉"的任务写下"已排"登记，
 * 下一轮据此早退 —— **当天的课表提醒静默丢失，队列里 0 个待执行任务**
 * （API36 实测原始证据见 `build/audit-fix-20261102/round4/`）。
 *
 * 本用例把并发重建钉成可复算的断言，并把状态轨迹落盘留证。
 */
@RunWith(AndroidJUnit4::class)
class AuditFix20261102Round4ReminderQueueDeviceTest {
    private val tag = "YanXuA17"

    private val slots = listOf("schedule-aware-reminder", "schedule-aware-reminder-next")

    private fun traceFile(app: YanXuApp): File {
        val dir = app.getExternalFilesDir(null) ?: app.filesDir
        dir.mkdirs()
        return File(dir, "a17-reminder-trace.txt")
    }

    private fun write(file: File, text: String) {
        runCatching { file.appendText(text + "\n", Charsets.UTF_8) }
        Log.i(tag, text)
    }

    @Test
    fun reminderQueueSurvivesConcurrentRebuild() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        val repo = app.repository
        repo.initialize(includePersonalSchedule = false)
        repo.dao.put(repo.snapshot().profile.copy(onboarded = true))

        val wm = WorkManager.getInstance(app)
        val file = traceFile(app)
        file.writeText("", Charsets.UTF_8)

        val hour = LocalDateTime.now().hour
        app.settings.edit {
            it[booleanPreferencesKey(ScheduleAwareReminderWorker.KEY)] = true
            it[intPreferencesKey("reminderHour")] = hour
        }

        fun infos(): List<WorkInfo> = slots.flatMap { name ->
            runCatching { wm.getWorkInfosForUniqueWork(name).get() }.getOrDefault(emptyList())
        }
        fun pending(): Int = infos().count { it.state == WorkInfo.State.ENQUEUED }
        fun states(): String = infos().joinToString { "${it.state}#${it.id.toString().take(8)}" }
        fun prefs(): android.content.SharedPreferences =
            app.getSharedPreferences("schedule-reminder", android.content.Context.MODE_PRIVATE)
        fun queueToken(): Int = prefs().getInt("queueToken", -1)
        fun nextToken(): Int? =
            if (prefs().contains("nextToken")) prefs().getInt("nextToken", -1) else null

        val started = System.currentTimeMillis()
        fun ts() = System.currentTimeMillis() - started

        // 连续重建：模拟启动、改小时、开关连续触发。
        // 每一轮都必须换排队轮次、清掉登记、并且只留下**一份**待执行的提醒。
        repeat(5) { i ->
            ScheduleAwareReminderWorker.schedule(app, true, hour)
            write(file, "rebuild#$i t=${ts()}ms states=${states()} queueToken=${queueToken()} nextToken=${nextToken()}")
        }
        // 给 worker 跑完交接的时间。
        val deadline = System.currentTimeMillis() + 20000
        while (System.currentTimeMillis() < deadline && pending() != 1) Thread.sleep(200)
        Thread.sleep(1500)
        write(file, "after-rebuilds t=${ts()}ms states=${states()} queueToken=${queueToken()} nextToken=${nextToken()}")

        assertEquals("连续重建后队列里只能有一份待执行的提醒", 1, pending())
        assertTrue(
            "跑过的课表提醒 worker 必须正常结束，不能被自己的交接取消掉：${states()}",
            infos().any { it.state == WorkInfo.State.SUCCEEDED }
        )
        assertEquals(
            "去重登记必须属于当前这一轮排队",
            queueToken(), nextToken()
        )

        // 关掉之后不能留下任何待执行提醒，也不能留下"已排"的假登记。
        ScheduleAwareReminderWorker.schedule(app, false, hour)
        val off = System.currentTimeMillis() + 20000
        while (System.currentTimeMillis() < off && pending() != 0) Thread.sleep(200)
        write(file, "after-off t=${ts()}ms states=${states()} queueToken=${queueToken()} nextToken=${nextToken()}")
        assertEquals("关闭后队列里不能有残留", 0, pending())
        assertTrue("关闭后不能留下'已排'的假登记", nextToken() == null)

        assertTrue("诊断文件必须写出来", file.exists() && file.length() > 0)
    }
}
