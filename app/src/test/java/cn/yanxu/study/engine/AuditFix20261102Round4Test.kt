package cn.yanxu.study.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * 2026-11-02（第四轮）A17 课表提醒队列的规则层回归。
 *
 * 设备层复现出来的根因（`build/audit-fix-20261102/round4/` 有原始 logcat）：
 * `enqueueUniqueWork` 是异步的，**重建与交接会交错**。改前 worker 在交接时读的是"当时的"排队轮次，
 * 于是它会给一份**已经被重建取消掉**的任务写下"已排"登记；下一轮看到这个登记就早退，
 * 当天的课表提醒再也不会排上（API36 实测：重建后队列里 0 个待执行任务）。
 *
 * 修法：排队轮次在**入队时**写进 inputData，worker 交接前核对；轮次变了就不再交接。
 */
class AuditFix20261102Round4Test {

    private val at: LocalDateTime = LocalDateTime.of(2026, 11, 2, 19, 0)

    /** A17 反例：这一轮被重建作废之后，旧 worker 不能再交接。 */
    @Test fun regression_staleWorkerMustNotHandOffAfterRebuild() {
        assertFalse(
            "换了一轮排队就不能再交接：它排的那份已经被重建取消掉了",
            reminderHandoffAllowed(workerRound = 1, currentRound = 2)
        )
        assertTrue("同一轮排队才允许交接", reminderHandoffAllowed(workerRound = 2, currentRound = 2))
    }

    /**
     * A17 反例：重建与交接交错时，**旧 worker 不得给已取消的任务写下"已排"登记**。
     * 这正是设备上"队列里 0 个待执行任务"的成因。
     */
    @Test fun regression_staleWorkerMustNotMarkTheQueueAsScheduled() {
        var queueToken = 1
        var registeredAt: String? = null
        var registeredToken: Int? = null

        // 重建：换一轮排队，并清掉上一轮的登记。
        queueToken = 2
        registeredAt = null
        registeredToken = null

        // 旧 worker（入队时属于第 1 轮）这时才走到交接那一步。
        val workerRound = 1
        if (reminderHandoffAllowed(workerRound, queueToken)) {
            registeredAt = at.toString().take(16)
            registeredToken = workerRound
        }

        assertNull("旧 worker 不得给已经被重建取消掉的任务写下'已排'登记", registeredAt)
        assertFalse(
            "新一轮不能因为旧登记早退：下一次提醒必须真的排上",
            scheduleReminderAlreadyScheduled(registeredAt, registeredToken, queueToken, at)
        )
    }

    /** A17 反例：下一次提醒必须挂到另一个槽位，REPLACE 才取消不到正在执行的 worker 自己。 */
    @Test fun regression_nextReminderMustGoToTheOtherSlot() {
        assertEquals(
            "槽位 A 的 worker 交接时要挂到槽位 B",
            REMINDER_SLOT_B, otherReminderSlot(REMINDER_SLOT_A)
        )
        assertEquals(
            "槽位 B 的 worker 交接时要挂回槽位 A",
            REMINDER_SLOT_A, otherReminderSlot(REMINDER_SLOT_B)
        )
        // 两个槽位必须真的不同，否则交接又会取消到自己。
        assertFalse("两个槽位不能是同一个", otherReminderSlot(REMINDER_SLOT_A) == REMINDER_SLOT_A)
    }

    /** A17 对照：同一轮排队、同一时刻仍然要早退，不能反复重排把提醒越推越晚。 */
    @Test fun control_dedupStillNeedsSameRound() {
        assertTrue("同一时刻同一轮排队应当早退", scheduleReminderAlreadyScheduled("2026-11-02T19:00", 3, 3, at))
        assertFalse(
            "换了一轮排队就不能早退：未来的任务已被取消，必须重建",
            scheduleReminderAlreadyScheduled("2026-11-02T19:00", 2, 3, at)
        )
        assertFalse("时刻不同不能早退", scheduleReminderAlreadyScheduled("2026-11-02T20:00", 3, 3, at))
        assertFalse("没有登记不能早退", scheduleReminderAlreadyScheduled(null, 3, 3, at))
        assertFalse("登记缺轮次不能早退", scheduleReminderAlreadyScheduled("2026-11-02T19:00", null, 3, at))
    }
}
