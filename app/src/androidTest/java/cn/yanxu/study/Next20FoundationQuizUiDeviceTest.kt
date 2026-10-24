package cn.yanxu.study

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.AvailabilityTemplate
import cn.yanxu.study.data.TaskQuizBinding
import cn.yanxu.study.data.questions
import cn.yanxu.study.data.record
import cn.yanxu.study.engine.HorizonQuizCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 2026-10-23 续补轮：**界面上**把一个新补的基础缺卷单元走一遍完整学习路径。
 *
 * 仓库层的 20 个单元闭环在 [Next20FoundationQuizClosureDeviceTest]；
 * 这个用例补的是"屏幕上看得到、点得动"：打开任务 → 打开小测 → 看到资产里那五题的题面 →
 * 逐题作答 → 提交 → 看结果与解析 → 关掉重开仍然读得到成绩。
 *
 * 用的题不是临时造的：走的是和 App 一样的正常入口（默认全程计划 → 目录绑卷），
 * 题面逐条与 `horizon_task_quizzes.json` 里的那一份比对。
 */
@RunWith(AndroidJUnit4::class)
class Next20FoundationQuizUiDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val start = LocalDate.of(2026, 10, 22)
    private val unit = "math-006#0#1"

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val s = app.repository.snapshot()
        app.repository.saveProfile(
            s.profile.copy(
                startDate = start.toString(), dailyMinutes = 120, onboarded = true,
                semesterStart = "2026-09-07", politicsStart = "2099-01-01"
            ),
            s.goal.copy(examDate = "2027-12-25", provisional = true)
        )
        app.repository.dao.clearAvailability()
        app.repository.dao.putAvailability(AvailabilityTemplate.defaults())
        app.repository.planFoundation(start, LocalDateTime.of(2026, 10, 21, 8, 0))
        val planned = app.repository.snapshot()
        val task = planned.tasks.firstOrNull { it.id == "h6:$unit" }
            ?: error("这一轮没把 $unit 排进计划")
        val binding = planned.record<TaskQuizBinding>("task-quiz:${task.id}")
            ?: error("$unit 没有绑上五题卷")
        assertEquals(5, binding.questions.size)
    }

    @After fun cleanup() {
        runBlocking(Dispatchers.IO) { app.repository.dao.clearTasks() }
    }

    private fun catalogPaper() = HorizonQuizCatalog.parse(
        app.assets.open("horizon_task_quizzes.json").bufferedReader().use { it.readText() }
    ).papers.first { it.unitId == unit }

    private fun openTask(): ActivityScenario<MainActivity> {
        val intent = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK, "h6:$unit")
        val scenario = ActivityScenario.launch<MainActivity>(intent)
        rule.waitUntil(30000) { rule.onAllNodesWithText("知识点小测 · 5 题").fetchSemanticsNodes().isNotEmpty() }
        return scenario
    }

    @Test fun theRealPaperCanBeAnsweredOnScreenAndTheScoreSurvivesAReopen() {
        val paper = catalogPaper()
        openTask().use { scenario ->
            // 任务页上的小测入口是真实入口：点开后出现的就是资产里那五题。
            rule.onNodeWithText("开始 5 题小测").performScrollTo().performClick()
            rule.waitUntil(15000) {
                rule.onAllNodesWithText(paper.questions[0].prompt, substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            paper.questions.forEachIndexed { index, question ->
                rule.waitUntil(15000) {
                    rule.onAllNodesWithText(question.prompt, substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                // 提交前不能提前看到答案。
                rule.onAllNodesWithText("正确答案：", substring = true).fetchSemanticsNodes().let {
                    assertTrue("第 ${index + 1} 题作答前不能出现答案", it.isEmpty())
                }
                question.answers.forEach { answer -> tapListed("${'A' + answer}. ${question.options[answer]}") }
                if (index < 4) {
                    rule.onNodeWithText("下一题").performScrollTo().performClick()
                }
            }
            tapListed("独立完成，未参考答案")
            rule.onNodeWithText("提交测验").assertIsEnabled().performClick()
            rule.waitUntil(30000) {
                rule.onAllNodesWithText("测验已保存", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            // 结果页：公布答案与解析。
            rule.waitUntil(30000) {
                rule.onAllNodesWithText("用于本次自评").fetchSemanticsNodes().isNotEmpty()
            }
            val last = paper.questions.last()
            rule.onNodeWithText("正确答案：" + last.answers.joinToString("、") { ('A' + it).toString() }).assertExists()
            rule.onNodeWithContentDescription("关闭测验").performClick()
            rule.waitForIdle()
            // 任务页显示这次成绩。
            rule.waitUntil(15000) {
                rule.onAllNodesWithText("最近一次：5 / 5 · 100%").fetchSemanticsNodes().isNotEmpty()
            }
            val snapshot = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
            assertEquals(1, snapshot.attempts.count { it.taskId == "h6:$unit" })
            assertEquals(100, snapshot.attempts.first { it.taskId == "h6:$unit" }.accuracy)
            // 屏幕上的题和资产里那一份是同一份。
            val questions = runBlocking(Dispatchers.IO) { app.repository.questions(snapshot, snapshot.tasks.first { it.id == "h6:$unit" }) }
            assertEquals(paper.questions.map { it.id }, questions.map { it.id })
        }

        // 收尾重开：换个进程重新进同一任务，成绩仍然读得到。
        openTask().use {
            rule.waitUntil(30000) {
                rule.onAllNodesWithText("最近一次：5 / 5 · 100%").fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    /** 选项在测验对话框的懒列表里。先滚出来再点这一行。 */
    private fun tapListed(label: String) {
        val matcher = hasText(label, substring = true)
        rule.waitUntil(15000) {
            val lists = rule.onAllNodes(hasScrollToIndexAction())
            val revealed = lists.fetchSemanticsNodes().indices.reversed().any { index ->
                runCatching { lists[index].performScrollToNode(matcher) }.isSuccess
            }
            revealed || rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
        val clickable = rule.onAllNodes(matcher and hasClickAction())
        if (clickable.fetchSemanticsNodes().isNotEmpty()) clickable.onFirst().performClick()
        else rule.onNode(matcher).performClick()
    }
}
