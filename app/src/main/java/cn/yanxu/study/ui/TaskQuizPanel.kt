package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.Encouragement
import cn.yanxu.study.engine.QuizRetryLoop
import cn.yanxu.study.engine.QuizRetrySession
import cn.yanxu.study.engine.QuizSummarizer
import cn.yanxu.study.engine.QuizVerdict
import cn.yanxu.study.engine.ReadingEvidenceBank
import cn.yanxu.study.engine.ReadingEvidenceCorrection

@Composable fun TaskQuizPanel(vm:StudyViewModel,s:StudySnapshot,task:LearningTask,initialOpen:Boolean=false,onLeave:()->Unit={},onQuizActive:(Boolean)->Unit={},compactMissing:Boolean=false,onUseScore:(Int,Int)->Unit) {
    val draft=s.record<QuizDraft>("quiz-draft:${task.id}") ?: QuizDraft()
    val paper=taskQuiz(s,task)
    val binding=s.record<TaskQuizBinding>("task-quiz:${task.id}")
    val draftMatches=draft.active && paper.questions.size==5 && sameOrderedPaper(draft.questions,paper.questions)
    val bank=if(draftMatches)draft.questions else paper.questions
    val shownSeal=if(bank.size==5)quizPaperSeal(binding?.assessmentId.orEmpty(),bank) else ""
    val assistance=s.record<QuizAssistance>("quiz-assistance:${task.id}")?.takeIf{it.paperSeal==shownSeal}
    val attempt=s.attempts.filter{it.taskId==task.id && it.mode in setOf("知识点小测","应用小测")}.maxByOrNull{vm.repo.quizResult(it)?.submittedAt ?: 0}
    val saved=remember(attempt?.comment){vm.repo.quizResult(attempt)}
    // ---------- E：App 自动判分 → 先重做错题 → 再公布答案 ----------
    // 判分只用这次提交当时保存下来的题目与答案快照：卷换了也不静默重判历史成绩。
    val firstReport=remember(attempt?.id,saved?.submittedAt){
        val r=saved ?: return@remember null
        QuizRetryLoop.grade(task.id,attempt?.id.orEmpty(),r.questions,r.selections,shownSeal,r.independence,r.guessFlags)
    }
    val retryKey="quiz-retry:${task.id}"
    val retrySession=s.record<QuizRetrySession>(retryKey)?.takeIf{ it.firstAttemptId==attempt?.id }
        ?: firstReport?.let{ QuizRetryLoop.startRetry(it) }
    var retryMode by rememberSaveable(task.id,attempt?.id){mutableStateOf(false)}
    var revealedNow by rememberSaveable(task.id,attempt?.id){mutableStateOf("")}
    val retryQuestionId=retrySession?.current
    val retryQuestion=retryQuestionId?.let{ id -> saved?.questions?.firstOrNull{ it.id==id } }
    fun shownRevealed(id:String):Boolean {
        val local=revealedNow.split(',').filter{it.isNotBlank()}
        return id in local || id in retrySession?.revealed.orEmpty()
    }
    // 重做前不得公布答案。提前看只打开这一题，并记成非独立；杀进程后以已保存的会话为准。
    fun mayReveal(id:String):Boolean =
        retrySession==null || shownRevealed(id) || QuizRetryLoop.canRevealAnswer(retrySession,id,userAsked=false)
    fun persistSession(next:QuizRetrySession){
        vm.act("已记下这次重做"){ vm.repo.putRecord(retryKey,next) }
    }
    var open by rememberSaveable(task.id){mutableStateOf(initialOpen && (bank.size==5 || saved!=null))}
    var reviewing by rememberSaveable(task.id,saved?.submittedAt){mutableStateOf(saved!=null && (bank.size!=5 || !draft.active))}
    LaunchedEffect(open,reviewing){ onQuizActive(open && !reviewing) }
    DisposableEffect(Unit){ onDispose{ onQuizActive(false) } }
    // D05：打开作答即建立这次小测的会话身份，与是否已选第一题无关；工具/公式/AI 的使用据此归到正确作答。
    LaunchedEffect(open,reviewing,bank.size,shownSeal){
        if(open && !reviewing && bank.size==5)vm.registerQuizSession(task.id)
    }
    val historyMask=saved?.selections?.map{items->items.fold(0){mask,i->mask or (1 shl i)}}
    var selections by rememberSaveable(task.id,saved?.submittedAt){mutableStateOf(when {
        reviewing && historyMask!=null -> historyMask
        draftMatches -> draft.selections
        else -> List(5){0}
    })}
    var independence by rememberSaveable(task.id,saved?.submittedAt){mutableIntStateOf(when {
        reviewing && saved!=null -> saved.independence
        draftMatches -> draft.independence
        else -> -1
    })}
    var page by rememberSaveable(task.id){mutableIntStateOf(if(draftMatches)draft.page.coerceIn(0,4) else 0)}
    var evidencePage by rememberSaveable(task.id){mutableIntStateOf(-1)}
    var guessMask by rememberSaveable(task.id,saved?.submittedAt){mutableIntStateOf(when{
        reviewing && saved!=null -> saved.guessFlags.orEmpty().foldIndexed(0){i,acc,v->if(v)acc or (1 shl i) else acc}
        draftMatches -> draft.guessFlags.orEmpty().foldIndexed(0){i,acc,v->if(v)acc or (1 shl i) else acc}
        else -> 0
    })}
    var touched by rememberSaveable(task.id){mutableStateOf(false)}
    var sealed by rememberSaveable(task.id){mutableStateOf(false)}
    var selectionSeal by rememberSaveable(task.id){mutableStateOf("")}
    // 2026-11-02（A05 复核）：这一次作答会话的身份。
    // 去重按会话判定：同一次会话里连点提交算重复；「重新独立作答」会开一个新会话，
    // 于是同日重做、跨日重做都是新的作答，不会被"同一天同卷同答案"吞掉。
    var sessionId by rememberSaveable(task.id){mutableStateOf(draft.sessionId.ifBlank{java.util.UUID.randomUUID().toString()})}
    val busy by vm.busy.collectAsState()
    LaunchedEffect(shownSeal,reviewing){
        if(reviewing || shownSeal.isEmpty())return@LaunchedEffect
        if(selectionSeal.isEmpty()){
            if(selections.any{it!=0})selectionSeal=shownSeal
            return@LaunchedEffect
        }
        if(selectionSeal!=shownSeal){
            selections=List(5){0}
            independence=-1
            page=0
            selectionSeal=""
            touched=false
            guessMask=0
        }
    }
    fun guessList()=(0..4).map{guessMask and (1 shl it)!=0}
    fun currentDraft()=QuizDraft(selections,independence,page,true,bank,guessFlags=guessList(),sessionId=sessionId)
    LaunchedEffect(selections,independence,page,reviewing,touched,sealed,bank.size,guessMask){
        if(!sealed && touched && !reviewing && bank.size==5){
            val epoch=vm.bumpDraftEpoch("quiz-draft:${task.id}")
            vm.saveQuizDraft(task.id,currentDraft(),epoch)
        }
    }
    if(bank.size!=5){
        if(compactMissing){
            Text(QuizLabels.short(paper.reason),style=MaterialTheme.typography.bodyMedium)
            DetailDisclosure("小测情况与处理说明") {
                Text(paper.message.ifBlank{"这道任务还没有定制小测"})
                if(paper.reason in setOf(QuizMiss.NO_PAPER,QuizMiss.NO_SCOPE) && paper.scopeLabel.isNotBlank())
                    Text("本题范围：${paper.scopeLabel}。题稿还没覆盖到这一步；可以照常学习，完成时按实际结果记录，不会用通用题凑数。",style=MaterialTheme.typography.bodySmall)
            }
        }else{
        Text(paper.message.ifBlank{"这道任务还没有定制小测"})
        // R01：缺卷不是“准备中”。说清当前范围与现有可做的动作。
        if(paper.reason in setOf(QuizMiss.NO_PAPER,QuizMiss.NO_SCOPE) && paper.scopeLabel.isNotBlank())
            Text("本题范围：${paper.scopeLabel}。题稿还没覆盖到这一步；可以照常学习，完成时按实际结果记录，不会用通用题凑数。",style=MaterialTheme.typography.bodySmall)
        }
        if(draft.active && !draftMatches)Text("之前留下的答题草稿和当前小测不一致，没有带入。",style=MaterialTheme.typography.bodySmall)
        if(saved!=null){
            Text("已提交的试卷仍可查看，不依赖现在有没有新卷。",style=MaterialTheme.typography.bodySmall)
            FilledTonalButton({reviewing=true;open=true},Modifier.fillMaxWidth()){Text("查看测验结果")}
        }
        if(!(open && saved!=null))return
    }
    SurfaceCard {
        Text("知识点小测 · 5 题",style=MaterialTheme.typography.titleMedium)
        Text(s.nodes.firstOrNull{it.id==task.nodeId}?.title ?: "本任务知识点",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(saved?.let{"最近一次：${it.correctCount} / 5 · ${it.accuracy}%"} ?: "这五题固定考查本任务。重做仍是同一份，记为复测。",style=MaterialTheme.typography.bodyMedium)
        Text("小测计入本任务时间，先独立尝试。测验成绩与知识掌握分别记录。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(task.nodeId=="english-129")Text("这张五题绑定在本任务上，不是黄皮书原题，也不会在词表凑满后悄悄换成另一套。",style=MaterialTheme.typography.bodySmall)
        else if(s.nodes.firstOrNull{it.id==task.nodeId}?.subjectId=="english")Text("阅读题是自编能力补测。没有授权的原题不会被编造成黄皮书真题。",style=MaterialTheme.typography.bodySmall)
        if(task.nodeId=="politics-150")Text("本组检测时政材料核验方法；考试年度热点待当年权威材料公布后更新。",style=MaterialTheme.typography.bodySmall)
        if(draft.active && !draftMatches && bank.size==5)Text("之前的答题草稿和这份卷不一致，没有带入。",style=MaterialTheme.typography.bodySmall)
        // 2.0.11：草稿被作废（卷换了题或换了选项顺序）时，明确告诉用户发生了什么。
        if(!draft.active && !draft.invalidatedReason.isNullOrBlank())Text(draft.invalidatedReason!!,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        if(bank.size==5)FilledTonalButton({
            if(saved!=null && !draft.active){reviewing=true;if(historyMask!=null)selections=historyMask;independence=saved.independence}
            open=true
        },Modifier.fillMaxWidth()){Text(if(saved!=null && reviewing)"查看测验结果" else if(selections.any{it!=0})"继续答题" else "开始 5 题小测")}
        else Text("当前没有可作答的新卷。上面的结果来自已经提交的那一份。",style=MaterialTheme.typography.bodySmall)
    }
    if(!open)return
    fun dismissQuiz(){
        if(!sealed && touched && !reviewing && bank.size==5){
            val epoch=vm.bumpDraftEpoch("quiz-draft:${task.id}")
            vm.saveQuizDraft(task.id,currentDraft(),epoch)
        }
        open=false
        if(initialOpen)onLeave()
    }
    val questions=if(reviewing && saved!=null)saved.questions else bank
    // 重做模式只看本次错题/未答题本身，保持原题身份，不重新抽题。
    val shownQuestions=if(retryMode && retryQuestion!=null)listOf(retryQuestion) else questions
    val question=shownQuestions[page.coerceIn(0,shownQuestions.size-1)]
    val scroll=rememberLazyListState()
    LaunchedEffect(page,reviewing){scroll.scrollToItem(0)}
    Dialog({dismissQuiz()},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(16.dp,8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if(retryMode)"重做错题" else "知识点小测",style=MaterialTheme.typography.titleLarge)
                        val pos=if(retryMode)"${firstReport?.wrongItems?.size?.let{ total -> total - retrySession!!.pending.size + 1 } ?: 1} / ${retrySession?.pending?.size?.plus(firstReport?.wrongItems?.size ?: 0) ?: 1}"
                               else "${page+1} / 5"
                        Text("${s.nodes.firstOrNull{it.id==task.nodeId}?.title ?: ""} · $pos",style=MaterialTheme.typography.bodySmall)
                    }
                    IconButton({dismissQuiz()}){Icon(Icons.Outlined.Close,"关闭测验")}
                }
                LinearProgressIndicator(progress={(page+1)/5f},modifier=Modifier.fillMaxWidth(),drawStopIndicator={})
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll,contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    if(reviewing && saved!=null && !retryMode)item {
                        val thisCorrect=question.correct(selections[page].let{mask->(0..3).filter{mask and (1 shl it)!=0}.toSet()})
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                            Text("${saved.correctCount}/5 · ${saved.accuracy}% · "+if(thisCorrect)"这题答对" else "这题答错",style=MaterialTheme.typography.titleSmall)
                            TextButton({onUseScore(saved.accuracy,saved.independence);open=false}){Text("用于本次自评")}
                        }
                    }
                    item {
                        Text(if(question.multiple)"多选 · 请选择所有正确选项" else "单选 · 请选择一个答案",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text(question.prompt,style=MaterialTheme.typography.titleLarge)
                    }
                    item {
                        Column(Modifier.selectableGroup(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            question.options.forEachIndexed { i,option->
                                val selected=selections[page] and (1 shl i)!=0
                                // 未到可公布时点，正确选项与误选都不标注，也不变色，避免提前泄露。
                                val revealed=reviewing && mayReveal(question.id)
                                val color=when {
                                    revealed && i in question.answers->MaterialTheme.colorScheme.primaryContainer
                                    revealed && selected->MaterialTheme.colorScheme.errorContainer
                                    selected->MaterialTheme.colorScheme.secondaryContainer
                                    else->MaterialTheme.colorScheme.surfaceContainerLow
                                }
                                val editing=!reviewing || retryMode
                                val change={
                                    if(editing){
                                        if(!reviewing){
                                            touched=true
                                            selectionSeal=shownSeal
                                        }
                                        selections=selections.toMutableList().also{it[page]=if(question.multiple)it[page] xor (1 shl i) else 1 shl i}
                                    }
                                }
                                val action=if(question.multiple)Modifier.toggleable(selected,enabled=editing,role=Role.Checkbox,onValueChange={change()}) else Modifier.selectable(selected,enabled=editing,role=Role.RadioButton,onClick=change)
                                Surface(color=color,shape=RoundedCornerShape(18.dp)) {
                                    Row(Modifier.fillMaxWidth().then(action).padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                        if(question.multiple)Checkbox(selected,null) else RadioButton(selected,null)
                                        Column(Modifier.weight(1f)) {
                                            Text("${'A'+i}. $option",style=MaterialTheme.typography.bodyMedium)
                                            if(revealed && i in question.answers)Text("正确选项",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                                            else if(revealed && selected)Text("本次误选",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if(reviewing && saved?.guessFlags.orEmpty().getOrElse(page){false})item {
                        Text("当时标记：不确定/蒙对。分数照实保留，这题不作为独立掌握证据。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                    }
                    if(!reviewing)item {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(guessMask and (1 shl page)!=0,{
                                guessMask=guessMask xor (1 shl page)
                                touched=true
                            })
                            Text("这题不确定 / 有蒙的成分",style=MaterialTheme.typography.bodyMedium)
                        }
                        Text("客观得分不会改；这题只不计入独立掌握证据，复习时仍按真实正确率记录。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // ---------- 答案与归纳：只在重做提交之后，或用户主动要求时才出现 ----------
                    if(reviewing && !mayReveal(question.id))item { SurfaceCard {
                        Text("先把这道题重做一遍，再看答案和解析。",style=MaterialTheme.typography.titleSmall)
                        Text("第一次的作答已经单独保存，这次重做不会改写它。允许稍后继续，也不强制做对才能离开。",style=MaterialTheme.typography.bodySmall)
                        Text("已经做对的其他题可以直接查看答案。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(!shownRevealed(question.id))TextButton({
                            val ids=revealedNow.split(',').filter{it.isNotBlank()}.toMutableSet()
                            ids+=question.id
                            revealedNow=ids.joinToString(",")
                            retrySession?.let{ persistSession(QuizRetryLoop.revealEarly(it,question.id)) }
                        }){Text("我就要先看答案（本次不计独立掌握）")}
                    } }
                    if(reviewing && mayReveal(question.id))item { SurfaceCard {
                        val item=firstReport?.items?.firstOrNull{ it.questionId==question.id }
                        Text("正确答案："+question.answers.joinToString("、"){('A'+it).toString()},color=MaterialTheme.colorScheme.primary)
                        if(item!=null)Text("你当时选的是："+(if(item.selection.isEmpty())"未作答" else item.selection.joinToString("、"){('A'+it).toString()}),style=MaterialTheme.typography.bodySmall)
                        if(item!=null)Text(if(item.verdict==QuizVerdict.UNANSWERED)"这题当时未作答：未答就是未答，不默认算对。" else if(item.verdict.countsAsCorrect)"这题答对了。" else "这题答错了。",style=MaterialTheme.typography.bodySmall,color=if(item.verdict.countsAsCorrect)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        retrySession?.outcomeOf(question.id)?.let{ out ->
                            Text(if(out.correct)"重做做对了。" else "重做仍然没做对，这题留在待复习。",style=MaterialTheme.typography.bodyMedium)
                            if(out.revealedBeforeRetry)Text("这次提前看过答案，不计独立掌握证据。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                        }
                        Text(question.explanation,style=MaterialTheme.typography.bodyMedium)
                        // 归纳：答案键事实与错因推断分开写，推断一律标「可能」。
                        if(item!=null){
                            val summary=QuizSummarizer.summarize(item,question,s.nodes.firstOrNull{it.id==task.nodeId}?.title ?: task.nodeId)
                            SurfaceCard {
                                Text("这次考点：${summary.knowledgePoint} · ${summary.questionType} · ${summary.materialSource}",style=MaterialTheme.typography.titleSmall)
                                summary.confusionLikely.forEach{ Text(it,style=MaterialTheme.typography.bodySmall) }
                                Text("下次检查动作：${summary.nextCheckAction}",style=MaterialTheme.typography.bodySmall)
                                Text(summary.materialEntry,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } }
                    if(reviewing)item {
                        val evidence=ReadingEvidenceBank.forQuestion(question)
                        if(evidence!=null){
                            val correction=s.record<List<ReadingEvidenceCorrection>>("reading-evidence-corrections").orEmpty().find{it.questionId==question.id}
                            var correctionOpen by rememberSaveable(question.id){mutableStateOf(false)}
                            var correctionText by rememberSaveable(question.id,correction?.note){mutableStateOf(correction?.note.orEmpty())}
                            TextButton({evidencePage=if(evidencePage==page)-1 else page}){Text(if(evidencePage==page)"收起原文证据" else "查看原文证据")}
                            if(evidencePage==page)SurfaceCard {
                                Text("原文支持：${evidence.support}",style=MaterialTheme.typography.bodyMedium)
                                question.options.forEachIndexed{i,option->
                                    if(i !in question.answers)Text("${('A'+i)} 错项：$option — ${evidence.optionNotes[i] ?: "原文没有支持这个说法，证据不足。"}",style=MaterialTheme.typography.bodySmall)
                                }
                                if(evidence.insufficient)Text("这道题原文证据不足，不能强行定位；请以材料原文为准。",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                                correction?.let{Text("我的纠正：${it.note}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)}
                                TextButton({correctionOpen=!correctionOpen}){Text(if(correctionOpen)"收起纠正" else "纠正这条证据")}
                                if(correctionOpen){
                                    Field("纠正说明（只保存在本机，不改题库原文）",correctionText,{correctionText=it},single=false)
                                    TextButton({
                                        if(correctionText.isBlank())return@TextButton
                                        vm.act("证据纠正已保存"){vm.repo.saveReadingEvidenceCorrection(question.id,correctionText)}
                                        correctionOpen=false
                                    }){Text("保存纠正")}
                                }
                                Text("证据只来自这篇自编语境材料，不是你的纸书原文；作答前不显示。",style=MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if(reviewing && saved!=null && page==4)item { SurfaceCard {
                        Text("答对 ${saved.correctCount} / 5 · ${saved.accuracy}%"+(if(saved.guessCount>0)" · 含 ${saved.guessCount} 题标为不确定/蒙对" else ""),style=MaterialTheme.typography.titleMedium)
                        MotivationPanel(vm,canSwitch=true)
                        Text("每次作答单独保存。重做不换题，也不算一次新的首测。",style=MaterialTheme.typography.bodySmall)
                        if(bank.size==5)TextButton({
                            reviewing=false;touched=false;sealed=true;selections=List(5){0};independence=-1;page=0;selectionSeal="";guessMask=0
                            // 2026-11-02（A05 复核）：重做开**新的作答会话**，
                            // 于是即使答案与独立程度和上一次完全相同，这一次也是新的作答，要独立保存。
                            sessionId=java.util.UUID.randomUUID().toString()
                            val epoch=vm.bumpDraftEpoch("quiz-draft:${task.id}")
                            vm.saveQuizDraft(task.id,QuizDraft(active=false,sessionId=sessionId),epoch)
                            sealed=false
                        }){Text("重新独立作答")}
                    } }
                    if(!reviewing && page==4)item {
                        Choice("这次是怎样完成的？",listOf("独立完成，未参考答案","借助了提示或资料"),independence,{independence=if(assistance!=null)maxOf(it,1) else it})
                        if(assistance!=null)Text("这次用过${assistance.source}，将记为辅助作答；客观得分不变。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                        Text("多选题少选、错选均不得分；成绩不自动改成已掌握。",style=MaterialTheme.typography.bodySmall)
                    }
                }
                Surface(color=MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        if(retryMode){
                            // 重做只占 selections[0]。离开时回到这一题的结果页，并恢复第一次的选项，答案才会出现在当前页。
                            fun showRetriedQuestion(id:String?){
                                val index=questions.indexOfFirst{it.id==id}
                                if(index>=0)page=index
                                historyMask?.let{selections=it}
                                retryMode=false
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                OutlinedButton({showRetriedQuestion(retryQuestion?.id)},Modifier.weight(1f)){Text("先看结果")}
                                Button({
                                    val q=retryQuestion ?: return@Button
                                    val picked=(0..3).filter{ selections[page] and (1 shl it)!=0 }
                                    val revealed=shownRevealed(q.id)
                                    vm.act("已记下这次重做"){ vm.repo.saveQuizRetry(task.id,q.id,picked,revealed) }
                                    showRetriedQuestion(q.id)
                                },Modifier.weight(1f),enabled=selections[page]!=0 && !busy){Text("提交重做")}
                            }
                            Text("重做只针对这次答错或未答的题，保持原题身份；提交后才显示答案与解析。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }else{
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            if(page>0)OutlinedButton({page--},Modifier.weight(1f)){Text("上一题")}
                            if(page<4)Button({page++},Modifier.weight(1f)){Text("下一题")}
                            else if(reviewing && saved!=null)Button({dismissQuiz()},Modifier.weight(1f)){Text("完成查看")}
                            else Button({
                                sealed=true
                                vm.bumpDraftEpoch("quiz-draft:${task.id}")
                                vm.act("测验已保存，先看懂错因，再继续前进"){
                                    if(selectionSeal.isNotEmpty() && selectionSeal!=shownSeal)error("这份小测已经换成另一版，旧的选择不能记到新卷上")
                                    vm.repo.saveQuiz(task.id,selections.map{mask->(0..3).filter{mask and (1 shl it)!=0}},independence,bank.map{it.id},quizScopeFingerprint(task,s.progress(task.nodeId)),binding?.assessmentId,shownSeal,guessList(),sessionId)
                                }
                            },Modifier.weight(1f),enabled=!busy && bank.size==5 && independence>=0){Text("提交测验")}
                        }
                        // E：第一次提交后的下一步。先重做错题，正确题不重复要求做。
                        if(reviewing && retrySession!=null && retrySession.pending.isNotEmpty())Button({
                            retryMode=true
                            page=0
                            selections=List(5){0}
                        },Modifier.fillMaxWidth()){Text("重做这次错题（${retrySession.pending.size} 题）")}
                        if(reviewing && firstReport!=null && firstReport.wrongItems.isNotEmpty())Text(
                            "答错和未答的题已进入错题本，可按这个知识点筛选后再复习。重做另记一条，不改第一次成绩。",
                            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(reviewing && firstReport!=null)Text(
                            "本次 ${firstReport.correctCount}/${firstReport.size} 正确"+
                                if(firstReport.unansweredItems.isNotEmpty())"，${firstReport.unansweredItems.size} 题未答" else ""+
                                if(firstReport.wrongItems.isNotEmpty())"，${firstReport.wrongItems.size} 题答错" else ""+
                                if(firstReport.allCorrect)"。全部答对，直接看解析与总结。" else "。",
                            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(!reviewing)Text("共 5 题 · 已答 ${selections.count{it!=0}} 题 · 关闭后可继续",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

