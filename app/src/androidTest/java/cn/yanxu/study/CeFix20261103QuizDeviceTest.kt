package cn.yanxu.study

import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.TaskScopes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** Production binding evidence. Frozen denominator: build/reliability-20261031/quiz-scope.json.
 * Never joins the static projection to manufacture a successful production binding. Every result
 * comes from Repository.bindScheduledQuizzes -> Room -> taskQuiz, including real misses.
 * Pass -e ceRun C0-api33-001 (unique per invocation); databases and JSON remain on the owned device.
 */
@RunWith(AndroidJUnit4::class)
class CeFix20261103QuizDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val runId = (InstrumentationRegistry.getArguments().getString("ceRun")
        ?: "unlabelled-${System.currentTimeMillis()}").also { require(it.matches(Regex("[A-Za-z0-9_-]+"))) }
    private val frozen = listOf(
        "english-129#0", "english-134#0", "weekend-freertos#0#0", "weekend-mcu#0#0", "weekend-stm32#0#0",
        "english-129#0#1", "english-135#0", "weekend-agent#0#0", "weekend-compiler#0#0", "weekend-database#0#0",
        "english-129#0#2", "english-136#0", "math-001#0", "math-001#0#1", "english-129#0#3", "english-137#0",
        "math-001#0#2", "math-002#0", "math-002#0#1", "math-003#0", "math-003#0#1", "cs-081#0", "cs-097#0",
        "cs-108#0", "cs-118#0", "cs-118#1", "english-129#0#4", "english-138#0", "english-129#0#5",
        "english-139#0", "math-004#0", "math-004#0#1", "math-005#0", "math-005#0#1", "math-006#0",
        "english-129#0#6", "english-140#0", "math-006#0#1", "math-007#0", "math-008#0", "math-008#0#1", "math-057#0"
    ).map { "h6:$it" }.toSet()

    private fun write(name: String, value: Any) {
        val file = File(app.getExternalFilesDir(null), "ce-fix-20261103/quiz/$runId/$name.json")
        check(!file.exists()) { "Do not overwrite frozen evidence: $file; use a new ceRun" }
        file.parentFile!!.mkdirs()
        file.writeText(app.repository.gson.toJson(value), Charsets.UTF_8)
        println("CE_QUIZ_EVIDENCE ${file.absolutePath}")
    }

    private fun open(name: String) = Room.databaseBuilder(app, StudyDatabase::class.java, name).build()

    private suspend fun generate(repo: Repository): List<LearningTask> {
        repo.initialize(false)
        val s = repo.snapshot()
        repo.dao.put(s.profile.copy(onboarded = true, startDate = "2026-10-31",
            politicsStart = "2099-01-01", semesterStart = "2026-09-07"))
        repo.dao.clearAvailability()
        repo.dao.putAvailability(AvailabilityTemplate.defaults())
        val from = LocalDate.of(2026, 10, 31)
        repo.planFoundation(from, from.minusDays(1).atTime(8, 0))
        return repo.snapshot().tasks.filter { it.date >= "2026-10-31" && it.date <= "2026-11-06" }.sortedBy { it.id }
    }

    /** This checker has no dependence on legalPaper/taskQuiz's implementation. */
    private fun completeErrors(row: Map<String, Any?>): List<String> = buildList {
        if (row["questionCount"] != 5) add("missing_five")
        if (row["uniqueQuestionCount"] != 5) add("duplicate_or_missing_question")
        if (row["bindingUnit"] == null || row["bindingUnit"] != row["scopeUnit"]) add("wrong_scope")
        if (row["stale"] != false) add("stale")
        if (row["sourceMatches"] != true) add("wrong_source")
        if (row["coversCurrent"] != true) add("not_current")
        if (row["structureValid"] != true) add("invalid_question")
        if (row["bindingViewEqual"] != true) add("view_binding_mismatch")
    }

    private fun row(repo: Repository, s: StudySnapshot, task: LearningTask): Map<String, Any?> {
        val scope = TaskScopes.of(s, task)
        val binding = s.record<TaskQuizBinding>("task-quiz:${task.id}")
        val view = taskQuiz(s, task)
        val dynamic = binding?.assessmentId?.startsWith("vocab:") == true
        val sourceMatches = if (dynamic) {
            val known = s.progress(task.nodeId).wordPairs().flatMap { listOf(it.first, it.second) }.toSet()
            binding!!.assessmentId == "vocab:${task.id}" && binding.questions.all { q ->
                q.answers.isNotEmpty() && q.answers.all { i -> q.options.getOrNull(i) in known }
            }
        } else binding != null && repo.horizonQuizzes.papers.any { p ->
            p.assessmentId == binding.assessmentId && p.unitId == scope?.unitId && p.nodeId == task.nodeId &&
                p.questions.map { it.id } == binding.questions.map { it.id } &&
                p.questions.map { it.prompt } == binding.questions.map { it.prompt }
        }
        val value = linkedMapOf<String, Any?>(
            "task" to task, "scope" to scope, "binding" to binding, "view" to view,
            "sourcePaper" to if (dynamic || binding == null) null else repo.horizonQuizzes.papers.firstOrNull {
                it.assessmentId == binding.assessmentId && it.unitId == scope?.unitId && it.nodeId == task.nodeId },
            "knownWordPairs" to s.progress(task.nodeId).wordPairs().map { mapOf("word" to it.first, "meaning" to it.second) },
            "taskId" to task.id, "nodeId" to task.nodeId, "date" to task.date, "kind" to task.kind,
            "scopeUnit" to scope?.unitId, "bindingUnit" to binding?.unitId,
            "assessmentId" to binding?.assessmentId, "fingerprint" to binding?.fingerprint,
            "source" to if (binding == null) "none" else if (dynamic) "recorded-vocabulary" else "asset-catalog",
            "sourceMatches" to sourceMatches, "questionCount" to view.questions.size,
            "uniqueQuestionCount" to view.questions.map { it.id }.distinct().size,
            "questionIds" to view.questions.map { it.id }, "stale" to view.stale,
            "coversCurrent" to (view.questions.isNotEmpty() && view.questions.all { it.coversCurrent == true }),
            "structureValid" to (view.questions.isNotEmpty() && view.questions.all { q -> runCatching { q.validate() }.isSuccess }),
            "bindingViewEqual" to (binding != null && binding.questions == view.questions),
            "reason" to view.reason, "message" to view.message,
            "miss" to s.record<QuizMiss>("quiz-miss:${task.id}")
        )
        value["errors"] = completeErrors(value)
        value["valid"] = completeErrors(value).isEmpty()
        return value
    }

    @Test fun checkerRejectsMissingWrongScopeAndMissingSource() {
        val good = mapOf<String, Any?>("questionCount" to 5, "uniqueQuestionCount" to 5,
            "bindingUnit" to "math-008#0", "scopeUnit" to "math-008#0", "stale" to false,
            "sourceMatches" to true, "coversCurrent" to true, "structureValid" to true, "bindingViewEqual" to true)
        val checks = listOf(
            "positive" to completeErrors(good).isEmpty(),
            "deliberate_missing_paper" to completeErrors(good + ("questionCount" to 0)).isNotEmpty(),
            "deliberate_wrong_binding" to completeErrors(good + ("bindingUnit" to "cs-081#0")).isNotEmpty(),
            "missing_source_field" to completeErrors(good - "sourceMatches").isNotEmpty()
        )
        write("checker-self-test", mapOf("expected" to 4, "read" to checks.size, "omitted" to 0, "checks" to checks))
        assertTrue("checker must reject counterexamples and missing fields", checks.all { it.second })
    }

    @Test fun freshFrozen42BindsEveryTaskThroughProductionAndReadsBack() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val dbName = "ce-quiz-fresh-$runId.db"
        check(!app.getDatabasePath(dbName).exists()) { "Use a new ceRun; preserve prior database" }
        var db = open(dbName)
        var repo = Repository(app, db)
        try {
            val tasks = generate(repo)
            val generatedIds = tasks.map { it.id }.toSet()
            // planFoundation binds as part of its production path. Remove only this fixture's
            // binding/miss rows to exercise a truly unbound existing plan through the same binder.
            tasks.forEach { repo.dao.deleteVersion("task-quiz:${it.id}"); repo.dao.deleteVersion("quiz-miss:${it.id}") }
            val initiallyBound = repo.snapshot().versions.count { it.id.startsWith("task-quiz:") && it.id.removePrefix("task-quiz:") in frozen }
            repo.bindScheduledQuizzes(tasks)
            val before = repo.snapshot()
            val rows = tasks.map { row(repo, before, it) }
            val bindings = tasks.associate { it.id to before.record<TaskQuizBinding>("task-quiz:${it.id}") }
            db.close()
            db = open(dbName); repo = Repository(app, db)
            val after = repo.snapshot()
            val readback = tasks.map { t -> mapOf("taskId" to t.id,
                "taskRead" to after.tasks.firstOrNull { it.id == t.id },
                "bindingRead" to after.record<TaskQuizBinding>("task-quiz:${t.id}"), "viewRead" to taskQuiz(after, t),
                "taskEqual" to (after.tasks.firstOrNull { it.id == t.id } == t),
                "bindingEqual" to (bindings[t.id] == after.record<TaskQuizBinding>("task-quiz:${t.id}")),
                "viewEqual" to (taskQuiz(before, t) == taskQuiz(after, t))) }
            val missing = frozen - generatedIds
            val extra = generatedIds - frozen
            val invalid = rows.filter { it["valid"] != true }
            write("fresh-42", mapOf("runId" to runId, "sdk" to Build.VERSION.SDK_INT,
                "expected" to frozen.size, "read" to rows.size, "omittedIds" to missing, "extraIds" to extra,
                "initiallyBound" to initiallyBound, "ready" to (rows.size - invalid.size), "missingOrInvalid" to invalid.size,
                "tasks" to rows, "readback" to readback, "dbName" to dbName))
            assertEquals("frozen denominator must remain 42", 42, frozen.size)
            assertTrue("missing=$missing extra=$extra", missing.isEmpty() && extra.isEmpty())
            assertEquals("fresh fixture must contain no prebound task", 0, initiallyBound)
            assertTrue("persistent task/binding/view identity", readback.all { it["taskEqual"] == true && it["bindingEqual"] == true && it["viewEqual"] == true })
            // Deliberately fails if production leaves six vocabulary tasks unbound. JSON and DB
            // are written first and retained; honest miss messages never count as five questions.
            assertTrue("Every frozen task requires its own five questions; failures=${invalid.map { it["taskId"] to it["reason"] }}", invalid.isEmpty())
        } finally { db.close() }
    }

    @Test fun existingLegalDynamicAndRejectedBoundaryBindings() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val dbName = "ce-quiz-boundary-$runId.db"
        check(!app.getDatabasePath(dbName).exists()) { "Use a new ceRun; preserve prior database" }
        val db = open(dbName); val repo = Repository(app, db)
        val results = mutableListOf<Map<String, Any?>>()
        fun record(id: String, ok: Boolean, detail: Any) { results += mapOf("id" to id, "passed" to ok, "detail" to detail) }
        try {
            val tasks = generate(repo)
            val task = tasks.first { it.id == "h6:math-008#0" }
            val original = repo.snapshot().record<TaskQuizBinding>("task-quiz:${task.id}")!!
            repo.bindScheduledQuizzes(listOf(task))
            record("legal-existing-preserved", original == repo.snapshot().record<TaskQuizBinding>("task-quiz:${task.id}"),
                mapOf("beforeBinding" to original, "after" to row(repo, repo.snapshot(), task)))
            repo.putRecord("task-quiz:${task.id}", original.copy(questions = original.questions.take(4)))
            val incompleteBefore = repo.snapshot().record<TaskQuizBinding>("task-quiz:${task.id}")
            val truncated = taskQuiz(repo.snapshot(), task)
            repo.bindScheduledQuizzes(listOf(task))
            val repaired = row(repo, repo.snapshot(), task)
            record("incomplete-old-rejected-and-rebound", truncated.questions.isEmpty() && truncated.stale && repaired["valid"] == true,
                mapOf("beforeBinding" to incompleteBefore, "rejectedView" to truncated, "after" to repaired))
            val wrong = original.copy(unitId = "cs-081#0")
            repo.putRecord("task-quiz:${task.id}", wrong)
            repo.bindScheduledQuizzes(listOf(task))
            val wrongView = taskQuiz(repo.snapshot(), task)
            record("wrong-unit-preserved-but-never-presented", wrongView.questions.isEmpty() && wrongView.stale &&
                repo.snapshot().record<TaskQuizBinding>("task-quiz:${task.id}") == wrong, row(repo, repo.snapshot(), task))
            repo.putRecord("task-quiz:${task.id}", original.copy(fingerprint = "ce-stale", scopeIdentity = null))
            val stale = taskQuiz(repo.snapshot(), task)
            record("stale-fingerprint-never-presented", stale.stale && stale.questions.isEmpty(), row(repo, repo.snapshot(), task))

            val vocab = LearningTask("ce:vocab", "english-129", LocalDate.now().toString(), "合成已记录词复习", 30, "复习",
                customSource = "学习线：english-vocabulary\n单元：english-129#practice#999\n小节：词汇练习\n目标：只复习已记录词")
            repo.dao.putTasks(listOf(vocab))
            repo.putRecord("book-progress:english-129", BookProgress("english-129", vocabulary = "alpha=第一\nbeta=第二\ngamma=第三\ndelta=第四\nepsilon=第五"))
            repo.bindScheduledQuizzes(listOf(vocab))
            val dynamic = row(repo, repo.snapshot(), vocab)
            record("recorded-vocabulary-five", dynamic["valid"] == true && dynamic["source"] == "recorded-vocabulary", dynamic)
            repo.dao.deleteVersion("task-quiz:${vocab.id}")
            repo.putRecord("book-progress:english-129", BookProgress("english-129", vocabulary = "alpha=第一"))
            repo.bindScheduledQuizzes(listOf(vocab))
            val short = row(repo, repo.snapshot(), vocab)
            record("one-recorded-word-still-only-tests-known-word", short["valid"] == true && short["source"] == "recorded-vocabulary", short)
            repo.dao.deleteVersion("task-quiz:${vocab.id}")
            repo.putRecord("book-progress:english-129", BookProgress("english-129", vocabulary = "not-a-word-pair"))
            repo.bindScheduledQuizzes(listOf(vocab))
            val empty = taskQuiz(repo.snapshot(), vocab)
            record("no-valid-word-pairs-rejected", empty.questions.isEmpty() && empty.reason == QuizMiss.VOCAB_WAITING, row(repo, repo.snapshot(), vocab))
            val future = vocab.copy(id = "ce:vocab-future", date = LocalDate.now().plusDays(1).toString())
            repo.dao.putTasks(listOf(future))
            repo.putRecord("book-progress:english-129", BookProgress("english-129", vocabulary = "alpha=第一"))
            repo.bindScheduledQuizzes(listOf(future))
            record("future-vocab-does-not-reuse-current-batch", taskQuiz(repo.snapshot(), future).questions.isEmpty() &&
                taskQuiz(repo.snapshot(), future).reason == QuizMiss.VOCAB_WAITING, row(repo, repo.snapshot(), future))
            val missing = task.copy(id = "ce:true-missing", customSource = task.customSource.lineSequence().map {
                if (it.startsWith("单元：")) "单元：math-008#999#9" else it
            }.joinToString("\n"))
            repo.dao.putTasks(listOf(missing)); repo.bindScheduledQuizzes(listOf(missing))
            val noPaper = taskQuiz(repo.snapshot(), missing)
            record("true-missing-no-generic-fallback", noPaper.questions.isEmpty() && noPaper.reason == QuizMiss.NO_PAPER, row(repo, repo.snapshot(), missing))
            write("boundaries", mapOf("runId" to runId, "sdk" to Build.VERSION.SDK_INT, "evaluationDate" to LocalDate.now().toString(),
                "expected" to 9, "read" to results.size, "omitted" to (9 - results.size), "results" to results, "dbName" to dbName))
            assertEquals(9, results.size)
            assertTrue("boundary failure: ${results.filter { it["passed"] != true }}", results.all { it["passed"] == true })
        } finally { db.close() }
    }
}
