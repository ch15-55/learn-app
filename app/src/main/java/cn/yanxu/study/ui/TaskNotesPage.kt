package cn.yanxu.study.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*

@Composable internal fun TaskNotesPage(vm:StudyViewModel,s:StudySnapshot,id:String,back:()->Unit) {
    val task=s.tasks.find{it.id==id} ?: return EntryPage("学习笔记",back){Text("任务已移除。")}
    val key="task-note-draft:$id"
    var note by rememberSaveable(id){mutableStateOf(s.record<String>(key) ?: task.note)}
    var epoch by remember(id){mutableIntStateOf(vm.currentDraftEpoch(key))}
    var sealed by remember(id){mutableStateOf(false)}
    var closing by remember{mutableStateOf(false)}
    val latestNote=rememberUpdatedState(note)
    val latestOfficial=rememberUpdatedState(task.note)
    val latestEpoch=rememberUpdatedState(epoch)
    val latestSealed=rememberUpdatedState(sealed)
    LaunchedEffect(note,epoch,sealed){if(!sealed){kotlinx.coroutines.delay(300);vm.flushText(key,epoch,note,task.note)}}
    DisposableEffect(id){onDispose{if(!latestSealed.value)vm.flushText(key,latestEpoch.value,latestNote.value,latestOfficial.value)}}
    val saveAndBack:()->Unit={
        if(sealed)back()
        else if(!closing) {
            closing=true;vm.flushText(key,epoch,note,task.note)
            vm.actResult({
                val current=vm.repo.snapshot()
                require((current.record<String>(key) ?: current.tasks.first{it.id==id}.note)==note){"笔记尚未保存，请重试"}
            }){error->closing=false;if(error==null)back() else vm.message.value=error}
        }
    }
    BackHandler{saveAndBack()}
    EntryPage("学习笔记",saveAndBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text(task.title,style=MaterialTheme.typography.titleMedium)
            Field("错因 / 学习笔记",note,{sealed=false;note=it},single=false)
            val stored=s.record<String>(key)
            Text(if(sealed)"笔记已保存" else if(stored==note || (stored==null && note==task.note))"笔记草稿已保存" else "正在保存笔记草稿",style=MaterialTheme.typography.bodySmall)
            if(task.finished())Button({
                epoch=vm.bumpDraftEpoch(key);sealed=true
                vm.actResult({
                    val current=vm.repo.dao.tasks().first{it.id==id}
                    vm.repo.dao.putTasks(listOf(current.copy(note=note)))
                    vm.repo.dao.deleteVersion(key)
                }){error->if(error==null)vm.message.value="补充笔记已保存" else {sealed=false;vm.message.value=error}}
            }){Text("保存笔记")}
        }
    }
}
