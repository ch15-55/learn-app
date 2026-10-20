package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyAvailability
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.bindTaskQuiz
import cn.yanxu.study.data.saveProgram
import cn.yanxu.study.engine.StudyProgram
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * 2.0.9 覆盖升级的**写入阶段**：在 2.0.8 上跑，只用 2.0.8 已有的 API，
 * 往 App 自己的库里写进真实形状的数据（任务、计划、绑定、答题草稿），
 * 供升级到 2.0.9 后由 [Upgrade209VerifyTest] 读回核对。
 *
 * 这个类里**不出现任何 2.0.9 才有的 API**，保证它能在 2.0.8 的正式包上原样运行。
 * 跑法：`-e class cn.yanxu.study.Upgrade209SeedTest`。
 */
@RunWith(AndroidJUnit4::class)
class Upgrade209SeedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today: LocalDate = LocalDate.now()

    @Test fun seedRealisticState() = runBlocking {
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("upg-$it", it, 540, 1260) })
        repo.saveProgram(StudyProgram(startDate = today.toString(), initialMinutes = 120, ceilingMinutes = 120), replan = false)

        // 真实计划：走正常领域入口生成全程任务并配卷。
        repo.planFoundation(today)
        repo.plan(today, recalculate = true)

        // 再补一个“手工绑定”的任务，模拟用户自己绑定过的五题。
        // 放在计划之外的日期，并带笔记：这样重排时它是受保护的手工任务，不会被替换掉。
        val node = repo.dao.nodes().first { it.prerequisites.isBlank() }.id
        val manual = LearningTask(
            "upg-manual", node, today.plusDays(300).toString(), "升级前手动绑定的任务", 30, "基础",
            note = "升级前留下的手工记录", customSource = "书籍：升级前的小节"
        )
        repo.dao.putTasks(listOf(manual))
        val questions = (0..4).map { i ->
            cn.yanxu.study.engine.QuizQuestion(
                "upg-q$i", "升级前题目 $i", listOf("甲", "乙", "丙", "丁"),
                listOf(0), "升级前的解析", applied = i == 4, coversCurrent = true
            )
        }
        repo.bindTaskQuiz(manual.id, questions, questions.map { it.applied == true }, "升级前的知识点")

        val after = repo.snapshot()
        val bindings = after.versions.filter { it.id.startsWith("task-quiz:") }
        assertTrue("升级前应至少有一份绑定", bindings.isNotEmpty())
        assertTrue("升级前应有任务", after.tasks.isNotEmpty())
        println("SEED_TASKS=${after.tasks.size} SEED_BINDINGS=${bindings.size} SEED_ASSIGNMENTS=${after.assignments.size}")
        db.close()
    }
}
