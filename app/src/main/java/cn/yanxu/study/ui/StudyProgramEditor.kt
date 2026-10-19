package cn.yanxu.study.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.StudyProgram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable fun StudyProgramEditor(vm:StudyViewModel,s:StudySnapshot,close:()->Unit) {
    val previous=remember{StudyProgram.from(s) ?: StudyProgram(startDate=LocalDate.now().toString())}
    var enabled by remember{mutableStateOf(previous.enabled)}
    var initial by remember{mutableStateOf(previous.initialMinutes.toString())}
    var step by remember{mutableStateOf(previous.dailyStep.toString())}
    var ceiling by remember{mutableStateOf(previous.ceilingMinutes.toString())}
    var restart by remember{mutableStateOf(false)}
    AlertDialog(close,title={Text("小步学习与本学期重点")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row { Checkbox(enabled,{enabled=it});Text("启用本学期小步模式",Modifier.padding(top=12.dp)) }
        Text("每块按科目定长：数学90、408 60、英语/C++ 45、政治30；同一科目一天最多两块，第二块至少45分钟；当天预算不足90分钟时集中一块并按天轮换科目。每块至少15分钟，含5题小测。")
        Field("当前起步总时长（25–360分钟）",initial,{initial=it})
        Row {listOf(25,120,180,240).forEach{m->TextButton({initial=m.toString();if((ceiling.toIntOrNull() ?: 0)<m)ceiling=m.toString()}){Text("$m")}}}
        Field("稳定完成后每天加（1–10分钟）",step,{step=it})
        Field("逐渐达到的每日目标（不超过600分钟）",ceiling,{ceiling=it})
        val growthDays=runCatching{((ceiling.toInt()-initial.toInt()).coerceAtLeast(0)+step.toInt()-1)/step.toInt()}.getOrNull()
        growthDays?.let{Text(if((ceiling.toIntOrNull() ?: 0)<=(initial.toIntOrNull() ?: 0))"起步已经等于上限，达标后不会再自动加长。" else "按每次达标后加量，约需${it}个达标日达到目标；可随时直接调整当前时长。")}
        Row { Checkbox(restart,{restart=it});Text("重新从今天计算达标天数",Modifier.padding(top=12.dp)) }
        Text(if(restart)"将放弃此前累计的达标天数，从今天重新起步。" else "只改增幅或上限时，保留原来的起步日和已经累计的达标天数。",style=MaterialTheme.typography.bodySmall)
        Text("前一天完成至少80%的安排、已做小测平均不低于60分时才加一点；漏学不追赶。课表、课前后15分钟和休息优先，空闲不足就少排。",style=MaterialTheme.typography.bodySmall)
        Text("未来安排按能稳定完成预览；真正到当天会重新核对。当前书的版本尚未核实时按章节定位，不填未经确认的纸书页码。",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton({vm.act("已按本学期重点重新安排未开始任务"){
        vm.repo.saveProgram(previous.copy(enabled=enabled,startDate=if(restart)LocalDate.now().toString() else previous.startDate,initialMinutes=initial.toInt(),dailyStep=step.toInt(),ceilingMinutes=ceiling.toInt()))
        withContext(Dispatchers.Main){close()}
    }}){Text("保存并重排")}},dismissButton={TextButton(close){Text("取消")}})
}
