package cn.yanxu.study.guard

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.datastore.preferences.core.stringPreferencesKey
import cn.yanxu.study.ui.settings
import cn.yanxu.study.ui.yanxuColorScheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.MainActivity
import cn.yanxu.study.YanXuApp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

class FocusGuardActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val themeFlow=remember{application.settings.data.map{it[stringPreferencesKey("theme")] ?: "system"}}
            val theme by themeFlow.collectAsState(initial="system")
            val dark=theme=="dark" || (theme=="system" && isSystemInDarkTheme())
            MaterialTheme(colorScheme=yanxuColorScheme(dark)) {
                GuardScreen()
            }
        }
    }
    @Composable private fun GuardScreen() {
        val guard = (application as YanXuApp).phoneGuard
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        var gate by remember { mutableStateOf<ExitGate?>(null) }
        var round by remember { mutableIntStateOf(1) }
        var message by remember { mutableStateOf("") }
        var messaging by remember{mutableStateOf(guard.messagingAllowed())}
        LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while(true) { now=SystemClock.elapsedRealtime(); delay(100) }
        } }
        val remaining = remember(now) { guard.remaining() }
        val enabled = remember(now) { guard.enabled() }
        LaunchedEffect(remaining==0L) { if(remaining==0L) gate=null }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(20.dp)) {
                Text("一小时手机管控",style=MaterialTheme.typography.headlineMedium)
                Text(if(remaining>0) "先把这一小时，还给你自己。" else "给这一小时一个明确的边界。")
                Text(if(remaining>0) "%02d:%02d".format((remaining+999)/1000/60,(remaining+999)/1000%60) else "60:00",
                    style=MaterialTheme.typography.displayLarge)
                Text(if(remaining>0 && enabled) "管控中 · 其他普通应用打开时将返回此页" else if(remaining>0) "管控已暂停拦截：无障碍服务未开启，倒计时仍在继续" else "尚未开始")
                Text("电话、锁屏、桌面、输入法、系统设置与授权界面保留可用。允许通讯时会放行整个QQ/微信，包括视频号；严格模式可整应用屏蔽，不读取聊天内容。")
                if(!enabled) {
                    Text("需要你手动开启“研序 · 手机管控”无障碍服务。授权包含窗口访问能力；研序仅取当前窗口所属应用的包名，不读取文字、聊天或输入，不保存或上传界面数据。")
                    Button({startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}) { Text("去开启无障碍服务") }
                }
                if(remaining<=0) {
                    Row{Checkbox(!messaging,{messaging=!it});Text("严格专注 · 本次也屏蔽QQ/微信")}
                    Button({message=if(guard.start(messaging)) "已开始一小时管控" else "请先开启无障碍服务后重试"; now=SystemClock.elapsedRealtime()},enabled=enabled) { Text("开始一小时管控") }
                } else {
                    if(guard.messagingAllowed())Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        OutlinedButton({openMessaging("com.tencent.mobileqq"){message=it}}) { Text("打开QQ") }
                        OutlinedButton({openMessaging("com.tencent.mm"){message=it}}) { Text("打开微信") }
                    }
                    OutlinedButton({gate=ExitGate(SystemClock.elapsedRealtime());round=1}) { Text("提前结束管控") }
                    Text("提前结束需要连续完成3次确认，每次等满3秒；选择继续专注会清空本轮退出进度。到时自动放行。",style=MaterialTheme.typography.bodySmall)
                }
                TextButton({startActivity(Intent(this@FocusGuardActivity,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));finish()}) { Text("返回研序学习") }
                if(message.isNotEmpty())Text(message)
                Text("这是自律辅助。关闭无障碍服务、强行停止或卸载研序会使拦截失效；系统后台限制也可能影响拦截。OPPO请在系统中允许研序后台运行。",style=MaterialTheme.typography.bodySmall)
            }
        }
        gate?.let { current ->
            val wait = current.waitMillis(now)
            val lines = listOf("刚想学习就要退出？别把这一小时又交给无尽的刷屏。",
                "书不会自己翻，题不会自己会。你现在逃开的，明天还得补。",
                "目标不会替你行动。最后问一次：真要亲手放弃刚刚留给自己的这一小时？")
            AlertDialog(onDismissRequest={gate=null},title={Text("第 $round / 3 次退出确认")},
                text={Text(lines[round-1]+if(wait>0) "\n\n先等 ${(wait+999)/1000} 秒，想清楚再点。" else "\n\n等待结束，你仍可以选择继续专注。")},
                confirmButton={TextButton({
                    if(current.confirm(SystemClock.elapsedRealtime())) { guard.stop();gate=null;message="本次管控已结束" }
                    else round=current.round
                    now=SystemClock.elapsedRealtime()
                },enabled=wait==0L){Text(if(wait>0) "等待 3 秒" else if(round==3) "确认结束管控" else "仍要退出，下一次确认")}},
                dismissButton={TextButton({gate=null}) {Text("继续专注")}})
        }
    }
    private fun openMessaging(pkg: String, error: (String)->Unit) {
        val launch=packageManager.getLaunchIntentForPackage(pkg)
        if(launch==null) {error("未找到该应用，请先安装官方QQ或微信");return}
        try {startActivity(launch)} catch (_: android.content.ActivityNotFoundException) {error("应用暂时无法打开")}
    }
}
