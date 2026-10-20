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

/** 1.7.11 仓库层：合法绑定、过期材料、空选择和完成小节。不覆盖 1.7.10 审计证据。 */
@RunWith(AndroidJUnit4::class)
class Deep1711RepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today = LocalDate.now()

    @Before fun setUp() = runBlocking {
        context.deleteDatabase("deep1711.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "deep1711.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val snapshot = repo.snapshot()
        repo.saveProfile(snapshot.profile.copy(onboarded = true, startDate = today.toString()), snapshot.goal)
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("deep1711.db")
    }

    @Test fun catalogBindsARealPaperAndAStrangerStaysEmpty() = runBlocking {
        val task = LearningTask("h6:math-016#0", "math-016", today.toString(), "中值定理", 30, "基础", customSource = "书籍：${cn.yanxu.study.engine.OwnedBooks.book("math-016")}\n单元：math-016#0")
        val stranger = LearningTask("no-paper-probe", "math-016", today.toString(), "无卷对照", 30, "基础", customSource = "单元：not-in-catalog")
        repo.dao.putTasks(listOf(task, stranger))
        repo.bindScheduledQuizzes(listOf(task, stranger))
        val ready = taskQuiz(repo.snapshot(), task)
        assertEquals(5, ready.questions.size)
        assertFalse(ready.stale)
        assertTrue(ready.questions.map { it.id }.distinct().size == 5)
        // 旧断言依赖题稿某一句原文，题稿更新后已不存在；改为核对这道题确实考查拉格朗日中值定理的构造。
        assertTrue(ready.questions[3].explanation.contains("F(x)=xf(x)") || ready.questions[3].explanation.contains("罗尔定理"))
        val missing = taskQuiz(repo.snapshot(), stranger)
        assertTrue(missing.questions.isEmpty())
        // 2.0.6 起缺卷文案改为具体原因（范围无法定位/本节无题稿），不再统一说“准备中”。
        assertTrue(missing.message.contains("无法定位") || missing.message.contains("没有对上的五题题稿"))
        assertTrue(missing.reason.isNotBlank())
    }

    @Test fun pageTurnKeepsThePaperAndSectionChangeBlocksSubmit() = runBlocking {
        val task = LearningTask("h6:math-016#0", "math-016", today.toString(), "中值定理", 30, "基础", customSource = "书籍：${cn.yanxu.study.engine.OwnedBooks.book("math-016")}\n单元：math-016#0")
        repo.dao.putTasks(listOf(task))
        repo.bindScheduledQuizzes(listOf(task))
        val bound = taskQuiz(repo.snapshot(), task).questions
        repo.putRecord("book-progress:math-016", BookProgress("math-016", locator = "同节只翻了一页", nextExercise = "8", sectionIndex = 0, locatorSection = 0))
        assertEquals(bound.map { it.id }, taskQuiz(repo.snapshot(), task).questions.map { it.id })
        repo.putRecord("book-progress:math-016", BookProgress("math-016", locator = "新小节", sectionIndex = 1, locatorSection = 1))
        val stale = taskQuiz(repo.snapshot(), task)
        assertTrue(stale.stale && stale.questions.isEmpty())
        val error = runCatching { repo.saveQuiz(task.id, List(5) { listOf(0) }, 0) }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(repo.snapshot().attempts.none { it.taskId == task.id })
    }

    @Test fun mismatchedDraftDoesNotBecomeTheScoreAndEmptySelectionStays() = runBlocking {
        val task = LearningTask("h6:math-016#0", "math-016", today.toString(), "中值定理", 30, "基础", customSource = "书籍：${cn.yanxu.study.engine.OwnedBooks.book("math-016")}\n单元：math-016#0")
        repo.dao.putTasks(listOf(task))
        repo.bindScheduledQuizzes(listOf(task))
        val paper = taskQuiz(repo.snapshot(), task).questions
        val other = paper.mapIndexed { index, question -> question.copy(id = "other-$index", prompt = "另一份卷的第${index + 1}题") }
        repo.putRecord("quiz-draft:${task.id}", QuizDraft(selections = List(5) { 1 }, active = true, questions = other))
        // 策略更新（2.0.5 起）：活动草稿与当前卷不一致时拒绝提交，而不是拿当前卷给旧选择打分。
        val error = runCatching { repo.saveQuiz(task.id, paper.map { it.answers }, 0) }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error!!.message!!.contains("草稿和当前小测不一致"))
        assertEquals("拒绝时不能写入尝试", 0, repo.snapshot().attempts.count { it.taskId == task.id })
        assertEquals("旧草稿要保留，不能被清掉", listOf("other-0", "other-1", "other-2", "other-3", "other-4"),
            repo.snapshot().record<QuizDraft>("quiz-draft:${task.id}")!!.questions.map { it.id })
        repo.putRecord("quiz-draft:${task.id}", QuizDraft(selections = List(5) { 0 }, active = true, questions = paper))
        assertEquals(List(5) { 0 }, repo.snapshot().record<QuizDraft>("quiz-draft:${task.id}")?.selections)
    }

    @Test fun duplicateIdsDoNotReplaceALegalPaper() = runBlocking {
        val task = LearningTask("h6:math-016#0", "math-016", today.toString(), "中值定理", 30, "基础", customSource = "书籍：${cn.yanxu.study.engine.OwnedBooks.book("math-016")}\n单元：math-016#0")
        repo.dao.putTasks(listOf(task))
        repo.bindScheduledQuizzes(listOf(task))
        val original = taskQuiz(repo.snapshot(), task).questions.map { it.id }
        val broken = taskQuiz(repo.snapshot(), task).questions.mapIndexed { index, question -> if (index == 4) question.copy(id = question.id) else question }
        val duplicated = broken.mapIndexed { index, question -> if (index == 4) question.copy(id = broken[0].id) else question }
        val error = runCatching { repo.bindTaskQuiz(task.id, duplicated, objective = "重复题号") }.exceptionOrNull()
        assertNotNull(error)
        assertEquals(original, taskQuiz(repo.snapshot(), task).questions.map { it.id })
    }

    @Test fun finishingASectionArchivesTheOldPlace() = runBlocking {
        val node = repo.dao.nodes().first { it.id == "cs-118" }
        node.prerequisites.split(',').filter { it.isNotBlank() }.forEach { id ->
            repo.dao.putMastery(listOf(MasteryRecord(id, state = 3, lastDate = today.toString())))
        }
        val task = LearningTask("h6:cs-118#0", "cs-118", today.toString(), "网络概述", 30, "基础", customSource = "书籍：${cn.yanxu.study.engine.OwnedBooks.book("cs-118")}\n单元：cs-118#0")
        repo.dao.putTasks(listOf(task))
        repo.putRecord("book-progress:cs-118", BookProgress("cs-118", locator = "1.1最后一页", nextExercise = "21", sectionIndex = 0, locatorSection = 0))
        repo.complete(task, 80, 0, "纸上完成", "基础", "笔记", BookProgress("cs-118", locator = "1.1最后一页", nextExercise = "22", sectionIndex = 0, sectionFinished = true, locatorSection = 0))
        val saved = repo.snapshot().progress("cs-118")
        assertEquals(1, saved.sectionIndex)
        assertEquals("", saved.locator)
        assertEquals("", saved.nextExercise)
        assertEquals("1.1最后一页", saved.archivedSections().single().second)
        val again = runCatching { repo.complete(task, 80, 0, "纸上完成", "基础", "笔记", BookProgress("cs-118", locator = "1.1最后一页", nextExercise = "22", sectionIndex = 0, sectionFinished = true)) }.exceptionOrNull()
        assertNotNull(again)
        assertEquals(1, repo.snapshot().progress("cs-118").sectionIndex)
    }
}
