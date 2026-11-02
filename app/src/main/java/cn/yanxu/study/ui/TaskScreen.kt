package cn.yanxu.study.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import android.graphics.BitmapFactory
import cn.yanxu.study.data.*
import cn.yanxu.study.guard.endExternalPicker
import cn.yanxu.study.guard.launchExternalPicker
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.rethrowIfCancelled
import cn.yanxu.study.engine.TaskGuide
import cn.yanxu.study.engine.Encouragement
import cn.yanxu.study.engine.StudyMaterials
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.launch

@Composable fun TaskScreen(vm: StudyViewModel,s: StudySnapshot,id: String,initialQuiz:Boolean=false,onOpenTask:(String)->Unit={},onAskAi:(String)->Unit={},onOpenHub:(Int)->Unit={},page:String="learn",finishData:String?=null,back: ()->Unit) {
    val finishSeed=remember(finishData){readEntryArgs(finishData,FinishEntryArgs::class.java)}
    var parentView by rememberSaveable(id){mutableStateOf<String?>(null)}
    parentView?.let{parent->TaskScreen(vm,s,parent,onOpenTask=onOpenTask,onAskAi=onAskAi,onOpenHub=onOpenHub,back={parentView=null});return}
    val task=s.tasks.find{it.id==id} ?: run { Column(Modifier.padding(24.dp)){Text("任务已重排，请返回查看新的安排。");TextButton(back){Text("返回")}};return }
    // F09：正常任务入口（标题、继续、小测、来源跳转）都落到这里；今天可执行任务进入即开始或接续计时，
    // 历史/未来/已完成/已延期只查看，不误计时。重复进入同一任务不会清零或重复写时长。
    LaunchedEffect(task.id,page){ if(page=="learn")vm.enterTaskForStudy(task) }
    val node=s.nodes.first{it.id==task.nodeId}
    val guide=TaskGuide.forTask(task,node)
    val images=s.images.filter{it.taskId==id}
    val openPage=LocalEntryNavigation.current?.open ?: {}
    val context=LocalContext.current
    val focus=LocalFocusManager.current
    val keyboard=LocalSoftwareKeyboardController.current
    var quizActive by rememberSaveable(id){mutableStateOf(initialQuiz)}
    var stuckOpen by rememberSaveable(id){mutableStateOf(false)}
    var caption by rememberSaveable(id){mutableStateOf("")}
    var correction by rememberSaveable(id){mutableStateOf(false)}
    var photoUri by rememberSaveable{mutableStateOf<String?>(null)}
    var wrongImageId by rememberSaveable(id){mutableStateOf<String?>(null)}
    var showWrong by rememberSaveable(id){mutableStateOf(false)}
    var swapOpen by rememberSaveable(id){mutableStateOf(false)}
    var formulaOpen by rememberSaveable(id){mutableStateOf(false)}
    var previewId by rememberSaveable(id){mutableStateOf<String?>(null)}
    var deletingId by rememberSaveable(id){mutableStateOf<String?>(null)}
    var edit by rememberSaveable(id){mutableStateOf(false)}
    var deleteTask by rememberSaveable(id){mutableStateOf(false)}
    var accuracy by rememberSaveable(id){mutableFloatStateOf(0f)}
    var independent by rememberSaveable(id){mutableIntStateOf(-1)}
    var mode by rememberSaveable(id){mutableIntStateOf(0)}
    var waiver by rememberSaveable(id){mutableStateOf(task.evidenceWaiver)}
    var needEvidence by rememberSaveable(id){mutableStateOf(false)}
    val noteKey="task-note-draft:$id"
    val note=s.record<String>(noteKey) ?: task.note
    var noteEpoch by remember(id){mutableIntStateOf(vm.currentDraftEpoch(noteKey))}
    var noteSealed by remember(id){mutableStateOf(false)}
    var manual by rememberSaveable(id){mutableStateOf("")}
    var manualDay by rememberSaveable(id){mutableStateOf(LocalDate.now().toString())}
    var finishOpen by rememberSaveable(id){mutableStateOf(page=="finish")}
    var finishAccuracy by rememberSaveable(id){mutableIntStateOf(finishSeed?.accuracy ?: 0)}
    var finishIndependence by rememberSaveable(id){mutableIntStateOf(finishSeed?.independence ?: 0)}
    var finishMode by rememberSaveable(id){mutableStateOf(finishSeed?.mode ?: "基础")}
    var finishWaiver by rememberSaveable(id){mutableStateOf(finishSeed?.waiver ?: "")}
    var showUndo by rememberSaveable(id){mutableStateOf(false)}
    var undoReason by rememberSaveable(id){mutableStateOf("")}
    var undoCorrect by rememberSaveable(id){mutableStateOf(false)}
    // W01：卡住对话框的"打开书签"直接弹出本页书签与下次位置；
    // "查看英语生词"打开词汇本对话框。两者都是真入口，不靠滚动猜位置。
    var vocabOpen by rememberSaveable(id){mutableStateOf(false)}
    var bookmarkOpen by rememberSaveable(id){mutableStateOf(false)}
    val wrongImage=images.find{it.id==wrongImageId}
    val preview=images.find{it.id==previewId}
    val deleting=images.find{it.id==deletingId}
    val timer by vm.timerTask.collectAsState()
    val seconds by vm.timerSeconds.collectAsState()
    val privacy by vm.privacyMask.collectAsState()
    val stored=s.sessions.filter{it.taskId==id}.sumOf{it.seconds}
    val prerequisites=node.prerequisites.split(',').filter{it.isNotBlank()}.mapNotNull { p->s.nodes.find{it.id==p} }
    val eligible=Planner.prerequisitesMet(node,s.mastery)
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris->
        context.endExternalPicker()
        vm.act("已保存 ${uris.size} 张学习图片"){uris.forEach{vm.repo.attach(id,it,caption,correction)}}
    }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success->
        context.endExternalPicker()
        photoUri?.let { text->val uri=text.toUri()
            if(success)vm.act("照片已归档"){try{vm.repo.attach(id,uri,caption,correction)}finally{context.contentResolver.delete(uri,null,null)}}
            else runCatching{context.contentResolver.delete(uri,null,null)}
        };photoUri=null
    }
    val code=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri->
        context.endExternalPicker()
        if(uri!=null)vm.act("代码附件已保存"){vm.repo.attach(id,uri,caption,correction,true)}
    }
    val list=rememberLazyListState()
    val scope=rememberCoroutineScope()
    // R03：横屏（矮屏）不靠留白撑页面，先让任务与本步动作进入首屏；字号仍按用户系统设置。
    val shortScreen=LocalConfiguration.current.screenHeightDp<520
    if(page!="finish")Column(Modifier.fillMaxSize().imePadding()) {
      Row(Modifier.fillMaxWidth().padding(horizontal=12.dp)) {
          IconButton(back){Icon(Icons.AutoMirrored.Outlined.ArrowBack,"返回")}
          Text(if(page=="photos")"照片与代码附件" else "学习任务",Modifier.padding(top=12.dp),style=MaterialTheme.typography.titleMedium)
      }
      LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list,contentPadding=PaddingValues(if(shortScreen)12.dp else 16.dp),verticalArrangement=Arrangement.spacedBy(if(shortScreen)8.dp else 12.dp)) {
        if(page=="learn") {
        // R03：首屏先给任务、本步动作和真实书册，再给紧凑的计时与管控状态。
        item(key="task-head"){
            val material=StudyMaterials.fields(task.customSource)
            SurfaceCard(contentPadding=14.dp) {
                Text("${subjectNames[node.subjectId]} / ${node.chapter}",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(task.title,style=MaterialTheme.typography.titleLarge)
                Text(if(privacy)"${task.date} · 时长与状态已隐藏" else "${task.date} · ${task.minutes} 分钟 · ${task.status}",style=MaterialTheme.typography.bodyMedium)
                val read=material["今天只读"].orEmpty()
                val practice=material["今天只做"].orEmpty()
                Text("本步动作",style=MaterialTheme.typography.titleMedium)
                if(read.isNotBlank())Text(read)
                if(practice.isNotBlank())Text(practice)
                if(read.isBlank() && practice.isBlank())Text(guide.output,style=MaterialTheme.typography.bodyMedium)
                val continuation=s.record<String>("continuation-note:$id")
                if(task.minutes<15 || continuation!=null || !eligible){
                    Text(listOfNotNull(if(task.minutes<15)"时长少于15分钟" else null,if(continuation!=null)"有续学记录" else null,if(!eligible)"前置知识尚未达标" else null).joinToString(" · "),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.error)
                    DetailDisclosure("任务情况与处理说明") {
                        if(task.minutes<15)Text("这是旧计划或手动安排的小任务；可先调整为至少15分钟，再完成材料与五题小测。",style=MaterialTheme.typography.bodySmall)
                        continuation?.let{Text(it,style=MaterialTheme.typography.bodySmall)}
                        if(!eligible)Text("前置知识尚未达标。请先学习对应内容，或在知识树中如实纠正掌握度。",color=MaterialTheme.colorScheme.error)
                    }
                }
                s.identity(task).parentId.takeIf{it.isNotBlank()}?.let{parent->TextButton({parentView=parent}){Text("查看上次学习记录")}}
            }
        }
        item { FocusStatusBar(vm,s,task,seconds,timer) }
        item(key="task-quiz") {
                // 小测仍直接组合；从首页“做5道题”进入时保留原始 initialOpen 契约。
                Text("本步小测",style=MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                TaskQuizPanel(vm,s,task,initialOpen=initialQuiz,onLeave={if(initialQuiz)back()},onQuizActive={quizActive=it},compactMissing=true){score,level->accuracy=score.toFloat();independent=level;scope.launch{list.animateScrollToItem((list.layoutInfo.totalItemsCount-1).coerceAtLeast(0))}}
                val latest=s.attempts.filter{it.taskId==id && it.mode in setOf("知识点小测","应用小测")}.maxByOrNull{vm.repo.quizResult(it)?.submittedAt ?: 0}
                if(latest!=null && !task.finished() && task.status!="已延期")Button({
                    finishWaiver="已完成配套小测";finishAccuracy=latest.accuracy;finishIndependence=latest.independence;finishMode="基础";finishOpen=true
                },enabled=eligible,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("完成这一小步 · 小测${latest.accuracy}%",maxLines=1)}
        }
        item(key="task-material") {
                // R04：有本地资料给独立全宽入口；没有时明确说明，不把纯文字伪装成可点。
                val hasLocal=node.subjectId=="cs" && node.id.substringAfterLast('-').toIntOrNull() in 118..128 &&
                    vm.repo.localStudyLibrary.forNode(node.id).isNotEmpty()
                if(hasLocal) LocalMaterialPanel(vm,node,task)
                else SurfaceCard { DetailDisclosure("教材与材料详情") {
                    val material=StudyMaterials.fields(task.customSource)
                    Text(task.title,style=MaterialTheme.typography.titleMedium)
                    val book=material["书籍"].orEmpty().ifBlank{node.resource}
                    SelectionContainer { Text(task.customSource.ifBlank{book},style=MaterialTheme.typography.bodyMedium) }
                    if(book.isNotBlank())Text("这本书没有随 App 内置副本；按纸书实际页码学习，书签在这里记录。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                } }
        }
        if(task.kind=="整卷")item { PaperExamPanel(vm,s,task,seconds,timer) }
        item { BreakReminderBar(vm,s,task,seconds,timer==id) }
        s.mainline()?.takeIf{it.taskId!=task.id}?.let{mainline->item{
            SurfaceCard {
                Text("学习主线还在：${mainline.title}",style=MaterialTheme.typography.titleMedium)
                Text(mainline.locator.ifBlank{"只记住任务和书签，不另开计时。"},style=MaterialTheme.typography.bodySmall)
                TextButton({onOpenTask(mainline.taskId)}){Text("回到主线")}
            }
        }}
        item { MistakeReminderCard(s,task,onOpenTask) }
        if(!task.finished() && !quizActive)item(key="task-motivation") { MotivationPanel(vm,runCatching{Voice.valueOf(s.motivationPreferences().start)}.getOrDefault(Voice.ENCOURAGEMENT),canSwitch=true) }
        item { SurfaceCard {
            DetailDisclosure("学习辅助 · 书签、AI 与工具") {
            EntryRow("task/"+RouteIds.encode(id)+"/bookmarks",title="书签与接着读的位置",onOpen=LocalEntryNavigation.current?.open ?: {})
            if(node.subjectId=="english")VocabCaptureCard(vm,s,task,node)
            TextButton(onClick={onAskAi(task.id)}){Text("问 AI · 带当前任务材料")}
            if(!task.finished() && task.status!="已延期" && LocalDate.parse(task.date)>=LocalDate.now())TextButton({swapOpen=true}){Text("换个科目学")}
    TextButton({formulaOpen=true}){Text("公式速查（辅助）")}
            if(!quizActive && !task.finished() && task.status!="已延期")TextButton({vm.pauseTimer();vm.act("先换个切入点，三天后再回到这里"){
                val due=LocalDate.now().plusDays(3)
                vm.repo.putRecord("pause-node:${node.id}",due.toString())
                vm.repo.enqueueContinuation(vm.repo.snapshot().tasks.first{it.id==task.id},due)
                vm.repo.plan(LocalDate.now(),recalculate=true)
            }}){Text("这里卡住了 · 暂缓3天，先换个切入点")}
            if(!quizActive && !task.finished() && task.status!="已延期")TextButton({stuckOpen=true}){Text("卡住了？先分清概念、题、材料还是精力")}
            if(s.stuckHelp(task.id)!=null)Text("这次用过卡住提示；完成时请按实际独立程度填写，不会自动改成绩。",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
            DetailDisclosure("为什么现在学习") {
                Text("对应知识：${node.objective}",style=MaterialTheme.typography.bodyMedium)
                Text(guide.reason,style=MaterialTheme.typography.bodyMedium)
                Text("前置：${prerequisites.joinToString("、"){it.title}.ifBlank{"无需额外前置知识"}}",style=MaterialTheme.typography.bodySmall)
            }
            }
        } }
        item { Section("按步骤学扎实") {
            guide.steps.forEachIndexed { i,step->
                val checked=task.steps and (1 shl i)!=0
                Surface(shape=RoundedCornerShape(16.dp),color=if(checked)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(Modifier.fillMaxWidth().toggleable(checked,role=Role.Checkbox,onValueChange={vm.act{vm.repo.toggleStep(task.id,i)}}).padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Checkbox(checked,null)
                        Text("${step.minutes}分钟 · ${step.text}",Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } }
        if(!quizActive)item { PaperResultsPanel(vm,s,task) }
        item { SurfaceCard {
            DetailDisclosure("练习与达标说明") {
            Text(guide.practice)
            Text("达标：基础题独立正确率至少80%，不看资料解释概念，能说明错因。未达标自动进入巩固。")
                Text("知识点完整练习参考（可分多次完成）：${node.exercises}",style=MaterialTheme.typography.bodySmall)
                Text("提高层：变换条件与边界，比较至少两种解法。综合层：结合已掌握章节限时完成，解释方法与复杂度。",style=MaterialTheme.typography.bodyMedium)
                Text("常见问题：${node.pitfalls}",style=MaterialTheme.typography.bodyMedium)
                Text("材料定位：${task.customSource.ifBlank{node.resource}}",style=MaterialTheme.typography.bodySmall)
                Text("知识结构参考年份 ${node.syllabusYear} · 需随官方大纲核对；不含版权教材正文与虚构页码。",style=MaterialTheme.typography.bodySmall)
            }
        } }
        item { SurfaceCard {
            Text("专注于这一小步",style=MaterialTheme.typography.titleMedium)
            Text(if(timer==id)"%02d:%02d".format(seconds/60,seconds%60) else "已记录 ${stored/60} 分钟",style=MaterialTheme.typography.headlineMedium)
            DetailDisclosure("计时说明") {
                Text("看纸书、锁屏或切换资料时继续计时；通知栏可暂停，每5秒保存。",style=MaterialTheme.typography.bodySmall)
            }
            DetailDisclosure("补记或修正学习时间") {
            Field("补记的真实日期 YYYY-MM-DD",manualDay,{manualDay=it})
            Field("这一天的有效分钟",manual,{manual=it})
            Text("只改你填写的这一天，不能写成未来日期。计时中先暂停。",style=MaterialTheme.typography.bodySmall)
            TextButton({vm.act("时间已修正"){
                val day=runCatching{LocalDate.parse(manualDay)}.getOrNull() ?: error("日期格式应为 YYYY-MM-DD")
                require(!day.isAfter(LocalDate.now())){"补记不能写成未来日期"}
                val m=manual.toLong();require(m in 0..1440)
                require(vm.timerTask.value!=id){"请先暂停这项任务的计时再修正"}
                vm.repo.correctSessionTime(id,m*60,day)
            }},enabled=timer!=id){Text("按这个日期保存")}
            }
        } }
        if(!quizActive)item { DifficultyFeedbackPanel(vm,s,task) }
        if(task.finished())item { MotivationPanel(vm,runCatching{Voice.valueOf(s.motivationPreferences().finish)}.getOrDefault(Voice.ENCOURAGEMENT),canSwitch=true) }
        }
        if(page=="photos") {
        item { Section("留下一份学习证据","支持多张照片。图片保存在设备内，供后续错题与复习使用。") {
            Field("图片说明 / 代码说明",caption,{caption=it})
            Row { Checkbox(correction,{correction=it});Text("这次提交是订正",Modifier.padding(top=12.dp)) }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button({
                    runCatching {
                        val file=File(context.cacheDir,"capture/${UUID.randomUUID()}.jpg").apply{parentFile!!.mkdirs()}
                        val uri=FileProvider.getUriForFile(context,"${context.packageName}.files",file)
                        photoUri=uri.toString();context.launchExternalPicker{camera.launch(uri)}
                    }.onFailure{vm.message.value="无法启动相机，可使用相册选择图片"}
                }){Text("拍照")}
                OutlinedButton({context.launchExternalPicker{picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}}){Text("选择多张图片")}
            }
            if(node.subjectId in listOf("cpp","cs"))TextButton({context.launchExternalPicker{code.launch(arrayOf("text/*","application/octet-stream"))}}){Text("添加本地代码文件")}
        } }
        items(images,key={it.id}) { img->
            SurfaceCard {
                EvidenceThumbnail(vm,img){previewId=img.id}
                Text("${if(img.correction)"订正" else "初次作答"} · ${img.caption.ifBlank{"无说明"}}",style=MaterialTheme.typography.bodySmall)
                Row { TextButton({wrongImageId=img.id;showWrong=true}){Text("加入错题本")};TextButton({deletingId=img.id}){Text("删除附件")} }
            }
        }
        }
        if(page=="learn") {
        item { EntryRow("task/"+RouteIds.encode(id)+"/photos",summary=images.size.toString()+"份附件",title="照片与代码附件",onOpen=LocalEntryNavigation.current?.open ?: {}) }
        item { MainlinePanel(vm,s,task,onOpenTask) }
        // 快捷入口滚向最后一项：收尾表单必须放在最后，从标题与独立程度开始填写。
        item(key="task-result") { Section(if(task.kind=="整卷")"整卷记录" else "记录练习结果") {
            if(task.kind=="整卷"){
            // 2026-11-02（A11）：整卷只有一个结束入口。普通完成只改任务状态，
            // 不结束整卷会话、不写考试记录，还会让第一份整卷一直 active —— 能再开第二份。
            // 所以界面上也不提供普通提交入口，仓库层同样拦住。
            Text("这份整卷用上面的「结束整卷并保存」提交：每组得分与满分、独立程度、是否严格限时、实际用时都记在那一次。",style=MaterialTheme.typography.bodySmall)
            Text("整卷不提供普通完成入口，避免留下没有考试记录的完成状态。",style=MaterialTheme.typography.labelSmall)
            } else {
            if(task.status in listOf("已完成","等待复习"))MotivationPanel(vm)
            val quiz=s.attempts.filter{it.taskId==id && it.mode in setOf("知识点小测","应用小测")}.maxByOrNull{vm.repo.quizResult(it)?.submittedAt ?: 0}
            LaunchedEffect(quiz?.id){quiz?.let{accuracy=it.accuracy.toFloat();independent=it.independence}}
            Text("基础题正确率 ${accuracy.toInt()}%")
            Slider(accuracy,{accuracy=it},valueRange=0f..100f,steps=19)
            Choice("你是否能够独立完成？",listOf("全部独立完成","部分借助提示","看答案才完成","还没有学会"),independent,{independent=it})
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                listOf("基础","计算题","算法题","综合题").forEachIndexed { i,t->FilterChip(mode==i,{mode=i},label={Text(t)}) }
            }
            if(images.isEmpty() && needEvidence){
                Text("这次还没有照片，也没有已经保存的书签。可以填写下面的说明，或在完成时写上实际读到的位置。",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                Field("学习产出 / 无照片说明",waiver,{waiver=it},single=false)
            } else if(images.isEmpty())DetailDisclosure("补充纸质学习记录（可选）"){Field("学习产出 / 无照片说明",waiver,{waiver=it},single=false)}
            EntryRow("task/"+RouteIds.encode(id)+"/notes",summary=if(note.isBlank())"随时记录错因与理解" else note.take(60),title="学习笔记",onOpen=LocalEntryNavigation.current?.open ?: {})
            Button({
                focus.clearFocus();keyboard?.hide();finishWaiver=waiver
                finishAccuracy=accuracy.toInt();finishIndependence=independent;finishMode=listOf("基础","计算题","算法题","综合题")[mode];finishOpen=true
            },enabled=independent>=0 && eligible && task.status !in listOf("已完成","等待复习","已延期"),modifier=Modifier.fillMaxWidth()){Text("提交本次学习")}
            val review=s.reviews.find{it.nodeId==node.id}
            if(review!=null)Text("下次复习：${review.dueDate} · 根据本次表现调整")
            TextButton({wrongImageId=null;showWrong=true}){Text("手动记录一道错题")}
            if(task.finished()){
                TextButton({showUndo=true}){Text("撤销或更正这次完成")}
                if(s.record<String>("schedule-retry")!=null)TextButton({
                    vm.actResult({
                        if(vm.repo.retryFailedSchedule()=="already-settled") error("后续安排已经处理过，没有再次改动任务")
                    }){err-> if(err==null)vm.message.value="后续安排已重试"}
                }){Text("只重试后续排程")}
            }
            if(s.canMove(task))OutlinedButton({edit=true}){Text("编辑内容 / 调整日期与时间")}
            if(!task.finished() && task.status!="已延期")TextButton({vm.pauseTimer();vm.act("已保留记录，按额度续学"){vm.repo.defer(task)}}){Text(if(LocalDate.parse(task.date)>LocalDate.now())"顺延至${LocalDate.parse(task.date).plusDays(1)}" else "延期至明天")}
            if(task.status=="未开始" && !s.hasWork(task))TextButton({deleteTask=true}){Text("删除未开始的任务")}
            }
        } }
        }
      }
        if(page=="learn") {
      Surface(color=MaterialTheme.colorScheme.surfaceContainerLow,shadowElevation=2.dp) {
          Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=if(shortScreen)4.dp else 8.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
              val future=LocalDate.parse(task.date)>LocalDate.now()
              val finishedTask=task.finished() || task.status=="已延期"
              Button({
                  if(finishedTask)scope.launch{list.animateScrollToItem((list.layoutInfo.totalItemsCount-1).coerceAtLeast(0))}
                  else if(future)edit=true
                  else if(timer==id)vm.pauseTimer()
                  else vm.enterTaskForStudy(task,true)
              },Modifier.weight(1f).heightIn(min=48.dp).testTag("task-primary"),enabled=eligible || finishedTask) {
                  Text(if(task.finished())"查看记录" else if(task.status=="已延期")"顺延记录" else if(future)"调整安排" else if(timer==id)"暂停计时" else "开始学习")
              }
              if(task.finished())OutlinedButton({openPage("task/"+RouteIds.encode(id)+"/notes")},Modifier.weight(1f).heightIn(min=48.dp)){Text("保存笔记")}
              else OutlinedButton({scope.launch{list.animateScrollToItem((list.layoutInfo.totalItemsCount-1).coerceAtLeast(0))}},Modifier.weight(1f).heightIn(min=48.dp)){Text("填结果")}
          }
      }
        }
    }
    if(stuckOpen)StuckDialog(
        vm, s, task,
        close = { stuckOpen = false },
        onOpenFormula = { stuckOpen = false; formulaOpen = true },
        // 直接弹出本页书签与下次位置（W01）：就地编辑书签，不另开资料系统。
        onOpenBookmark = { stuckOpen = false; bookmarkOpen = true },
        // 英语任务才挂词汇本；其他科目点这个按钮会被 StuckDialog 隐藏。
        onOpenVocab = { stuckOpen = false; vocabOpen = true },
        // 学习工具盒路由到 hub 的"工具"标签（index 5）。
        onOpenHub = { stuckOpen = false; onOpenHub(5) }
    )
    if(vocabOpen)VocabBookDialog(vm,s){vocabOpen=false}
    if(bookmarkOpen)PagePortal("task/"+RouteIds.encode(id)+"/bookmarks",{bookmarkOpen=false}) {
        EntryPage("书签与接着读的位置",{bookmarkOpen=false}){BookProgressPanel(vm,s,node,initiallyExpanded=true)}
    }
    if(swapOpen)SwapTaskDialog(vm,s,task){swapOpen=false}
    if(formulaOpen)FormulaDialog(vm,task.id){formulaOpen=false}
    if(showWrong)WrongEditor(vm,task,wrongImage){showWrong=false}
    if(finishOpen)PagePortal("task/"+RouteIds.encode(id)+"/finish?args="+entryArgs(FinishEntryArgs(finishAccuracy,finishIndependence,finishWaiver,finishMode)),{finishOpen=false}) {
      FinishTaskDialog(s,task,node,{if(page=="finish")back() else finishOpen=false}){progress,done->
          noteSealed=true
          noteEpoch=vm.bumpDraftEpoch(noteKey)
          vm.pauseTimer()
          var alreadyRecorded=false
          vm.actResult({
              val current=vm.repo.dao.tasks().first{it.id==task.id}
              if(current.finished()) alreadyRecorded=true
              else {
                  vm.repo.complete(task,finishAccuracy,finishIndependence,finishWaiver,finishMode,vm.repo.snapshot().record<String>(noteKey) ?: current.note,progress)
                  vm.repo.dao.deleteVersion(noteKey)
              }
          }){err->
              if(err==null){
                  vm.message.value=when{
                      alreadyRecorded->"这项学习已经记录，没有再次提交"
                      else->"学习已记录，下一步从实际书签继续"
                  }
                  finishOpen=false
                  done(null)
                  if(page=="finish")back()
                  // 完成记录已经提交。全程重排放在锁外，失败只标记重试，不把对话框留在「保存中…」。
                  if(!alreadyRecorded) vm.refreshScheduleAfterSave()
              } else {
                  noteSealed=false
                  if(err.contains("学习证据"))needEvidence=true
                  done(err)
              }
          }
      }
    }
    if(showUndo)AlertDialog({showUndo=false},title={Text("撤销或更正这次完成")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(if(undoCorrect)"更正使用当前填写的正确率、独立程度和题型，并从完成前的掌握重算。小测原卷不改。" else "撤销收回这次完成对掌握、复习和书签的影响。小测原卷、照片和更早的记录保留。之后又有新的完成时不会改。")
        Field("原因",undoReason,{undoReason=it},single=false)
        TextButton({showUndo=false}){Text("取消")}
    }},confirmButton={TextButton({
        vm.actResult({
            if(undoCorrect)vm.repo.correctCompletion(task.id,accuracy.toInt(),independent,listOf("基础","计算题","算法题","综合题")[mode],undoReason)
            else vm.repo.undoCompletion(task.id,undoReason)
        }){err-> if(err==null){showUndo=false;vm.message.value=if(undoCorrect)"成绩已更正" else "这次完成已撤销"}}
    }){Text(if(undoCorrect)"保存更正" else "撤销完成")}},dismissButton={TextButton({undoCorrect=!undoCorrect}){Text(if(undoCorrect)"改为整次撤销" else "改为更正分数")}})
    if(edit)TaskEditor(vm,s,task){edit=false}
    if(deleteTask)Confirm("删除未开始的任务？","仅移除此任务与预排时段。已有学习记录的任务请使用延期。",{deleteTask=false},{vm.act("任务已删除"){vm.repo.deleteUnstarted(task);kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){back()}};deleteTask=false})
    deleting?.let{img->Confirm("删除此附件？","学习记录会保留，其他附件不受影响。",{deletingId=null},{vm.act{vm.repo.removeImage(img)};deletingId=null})}
    preview?.let{img->EvidenceViewer(vm,img){previewId=null}}
}

@Composable fun EvidenceThumbnail(vm: StudyViewModel,img: EvidenceImage,onClick: ()->Unit) {
    val file=File(vm.repo.evidenceDir,img.fileName)
    if(img.mime=="text/plain")TextButton(onClick){Text("查看代码文件")}
    else {
        val bitmap by produceState<android.graphics.Bitmap?>(null,img.fileName) {
            value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{inSampleSize=4}) }
        }
        bitmap?.let{Image(it.asImageBitmap(),"学习证据，点击查看",Modifier.fillMaxWidth().heightIn(max=220.dp).clickable(onClick=onClick))}
    }
}

@Composable fun EvidenceViewer(vm: StudyViewModel,img: EvidenceImage,close: ()->Unit) {
    val file=File(vm.repo.evidenceDir,img.fileName)
    PagePortal("evidence/view?args="+entryArgs(img),close) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(20.dp)) {
                EntryHeader({Text("附件预览")},close)
                if(img.mime=="text/plain") {
                    val text=remember(file){runCatching{file.readText().take(100000)}.getOrDefault("无法读取附件")}
                    Text(text,Modifier.verticalScroll(rememberScrollState()),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
                } else {
                    var scale by remember{mutableFloatStateOf(1f)};var offset by remember{mutableStateOf(Offset.Zero)}
                    val bitmap by produceState<android.graphics.Bitmap?>(null,file){value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeFile(file.path,bounds)
                        var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2400)sample*=2
                        BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{inSampleSize=sample})
                    }}
                    bitmap?.let { Image(it.asImageBitmap(),"全屏学习图片，可双指缩放",Modifier.fillMaxSize().pointerInput(Unit){detectTransformGestures{_,pan,zoom,_->scale=(scale*zoom).coerceIn(1f,6f);offset=if(scale==1f)Offset.Zero else offset+pan}}.graphicsLayer(scaleX=scale,scaleY=scale,translationX=offset.x,translationY=offset.y)) }
                }
            }
        }
    }
}

@Composable fun WrongEditor(vm: StudyViewModel,task: LearningTask,image: EvidenceImage?,close: ()->Unit) {
    PagePortal("task/"+RouteIds.encode(task.id)+"/wrong?image="+(image?.id.orEmpty()),close) {
    var type by rememberSaveable{mutableIntStateOf(0)};var reason by rememberSaveable{mutableStateOf("")};var solution by rememberSaveable{mutableStateOf("")}
    val types=listOf("概念不清","运算错误","审题错误","方法不会","公式记错","时间不够","粗心","其他")
    EntryForm(close,title={Text("把错因留下来")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Choice("错误类型",types,type,{type=it});Field("为什么做错",reason,{reason=it},single=false);Field("正确思路 / 订正方式",solution,{solution=it},single=false)
        Text("明天进入复习队列，重新独立做对后才能移出。",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton({vm.act("错题已归档"){vm.repo.addWrong(task,image,types[type],reason,solution)};if(reason.isNotBlank())close()}){Text("记录错题")}},dismissButton={TextButton(close){Text("取消")}})
    }
}

@Composable fun TaskEditor(vm: StudyViewModel,s: StudySnapshot,t: LearningTask,close: ()->Unit) {
    PagePortal("task/"+RouteIds.encode(t.id)+"/edit",close) {
    val a=s.assignments.find{it.taskId==t.id}
    var title by rememberSaveable(t.id){mutableStateOf(t.title)};var date by rememberSaveable(t.id){mutableStateOf(t.date)}
    var time by rememberSaveable(t.id){mutableStateOf(clock(a?.startMinute ?: 1140))};var length by rememberSaveable(t.id){mutableStateOf(t.minutes.toString())}
    var note by rememberSaveable(t.id){mutableStateOf(t.note)};var source by rememberSaveable(t.id){mutableStateOf(t.customSource)}
    var error by rememberSaveable(t.id){mutableStateOf("")};var over by rememberSaveable(t.id){mutableStateOf(false)}
    val parsedDay=runCatching{LocalDate.parse(date)}.getOrNull()
    val target=parsedDay?.let{Planner.suggestedMinutes(s,it)}
    val others=if(parsedDay==null)0 else s.tasks.filter{it.date==date && it.id!=t.id && it.status!="已延期"}.distinctBy{it.id}.sumOf{it.minutes}
    val total=others+(length.toIntOrNull() ?: 0)
    EntryForm(close,title={Text("调整学习任务")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Field("任务标题",title,{title=it},error=error.takeIf{it.contains("标题")})
        Field("日期 YYYY-MM-DD",date,{date=it},error=error.takeIf{it.contains("日期") || parsedDay==null})
        Field("开始时间 HH:mm",time,{time=it},error=error.takeIf{it.contains("时间")})
        Field("分钟（${TaskLimits.MIN}–${TaskLimits.MAX}）",length,{length=it},numeric=true,error=error.takeIf{it.contains("分钟")})
        Field("个人材料 / 题号",source,{source=it});Field("备注",note,{note=it},single=false)
        if(parsedDay==null || target==null)Text("日期还没写完整，不能用今天的额度代替这一天。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        else {
            Text("$date 当天目标 $target 分钟 · 这一天其他已排 $others 分钟（含已完成）· 修改后 $total 分钟",
                style=MaterialTheme.typography.bodySmall,color=if(total>target)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            if(total>target){
                Row(Modifier.fillMaxWidth().clickable(role=Role.Checkbox){over=!over},verticalAlignment=Alignment.CenterVertically){
                    Checkbox(over,null);Text("仅 $date 临时超额 ${total-target} 分钟",style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton({
        val day=runCatching{LocalDate.parse(date)}.getOrNull()
        val start=runCatching{parseClock(time)}.getOrNull()
        val len=length.toIntOrNull()
        val message=when{
            title.isBlank() -> "任务标题不能为空"
            day==null -> "日期格式应为 YYYY-MM-DD"
            start==null -> "开始时间格式应为 HH:mm"
            len==null || !TaskLimits.valid(len) -> "分钟请输入 ${TaskLimits.MIN}–${TaskLimits.MAX} 的整数"
            start<0 || start+len!!>1440 -> "结束时间超过 24:00，请缩短或提前"
            target!=null && total>target && !over -> "已超过 $date 当天目标 ${total-target} 分钟：勾选临时超额，或先减少其他未开始任务"
            else -> null
        }
        if(message!=null){error=message;return@TextButton}
        error=""
        vm.act("任务已调整"){vm.repo.moveTask(t,day!!,start!!,len!!,title,note,source,over);kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){close()}}
    }){Text("保存")}},dismissButton={TextButton(close){Text("取消")}})
    }
}

