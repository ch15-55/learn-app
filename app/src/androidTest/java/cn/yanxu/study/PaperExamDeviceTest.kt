package cn.yanxu.study

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.defaultPaperGroups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** C37：整卷走同一任务/计时记录，结束时写考试记录，但不写掌握尝试、不生成备用小测。 */
@RunWith(AndroidJUnit4::class)
class PaperExamDeviceTest {
    @Test fun wholeExamFinishesWithoutMasteryAttempt() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val task = repo.createPaperExamTask("数学一", "测试八套卷", 2026, 180, defaultPaperGroups(180, 3))
        repo.updatePaperExamGroup(task.id, 0, score = 8)
        repo.updatePaperExamGroup(task.id, 1, score = 10)
        repo.updatePaperExamGroup(task.id, 2, score = 7)
        val exam = repo.finishPaperExam(task.id, "第3组计算失误")
        assertEquals(25f, exam.score, 0.01f)
        assertEquals(30, exam.maximum)
        assertEquals("限时模考", exam.category)
        assertTrue(exam.lostReason.contains("第3组"))
        val s = repo.snapshot()
        assertEquals("已完成", s.tasks.first { it.id == task.id }.status)
        assertTrue("整卷不应写掌握尝试", s.attempts.none { it.taskId == task.id })
        assertTrue("整卷不应绑定小测", s.versions.none { it.id == "task-quiz:${task.id}" })
        assertEquals("done", s.record<cn.yanxu.study.engine.PaperExamSession>("paper-exam:${task.id}")?.status)
    }
}
