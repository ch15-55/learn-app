package cn.yanxu.study

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * 2026-11-02 审计修复轮第二轮：覆盖升级与数据身份读回。
 *
 * 这两个用例**不清库**，必须分开跑：
 * 1. 先在候选包上写入合成学习记录（seed）；
 * 2. 再用 `adb install -r` 覆盖安装同一个候选包（不卸载、不清库）；
 * 3. 最后读回（readback），核对任务、笔记、作答、错题与计时都在。
 *
 * 分成两个类是为了让"写"与"读"落在两次 instrumentation 之间，
 * 中间那一步覆盖安装才是真正的覆盖升级。
 */
@RunWith(AndroidJUnit4::class)
class AuditFix20261102UpgradeSeedDeviceTest {
    @Test fun seedLearningIdentityBeforeUpgrade() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        val repo = app.repository
        val node = repo.snapshot().nodes.first()
        val today = LocalDate.now().toString()
        // kind 要与当天同知识点的其它任务不同：任务表对 (date,nodeId,kind) 有唯一索引。
        val task = LearningTask(
            "upgrade-identity-task", node.id, today, "覆盖升级身份任务", 45,
            kind = "覆盖升级", status = "学习中"
        )
        repo.dao.putTasks(listOf(task))
        repo.putRecord("task-note-draft:${task.id}", "覆盖升级前的笔记内容")
        repo.dao.putAttempts(listOf(
            PracticeAttempt("upgrade-identity-attempt", task.id, node.id, today, 88, 0, "知识点小测", "覆盖升级前的作答")
        ))
        repo.dao.putWrong(listOf(
            WrongQuestion("upgrade-identity-wrong", task.id, node.id, null, "覆盖升级错因", "覆盖升级前的错题原因", "覆盖升级前的订正", today, false)
        ))
        repo.dao.putSessions(listOf(LearningSession("upgrade-identity-session", task.id, today, 1800L, System.currentTimeMillis())))
        val s = repo.snapshot()
        assertTrue("写入的任务必须可读回", s.tasks.any { it.id == task.id })
        println("UPGRADE_SEED tasks=${s.tasks.size} attempts=${s.attempts.size} wrong=${s.wrong.size} sessions=${s.sessions.size}")
    }
}

@RunWith(AndroidJUnit4::class)
class AuditFix20261102UpgradeReadbackDeviceTest {
    @Test fun learningIdentitySurvivesCoverUpgrade() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        val repo = app.repository
        val s = repo.snapshot()
        val task = s.tasks.firstOrNull { it.id == "upgrade-identity-task" }
        assertNotNull("覆盖升级后任务必须还在（不能清库）", task)
        assertEquals("覆盖升级后任务标题不变", "覆盖升级身份任务", task!!.title)
        assertEquals("覆盖升级后任务时长不变", 45, task.minutes)
        assertEquals(
            "覆盖升级前写的笔记必须还在",
            "覆盖升级前的笔记内容",
            s.record<String>("task-note-draft:upgrade-identity-task")
        )
        val attempt = s.attempts.firstOrNull { it.id == "upgrade-identity-attempt" }
        assertNotNull("覆盖升级后作答记录必须还在", attempt)
        assertEquals(88, attempt!!.accuracy)
        assertEquals("覆盖升级后错题必须还在", 1, s.wrong.count { it.id == "upgrade-identity-wrong" })
        assertEquals(
            "覆盖升级后订正必须还在",
            "覆盖升级前的订正",
            s.wrong.first { it.id == "upgrade-identity-wrong" }.solution
        )
        assertEquals("覆盖升级后计时必须还在", 1800L, s.sessions.first { it.id == "upgrade-identity-session" }.seconds)
        println("UPGRADE_READBACK tasks=${s.tasks.size} attempts=${s.attempts.size} wrong=${s.wrong.size} sessions=${s.sessions.size}")
    }
}
