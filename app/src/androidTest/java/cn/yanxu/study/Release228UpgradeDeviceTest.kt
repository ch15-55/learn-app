package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizQuestion
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0.28 发行轮的覆盖升级设备用例。
 *
 * 与 [Upgrade226ArchiveDeviceTest] 的区别：这一份只针对本次发行需要的四类**可识别**学习数据
 * ——任务、笔记草稿、书签、小测状态——并且**不清库**（升级读回的前提就是不破坏既有档案）。
 *
 * 跑法：
 * ```
 * # 在已安装的旧正式包（2.0.26）上先播种
 * adb shell am instrument -w -e ownedAvd yanxu-<本轮AVD> -e releaseCase <唯一caseId> \
 *   -e class cn.yanxu.study.Release228UpgradeDeviceTest#seedIdentifiableReleaseState \
 *   cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
 * # 覆盖安装候选包（2.0.28）后读回
 * adb shell am instrument -w -e ownedAvd yanxu-<本轮AVD> -e releaseCase <同一个caseId> \
 *   -e class cn.yanxu.study.Release228UpgradeDeviceTest#verifyIdentifiableReleaseState \
 *   cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 */
private data class Release228Expected(
    val caseId: String,
    val taskId: String,
    val taskTitle: String,
    val taskNote: String,
    val taskDate: String,
    val noteDraftVersionId: String,
    val noteDraftDescription: String,
    val bookmarkVersionId: String,
    val bookmarkDescription: String,
    val quizTaskId: String,
    val quizBindingVersionId: String,
    val quizBindingDescription: String,
    val quizDraftVersionId: String,
    val quizDraftDescription: String,
    val attemptId: String,
    val attemptAccuracy: Int
)

class Release228UpgradeDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val caseId
        get() = InstrumentationRegistry.getArguments().getString("releaseCase").orEmpty().also {
            require(it.matches(Regex("[A-Za-z0-9-]{2,60}"))) { "explicit unique releaseCase required" }
        }
    private val prefix get() = "release228:$caseId"
    private fun file() = File(app.filesDir, "release228/$caseId.json")

    private fun version(snapshot: StudySnapshot, id: String): StudyPlanVersion? =
        snapshot.versions.firstOrNull { it.id == id }

    @Test
    fun seedIdentifiableReleaseState() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        require(!file().exists()) { "case already seeded; retain it and use a new case id" }
        val db = Room.databaseBuilder(app, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(app, db)
        try {
            repo.initialize()
            val before = repo.snapshot()
            require(before.tasks.none { it.id.startsWith(prefix) }) { "partial case exists; retain it and use a new case id" }
            if (!before.profile.onboarded) repo.saveProfile(before.profile.copy(onboarded = true), before.goal)
            val node = before.nodes.first { it.prerequisites.isBlank() }.id
            val day = LocalDate.now()
            val title = "发布升级验证 $caseId"
            val note = "升级前笔记 $caseId"
            val draftText = "升级前未提交笔记 $caseId"
            val bookmarkLocator = "升级前书签 $caseId"

            // 1) 可识别任务（带笔记）
            val task = LearningTask("$prefix:task", node, day.toString(), title, 25, kind = "$caseId-任务", note = note)
            // 2) 可识别小测任务
            val quizTask = LearningTask("$prefix:quiz", node, day.toString(), "发布升级测验 $caseId", 20, kind = "$caseId-测验")
            repo.dao.putTasks(listOf(task, quizTask))
            listOf(task, quizTask).forEach { repo.putRecord("task-identity:${it.id}", TaskIdentity("manual")) }

            // 3) 笔记草稿（未提交）
            repo.putRecord("task-note-draft:${task.id}", draftText)
            // 4) 书签
            repo.putRecord("book-progress:$node", repo.snapshot().progress(node).copy(locator = bookmarkLocator, nextExercise = "3"))
            // 5) 小测状态：绑定 + 已保存成绩 + 试卷草稿
            val questions = (1..5).map { i ->
                QuizQuestion("$prefix:q$i", "发布合成题$i", listOf("一", "二", "三", "四"), listOf(1), "发布合成判分依据", coversCurrent = true)
            }
            repo.bindTaskQuiz(quizTask.id, questions, objective = "发布合成测验", assessmentId = "$prefix:paper")
            repo.saveQuiz(quizTask.id, questions.mapIndexed { i, q -> if (i == 0) listOf(0) else q.answers }, 0)
            repo.putRecord("quiz-draft:${quizTask.id}", QuizDraft(listOf(1, 0, 0, 0, 0), 1, 2, true, questions))

            // 播种后立刻读回：期望值取自**实际落库内容**，不是手写常量。
            val after = repo.snapshot()
            val seededTask = after.tasks.single { it.id == task.id }
            val noteDraft = version(after, "task-note-draft:${task.id}")
            val bookmark = version(after, "book-progress:$node")
            val quizBinding = version(after, "task-quiz:${quizTask.id}")
            val quizDraft = version(after, "quiz-draft:${quizTask.id}")
            val attempt = after.attempts.firstOrNull { it.taskId == quizTask.id }
            assertNotNull("播种后任务不见了", seededTask)
            assertNotNull("播种后笔记草稿没落库", noteDraft)
            assertNotNull("播种后书签没落库", bookmark)
            assertNotNull("播种后小测绑定没落库", quizBinding)
            assertNotNull("播种后试卷草稿没落库", quizDraft)
            assertNotNull("播种后小测成绩没落库", attempt)

            val expected = Release228Expected(
                caseId = caseId,
                taskId = task.id,
                taskTitle = title,
                taskNote = note,
                taskDate = day.toString(),
                noteDraftVersionId = noteDraft!!.id,
                noteDraftDescription = noteDraft.description,
                bookmarkVersionId = bookmark!!.id,
                bookmarkDescription = bookmark.description,
                quizTaskId = quizTask.id,
                quizBindingVersionId = quizBinding!!.id,
                quizBindingDescription = quizBinding.description,
                quizDraftVersionId = quizDraft!!.id,
                quizDraftDescription = quizDraft.description,
                attemptId = attempt!!.id,
                attemptAccuracy = attempt.accuracy
            )
            file().parentFile!!.mkdirs()
            file().writeText(repo.gson.toJson(expected))
            println(
                "RELEASE228_SEED case=$caseId task=1/1 noteDraft=1/1 bookmark=1/1 quizBinding=1/1 quizDraft=1/1 attempt=1/1 " +
                    "clears=0 pid=${android.os.Process.myPid()}"
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun verifyIdentifiableReleaseState() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val db = Room.databaseBuilder(app, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(app, db)
        try {
            val expected = repo.gson.fromJson(file().readText(), Release228Expected::class.java)
            assertEquals(caseId, expected.caseId)
            val actual = repo.snapshot()
            assertRetained(expected, actual)

            // 故意反例：少一项就必须被拒绝，不能悄悄通过。
            var rejected = false
            try {
                assertRetained(
                    expected,
                    actual.copy(
                        versions = actual.versions.filterNot { it.id == expected.noteDraftVersionId }
                    )
                )
            } catch (_: AssertionError) {
                rejected = true
            }
            assertTrue("故意反例：缺少笔记草稿时必须拒绝", rejected)

            println(
                "RELEASE228_VERIFY case=$caseId task=1/1 noteDraft=1/1 bookmark=1/1 quizBinding=1/1 quizDraft=1/1 attempt=1/1 negative=1/1"
            )
        } finally {
            db.close()
        }
    }

    private fun assertRetained(e: Release228Expected, s: StudySnapshot) {
        val task = s.tasks.firstOrNull { it.id == e.taskId }
        assertNotNull("升级后任务不见了：${e.taskId}", task)
        assertEquals("任务标题变了", e.taskTitle, task!!.title)
        assertEquals("任务笔记变了", e.taskNote, task.note)
        assertEquals("任务日期变了", e.taskDate, task.date)

        val noteDraft = s.versions.firstOrNull { it.id == e.noteDraftVersionId }
        assertNotNull("升级后笔记草稿不见了", noteDraft)
        assertEquals("笔记草稿内容变了", e.noteDraftDescription, noteDraft!!.description)

        val bookmark = s.versions.firstOrNull { it.id == e.bookmarkVersionId }
        assertNotNull("升级后书签不见了", bookmark)
        assertEquals("书签内容变了", e.bookmarkDescription, bookmark!!.description)

        val binding = s.versions.firstOrNull { it.id == e.quizBindingVersionId }
        assertNotNull("升级后小测绑定不见了", binding)
        assertEquals("小测绑定内容变了", e.quizBindingDescription, binding!!.description)

        val quizDraft = s.versions.firstOrNull { it.id == e.quizDraftVersionId }
        assertNotNull("升级后试卷草稿不见了", quizDraft)
        assertEquals("试卷草稿内容变了", e.quizDraftDescription, quizDraft!!.description)

        val attempt = s.attempts.firstOrNull { it.id == e.attemptId }
        assertNotNull("升级后小测成绩不见了", attempt)
        assertEquals("小测成绩变了", e.attemptAccuracy, attempt!!.accuracy)
    }
}
