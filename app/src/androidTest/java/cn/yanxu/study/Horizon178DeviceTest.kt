package cn.yanxu.study

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.FoundationSummary
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

/** 首页点开含 # 的任务，做完一小步但不结束小节，再从计划页重排。 */
class Horizon178DeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val today = LocalDate.now()
    private val taskId = "h6:math-008#0"

    private fun capture(name:String) {
        rule.waitForIdle()
        val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(app.getExternalFilesDir(null),"ui1716-$name.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        bitmap.recycle()
    }

    @Before fun seed() {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        runBlocking(Dispatchers.IO) {
            DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
            app.database.clearAllTables()
            val repo = app.repository
            repo.initialize()
            val s = repo.snapshot()
            repo.saveProfile(s.profile.copy(startDate = today.toString(), onboarded = true, dailyMinutes = 40), s.goal)
            repo.dao.clearAvailability()
            repo.dao.putAvailability((1..7).map { StudyAvailability("win-$it", it, 8 * 60, 22 * 60) })
            val source = """
                书籍：张宇·高等数学分册
                小步序号：1
                章节：高等数学 · 函数、极限与连续 → 数列极限
                今天只读：只读数列极限的讲解。
                今天只做：从第一道未做题开始只做4道。
                收尾：完成对应5题小测。
                轮次：基础
                单元：math-008#0
                学习线：math
                小节：数列极限
                范围：数列极限 · 第1/2步
                依赖：无
                页码：页码待核实
                目标：邻近性、收敛与单调有界准则
                绑定：task-quiz:$taskId
            """.trimIndent()
            repo.dao.putTasks(listOf(LearningTask(taskId, "math-008", today.toString(), "数列极限·路由验收", 25, "基础", customSource = source)))
            repo.dao.putAssignments(listOf(TaskAssignment(taskId, taskId, today.toString(), 8 * 60, 8 * 60 + 25)))
            repo.dao.putAttempts(listOf(PracticeAttempt("seed-quiz", taskId, "math-008", today.toString(), 80, 0, "知识点小测")))
            repo.putRecord("task-identity:$taskId", TaskIdentity(FoundationHorizon.ORIGIN, "math-008#0", 0))
        }
    }

    @Test fun hashTaskOpensPartialStepContinuesAndReplanStaysInsideMarch() {
        ActivityScenario.launch(MainActivity::class.java).use {
            // 首页焦点卡用章节短标题。完整任务名在点进任务后才显示，不能拿未展开的全名当超时。
            rule.waitUntil(30000) { rule.onAllNodesWithText("数列极限").fetchSemanticsNodes().isNotEmpty() }
            capture("home-short-title")
            rule.onAllNodesWithText("数列极限").onFirst().performClick()
            rule.waitUntil(10000) { rule.onAllNodesWithText("学习任务").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(0, rule.onAllNodesWithText("任务已重排，请返回查看新的安排。").fetchSemanticsNodes().size)
            assertTrue(rule.onAllNodesWithText("数列极限·路由验收").fetchSemanticsNodes().isNotEmpty())
            rule.onNodeWithContentDescription("返回").performClick()

            // 同步修正（2.0.5）：F09 统一入口后，上一步进入任务页已自动开始计时，
            // 首页按钮是“暂停计时”而不是“开始专注”。重新点任务卡回任务页继续完成流程。
            rule.waitUntil(10000) { rule.onAllNodesWithText("暂停计时").fetchSemanticsNodes().isNotEmpty() || rule.onAllNodesWithText("开始专注").fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithText("数列极限").onFirst().performClick()
            rule.waitUntil(10000) { rule.onAllNodesWithText("学习任务").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(0, rule.onAllNodesWithText("任务已重排，请返回查看新的安排。").fetchSemanticsNodes().size)
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("全部独立完成"))
            rule.onNodeWithText("全部独立完成").performScrollTo().performClick()
            rule.onNodeWithText("提交本次学习").performScrollTo().performClick()
            rule.onNodeWithText("本次最后完成的题号（未做填0）").performTextReplacement("2")
            rule.onNodeWithText("下次接着读的章节 / 页码 / 段句").performTextReplacement("数列极限例题")
            rule.onNodeWithText("确认并完成").performClick()
            val savedDeadline = System.currentTimeMillis() + 15000
            var progress = runBlocking { app.repository.snapshot().progress("math-008") }
            while (progress.nextExercise != "3" && System.currentTimeMillis() < savedDeadline) {
                Thread.sleep(200)
                progress = runBlocking { app.repository.snapshot().progress("math-008") }
            }
            assertEquals("3", progress.nextExercise)
            assertFalse(progress.sectionFinished)
            assertEquals(0, progress.sectionIndex)
            capture("after-partial-step")

            rule.onNodeWithContentDescription("返回").performClick()
            rule.onNodeWithText("计划").performClick()
            rule.waitUntil(10000) { rule.onAllNodesWithText("周安排").fetchSemanticsNodes().isNotEmpty() }
            // 更新按钮在「全程」页。周安排里的入口是「更远的安排在全程计划」。
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("更远的安排在全程计划"))
            rule.onNodeWithText("更远的安排在全程计划").performClick()
            rule.onNodeWithText("更新全程基础计划").performScrollTo().performClick()
            rule.waitUntil(120000) {
                rule.onAllNodesWithText("全程基础计划已更新").fetchSemanticsNodes().isNotEmpty() ||
                    rule.onAllNodesWithText("全程计划与已保留任务的时段冲突，原计划已保留").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(0, rule.onAllNodesWithText("全程计划与已保留任务的时段冲突，原计划已保留").fetchSemanticsNodes().size)

            val after = runBlocking { app.repository.snapshot() }
            val kept = after.tasks.first { it.id == taskId }
            assertTrue(kept.finished())
            assertTrue(after.tasks.none { it.id == taskId && !it.finished() })
            val continued = after.tasks.filter { it.id.startsWith("h6:math-008#0#") && !it.finished() }
            assertTrue(continued.map { it.id }.joinToString(), continued.isNotEmpty())
            assertTrue(continued.first().customSource.contains("第3题"))
            assertTrue(after.tasks.filter { after.identity(it).origin == FoundationHorizon.ORIGIN && !it.finished() }.all { it.date <= FoundationHorizon.ROUND_ONE_END })
            val summary = after.record<FoundationSummary>(FoundationHorizon.RECORD)
            assertNotNull(summary)
            assertTrue(summary!!.examNote.contains(FoundationHorizon.ROUND_ONE_END))
            assertFalse(summary.complete)
            val cursor = after.progress("math-008")
            assertEquals(0, cursor.sectionIndex)
            assertFalse(cursor.sectionFinished)
            assertEquals("h6:math-008#0#1", continued.minBy { it.date }.id)
        }
    }
}
