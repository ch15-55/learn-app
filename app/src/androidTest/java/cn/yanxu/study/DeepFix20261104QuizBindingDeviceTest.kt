package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.TaskScopes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * 2026-11-04（deepseek-fix，EV-01/EV-07）：
 * 当前默认计划里 5 个 `#keep` 任务必须走生产配卷入口拿到五题；
 * 新补卷绑定后选项顺序必须稳定、正确选项文本不变，重开数据库仍一致。
 * 故意错节点/错轮次任务必须拿不到卷。
 */
@RunWith(AndroidJUnit4::class)
class DeepFix20261104QuizBindingDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    // 默认测“当前默认计划”；需要复算历史投影时用 -e fixtureDate 显式指定，
    // 不在模拟器上拨系统时钟，也不把模拟日期写成自然日期。
    private val fixtureDate = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        .getString("fixtureDate")?.takeIf { it.isNotBlank() }
    private val today: LocalDate = fixtureDate?.let(LocalDate::parse) ?: LocalDate.now()
    private val runId = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        .getString("runId")?.takeIf { it.isNotBlank() } ?: System.currentTimeMillis().toString()
    private val dbName = "deepfix-quiz-$runId.db"

    @Before fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        context.deleteDatabase(dbName)
        db = Room.databaseBuilder(context, StudyDatabase::class.java, dbName).build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("df-$it", it, 0, 1440) })
        repo.plan(today, days = 14, recalculate = true)
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase(dbName)
    }

    private fun keepUnits() = setOf("math-049#0#keep", "cs-108#0#keep", "math-057#0#keep")

    @Test fun fiveKeepTasksAreBoundByProductionAndStayStable() = runBlocking {
        val s = repo.snapshot()
        val tasks = s.tasks.filter { !it.finished() && it.status != "已延期" }
        var bound = 0
        var vocab = 0
        var noPaper = 0
        var noScope = 0
        var stale = 0
        var rangeErrors = 0
        val rows = mutableListOf<Map<String, Any?>>()
        tasks.forEach { task ->
            val scope = TaskScopes.of(s, task)
            val view = taskQuiz(s, task)
            val binding = s.record<TaskQuizBinding>("task-quiz:${task.id}")
            val miss = s.record<QuizMiss>("quiz-miss:${task.id}")?.reason
            when {
                view.questions.size == 5 -> {
                    bound++
                    if (scope == null || (binding != null && binding.unitId.isNotBlank() && binding.unitId != scope.unitId)) rangeErrors++
                }
                view.stale -> stale++
                miss == QuizMiss.VOCAB_WAITING -> vocab++
                miss == QuizMiss.NO_SCOPE || scope == null -> noScope++
                else -> noPaper++
            }
            if (scope?.unitId in keepUnits()) {
                rows += mapOf(
                    "taskId" to task.id, "date" to task.date, "kind" to task.kind,
                    "scopeUnit" to scope?.unitId, "questions" to view.questions.size,
                    "stale" to view.stale, "bindingUnit" to binding?.unitId,
                    "assessmentId" to binding?.assessmentId, "reason" to miss,
                    "questionIds" to view.questions.map { it.id }
                )
            }
        }
        val report = mapOf(
            "runId" to runId, "date" to today.toString(), "total" to tasks.size,
            "bound" to bound, "vocabWaiting" to vocab, "noPaper" to noPaper,
            "noScope" to noScope, "stale" to stale, "rangeErrors" to rangeErrors,
            "keepRows" to rows
        )
        File(context.getExternalFilesDir(null), "deepfix-quiz-binding.json").writeText(
            repo.gson.toJson(report)
        )
        assertEquals("除词汇等待外每个计划任务都必须绑定五题", tasks.size, bound + vocab)
        assertTrue("当前计划必须至少绑定 100 项", bound >= 100)
        assertTrue("词汇等待必须如实记录，不能算通过", vocab > 0)
        assertEquals("noPaper 必须降为 0", 0, noPaper)
        assertEquals("noScope 必须为 0", 0, noScope)
        assertEquals("stale 必须为 0", 0, stale)
        assertEquals("范围错误必须为 0", 0, rangeErrors)
        assertEquals("5 个 #keep 任务必须全部出现", 5, rows.size)
        rows.forEach { row ->
            assertEquals("每个 #keep 任务必须有五题：$row", 5, row["questions"])
            assertEquals("绑定单元必须与范围一致：$row", row["scopeUnit"], row["bindingUnit"])
            assertEquals("不能标记 stale：$row", false, row["stale"])
        }

        // 选项顺序：绑定题目与目录卷 id/题干一致，内容身份（选项集合+正确文本）一致；
        // 至少一道可重排题确实换了顺序。绑定后再读一次必须逐字一致。
        rows.forEach { row ->
            val taskId = row["taskId"].toString()
            val binding = repo.snapshot().record<TaskQuizBinding>("task-quiz:$taskId")!!
            val paper = repo.horizonQuizzes.papers.firstOrNull { it.assessmentId == binding.assessmentId }
            assertNotNull("绑定必须能定位到目录卷：$taskId", paper)
            assertEquals("题号顺序不能变：$taskId", paper!!.questions.map { it.id }, binding.questions.map { it.id })
            assertEquals("题干不能变：$taskId", paper.questions.map { it.prompt }, binding.questions.map { it.prompt })
            binding.questions.zip(paper.questions).forEach { (boundQ, paperQ) ->
                assertEquals("选项集合与正确文本必须保持：$taskId/${boundQ.id}", paperQ.stableKey(), boundQ.stableKey())
            }
            assertTrue("至少一道可重排题要改变选项顺序：$taskId",
                binding.questions.zip(paper.questions).any { (boundQ, paperQ) -> boundQ.options != paperQ.options })
        }

        // 重开数据库：binding 与 view 必须稳定。
        val before = rows.associate { it["taskId"].toString() to repo.snapshot().record<TaskQuizBinding>("task-quiz:${it["taskId"]}") }
        db.close()
        db = Room.databaseBuilder(context, StudyDatabase::class.java, dbName).build()
        repo = Repository(context, db)
        val after = repo.snapshot()
        rows.forEach { row ->
            val taskId = row["taskId"].toString()
            assertEquals("重开后 binding 必须不变：$taskId", before[taskId], after.record<TaskQuizBinding>("task-quiz:$taskId"))
            val task = after.tasks.first { it.id == taskId }
            assertEquals("重开后五题仍可读：$taskId", 5, taskQuiz(after, task).questions.size)
            assertEquals("重开后题目顺序不变：$taskId",
                before[taskId]!!.questions.map { it.id }, taskQuiz(after, task).questions.map { it.id })
        }

        // 故意反例 1：单元指向 math-049#0#keep，但节点是 cs-108 → 无范围，不绑定。
        val wrongNode = LearningTask("df:wrong-node", "cs-108", today.toString(), "错节点二轮", 30, "二轮",
            customSource = "单元：math-049#0#keep")
        repo.dao.putTasks(listOf(wrongNode))
        repo.bindScheduledQuizzes(listOf(wrongNode))
        assertNull("错节点不能借卷", repo.snapshot().record<TaskQuizBinding>("task-quiz:${wrongNode.id}"))
        assertEquals("错节点应记录 NO_SCOPE", QuizMiss.NO_SCOPE,
            repo.snapshot().record<QuizMiss>("quiz-miss:${wrongNode.id}")?.reason)

        // 故意反例 2：节点正确但单元是 #r2、轮次是二轮巩固 → 目录里没有同轮次卷，不绑定。
        val wrongRound = LearningTask("df:wrong-round", "math-049", today.toString(), "错轮次二轮", 30, "二轮巩固",
            customSource = "单元：math-049#r2")
        repo.dao.putTasks(listOf(wrongRound))
        repo.bindScheduledQuizzes(listOf(wrongRound))
        assertNull("错轮次/错单元不能借卷", repo.snapshot().record<TaskQuizBinding>("task-quiz:${wrongRound.id}"))
        assertEquals("错轮次应记录 NO_PAPER", QuizMiss.NO_PAPER,
            repo.snapshot().record<QuizMiss>("quiz-miss:${wrongRound.id}")?.reason)
    }
}
