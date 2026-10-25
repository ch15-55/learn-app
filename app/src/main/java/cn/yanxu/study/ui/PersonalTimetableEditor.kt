package cn.yanxu.study.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun PersonalTimetableEditor(vm: StudyViewModel,close: ()->Unit) {
    PagePortal("plan/personal",close) {
    val preset=remember{vm.repo.personalTimetable()}
    val snapshot by vm.state.collectAsState()
    val courses=snapshot?.courses.orEmpty()
    val stored=snapshot?.record<List<PeriodTime>>(PERSONAL_PERIOD_RECORD)
    val applied=remember(courses,preset,stored){appliedPeriodTimes(courses,preset,stored)}
    val appliedSemester=snapshot?.profile?.semesterStart?.takeIf{applied!=null}
    var semester by rememberSaveable{mutableStateOf(appliedSemester ?: preset["semesterStart"].asString)}
    val templateStarts=preset.getAsJsonArray("periodPairs").map{clock(it.asJsonArray[0].asInt)}
    val templateEnds=preset.getAsJsonArray("periodPairs").map{clock(it.asJsonArray[1].asInt)}
    val timesSaver=listSaver<SnapshotStateList<String>,String>(save={it.toList()},restore={it.toMutableStateList()})
    val starts=rememberSaveable(saver=timesSaver){mutableStateListOf<String>().apply{addAll(applied?.map{clock(it.start)} ?: templateStarts)}}
    val ends=rememberSaveable(saver=timesSaver){mutableStateListOf<String>().apply{addAll(applied?.map{clock(it.end)} ?: templateEnds)}}
    var pending by rememberSaveable{mutableStateOf<List<String>?>(null)}
    fun proposed()=(0..4).map{PeriodTime(parseClock(starts[it]),parseClock(ends[it]))}
    EntryForm(close,title={Text("确认你的课程安排")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text(if(applied!=null)"已加载当前应用的学期与课时。恢复初始模板只改这张表，确认后才会写入。" else "还没有已应用的个人课表，下面是内置模板。",style=MaterialTheme.typography.bodySmall)
        Field("第1周周一 YYYY-MM-DD",semester,{semester=it})
        TextButton({
            semester=preset["semesterStart"].asString
            templateStarts.forEachIndexed{i,v->starts[i]=v}
            templateEnds.forEachIndexed{i,v->ends[i]=v}
        }){Text("恢复初始模板")}
        (0..4).forEach{i->
            Text("第${i*2+1}–${i*2+2}节",style=MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Field("开始",starts[i],{starts[i]=it},Modifier.weight(1f))
                Field("结束",ends[i],{ends[i]=it},Modifier.weight(1f))
            }
        }
        HorizontalDivider()
        preset.getAsJsonArray("courses").forEach{entry->
            val c=entry.asJsonObject
            val weeks=c.getAsJsonArray("ranges").joinToString("、"){r->val a=r.asJsonArray;"${a[0].asInt}–${a[1].asInt}周"+when(a[2].asInt){1->"(单)";2->"(双)";else->""}}
            Text("周${c["day"].asInt} 第${c["from"].asInt}–${c["to"].asInt}节 · ${c["name"].asString}")
            Text("$weeks · ${c["room"].asString}",style=MaterialTheme.typography.bodySmall)
        }
    }},confirmButton={TextButton({
        val lines=runCatching{describeTimetableChanges(appliedSemester,applied,semester,proposed(),courses,preset)}.getOrElse{listOf(it.message ?: "请检查时间")}
        if(lines.singleOrNull()=="与当前已应用的课表相同。")vm.message.value="与当前课表相同，没有覆盖"
        else pending=lines
    }){Text("查看差异并应用")}},dismissButton={TextButton(close){Text("关闭")}})
    pending?.let{lines->Confirm("应用这些课表差异？",lines.joinToString("\n")+"\n\n只会按上面的差异写入。已有学习记录若与新课表冲突，会拒绝并保持原课表。",{pending=null},{
        vm.act("课表已按差异应用，学习任务已避开课程"){
            vm.repo.applyPersonalTimetable(proposed(),semester)
            withContext(Dispatchers.Main){pending=null;close()}
        }
    })}
    }
}
