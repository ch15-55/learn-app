package cn.yanxu.study

import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.AvailabilityTemplate
import cn.yanxu.study.data.saveProgram
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.ui.TaskRolloverWorker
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
 * 把 `StudyViewModel.openLibrary` 在 busy=true 期间做的**同一段工作**逐段计时：
 *
 *   repo.initialize() → TaskRolloverWorker.enabled/schedule/reconcile
 *   → repo.snapshot() → repo.plan(...) → repo.snapshot()
 *
 * busy 标志覆盖的就是这一段（`busy.value=true` 在这段之前，`busy.value=false` 在这段之后），
 * 所以各段耗时之和就是**启动 busy 窗口**的长度。
 *
 * 为什么不从界面轮询 busy：2026-10-24 第一次这么写的时候，测量本身把主线程拖进了
 * 持续重组（每 50 ms 一次 `onActivity` 会等主线程 idle，而启动期间快照每 200 ms 更新一次），
 * 设备上 app 进程连续空转 18 分钟、busy 一直不落回 false —— 那是**测量手段**造成的，
 * 不是产品耗时。这里只测产品做的那段工作，不去干扰界面。
 *
 * 输出格式（可被外部脚本复算）：
 *   BUSY_PROFILE round=<n> busyMs=<n> initMs=<n> rolloverMs=<n> snap1Ms=<n> planMs=<n> snap2Ms=<n> tasks=<n>
 *   BUSY_SUMMARY samples=<n> minMs=<n> medianMs=<n> maxMs=<n>
 *
 * 轮次用 `-e rounds N` 指定，默认 3。样本量小，结论只写「这一组模拟器样本的
 * 最小/中位数/最大值」，**不写 p95**。
 */
@RunWith(AndroidJUnit4::class)
class StartupBusyProfileDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val start = LocalDate.of(2026, 10, 22)

    private val rounds: Int =
        InstrumentationRegistry.getArguments().getString("rounds")?.toIntOrNull()?.coerceIn(1, 10) ?: 3

    @Test fun startupBusyIsProfiledAcrossRounds() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val busySamples = mutableListOf<Long>()
        val rows = mutableListOf<String>()

        repeat(rounds) { index ->
            val round = index + 1
            // 1) 回到「首装后已引导、计划已排好」的状态：与 App 首装流程一致。
            seedFirstLaunchState()

            // 2) 逐段计时启动路径上的同一段工作。
            val initMs = timed { app.repository.initialize() }
            val rolloverMs = timed {
                val enabled = TaskRolloverWorker.enabled(app)
                TaskRolloverWorker.schedule(app, enabled)
                TaskRolloverWorker.reconcile(app, app.repository)
            }
            val (snap1Ms, snapshot) = timedValue { app.repository.snapshot() }
            val planMs = timed {
                if (snapshot.profile.onboarded) {
                    app.repository.plan(maxOf(LocalDate.now(), LocalDate.parse(snapshot.profile.startDate)))
                }
            }
            val snap2Ms = timed { app.repository.snapshot() }
            val tasks = app.repository.snapshot().tasks.size

            val busyMs = initMs + rolloverMs + snap1Ms + planMs + snap2Ms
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

    /** 逐段计时（无返回值）。返回毫秒数。 */
    private suspend fun timed(block: suspend () -> Unit): Long {
        val started = SystemClock.elapsedRealtime()
        block()
        return SystemClock.elapsedRealtime() - started
    }

    /** 逐段计时（带返回值）。 */
    private suspend fun <T> timedValue(block: suspend () -> T): Pair<Long, T> {
        val started = SystemClock.elapsedRealtime()
        val value = block()
        return (SystemClock.elapsedRealtime() - started) to value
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
}
