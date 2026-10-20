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
import java.time.LocalDate

/**
 * R01：真实默认计划（r6 任务）通过正常生成与启动路径拿到五题。
 * 不使用 bindSampleQuiz、不预置 task-quiz 记录、不手工绑卷。
 */
@RunWith(AndroidJUnit4::class)
class DefaultPlanQuizBindingTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now()

    @Before fun setUp() = runBlocking {
        context.deleteDatabase("default-plan-quiz.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "default-plan-quiz.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val snapshot = repo.snapshot()
        repo.saveProfile(snapshot.profile.copy(onboarded = true, startDate = today.toString()), snapshot.goal)
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("default-plan-quiz.db")
    }

    @Test fun generatedDefaultPlanBindsRealPapersWithoutManualBinding() = runBlocking {
        // 真实入口：新用户引导完成后首页调用的就是这条生成 + 绑卷路径。
        repo.plan(today, days = 7, recalculate = true)
        val s = repo.snapshot()
        val defaultTasks = s.tasks.filter { it.id.startsWith("r${cn.yanxu.study.engine.Planner.RULE_VERSION}:") && it.status != "已延期" }
        assertTrue("默认计划应生成本轮真实任务", defaultTasks.isNotEmpty())
        assertTrue("不应出现手工绑定的样例卷", s.versions.none { it.id.startsWith("task-quiz:") && it.description.contains("bound:") })

        var bound = 0
        var missed = 0
        defaultTasks.forEach { task ->
            val scope = TaskScopes.of(s, task)
            val view = taskQuiz(s, task)
            if (view.questions.size == 5) {
                bound++
                assertFalse("范围变化不能继续用旧卷", view.stale)
                assertEquals("绑定的五题必须互不相同", 5, view.questions.map { it.id }.distinct().size)
                val binding = s.record<TaskQuizBinding>("task-quiz:${task.id}")!!
                assertEquals("绑定要记下真实单元", scope!!.unitId, binding.unitId)
            } else {
                missed++
                val miss = s.record<QuizMiss>("quiz-miss:${task.id}")
                assertNotNull("缺卷必须写明真实原因，不能永久准备中", miss)
                assertTrue("缺卷原因必须可区分", miss!!.reason in setOf(
                    QuizMiss.NO_PAPER, QuizMiss.NO_SCOPE, QuizMiss.VOCAB_WAITING, QuizMiss.BIND_FAILED, QuizMiss.INCOMPLETE
                ))
                assertFalse("缺卷不能留下半份卷", view.questions.isNotEmpty())
            }
        }
        assertTrue("默认计划至少应有一项真实任务拿到五题（实际 $bound）", bound >= 1)
        // 范围对得上的任务不能一个都没有：数学前几个知识点都有题稿。
        val reading = defaultTasks.filter { TaskScopes.isReading(it.kind) && it.nodeId.startsWith("math-") }
        assertTrue("真实计划里应有数学讲解类任务", reading.isNotEmpty())
        assertTrue("数学讲解任务必须拿到五题：${reading.map { it.nodeId + "/" + it.kind }}",
            reading.any { taskQuiz(s, it).questions.size == 5 })
    }

    @Test fun upgraded205PlanGetsBindingsAtStartupWithoutUserAction() = runBlocking {
        // 模拟 2.0.5 存量：任务行存在、没有任何 task-quiz 记录。
        val s0 = repo.snapshot()
        val math = s0.nodes.first { it.id == "math-008" }
        val reading = LearningTask("r6:$today:math-008:理解", math.id, today.toString(), "${math.title} · 理解", 30, "理解")
        val practice = LearningTask("r6:$today:math-008:练习", math.id, today.toString(), "${math.title} · 练习", 30, "练习")
        repo.dao.putTasks(listOf(reading, practice))
        assertEquals(0, repo.snapshot().versions.count { it.id.startsWith("task-quiz:") })

        // 启动时首页会调用 plan(今天)；这条路径不能重排，只补绑定。
        repo.plan(today)
        val s = repo.snapshot()
        assertEquals("存量任务不能被重排改掉", 2, s.tasks.count { it.id == reading.id || it.id == practice.id })
        assertEquals("讲解任务应补上真实五题", 5, taskQuiz(s, reading).questions.size)
        assertTrue("练习步没有对应题稿就如实缺卷", taskQuiz(s, practice).questions.isEmpty())
        assertNotNull(repo.snapshot().record<QuizMiss>("quiz-miss:${practice.id}"))
    }

    @Test fun advancedBookmarkRejectsTheStepZeroPaper() = runBlocking {
        val s0 = repo.snapshot()
        val math = s0.nodes.first { it.id == "math-008" }
        val task = LearningTask("r6:$today:math-008:理解", math.id, today.toString(), "${math.title} · 理解", 30, "理解")
        repo.dao.putTasks(listOf(task))
        repo.bindScheduledQuizzes(listOf(task))
        assertTrue(taskQuiz(repo.snapshot(), task).questions.isNotEmpty())

        // 书签推进到第 2 节后：同一任务的旧卷必须被拒绝，而不是继续冒充新范围。
        repo.putRecord("book-progress:math-008", BookProgress("math-008", sectionIndex = 1, locatorSection = 1))
        val moved = taskQuiz(repo.snapshot(), task)
        assertTrue(moved.questions.isEmpty())
        assertTrue(moved.stale)
    }

    @Test fun existingSubmissionSurvivesScopeChange() = runBlocking {
        val s0 = repo.snapshot()
        val math = s0.nodes.first { it.id == "math-008" }
        val task = LearningTask("r6:$today:math-008:理解", math.id, today.toString(), "${math.title} · 理解", 30, "理解")
        repo.dao.putTasks(listOf(task))
        repo.bindScheduledQuizzes(listOf(task))
        val binding = repo.snapshot().record<TaskQuizBinding>("task-quiz:${task.id}")!!
        val selections = binding.questions.map { listOf(0) }
        repo.saveQuiz(task.id, selections, 2, binding.questions.map { it.id }, binding.fingerprint, binding.assessmentId,
            quizPaperSeal(binding.assessmentId, binding.questions))
        val submitted = repo.snapshot().attempts.count { it.taskId == task.id }
        assertEquals(1, submitted)

        repo.putRecord("book-progress:math-008", BookProgress("math-008", sectionIndex = 1, locatorSection = 1))
        repo.bindScheduledQuizzes(repo.snapshot().tasks)
        val after = repo.snapshot()
        assertEquals("已提交的卷不能被新范围覆盖", binding.assessmentId, after.record<TaskQuizBinding>("task-quiz:${task.id}")!!.assessmentId)
        assertEquals("已提交的作答仍在", 1, after.attempts.count { it.taskId == task.id })
    }
}
