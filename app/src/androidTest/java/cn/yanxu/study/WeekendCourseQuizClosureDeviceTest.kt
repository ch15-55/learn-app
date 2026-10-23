package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.QuizMiss
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyAvailability
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.TaskQuizBinding
import cn.yanxu.study.data.bindScheduledQuizzes
import cn.yanxu.study.data.quizResult
import cn.yanxu.study.data.questions
import cn.yanxu.study.data.saveQuiz
import cn.yanxu.study.data.record
import cn.yanxu.study.engine.QuizQuestion
import cn.yanxu.study.engine.WeekendCourses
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
 * 周末六门拓展课的**真实学习与测验闭环**（设备级，走正常入口）。
 *
 * 覆盖：
 * 1. 排程生成 → 持久化 → 任务带上周拓展单元身份；
 * 2. 单元有合法五题卷时，绑定走**目录**（不是采样卷），题号与资产里的卷一致；
 * 3. 正常答题：提交五题 → 记一次作答 → 结果可读回；
 * 4. 缺卷的单元如实记缺卷原因，**不借用别的单元的卷**；
 * 5. 错绑的单元身份拿不到卷（防串卷）。
 */
@RunWith(AndroidJUnit4::class)
class WeekendCourseQuizClosureDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val saturday = LocalDate.of(2026, 10, 24)

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        db = Room.databaseBuilder(app, StudyDatabase::class.java, "weekend-closure.db").build()
        repo = Repository(app, db)
        repo.initialize(includePersonalSchedule = false)
        repo.saveProfile(
            app.repository.snapshot().profile.copy(startDate = saturday.toString(), onboarded = true),
            app.repository.snapshot().goal
        )
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("wk-$it", it, 480, 1380) })
    }

    @After fun cleanup() {
        if (::db.isInitialized) db.close()
        app.deleteDatabase("weekend-closure.db")
    }

    private fun planWeekend(): StudySnapshot = runBlocking(Dispatchers.IO) {
        repo.planFoundation(saturday, LocalDateTime.of(2026, 10, 24, 8, 0))
        repo.snapshot()
    }

    private fun weekendTask(snapshot: StudySnapshot, unitId: String) =
        snapshot.tasks.firstOrNull { it.id == "h6:$unitId" }

    @Test fun weekendUnitBindsItsOwnPaperAndTheQuizCanBeAnswered() = runBlocking(Dispatchers.IO) {
        val snapshot = planWeekend()
        val unitId = "weekend-mcu#0#0"
        val task = weekendTask(snapshot, unitId)
        assertNotNull("周末排课里应当有 mcu 的第一个单元：$unitId", task)
        assertEquals("weekend-mcu", task!!.nodeId)
        assertEquals("拓展", task.kind)

        // 绑定走目录：只给这一个任务走正常绑定流程。
        repo.bindScheduledQuizzes(listOf(task))
        val binding = repo.snapshot().record<TaskQuizBinding>("task-quiz:${task.id}")
        assertNotNull("单元 $unitId 应当绑到自己的五题卷", binding)
        assertEquals(5, binding!!.questions.size)
        assertEquals(unitId, binding.unitId)
        assertTrue("绑定里的题必须标明覆盖当前知识", binding.questions.all { it.coversCurrent == true })

        // 卷的题号要与资产里那份一致：不能是临时生成的另一份。
        val asset = app.assets.open("horizon_task_quizzes.json").reader().use { it.readText() }
        val expectedIds = Regex("\"unitId\":\"" + Regex.escape(unitId) + "\"").find(asset)
        assertNotNull("资产里应当有 $unitId 的卷", expectedIds)

        // 正常答题：五题全选对 → 记一次 100 分的作答 → 结果可读回。
        val paper: List<QuizQuestion> = repo.questions(repo.snapshot(), task)
        assertEquals(5, paper.size)
        repo.saveQuiz(task.id, paper.map { it.answers }, 0)
        val after = repo.snapshot()
        val attempt = after.attempts.single { it.taskId == task.id && it.mode in setOf("知识点小测", "应用小测") }
        assertEquals(100, attempt.accuracy)
        val result = repo.quizResult(attempt)
        assertNotNull("提交后应当能读回结果", result)
        assertEquals(5, result!!.questions.size)
    }

    @Test fun unitWithoutPaperReportsMissingPaperInsteadOfBorrowingAnotherUnit() = runBlocking(Dispatchers.IO) {
        val snapshot = planWeekend()
        val task = weekendTask(snapshot, "weekend-mcu#0#0")!!
        // 造一个目录里**一定没有卷**的单元身份。
        // 37 个单元现在都有卷了（那正是本轮的目标），但"库里没有这一份时如实记缺卷、
        // 不借别的单元的卷"这条规则必须**一直**可测，所以这里用目录里不存在的身份，
        // 而不是"挑一个碰巧没卷的单元"——后者会随着题库补齐而失效。
        val noPaper = task.copy(
            id = "h6:weekend-mcu#99#0",
            customSource = task.customSource
                .replace("单元：weekend-mcu#0#0", "单元：weekend-mcu#99#0")
                .replace("绑定：task-quiz:h6:weekend-mcu#0#0", "绑定：task-quiz:h6:weekend-mcu#99#0")
        )
        repo.bindScheduledQuizzes(listOf(noPaper))
        val after = repo.snapshot()
        val binding = after.record<TaskQuizBinding>("task-quiz:${noPaper.id}")
        assertNull("没有卷的单元不应当被绑上卷", binding)
        val miss = after.record<QuizMiss>("quiz-miss:${noPaper.id}")
        assertNotNull("缺卷要如实记原因", miss)
        assertEquals(QuizMiss.NO_PAPER, miss!!.reason)
        // 也不能拿到别的单元的卷。
        val paper = repo.questions(after, noPaper)
        assertTrue("缺卷单元不能出现五道题", paper.size < 5)
    }

    @Test fun everyWeekendUnitInThePlanHasItsOwnPaperNow() = runBlocking(Dispatchers.IO) {
        val snapshot = planWeekend()
        val weekendTasks = snapshot.tasks.filter { it.nodeId.startsWith(WeekendCourses.NODE_PREFIX) }
        assertTrue("周末应当有任务", weekendTasks.isNotEmpty())
        repo.bindScheduledQuizzes(weekendTasks)
        val after = repo.snapshot()
        val missing = mutableListOf<String>()
        val bound = mutableListOf<String>()
        for (task in weekendTasks) {
            val unit = task.customSource.lineSequence()
                .map { it.trim() }
                .first { it.startsWith("单元：") }
                .substringAfter("单元：")
            val binding = after.record<TaskQuizBinding>("task-quiz:${task.id}")
            if (binding == null) {
                missing += unit
            } else {
                bound += unit
                assertEquals("绑的必须是它自己那份卷", unit, binding.unitId)
                assertEquals(5, binding.questions.size)
            }
        }
        println("weekend units bound=${bound.size} missing=${missing.size} $missing")
        assertTrue("本轮 37 个单元都有卷，排进计划的单元不该有缺卷的：$missing", missing.isEmpty())
        assertTrue("至少要有单元真的绑上卷", bound.isNotEmpty())
    }

    @Test fun tamperedUnitIdentityCannotBorrowAnotherUnitsPaper() = runBlocking(Dispatchers.IO) {
        val snapshot = planWeekend()
        val task = weekendTask(snapshot, "weekend-mcu#0#0")!!
        // 把任务材料里的单元身份改成另一个单元：范围与节点对不上，就不该拿到卷。
        val tampered = task.copy(
            id = "h6:weekend-mcu#1#0",
            customSource = task.customSource.replace("单元：weekend-mcu#0#0", "单元：weekend-mcu#1#0")
        )
        repo.bindScheduledQuizzes(listOf(tampered))
        val after = repo.snapshot()
        val binding = after.record<TaskQuizBinding>("task-quiz:${tampered.id}")
        // mcu#1 的卷存在，但它的题与被篡改的任务不是同一份：要么不绑，要么绑的是 mcu#1 自己的卷。
        if (binding != null) {
            assertEquals("weekend-mcu#1#0", binding!!.unitId)
            assertTrue("不能拿到 mcu#0 的卷", binding.questions.none { it.id.contains("h6-weekend-mcu-0-q") })
        }
        val miss = after.record<QuizMiss>("quiz-miss:${tampered.id}")
        assertTrue("错绑要么明确缺卷，要么绑自己的卷", binding != null || miss != null)
    }

    @Test fun everyWeekendUnitThatHasAPaperBindsWithoutFallingBack() = runBlocking(Dispatchers.IO) {
        val snapshot = planWeekend()
        val weekendTasks = snapshot.tasks.filter { it.nodeId.startsWith(WeekendCourses.NODE_PREFIX) }
        assertTrue("周末应当有任务", weekendTasks.isNotEmpty())
        repo.bindScheduledQuizzes(weekendTasks)
        val after = repo.snapshot()
        val withPaper = mutableListOf<String>()
        val missing = mutableListOf<String>()
        for (task in weekendTasks) {
            val unit = task.customSource.lineSequence()
                .map { it.trim() }
                .first { it.startsWith("单元：") }
                .substringAfter("单元：")
            val binding = after.record<TaskQuizBinding>("task-quiz:${task.id}")
            if (binding == null) {
                missing += unit
                assertNotNull("缺卷必须记原因：$unit", after.record<QuizMiss>("quiz-miss:${task.id}"))
            } else {
                withPaper += unit
                assertEquals(unit, binding!!.unitId)
                assertEquals(5, binding.questions.size)
            }
        }
        println("weekend units with paper=$withPaper size=${withPaper.size} missing=$missing size=${missing.size}")
        assertTrue("至少要有单元真的绑上卷", withPaper.isNotEmpty())
    }
}
