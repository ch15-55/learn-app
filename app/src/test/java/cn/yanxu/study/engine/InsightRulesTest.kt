package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class InsightRulesTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private fun task(id: String, date: String, minutes: Int = 60, kind: String = "基础", status: String = "已完成") =
        LearningTask(id, "n1", date, "任务$id", minutes, kind, status)
    private fun session(taskId: String, date: String, seconds: Long) = LearningSession("$taskId-$date-$seconds", taskId, date, seconds, 0)
    private val node = SyllabusNode("n1", "math", "", "极限", "", "", "", "", 0, "", "", 1)

    @Test fun `samples follow real sessions and keep planned minutes separate`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            tasks = listOf(task("t1", "2026-10-18")),
            sessions = listOf(session("t1", "2026-10-18", 600), session("t1", "2026-10-18", 300))
        )
        val sample = s.timeSamples().single()
        assertEquals(15, sample.effectiveMinutes)
        assertEquals(60, sample.plannedMinutes)
    }

    @Test fun `calibration uses median and drops extreme outliers from estimate only`() {
        val samples = listOf(
            TimeSample("a", "2026-10-01", "练习", 60, 40),
            TimeSample("b", "2026-10-02", "练习", 60, 42),
            TimeSample("c", "2026-10-03", "练习", 60, 41),
            TimeSample("d", "2026-10-04", "练习", 60, 500)
        )
        val cal = calibrate(samples, "练习")
        assertEquals(3, cal.samples)
        assertEquals(1, cal.removedOutliers)
        assertEquals(41, cal.medianMinutes)
        assertEquals(40, cal.suggestedMinutes)
        assertTrue(cal.confident)
    }

    @Test fun `few samples do not produce a confident estimate`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            tasks = listOf(task("t1", "2026-10-18", status = "已完成")),
            sessions = listOf(session("t1", "2026-10-18", 1800))
        )
        val message = s.estimateMinutes("基础", 45)
        assertTrue(message.contains("只有 1 个样本"))
        assertTrue(message.contains("45"))
    }

    @Test fun `calibration note is honest with no samples`() {
        val s = StudySnapshot(nodes = listOf(node))
        assertTrue(s.timeCalibration().note.contains("还没有"))
    }

    @Test fun `weekly suggestion refuses trends without data`() {
        val suggestion = StudySnapshot(profiles = listOf(UserProfile(dailyMinutes = 90))).weeklySuggestion(LocalDate.parse("2026-10-19"))
        assertFalse(suggestion.enoughData)
        assertTrue(suggestion.basis.any { it.contains("样本不足") })
        assertEquals(90, suggestion.suggestedDailyMinutes)
    }

    @Test fun `weekly suggestion narrows content instead of shrinking the daily budget`() {
        val s = StudySnapshot(
            profiles = listOf(UserProfile(dailyMinutes = 90)),
            nodes = listOf(node),
            tasks = listOf(task("t1", "2026-10-18", status = "已完成"), task("t2", "2026-10-18", status = "未开始"), task("t3", "2026-10-19", status = "未开始")),
            sessions = listOf(session("t1", "2026-10-18", 1800), session("t1", "2026-10-19", 1200))
        )
        val suggestion = s.weeklySuggestion(LocalDate.parse("2026-10-19"))
        assertTrue(suggestion.enoughData)
        // 2026-10-21 起不再有"每天加减几分钟"：每天的量由当天真实可排容量决定。
        assertTrue(suggestion.headline.contains("收窄"))
        assertEquals(90, suggestion.suggestedDailyMinutes)
        assertTrue(suggestion.preview.contains("已完成记录"))
        assertTrue(suggestion.action.contains("重排"))
    }

    @Test fun `resume card prefers a running timer and never creates another task`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            profiles = listOf(UserProfile()),
            tasks = listOf(task("t1", "2026-10-19", status = "学习中"), task("t2", "2026-10-19", status = "未开始")),
            sessions = listOf(session("t1", "2026-10-19", 600)),
            versions = listOf(rec("quiz-draft:t2", QuizDraft(selections = listOf(1, 0, 0, 0, 0), page = 0)))
        )
        val card = s.resumeCard("2026-10-19", null)!!
        assertEquals("t2", card.taskId)
        assertTrue(card.reason.contains("小测草稿"))
        assertEquals(1, card.quizDraftSelected)
        val timerCard = s.resumeCard("2026-10-19", "t1")!!
        assertEquals("t1", timerCard.taskId)
        assertTrue(timerCard.detail.contains("不会重复累计"))
    }

    @Test fun `resume card ignores other dates and finished tasks`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            tasks = listOf(task("t1", "2026-10-18", status = "未开始"), task("t2", "2026-10-19", status = "已完成")),
            versions = listOf(rec("quiz-draft:t1", QuizDraft(selections = listOf(1, 0, 0, 0, 0))), rec("quiz-draft:t2", QuizDraft(selections = listOf(1, 0, 0, 0, 0))))
        )
        assertNull(s.resumeCard("2026-10-19", null))
    }
}
