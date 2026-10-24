package cn.yanxu.study

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.ViewModelProvider
import cn.yanxu.study.data.AvailabilityTemplate
import cn.yanxu.study.data.QuizDraft
import cn.yanxu.study.data.TaskQuizBinding
import cn.yanxu.study.data.quizEntry
import cn.yanxu.study.data.questions
import cn.yanxu.study.data.record
import cn.yanxu.study.data.saveProgram
import cn.yanxu.study.data.taskQuiz
import cn.yanxu.study.engine.HorizonQuizCatalog
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.ui.StudyViewModel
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
    /** 最近一次打开的任务页，用来在诊断时读界面上的真实状态（busy 等）。 */
    private var launched: ActivityScenario<MainActivity>? = null

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        // 2026-10-24 修正：这里照抄 App 的**首装**流程（Repository.initialize → 个人课表落库 → 引导 → 排程）。
        // 之前用 initialize(includePersonalSchedule=false) 建库，个人课表就留到 App 启动时才第一次落库；
        // 而 applyPersonalTimetable 在「已引导」状态下会做一次全量重排（plan(recalculate=true)），
        // 于是启动时用设备真实时钟（2026-10-24）重排，把这里排好的 h6:math-006#0#1 换掉，
        // 任务页只剩一个转圈。真实首装时课表是在还没引导的时候落的，不会触发重排。
        app.repository.initialize(includePersonalSchedule = true)
        val s = app.repository.snapshot()
        app.repository.saveProfile(
            s.profile.copy(
                startDate = start.toString(), dailyMinutes = 120, onboarded = true,
                semesterStart = "2026-09-07", politicsStart = "2099-01-01"
            ),
            s.goal.copy(examDate = "2027-12-25", provisional = true)
        )
        // 引导的第二步：写下学习方案版本（replan=false），排程由下面 planFoundation 负责。
        app.repository.saveProgram(
            StudyProgram(startDate = start.toString()).copy(
                enabled = true, startDate = start.toString(),
                initialMinutes = 120, ceilingMinutes = 120
            ),
            replan = false
        )
        app.repository.dao.clearAvailability()
        app.repository.dao.putAvailability(AvailabilityTemplate.defaults())
        // 固定 now（早于起点）＝首日可用分钟为 0，与仓库层复算用的是同一份输入。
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
        launched = scenario
        try {
            rule.waitUntil(60000) { rule.onAllNodesWithText("知识点小测 · 5 题").fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            // 看不到就是看不到：把当时的界面与库里的状态原样打出来，别只报一个超时。
            val roots = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes()
            val dump = (0 until roots.size).joinToString("\n---\n") { i ->
                rule.onAllNodes(androidx.compose.ui.test.isRoot())[i].printToString(Int.MAX_VALUE)
            }
            val snap = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
            val target = snap.tasks.firstOrNull { it.id == "h6:$unit" }
            val view = target?.let { taskQuiz(snap, it) }
            throw AssertionError(
                "任务页没有出现小测面板。onboarded=${snap.profile.onboarded}，任务数=${snap.tasks.size}，" +
                    "目标任务在库里=${target != null}，" +
                    "取题数=${view?.questions?.size}，过期=${view?.stale}，原因=${view?.reason}，" +
                    "入口状态=${target?.let { snap.quizEntry(it) }}，" +
                    "绑定题数=${runBlocking(Dispatchers.IO) { app.repository.snapshot().record<TaskQuizBinding>("task-quiz:h6:$unit")?.questions?.size }}，" +
                    "\n界面：\n$dump", e)
        }
        return scenario
    }

    @Test fun theRealPaperCanBeAnsweredOnScreenAndTheScoreSurvivesAReopen() {
        val paper = catalogPaper()
        val taskId = "h6:$unit"
        openTask().use { scenario ->
            // 2026-10-24 实查：首装后第一次打开 App，ViewModel 会跑一次全局工作（busy=true）。
            // 这段时间里界面上所有「提交/保存」按钮都不可点（提交测验的 enabled 里带 !busy），
            // 而且答题草稿的落库也在同一把操作锁后面排队 —— 先前用例就是在这一步等超时，
            // 被误判成「提交按钮坏了」。这里先等 App 真的闲下来，再开始作答。
            // 等的是**产品状态**（busy 落回 false），断言一条没放宽；耗时会打到输出里。
            val idleMs = awaitAppIdle(180000)
            println("STARTUP_IDLE_MS=$idleMs")
            // 任务页上的小测入口是真实入口：点开后出现的就是资产里那五题。
            tapText("开始 5 题小测")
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
                    tapText("下一题")
                }
            }
            tapText("独立完成，未参考答案")
            // 独立程度选上之后「提交测验」才可点；这里等它真的可点，失败时能看出是没选上还是没渲染。
            try {
                rule.waitUntil(15000) {
                    runCatching { rule.onNodeWithText("提交测验").assertIsEnabled() }.isSuccess
                }
            } catch (e: Throwable) {
                throw AssertionError(diagnose("选完独立程度后 15 秒内「提交测验」仍然不可点"), e)
            }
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

    /**
     * 点一个可能已经可见、也可能需要滚一下的节点。
     *
     * 2026-10-24：内容短的时候列表根本不需要滚动（没有 Scroll 语义动作），
     * 这时 performScrollTo() 会直接抛「没有可滚动父节点」。这里改成：能滚就滚，滚不了就直接点。
     * 断言没有放宽——节点必须真实存在、真的被点到。
     */
    private fun tapText(text: String) {
        rule.waitUntil(15000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        val node = rule.onNodeWithText(text)
        runCatching { node.performScrollTo() }
        node.performClick()
        // 点完等重组落地：像「提交测验」这种随状态变可点的按钮，断言前必须让语义树更新。
        rule.waitForIdle()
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

    /**
     * 等 App 真的闲下来：ViewModel 的 busy 落回 false，并连续两次都是 false。
     *
     * 2026-10-24 实查：首装后第一次打开 App，ViewModel 会跑一次全局工作（排程 + 快照）。
     * 这段时间里界面上所有「提交/保存」按钮都不可点（提交测验的 enabled 里带 !busy），
     * 答题草稿的落库也排在同一把操作锁后面 —— 先前用例正是在这一步等超时，
     * 被误判成「提交按钮坏了」。这里等的是**产品状态**，断言一条没放宽。
     * @return 从开始等到闲下来的毫秒数（会打到输出里，作为实测数字）
     */
    private fun awaitAppIdle(timeoutMs: Long): Long {
        val started = System.currentTimeMillis()
        var quiet = 0
        while (System.currentTimeMillis() - started < timeoutMs) {
            if (!readBusy()) {
                quiet++
                if (quiet >= 2) return System.currentTimeMillis() - started
            } else {
                quiet = 0
            }
            Thread.sleep(1000)
        }
        throw AssertionError(diagnose("打开 App 后 ${timeoutMs}ms 仍然 busy：启动那一次全局工作一直没结束"))
    }

    /** 读界面正在观察的那个 busy 标志；读不到就当作还忙（宁可多等，不误判成闲）。 */
    private fun readBusy(): Boolean {
        var flag = false
        val ok = runCatching {
            launched?.onActivity { activity ->
                flag = ViewModelProvider(activity)[StudyViewModel::class.java].busy.value
            }
        }.isSuccess
        return !ok || flag
    }

    /**
     * 失败时把三样东西原样打出来：界面语义树、落库的小测草稿、界面上看到的 busy。
     * 只诊断，不放宽任何断言。
     */
    private fun diagnose(reason: String): String {
        val roots = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes()
        val dump = (0 until roots.size).joinToString("\n---\n") { i ->
            rule.onAllNodes(androidx.compose.ui.test.isRoot())[i].printToString(Int.MAX_VALUE)
        }
        val snap = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
        val draft = snap.record<QuizDraft>("quiz-draft:h6:$unit")
        return "$reason\n草稿：选择=${draft?.selections}，独立程度=${draft?.independence}，页=${draft?.page}，活动=${draft?.active}，busy=${readBusy()}\n界面：\n$dump"
    }
}
