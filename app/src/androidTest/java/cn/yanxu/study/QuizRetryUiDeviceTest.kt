package cn.yanxu.study

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizRetrySession
import cn.yanxu.study.engine.WrongFilter
import cn.yanxu.study.engine.wrongPool
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/**
 * E 的用户入口：从今天的任务提交五题，错题进现有错题本，重做前不看答案。
 * phase=seed 留下一半重做队列；进程被 force-stop 之后 phase=read 读回。
 * 不传 phase 时走完整的一次提交和重做。
 */
class QuizRetryUiDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()

    /**
     * 首页任务多时，"做5道题"/"查看测验结果"可能落在首屏之下；
     * 而且它们只有在 App 真的排好计划、配好五题之后才会渲染。
     * 这里不是放宽断言：入口必须真实存在、能点开；只是不能假设它在首屏、也不能在计划生成前就去找。
     */
    private fun waitAndScrollTo(text: String, timeoutMs: Long = 30000) {
        rule.waitUntil(timeoutMs) {
            val lists = rule.onAllNodes(hasScrollToIndexAction())
            lists.fetchSemanticsNodes().indices.reversed().any { i ->
                runCatching { lists[i].performScrollToNode(hasText(text)) }.isSuccess
            }
        }
    }

    @Test fun taskQuizWrongEntersBankAndRedoHidesTheAnswer() {
        assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        val phase = InstrumentationRegistry.getArguments().getString("phase")?.trim().orEmpty().ifBlank { "full" }
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        if (phase != "read") {
            DeviceGuard.requireOwnedEmulator()
            runBlocking(Dispatchers.IO) {
                app.database.clearAllTables()
                app.repository.initialize(includePersonalSchedule = false)
                val s = app.repository.snapshot()
                app.repository.saveProfile(s.profile.copy(startDate = LocalDate.now().toString(), onboarded = true), s.goal)
                app.repository.dao.putAvailability((1..7).map { StudyAvailability("quiz-$it", it, 0, 1440) })
            }
        } else {
            DeviceGuard.requireOwnedEmulator()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(30000) { rule.onAllNodesWithText("把今天，学扎实。").fetchSemanticsNodes().isNotEmpty() }
            if (phase == "read") {
                waitAndScrollTo("查看测验结果")
                rule.onAllNodesWithText("查看测验结果").onFirst().performClick()
                rule.waitUntil(15000) { rule.onAllNodesWithText("知识点小测", substring = true).fetchSemanticsNodes().isNotEmpty() }
                val loaded = runBlocking(Dispatchers.IO) {
                    val snap = app.repository.snapshot()
                    val attempt = snap.attempts.first { it.mode == "知识点小测" || it.mode == "应用小测" }
                    val session = snap.record<QuizRetrySession>("quiz-retry:${attempt.taskId}")
                    Triple(session, app.repository.quizResult(attempt), attempt)
                }
                val session = loaded.first
                val result = loaded.second
                val attempt = loaded.third
                assertTrue(session != null && result != null)
                assertEquals(60, attempt.accuracy)
                assertEquals(1, session!!.outcomes.size)
                assertEquals(1, session.pending.size)
                val submittedQ = result!!.questions.first { it.id == session.outcomes.single().questionId }
                val pendingQ = result.questions.first { it.id == session.pending.single() }
                assertTrue(result.questions.indexOf(submittedQ) < result.questions.indexOf(pendingQ))
                fun showPrompt(prompt: String) {
                    val needle = prompt.take(24)
                    repeat(5) {
                        if (rule.onAllNodesWithText(needle, substring = true).fetchSemanticsNodes().isNotEmpty()) return
                        rule.onNodeWithText("下一题").performClick()
                        rule.waitForIdle()
                    }
                    assertTrue(rule.onAllNodesWithText(needle, substring = true).fetchSemanticsNodes().isNotEmpty())
                }
                showPrompt(submittedQ.prompt)
                rule.onNodeWithText("正确答案：", substring = true).assertExists()
                showPrompt(pendingQ.prompt)
                rule.onNodeWithText("正确答案：", substring = true).assertDoesNotExist()
                rule.onNodeWithText("先把这道题重做一遍，再看答案和解析。").assertExists()
                rule.onNodeWithText("重做这次错题（1 题）", substring = true).assertExists()
                return@use
            }
            // 先等首页真的出现「做5道题」入口：它只有在这条任务配好五题之后才渲染，
            // 等到了才说明计划与配卷都完成，这时去挑任务才是稳的。
            waitAndScrollTo("做5道题")
            val task = runBlocking(Dispatchers.IO) {
                val today = LocalDate.now().toString()
                // App 每 30 秒会自动重排一次计划；重排的那一瞬间快照里的绑定会换掉，
                // 这里容忍一次重排：取不到就等一会儿再取，而不是把重排当成失败。
                var picked: LearningTask? = null
                repeat(8) {
                    val snap = app.repository.snapshot()
                    picked = snap.tasks.filter { it.date == today && it.status != "已延期" }
                        .sortedBy { item -> snap.assignments.find { it.taskId == item.id }?.startMinute ?: 1440 }
                        .firstOrNull { app.repository.questions(snap, it).size == 5 }
                    if (picked != null) return@repeat
                    Thread.sleep(2000)
                }
                requireNotNull(picked) { "今天的任务里取不到配好五题的那一条（首页入口已出现）" }
            }
            rule.onAllNodesWithText("做5道题").onFirst().performClick()
            rule.waitUntil(15000) { rule.onAllNodesWithText("知识点小测", substring = true).fetchSemanticsNodes().isNotEmpty() }
            val questions = runBlocking(Dispatchers.IO) { app.repository.questions(app.repository.snapshot(), task) }
            val nodeTitle = runBlocking(Dispatchers.IO) {
                app.repository.snapshot().nodes.first { it.id == task.nodeId }.title
            }
            val wrongAt = if (phase == "seed") setOf(questions.lastIndex - 1, questions.lastIndex) else setOf(questions.lastIndex)
            questions.forEachIndexed { index, q ->
                rule.onNodeWithText("正确答案：" + q.answers.joinToString("、") { ('A' + it).toString() }).assertDoesNotExist()
                val picks = if (index in wrongAt) listOf(q.options.indices.first { it !in q.answers }) else q.answers
                picks.forEach { pick ->
                    rule.onNodeWithText("${'A' + pick}. ${q.options[pick]}", substring = true).performScrollTo().performClick()
                }
                if (index < 4) rule.onNodeWithText("下一题").performClick()
            }
            rule.onNodeWithText("独立完成，未参考答案").performScrollTo().performClick()
            rule.onNodeWithText("提交测验").assertIsEnabled().performClick()
            rule.waitUntil(30000) { rule.onAllNodesWithText("先把这道题重做一遍", substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("正确答案：" + questions.last().answers.joinToString("、") { ('A' + it).toString() }).assertDoesNotExist()
            val first = runBlocking(Dispatchers.IO) {
                app.repository.snapshot().attempts.single { it.taskId == task.id && it.mode in setOf("知识点小测", "应用小测") }
            }
            assertEquals(if (phase == "seed") 60 else 80, first.accuracy)
            if (phase == "seed") {
                rule.onNodeWithText("重做这次错题", substring = true).performClick()
                val earlier = questions[questions.lastIndex - 1]
                rule.onNodeWithText("正确答案：", substring = true).assertDoesNotExist()
                earlier.answers.forEach { option ->
                    rule.onNodeWithText("${'A' + option}. ${earlier.options[option]}", substring = true).performScrollTo().performClick()
                }
                rule.onNodeWithText("提交重做").performClick()
                rule.waitUntil(15000) { rule.onAllNodesWithText("已记下这次重做", substring = true).fetchSemanticsNodes().isNotEmpty() }
                val session = runBlocking(Dispatchers.IO) {
                    app.repository.snapshot().record<QuizRetrySession>("quiz-retry:${task.id}")
                }
                assertEquals(listOf(earlier.id), session?.outcomes?.map { it.questionId })
                assertEquals(listOf(questions.last().id), session?.pending)
                return@use
            }
            rule.onNodeWithText("重做这次错题", substring = true).performClick()
            rule.onNodeWithText("正确答案：" + questions.last().answers.joinToString("、") { ('A' + it).toString() }).assertDoesNotExist()
            val wrong = questions.last()
            // 多选必须点齐全部正确项；只点第一项会被判成漏选，重做仍然不得分。
            wrong.answers.forEach { option ->
                rule.onNodeWithText("${'A' + option}. ${wrong.options[option]}", substring = true).performScrollTo().performClick()
            }
            rule.onNodeWithText("提交重做").performClick()
            val answerText = "正确答案：" + wrong.answers.joinToString("、") { ('A' + it).toString() }
            rule.waitUntil(15000) { rule.onAllNodesWithText(answerText).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("这次考点：", substring = true).assertExists()
            rule.onNodeWithText("可能：", substring = true).assertExists()
            rule.onNodeWithText("重做做对了。").assertExists()
            val read = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
            assertEquals(80, read.attempts.single { it.id == first.id }.accuracy)
            assertEquals(1, read.attempts.count { it.mode == "错题重做" })
            assertTrue(read.wrongPool(WrongFilter(nodeIds = setOf(task.nodeId))).any { it.wrong.taskId == task.id })
            rule.onNodeWithContentDescription("关闭测验").performClick()
            rule.onNodeWithText("复盘").performClick()
            rule.waitUntil(10000) { rule.onAllNodesWithText("错题与复习").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("错题与复习").performClick()
            rule.onNodeWithText("打开错题本 · 拍照/筛选/随机").performScrollTo().performClick()
            val stem = wrong.prompt.take(12)
            rule.waitUntil(10000) { rule.onAllNodesWithText(stem, substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("多维筛选").performScrollTo().performClick()
            rule.onNodeWithText("选择知识点（", substring = true).performScrollTo().performClick()
            rule.onNodeWithContentDescription("选择知识点 $nodeTitle", substring = true).performScrollTo().performClick()
            rule.onNodeWithText("确定（1）").performClick()
            rule.waitForIdle()
            rule.onNodeWithText("筛选 · 已选").assertExists()
            assertFalse(rule.onAllNodesWithText(stem, substring = true).fetchSemanticsNodes().isEmpty())
        }
    }
}
