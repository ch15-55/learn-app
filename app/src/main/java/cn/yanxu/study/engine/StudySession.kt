package cn.yanxu.study.engine

import cn.yanxu.study.data.BreakSettings
import cn.yanxu.study.data.BreakSnooze

/**
 * F09：把“计时中 / 管控中 / 管控未生效 / 休息提醒”合成一个真实状态，
 * 界面只展示能核对的事实，不把无障碍服务存在当成绝对锁。
 */
data class FocusStatus(
    val timerTaskId: String?,
    val sameTask: Boolean,
    val guardEnabled: Boolean,
    val guardRemainingMs: Long,
    val messagingAllowed: Boolean,
    val breakDue: Boolean,
    val saveError: Boolean,
    val title: String,
    val detail: String,
    val action: String
) {
    val timerActive get() = timerTaskId != null
    val guardActive get() = guardEnabled && guardRemainingMs > 0
    val guardEffective get() = guardActive
}

fun focusStatus(
    currentTaskId: String,
    timerTaskId: String?,
    guardEnabled: Boolean,
    guardRemainingMs: Long,
    messagingAllowed: Boolean,
    seconds: Long,
    breakSettings: BreakSettings,
    snooze: BreakSnooze?,
    now: Long = System.currentTimeMillis(),
    saveError: Boolean = false
): FocusStatus {
    val same = timerTaskId == currentTaskId
    val breakDue = breakSettings.enabled && same &&
        seconds >= breakSettings.intervalMinutes * 60L &&
        (snooze == null || now >= snooze.remindAtSeconds * 1000)
    val title = when {
        same -> if (saveError) "计时中 · 保存暂时失败" else "计时中"
        timerTaskId != null -> "另一项任务正在计时"
        else -> "还未开始计时"
    }
    val detail = buildString {
        when {
            same && guardRemainingMs > 0 -> append("手机管控中，剩余 ${formatDuration(guardRemainingMs)}。")
            same && guardEnabled -> append("计时中，但一小时手机管控还没开始；普通应用不会被拦截。")
            same && !guardEnabled -> append("计时中，但管控未生效：无障碍服务未开启，拦截不会发生。")
            timerTaskId != null && !same -> append("当前计时属于另一项任务。切换会先保存上一项已学时长，再开始这一项，不会重复累计。")
            else -> append("从今天的学习入口开始时会自动计时；只查看历史或未来安排不视为开始。")
        }
        if (same) {
            append(if (messagingAllowed) " 约定通讯应用放行仅限 QQ/微信整包可用，不读取聊天内容。" else " 严格专注：QQ/微信也暂不放行。")
            append(" 熄屏或离开研序不会自动判定为认真学习，计时以实际会话时长记。")
        }
        if (breakDue) append(" 已到休息提醒时间，可以延后，不会自动停表或扣时。")
    }
    val action = when {
        same && !(guardRemainingMs > 0) -> if (guardEnabled) "开启一小时管控" else "去开启无障碍"
        !same && timerTaskId != null -> "切换到这项任务"
        !same -> "开始专注"
        else -> ""
    }
    return FocusStatus(timerTaskId, same, guardEnabled, guardRemainingMs, messagingAllowed, breakDue, saveError, title, detail, action)
}

private fun formatDuration(ms: Long): String {
    val total = (ms.coerceAtLeast(0) + 999) / 1000
    return "%02d:%02d".format(total / 60, total % 60)
}
