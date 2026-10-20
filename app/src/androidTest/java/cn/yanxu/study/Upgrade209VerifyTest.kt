package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.identityOrEmpty
import cn.yanxu.study.data.record
import cn.yanxu.study.data.taskQuiz
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * 2.0.9 覆盖升级的**核对阶段**：升级完成后跑，验证旧数据没丢、旧绑定仍然可用。
 *
 * 2.0.9 给绑定记录加了可空的 `scopeIdentity`。旧绑定没有这个字段，
 * 必须读成空串并走原来的指纹路径，不能让启动事务回滚，也不能把合法的旧卷判成失效。
 */
@RunWith(AndroidJUnit4::class)
class Upgrade209VerifyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today: LocalDate = LocalDate.now()

    @Test fun upgradedDataIsIntactAndOldBindingStillWorks() = runBlocking {
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(context, db)
        // 升级后第一次启动：旧记录照常迁移，不因新字段回滚。
        repo.initialize(false)

        val s = repo.snapshot()
        assertTrue("升级后任务应仍在", s.tasks.any { it.id == "upg-manual" })
        assertTrue("升级后计划仍在", s.tasks.size > 1)
        assertTrue("升级后时段仍在", s.assignments.isNotEmpty())

        val manual = s.tasks.first { it.id == "upg-manual" }
        val view = taskQuiz(s, manual)
        assertFalse("升级前绑定的五题不应因为升级而失效", view.stale)
        assertEquals("升级前绑定的五题应仍是 5 题", 5, view.questions.size)

        // 旧绑定没有范围身份字段：读成空串，按原指纹路径处理，不抛异常。
        val binding = s.record<cn.yanxu.study.data.TaskQuizBinding>("task-quiz:upg-manual")
        assertNotNull("旧绑定记录应仍在", binding)
        assertEquals("旧绑定没有范围身份字段，应读成空串", "", binding!!.identityOrEmpty())

        // 升级后再排一次：同范围就保留原卷，不该把旧卷判成“材料或小节已变”。
        repo.plan(today, recalculate = true)
        val after = repo.snapshot()
        val manualAfter = after.tasks.first { it.id == "upg-manual" }
        val viewAfter = taskQuiz(after, manualAfter)
        assertFalse("升级后重排不应让旧绑定失效", viewAfter.stale)
        assertEquals("升级后重排后旧绑定仍应是 5 题", 5, viewAfter.questions.size)

        val stale = after.tasks.count { taskQuiz(after, it).stale }
        println("VERIFY_TASKS=${after.tasks.size} VERIFY_STALE=$stale")
        db.close()
    }
}
