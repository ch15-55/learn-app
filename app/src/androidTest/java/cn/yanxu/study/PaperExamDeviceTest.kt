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
        val exam = repo.finishPaperExam(task.id, emptyMap(), emptyMap(), "第3组计算失误", 1, true)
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

    /**
     * 2026-11-02（A11）：整卷不能走普通完成。
     * 普通完成只改任务状态，不结束整卷会话、不写考试记录 —— 第一份整卷会一直 active，
     * 用户能再开第二份。仓库层必须拦住，界面上的任何普通完成入口都绕不过。
     */
    @Test fun wholeExamCannotBeFinishedByGenericCompletion() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val task = repo.createPaperExamTask("数学一", "普通完成绕过八套卷", 2026, 180, defaultPaperGroups(180, 3))
        repo.updatePaperExamGroup(task.id, 0, score = 8)
        repo.updatePaperExamGroup(task.id, 1, score = 10)
        repo.updatePaperExamGroup(task.id, 2, score = 7)

        val rejected = runCatching {
            repo.complete(task, 80, 0, "整卷走普通完成", "基础", "整卷走普通完成")
        }.exceptionOrNull()
        assertNotNull("普通完成必须被仓库层拒绝", rejected)
        assertTrue(
            "拒绝理由要指向整卷结束流程：${rejected?.message}",
            rejected!!.message?.contains("结束整卷并保存") == true
        )

        val s = repo.snapshot()
        assertEquals("整卷任务不能被普通完成改成等待复习", "未开始", s.tasks.first { it.id == task.id }.status)
        assertEquals("整卷会话必须仍然是 active", "active", s.record<cn.yanxu.study.engine.PaperExamSession>("paper-exam:${task.id}")?.status)
        assertTrue("普通完成不能写考试记录", s.exams.none { it.id == "paper:${task.id}" })

        // 走专用结束流程：任务、会话与考试记录三者一致。
        val exam = repo.finishPaperExam(task.id, emptyMap(), emptyMap(), "第3组计算失误", 1, true)
        assertEquals(25f, exam.score, 0.01f)
        val after = repo.snapshot()
        assertEquals("已完成", after.tasks.first { it.id == task.id }.status)
        assertEquals("done", after.record<cn.yanxu.study.engine.PaperExamSession>("paper-exam:${task.id}")?.status)
        assertEquals(1, after.exams.count { it.id == "paper:${task.id}" })
        assertNull("活动指针必须被释放", after.record<String>("paper-exam-active"))
    }

    /** 2026-11-02（A11）：重复提交幂等 —— 不能再写第二份考试记录。 */
    @Test fun repeatedWholeExamFinishIsIdempotent() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val task = repo.createPaperExamTask("数学一", "重复提交八套卷", 2026, 180, defaultPaperGroups(180, 3))
        repo.updatePaperExamGroup(task.id, 0, score = 8)
        repo.updatePaperExamGroup(task.id, 1, score = 10)
        repo.updatePaperExamGroup(task.id, 2, score = 7)
        val first = repo.finishPaperExam(task.id, emptyMap(), emptyMap(), "第3组计算失误", 1, true)
        val second = repo.finishPaperExam(task.id, emptyMap(), emptyMap(), "第3组计算失误", 1, true)
        assertEquals(first.id, second.id)
        assertEquals(first.score, second.score, 0.01f)
        val s = repo.snapshot()
        assertEquals("重复提交不能写第二份考试记录", 1, s.exams.count { it.id == "paper:${task.id}" })
    }

    /**
     * 2026-11-02（A12）：真实题组满分、独立程度、限时状态与实际用时。
     * 没有实际计时时用时记 0，不能用计划时长顶替。
     */
    @Test fun wholeExamRecordsRealMaximumIndependenceTimedAndActualMinutes() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        // 真实结构：150 分卷，三组满分不同。
        val groups = listOf(
            cn.yanxu.study.engine.PaperExamGroup("第1组", 60, maximum = 50),
            cn.yanxu.study.engine.PaperExamGroup("第2组", 60, maximum = 70),
            cn.yanxu.study.engine.PaperExamGroup("第3组", 60, maximum = 30)
        )
        val task = repo.createPaperExamTask("数学一", "一五〇分真题", 2026, 180, groups)
        // 逐组记分：90 / 56 / 18
        repo.updatePaperExamGroup(task.id, 0, score = 40)
        repo.updatePaperExamGroup(task.id, 1, score = 56)
        repo.updatePaperExamGroup(task.id, 2, score = 18)
        // 改第一组满分：100 分制下的 40 分不变
        repo.updatePaperExamGroup(task.id, 0, maximum = 100)
        val exam = repo.finishPaperExam(task.id, emptyMap(), emptyMap(), "第2组计算失误", 2, false)
        // 第一组满分改成 100 后，三组满分合计 100+70+30=200。
        assertEquals(200, exam.maximum)
        assertEquals(114f, exam.score, 0.01f)
        assertFalse("独立程度选了看答案，不该记成独立完成", exam.independent)
        assertFalse("未严格限时不能记成严格限时", exam.timed)
        assertEquals("没有实际计时时用时必须是 0，不能用计划时长顶替", 0, exam.minutes)
        assertTrue(
            "记录里要写明没有实际计时：${exam.lostReason}",
            exam.lostReason.contains("没有实际计时")
        )
        val session = repo.snapshot().record<cn.yanxu.study.engine.PaperExamSession>("paper-exam:${task.id}")
        assertEquals(2, session?.independence)
        assertEquals(false, session?.strictTimed)
        assertEquals(0L, session?.actualSeconds)
    }
}
