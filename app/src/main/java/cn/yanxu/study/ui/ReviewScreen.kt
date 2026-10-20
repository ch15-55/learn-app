package cn.yanxu.study.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.Encouragement
import cn.yanxu.study.engine.defaultExamMax
import cn.yanxu.study.engine.inclusiveDays
import cn.yanxu.study.engine.isRedoAttempt
import cn.yanxu.study.engine.firstObjectiveIds
import cn.yanxu.study.engine.isSelfReport
import cn.yanxu.study.engine.toggleAnswer
import cn.yanxu.study.engine.filterWrongQuestions
import cn.yanxu.study.engine.allPaperBatches
import cn.yanxu.study.engine.paperWrongs
import cn.yanxu.study.engine.revisitNumbers
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

@Composable fun ReviewScreen(vm: StudyViewModel,s: StudySnapshot,onOpenHub:(Int)->Unit={},onAskAi:(String)->Unit={},onOpenAiSettings:()->Unit={},open: (String)->Unit) {
    var tab by rememberSaveable{mutableIntStateOf(0)}
    Column(Modifier.fillMaxSize()) {
        val started=s.sessions.any{it.seconds>0} || s.attempts.isNotEmpty() || s.reflections.isNotEmpty() || s.exams.isNotEmpty() || s.wrong.isNotEmpty() || s.images.isNotEmpty()
        PageHeader(if(started)"看见真正的进步。" else "第一条记录，从这里开始。",if(started)"把时间、练习与理解，慢慢积累成进步。" else "还没有学习记录。完成今天这一小步后，再来看看留下了什么。","学习回顾 / REVIEW")
        ScrollableTabRow(tab,edgePadding=16.dp,containerColor=MaterialTheme.colorScheme.background,divider={}){listOf("学习报告","错题与复习","每日复盘","考试记录").forEachIndexed{i,t->Tab(tab==i,{tab=i},text={Text(t)})}}
        PageContent(tab,Modifier.weight(1f).fillMaxWidth()) { page-> when(page) {
            0 -> Statistics(vm,s)
            1 -> WrongAndReview(vm,s,open,onOpenHub,onAskAi,onOpenAiSettings)
            2 -> ReflectionScreen(vm,s)
            3 -> ExamsScreen(vm,s,open)
        } }
    }
}

@Composable fun Statistics(vm: StudyViewModel, s: StudySnapshot) {
    val privacy by vm.privacyMask.collectAsState()
    if (privacy) {
        LazyColumn(contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { SurfaceCard {
                Text("隐私遮挡已开启", style = MaterialTheme.typography.titleMedium)
                Text("学习报告里的正确率、完成数、有效时长、掌握计数和个性话术已隐藏；错题练习、任务入口和材料仍可使用。", style = MaterialTheme.typography.bodyMedium)
                Text("可在「我的 → 显示与提醒」关闭遮挡。截图权限不是遮挡的替代：这里隐藏的是应用内文字本身。", style = MaterialTheme.typography.labelSmall)
            } }
        }
        return
    }
    var range by rememberSaveable{mutableIntStateOf(7)};var customStart by rememberSaveable{mutableStateOf(LocalDate.now().minusDays(6).toString())}
    var customEnd by rememberSaveable{mutableStateOf(LocalDate.now().toString())}
    val startTyped=if(range==0)runCatching{LocalDate.parse(customStart)}.getOrNull() else null
    val endTyped=if(range==0)runCatching{LocalDate.parse(customEnd)}.getOrNull() else null
    val end=if(range==0)(endTyped ?: LocalDate.now()) else LocalDate.now()
    val start=if(range==0)(startTyped ?: end.minusDays(6)) else end.minusDays(range.toLong()-1)
    val rangeError=when {
        range!=0 -> null
        startTyped==null -> "开始日期格式无效，请用 YYYY-MM-DD"
        endTyped==null -> "结束日期格式无效，请用 YYYY-MM-DD"
        start.isAfter(end) -> "结束日期不能早于开始日期"
        inclusiveDays(start,end)>366 -> "区间最多 366 天（含首尾）"
        else -> null
    }
    val valid=rangeError==null
    val sessions=s.sessions.filter{it.date>=start.toString() && it.date<=end.toString()}
    val attempts=s.attempts.filter{it.date>=start.toString() && it.date<=end.toString()}
    val tasks=s.tasks.filter{it.date>=start.toString() && it.date<=end.toString()}
    // 同一份内容顺延后，原任务不再是“另一份待完成内容”。
    val superseded=tasks.filter{it.status=="已延期" && s.tasks.any{c->s.identity(c).parentId==it.id}}
    val effective=tasks-superseded
    val finished=effective.filter{it.status in listOf("已完成","等待复习")}
    val firstIds=s.attempts.firstObjectiveIds()
    val basicFirst=attempts.filter{it.id in firstIds && it.mode=="知识点小测"}
    val appliedFirst=attempts.filter{it.id in firstIds && it.mode=="应用小测"}
    val retakes=attempts.filter{(it.mode=="知识点小测" || it.mode=="应用小测") && it.id !in firstIds}
    val selfReport=attempts.filter{it.isSelfReport()}
    val redo=attempts.filter{it.isRedoAttempt()}
    fun summary(rows:List<PracticeAttempt>)=if(rows.isEmpty())"暂无样本" else "${rows.map{it.accuracy}.average().toInt()}%（${rows.size}次）"
    fun accuracy(subject: String): String { val a=(basicFirst+appliedFirst).filter{x->s.nodes.any{it.id==x.nodeId && it.subjectId==subject}};return summary(a) }
    LazyColumn(contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) { listOf(7,30,90,0).forEach{d->FilterChip(range==d,{range=d},label={Text(if(d==0)"自定义" else "$d 天")})} } }
        if(range==0)item{Field("开始 YYYY-MM-DD",customStart,{customStart=it});Field("结束 YYYY-MM-DD",customEnd,{customEnd=it})}
        if(!valid)item{Text(rangeError!!,color=MaterialTheme.colorScheme.error)}
        else {
            item { TimeCalibrationCard(s) }
            item { WeeklySuggestionCard(vm,s) }
            item { SurfaceCard {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Metric("有效学习","${sessions.sumOf{it.seconds}/60} 分钟");Metric("完成内容","${finished.size} / ${effective.size}") }
                Text("基础首测 ${summary(basicFirst)} · 应用首测 ${summary(appliedFirst)} · 复测 ${summary(retakes)} · 错题重做 ${summary(redo)} · 自评 ${summary(selfReport)}")
                Text("数字只统计这一时间段里已经保存的记录。当前掌握和待复习是现在的状态，不混进上面的百分比。",style=MaterialTheme.typography.bodySmall)
                Text("独立首测 ${(basicFirst+appliedFirst).count{it.independence==0}} 次 · 当前基础掌握 ${s.mastery.count{it.state in 2..4}} / ${s.nodes.size} 个知识点")
                val covered=s.nodes.count{n->val p=s.progress(n.id);p.sectionIndex>0 || p.completedUnits>0 || p.locator.isNotBlank()}
                Text("已有书签或完成记录的知识点 $covered / ${s.nodes.size}。这是覆盖记录，不是预测分。",style=MaterialTheme.typography.bodySmall)
                val independentDays=(basicFirst+appliedFirst).filter{it.independence==0}.groupBy{it.date}.toSortedMap()
                if(independentDays.size>=2){
                    val dates=independentDays.keys.toList()
                    val earlier=independentDays.getValue(dates[dates.size-2]).map{it.accuracy}.average().toInt()
                    val later=independentDays.getValue(dates.last()).map{it.accuracy}.average().toInt()
                    Text("${dates[dates.size-2]} 的独立首测 $earlier%，${dates.last()} 的独立首测 $later%。两天分开计算，不合成一个分数。",style=MaterialTheme.typography.bodySmall)
                }
                Text("完成率 ${if(effective.isEmpty())0 else finished.size*100/effective.size}% · 已顺延的同一份内容不重复计入分母。",style=MaterialTheme.typography.bodySmall)
            } }
            item { SurfaceCard {
                Text("每日有效学习时间",style=MaterialTheme.typography.titleMedium)
                val dates=(0..ChronoUnit.DAYS.between(start,end).toInt()).map{start.plusDays(it.toLong()).toString()}
                val values=dates.map{d->sessions.filter{it.date==d}.sumOf{it.seconds}/60f};val max=(values.maxOrNull() ?: 1f).coerceAtLeast(1f)
                val color=MaterialTheme.colorScheme.primary
                Canvas(Modifier.fillMaxWidth().height(120.dp)) {
                    val width=size.width/values.size
                    values.forEachIndexed{i,v->drawLine(color,Offset(width*(i+.5f),size.height),Offset(width*(i+.5f),size.height-v/max*size.height),strokeWidth=(width*.58f).coerceIn(1f,16f),cap=StrokeCap.Round)}
                }
                Text(if(values.all{it==0f})"$start — $end · 暂无有效学习记录" else "$start — $end · 最高 ${values.maxOrNull()?.toInt() ?: 0} 分钟",style=MaterialTheme.typography.bodySmall)
            } }
            item { Section("各科质量与时间") {
                subjectNames.forEach{(id,name)->
                    val minutes=sessions.filter{x->s.tasks.find{it.id==x.taskId}?.let{t->s.nodes.find{it.id==t.nodeId}?.subjectId==id} ?: false}.sumOf{it.seconds}/60
                    Text("$name · $minutes 分钟 · 正确率 ${accuracy(id)}")
                    LinearProgressIndicator(progress={if(sessions.sumOf{it.seconds}==0L)0f else minutes.toFloat()/(sessions.sumOf{it.seconds}/60).coerceAtLeast(1)},Modifier.fillMaxWidth())
                }
            } }
            item { Section("错因与复习") {
                Text("待复习 ${s.reviews.count{it.dueDate<=end.toString()}} 个 · 尚未独立重做 ${s.wrong.count{!it.resolved}} 题")
                s.wrong.groupBy{it.errorType}.forEach{(type,items)->Text("$type · ${items.size} 题，其中 ${items.count{!it.resolved}} 题待重做")}
                if(s.wrong.isEmpty())Text("还没有错题记录。")
            } }
            item { SurfaceCard {
                Text(if(range==7)"本周报告 · 下周建议" else "阶段报告 · 下一步",style=MaterialTheme.typography.titleMedium)
                val actualMinutes=sessions.sumOf{it.seconds}/60
                val continuations=effective.count{s.identity(it).origin=="continuation"}
                val splitParents=superseded.size
                Text("计划 ${tasks.sumOf{it.minutes}} 分钟，实际 $actualMinutes 分钟；差异 ${actualMinutes-tasks.sumOf{it.minutes}} 分钟。")
                Text("本区间续学 $continuations 项；已顺延并有后续的原任务 $splitParents 项，只在原日期保留，不重复算进完成率。部分完成的剩余时间在首页待分配队列。",style=MaterialTheme.typography.bodySmall)
                Text(when{attempts.isEmpty()->"先完成一次独立练习并记录正确率，再判断掌握情况。";attempts.map{it.accuracy}.average()<80->"保持当前时长，减少新知识，优先重做错题与解释基础概念。";finished.size<tasks.size*.8->"先检查课程负担和任务难度，维持当前时长，不追赶积压任务。";else->"完成情况稳定；按自愿原则考虑小幅增加时长，继续保留复习与休息。"})
                Text("报告仅依据已保存记录；不推断录取概率。",style=MaterialTheme.typography.bodySmall)
            } }
        }
    }
}

@Composable fun WrongAndReview(vm: StudyViewModel,s: StudySnapshot,open: (String)->Unit,onOpenHub:(Int)->Unit={},onAskAi:(String)->Unit={},onOpenAiSettings:()->Unit={}) {
    val pendingFocus by vm.pendingFocus.collectAsState()
    val pendingWrongId: String? = remember(pendingFocus) {
        val pf = pendingFocus
        if (pf?.kind == "wrong") pf.id else null
    }
    var redo by remember{mutableStateOf<WrongQuestion?>(null)}
    var wrongFilter by rememberSaveable{mutableIntStateOf(2)}
    var wrongSubject by rememberSaveable{mutableStateOf("all")}
    var wrongError by rememberSaveable{mutableStateOf("all")}
    // W05：保存筛选与节点维度、个人难度共用同一份筛选条件。
    var wrongNodeIds by rememberSaveable{mutableStateOf(listOf<String>())}
    var wrongDifficulty by rememberSaveable{mutableStateOf(listOf<Int>())}
    var comparePicker by remember{mutableStateOf(false)}
    var compareIds by remember{mutableStateOf<List<String>>(emptyList())}
    var compareShow by remember{mutableStateOf(false)}
    var detailWrong by remember{mutableStateOf<WrongQuestion?>(null)}
    var materialWrong by remember{mutableStateOf<WrongQuestion?>(null)}
    var cardWrong by remember{mutableStateOf<WrongQuestion?>(null)}
    var evidenceNode by remember{mutableStateOf<SyllabusNode?>(null)}
    var bankOpen by rememberSaveable{mutableStateOf(false)}
    var vocabOpen by rememberSaveable{mutableStateOf(false)}
    var paperReviewIds by remember{mutableStateOf<List<String>>(emptyList())}
    val paperBatches=s.allPaperBatches()
    val todayText=LocalDate.now().toString()
    val status=when(wrongFilter){1->"unresolved";3->"new";2->"due";else->"all"}
    val visibleWrong=s.filterWrongQuestions(wrongSubject,status,wrongError,todayText)
        // W05：保存筛选里的节点 / 难度维度在主筛选基础上再缩范围。
        .filter { w -> wrongNodeIds.isEmpty() || w.nodeId in wrongNodeIds }
        .filter { w -> wrongDifficulty.isEmpty() || s.wrongMeta(w.id)?.personalDifficulty in wrongDifficulty }
    val notedToday=s.wrong.count{wrongNotedOn(it,todayText,s.record<String>("wrong-noted:${it.id}"))}
    LazyColumn(contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item {
            Text(if(notedToday==0)"今天还没有新错题。到期未解决的仍在下面。" else "今天新记 $notedToday 题。还没到复习日的也会列在这里。",style=MaterialTheme.typography.bodySmall)
            Text("默认同时显示到期未解决和今天新记的错题。重做前不展开答案。一次重做一道，不把多道错题合成预测分。",style=MaterialTheme.typography.bodySmall)
            val firstDue=s.wrong.filter{!it.resolved && it.dueDate<=LocalDate.now().toString()}.minByOrNull{it.dueDate}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if(firstDue!=null)TextButton({redo=firstDue}){Text("重做最早到期的一题")}
                TextButton({bankOpen=true}){Text("打开错题本 · 拍照/筛选/随机")}
                TextButton({vocabOpen=true}){Text("语境生词本")}
                TextButton({onOpenHub(0)}){Text("搜索全部记录")}
                TextButton({comparePicker=true},enabled=s.wrong.size>=2){Text("对照易混错题")}
            }
        }
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("全部","未解决","到期","今天新增").forEachIndexed{i,label->FilterChip(wrongFilter==i,{wrongFilter=i},label={Text(label)})}
            FilterChip(wrongSubject=="all",{wrongSubject="all"},label={Text("全部科目")})
            subjectNames.forEach{(id,name)->FilterChip(wrongSubject==id,{wrongSubject=id},label={Text(name)})}
        } }
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            val types=s.wrong.map{it.errorType}.distinct().sorted()
            FilterChip(wrongError=="all",{wrongError="all"},label={Text("全部错因")})
            types.forEach{type->FilterChip(wrongError==type,{wrongError=type},label={Text(type)})}
        } }
        item { SavedFiltersBar(vm,s,status,wrongSubject,wrongError,
            subjectIds = listOfNotNull(wrongSubject.takeIf{it!="all"}),
            errorTypes = listOfNotNull(wrongError.takeIf{it!="all"}),
            nodeIds = wrongNodeIds,
            personalDifficulty = wrongDifficulty
        ){filter->
            wrongFilter=when(filter.status){"unresolved"->1;"new"->3;"due"->2;else->0}
            wrongSubject=filter.normalized().subjectIds.firstOrNull() ?: "all"
            wrongError=filter.normalized().errorTypes.firstOrNull() ?: "all"
            wrongNodeIds=filter.normalized().nodeIds
            wrongDifficulty=filter.normalized().personalDifficulty
        } }
        if(visibleWrong.isEmpty()) item { SurfaceCard {
            Text("这组筛选下没有错题",style=MaterialTheme.typography.titleMedium)
            Text("没有为了凑结果跨出当前筛选补题。可以切回「全部」或清除错因筛选。",style=MaterialTheme.typography.bodySmall)
            TextButton({wrongFilter=0;wrongSubject="all";wrongError="all"}){Text("清除筛选")}
        } }
        items(visibleWrong,key={it.id}) { w->SurfaceCard {
            val snap=parseWrongSnapshot(w.solution)
            val node=s.nodes.find{it.id==w.nodeId}
            Text(node?.title ?: "知识点",style=MaterialTheme.typography.titleMedium)
            Text("${w.errorType} · ${if(w.resolved)"已独立重做" else "${w.dueDate}待重做"}")
            if(snap==null){
                Text("错因：${w.reason}")
                DetailDisclosure("对完后再看原来的思路"){Text(w.solution.ifBlank{"待补充"})}
            }else{
                Text("原题：${snap.question.prompt}",maxLines=3,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                snap.allAttempts.forEach{attempt->
                    val opts=attempt.options
                    Text(if(opts==null)"${attempt.date}：这次选择的下标还在，但当时的选项文字没有保存，不能可靠还原。"
                        else "${attempt.date}：选择了 ${attempt.selected.map{opts.getOrNull(it) ?: "（超出当时选项）"}.joinToString("、")}",style=MaterialTheme.typography.bodySmall)
                }
                Text("保存重做结果后才显示答案与解析。",style=MaterialTheme.typography.bodySmall)
            }
            w.evidenceId?.let{id->s.images.find{it.id==id}?.let{EvidenceThumbnail(vm,it){open(w.taskId)}}}
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                TextButton({open(w.taskId)}){Text("查看原始记录")}
                if(!w.resolved)TextButton({redo=w}){Text("记录重新练习")}
                TextButton({detailWrong=w}){Text("原题/作答/订正")}
                TextButton({materialWrong=w}){Text("回到基础材料")}
                TextButton({cardWrong=w}){Text("提问卡片")}
                if(node!=null)TextButton({evidenceNode=node}){Text("掌握依据")}
            }
        } }
        if(paperBatches.isNotEmpty())item { Text("纸书回访（按真实书册/章节/题号）",style=MaterialTheme.typography.titleMedium) }
        items(paperBatches.take(6),key={it.id}){batch->
            val linked=s.paperWrongs(batch)
            SurfaceCard {
                Text("${batch.book.ifBlank{"纸书练习"}} · ${batch.section}".trim(),style=MaterialTheme.typography.titleMedium)
                Text("${batch.date} · ${batch.entries.size} 题 · 需回访 ${batch.revisitNumbers().size} 题 · 已转错题本 ${linked.size} 题",style=MaterialTheme.typography.bodySmall)
                Text("先自己答，再展开旧订正；纸书自评与客观判分分开记录，不要求抄整题。",style=MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    TextButton({vm.paperRevisit(batch){}}){Text(if(linked.isEmpty())"转入错题本" else "补齐题号")}
                    TextButton({vm.paperRevisit(batch){ids->paperReviewIds=ids}},enabled=batch.revisitNumbers().isNotEmpty()){Text("回访这组题")}
                }
            }
        }
        item { Text("知识点复习队列",style=MaterialTheme.typography.titleMedium) }
        items(s.reviews.sortedBy{it.dueDate},key={it.nodeId}){r->SurfaceCard {
            Text(s.nodes.find{it.id==r.nodeId}?.title ?: r.nodeId);Text("下次复习 ${r.dueDate}")
            TextButton({vm.act("今日复习已安排"){vm.repo.scheduleReview(r.nodeId)}}){Text("安排到今日可用时段")}
            s.tasks.firstOrNull{it.nodeId==r.nodeId && it.kind=="复习" && it.date==LocalDate.now().toString()}?.let{t->TextButton({open(t.id)}){Text("打开复习任务")}}
        }}
        if(s.reviews.isEmpty() && s.wrong.isEmpty())item{Text("完成学习任务后，这里会出现复习安排。")}
    }
    if(comparePicker)WrongComparePicker(s,{comparePicker=false}){ids->compareIds=ids;compareShow=true;comparePicker=false}
    if(bankOpen)WrongBankScreen(vm,s,open,{bankOpen=false},onOpenAiSettings=onOpenAiSettings,onAskAi=onAskAi,pendingDetailId=pendingWrongId?.takeIf{ id -> vm.consumeFocus()?.kind == "wrong" })
    if(vocabOpen)VocabBookDialog(vm,s){vocabOpen=false}
    if(paperReviewIds.isNotEmpty())ReviewRoundDialog(vm,s,paperReviewIds){paperReviewIds=emptyList()}
    if(compareShow && compareIds.size in 2..3)WrongCompareDialog(s,compareIds,{compareShow=false},open)
    detailWrong?.let{w->WrongDetailDialog(vm,s,w,{detailWrong=null},open)}
    materialWrong?.let{w->MaterialLinkDialog(s,w,{materialWrong=null},open)}
    cardWrong?.let{w->QuestionCardDialog(vm,s,w){cardWrong=null}}
    evidenceNode?.let{n->MasteryEvidenceDialog(s,n,{evidenceNode=null},open)}
    redo?.let { w->
        val snap=parseWrongSnapshot(w.solution)
        var a by remember{mutableFloatStateOf(80f)};var independence by remember{mutableIntStateOf(-1)}
        var picked by remember{mutableStateOf(setOf<Int>())}
        val multiple=(snap?.question?.answers?.size ?: 0)>1
        AlertDialog({redo=null},title={Text("重新练习结果")},text={Column(Modifier.verticalScroll(rememberScrollState())) {
            if(snap!=null){
                Text(snap.question.prompt)
                snap.question.options.forEachIndexed{i,o->
                    Row(Modifier.fillMaxWidth().then(if(multiple)Modifier.toggleable(i in picked,role=androidx.compose.ui.semantics.Role.Checkbox,onValueChange={picked=toggleAnswer(picked,i,true)}) else Modifier.selectable(i in picked,role=androidx.compose.ui.semantics.Role.RadioButton,onClick={picked=toggleAnswer(picked,i,false)})),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        if(multiple)Checkbox(i in picked,null) else RadioButton(i in picked,null)
                        Text(o,Modifier.weight(1f))
                    }
                }
                Text(if(multiple)"多选题：选全才对。" else "单选题：只选一个。",style=MaterialTheme.typography.bodySmall)
            }else{
                Text("先遮住原答案重新完成。正确率 ${a.toInt()}%")
                Slider(a,{a=it},valueRange=0f..100f)
            }
            Choice("完成情况",listOf("独立完成","借助提示","看答案完成","尚未学会"),independence,{independence=it})
        }},confirmButton={TextButton({vm.act("重做结果已保存"){
            require(independence in 0..3)
            val accuracy=if(snap!=null){
                require(picked.isNotEmpty()){"请先选择答案"}
                if(picked==snap.question.answers.toSet())100 else 0
            }else a.toInt()
            // 保存与统计使用同一证据类型：应用类错题记“应用重做”，概念类记“基础重做”，手填滑条才是自评。
            val redoMode=when {
                snap==null -> "错题重做"
                snap.question.isApplied() -> "应用重做"
                else -> "基础重做"
            }
            val today=LocalDate.now();val result=Planner.review(s.mastery.find{it.nodeId==w.nodeId},w.nodeId,today,accuracy,independence,s.profile.reviewIntervals.split(',').map{it.trim().toInt()},redoMode,s.attempts)
            vm.repo.dao.putWrong(listOf(w.copy(resolved=accuracy>=80 && independence==0,dueDate=result.review.dueDate)))
            vm.repo.dao.putMastery(listOf(result.mastery));vm.repo.dao.putReviews(listOf(result.review))
            vm.repo.dao.putAttempts(listOf(PracticeAttempt(UUID.randomUUID().toString(),w.taskId,w.nodeId,today.toString(),accuracy,independence,redoMode)))
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){redo=null}
        }},enabled=independence>=0 && (snap==null || picked.isNotEmpty())){Text("保存")}},dismissButton={TextButton({redo=null}){Text("取消")}})
    }
}

private data class ReflectionDraft(val understanding:String,val difficulty:String,val adjustment:String,val energy:Int)
private fun encodeReflectionDrafts(rows:Map<String,ReflectionDraft>)=com.google.gson.Gson().toJson(rows)
private fun decodeReflectionDrafts(text:String):MutableMap<String,ReflectionDraft> {
    if(text.isBlank())return mutableMapOf()
    val type=object:com.google.gson.reflect.TypeToken<Map<String,ReflectionDraft>>(){}.type
    return com.google.gson.Gson().fromJson<Map<String,ReflectionDraft>>(text,type)?.toMutableMap() ?: mutableMapOf()
}
@Composable fun ReflectionScreen(vm: StudyViewModel,s: StudySnapshot) {
    var date by rememberSaveable{mutableStateOf(LocalDate.now().toString())}
    var historyEdit by rememberSaveable{mutableStateOf<String?>(null)}
    val stored=s.record<String>("reflection-drafts").orEmpty()
    var packed by rememberSaveable{mutableStateOf(stored)}
    val drafts=decodeReflectionDrafts(packed)
    val parsed=runCatching{LocalDate.parse(date)}.getOrNull()?.toString()
    val key=parsed ?: "invalid"
    val savedReflection=parsed?.let{day->s.reflections.find{it.date==day}}
    val draft=drafts[key] ?: ReflectionDraft(savedReflection?.understanding ?: "",savedReflection?.difficulty ?: "",savedReflection?.adjustment ?: "",savedReflection?.energy ?: 3)
    fun edit(next:ReflectionDraft){drafts[key]=next;packed=encodeReflectionDrafts(drafts)}
    val latestPacked=rememberUpdatedState(packed)
    LaunchedEffect(packed){kotlinx.coroutines.delay(300);vm.flushText("reflection-drafts",0,packed)}
    DisposableEffect(Unit){onDispose{vm.flushText("reflection-drafts",0,latestPacked.value)}}
    LazyColumn(contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { Text("用两分钟，把今天留住。",style=MaterialTheme.typography.titleLarge) }
        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton({date=LocalDate.now().toString()}){Text("今天")}
            TextButton({date=LocalDate.now().minusDays(1).toString()}){Text("昨天")}
        } }
        item { Field("日期 YYYY-MM-DD",date,{date=it}) }
        if(parsed==null)item{Text("日期还没写完整。已输入的内容留在这里，不会清掉其他日期的草稿。",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)}
        item { Field("今天真正理解了什么？",draft.understanding,{edit(draft.copy(understanding=it))},single=false) }
        item { Field("哪些题仍不会 / 时间花在了哪里？",draft.difficulty,{edit(draft.copy(difficulty=it))},single=false) }
        item { Field("明天想调整什么？",draft.adjustment,{edit(draft.copy(adjustment=it))},single=false) }
        item { Text("今天的精力：${draft.energy} / 5");Slider(draft.energy.toFloat(),{edit(draft.copy(energy=it.toInt()))},valueRange=1f..5f,steps=3) }
        item { Text(if(parsed!=null && s.reflections.any{it.date==parsed && it.understanding==draft.understanding && it.difficulty==draft.difficulty && it.adjustment==draft.adjustment && it.energy==draft.energy})"这是已保存的复盘" else "还未保存。切换日期会留下这份草稿。",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { Button({vm.act("复盘已保存"){val day=LocalDate.parse(date).toString();vm.repo.dao.putReflections(listOf(DailyReflection(day,draft.understanding,draft.difficulty,draft.adjustment,draft.energy)))}}){Text("保存这一天的复盘")};MotivationPanel(vm) }
        items(s.reflections.sortedByDescending{it.date},key={it.date}){r->SurfaceCard { Text(r.date);Text(r.understanding);Text("困难：${r.difficulty}");Text("调整：${r.adjustment}");TextButton({historyEdit=r.date}){Text("编辑这一天")} } }
    }
    if(historyEdit!=null)ReflectionHistoryEditor(vm,s,historyEdit!!){historyEdit=null}
}

@Composable private fun ReflectionHistoryEditor(vm:StudyViewModel,s:StudySnapshot,day:String,close:()->Unit) {
    val existing=s.reflections.find{it.date==day}
    var understanding by rememberSaveable(day){mutableStateOf(existing?.understanding ?: "")}
    var difficulty by rememberSaveable(day){mutableStateOf(existing?.difficulty ?: "")}
    var adjustment by rememberSaveable(day){mutableStateOf(existing?.adjustment ?: "")}
    var energy by rememberSaveable(day){mutableFloatStateOf((existing?.energy ?: 3).toFloat())}
    AlertDialog(close,title={Text("编辑 $day")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(day,style=MaterialTheme.typography.titleMedium)
        Field("今天真正理解了什么？",understanding,{understanding=it},single=false)
        Field("哪些题仍不会 / 时间花在了哪里？",difficulty,{difficulty=it},single=false)
        Field("明天想调整什么？",adjustment,{adjustment=it},single=false)
        Text("今天的精力：${energy.toInt()} / 5");Slider(energy,{energy=it},valueRange=1f..5f,steps=3)
    }},confirmButton={TextButton({vm.act("复盘已保存"){
        vm.repo.dao.putReflections(listOf(DailyReflection(day,understanding,difficulty,adjustment,energy.toInt())))
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){close()}
    }}){Text("保存")}},dismissButton={TextButton(close){Text("取消")}})
}

@Composable fun ExamsScreen(vm: StudyViewModel,s: StudySnapshot,openTask:(String)->Unit={}) {
    var add by rememberSaveable{mutableStateOf(false)}
    var editingId by rememberSaveable{mutableStateOf<String?>(null)}
    var draftId by rememberSaveable{mutableStateOf("")}
    var deleting by remember{mutableStateOf<MockExam?>(null)}
    var paperStart by rememberSaveable{mutableStateOf(false)}
    val editing=editingId?.let{id->s.exams.find{it.id==id}}
    LazyColumn(contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { Text("基础阶段以章节测试为主。模拟成绩、真实考试与普通练习分别统计。",style=MaterialTheme.typography.bodySmall);Button({
            if(draftId.isBlank())draftId=UUID.randomUUID().toString()
            editingId=null;add=true
        }){Text("记录测试成绩")}
        OutlinedButton({paperStart=true}){Text("开始整卷限时复盘")}
        Text("整卷会创建今天的整卷任务并占用真实预算；题组耗时/得分单独记，主观分标自评，不生成备用小测或预测分。",style=MaterialTheme.typography.labelSmall) }
        s.exams.groupBy{it.subject+" · "+it.category}.forEach{(group,exams)->
            item{Text(group,style=MaterialTheme.typography.titleMedium)}
            items(exams.sortedByDescending{it.date},key={it.id}){e->SurfaceCard {
                Text("${e.score} / ${e.maximum} · ${e.source}（${e.year}）")
                Text("${e.date} · ${e.minutes}分钟 · ${if(e.independent)"独立完成" else "借助提示"} · ${if(e.timed)"严格限时" else "非限时"}")
                Text("失分原因：${e.lostReason}")
                Row{TextButton({editingId=e.id;add=false}){Text("编辑")};TextButton({deleting=e}){Text("删除")}}
            }}
        }
    }
    if(add || editing!=null)ExamEditor(vm,editing,if(editing!=null)editing.id else draftId){
        if(add)draftId=""
        add=false;editingId=null
    }
    if(paperStart)PaperExamStartDialog(vm,s,{paperStart=false}){id->paperStart=false;openTask(id)}
    deleting?.let{e->Confirm("删除测试记录？","${e.date} · ${e.source}",{deleting=null},{vm.act("记录已删除"){vm.repo.dao.deleteExam(e.id)};deleting=null})}
}

@Composable fun ExamEditor(vm: StudyViewModel,existing:MockExam?=null,examId:String,close: ()->Unit) {
    val subjects=listOf("数学一","408","英语一","政治");val types=listOf("章节测试","专题测试","半套限时","限时模考","真实考试","普通练习")
    var subject by rememberSaveable(examId){mutableIntStateOf(subjects.indexOf(existing?.subject).coerceAtLeast(0))};var type by rememberSaveable(examId){mutableIntStateOf(types.indexOf(existing?.category).coerceAtLeast(0))}
    var source by rememberSaveable(examId){mutableStateOf(existing?.source ?: "")};var year by rememberSaveable(examId){mutableStateOf((existing?.year ?: LocalDate.now().year).toString())};var score by rememberSaveable(examId){mutableStateOf(existing?.score?.toString() ?: "")};var max by rememberSaveable(examId){mutableStateOf((existing?.maximum ?: defaultExamMax(subjects[subject],types[type])).toString())};var maxTouched by rememberSaveable(examId){mutableStateOf(existing!=null)};var minutes by rememberSaveable(examId){mutableStateOf((existing?.minutes ?: 60).toString())}
    var date by rememberSaveable(examId){mutableStateOf(existing?.date ?: LocalDate.now().toString())}
    var timed by rememberSaveable(examId){mutableStateOf(existing?.timed ?: true)};var independent by rememberSaveable(examId){mutableStateOf(existing?.independent ?: true)};var reason by rememberSaveable(examId){mutableStateOf(existing?.lostReason ?: "")}
    AlertDialog(close,title={Text("测试记录")},text={Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Choice("科目",subjects,subject,{subject=it;if(!maxTouched)max=defaultExamMax(subjects[it],types[type]).toString()});Choice("类型",types,type,{type=it;if(!maxTouched)max=defaultExamMax(subjects[subject],types[it]).toString()})
        Field("实际考试日期 YYYY-MM-DD",date,{date=it})
        Field("试卷来源",source,{source=it});Field("试卷年份",year,{year=it},numeric=true);Field("得分",score,{score=it},decimal=true);Field("满分",max,{maxTouched=true;max=it},numeric=true);Field("实际用时（分钟）",minutes,{minutes=it},numeric=true)
        Text("英语一整卷默认 100 分，章节测试可以改成自己的满分。已填写的满分不会被科目切换悄悄覆盖。",style=MaterialTheme.typography.bodySmall)
        Row{Checkbox(timed,{timed=it});Text("严格限时",Modifier.padding(top=12.dp))};Row{Checkbox(independent,{independent=it});Text("独立完成",Modifier.padding(top=12.dp))}
        Field("失分原因",reason,{reason=it},single=false)
    }},confirmButton={TextButton({vm.act("考试记录已保存"){
        require(!LocalDate.parse(date).isAfter(LocalDate.now())){"实际考试日期不能晚于今天"}
        val value=score.toFloat();require(value.isFinite() && max.toInt()>0 && value>=0 && value<=max.toInt() && source.isNotBlank() && minutes.toInt() in 1..1440 && year.toInt() in 1900..2100)
        vm.repo.dao.putExams(listOf(MockExam(examId,date,subjects[subject],source,year.toInt(),value,max.toInt(),minutes.toInt(),types[type],independent,timed,reason)))
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){close()}
    }}){Text("保存")}},dismissButton={TextButton(close){Text("取消")}})
}
