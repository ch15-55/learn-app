package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import cn.yanxu.study.data.*
import java.time.LocalDate

@Composable fun FinishTaskDialog(s:StudySnapshot,task:LearningTask,node:SyllabusNode,close:()->Unit,save:(BookProgress?,(String?)->Unit)->Unit) {
    val saved=s.progress(node.id)
    val paper=task.customSource.startsWith("书籍：") && node.subjectId!="cpp"
    var last by rememberSaveable(task.id){mutableStateOf("")}
    var locator by rememberSaveable(task.id){mutableStateOf(saved.locator)}
    var finished by rememberSaveable(task.id,saved.sectionIndex){mutableStateOf(false)}
    var error by rememberSaveable{mutableStateOf("")}
    var saving by rememberSaveable(task.id){mutableStateOf(false)}
    val future=runCatching{LocalDate.parse(task.date)>LocalDate.now()}.getOrDefault(false)
    AlertDialog(onDismissRequest={if(!saving)close()},title={Text(if(paper)"记住实际做到哪里" else "保存这一小步")},text={Column(Modifier.verticalScroll(rememberScrollState())){
        if(future)Text("这项排在未来日期。现在提交会被拒绝，请先调整到实际学习日期。",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        if(paper){
            Text("按实际完成情况确认，下次直接从这里接着做。这一步没做纸书题就填0；还不知道下一题编号时不要编一个。")
            Text("完成勾选只针对当前第${saved.sectionIndex+1}节。只读讲解时不要勾整节完成。保存后若进入下一节，勾选会取消。",style=MaterialTheme.typography.bodySmall)
            Field("本次最后完成的题号（未做填0）",last,{last=it},numeric=true,error=error.takeIf{it.contains("题号")})
            Field("下次接着读的章节 / 页码 / 段句",locator,{locator=it})
            Row(Modifier.fillMaxWidth().toggleable(value=finished,role=Role.Checkbox,onValueChange={if(!saving)finished=it}),verticalAlignment=Alignment.CenterVertically){
                Checkbox(finished,null)
                Text("本小节讲解与配套练习全部完成")
            }
        } else Text("记录本次成绩与独立程度，薄弱内容会进入复习。")
        if(error.isNotBlank()&&!error.contains("题号"))Text(error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton({
        if(saving)return@TextButton
        val end=last.toIntOrNull()
        if(paper && (end==null || end<0 || end>99_999)){error="请填写实际题号，未做填0";return@TextButton}
        if(paper && locator.isBlank()){error="请填写下次接着读的位置";return@TextButton}
        val next=if(!paper || end==0)saved.nextExercise.trim() else (end!!+1).toString()
        val cursor=nextExerciseError(next)
        if(paper && cursor!=null){error=cursor;return@TextButton}
        error=""
        saving=true
        val progress=if(paper)saved.copy(nextExercise=next,locator=locator.trim(),sectionFinished=finished) else null
        save(progress){err->
            saving=false
            if(err!=null)error=err
        }
    },enabled=!saving){Text(if(saving)"保存中…" else "确认并完成")}},dismissButton={TextButton({if(!saving)close()}){Text("继续学习")}})
}
