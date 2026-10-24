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
 * Startup library preparation and background planning are distinct in 2.0.26.
 * This non-UI probe follows the current production path. Historical BUSY_PROFILE rows
 * from 2.0.25 remain archived and are not reinterpreted as library-ready samples.
 * STARTUP_PROFILE reports libraryWorkMs, backgroundMs and final snapshot separately.
 * Platform first-frame and content/interactive frame observations use adb + YanXuStartup.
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
            val initMs = timed {
                app.repository.initialize()
                TaskRolloverWorker.schedule(app,TaskRolloverWorker.enabled(app))
            }
            val (snap1Ms,snapshot)=timedValue {app.repository.snapshot()}
            val backgroundMs=timed {
                if(snapshot.profile.onboarded)TaskRolloverWorker.reconcile(app,app.repository,includePlan=true)
            }
            val snap2Ms=timed {app.repository.snapshot()}
            val tasks=app.repository.snapshot().tasks.size
            val busyMs=initMs+snap1Ms
            busySamples+=busyMs
            val row="STARTUP_PROFILE round=$round libraryWorkMs=$busyMs initMs=$initMs snapshotMs=$snap1Ms backgroundMs=$backgroundMs finalSnapshotMs=$snap2Ms tasks=$tasks"
            rows += row
            println(row)
        }

        val sorted = busySamples.sorted()
        val median = sorted[sorted.size / 2]
        val summary = "READY_SUMMARY samples=${sorted.size} minMs=${sorted.first()} medianMs=$median maxMs=${sorted.last()}"
        println(summary)
        println(rows.joinToString("\n"))
        assertTrue("至少量到1轮学习库准备", busySamples.isNotEmpty())
        assertTrue("每轮学习库准备工作必须大于0", busySamples.all { it > 0 })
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
