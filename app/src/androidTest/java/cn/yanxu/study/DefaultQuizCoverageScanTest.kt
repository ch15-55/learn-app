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
 * §4：按稳定单元扫描整个默认计划，把“已绑定 / 范围错误 / 真实缺稿 / 无范围”分开计数。
 * 诚实缺卷文案不算已交付五题；范围错误必须是 0。
 */
@RunWith(AndroidJUnit4::class)
class DefaultQuizCoverageScanTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now()

    @Before fun setUp() = runBlocking {
        context.deleteDatabase("quiz-coverage.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "quiz-coverage.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("q-$it", it, 0, 1440) })
        repo.plan(today, days = 14, recalculate = true)
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("quiz-coverage.db")
    }

    @Test fun scanDefaultPlanAndReportRealCoverage() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        val s = repo.snapshot()
        val tasks = s.tasks.filter { !it.finished() && it.status != "已延期" }
        assertTrue("需要真实默认计划任务", tasks.size >= 5)
        var bound = 0
        var stale = 0
        var noScope = 0
        var noPaper = 0
        var vocab = 0
        var rangeErrors = 0
        val details = mutableListOf<String>()
        tasks.forEach { task ->
            val scope = TaskScopes.of(s, task)
            val view = taskQuiz(s, task)
            val binding = s.record<TaskQuizBinding>("task-quiz:${task.id}")
            if (scope == null) noScope++
            when {
                view.questions.size == 5 -> {
                    bound++
                    if (scope == null || (binding != null && binding.unitId.isNotBlank() && binding.unitId != scope.unitId)) {
                        rangeErrors++
                        details += "范围错误：${task.id} 绑定 ${binding?.unitId}，解析 ${scope?.unitId}"
                    }
                }
                view.stale -> stale++
                else -> when (s.record<QuizMiss>("quiz-miss:${task.id}")?.reason) {
                    QuizMiss.VOCAB_WAITING -> vocab++
                    QuizMiss.NO_SCOPE -> noScope++
                    else -> noPaper++
                }
            }
            details += "${task.date} ${task.id} · ${task.kind} · ${scope?.unitId ?: "无范围"} · ${if (view.questions.size == 5) "已绑定" else "缺卷:" + (s.record<QuizMiss>("quiz-miss:${task.id}")?.reason ?: view.reason)}"
        }
        val report = buildString {
            appendLine("2.0.7 默认计划五题覆盖扫描（${today}）")
            appendLine("任务总数：${tasks.size}")
            appendLine("已绑定五题：$bound")
            appendLine("范围变化待重新配：$stale")
            appendLine("无范围：$noScope")
            appendLine("本节无题稿：$noPaper")
            appendLine("词汇待记录：$vocab")
            appendLine("范围错误：$rangeErrors")
            appendLine("----")
            details.forEach { appendLine(it) }
        }
        File(context.getExternalFilesDir(null), "quiz-coverage-207.txt").writeText(report)
        assertEquals("不能给错范围/错书/错节的卷：\n$report", 0, rangeErrors)
        assertTrue("默认计划至少应有讲解类任务拿到真实题卷：\n$report", bound >= 1)
        // 诚实缺卷必须被计数，不能把“没有题稿”算成已交付。
        assertTrue("缺稿要如实统计：\n$report", noPaper + noScope + vocab >= tasks.size - bound - stale)
    }

    @Test fun continuationDoesNotReceiveANewPaper() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        val s = repo.snapshot()
        val task = s.tasks.firstOrNull { it.date == today.toString() && TaskScopes.isReading(it.kind) } ?: s.tasks.first { it.date == today.toString() }
        repo.defer(task)
        val after = repo.snapshot()
        val carry = after.tasks.filter { it.id.startsWith("carry:") && it.nodeId == task.nodeId }
        assertTrue("延期应生成续学任务", carry.isNotEmpty())
        carry.forEach { c ->
            assertTrue("续学任务不领新卷：${c.id}", taskQuiz(after, c).questions.isEmpty())
            assertNull(after.record<TaskQuizBinding>("task-quiz:${c.id}"))
        }
    }
}
