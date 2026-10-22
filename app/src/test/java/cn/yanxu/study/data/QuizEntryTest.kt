package cn.yanxu.study.data

import cn.yanxu.study.engine.QuizQuestion
import cn.yanxu.study.engine.QuizResult
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

/** 已提交的五题仍挂在任务上时，首页入口应是查看结果，除非还有一份进行中的草稿。 */
class QuizEntryTest {
    private val gson = Gson()
    private val task = LearningTask("quiz-entry-task", "quiz-entry-node", "2026-10-22", "行列式", 40)

    private fun question(index: Int) = QuizQuestion(
        id = "q$index",
        prompt = "题干$index",
        options = listOf("甲$index", "乙$index", "丙$index", "丁$index"),
        answers = listOf(0),
        explanation = "解析$index",
        coversCurrent = true
    )

    private fun paper(task: LearningTask, snapshot: StudySnapshot): TaskQuizBinding {
        val questions = (1..5).map { question(it) }
        return TaskQuizBinding(
            assessmentId = task.id,
            fingerprint = quizScopeFingerprint(task, snapshot.progress(task.nodeId)),
            objective = "行列式",
            questions = questions,
            unitId = ""
        )
    }

    private fun version(id: String, body: Any) = StudyPlanVersion(id, 1L, 1, gson.toJson(body))

    private fun attempt() = PracticeAttempt(
        "quiz-entry-attempt", task.id, task.nodeId, task.date, 80, 0, "知识点小测", QuizResult.PREFIX + "{}"
    )

    @Test fun submittedPaperWithoutDraftOpensTheSavedResult() {
        val bare = StudySnapshot(tasks = listOf(task))
        val snap = bare.copy(versions = listOf(version("task-quiz:${task.id}", paper(task, bare))), attempts = listOf(attempt()))
        assertEquals(5, taskQuiz(snap, task).questions.size)
        assertEquals("review", snap.quizEntry(task))
    }

    @Test fun activeDraftKeepsTheAnswerEntry() {
        val bare = StudySnapshot(tasks = listOf(task))
        val snap = bare.copy(
            versions = listOf(
                version("task-quiz:${task.id}", paper(task, bare)),
                version("quiz-draft:${task.id}", QuizDraft(active = true))
            ),
            attempts = listOf(attempt())
        )
        assertEquals("answer", snap.quizEntry(task))
    }

    @Test fun unboundPaperWithoutHistoryStaysAMiss() {
        val snap = StudySnapshot(tasks = listOf(task))
        val entry = snap.quizEntry(task)
        assertEquals(false, entry == "answer" || entry == "review")
    }
}
