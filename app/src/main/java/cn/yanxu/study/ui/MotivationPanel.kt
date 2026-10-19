package cn.yanxu.study.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.rethrowIfCancelled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun MotivationPanel(vm:StudyViewModel,initial:Voice=Voice.ENCOURAGEMENT,canSwitch:Boolean=false,masked:Boolean=false) {
    if(masked){
        SurfaceCard { Text("个性话术已遮挡",style=MaterialTheme.typography.bodyMedium);Text("可在「我的 → 显示与提醒」关闭隐私遮挡。",style=MaterialTheme.typography.labelSmall) }
        return
    }
    var voice by rememberSaveable{mutableStateOf(initial.name)}
    val kind=Voice.valueOf(voice)
    var line by remember(kind){mutableStateOf<MotivationLine?>(null)}
    var changing by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(kind){runCatching{withContext(Dispatchers.IO){vm.repo.motivation.current(kind)}}.onSuccess{line=it}.onFailure{error->
        error.rethrowIfCancelled()
        vm.message.value="文案暂时无法读取，请检查存储空间后重试"
    }}
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        if(canSwitch)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Voice.entries.forEach{v->FilterChip(kind==v,{voice=v.name},label={Text(v.label)})}
        }
        line?.let{shown->
            Column(Modifier.fillMaxWidth().clickable(enabled=!changing && shown.remaining>0,role=Role.Button,onClickLabel="换一句${kind.label}") {
                changing=true
                scope.launch { try { line=withContext(Dispatchers.IO){vm.repo.motivation.next(kind)} ?: shown } catch(e:Exception){e.rethrowIfCancelled();vm.message.value="文案记录保存失败，请检查设备存储空间后重试"} finally {changing=false} }
            }.padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(shown.text,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.primary)
                Text(if(shown.remaining>0)"${kind.label} · 点一下换一句 · 还有${shown.remaining}句没看过" else "这组${vm.repo.motivation.size(kind)}句已全部看过，已停止切换，避免重复。",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
