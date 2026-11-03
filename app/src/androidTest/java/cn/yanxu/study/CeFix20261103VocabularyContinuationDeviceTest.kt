package cn.yanxu.study

import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.TaskScopes
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real planFoundation/binder output. This does not redefine fresh-42 readiness as success. */
@RunWith(AndroidJUnit4::class)
class CeFix20261103VocabularyContinuationDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val arguments get() = InstrumentationRegistry.getArguments()
    private val today get() = LocalDate.now()
    private val evaluationDate get() = LocalDate.parse(arguments.getString("evaluationDate") ?: "2026-11-03")
    private val currentTaskId get() = (arguments.getString("currentTaskId") ?: "h6:english-129#0#3").also {
        require(it.matches(Regex("h6:english-129#0#[1-6]"))) { "currentTaskId必须是冻结42中的词义回忆后续步#1..#6" }
    }
    private val words = "abandon=放弃\nbenefit=益处\ncontext=语境\nderive=推导\nevidence=证据"

    private data class Fixture(val repo: Repository, val tasks: List<LearningTask>)

    private fun runId(): String = (arguments.getString("runId") ?: arguments.getString("ceRun")).orEmpty().also {
        require(it.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "必须提供唯一runId（或ceRun），不覆盖旧证据" }
    }

    private fun output(name: String, value: Any) {
        val file = File(app.filesDir, "ce-fix-20261103/${runId()}/vocabulary-continuation/$name.json")
        check(!file.exists()) { "不覆盖原结果 $file；使用新runId" }
        file.parentFile!!.mkdirs()
        file.writeText(app.repository.gson.toJson(value), Charsets.UTF_8)
        println("CE_VOCAB_EVIDENCE ${file.absolutePath}")
    }

    private fun open(name: String) = Room.databaseBuilder(app, StudyDatabase::class.java, name).build()

    private suspend fun generate(repo: Repository): Fixture {
        repo.initialize(false)
        val s = repo.snapshot()
        repo.dao.put(s.profile.copy(onboarded = true, startDate = "2026-10-31",
            politicsStart = "2099-01-01", semesterStart = "2026-09-07"))
        repo.dao.clearAvailability()
        repo.dao.putAvailability(AvailabilityTemplate.defaults())
        val from = LocalDate.of(2026, 10, 31)
        repo.planFoundation(from, from.minusDays(1).atTime(8, 0))
        val tasks = repo.snapshot().tasks.filter { it.date in "2026-10-31".."2026-11-06" }.sortedBy { it.id }
        return Fixture(repo, tasks)
    }

    private suspend fun saveKnownWords(repo: Repository) {
        val progress = repo.snapshot().progress("english-129").copy(vocabulary = words,
            passage = "Evidence helps us derive a conclusion in context.")
        require(progress.wordPairs().size == 5)
        repo.putRecord("book-progress:english-129", progress)
        // This is explicit synthetic learner input. No mastery/completion/old study date is invented.
    }

    private fun row(repo: Repository, s: StudySnapshot, task: LearningTask): Map<String, Any?> {
        val scope = TaskScopes.of(s, task)
        val binding = s.record<TaskQuizBinding>("task-quiz:${task.id}")
        val view = taskQuiz(s, task)
        val pairs = s.progress(task.nodeId).wordPairs()
        val known = pairs.flatMap { listOf(it.first, it.second) }.toSet()
        val dynamic = binding?.assessmentId == "vocab:${task.id}"
        val catalog = binding?.let { b -> repo.horizonQuizzes.papers.firstOrNull {
            it.assessmentId == b.assessmentId && it.unitId == scope?.unitId && it.nodeId == task.nodeId
        } }
        return linkedMapOf(
            "task" to task, "scope" to scope, "binding" to binding, "view" to view,
            "source" to if (binding == null) "none" else if (dynamic) "recorded-vocabulary" else if (catalog != null) "asset-catalog" else "unknown",
            "catalogPaper" to catalog,
            "recordedProgress" to s.progress(task.nodeId),
            "recordedWordPairs" to pairs.map { mapOf("word" to it.first, "meaning" to it.second) },
            "questionCount" to view.questions.size,
            "fiveUnique" to (view.questions.size == 5 && view.questions.map { it.id }.distinct().size == 5),
            "scopeMatches" to (scope != null && binding?.unitId == scope.unitId),
            "bindingViewEqual" to (binding != null && binding.questions == view.questions),
            "structureValid" to (view.questions.isNotEmpty() && view.questions.all { runCatching { it.validate() }.isSuccess }),
            "coversCurrent" to (view.questions.isNotEmpty() && view.questions.all { it.coversCurrent == true }),
            "dynamicCorrectAnswersRecorded" to (dynamic && view.questions.isNotEmpty() && view.questions.all { q ->
                q.answers.isNotEmpty() && q.answers.all { q.options.getOrNull(it) in known }
            }),
            "miss" to s.record<QuizMiss>("quiz-miss:${task.id}")
        )
    }

    private suspend fun scenario(name: String, body: suspend (String, Repository) -> Unit) {
        DeviceGuard.requireOwnedEmulator()
        val id = runId()
        val dbName = "ce-vocab-$id-$name.db"
        check(!app.getDatabasePath(dbName).exists()) { "已有同名数据库，使用新runId保留现场" }
        val db = open(dbName)
        val outcome = linkedMapOf<String, Any?>("caseId" to name, "runId" to id, "sdk" to Build.VERSION.SDK_INT,
            "model" to Build.MODEL, "ownedAvd" to arguments.getString("ownedAvd"), "evaluationDate" to today.toString(),
            "requestedEvaluationDate" to evaluationDate.toString(), "requestedCurrentTaskId" to currentTaskId,
            "dbName" to dbName, "syntheticLearnerRecord" to true, "passed" to false)
        try {
            require(today == evaluationDate) { "实际日期${today}不同于登记日期${evaluationDate}；日期漂移属夹具条件错误，不可伪造已学" }
            body(dbName, Repository(app, db))
            outcome["passed"] = true
        } catch (t: Throwable) {
            outcome["errorType"] = t.javaClass.name
            outcome["error"] = t.toString()
            outcome["stack"] = t.stackTraceToString()
            throw t
        } finally {
            output("$name-outcome", outcome)
            db.close() // Retain isolated DB and all observations, including the expected C0 failure.
        }
    }

    @Test fun recordedTodayFoundationContinuationBindsFiveAndReadsBack() = runBlocking(Dispatchers.IO) {
        scenario("VC01") { dbName, repo ->
            val fixture = generate(repo)
            val task = fixture.tasks.first { it.id == currentTaskId }
            assertEquals("必须使用生产42计划中的当天任务", today.toString(), task.date)
            assertEquals("登记日期必须同时等于生产任务与实际系统日期", evaluationDate.toString(), task.date)
            val before = row(repo, repo.snapshot(), task)
            saveKnownWords(repo)
            // No direct bindTaskQuiz, static paper injection or fake historical study is used.
            repo.bindScheduledQuizzes(listOf(task))
            val after = row(repo, repo.snapshot(), task)
            // Independent Room connection; the production repository write must be visible on disk.
            val readDb = open(dbName)
            val readRepo = Repository(app, readDb)
            val saved = try { row(readRepo, readRepo.snapshot(), task) } finally { readDb.close() }
            output("VC01-actual", linkedMapOf("expectedGenerated" to 42, "generatedRead" to fixture.tasks.size,
                "generatedIds" to fixture.tasks.map { it.id }, "evaluationDate" to today.toString(),
                "requestedEvaluationDate" to evaluationDate.toString(), "requestedCurrentTaskId" to currentTaskId,
                "knowledgeInput" to mapOf("source" to "explicit-synthetic-learner-record", "words" to words,
                    "recordedBeforeBinding" to true, "fabricatedMastery" to false),
                "before" to before, "after" to after, "roomReadback" to saved))
            // Raw observations are frozen before strict assertions; C0 is expected to expose no_paper.
            assertEquals("生产分母必须仍为42", 42, fixture.tasks.size)
            assertEquals("当前任务录入真实合成词后必须五题，等待/缺卷不算通过", 5, after["questionCount"])
            assertEquals("必须来自记录词表，不能用静态卷冒充", "recorded-vocabulary", after["source"])
            listOf("fiveUnique", "scopeMatches", "bindingViewEqual", "structureValid", "coversCurrent", "dynamicCorrectAnswersRecorded").forEach {
                assertEquals("合法动态配卷要求$it", true, after[it])
            }
            assertEquals("Room任务/范围/绑定/题面必须完整读回", after, saved)
        }
    }

    @Test fun conceptFutureEmptyUnknownAndExistingBindingsKeepTheirBoundaries() = runBlocking(Dispatchers.IO) {
        scenario("VC02") { _, repo ->
            val fixture = generate(repo)
            val root = fixture.tasks.first { it.id == "h6:english-129#0" }
            val current = fixture.tasks.first { it.id == "h6:english-129#0#3" }
            val future = fixture.tasks.first { it.id == "h6:english-129#0#4" }
            val checks = mutableListOf<Map<String, Any?>>()
            fun record(id: String, passed: Boolean, detail: Any?) { checks += mapOf("id" to id, "passed" to passed, "detail" to detail) }
            val rootBefore = repo.snapshot().record<TaskQuizBinding>("task-quiz:${root.id}")!!
            repo.putRecord("book-progress:english-129", repo.snapshot().progress("english-129").copy(vocabulary = "", passage = ""))
            repo.bindScheduledQuizzes(listOf(current))
            val empty = row(repo, repo.snapshot(), current)
            val emptyView = taskQuiz(repo.snapshot(), current)
            record("empty-word-list-never-creates-five", emptyView.questions.isEmpty() &&
                emptyView.reason.isNotBlank() && repo.snapshot().record<TaskQuizBinding>("task-quiz:${current.id}") == null, empty)
            saveKnownWords(repo)
            repo.bindScheduledQuizzes(listOf(root, future))
            val rootAfter = repo.snapshot().record<TaskQuizBinding>("task-quiz:${root.id}")
            val rootRow = row(repo, repo.snapshot(), root)
            record("first-concept-step-keeps-its-catalog-paper", rootRow["source"] == "asset-catalog" && rootAfter != null &&
                rootAfter.assessmentId == rootBefore.assessmentId && rootAfter.questions == rootBefore.questions &&
                rootRow["questionCount"] == 5, mapOf("before" to rootBefore, "after" to rootRow))
            val futureView = taskQuiz(repo.snapshot(), future)
            record("future-does-not-reuse-current-word-batch", future.date > today.toString() && futureView.questions.isEmpty() &&
                futureView.reason.isNotBlank() && repo.snapshot().record<TaskQuizBinding>("task-quiz:${future.id}") == null,
                row(repo, repo.snapshot(), future))
            val unknown = current.copy(id = "ce-vc-unknown", kind = "自定义补测", customSource =
                "单元：english-129#unknown#999\n学习线：unknown-vocabulary\n小节：范围未核实\n目标：不推断学习范围")
            repo.dao.putTasks(listOf(unknown))
            repo.bindScheduledQuizzes(listOf(unknown))
            val unknownView = taskQuiz(repo.snapshot(), unknown)
            record("unknown-scope-does-not-gain-invented-paper", unknownView.questions.isEmpty() && unknownView.reason.isNotBlank(),
                row(repo, repo.snapshot(), unknown))

            // Build an actually legal existing dynamic binding through production, not manual paper injection.
            val review = LearningTask("ce-vc-existing", "english-129", today.toString(), "合成已记录词复习", 30, "复习",
                customSource = "学习线：english-vocabulary\n单元：english-129#practice#991\n小节：词汇练习\n目标：只复习已记录词")
            repo.dao.putTasks(listOf(review))
            repo.bindScheduledQuizzes(listOf(review))
            val old = repo.snapshot().record<TaskQuizBinding>("task-quiz:${review.id}")
            val draft = QuizDraft(active = true, questions = old?.questions.orEmpty(), sessionId = "vc-existing-draft")
            repo.putRecord("quiz-draft:${review.id}", draft)
            repo.bindScheduledQuizzes(listOf(review))
            val snap = repo.snapshot()
            record("legal-existing-dynamic-binding-and-draft-unchanged", old != null && old.questions.size == 5 &&
                old.assessmentId == "vocab:${review.id}" && old == snap.record<TaskQuizBinding>("task-quiz:${review.id}") &&
                draft == snap.record<QuizDraft>("quiz-draft:${review.id}"),
                mapOf("before" to old, "draftBefore" to draft, "after" to row(repo, snap, review), "draftAfter" to snap.record<QuizDraft>("quiz-draft:${review.id}")))
            val stableRoot = snap.record<TaskQuizBinding>("task-quiz:${root.id}")
            repo.bindScheduledQuizzes(listOf(root))
            record("legal-existing-catalog-binding-unchanged-on-repeat", stableRoot != null &&
                stableRoot == repo.snapshot().record<TaskQuizBinding>("task-quiz:${root.id}"),
                mapOf("before" to stableRoot, "after" to row(repo, repo.snapshot(), root)))
            output("VC02-actual", mapOf("expected" to 6, "read" to checks.size, "omitted" to (6 - checks.size),
                "generatedExpected" to 42, "generatedRead" to fixture.tasks.size,
                "evaluationDate" to today.toString(), "knowledgeInput" to words, "checks" to checks))
            assertEquals(42, fixture.tasks.size)
            assertEquals(6, checks.size)
            assertTrue("边界失败：${checks.filter { it["passed"] != true }.map { it["id"] }}", checks.all { it["passed"] == true })
        }
    }
}
