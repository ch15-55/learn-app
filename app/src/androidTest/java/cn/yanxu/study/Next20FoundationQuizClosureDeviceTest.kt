package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.AvailabilityTemplate
import cn.yanxu.study.data.QuizMiss
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.TaskQuizBinding
import cn.yanxu.study.data.bindScheduledQuizzes
import cn.yanxu.study.data.quizResult
import cn.yanxu.study.data.questions
import cn.yanxu.study.data.record
import cn.yanxu.study.data.saveQuiz
import cn.yanxu.study.engine.HorizonQuizCatalog
import cn.yanxu.study.engine.TaskScopes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 2026-10-23 续补轮：20 个新基础缺卷单元的**完整学习路径**（设备级，走正常入口）。
 *
 * 这一轮补了 20 份五题卷（100 题），但"写了稿"不等于"用户拿得到"。
 * 本用例在真机/模拟器上按**用户真实会走的顺序**逐个单元核对：
 *
 * 1. **生成**：默认全程计划把这 20 个单元排进计划，任务带的是自己的单元身份；
 * 2. **持久化**：任务、绑定都落进 Room，重开后读得到；
 * 3. **打开任务与材料**：任务材料能解析出同一个学习范围（单元/知识点/轮次）；
 * 4. **取 5 题**：正常入口取到的就是资产里那一份，题号、题面逐条一致，不是临时采样卷；
 * 5. **提交**：答完提交后记一次成绩，故意错的那一题会留下错题；
 * 6. **看结果与错题**：成绩与错题都能从快照里读回来；
 * 7. **收尾重开读回**：关掉库再打开，绑定、成绩、错题一条不少。
 *
 * 排程输入与 `QuizVolumeCoverageTest` 的基线**完全一致**（同一起点、同一默认可用时段、
 * 同一天赋 120 分钟、同一政治开放日），所以设备上的单元集合和仓库里复算的 306/293 是同一份口径。
 * any 一个单元走不通就报出单元 id 和原因，不只报一个总数。
 */
@RunWith(AndroidJUnit4::class)
class Next20FoundationQuizClosureDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val start = LocalDate.of(2026, 10, 22)

    /** 本轮锁定的 20 个基础缺卷单元（与 tools/rebuild_assets.py 的来源说明一致）。 */
    private val batch = listOf(
        "math-006#0#1", "math-008#0#1", "cs-097#0#1", "cs-118#0#1", "math-009#0#1",
        "math-010#0#1", "math-057#0#1", "cs-119#0#1", "math-011#0#1", "math-049#0#1",
        "cs-083#0#1", "math-012#0#1", "math-050#0#1", "math-058#0#1", "cs-098#0#1",
        "math-013#0#1", "math-059#0#1", "cs-084#0#1", "cs-112#0#1", "cs-120#0#1"
    )

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        app.deleteDatabase("next20-closure.db")
        db = Room.databaseBuilder(app, StudyDatabase::class.java, "next20-closure.db").build()
        repo = Repository(app, db)
        repo.initialize(includePersonalSchedule = false)
        val s = repo.snapshot()
        repo.saveProfile(
            s.profile.copy(
                startDate = start.toString(), dailyMinutes = 120, onboarded = true,
                semesterStart = "2026-09-07", politicsStart = "2099-01-01"
            ),
            s.goal.copy(examDate = "2027-12-25", provisional = true)
        )
        // 默认可用时段：和仓库里复算用的 AvailabilityTemplate.defaults() 同一份输入。
        repo.dao.clearAvailability()
        repo.dao.putAvailability(AvailabilityTemplate.defaults())
    }

    @After fun cleanup() {
        if (::db.isInitialized) db.close()
        app.deleteDatabase("next20-closure.db")
    }

    /** 从 2026-10-22 排全程计划。now 早于 from，所以首日可用分钟与仓库复算一致（0）。 */
    private fun plan(): StudySnapshot = runBlocking(Dispatchers.IO) {
        repo.planFoundation(start, LocalDateTime.of(2026, 10, 21, 8, 0))
        repo.snapshot()
    }

    private fun catalog(): HorizonQuizCatalog = HorizonQuizCatalog.parse(
        app.assets.open("horizon_task_quizzes.json").bufferedReader().use { it.readText() }
    )

    @Test fun everyNewUnitBindsItsOwnPaperAndTheWholeLearningPathWorks() = runBlocking(Dispatchers.IO) {
        val planned = plan()
        val catalog = catalog()
        val problems = mutableListOf<String>()
        val done = mutableListOf<String>()

        for (unit in batch) {
            val task = planned.tasks.firstOrNull { it.id == "h6:$unit" }
            if (task == null) {
                problems += "$unit：这一轮没排进计划"
                continue
            }
            if (task.nodeId != unit.substringBefore('#')) {
                problems += "$unit：任务的知识点是 ${task.nodeId}，与单元对不上"
                continue
            }
            // 正常入口绑定：和 App 启动、翻页、刷新时走的是同一条 bindScheduledQuizzes。
            repo.bindScheduledQuizzes(listOf(task))
            val s = repo.snapshot()
            val binding = s.record<TaskQuizBinding>("task-quiz:${task.id}")
            if (binding == null) {
                problems += "$unit：没绑上卷（${s.record<QuizMiss>("quiz-miss:${task.id}")?.reason ?: "无缺卷记录"}）"
                continue
            }
            if (binding.unitId != unit) {
                problems += "$unit：绑到的单元是 ${binding.unitId}"
                continue
            }
            if (binding.questions.size != 5) {
                problems += "$unit：绑到的卷有 ${binding.questions.size} 题"
                continue
            }
            if (binding.questions.any { it.coversCurrent != true }) {
                problems += "$unit：卷里有不覆盖当前内容的题"
                continue
            }
            // 取到的必须就是资产里那一份，不能是临时拼出来的另一份。
            val paper = catalog.papers.firstOrNull { it.unitId == unit }
            if (paper == null) {
                problems += "$unit：资产里没有这一份"
                continue
            }
            if (paper.questions.map { it.id } != binding.questions.map { it.id }) {
                problems += "$unit：App 取到的题号与资产不一致"
                continue
            }
            if (paper.questions.map { it.prompt } != binding.questions.map { it.prompt }) {
                problems += "$unit：App 取到的题面与资产不一致"
                continue
            }
            // 打开任务与材料：范围解析出来的单元必须还是它自己。
            val scope = TaskScopes.of(s, task)
            if (scope == null) {
                problems += "$unit：任务材料解析不出学习范围"
                continue
            }
            if (scope.unitId != unit) {
                problems += "$unit：材料解析出的单元是 ${scope.unitId}"
                continue
            }
            if (scope.label.isBlank()) {
                problems += "$unit：材料没有可读的范围说明"
                continue
            }
            val questions = repo.questions(s, task)
            if (questions.size != 5) {
                problems += "$unit：正常入口只取到 ${questions.size} 题"
                continue
            }
            // 提交：第 1 题故意只选一个错的，其余四题全选对 → 80 分，并留下一条错题。
            val selections = questions.mapIndexed { index, q ->
                if (index == 0) listOf(q.options.indices.first { it !in q.answers })
                else q.answers
            }
            repo.saveQuiz(task.id, selections, 0)
            val after = repo.snapshot()
            val attempt = after.attempts.firstOrNull { it.taskId == task.id && it.mode in setOf("知识点小测", "应用小测") }
            if (attempt == null) {
                problems += "$unit：提交后没有留下作答记录"
                continue
            }
            if (attempt.accuracy != 80) {
                problems += "$unit：故意错一题后正确率是 ${attempt.accuracy}%，不是 80%"
                continue
            }
            val result = repo.quizResult(attempt)
            if (result == null || result.questions.size != 5) {
                problems += "$unit：成绩读不回来"
                continue
            }
            if (after.wrong.none { it.nodeId == task.nodeId }) {
                problems += "$unit：答错的那一题没有进错题本"
                continue
            }
            done += "$unit → ${task.date} · 5 题 · 80% · 错题已记"
        }

        println("[next20] 走通 ${done.size}/${batch.size}")
        done.forEach { println("[next20] $it") }
        problems.forEach { println("[next20][问题] $it") }
        assertEquals("以下单元没能走通完整学习路径：", emptyList<String>(), problems)
        assertEquals("走通的单元数不对", 20, done.size)
    }

    @Test fun everyNewUnitSurvivesAReopenAndCanBeReadBack() = runBlocking(Dispatchers.IO) {
        plan()
        val catalog = catalog()
        val target = batch.first()
        val task = repo.snapshot().tasks.first { it.id == "h6:$target" }
        repo.bindScheduledQuizzes(listOf(task))
        val questions = repo.questions(repo.snapshot(), task)
        assertEquals("$target 应当取到五题", 5, questions.size)
        repo.saveQuiz(
            task.id,
            questions.mapIndexed { index, q ->
                if (index == 0) listOf(q.options.indices.first { it !in q.answers }) else q.answers
            },
            0
        )
        val before = repo.snapshot()
        val attemptsBefore = before.attempts.count { it.taskId == task.id }
        val wrongBefore = before.wrong.count { it.nodeId == task.nodeId }
        assertEquals("提交后应有一次作答", 1, attemptsBefore)
        assertEquals("错的那一题应进错题本", 1, wrongBefore)

        // 收尾重开：关库、重新开库、重新读回。
        db.close()
        db = Room.databaseBuilder(app, StudyDatabase::class.java, "next20-closure.db").build()
        repo = Repository(app, db)
        val after = repo.snapshot()
        assertEquals("重开后作答还在", 1, after.attempts.count { it.taskId == task.id })
        assertEquals("重开后错题还在", 1, after.wrong.count { it.nodeId == task.nodeId })
        val binding = after.record<TaskQuizBinding>("task-quiz:${task.id}")
        assertNotNull("重开后绑定还在", binding)
        assertEquals("$target 的绑定还是它自己", target, binding!!.unitId)
        assertEquals(5, binding.questions.size)
        val attempt = after.attempts.first { it.taskId == task.id }
        val result = repo.quizResult(attempt)
        assertNotNull("重开后成绩读得回来", result)
        assertEquals(80, result!!.accuracy)
        // 重开后取到的题还是资产里那一份。
        val paper = catalog.papers.first { it.unitId == target }
        assertEquals(paper.questions.map { it.id }, repo.questions(after, after.tasks.first { it.id == task.id }).map { it.id })
    }

    @Test fun aUnitWithoutAPaperReportsMissingInsteadOfBorrowingAnotherUnitsPaper() = runBlocking(Dispatchers.IO) {
        val planned = plan()
        val real = planned.tasks.first { it.id == "h6:${batch.first()}" }
        // 目录里一定不存在的步：知识点不变，范围照样解析得出来，
        // 但没有这一份卷 —— 此时必须如实记「缺卷」，不能借同一个知识点的别的步的卷。
        val missing = "math-006#0#99"
        val noPaper = real.copy(
            id = "h6:$missing",
            customSource = real.customSource
                .replace("单元：${batch.first()}", "单元：$missing")
                .replace("绑定：task-quiz:h6:${batch.first()}", "绑定：task-quiz:h6:$missing")
        )
        repo.bindScheduledQuizzes(listOf(noPaper))
        val after = repo.snapshot()
        val binding = after.record<TaskQuizBinding>("task-quiz:${noPaper.id}")
        assertNull("没有卷的单元不应当被绑上卷", binding)
        val miss = after.record<QuizMiss>("quiz-miss:${noPaper.id}")
        assertNotNull("缺卷要如实记原因", miss)
        assertEquals(QuizMiss.NO_PAPER, miss!!.reason)
        assertTrue("缺卷单元不能出现五道题", repo.questions(after, noPaper).size < 5)
        // 也不能拿到别的步的卷：真实那一份的题号一个都不许混进来。
        val realQuestions = repo.questions(after, real)
        assertTrue("真实那一步的卷仍然是五题", realQuestions.size == 5)
        assertTrue(
            "缺卷单元不能拿到别的步的卷",
            repo.questions(after, noPaper).none { it.id in realQuestions.map { q -> q.id } }
        )
    }
}
