package cn.yanxu.study.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 完成已经提交之后的排程收尾。完成次数由调用方持有，本函数不能把它改回去。
 * 没有对话框，也没有真正的 repo.plan。
 */
class ScheduleFinishTest {
    private class ProbeError : Error("probe")

    @Test fun planFailureStoresTheRetryMarkerAndALaterPlanRunsOnce() = runBlocking {
        var plans = 0
        var marks = 0
        var snaps = 0
        var widgets = 0
        var completions = 1
        val first = settleScheduleAfterSave(
            plan = { plans++; throw IllegalStateException("plan") },
            markRetry = { marks++ },
            refreshState = { snaps++; error("snapshot") },
            refreshWidget = { widgets++; error("widget") },
        )
        assertEquals(ScheduleFinish.Pending(true), first)
        assertEquals(1, plans)
        assertEquals(1, marks)
        assertEquals(0, snaps)
        assertEquals(0, widgets)
        assertEquals(1, completions)
        val second = settleScheduleAfterSave(
            plan = { plans++ },
            markRetry = { marks++ },
            refreshState = { snaps++ },
            refreshWidget = { widgets++ },
        )
        assertEquals(ScheduleFinish.Updated, second)
        assertEquals(2, plans)
        assertEquals(1, marks)
        assertEquals(1, completions)
        assertEquals("学习已保存、排程尚未更新", SCHEDULE_PENDING_NOTICE)
        assertFalse(SCHEDULE_PENDING_NOTICE.contains("稍后"))
        assertFalse(SCHEDULE_PENDING_NOTICE.contains("自动"))
    }

    @Test fun planAndMarkerFailureStayInsideTheBoundary() = runBlocking {
        var completions = 1
        val outcome = settleScheduleAfterSave(
            plan = { throw IllegalStateException("plan") },
            markRetry = { throw IllegalStateException("marker") },
            refreshState = { error("snapshot") },
            refreshWidget = { error("widget") },
        )
        assertEquals(ScheduleFinish.Pending(false), outcome)
        assertEquals(1, completions)
    }

    @Test fun cancelAfterASuccessfulPlanPropagatesAndReentrySeesTheCompletion() = runBlocking {
        var completions = 1
        var marks = 0
        var widgets = 0
        try {
            settleScheduleAfterSave(
                plan = { },
                markRetry = { marks++ },
                refreshState = { throw CancellationException("leave") },
                refreshWidget = { widgets++ },
            )
            fail("取消必须离开收尾")
        } catch (e: CancellationException) {
            assertEquals("leave", e.message)
        }
        assertEquals(0, marks)
        assertEquals(0, widgets)
        assertEquals(1, completions)
        var plans = 0
        val again = settleScheduleAfterSave(
            plan = { plans++ },
            markRetry = { marks++ },
            refreshState = { },
            refreshWidget = { },
        )
        assertEquals(ScheduleFinish.Updated, again)
        assertEquals(1, plans)
        assertEquals(0, marks)
        assertEquals(1, completions)
    }

    @Test fun snapshotOrWidgetFailureDoesNotUndoThePlan() = runBlocking {
        var plans = 0
        var marks = 0
        val snapshot = settleScheduleAfterSave(
            plan = { plans++ },
            markRetry = { marks++; error("marker") },
            refreshState = { throw IllegalStateException("snapshot") },
            refreshWidget = { error("widget") },
        )
        assertEquals(ScheduleFinish.Updated, snapshot)
        assertEquals(0, marks)
        val widget = settleScheduleAfterSave(
            plan = { plans++ },
            markRetry = { marks++; error("marker") },
            refreshState = { },
            refreshWidget = { throw IllegalStateException("widget") },
        )
        assertEquals(ScheduleFinish.Updated, widget)
        assertEquals(2, plans)
        assertEquals(0, marks)
    }

    @Test fun cancelDuringPlanDoesNotStoreARetryMarker() = runBlocking {
        var marks = 0
        try {
            settleScheduleAfterSave(
                plan = { throw CancellationException("stop") },
                markRetry = { marks++ },
                refreshState = { },
                refreshWidget = { },
            )
            fail("取消必须离开收尾")
        } catch (e: CancellationException) {
            assertEquals("stop", e.message)
        }
        assertEquals(0, marks)
    }

    @Test fun nonExceptionFailureIsNotReportedAsSavedSchedule() = runBlocking {
        try {
            settleScheduleAfterSave(
                plan = { throw ProbeError() },
                markRetry = { error("marker") },
                refreshState = { },
                refreshWidget = { },
            )
            fail("Error 不能被收成成功")
        } catch (e: ProbeError) {
            assertEquals("probe", e.message)
        }
    }
}
