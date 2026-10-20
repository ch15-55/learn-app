package cn.yanxu.study.ui

import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.yanxu.study.YanXuApp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.focusStatus
import cn.yanxu.study.guard.FocusGuardActivity
import kotlinx.coroutines.delay

/**
 * F09：状态栏只展示可核对的事实。计时和管控是两件事：
 * 没有授权时明确说“计时中、管控未生效”，不假装已经锁住手机。
 *
 * R03：管控说明压成一行 + 展开，不再用整块警告把书册和本步动作挤出首屏。
 */
@Composable
fun FocusStatusBar(vm: StudyViewModel, s: StudySnapshot, task: LearningTask, seconds: Long, timerTaskId: String?) {
    val context = LocalContext.current
    val guard = remember(context) { (context.applicationContext as YanXuApp).phoneGuard }
    var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(task.id) {
        while (true) { delay(1000); tick = SystemClock.elapsedRealtime() }
    }
    val enabled = remember(tick, task.id) { guard.enabled() }
    val remaining = remember(tick, task.id) { guard.remaining() }
    val messaging = remember(tick, task.id) { guard.messagingAllowed() }
    val saveError by vm.timerSaveError.collectAsState()
    val status = focusStatus(
        currentTaskId = task.id, timerTaskId = timerTaskId, guardEnabled = enabled,
        guardRemainingMs = remaining, messagingAllowed = messaging, seconds = seconds,
        breakSettings = s.breakSettings(), snooze = s.breakSnooze(task.id), saveError = saveError
    )
    SurfaceCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(status.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
            if (status.guardActive) Text("管控 ${(remaining / 60000 + 1)} 分钟", style = MaterialTheme.typography.labelLarge)
        }
        // R03：只有需要用户动作的状态才占第二行，而且只占一行。
        if (!status.guardEffective || !status.sameTask) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        !status.sameTask -> "这项任务还没开始计时"
                        enabled -> "管控已开启，拦截生效"
                        else -> "管控未生效：无障碍服务未开启"
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status.sameTask && !enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                TextButton({
                    when {
                        !status.sameTask -> vm.enterTaskForStudy(task)
                        !enabled -> context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        else -> context.startActivity(Intent(context, FocusGuardActivity::class.java))
                    }
                }) { Text(status.action, maxLines = 1) }
            }
        }
        if (status.saveError) Text("已学时长仍保留在本机会话里，恢复后自动重试保存；没有静默清空。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (task.finished() || task.status == "已延期") Text("这项任务已结束，不再开始新计时。", style = MaterialTheme.typography.labelSmall)
        DetailDisclosure("计时、管控与恢复说明") {
            Text(status.detail, style = MaterialTheme.typography.bodySmall)
            Text("计时事件按单调时钟记录，系统时间变化不会把时长改大；应用进程被杀后已保存到秒级切片，强制停止后无法自动恢复。", style = MaterialTheme.typography.labelSmall)
            if (!enabled) Text("无障碍服务未开启：拦截不会发生，但计时仍是真实的。可在系统设置里为研序开启无障碍。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            if (enabled) OutlinedButton({ context.startActivity(Intent(context, FocusGuardActivity::class.java)) }) { Text("查看本次管控") }
        }
    }
}
