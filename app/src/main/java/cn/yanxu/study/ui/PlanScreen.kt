package cn.yanxu.study.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import cn.yanxu.study.guard.endExternalPicker
import cn.yanxu.study.guard.launchExternalPicker
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.WeekendCourses
import cn.yanxu.study.engine.objectiveEvidence
import java.time.LocalDate
import java.time.temporal.IsoFields
import java.util.UUID

@Composable fun PlanScreen(vm:StudyViewModel,s:StudySnapshot,onOpen:(String)->Unit,openQuiz:((String)->Unit)?=null,open:(String)->Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("计划",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
            TextButton({onOpen("plan/manage")},Modifier.heightIn(min=48.dp).testTag("entry:plan/manage")){Text("计划管理")}
        }
                val today=LocalDate.now();val until=today.plusDays(14).toString()
                val upcoming=s.tasks.filter{it.date>=today.toString() && it.date<until && s.shownInCurrentPlan(it)}.groupBy{it.date}.toSortedMap()
                LazyColumn(contentPadding=PaddingValues(horizontal=16.dp,vertical=4.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    if(upcoming.isEmpty())item { SurfaceCard { Text("近 14 天还没有可显示的安排",style=MaterialTheme.typography.titleMedium);Text("确认课表与学习窗口后，更新全程基础计划。",style=MaterialTheme.typography.bodyMedium) } }
                    upcoming.forEach { (date,tasks)->
                        item(key="date:$date"){Text(date,Modifier.padding(top=4.dp),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)}
                        items(tasks.sortedBy{t->s.assignments.find{it.taskId==t.id}?.startMinute ?: 1440},key={it.id}){DraggableTask(vm,s,it,openQuiz,open)}
                    }
                    item { DetailDisclosure("如何调整学习安排") { Text("这里只显示近14天。更远的每天任务在全程计划里。后续任务为预排，前置未达标时先巩固。点击可编辑；长按上下拖动，每移动48dp调整15分钟，冲突时保留原安排。",style=MaterialTheme.typography.bodySmall) } }
                }
    }
}

@Composable fun PlanReplanScreen(vm:StudyViewModel,s:StudySnapshot) {
    var preview by rememberSaveable{mutableStateOf<String?>(null)}
    val from=maxOf(LocalDate.now(),LocalDate.parse(s.profile.startDate))
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item{Text("先检查差异，再确认重排；已有学习记录会保留。")}
        item{Button({var text="";vm.actResult({text=vm.repo.previewShift(from)}){error->if(error==null)preview=text else vm.message.value=error}}){Text("查看重排差异")}}
        preview?.let{text->item{Text(text)};item{Button({preview=null;vm.act("全程基础计划已更新"){vm.repo.planFoundation(from)}}){Text("确认重排")}}}
        if(s.record<ReplanBackup>("replan-undo")!=null)item{TextButton({vm.act("已撤回上一次重排"){vm.repo.undoReplan()}}){Text("撤回上次重排")}}
    }
}

@Composable private fun DraggableTask(vm: StudyViewModel,s: StudySnapshot,task: LearningTask,quiz:((String)->Unit)?,open: (String)->Unit) {
    val assignment=s.assignments.find{it.taskId==task.id}
    var drag by remember(task.id){mutableFloatStateOf(0f)}
    var dragError by remember(task.id){mutableStateOf<String?>(null)}
    val step=with(LocalDensity.current){48.dp.toPx()}
    val modifier=if(assignment==null)Modifier else Modifier.graphicsLayer(translationY=drag).pointerInput(task.id,assignment.startMinute) {
        detectDragGesturesAfterLongPress(onDragCancel={drag=0f},onDragEnd={
            val change=kotlin.math.round(drag/step).toInt()*15;drag=0f
            if(change!=0)vm.actResult({
                vm.repo.moveTask(task,LocalDate.parse(task.date),assignment.startMinute+change,task.minutes,task.title,task.note,task.customSource)
            }){err->
                if(err==null)vm.message.value="任务时间已调整"
                else dragError=err
            }
        }){change,amount->change.consume();drag+=amount.y}
    }
    val now=java.time.LocalTime.now()
    val quizState=if(task.nodeId.startsWith("custom-"))null else s.quizEntry(task)
    Card(onClick={open(task.id)},modifier=modifier.fillMaxWidth().testTag("plan-task:${task.id}"),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            FlowRow(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(assignment?.let{clock(it.startMinute)+"–"+clock(it.endMinute)} ?: "待安排",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                Text(subjectNames[s.nodes.find{it.id==task.nodeId}?.subjectId] ?: "学习",style=MaterialTheme.typography.labelMedium)
                Text("${task.minutes} 分钟",style=MaterialTheme.typography.labelMedium)
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(task.title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                Icon(Icons.AutoMirrored.Outlined.ArrowForward,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.primary)
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(planTaskStatusLabels(task,assignment,quizState,s.isCarried(task),LocalDate.now(),now.hour*60+now.minute).joinToString(" · "),Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                QuizLabels.action(quizState.orEmpty())?.takeIf{quiz!=null}?.let{label->TextButton({quiz?.invoke(task.id)}){Text(label)}}
            }
        }
    }
    dragError?.let{reason->AlertDialog({dragError=null},title={Text("这次拖动没有改期")},text={Text("$reason\n原安排还在。可以打开这项，用表单改日期或开始时间。")},confirmButton={TextButton({dragError=null;open(task.id)}){Text("打开这项去调整")}},dismissButton={TextButton({dragError=null}){Text("保留原安排")}})}
}

/** Display labels only; filtering, scheduling, drag and task identities remain at their existing call sites. */
internal fun planTaskStatusLabels(task:LearningTask,assignment:TaskAssignment?,quizState:String?,carried:Boolean,today:LocalDate,minute:Int):List<String> = buildList {
    add(task.status)
    if(task.finished() && task.status!="已完成")add("已完成")
    if(!task.finished() && task.status!="已延期") {
        if(task.minutes<15)add("时长少于15分钟")
        if(assignment?.date==today.toString() && minute>=assignment.startMinute && minute<assignment.endMinute)add("当前时段")
    }
    if(!task.finished() && task.status!="已延期" && assignment!=null && (assignment.date<today.toString() || assignment.date==today.toString() && assignment.endMinute<minute))add("已过计划时间")
    if(carried)add(if(assignment==null)"顺延待安排" else "上次未完成")
    when(quizState){
        QuizMiss.NO_SCOPE->add("材料待定位")
        QuizMiss.VOCAB_WAITING->add("词汇材料待补充")
        null,"answer","review"->Unit
        else->add(QuizLabels.short(quizState))
    }
}.distinct()

@Composable fun KnowledgeTree(vm: StudyViewModel,s: StudySnapshot,open:(String)->Unit={}) {
    var subject by rememberSaveable{mutableStateOf("math")};var search by rememberSaveable{mutableStateOf("")}
    var selected by remember{mutableStateOf<SyllabusNode?>(null)}
    var editing by remember{mutableStateOf<SyllabusNode?>(null)}
    var adding by remember{mutableStateOf(false)}
    val nodes=s.nodes.filter{it.subjectId==subject && (search.isBlank() || (it.title+it.objective).contains(search))}
    LazyColumn(contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) { subjectNames.forEach{(id,name)->FilterChip(subject==id,{subject=id},label={Text(name)})} } }
        item { Field("搜索知识点",search,{search=it}); if(search.isNotBlank())TextButton({search=""}){Text("清除搜索")}; Text("知识结构参考年份写在各知识点上。考试日期以「我的」里的目标为准，教材封面年份单独记录。",style=MaterialTheme.typography.bodySmall) }
        item { OutlinedButton({adding=true}){Text("添加自定义知识点")} }
        if(nodes.isEmpty())item { SurfaceCard { Text("没有找到相关知识点",style=MaterialTheme.typography.titleMedium);Text("试试更短的关键词，或切换科目。",style=MaterialTheme.typography.bodyMedium);TextButton({search=""}){Text("清除搜索")} } }
        nodes.groupBy{it.chapter}.forEach { (chapter,items)->
            item { Text(chapter,style=MaterialTheme.typography.titleMedium) }
            items(items,key={it.id}) { node->
                val m=s.mastery.find{it.nodeId==node.id};val review=s.reviews.find{it.nodeId==node.id}
                Card(onClick={selected=node},modifier=Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(node.title);Text("${Planner.stateLabel(s,m)}${review?.let{" · ${it.dueDate}复习"} ?: ""}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                } }
            }
        }
    }
    selected?.let { n->KnowledgeNodePage(vm,s,n,{selected=null},open)}
    if(editing!=null || adding)SyllabusEditor(vm,s,editing,subject){editing=null;adding=false}
}

@Composable fun KnowledgeNodePage(vm:StudyViewModel,s:StudySnapshot,n:SyllabusNode,close:()->Unit,open:(String)->Unit) {
    PagePortal("plan/node/"+RouteIds.encode(n.id),close) {
        var editing by remember{mutableStateOf(false)}
        val m=s.mastery.find{it.nodeId==n.id}
        var level by rememberSaveable(n.id){mutableIntStateOf(m?.state ?: 0)};var basis by rememberSaveable(n.id){mutableStateOf("")}
        EntryForm({close()},title={Text(n.title)},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(n.objective);Text(n.exercises);Text("前置：${n.prerequisites.split(',').mapNotNull{p->s.nodes.find{it.id==p}?.title}.joinToString("、").ifBlank{"无"}}")
            cn.yanxu.study.engine.OwnedBooks.location(n.id,1)?.let{Text("已核对教材目录：${cn.yanxu.study.engine.OwnedBooks.book(n.id)} · $it",style=MaterialTheme.typography.bodySmall)}
            Text("教材目录核对与官方考试大纲核验分别记录；未来年度大纲尚未核实，不标为已核实。",style=MaterialTheme.typography.bodySmall)
            Text("依据：${m?.basis ?: "尚无练习记录"}")
            if(n.subjectId=="cs")Text("计算题 ${m?.calculation ?: 0}% · 算法题 ${m?.algorithm ?: 0}% · 综合题 ${m?.comprehensive ?: 0}%（已录入样本）")
            Text("最近学习 / 复习：${m?.lastDate?.ifBlank{"尚无"} ?: "尚无"}")
            val nodeEvidence=s.objectiveEvidence(n.id)
            if(nodeEvidence.isEmpty())Text("依据卡：还没有实际作答记录；不编造解释。",style=MaterialTheme.typography.bodySmall)
            else{
                Text("掌握度依据（点开原记录）",style=MaterialTheme.typography.labelLarge)
                nodeEvidence.take(6).forEach{e->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Text("${e.date} · ${e.mode} · ${e.accuracy}% · ${e.independenceText}${if(e.objective) "" else " · 非客观"}",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                        TextButton({open(e.taskId)}){Text("原记录")}
                    }
                }
                Text("单题已会不等于整个知识点掌握；这里只列真实记录。",style=MaterialTheme.typography.labelSmall)
            }
            TextButton({editing=true}){Text("编辑知识内容 / 前置关系")}
            Choice("手动纠正掌握度",Planner.masteryLabels,level,{level=it});Field("纠正依据",basis,{basis=it},single=false)
            var reviewError by rememberSaveable(n.id){mutableStateOf("")}
            OutlinedButton({
                reviewError=""
                vm.actResult({vm.repo.scheduleReview(n.id,LocalDate.now().plusDays(1))}){err->
                    if(err==null){vm.message.value="已加入复习安排";close()}
                    else reviewError=err
                }
            }){Text("加入明日复习")}
            if(reviewError.isNotBlank())Text(reviewError,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        }},confirmButton={TextButton({vm.act("掌握度已纠正"){
            require(basis.isNotBlank()){ "请填写纠正依据" }
            vm.repo.dao.putMastery(listOf((m ?: MasteryRecord(n.id)).copy(state=level,basis="手动确认：$basis")))
            vm.repo.planFoundation(LocalDate.now().plusDays(1))
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){close()}
        }}){Text("保存纠正")}},dismissButton={TextButton({close()}){Text("关闭")}})
        if(editing)SyllabusEditor(vm,s,n,n.subjectId){editing=false}
    }
}

@Composable fun SyllabusEditor(vm: StudyViewModel,s: StudySnapshot,node: SyllabusNode?,subject: String,close: ()->Unit) {
    PagePortal("plan/node-edit?args="+entryArgs(listOf(node?.id.orEmpty(),subject)),close) {
    var title by rememberSaveable{mutableStateOf(node?.title ?: "")};var chapter by rememberSaveable{mutableStateOf(node?.chapter ?: "自定义章节")}
    var objective by rememberSaveable{mutableStateOf(node?.objective ?: "")};var exercises by rememberSaveable{mutableStateOf(node?.exercises ?: "")}
    var resource by rememberSaveable{mutableStateOf(node?.resource ?: "")};var prerequisites by rememberSaveable{mutableStateOf(node?.prerequisites ?: "")}
    var year by rememberSaveable{mutableStateOf((node?.syllabusYear ?: 2026).toString())}
    val csTracks=listOf("计组" to "co","计网" to "net","操作系统" to "os","数据结构" to "ds","只记录，暂不排进本学期" to "unclassified")
    val customNode=node==null || node.id.startsWith("custom-")
    var track by rememberSaveable{mutableIntStateOf(csTracks.indexOfFirst{node?.parentId=="custom:${it.second}"}.let{if(it>=0)it else csTracks.lastIndex})}
    EntryForm(close,title={Text("编辑知识点")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("知识点 ID：${node?.id ?: "保存时生成"}",style=MaterialTheme.typography.bodySmall)
        Field("名称",title,{title=it});Field("章节",chapter,{chapter=it});Field("学习目标",objective,{objective=it},single=false)
        Field("练习类型与数量",exercises,{exercises=it},single=false);Field("合法材料来源 / 教材章节",resource,{resource=it})
        Field("前置知识点 ID（英文逗号分隔）",prerequisites,{prerequisites=it});Field("参考大纲年份",year,{year=it},numeric=true)
        if(subject=="cs" && customNode){
            Choice("408归属",csTracks.map{it.first},track,{track=it})
            Text("计组、计网、操作系统、数据结构会进入对应学期计划。只记录则不会静默排进没有配额的分支。前置依赖仍会校验。教材年份和考试年份不在这里填写。",style=MaterialTheme.typography.bodySmall)
        }
    }},confirmButton={TextButton({vm.act("知识点已保存"){
        val parent=when{
            node!=null && !node.id.startsWith("custom-")->node.parentId
            subject=="cs"->"custom:${csTracks[track].second}"
            else->"custom"
        }
        val updated=node?.copy(title=title,chapter=chapter,objective=objective,exercises=exercises,resource=resource,prerequisites=prerequisites,syllabusYear=year.toInt(),verified=false,parentId=parent)
            ?: SyllabusNode("custom-${UUID.randomUUID()}",subject,parent,title,chapter,prerequisites,objective,exercises,5,resource,"注意前置条件与独立完成",(s.nodes.maxOfOrNull{it.order} ?: 0)+1,syllabusYear=year.toInt())
        vm.repo.saveNode(updated);kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){close()}
    }}){Text("保存")}},dismissButton={TextButton(close){Text("取消")}})
    }
}

@Composable fun HorizonScreen(vm: StudyViewModel, s: StudySnapshot, open: (String)->Unit) {
    val summary=s.record<cn.yanxu.study.engine.FoundationSummary>(FoundationHorizon.RECORD)
    val horizon=s.tasks.filter{s.identity(it).origin==FoundationHorizon.ORIGIN && it.status!="已延期" && s.shownInCurrentPlan(it)}
    var month by rememberSaveable{mutableStateOf("全部")}
    var track by rememberSaveable{mutableStateOf("全部")}
    var round by rememberSaveable{mutableStateOf("全部")}
    var openWeek by rememberSaveable{mutableStateOf("auto")}
    val listState=rememberLazyListState()
    val filtered=FoundationHorizon.filterTasks(horizon,month,track,round)
    val weeks=filtered.groupBy { t->
        val d=LocalDate.parse(t.date)
        "%d-W%02d".format(d.get(IsoFields.WEEK_BASED_YEAR),d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
    }.toSortedMap()
    val today=LocalDate.now()
    val todayWeek="%d-W%02d".format(today.get(IsoFields.WEEK_BASED_YEAR),today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
    val shown=when(openWeek){"auto"->if(todayWeek in weeks)todayWeek else weeks.keys.firstOrNull().orEmpty();"none"->"";else->openWeek}
    LazyColumn(state=listState,contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {
            SurfaceCard {
                if(summary==null){
                    Text("还没有全程计划",style=MaterialTheme.typography.titleMedium)
                    Text("更新后会排到最后一条学习线的基础预计结束，并给先完成的学习线安排二轮。预测进度不会改写书签和掌握记录。")
                } else {
                    Text(if(summary.complete && summary.foundationEnd.isNotBlank())"一轮目标预计 ${summary.foundationEnd} 结束" else "当前计划 · 一轮目标 ${FoundationHorizon.ROUND_ONE_END}",style=MaterialTheme.typography.titleMedium)
                    Text(summary.examNote,style=MaterialTheme.typography.bodySmall)
                    Text(summary.capacityNote,style=MaterialTheme.typography.bodySmall)
                    if(summary.previousEnd.isNotBlank() || summary.changedTasks>0)Text("上次预计结束 ${summary.previousEnd.ifBlank{"尚无"}}，这次调整了 ${summary.changedTasks} 项未开始任务。已有学习和题目快照保留。",style=MaterialTheme.typography.bodySmall)
                }
                Button({vm.act("全程基础计划已更新"){vm.repo.planFoundation(maxOf(LocalDate.now(),LocalDate.parse(s.profile.startDate)))}}){Text("更新全程基础计划")}
            }
        }
        summary?.tracks?.groupBy{it.parent}?.forEach { (parent,rows)->
            val done=rows.sumOf{it.realDone};val total=rows.sumOf{it.total}
            item { Text("$parent  ${done}/${total}"+(if(rows.all{it.realDone==it.total && it.total>0})" 基础已完成" else " 基础未完成"),style=MaterialTheme.typography.titleMedium) }
        }
        summary?.tracks?.let { rows->
            items(rows,key={"track:"+it.id}) { row->
                SurfaceCard {
                    Text("${row.name} · 实际${if(row.actualRound==2)"二轮" else "一轮"} · ${row.realDone}/${row.total} · ${row.status}",style=MaterialTheme.typography.titleSmall)
                    Text("预计基础结束 ${row.projectedFoundationEnd.ifBlank{"随当前计划"}} · ${if(row.actualRound==2)"已进入二轮" else "预计进入二轮"} ${row.projectedRound2Start.ifBlank{"随当前计划"}} · 二轮任务 ${row.round2Placed} 项",style=MaterialTheme.typography.bodySmall)
                    Text("开始 ${row.opens} · 时段在第20周前为已确认，之后为预计",style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            val months=listOf("全部")+horizon.map{it.date.take(7)}.distinct().sorted()
            val tracks=listOf("全部" to "全部")+ (summary?.tracks?.map{it.id to it.name} ?: emptyList())
            Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){months.forEach{m->FilterChip(month==m,{month=m},label={Text(if(m=="全部")m else m)})}}
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){tracks.forEach{(id,name)->FilterChip(track==id,{track=id},label={Text(name)})}}
                // 2026-10-23 起还有第三类轮次「拓展」：周末六门课的任务，不属于考研基础/二轮口径。
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf("全部","基础","二轮","二轮巩固",WeekendCourses.KIND).forEach{r->FilterChip(round==r,{round=r},label={Text(r)})}}
                TextButton({month="全部";track="全部";round="全部";openWeek="auto"}){Text("清除筛选")}
            }
        }
        if(filtered.isEmpty())item{Text(if(horizon.isEmpty())"更新全程计划后，这里按周列出每天的任务。" else "这个筛选下没有任务。")}
        weeks.forEach { (week,tasks)->
            item(key="week:$week") {
                SurfaceCard {
                    TextButton({openWeek=if(shown==week)"none" else week}){Text(if(shown==week)"收起 $week" else "$week · ${tasks.size}项")}
                    if(shown==week)tasks.sortedWith(compareBy({it.date},{s.assignments.find{a->a.taskId==it.id}?.startMinute ?: 0})).forEach { t->
                        val start=s.assignments.find{it.taskId==t.id}?.startMinute
                        TextButton({open(t.id)},Modifier.fillMaxWidth()){
                            Column(Modifier.fillMaxWidth()) {
                                Text("${t.date} ${start?.let{clock(it)} ?: "未定时"} · ${FoundationHorizon.slotLabel(s,LocalDate.parse(t.date))} · ${t.kind} · ${t.minutes}分钟",style=MaterialTheme.typography.labelMedium)
                                Text(t.title,style=MaterialTheme.typography.bodyMedium)
                                Text(FoundationHorizon.sourceField(t.customSource,"范围").ifBlank{FoundationHorizon.sourceField(t.customSource,"小节")},style=MaterialTheme.typography.bodySmall,maxLines=2)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable fun CurriculumScreen(vm: StudyViewModel) {
    val s by vm.state.collectAsState()
    val snapshot=s ?: return
    val grouped=snapshot.tasks.filter{it.date>=LocalDate.now().toString() && it.status!="已延期" && snapshot.shownInCurrentPlan(it)}.groupBy{it.date}
    LazyColumn(contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item{Text("本学期先稳住高数、计组、计网、C++和英语词汇阅读。时间与当天计划一致，先前未完成的小节沿书签继续。")}
        grouped.toSortedMap().forEach{(date,tasks)->item{SurfaceCard{Text("$date · ${tasks.sumOf{it.minutes}}分钟");tasks.forEach{Text(it.title)}}}}
        item{Text("当前一轮目标到 ${cn.yanxu.study.engine.FoundationHorizon.ROUND_ONE_END}。排得下的任务在「全程」。学期重点仍是高数、计组、计网、C++ 和英语。")}
    }
}

@Composable fun CourseScreen(vm: StudyViewModel,s: StudySnapshot) {
    var editor by remember{mutableStateOf<CourseSchedule?>(null)};var add by remember{mutableStateOf(false)}
    var availability by remember{mutableStateOf(false)};var deleting by remember{mutableStateOf<CourseSchedule?>(null)}
    var screenshot by remember{mutableStateOf<CourseSchedule?>(null)}
    var personal by remember{mutableStateOf(false)}
    var importing by remember{mutableStateOf(false)}
    var blocking by remember{mutableStateOf(false)}
    var examWeek by remember{mutableStateOf(false)}
    var academic by remember{mutableStateOf(false)}
    var semesterSwitch by remember{mutableStateOf(false)}
    LazyColumn(contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { Text("课程、实验和作业先占用时间，备考任务只使用剩余窗口。推导/整篇阅读优先完整时段，不被碎片切半；短任务仍可使用零碎时间。支持单双周、周次范围和单日安排。",style=MaterialTheme.typography.bodySmall) }
        item { EntryRow("plan/course/new",title="添加课程 / 临时安排",onOpen=LocalEntryNavigation.current?.open ?: {}) }
        item { EntryRow("plan/personal",title="查看 / 应用我的课表",onOpen=LocalEntryNavigation.current?.open ?: {}) }
        val courseGroups=s.courses.groupBy{it.name to it.dayOfWeek}.entries.sortedWith(compareBy({it.key.second},{it.key.first})).toList()
        items(courseGroups,key={it.key.first+"|"+it.key.second}){entry->
            val rows=entry.value.sortedBy{it.firstWeek}
            SurfaceCard {
                Text(entry.key.first,style=MaterialTheme.typography.titleMedium)
                Text("星期 ${entry.key.second} · ${rows.size} 段教学周",style=MaterialTheme.typography.labelMedium)
                rows.forEach{c->
                    Text("${c.exactDate.ifBlank{"第${c.firstWeek}–${c.lastWeek}周 · ${listOf("每周","单周","双周")[c.parity]}"}} · ${clock(c.startMinute)}–${clock(c.endMinute)}")
                    Text(c.category,style=MaterialTheme.typography.bodySmall)
                    Text("编辑这一条只改第${c.firstWeek}–${c.lastWeek}周，同名课程的其他周次不变。",style=MaterialTheme.typography.bodySmall)
                    if(c.attachment.isNotBlank())TextButton({screenshot=c}){Text("查看原始课表截图")}
                    Row { TextButton({editor=c}){Text("编辑这段周次")};TextButton({deleting=c}){Text("删除这段")} }
                }
            }
        }
        if(s.courses.isEmpty())item{Text("尚未添加课程。请先确认大学课程与作业占用时间。")}
        item { EntryRow("plan/windows",onOpen=LocalEntryNavigation.current?.open ?: {}) }
    }
    if(add || editor!=null)CourseEditor(vm,editor,{add=false;editor=null})
    if(availability)AvailabilityEditor(vm,s){availability=false}
    if(personal)PersonalTimetableEditor(vm){personal=false}
    if(importing)TimetableImportScreen(vm,s){importing=false}
    if(blocking)BlockTimeDialog(vm,s){blocking=false}
    if(examWeek)ExamWeekDialog(vm,s){examWeek=false}
    if(academic)AcademicCalendarDialog(vm,s){academic=false}
    if(semesterSwitch)SemesterSwitchDialog(vm,s){semesterSwitch=false}
    screenshot?.let{c->EvidenceViewer(vm,EvidenceImage("course", "",c.attachment,0)){screenshot=null}}
    deleting?.let{c->Confirm("删除这项安排？",c.name,{deleting=null},{vm.act("安排已删除"){vm.repo.dao.deleteCourse(c.id);kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){vm.refreshScheduleAfterSave(LocalDate.now())}};deleting=null})}
}

@Composable fun CourseEditor(vm: StudyViewModel,c: CourseSchedule?,close: ()->Unit) {
    PagePortal("plan/course/"+RouteIds.encode(c?.id ?: "new"),close) {
    var name by rememberSaveable{mutableStateOf(c?.name ?: "")};var day by rememberSaveable{mutableStateOf((c?.dayOfWeek ?: 1).toString())}
    var start by rememberSaveable{mutableStateOf(clock(c?.startMinute ?: 480))};var end by rememberSaveable{mutableStateOf(clock(c?.endMinute ?: 600))}
    var first by rememberSaveable{mutableStateOf((c?.firstWeek ?: 1).toString())};var last by rememberSaveable{mutableStateOf((c?.lastWeek ?: 20).toString())}
    var parity by rememberSaveable{mutableIntStateOf(c?.parity ?: 0)};var exact by rememberSaveable{mutableStateOf(c?.exactDate ?: "")}
    var category by rememberSaveable{mutableStateOf(c?.category ?: "大学课程")}
    var attachment by rememberSaveable{mutableStateOf(c?.attachment ?: "")}
    var preview by rememberSaveable{mutableStateOf(false)}
    val context=LocalContext.current
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->
        context.endExternalPicker();if(uri!=null)vm.act{
        val file=vm.repo.importCourseImage(uri);kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){attachment=file;preview=true}
    }}
    EntryForm(close,title={Text(if(c==null)"添加时间安排" else "编辑时间安排")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Field("课程 / 安排名称",name,{name=it});Field("类型：课程、实验、作业、考试周等",category,{category=it})
        Field("星期（1–7）",day,{day=it},numeric=true);Field("开始 HH:mm",start,{start=it});Field("结束 HH:mm",end,{end=it})
        Field("开始周次",first,{first=it},numeric=true);Field("结束周次",last,{last=it},numeric=true)
        Text("保存后只更新这一条周次规则，并检查与已有学习的冲突。",style=MaterialTheme.typography.bodySmall)
        Choice("重复规则",listOf("每周","单周","双周"),parity,{parity=it})
        Field("单次日期 YYYY-MM-DD（留空则按周重复）",exact,{exact=it})
        OutlinedButton({context.launchExternalPicker{picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}}){Text("导入课表截图并手动核对")}
        Text("截图作为参考保存，不自动识别。请核对上方课程、周次和时间后保存。",style=MaterialTheme.typography.bodySmall)
        if(attachment.isNotBlank())TextButton({preview=true}){Text("查看已选截图")}
    }},confirmButton={TextButton({vm.act("安排已保存"){
        val a=parseClock(start);val b=parseClock(end);require(name.isNotBlank() && a<b && day.toInt() in 1..7 && first.toInt() in 1..104 && last.toInt()>=first.toInt())
        if(exact.isNotBlank())LocalDate.parse(exact)
        vm.repo.saveCourse(CourseSchedule(c?.id ?: UUID.randomUUID().toString(),name,day.toInt(),a,b,first.toInt(),last.toInt(),parity,exact,category,attachment),replan=false)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){close();vm.refreshScheduleAfterSave(LocalDate.now())}
    }}){Text("保存")}},dismissButton={TextButton(close){Text("取消")}})
    if(preview && attachment.isNotBlank())EvidenceViewer(vm,EvidenceImage("course","",attachment,0)){preview=false}
    }
}

private data class DayWindows(val rest:Boolean,val ranges:List<Pair<String,String>>)
@Composable fun AvailabilityEditor(vm: StudyViewModel,s: StudySnapshot,close: ()->Unit) {
    PagePortal("plan/windows",close) {
    fun load(day:Int):DayWindows {
        val rows=s.availability.filter{it.dayOfWeek==day}
        if(rows.any{it.rest})return DayWindows(true,emptyList())
        return DayWindows(false,rows.filterNot{it.rest}.map{clock(it.startMinute) to clock(it.endMinute)})
    }
    var day by rememberSaveable{mutableIntStateOf(1)}
    val draftsSaver=Saver<Map<Int,DayWindows>,String>(save={vm.repo.gson.toJson(it)},restore={vm.repo.gson.fromJson(it,object:com.google.gson.reflect.TypeToken<Map<Int,DayWindows>>(){}.type)})
    var drafts by rememberSaveable(stateSaver=draftsSaver){mutableStateOf((1..7).associateWith{load(it)})}
    val current=drafts.getValue(day)
    fun update(next:DayWindows){drafts=drafts+mapOf(day to next)}
    EntryForm(close,title={Text("学习窗口与休息日")},text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row(Modifier.horizontalScroll(rememberScrollState())){(1..7).forEach{d->FilterChip(day==d,{day=d},label={Text("周$d")})}}
        Text("这里写的是你当天可以学习的整段时间；课程、换课缓冲和你的挡期会在排程时另外扣掉。标成休息日的那天不安排学习。",style=MaterialTheme.typography.bodySmall)
        Text("切换星期会留下这一天还没保存的修改。一次保存会写入所有改过的星期。",style=MaterialTheme.typography.bodySmall)
        var hinted by rememberSaveable{mutableStateOf(setOf<Int>())}
        Row(Modifier.fillMaxWidth().toggleable(value=current.rest,role=androidx.compose.ui.semantics.Role.Checkbox,onValueChange={checked->
            if(!checked && current.ranges.isEmpty()){update(current.copy(rest=false,ranges=listOf("19:00" to "21:00")));hinted=hinted+day}
            else update(current.copy(rest=checked))
        }),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
            Checkbox(current.rest,null);Text("这一天不安排学习（休息日）")
        }
        if(current.rest)Text("休息日是你自己明确挡下的时间，系统不会自动把它改回来；当天没有合法容量时，理由会记在内部，不会伪称已经排满。",style=MaterialTheme.typography.bodySmall)
        if(!current.rest){
            if(day in hinted)Text("已放上一段 19:00–21:00，保存前不会写入。可以改时间，或重新标成休息日。",style=MaterialTheme.typography.bodySmall)
            current.ranges.forEachIndexed{index,range->
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Field("开始",range.first,{value->update(current.copy(ranges=current.ranges.toMutableList().also{it[index]=value to range.second}))},Modifier.weight(1f))
                    Field("结束",range.second,{value->update(current.copy(ranges=current.ranges.toMutableList().also{it[index]=range.first to value}))},Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                TextButton({update(current.copy(ranges=current.ranges+("19:00" to "21:00")))}){Text("添加一段时间")}
                if(current.ranges.isNotEmpty())TextButton({update(current.copy(ranges=current.ranges.dropLast(1)))}){Text("去掉最后一段")}
            }
        }
        TextButton({
            val source=drafts.getValue(day)
            drafts=drafts+(1..5).associateWith{source.copy(ranges=source.ranges.toList())}
        }){Text("把这一天复制到周一至周五")}
        Text("保存后这一天完全按你写的时间安排：默认模板里的其它时段不会自动补回来，也不会被改宽。",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton({vm.act("学习窗口已保存"){
        val initial=(1..7).associateWith{load(it)}
        val changed=drafts.filter{(d,value)->value!=initial[d]}
        require(changed.isNotEmpty()){"没有需要保存的修改"}
        val values=changed.mapValues{(d,value)->
            if(value.rest)listOf(StudyAvailability("rest-$d",d,0,1440,true))
            else value.ranges.mapIndexed{i,range->
                val start=parseClock(range.first);val end=parseClock(range.second,allowEndOfDay=true);require(start<end){"${range.first}–${range.second} 跨过午夜或顺序不对。请拆成今天到 24:00，以及下一天从 00:00 起的另一段，不会自动改成 00:00。"}
                StudyAvailability("window-$d-$i",d,start,end)
            }.also{require(it.isNotEmpty()){"请至少保留一段时间，或标成休息日"}}
        }
        vm.repo.saveAvailabilityAll(values,replan=false)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){close();vm.refreshScheduleAfterSave(LocalDate.now())}
    }}){Text("保存改过的星期")}},dismissButton={TextButton(close){Text("关闭")}})
    }
}

