package cn.yanxu.study.engine

import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.QuizDraft
import cn.yanxu.study.data.StudyPlanVersion
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.hasWork
import cn.yanxu.study.data.record
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0.11：草稿作废边界。
 *
 * 新增的 `invalidatedReason` 是**可空**字段：旧 JSON 缺这个字段读成 null，
 * 不能像 2.0.8 的旧日志那样在 Gson 反射后直接 NPE。
 * 作废的草稿**不再算这份任务已有工作**，否则任务会被永久锁住、也再排不进计划。
 */
class QuizDraftCompatTest {
    private val task = LearningTask("draft-task", "math-008", "2027-01-05", "任务", 30, "理解")

    @Test fun oldDraftJsonWithoutTheNewFieldStillParses() {
        val old = """{"selections":[0,0,0,0,0],"independence":-1,"page":0,"active":false,"questions":[]}"""
        val draft = Gson().fromJson(old, QuizDraft::class.java)
        assertNull("旧记录读不到新字段时应为 null，不抛异常", draft.invalidatedReason)
    }

    @Test fun invalidatedDraftIsNotCountedAsWork() {
        // 作废路径会清空勾选，所以作废后的草稿不再算这份任务已有工作。
        val snapshot = StudySnapshot(
            tasks = listOf(task),
            versions = listOf(
                StudyPlanVersion(
                    "quiz-draft:draft-task", 0L, 6,
                    """{"selections":[0,0,0,0,0],"independence":0,"page":0,"active":false,"questions":[],"invalidatedReason":"这份卷换了题或换了选项顺序，之前的答题草稿没有带过来。"}"""
                )
            )
        )
        assertFalse("作废后的草稿不算这份任务已有工作", snapshot.hasWork(task))
    }

    @Test fun activeDraftIsCountedAsWork() {
        val snapshot = StudySnapshot(
            tasks = listOf(task),
            versions = listOf(
                StudyPlanVersion(
                    "quiz-draft:draft-task", 0L, 6,
                    """{"selections":[1,2,0,0,0],"independence":0,"page":2,"active":true,"questions":[]}"""
                )
            )
        )
        assertTrue("活动草稿仍然算已有工作", snapshot.hasWork(task))
    }

    @Test fun invalidatedDraftKeepsTheReasonForTheUser() {
        val draft = QuizDraft(
            selections = List(5) { 0 }, independence = 0, page = 1, active = false,
            questions = emptyList(), invalidatedReason = "这份卷换了题或换了选项顺序，之前的答题草稿没有带过来。"
        )
        val back = Gson().fromJson(Gson().toJson(draft), QuizDraft::class.java)
        assertEquals(draft.invalidatedReason, back.invalidatedReason)
        assertFalse(back.active)
    }
}
