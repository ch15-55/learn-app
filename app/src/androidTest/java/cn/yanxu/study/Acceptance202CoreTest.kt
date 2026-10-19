package cn.yanxu.study

import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.time.LocalDate

class Acceptance202CoreTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    @Before fun fixture() = runBlocking(Dispatchers.IO) {
        assertEquals("yanxu-independent1717-delivery", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.database.clearAllTables()
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true), s.goal)
        val node = s.nodes.first()
        val task = LearningTask("audit202-core", node.id, LocalDate.now().toString(), "audit202 core", 15)
        repo.dao.putTasks(listOf(task))
        repo.dao.putWrong(listOf(WrongQuestion("audit202-wrong", task.id, node.id, null, "unclassified", "audit202 statement", "", LocalDate.now().toString())))
        repo.putRecord("wrong-meta:audit202-wrong", WrongMeta("audit202-wrong", task.id, node.id, "manual", "audit202 statement"))
    }
    @Test fun distinctCorrectReviewsArchiveAndExcludeRandomThenUndo() = runBlocking(Dispatchers.IO) {
        repo.saveWrongRule(WrongRuleSettings(autoArchive = true, confirmedAt = 1))
        val now = System.currentTimeMillis()
        repeat(2) { i -> repo.recordWrongEvent("audit202-wrong", true, attemptKey = "attempt-$i", at = now - 3000 + i, date = LocalDate.now().minusDays(2L - i).toString()) }
        repo.recordWrongEvent("audit202-wrong", true, attemptKey = "attempt-0")
        assertFalse("Duplicate attempt cannot earn mastery", repo.snapshot().wrong.single().resolved)
        repo.recordWrongEvent("audit202-wrong", true, attemptKey = "attempt-2", at = now, date = LocalDate.now().toString())
        val mastered = repo.snapshot()
        assertTrue(mastered.wrong.single().resolved)
        assertTrue(mastered.wrongPool().isEmpty())
        assertFalse(repo.gson.toJson(mastered.pickWrong(WrongFilter(), 5)).contains("audit202-wrong"))
        repo.setWrongArchived("audit202-wrong", false)
        assertFalse(repo.snapshot().wrong.single().resolved)
        repo.recordWrongEvent("audit202-wrong", true, attemptKey = "after-undo", at = System.currentTimeMillis() + 1)
        assertFalse("Old streak cannot immediately rearchive an undone question", repo.snapshot().wrong.single().resolved)
    }
    @Test fun hintAndSelfReportCannotSilentlyEarnObjectiveMastery() = runBlocking(Dispatchers.IO) {
        repo.saveWrongRule(WrongRuleSettings(autoArchive = true, confirmedAt = 1))
        repeat(3) { i -> repo.recordWrongEvent("audit202-wrong", true, source = "self", attemptKey = "self-$i", date = LocalDate.now().minusDays(i.toLong()).toString()) }
        assertFalse(repo.snapshot().wrong.single().resolved)
        repeat(3) { i -> repo.recordWrongEvent("audit202-wrong", true, usedHint = true, attemptKey = "hint-$i", date = LocalDate.now().minusDays(i.toLong()).toString()) }
        assertFalse(repo.snapshot().wrong.single().resolved)
    }
    @Test fun aiClassificationSuggestionsRemainAvailableForUserConfirmation() = runBlocking(Dispatchers.IO) {
        val before = repo.snapshot().wrongMeta("audit202-wrong")!!
        val state = AiRequestState(before.wrongId, revision = before.aiRevision, fingerprint = statementFingerprint(before.statement, emptyList(), before.aiRevision))
        val analysis = AiWrongAnalysis("issue", "basis", suggestedBaseDifficulty = 4, suggestedPersonalDifficulty = 5, suggestedMethod = "audit202-unique-method", confidence = 0.95)
        assertTrue(repo.applyAiAnalysis(before.wrongId, state, analysis))
        val stored = repo.snapshot()
        assertTrue("AI parsed a method/difficulty suggestion but discarded it instead of retaining an editable suggestion",
            repo.gson.toJson(stored.versions).contains("audit202-unique-method"))
    }
}
