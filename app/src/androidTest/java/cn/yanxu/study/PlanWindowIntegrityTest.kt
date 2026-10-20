package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * §6：用当前包复现“下午窗口 18:00 收窄到 17:00 → 保存 → 未来任务”的真实保存路径
 * （`Repository.saveAvailability`，与设置页同一个入口），并检查：
 *  - 保存后还有没有任务落在窗口外（越界排位）；
 *  - 有没有任务被静默丢掉（数量差）；
 *  - 最忙一天的“任务分钟 vs 窗口分钟”。
 *
 * 全部在合成库上跑，不碰任何真实学习记录。
 */
@RunWith(AndroidJUnit4::class)
class PlanWindowIntegrityTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now()
    private val out = StringBuilder()

    @Before fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        context.deleteDatabase("plan-window.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "plan-window.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("plan-window.db")
    }

    private suspend fun setWindow(startMinute: Int, endMinute: Int) {
        (1..7).forEach { day ->
            repo.saveAvailability(day, listOf(StudyAvailability("w-$day", day, startMinute, endMinute)))
        }
    }

    /** 分配时段任何一段超出当天可用窗口，就算越界。 */
    private fun outside(s: StudySnapshot): List<String> {
        val slots = s.availability.groupBy { it.dayOfWeek }
        return s.tasks.filter { it.status != "已延期" && !it.finished() && it.date >= today.toString() }
            .mapNotNull { t ->
                val a = s.assignments.firstOrNull { it.taskId == t.id } ?: return@mapNotNull null
                val windows = slots[LocalDate.parse(a.date).dayOfWeek.value].orEmpty()
                val fits = windows.any { a.startMinute >= it.startMinute && a.endMinute <= it.endMinute }
                if (fits) null else "${t.date} ${t.id} ${t.kind} ${a.startMinute}–${a.endMinute}"
            }
    }

    private fun busiest(s: StudySnapshot): String {
        val byDate = s.tasks.filter { it.status != "已延期" && !it.finished() }.groupBy { it.date }
        var worst = ""
        var worstRatio = -1.0
        byDate.toSortedMap().forEach { (date, list) ->
            val d = LocalDate.parse(date)
            val capacity = s.availability.filter { it.dayOfWeek == d.dayOfWeek.value }.sumOf { it.endMinute - it.startMinute }
            val planned = list.sumOf { it.minutes }
            val ratio = if (capacity <= 0) 99.0 else planned.toDouble() / capacity
            if (ratio > worstRatio) { worstRatio = ratio; worst = "$date 排 $planned 分钟 / 窗口 $capacity 分钟（${"%.0f".format(ratio * 100)}%）" }
        }
        return worst
    }

    @Test fun narrowingTheEveningWindowKeepsFutureTasksInside() = runBlocking {
        setWindow(14 * 60, 18 * 60)
        repo.planFoundation(today)
        val before = repo.snapshot()
        val idsBefore = before.tasks.map { it.id }.toSet()
        val outsideBefore = outside(before)
        val busiestBefore = busiest(before)

        setWindow(14 * 60, 17 * 60)
        val after = repo.snapshot()
        val idsAfter = after.tasks.map { it.id }.toSet()
        val outsideAfter = outside(after)
        val lost = idsBefore - idsAfter

        val hr = after.record<cn.yanxu.study.engine.FoundationSummary>("foundation-horizon:v1")
        out.appendLine("## 窗口收窄（14:00–18:00 → 14:00–17:00）")
        out.appendLine("保存前任务：${idsBefore.size}　越界：${outsideBefore.size}　最忙：$busiestBefore")
        out.appendLine("保存后任务：${idsAfter.size}　越界：${outsideAfter.size}　最忙：${busiest(after)}")
        out.appendLine("被移出计划的任务：${lost.size}${if (lost.isEmpty()) "" else " → " + lost.take(12).joinToString()}")
        out.appendLine("全程摘要：end=${hr?.foundationEnd} complete=${hr?.complete} blockers=${hr?.blockers} unfinished=${hr?.unfinished?.size}")
        outsideAfter.take(20).forEach { out.appendLine("越界：$it") }
        out.appendLine()
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        File(dir, "plan-window-207.txt").writeText("2.0.7 窗口收窄复现（$today）\n\n$out")

        assertEquals("保存新窗口后仍有任务落在窗口外：\n$out", 0, outsideAfter.size)
        assertTrue("收窄窗口后不应把所有未来任务都丢掉", idsAfter.isNotEmpty())
    }

    @Test fun everyScheduledTaskFitsItsDayWindow() = runBlocking {
        setWindow(19 * 60, 22 * 60 + 30)
        repo.planFoundation(today)
        val s = repo.snapshot()
        val bad = outside(s)
        out.appendLine("## 统一窗口排位（19:00–22:30）")
        out.appendLine("任务：${s.tasks.size}　越界：${bad.size}　最忙：${busiest(s)}")
        bad.take(20).forEach { out.appendLine("越界：$it") }
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        File(dir, "plan-window-207b.txt").writeText("2.0.7 排位检查（$today）\n\n$out")
        assertEquals("排位不应越出当天窗口：\n$out", 0, bad.size)
    }
}
