package cn.yanxu.study

import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.AvailabilityTemplate
import cn.yanxu.study.data.saveProgram
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.ui.StudyViewModel
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2026-10-24：启动 busy 的**多轮实测 + 分阶段定位**（只测量，不改产品语义）。
 *
 * 上一轮只留下**一次**约 20 秒的采样，不能称作 p50/p95。本用例把这条链路做成
 * **可重复的测量**：每一轮都从「首装后已引导、计划已排好」的状态出发，
 * 启动 MainActivity，轮询界面正在观察的那个 busy 标志，量出**这一轮**的 busy 窗口；
 * 然后**直接调用启动路径上同样的几个仓库方法**逐段计时，把窗口里的时间归因到阶段：
 *
 *   启动路径（StudyViewModel.openLibrary）：
 *     repo.initialize() → TaskRolloverWorker.enabled/schedule/reconcile
 *     → repo.snapshot() → repo.plan(...) → repo.snapshot()
 *
 * 归因用的直接调用发生在 busy 窗口**之后**，量的是同一批方法的稳态耗时，
 * 不改变产品代码，也不放宽任何断言。
 *
 * 输出格式（可被外部脚本复算）：
 *   BUSY_PROFILE round=<n> busyMs=<n> initMs=<n> rolloverMs=<n> snap1Ms=<n> planMs=<n> snap2Ms=<n> tasks=<n>
 *   BUSY_SUMMARY samples=<n> minMs=<n> medianMs=<n> maxMs=<n>
 *
 * 轮次用 `-e rounds N` 指定，默认 5。样本量小，结论只写「这一组模拟器样本的
 * 最小/中位数/最大值」，**不写 p95**。
 */
@RunWith(AndroidJUnit4::class)
class StartupBusyProfileDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val start = LocalDate.of(2026, 10, 22)

    private val rounds: Int =
        InstrumentationRegistry.getArguments().getString("rounds")?.toIntOrNull()?.coerceIn(1, 10) ?: 5

    @Test fun startupBusyIsProfiledAcrossRounds() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val busySamples = mutableListOf<Long>()
        val rows = mutableListOf<String>()

        repeat(rounds) { index ->
            val round = index + 1
            // 1) 回到「首装后已引导、计划已排好」的状态：与 App 首装流程一致。
            seedFirstLaunchState()

            // 2) 启动界面，量这一轮的 busy 窗口。
            val busyMs = measureBusyWindow()

            // 3) 窗口结束后，逐段量启动路径上同样的几个方法，定位耗时落在哪一段。
            val initMs = timed { app.repository.initialize() }
            val rolloverMs = timed {
                val enabled = TaskRolloverEnabled()
                TaskRolloverSchedule(enabled)
                TaskRolloverReconcile()
            }
            val snap1Ms = timed { app.repository.snapshot() }
            val planMs = timed {
                val s = app.repository.snapshot()
                if (s.profile.onboarded) {
                    app.repository.plan(maxOf(LocalDate.now(), LocalDate.parse(s.profile.startDate)))
                }
            }
            val snap2Ms = timed { app.repository.snapshot() }
            val tasks = app.repository.snapshot().tasks.size

            busySamples += busyMs
            val row = "BUSY_PROFILE round=$round busyMs=$busyMs initMs=$initMs rolloverMs=$rolloverMs " +
                "snap1Ms=$snap1Ms planMs=$planMs snap2Ms=$snap2Ms tasks=$tasks"
            rows += row
            println(row)
        }

        val sorted = busySamples.sorted()
        val median = sorted[sorted.size / 2]
        val summary = "BUSY_SUMMARY samples=${sorted.size} minMs=${sorted.first()} medianMs=$median maxMs=${sorted.last()}"
        println(summary)
        println(rows.joinToString("\n"))
        assertTrue("至少要量到 1 轮 busy", busySamples.isNotEmpty())
        assertTrue("每一轮的 busy 窗口都必须是正数", busySamples.all { it > 0 })
    }

    /** 逐段计时。返回毫秒数。 */
    private suspend fun timed(block: suspend () -> Unit): Long {
        val started = SystemClock.elapsedRealtime()
        block()
        return SystemClock.elapsedRealtime() - started
    }

    /** 启动界面并轮询 busy：量出「busy 变 true」到「busy 落回 false」的窗口。 */
    private fun measureBusyWindow(): Long {
        val scenario = ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java))
        try {
            val started = SystemClock.elapsedRealtime()
            var sawBusy = false
            var idleSince = -1L
            while (SystemClock.elapsedRealtime() - started < 180000) {
                var flag = true
                var readable = false
                runCatching {
                    scenario.onActivity { activity ->
                        flag = ViewModelProvider(activity)[StudyViewModel::class.java].busy.value
                        readable = true
                    }
                }
                if (readable) {
                    if (flag) {
                        sawBusy = true
                        idleSince = -1L
                    } else if (sawBusy) {
                        if (idleSince < 0) idleSince = SystemClock.elapsedRealtime()
                        // 连续两次 false 才算真的闲下来，避免量到一次瞬时回落。
                        if (SystemClock.elapsedRealtime() - idleSince >= 200) {
                            return idleSince - started
                        }
                    }
                }
                Thread.sleep(50)
            }
            throw AssertionError("启动后 180s 仍然 busy")
        } finally {
            runCatching { scenario.close() }
        }
    }

    /** 首装状态：initialize → 个人课表 → 引导 → 排程。跟 App 真实首装顺序一致。 */
    private suspend fun seedFirstLaunchState() {
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = true)
        val s = app.repository.snapshot()
        app.repository.saveProfile(
            s.profile.copy(
                startDate = start.toString(), dailyMinutes = 120, onboarded = true,
                semesterStart = "2026-09-07", politicsStart = "2099-01-01"
            ),
            s.goal.copy(examDate = "2027-12-25", provisional = true)
        )
        app.repository.saveProgram(
            StudyProgram(startDate = start.toString()).copy(
                enabled = true, startDate = start.toString(),
                initialMinutes = 120, ceilingMinutes = 120
            ),
            replan = false
        )
        app.repository.dao.clearAvailability()
        app.repository.dao.putAvailability(AvailabilityTemplate.defaults())
        app.repository.planFoundation(start, LocalDateTime.of(2026, 10, 21, 8, 0))
    }

    // TaskRolloverWorker 的三个调用：enabled → schedule → reconcile，顺序照启动路径。
    private suspend fun TaskRolloverEnabled(): Boolean = cn.yanxu.study.ui.TaskRolloverWorker.enabled(app)

    private suspend fun TaskRolloverSchedule(enabled: Boolean) {
        cn.yanxu.study.ui.TaskRolloverWorker.schedule(app, enabled)
    }

    private suspend fun TaskRolloverReconcile() {
        cn.yanxu.study.ui.TaskRolloverWorker.reconcile(app, app.repository)
    }
}
