package cn.yanxu.study.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.IntensiveSchedule
import cn.yanxu.study.engine.StudyProgram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * 容量口径编辑器。
 *
 * 旧的"起步 25 分钟、每天加 2 分钟、封顶 180 分钟"整块撤掉：强度改由
 * [IntensiveSchedule] 按当天真实可排容量的 90% 决定，没有起步也没有封顶。
 * 这里只保留与新口径真正相关的内容：
 * - 启用双主线排程（[StudyProgram.enabled]）；
 * - 排程起始日（[StudyProgram.startDate]：从哪天开始排，也是逐日交替的锚点）；
 * - 只读事实：英语保底分钟、双主线逐日交替的分支、每天时长的算法、一轮目标日、当前可用时间。
 *
 * 旧字段 initialMinutes / dailyStep / ceilingMinutes 只是兼容读取，活动排程不再使用：
 * 保存时原样带回，不清零也不填成非法值，validate() 不会因此失败，界面也不再显示"每天加 2 分钟"。
 */
@Composable fun StudyProgramEditor(vm:StudyViewModel,s:StudySnapshot,close:()->Unit) {
    PagePortal("me/capacity",close) {
    // 没有排程记录时用一份干净的默认值：兼容字段不写 25/2/180，避免把旧的"起步/加量/封顶"数字又种回去。
    val previous=remember{StudyProgram.from(s) ?: StudyProgram(startDate=LocalDate.now().toString(),initialMinutes=0,dailyStep=0,ceilingMinutes=0)}
    var enabled by rememberSaveable{mutableStateOf(previous.enabled)}
    var startDate by rememberSaveable{mutableStateOf(previous.startDate)}
    val perDay=(1..7).map{ AvailabilityTemplate.mergedMinutes(s.availability,it) }
    val restDays=s.availability.filter{it.rest}.map{it.dayOfWeek}.distinct().size
    val weekMinutes=perDay.sum()
    EntryForm(close,title={Text("每日容量口径与排程起始日")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row { Checkbox(enabled,{enabled=it});Text("启用双主线排程",Modifier.padding(top=12.dp)) }
        Text("每天英语实际学习至少 ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟：词汇和阅读都要有实质安排，不只是提醒或打卡。")
        Text("另一条主线逐日交替：数学日 = 高数、线代、概率三支都学；408 日 = 数据结构、操作系统、计组、计网四支都学。当天该分支都会排上。")
        Text("每天时长 = 当天真实可排容量 × ${(IntensiveSchedule.TARGET_UTILIZATION*100).toInt()}%，向下取整到 5 分钟。容量已经扣掉课程、换课缓冲、你的挡期和休息日，所以课多的一天自然少排，空课白天才是真正能用的时间。没有起步，也没有封顶。")
        Text("一轮目标 ${FoundationHorizon.ROUND_ONE_END}。当天放不下的内容只进内部记录，界面上不展示欠账或缺口清单，也不算完成。")
        Text("当前可用时间：每周共 $weekMinutes 分钟（平均每天 ${weekMinutes/7} 分钟）${if(restDays>0)"；其中 $restDays 天是你自己标出的休息日，不安排学习" else ""}。可用时间在「计划 → 课表与时间」里改。",style=MaterialTheme.typography.bodySmall)
        Field("排程起始日 YYYY-MM-DD",startDate,{startDate=it})
        Text("起始日之前不排学习；它也是数学日 / 408 日逐日交替的锚点。",style=MaterialTheme.typography.bodySmall)
        TextButton({startDate=LocalDate.now().toString()}){Text("改成今天")}
    }},confirmButton={TextButton({
        val parsed=runCatching{LocalDate.parse(startDate)}.getOrNull()
        if(parsed==null){vm.message.value="请填写正确的排程起始日 YYYY-MM-DD";return@TextButton}
        vm.act("已按新的容量口径重新安排未开始任务"){
            vm.repo.saveProgram(previous.copy(enabled=enabled,startDate=parsed.toString()))
            withContext(Dispatchers.Main){close()}
        }
    }){Text("保存并重排")}},dismissButton={TextButton(close){Text("取消")}})
    }
}
