package cn.yanxu.study.engine

import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.holdsVocabularySlot
import cn.yanxu.study.data.isRecordedVocabularyTask
import cn.yanxu.study.data.isRootVocabularyLesson
import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.TaskQuizBinding
import cn.yanxu.study.data.quizScopeFingerprint
import cn.yanxu.study.data.quizScopeIdentity
import cn.yanxu.study.data.sameScopeIdentity
import cn.yanxu.study.data.stableQuizScope
import cn.yanxu.study.data.stableQuizIdentityScope
import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * New counterexamples for the narrowly scoped repair; old evidence tests stay unchanged.
 * Expected contract: explicit foundation recall steps use only today's actual recorded batch.
 * Existing review/legacy slots retain their historical <= today date semantics.
 */
class CeFix20261103VocabularyRuleTest {
    private val day = LocalDate.now()
    private val recall = "遮住释义回忆刚选的词，只标记没记住的词，不另背一整单元。 最后用4分钟逐项解释已选答案。"

    private fun task(
        date: LocalDate = day,
        id: String = "ce-vocab-continuation",
        node: String = "english-129",
        kind: String = "基础",
        line: String? = "english-vocabulary",
        unit: String? = "english-129#0#3",
        practice: String = recall,
        section: String = "词汇摸底与词根",
        objective: String = "主动回忆、词性和语境义"
    ) = LearningTask(
        id, node, date.toString(), "合成词汇边界", 30, kind,
        customSource = buildString {
            appendLine("书籍：合成材料，不宣称真实教材已学")
            if (line != null) appendLine("学习线：$line")
            if (unit != null) appendLine("单元：$unit")
            appendLine("小节：$section")
            appendLine("目标：$objective")
            appendLine("今天只做：$practice")
        }
    )

    @Test fun explicitFoundationRecallContinuationTodayUsesRecordedVocabularySlot() {
        val current = task()
        assertTrue(holdsVocabularySlot(current))
        assertTrue(isRecordedVocabularyTask(current))
        assertFalse("词根小节名不能覆盖实际的后续词义回忆语义", isRootVocabularyLesson(current))
    }

    @Test fun newFoundationContinuationNeverTreatsCurrentBatchAsYesterdayOrTomorrow() {
        val previous = task(date = day.minusDays(1))
        val future = task(date = day.plusDays(1))
        assertTrue("日期门槛不能把实际词义练习改成概念课", holdsVocabularySlot(previous))
        assertTrue(holdsVocabularySlot(future))
        assertFalse("节点当前词表不证明昨天那一批词", isRecordedVocabularyTask(previous))
        assertFalse("节点当前词表不证明未来那一批词", isRecordedVocabularyTask(future))
    }

    @Test fun firstConceptStepNeverBecomesDynamicVocabularyEvenWithSameNodeAndGoal() {
        val first = task(id = "h6:english-129#0", unit = "english-129#0",
            practice = "这一步只核对讲解里的定义，不做本节习题。习题留到下一步。")
        assertFalse(holdsVocabularySlot(first))
        assertFalse(isRecordedVocabularyTask(first))
        assertTrue(isRootVocabularyLesson(first))
        // Step zero remains a concept step even if an inconsistent fixture copies the recall text.
        assertFalse(holdsVocabularySlot(first.copy(customSource = first.customSource.replace(
            "这一步只核对讲解里的定义，不做本节习题。习题留到下一步。", recall))))
    }

    @Test fun nonRecallFoundationStepStillTestsItsOwnRootConcept() {
        val concept = task(practice = "辨认词根和前后缀，并解释构词定义，不做词义回忆。")
        assertFalse(holdsVocabularySlot(concept))
        assertFalse(isRecordedVocabularyTask(concept))
        assertTrue(isRootVocabularyLesson(concept))
    }

    @Test fun absentMalformedOrCrossNodeUnitCannotClaimAFoundationRecallScope() {
        val missing = task(id = "ce-no-declared-scope", unit = null)
        val malformed = task(unit = "english-129#unknown#x")
        val crossNode = task(unit = "cs-081#0#3")
        listOf(missing, malformed, crossNode).forEach {
            assertFalse("必须有本节点、可解析的后续步身份: ${it.customSource}", holdsVocabularySlot(it))
            assertFalse(isRecordedVocabularyTask(it))
        }
        // A declared unit can also come from a genuine h6 identity, per the existing TaskScopes API.
        val declaredById = task(id = "h6:english-129#0#3", unit = null)
        assertTrue(holdsVocabularySlot(declaredById))
        assertTrue(isRecordedVocabularyTask(declaredById))
    }

    @Test fun otherNodeOrTrackDoesNotBorrowEnglish129RecallException() {
        val otherNode = task(node = "english-134", unit = "english-134#0#3")
        val otherLine = task(line = "english-reading")
        val roundTwo = task(kind = "二轮", unit = "english-129#r2")
        listOf(otherNode, otherLine, roundTwo).forEach {
            assertFalse(holdsVocabularySlot(it))
            assertFalse(isRecordedVocabularyTask(it))
        }
    }

    @Test fun existingStandardReviewStillAcceptsPastAndTodayButRejectsFuture() {
        val review = task(kind = "复习", unit = "english-129#practice#1",
            section = "词汇练习", objective = "只复习实际记录的词", practice = "只复习已经记录的这些词。")
        listOf(day.minusDays(1), day).forEach { date ->
            val oldContract = review.copy(date = date.toString())
            assertTrue(holdsVocabularySlot(oldContract))
            assertTrue(isRecordedVocabularyTask(oldContract))
            assertFalse(isRootVocabularyLesson(oldContract))
        }
        assertTrue(holdsVocabularySlot(review.copy(date = day.plusDays(1).toString())))
        assertFalse(isRecordedVocabularyTask(review.copy(date = day.plusDays(1).toString())))
    }

    @Test fun existingLegacyWordListKeepsItsPastDateCompatibility() {
        val legacy = task(date = day.minusDays(1), id = "old-vocab", line = null,
            unit = "english-129#0", section = "词汇练习", objective = "本次实际选择的词汇")
        assertTrue(holdsVocabularySlot(legacy))
        assertTrue(isRecordedVocabularyTask(legacy))
        assertFalse(isRootVocabularyLesson(legacy))
        assertFalse(isRecordedVocabularyTask(legacy.copy(date = day.plusDays(1).toString())))
    }

    private fun concept() = task(unit="english-129#0",
        practice="这一步只核对讲解里的定义，不做本节习题。习题留到下一步。")

    @Test fun rootConceptScopeIgnoresOnlyItsUnrelatedWordListAndPassage() {
        val t=concept(); val before=BookProgress(t.nodeId)
        val after=before.copy(vocabulary="evidence=证据",passage="Evidence supports a conclusion.")
        assertEquals(quizScopeFingerprint(t,before),quizScopeFingerprint(t,after))
        assertEquals(quizScopeIdentity(t,before),quizScopeIdentity(t,after))
    }

    @Test fun rootConceptStillDetectsBookEditionSectionAndTaskMaterialChanges() {
        val t=concept(); val p=BookProgress(t.nodeId,book="原书",edition="原版")
        for(changed in listOf(p.copy(book="另一书"),p.copy(edition="另一版"),p.copy(sectionIndex=1))) {
            assertFalse(quizScopeFingerprint(t,p)==quizScopeFingerprint(t,changed))
            assertFalse(quizScopeIdentity(t,p)==quizScopeIdentity(t,changed))
        }
        assertFalse(quizScopeIdentity(t,p)==quizScopeIdentity(t.copy(customSource=t.customSource+"\n目标：另一目标"),p))
    }

    /** Frozen pre-repair 2.0.9 format, independent of the repaired optional compatibility path. */
    private fun previousHash(t:LearningTask,p:BookProgress,identity:Boolean):String {
        val scope=if(identity)stableQuizIdentityScope(t.customSource) else stableQuizScope(t.customSource)
        val raw=listOf(t.nodeId,scope,p.book,p.edition,p.sectionIndex.toString(),p.vocabulary,p.passage).joinToString("\u0001")
        return java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8)).take(8).joinToString(""){"%02x".format(it)}
    }
    private fun previousBinding(t:LearningTask,p:BookProgress)=TaskQuizBinding(
        assessmentId="old-root",fingerprint=previousHash(t,p,false),scopeIdentity=previousHash(t,p,true),
        unitId="english-129#0",objective="词根定义",
        questions=(1..5).map{QuizQuestion("old-root-$it","概念题$it",listOf("A","B","C","D"),listOf(0),"定义依据",coversCurrent=true)})

    @Test fun oldNonemptyConceptBindingIsCompatibleOnlyWithItsVerifiedCurrentScope() {
        val t=concept();val p=BookProgress(t.nodeId,book="原书",vocabulary="evidence=证据",passage="Evidence.")
        val old=previousBinding(t,p)
        assertFalse(old.fingerprint==quizScopeFingerprint(t,p))
        assertTrue(sameScopeIdentity(old,t,p))
        assertTrue(sameScopeIdentity(old.copy(scopeIdentity=null),t,p))
    }

    @Test fun oldNonemptyConceptHashCannotAuthorizeAnUnknownChangedScope() {
        val t=concept();val p=BookProgress(t.nodeId,book="原书",vocabulary="evidence=证据",passage="Evidence.")
        val old=previousBinding(t,p)
        for(changed in listOf(p.copy(book="另一书"),p.copy(edition="另一版"),p.copy(sectionIndex=1),p.copy(vocabulary="context=语境")))
            assertFalse(sameScopeIdentity(old,t,changed))
    }

    @Test fun oldConceptCompatibilityRequiresExplicitCorrectUnitAndCompleteFive() {
        val t=concept();val p=BookProgress(t.nodeId,vocabulary="evidence=证据")
        val old=previousBinding(t,p)
        assertFalse(sameScopeIdentity(old.copy(unitId=""),t,p))
        assertFalse(sameScopeIdentity(old.copy(unitId="english-129#0#3"),t,p))
        assertFalse(sameScopeIdentity(old.copy(questions=old.questions.take(4)),t,p))
    }
}
