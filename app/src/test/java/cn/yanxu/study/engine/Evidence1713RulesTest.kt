package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/** 1.7.13 学习记录不能被手填分数、旧下标或换范围盖章污染。这些是规则测试，不是设备验收。 */
class Evidence1713RulesTest {
    private val day = LocalDate.of(2026, 10, 19)

    private fun question(id: String, prompt: String, options: List<String> = listOf("正确项", "干扰甲", "干扰乙", "干扰丙"), answers: List<Int> = listOf(0), applied: Boolean = false) =
        QuizQuestion(id, prompt, options, answers, "解析", applied = applied, coversCurrent = true)

    private fun paper(tag: String, applied: Boolean) = (0..4).map { question("$tag-$it", "当前任务实际问题$tag-$it", applied = applied) }

    private fun result(questions: List<QuizQuestion>, accuracy: Int, independence: Int, at: Long): QuizResult {
        val selections = questions.map { q ->
            if (accuracy == 100) q.answers else if (q == questions.first() && accuracy == 20) q.answers else listOf(q.options.indices.first { it !in q.answers })
        }
        return QuizResult(questions = questions, selections = selections, independence = independence, submittedAt = at).also {
            assertEquals(accuracy, it.accuracy)
        }
    }

    @Test fun handFilled100DoesNotAdoptAStored20() {
        val questions = paper("applied", true)
        val stored = result(questions, 20, 0, 10)
        val adopted = adoptObjectiveEvidence("基础", 100, 0, true, questions, listOf("quiz:20" to stored))
        assertNull(adopted)
    }

    @Test fun matchingIndependentApplicationScoreIsAdopted() {
        val questions = paper("valid", true)
        val stored = result(questions, 100, 0, 10)
        val adopted = adoptObjectiveEvidence("基础", 100, 0, true, questions, listOf("quiz:100" to stored))
        assertEquals("quiz:100", adopted?.attemptId)
        assertEquals(100, adopted?.accuracy)
        assertEquals(0, adopted?.independence)
    }

    @Test fun oldAppliedPaperDoesNotCarryOntoANewBasicPaper() {
        val applied = paper("applied", true)
        val basic = paper("basic", false)
        val old = result(applied, 100, 0, 10)
        val current = result(basic, 100, 0, 20)
        val adopted = adoptObjectiveEvidence("基础", 100, 0, true, basic, listOf("quiz:old" to old, "quiz:new" to current))
        assertNull(adopted)
    }

    @Test fun promptedAttemptIsNotTreatedAsTheIndependentForm() {
        val questions = paper("applied", true)
        val stored = result(questions, 100, 1, 10)
        assertNull(adoptObjectiveEvidence("基础", 100, 0, true, questions, listOf("quiz:help" to stored)))
        val same = adoptObjectiveEvidence("基础", 100, 1, true, questions, listOf("quiz:help" to stored))
        assertEquals(1, same?.independence)
    }

    @Test fun laterRetakeWinsOverAnEarlierPerfectScore() {
        val questions = paper("applied", true)
        val first = result(questions, 100, 0, 10)
        val second = result(questions, 20, 0, 20)
        assertNull(adoptObjectiveEvidence("基础", 100, 0, true, questions, listOf("quiz:first" to first, "quiz:second" to second)))
        assertEquals("quiz:second", adoptObjectiveEvidence("基础", 20, 0, true, questions, listOf("quiz:first" to first, "quiz:second" to second))?.attemptId)
    }

    @Test fun selfScoreWithoutAQuizStaysSelfScore() {
        assertNull(adoptObjectiveEvidence("基础", 100, 0, false, emptyList(), emptyList()))
        assertNull(adoptObjectiveEvidence("计算题", 100, 0, true, paper("applied", true), emptyList()))
    }

    @Test fun paperSealSeesPromptAnswerAndOptionOrder() {
        val original = paper("same-id", false)
        val promptChanged = original.map { it.copy(prompt = "已换成另一知识问题：" + it.prompt) }
        val answerChanged = original.map { it.copy(answers = listOf(1)) }
        val reordered = original.map { it.copy(options = it.options.reversed(), answers = listOf(3)) }
        assertNotEquals(quizPaperSeal("assessment-A", original), quizPaperSeal("assessment-B", original))
        assertNotEquals(quizPaperSeal("assessment-A", original), quizPaperSeal("assessment-A", promptChanged))
        assertNotEquals(quizPaperSeal("assessment-A", original), quizPaperSeal("assessment-A", answerChanged))
        assertNotEquals(quizPaperSeal("assessment-A", original), quizPaperSeal("assessment-A", reordered))
        assertEquals(original.map { it.stableKey() }, reordered.map { it.stableKey() })
        assertNotEquals(original.map { it.orderedSeal() }, reordered.map { it.orderedSeal() })
    }

    @Test fun changedReadingStepCannotRestampAnUndeclaredPaper() {
        val questions = paper("math", false)
        val existing = TaskQuizBinding("assess-a", "old-fp", "原范围", questions, List(5) { false }, emptyList())
        assertFalse(mayRestampCatalog(existing, "new-fp", false))
        assertTrue(mayRestampCatalog(existing, "old-fp", false))
        assertTrue(mayRestampCatalog(existing, "new-fp", true))
        assertTrue(mayRestampCatalog(null, "new-fp", false))
    }

    @Test fun declaredStepMustMatchTheTaskReadingAndDoing() {
        val task = LearningTask("h6:math-016#0", "math-016", day.toString(), "中值", 30, "基础", customSource = "今天只读：只核对拉格朗日定理的端点差商，不学罗尔条件和辅助函数\n今天只做：端点差商判断\n书籍：张宇《基础30讲·高等数学分册》\n目标：定理条件与辅助函数构造")
        val blank = HorizonQuizPaper("h6:math-016#0", "math-016#0", "math-016", "a", "基础", "目标", paper("m", false))
        assertFalse(authoredStepMatches(task, blank))
        val fitted = blank.copy(readStep = "只核对拉格朗日定理的端点差商，不学罗尔条件和辅助函数", workStep = "端点差商判断")
        assertTrue(authoredStepMatches(task, fitted))
        val pageOnly = fitted.copy(readStep = "只核对拉格朗日定理的端点差商，不学罗尔条件和辅助函数，见第3页")
        val turned = task.copy(customSource = task.customSource.replace("不学罗尔条件和辅助函数", "不学罗尔条件和辅助函数，见第9页"))
        assertTrue(authoredStepMatches(turned, pageOnly))
    }

    @Test fun legacyWordListIsNotTheRootLesson() {
        val day = LocalDate.now()
        val legacy = LearningTask("old-vocab", "english-129", day.toString(), "旧词表", 30, customSource = "书籍：黄皮书\n单元：english-129#0\n目标：本次实际选择的词汇")
        val root = LearningTask("h6:english-129#0", "english-129", day.toString(), "词根", 30, "基础", customSource = "学习线：english-vocabulary\n小节：词汇摸底与词根\n目标：主动回忆、词性和语境义\n单元：english-129#0")
        val review = LearningTask("h6:english-129#practice#1", "english-129", day.toString(), "复习", 20, "复习", customSource = "学习线：english-vocabulary\n单元：english-129#practice#1")
        val future = review.copy(id = "future", date = day.plusDays(7).toString())
        assertTrue(isLegacyWordListTask(legacy))
        assertTrue(isRecordedVocabularyTask(legacy))
        assertFalse(isRootVocabularyLesson(legacy))
        assertTrue(isRootVocabularyLesson(root))
        assertFalse(holdsVocabularySlot(root))
        assertTrue(holdsVocabularySlot(review))
        assertTrue(isRecordedVocabularyTask(review))
        assertFalse(isRecordedVocabularyTask(future))
        assertTrue(holdsVocabularySlot(future))
    }

    @Test fun vocabularyQuestionsCheckMeaning() {
        val progress = BookProgress("english-129", vocabulary = "abandon=放弃\nbenefit=益处\ncontext=语境\nderive=推导\nevidence=证据")
        val questions = vocabularyQuestions("task", 0, progress, Random(3))
        assertEquals(5, questions.size)
        assertTrue(questions.none { it.prompt.contains("哪些词出现") })
        assertTrue(questions.all { it.prompt.contains("语境义") || it.prompt.contains("原句") })
        val short = vocabularyQuestions("short", 0, progress.copy(vocabulary = "abandon=放弃\nbenefit=益处"), Random(1))
        assertEquals(5, short.size)
        assertTrue(short.none { it.prompt.contains("哪些词出现") })
        val saved = bookmarkNotice("english-129", "english", 5, listOf(legacyTask()), { 0 })
        assertFalse(saved.contains("已配上五题"))
        val bound = bookmarkNotice("english-129", "english", 5, listOf(legacyTask()), { 5 })
        assertTrue(bound.contains("已配上五题"))
        val rootNote = bookmarkNotice("english-129", "english", 5, listOf(LearningTask("h6:english-129#0", "english-129", day.toString(), "词根", 30, "基础", customSource = "小节：词汇摸底与词根\n目标：主动回忆、词性和语境义")), { 0 })
        assertTrue(rootNote.contains("没有把词表复习卷套上去"))
    }

    @Test fun backupPublishKeepsTheOnlyOldFile() {
        assertEquals("replace-atomic", backupPublishAction(true, 10, true))
        assertEquals("new-version", backupPublishAction(true, 10, false))
        assertEquals("write-verified", backupPublishAction(false, 0, false))
        assertEquals("new-version", backupPublishAction(false, 20, true))
    }

    @Test fun uncertainTimerGapIsNotStudy() {
        assertEquals("continue", timerResume(4, 4, 100, 1_000, 5_000))
        assertEquals("discard-gap", timerResume(4, 4, 100, 1_000, 1_000 + TIMER_UNCERTAIN_MS + 1))
        assertEquals("discard-reboot", timerResume(4, 5, 100, 1_000, 5_000))
    }

    @Test fun workerStopsOnBadDataAndRetriesATransientFailure() {
        assertEquals("failure", workerOutcome(IllegalArgumentException("bad"), 1))
        assertEquals("failure", workerOutcome(IllegalStateException("bad"), 1))
        assertEquals("retry", workerOutcome(RuntimeException("io"), 1))
        assertEquals("failure", workerOutcome(RuntimeException("io"), 5))
        assertEquals("cancel", workerOutcome(kotlinx.coroutines.CancellationException("stop"), 1))
    }

    @Test fun laterCompletionBlocksUndoButAQuizDoesNot() {
        val quiz = PracticeAttempt("quiz:1", "t", "n", day.toString(), 80, 0, "知识点小测")
        val later = PracticeAttempt("done", "other", "n", day.plusDays(1).toString(), 80, 0, "基础")
        assertFalse(completionUndoBlocked("n", "t", "attempt", day.toString(), listOf(quiz), emptyList()))
        assertTrue(completionUndoBlocked("n", "t", "attempt", day.toString(), listOf(later), emptyList()))
        assertTrue(completionUndoBlocked("n", "t", "attempt", day.toString(), emptyList(), listOf("other" to day.plusDays(1).toString())))
        assertFalse(completionUndoBlocked("n", "t", "attempt", day.toString(), emptyList(), listOf("t" to day.toString())))
    }

    @Test fun replanDiffNamesADateChange() {
        val before = LearningTask("a", "math-001", day.toString(), "旧", 30)
        val after = before.copy(date = day.plusDays(1).toString())
        val text = replanDiffText(listOf(before), listOf(after))
        assertTrue(text.contains("改期 1"))
        assertTrue(text.contains("${day} → ${day.plusDays(1)}"))
    }

    @Test fun focusHeadingUsesSectionAndDropsEmptyDependency() {
        val source = "小节：实数、区间与绝对值\n书籍：张宇《基础30讲·高等数学分册》\n依赖：无\n绑定：内部"
        val heading = StudyMaterials.focusHeading(source, "备用标题")
        assertEquals("实数、区间与绝对值", heading.first)
        assertTrue(heading.second.contains("高等数学"))
        val summary = StudyMaterials.materialSummary(source)
        assertFalse(summary.contains("依赖"))
        assertFalse(summary.contains("绑定"))
        assertTrue(summary.contains("小节"))
    }

    @Test fun todayWrongQuestionStaysVisibleBeforeItIsDue() {
        val row = WrongQuestion("quiz-wrong:x", "t", "math-001", null, "小测错题", "题干", "", day.plusDays(1).toString())
        assertTrue(wrongNotedOn(row, day.toString(), day.toString()))
        assertFalse(wrongNotedOn(row, day.toString(), null))
    }

    @Test fun pickerWindowClosesAndDoesNotAllowCameraByDefault() {
        assertTrue(cn.yanxu.study.guard.FocusPolicy.pickerStillOpen(1_000, 11_000))
        assertFalse(cn.yanxu.study.guard.FocusPolicy.pickerStillOpen(1_000, 1_000 + cn.yanxu.study.guard.FocusPolicy.PICKER_WINDOW + 1))
        assertFalse(cn.yanxu.study.guard.FocusPolicy.pickerStillOpen(-1, 5_000))
        assertFalse(cn.yanxu.study.guard.FocusPolicy.allowed("com.android.camera2", "cn.yanxu.study", null, null, true, false))
        assertTrue(cn.yanxu.study.guard.FocusPolicy.allowed("com.android.camera2", "cn.yanxu.study", null, null, true, true))
    }

    private fun legacyTask() = LearningTask("old-vocab", "english-129", day.toString(), "旧词表", 30, customSource = "目标：本次实际选择的词汇")
}
