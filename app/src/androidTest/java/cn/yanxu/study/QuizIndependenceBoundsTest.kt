package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * R06/D07：独立程度是 0..3 的原始枚举。上下界之外的 4、99、-1 必须在写入前拒绝，
 * 不插入尝试、不清草稿、不改掌握度；0 和 3 是合法值。
 */
@RunWith(AndroidJUnit4::class)
class QuizIndependenceBoundsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now()
    private val taskId = "h6:math-016#0"

    @Before fun setUp() = runBlocking {
        context.deleteDatabase("quiz-bounds.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "quiz-bounds.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
        val task = LearningTask(taskId, "math-016", today.toString(), "中值定理", 30, "基础",
            customSource = "书籍：${cn.yanxu.study.engine.OwnedBooks.book("math-016")}\n单元：math-016#0")
        repo.dao.putTasks(listOf(task))
        repo.bindScheduledQuizzes(listOf(task))
        assertEquals(5, repo.snapshot().record<TaskQuizBinding>("task-quiz:$taskId")!!.questions.size)
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("quiz-bounds.db")
    }

    private suspend fun questions() = repo.questions(repo.snapshot(), repo.snapshot().tasks.first { it.id == taskId })

    private suspend fun beginDraft() {
        repo.putRecord("quiz-draft:$taskId", QuizDraft(active = true, questions = questions()))
    }

    @Test fun illegalEnumValuesAreRejectedBeforeAnyWrite() = runBlocking {
        beginDraft()
        val before = repo.snapshot()
        val draftBefore = before.record<QuizDraft>("quiz-draft:$taskId")
        for (value in listOf(-1, 4, 99, 1000)) {
            val error = runCatching { repo.saveQuiz(taskId, questions().map { it.answers }, value) }.exceptionOrNull()
            assertNotNull("独立程度 $value 应被拒绝", error)
            assertTrue("错误要能让人看懂：${error?.message}", error!!.message!!.contains("独立程度") || error.message!!.contains("请先选择"))
            val now = repo.snapshot()
            assertEquals("非法值不能写入尝试", before.attempts.size, now.attempts.size)
            assertEquals("非法值不能清草稿", draftBefore, now.record<QuizDraft>("quiz-draft:$taskId"))
            assertEquals("非法值不能改掌握度", before.mastery.map { it.nodeId to it.state }, now.mastery.map { it.nodeId to it.state })
        }
    }

    @Test fun legalEnumValuesZeroAndThreeAreAccepted() = runBlocking {
        beginDraft()
        val zero = repo.saveQuiz(taskId, questions().map { it.answers }, 0)
        assertEquals(0, zero.independence)
        beginDraft()
        val three = repo.saveQuiz(taskId, questions().map { it.answers }, 3)
        assertEquals(3, three.independence)
        assertEquals(2, repo.snapshot().attempts.count { it.taskId == taskId })
    }
}
