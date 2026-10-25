package cn.yanxu.study.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import cn.yanxu.study.guard.endExternalPicker
import cn.yanxu.study.guard.launchExternalPicker
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.Encouragement
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.engine.resumeCard
import cn.yanxu.study.engine.courseActiveOn
import cn.yanxu.study.engine.ExamFocusMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

@Composable fun TodayScreen(vm: StudyViewModel,s: StudySnapshot,page:String="today",selectedDate:String?=null,onOpen:(String)->Unit={},openQuiz:((String)->Unit)?=null,onOpenHub:(Int)->Unit={},onOpenReview:()->Unit={},onOpenAi:()->Unit={},open: (String)->Unit) {
    val context=LocalContext.current
    var dateText by rememberSaveable { mutableStateOf(selectedDate ?: maxOf(LocalDate.now(),LocalDate.parse(s.profile.startDate)).toString()) }
    var dayDone by rememberSaveable { mutableStateOf(false) }
    val today by vm.today.collectAsState()
    var lastToday by rememberSaveable{mutableStateOf(today)}
    LaunchedEffect(today){if(dateText==lastToday)dateText=today;lastToday=today}
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val listState=rememberLazyListState()
    val scope=rememberCoroutineScope()
    var timetablePreview by rememberSaveable { mutableStateOf(false) }
    var programEdit by remember { mutableStateOf(false) }
    var replanPreview by remember { mutableStateOf<String?>(null) }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")){uri->
        context.endExternalPicker();if(uri!=null)vm.act("完整备份已导出"){vm.backups.export(uri)}
    }
    val date=LocalDate.parse(dateText)
    val tasks=s.tasks.filter{it.date==dateText && s.shownInCurrentPlan(it)}.sortedBy { t->s.assignments.find{it.taskId==t.id}?.startMinute ?: 1440 }
    val active=tasks.filter{it.status!="已延期"}
    val queued=s.pendingWork().filter{work->work.dueDate<=dateText && s.tasks.find{it.id==work.taskId}?.let{s.shownInCurrentPlan(it)}!=false}
    val planned=active.sumOf{it.minutes}
    val target=Planner.suggestedMinutes(s,date)
    val classes=s.courses.filter{s.courseActiveOn(it,date)}.sortedBy{it.startMinute}
    val actual=s.sessions.filter{it.date==dateText}.sumOf{it.seconds}/60
    val completed=active.count{it.status in listOf("已完成","等待复习")}
    val progress by animateFloatAsState(if(active.isEmpty())0f else completed.toFloat()/active.size,label="dailyProgress")
    val timerTask by vm.timerTask.collectAsState()
    val privacy by vm.privacyMask.collectAsState()
    val runningToday=if(date==LocalDate.now())active.firstOrNull{it.id==timerTask && !it.finished()} else null
    val nextTask=runningToday ?: active.firstOrNull{!it.finished()}
    val resume=s.resumeCard(dateText,timerTask)
    // 全部视图用焦点卡去重；筛选清单仍应包含当前任务，不能把唯一待办筛成空态。
    val visibleTasks=tasks.filter{filter!=0 || it.id!=nextTask?.id}.filter{when(filter){1->it.status !in listOf("已完成","等待复习","已延期");2->it.status in listOf("已完成","等待复习");else->true}}
    val days=ChronoUnit.DAYS.between(LocalDate.now(),LocalDate.parse(s.goal.examDate))
    val conf=androidx.compose.ui.platform.LocalConfiguration.current
    // 大字号或横屏时压缩头部，保证第一个任务仍在首屏可见。
    val compact=conf.screenHeightDp<520 || conf.fontScale>=1.25f
    LazyColumn(Modifier.fillMaxSize(),state=listState,contentPadding=PaddingValues(if(compact)16.dp else 24.dp),verticalArrangement=Arrangement.spacedBy(if(compact)12.dp else 18.dp)) {
        if(page=="today/continuations" && queued.isEmpty() && resume==null)item{Text("没有需要继续的学习记录。")}
        if(page=="today") {
        item {
            if(compact){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("研序 · ${date.format(DateTimeFormatter.ofPattern("M月d日 E",java.util.Locale.CHINA))}",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                    TextButton(onOpenAi){Text("AI 助手")}
                }
            } else {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("研序 / YANXU",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                    TextButton(onOpenAi){Text("AI 助手")}
                }
                Spacer(Modifier.height(12.dp))
                Text("把今天，学扎实。",style=MaterialTheme.typography.headlineMedium)
                Text("${date.format(DateTimeFormatter.ofPattern("M月d日 E",java.util.Locale.CHINA))} · ${Planner.phase(s,LocalDate.now())} · 距${if(s.goal.provisional)"预计" else ""}初试 ${maxOf(0,days)} 天",Modifier.padding(top=8.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        nextTask?.let{next->item{
            val running=timerTask==next.id
            val drafted=s.record<QuizDraft>("quiz-draft:${next.id}")?.selections?.any{it!=0}==true || s.versions.any{it.id=="task-note-draft:${next.id}"}
            val label=if(running)"暂停计时" else if(drafted)"继续刚才" else "开始专注"
            FocusHero(next,s,compact=compact,timing=running,primary=label,            onStart={
                when {
                    running -> vm.pauseTimer()
                    drafted -> open(next.id)
                    else -> {vm.enterTaskForStudy(next);open(next.id)}
                }
            },onOpen={open(next.id)},onQuiz=if(next.nodeId.startsWith("custom-"))null else openQuiz?.let{action->{action(next.id)}})
        }}
        }
        if(page=="today/continuations") {
        resume?.takeIf{it.taskId!=nextTask?.id}?.let{r->item{SurfaceCard{
            Text("继续上次 · ${r.title}",style=MaterialTheme.typography.titleMedium)
            Text("${r.reason} · ${r.detail}",style=MaterialTheme.typography.bodySmall)
            Text(r.nextStep,style=MaterialTheme.typography.bodyMedium)
            Text("重进不会重复计时，也不会生成第二个任务或推进完成游标。",style=MaterialTheme.typography.labelSmall)
            TextButton({open(r.taskId)}){Text("回到这里")}
        }}}
        }
        if(page=="today") {
        if(nextTask==null && active.isNotEmpty() && active.all{it.finished()})item{SurfaceCard{
            Text(if(date==LocalDate.now())"今天已完成" else "这一天的任务已完成",style=MaterialTheme.typography.titleMedium)
            val tomorrow=s.tasks.filter{it.date==date.plusDays(1).toString() && it.status!="已延期" && s.shownInCurrentPlan(it)}.minByOrNull{t->s.assignments.find{it.taskId==t.id}?.startMinute ?: 1440}
            Text(tomorrow?.let{"明天接着：${it.title}"} ?: "明天还没有排上的任务。书签会在下一次安排时继续。")
        }}
        }
        if(page=="today/continuations") {
        run {
            val resume=active.firstOrNull{t->t.id!=nextTask?.id && !t.finished() && (s.record<QuizDraft>("quiz-draft:${t.id}")?.selections?.any{it!=0}==true || s.versions.any{it.id=="task-note-draft:${t.id}"})}
            if(resume!=null)item{TextButton({open(resume.id)}){Text("继续刚才 · ${resume.title}")}}
        }
        }
        if(page=="today/capacity") {
        item{MotivationPanel(vm,initial=if((context as? android.app.Activity)?.intent?.getBooleanExtra("show-roast",false)==true)Voice.ROAST else Voice.ENCOURAGEMENT,canSwitch=true,masked=privacy)}
        item{TextButton({programEdit=true}){Text("每日容量口径 · 今日目标${target}分钟")}}
        }
        val lastBackup=s.record<Long>("last-external-backup") ?: 0L
        if(page=="today" && s.hasAnyLearning() && System.currentTimeMillis()-lastBackup>7L*86400000)item {
            EntryRow("me/backup-export",summary=if(lastBackup==0L)"还没有设备外备份" else "距上次备份已超过7天",onOpen=onOpen)
        }
        if(page=="today/progress") {
        item { DailyLineCard(s,dateText,masked=privacy){dayDone=true} }
        item {
            Column {
            Card(shape=RoundedCornerShape(28.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(22.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            Text(if(date==LocalDate.now())"今日学习节奏" else "当日学习节奏",style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(s.goal.school,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Box(Modifier.size(66.dp),contentAlignment=Alignment.Center) {
                            CircularProgressIndicator(progress={progress},modifier=Modifier.fillMaxSize(),strokeWidth=5.dp,trackColor=MaterialTheme.colorScheme.primary.copy(alpha=.12f))
                            Text("${(progress*100).toInt()}%",style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Metric("计划 · 分钟","$planned",Modifier.weight(1f))
                        Metric("有效 · 分钟","$actual",Modifier.weight(1f))
                        Metric("完成 · 任务","$completed / ${active.size}",Modifier.weight(1f))
                    }
                    Text("目标 $target 分钟 · 已完成 $completed / ${active.size} 项",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onPrimaryContainer)
                    // 旧的"起步 + 每天加 N 分钟 + 封顶"说明已经失效：强度由当天真实可排空档决定。
                    Text("每天英语至少 30 分钟，另一条主线在数学日与 408 日之间逐日交替；当天时长按真实空档安排。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            }
        }
        }
        // 旧的"整块学习说明 + 切换到 180 分钟"入口已经撤掉：现在没有起步时长，也没有 180 分钟封顶，
        // 强度由当天真实可排容量决定，不需要用户手动切换模式。
        if(page=="today/rollover") {
        if(RolloverRecord.all(s).none{it.date==dateText} && s.record<RolloverRecord>("task-notice:$dateText")==null)item{Text("这一天没有顺延记录。")}
        s.record<RolloverRecord>("task-notice:$dateText")?.let{notice->item{SurfaceCard{
            Text("还有${notice.moved.size}项任务没完成",style=MaterialTheme.typography.titleMedium)
            Text("自动顺延已关闭，原任务留在原日期，可继续学习或手动调整。")
            MotivationPanel(vm,Voice.ROAST,masked=privacy)
        }}}
        RolloverRecord.all(s).firstOrNull{it.date==dateText}?.let{record->item {SurfaceCard {
            Text("昨日欠下的，今天接着做",style=MaterialTheme.typography.titleMedium)
            Text("已保留 ${record.moved.size} 项续学记录，已排内容见今日清单。")
            MotivationPanel(vm,Voice.ROAST,masked=privacy)
            if(!record.notified)Text("系统通知未开启，狠话已留在这里。可在「我的」开启通知。",style=MaterialTheme.typography.bodySmall)
        } } }
        // 放不下的内容只在内部保留（PLAN06）：界面不展示放不下的清单。
        // 2.0.11 及更早的记录把“待安排：…”和别的说明混在一起，这里一并过滤掉。
        s.record<String>("plan-note:$dateText")?.lineSequence()?.filter{it.isNotBlank() && !it.contains("待安排：")}?.toList()
            ?.takeIf{it.isNotEmpty() && s.versions.none{it.id==FoundationHorizon.RECORD}}?.let{lines->item{SurfaceCard{
            Text("计划里的待办提示",style=MaterialTheme.typography.titleMedium)
            lines.forEach{Text(it,style=MaterialTheme.typography.bodySmall)}
        }}}
        }
        if(page=="today/continuations") {
        if(queued.isNotEmpty() && dateText==LocalDate.now().toString())item{SurfaceCard{
            val limit=s.record<Int>("recovery-limit:$dateText")
            Text("积压 ${queued.size} 项 · ${queued.sumOf{it.remainingMinutes}} 分钟",style=MaterialTheme.typography.titleMedium)
            Text(if(limit==null)"今天先做几项？其余留在待分配队列，不会删除，也不会被标成完成。" else "今天最多安排 $limit 项续学；其余仍保留在队列，随时可以再排。",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                TextButton({vm.act("今天先安排 1 项续学"){vm.repo.resumeToday(1)}}){Text("先做 1 项")}
                TextButton({vm.act("今天先安排 2 项续学"){vm.repo.resumeToday(2)}}){Text("2 项")}
                TextButton({vm.act("已安排全部续学"){vm.repo.resumeToday(99)}}){Text("全部")}
            }
        }}
        if(queued.isNotEmpty())item{SurfaceCard{
            Text("待分配续学 · ${queued.sumOf{it.remainingMinutes}}分钟",style=MaterialTheme.typography.titleMedium)
            Text("${queued.size}项内容尚未占用今日额度；额度或空闲不足时留到后续日期，不挤占课程和休息。")
            DetailDisclosure("查看剩余内容"){queued.forEach{work->
                val parent=s.tasks.firstOrNull{it.id==work.taskId}
                TextButton({open(work.taskId)}){Text("${parent?.title ?: "原任务"} · 剩余${work.remainingMinutes}分钟 · ${work.dueDate}起待安排")}
            }}
        }}
        }
        if(page=="today") {
        item {
            Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().padding(4.dp),verticalAlignment=Alignment.CenterVertically) {
                    IconButton({dateText=date.minusDays(1).toString()}){Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft,"前一天")}
                    AnimatedContent(date,Modifier.weight(1f),label="selectedDate") { day->
                        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
                            Text(day.format(DateTimeFormatter.ofPattern("M 月 d 日 · EEEE",java.util.Locale.CHINA)),style=MaterialTheme.typography.titleSmall)
                            if(day==LocalDate.now())Text("今天",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                        }
                    }
                    IconButton({dateText=date.plusDays(1).toString()}){Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,"后一天")}
                }
            }
            if(date!=LocalDate.now())TextButton({dateText=LocalDate.now().toString()}){Text("回到今天")}
        }
        }
        if(page=="today/capacity") {
        if(s.courses.isNotEmpty())item { SurfaceCard { DetailDisclosure("今日课表 · ${classes.size} 项课程") {
            val week=Math.floorDiv(ChronoUnit.DAYS.between(LocalDate.parse(s.profile.semesterStart),date),7)+1
            Text("你的课表 · "+if(week>0)"第 $week 周" else "学期尚未开始",style=MaterialTheme.typography.titleMedium)
            Text(if(ExamFocusMode.ignoresCourses(s))"课表照常显示；当前按「每天没有课」安排学习，不再为课程让路。" else if(s.courses.any{it.id.startsWith("personal:")})"已载入你提供的大学课表，学习任务避开课程与课前课后缓冲。" else "已按当前固定课程安排学习时间。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            classes.take(3).forEach{Text("${clock(it.startMinute)}–${clock(it.endMinute)}  ${it.name}",style=MaterialTheme.typography.bodyMedium)}
            if(classes.isEmpty())Text("这一天没有固定课程，按自己的节奏学习与休息。",style=MaterialTheme.typography.bodySmall)
            if(classes.size>3)DetailDisclosure("查看其余 ${classes.size-3} 项课程") {
                classes.drop(3).forEach{Text("${clock(it.startMinute)}–${clock(it.endMinute)}  ${it.name}",style=MaterialTheme.typography.bodyMedium)}
            }
        } }
        }
        if(s.versions.none{it.id==PERSONAL_TIMETABLE_VERSION})item { SurfaceCard {
            Text("你提供的课表已保存",style=MaterialTheme.typography.titleMedium)
            Text("载入前需核对它与现有手动任务的时间冲突，已有学习记录会保留。",style=MaterialTheme.typography.bodySmall)
            TextButton({timetablePreview=true}){Text("查看已提供的课表")}
        } }
        }
        if(page=="today") {
        if(timerTask!=null && timerTask!=nextTask?.id)item {
            Button({open(timerTask!!)},Modifier.fillMaxWidth()){Text("返回正在学习的任务")}
        }
        item { EntryRow("today/more",summary="进度、续学、课表与资料",onOpen={onOpen(it+"?date="+dateText)}) }
        item { Text(if(privacy)"今日进度已隐藏" else "已完成 $completed / ${active.size} 项 · $actual 分钟",style=MaterialTheme.typography.bodySmall) }
        item(key="task-filter") {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                Text("学习清单",style=MaterialTheme.typography.titleLarge)
                Text("${active.size} 项安排",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("全部","未完成","已完成").forEachIndexed { i,label->
                    FilterChip(filter==i,{
                        if(filter!=i){
                            val anchor=listState.layoutInfo.visibleItemsInfo.firstOrNull{it.key=="task-filter"}?.index
                            filter=i
                            // 切换后先露出结果，不把新增任务留在屏幕下方让用户再找。
                            if(anchor!=null)scope.launch{listState.animateScrollToItem(anchor)}
                        }
                    },label={Text(label)},leadingIcon=if(i==2)({Icon(Icons.Outlined.CheckCircle,null,Modifier.size(16.dp))}) else null)
                }
            }
        }
        if(tasks.isEmpty())item { SurfaceCard {
            Text("给今天留一点余地",style=MaterialTheme.typography.titleMedium)
            Text(if(date<LocalDate.now())"这一天没有学习安排或记录。" else if(Planner.freeSlots(s,date).isEmpty())"这一天没有可学习时段，给自己留出休息。" else "为剩余可用时段安排具体的学习目标。",style=MaterialTheme.typography.bodyMedium)
            if(date>=LocalDate.now())OutlinedButton({vm.act("计划已更新"){vm.repo.replanForward(date)}}){Text("生成本周任务")}
        } }
        else if(visibleTasks.isEmpty())item { SurfaceCard {
            val remaining=active.count{!it.finished()}
            val allDone=tasks.isNotEmpty() && remaining==0
            Text(when{
                filter==1 -> "「未完成」筛选下没有任务"
                filter==2 && completed==0 -> "还没有已完成的任务"
                filter==0 && nextTask!=null && !allDone -> "今天只需完成上面这一项"
                allDone -> "今天的任务都完成了"
                else -> "今天没有其他待办"
            },style=MaterialTheme.typography.titleMedium)
            Text(when{
                filter==1 -> "切换到「全部」可以看到今天已完成的记录。"
                filter==2 -> "完成一次学习后，记录会出现在这里。"
                nextTask!=null && !allDone -> "上面那张焦点卡就是今天剩下的内容，不需要在清单里再找。"
                allDone -> "可以结束今天，或去看看明天安排；不需要为了凑时长再加任务。"
                else -> "切换到「全部」查看当天的学习记录。"
            },style=MaterialTheme.typography.bodyMedium)
            if(nextTask!=null && filter==0)TextButton({open(nextTask!!.id)}){Text("回到当前任务")}
            if(filter!=0)TextButton({filter=0}){Text("查看全部任务")}
        } }
        visibleTasks.groupBy{task->s.assignments.find{it.taskId==task.id}?.startMinute?.let{when{it<720->"上午";it<1080->"下午";else->"晚上"}} ?: "待安排"}.forEach{(part,group)->
            item { Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(part,style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
                HorizontalDivider(Modifier.weight(1f),color=MaterialTheme.colorScheme.outlineVariant)
                Text("${group.sumOf{it.minutes}} 分钟",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            } }
            items(group,key={it.id}){task->
                val previous=group.getOrNull(group.indexOf(task)-1)?.let{t->s.assignments.find{it.taskId==t.id}}
                val assignment=s.assignments.find{it.taskId==task.id}
                Column(Modifier.animateItem(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    if(previous!=null && assignment!=null && assignment.startMinute-previous.endMinute in 5..30)
                        Text("休息 / 转换 ${assignment.startMinute-previous.endMinute} 分钟",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    TaskCard(task,s,onQuiz=if(task.nodeId.startsWith("custom-"))null else openQuiz?.let{action->{action(task.id)}}){open(task.id)}
                }
            }
        }
        }
        if(page=="today/capacity") {
        item {
            Column {
                Text("优先白天学数学、下午做编程、晚上学英语；有课时换到可用窗口。任务间休息至少5分钟，上课前后各留15分钟。",style=MaterialTheme.typography.bodySmall)
                val allocation=active.groupBy{t->s.nodes.find{it.id==t.nodeId}?.subjectId}.entries.joinToString(" · "){(id,ts)->"${subjectNames[id] ?: "其他"} ${ts.sumOf{it.minutes}}分"}
                if(allocation.isNotEmpty())Text(allocation,style=MaterialTheme.typography.bodySmall)
                Text("未来安排会根据真实掌握情况重算，前置知识未达标时先补基础。休息和上课不计入备考时长。",style=MaterialTheme.typography.bodySmall)
            }
            if(planned>target)Text("保留的学习记录或手动任务超过目标，请按精力调整；不会自动加量。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedButton({
                val from=maxOf(date,LocalDate.now(),LocalDate.parse(s.profile.startDate))
                var text=""
                vm.actResult({text=vm.repo.previewShift(from)}){err-> if(err==null)replanPreview=text else vm.message.value=err}
            },Modifier.fillMaxWidth()){Text("先看重排差异")}
        }
        }
    }
    if(dayDone)DayDoneDialog(vm,s,dateText){dayDone=false}
    if(programEdit)StudyProgramEditor(vm,s){programEdit=false}
    if(timetablePreview)PersonalTimetableEditor(vm){timetablePreview=false}
    replanPreview?.let{text->
        val from=maxOf(date,LocalDate.now(),LocalDate.parse(s.profile.startDate))
        TodayReplanPreview(vm,from,text){replanPreview=null}
    }
}

@Composable fun TodayReplanPreview(vm:StudyViewModel,from:LocalDate,text:String,close:()->Unit) {
    PagePortal("today/replan?date="+from+"&args="+entryArgs(text),close) {
        EntryForm(close,title={Text("重排前的差异")},text={Text(text,Modifier.verticalScroll(rememberScrollState()))},confirmButton={TextButton({
            close();vm.act("已保留学习记录，重新安排未开始任务"){vm.repo.plan(from,recalculate=true)}
        }){Text("确认重排")}},dismissButton={TextButton(close){Text("先不改")}})
    }
}

@Composable
private fun FocusHero(t:LearningTask,s:StudySnapshot,compact:Boolean,timing:Boolean,primary:String,onStart:()->Unit,onOpen:()->Unit,onQuiz:(()->Unit)?) {
    val node=s.nodes.find{it.id==t.nodeId}
    val a=s.assignments.find{it.taskId==t.id}
    val book=cn.yanxu.study.engine.StudyMaterials.fields(t.customSource)
    val heading=cn.yanxu.study.engine.StudyMaterials.focusHeading(t.customSource,t.title)
    val short=heading.first
    val bookShort=heading.second
    val locator=book["章节"]?.takeIf{it.isNotBlank()} ?: ""
    val range=book["范围"]?.takeIf{it.isNotBlank() && !it.startsWith("依赖")} ?: ""
    val quizEntry=s.quizEntry(t)
    val quizLabel=QuizLabels.action(quizEntry)
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
    if(!compact)Text(if(timing)"正在计时的就是这一件" else "现在只做这一件",style=MaterialTheme.typography.titleMedium)
    Card(onOpen,shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(if(compact)12.dp else 20.dp),verticalArrangement=Arrangement.spacedBy(if(compact)6.dp else 10.dp)) {
            if(compact){
                Text(short,Modifier.testTag("focus-task-title"),style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Button(onStart,Modifier.weight(1f).heightIn(min=48.dp).testTag("focus-task-primary")){Text(primary,maxLines=1)}
                    if(onQuiz!=null && quizLabel!=null)OutlinedButton(onQuiz,Modifier.weight(1f).heightIn(min=48.dp)){Text(quizLabel,maxLines=1)}
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                Text(a?.let{"${clock(it.startMinute)}–${clock(it.endMinute)}"} ?: "待安排",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.onPrimaryContainer)
                Text("${subjectNames[node?.subjectId] ?: "学习"} · ${t.minutes}分钟",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onPrimaryContainer)
            }
            if(!compact)Text(short,Modifier.testTag("focus-task-title"),style=MaterialTheme.typography.titleLarge,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if(bookShort.isNotBlank())Text(bookShort,style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=.85f))
            if(locator.isNotBlank() && !compact)Text(locator,style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=.85f))
            if(range.isNotBlank() && !compact)Text(range,style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=.85f))
            if(!compact)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                Button(onStart,Modifier.weight(1f).testTag("focus-task-primary")){Text(primary,maxLines=1)}
                if(onQuiz!=null && quizLabel!=null)OutlinedButton(onQuiz,Modifier.weight(1f)){Text(quizLabel)}
            }
            if(onQuiz!=null && quizLabel==null)Text(QuizLabels.short(quizEntry),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onPrimaryContainer)
            DetailDisclosure("完整书名、版本与材料") {
                Text(t.title,style=MaterialTheme.typography.bodyMedium)
                Text(cn.yanxu.study.engine.StudyMaterials.materialSummary(t.customSource),style=MaterialTheme.typography.bodySmall)
            }
        }
    }
    }
}




