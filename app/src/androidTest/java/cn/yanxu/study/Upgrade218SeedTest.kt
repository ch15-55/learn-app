package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.CourseSchedule
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyAvailability
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.bindTaskQuiz
import cn.yanxu.study.data.putRecord
import cn.yanxu.study.engine.QuizQuestion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * 2.0.17 → 2.0.18 覆盖升级的**播种阶段**：在 **2.0.17 正式包**上运行。
 *
 * 这个类里**只用 2.0.17 已有的 API**（不出现 `ExamFocusMode`、`setExamFocusMode` 等 2.0.18 才有的东西），
 * 保证它能在旧正式包上原样运行；写进 App 自己的 `yanxu.db`，供升级后由 [Upgrade218VerifyTest] 读回核对。
 *
 * 跑法：`-e class cn.yanxu.study.Upgrade218SeedTest`
 */
@RunWith(AndroidJUnit4::class)
class Upgrade218SeedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today: LocalDate = LocalDate.now()

    @Test fun seedRealisticStateOnOldRelease() = runBlocking {
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(context, db)
        try {
            repo.initialize(false)
            val s = repo.snapshot()
            repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
            repo.dao.clearAvailability()
            repo.dao.putAvailability((1..7).map { StudyAvailability("upg218-$it", it, 540, 1260) })

            // 课表：一门学校课程 + 一个个人挡期（升级后两者都必须原样保留）
            repo.dao.clearCourses()
            repo.dao.putCourses(listOf(
                CourseSchedule("personal:upg218-school", "大学课程：线性代数", today.dayOfWeek.value,
                    600, 660, exactDate = today.toString(), category = "大学课程"),
                CourseSchedule("block:upg218-keep", "个人挡期：体检", today.dayOfWeek.value,
                    720, 780, exactDate = today.toString(), category = "临时挡期")
            ))

            // 一条已完成任务：带成绩、书签、笔记
            val node = repo.dao.nodes().first { it.prerequisites.isBlank() }.id
            // 建成未开始的任务再走产品入口 complete()，让成绩、书签、完成状态都是产品写的
            val done = LearningTask("upg218-done", node, today.toString(), "升级前的已完成任务", 30, "理解")
            repo.dao.putTasks(listOf(done))
            repo.complete(done, 88, 2, "", "理解", "升级前留下的笔记",
                BookProgress(node, locator = "升级前的书签"))

            // 一条手工任务：带笔记、草稿与五题绑定
            val manual = LearningTask("upg218-manual", node, today.plusDays(200).toString(),
                "升级前手动绑定的任务", 30, "基础", note = "升级前的手工记录",
                customSource = "书籍：升级前的小节")
            repo.dao.putTasks(listOf(manual))
            repo.putRecord("task-note-draft:upg218-manual", "升级前的草稿")
            val questions = (0..4).map { i ->
                QuizQuestion("upg218-q$i", "升级前题目 $i", listOf("甲", "乙", "丙", "丁"),
                    listOf(0), "升级前的解析", applied = i == 4, coversCurrent = true)
            }
            repo.bindTaskQuiz(manual.id, questions, questions.map { it.applied == true }, "升级前的知识点")

            val after = repo.snapshot()
            assertTrue("播种后应有任务", after.tasks.any { it.id == "upg218-done" })
            assertTrue("播种后应有成绩", after.attempts.any { it.taskId == "upg218-done" })
            assertTrue("播种后应有五题绑定", after.versions.any { it.id == "task-quiz:upg218-manual" })
            assertTrue("播种后应有草稿", after.versions.any { it.id == "task-note-draft:upg218-manual" })

            val evidence = mapOf(
                "seededAt" to today.toString(),
                "tasks" to after.tasks.map { it.id },
                "attempts" to after.attempts.map { it.taskId to it.accuracy },
                "courses" to after.courses.map { it.id to it.category },
                "availability" to after.availability.map { it.dayOfWeek to (it.startMinute to it.endMinute) },
                "noteDraft" to after.versions.first { it.id == "task-note-draft:upg218-manual" }.description
            )
            File(context.getExternalFilesDir(null), "r218-upgrade-seed.json")
                .writeText(com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(evidence))
            println("SEED_TASKS=${after.tasks.size} SEED_ATTEMPTS=${after.attempts.size}")
        } finally {
            db.close()
        }
    }
}
