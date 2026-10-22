package cn.yanxu.study.ui

import kotlinx.coroutines.CancellationException

internal const val SCHEDULE_PENDING_NOTICE = "学习已保存、排程尚未更新"

internal sealed class ScheduleFinish {
    /** 重排已经完成。界面或小组件刷新失败也不把完成收回。 */
    data object Updated : ScheduleFinish()
    /**
     * 完成记录已在之前提交。重排没做成。
     * [retryStored] 为 false 时，这次没能写下重试标记，不能承诺稍后一定会补排。
     */
    data class Pending(val retryStored: Boolean) : ScheduleFinish()
}

/**
 * 完成已经落盘之后的收尾。取消继续向外抛。其他异常留在这里，不回滚完成，也不变成未处理异常。
 */
internal suspend fun settleScheduleAfterSave(
    plan: suspend () -> Unit,
    markRetry: suspend () -> Unit,
    refreshState: suspend () -> Unit,
    refreshWidget: () -> Unit,
): ScheduleFinish {
    try {
        try {
            plan()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val stored = try {
                markRetry()
                true
            } catch (e2: CancellationException) {
                throw e2
            } catch (e2: Exception) {
                false
            }
            return ScheduleFinish.Pending(stored)
        }
        try {
            refreshState()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ScheduleFinish.Updated
        }
        try {
            refreshWidget()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ScheduleFinish.Updated
        }
        return ScheduleFinish.Updated
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return ScheduleFinish.Pending(false)
    }
}
