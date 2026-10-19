package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.yanxu.study.data.*
import androidx.compose.ui.platform.LocalContext
import java.io.File

@Composable fun LocalMaterialPanel(vm:StudyViewModel,node:SyllabusNode,task:LearningTask) {
    if(node.id.substringAfterLast('-').toIntOrNull() !in 118..128 || node.subjectId!="cs")return
    val library=remember{vm.repo.localStudyLibrary}
    val context=LocalContext.current
    val candidates=remember(node.id){library.forNode(node.id)}
    if(candidates.isEmpty())return
    val state by vm.state.collectAsState()
    val snapshot=state ?: return
    val step=snapshot.identity(task).step
    val read=cn.yanxu.study.engine.StudyMaterials.fields(task.customSource)["今天只读"].orEmpty()
    val point=candidates.maxByOrNull{p->listOf("分层","封装","带宽","时延","地址","模型","拓扑").count{it in p.title && it in read}*100 - candidates.indexOf(p).let{(it-step+1+candidates.size)%candidates.size}} ?: return
    var code by rememberSaveable(task.id){mutableStateOf(point.code)}
    val selected=library.points.find{it.code==code} ?: point
    val exerciseKey="local-exercise:${task.nodeId}:${selected.code}"
    val completed=snapshot.record<List<Int>>(exerciseKey).orEmpty()
    var opened by rememberSaveable(task.id){mutableStateOf(false)}
    var pdfPage by rememberSaveable(task.id){mutableStateOf<Int?>(null)}
    val scope=rememberCoroutineScope()
    val savedPdfPage=snapshot.record<Int>("pdf-page:${node.id}")
    val mainlineRequest=snapshot.mainlineReturn()
    LaunchedEffect(mainlineRequest?.at,task.id){
        val request=mainlineRequest ?: return@LaunchedEffect
        if(request.taskId!=task.id || request.pdfPage<=0 || pdfPage!=null)return@LaunchedEffect
        val file=File(context.cacheDir,"materials/network-original.pdf")
        val ready=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
            runCatching{
                if(!file.exists()){file.parentFile!!.mkdirs();context.assets.open("network-original.pdf").use{input->file.outputStream().use{input.copyTo(it)}}}
                file.isFile
            }.getOrDefault(false)
        }
        if(ready)pdfPage=request.pdfPage
        else vm.message.value="主线资料副本无法打开；请点“打开本节原文”重新生成，再继续阅读。"
        vm.act(null){vm.repo.dao.deleteVersion("mainline-return")}
    }
    pdfPage?.let{page->PdfMaterialDialog(File(context.cacheDir,"materials/network-original.pdf"),page,{pdfPage=null}){p->
        scope.launch{vm.repo.putRecord("pdf-page:${node.id}",p)}
    }}
    Text("本地补充：${selected.code} ${selected.title} · PDF第${selected.firstPage}–${selected.lastPage}页",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
    TextButton({opened=true}){Text("打开你提供的讲解与例题")}
    if(!opened)return
    Dialog({opened=false},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.padding(16.dp)) {
                    Text("${selected.code} ${selected.title}",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                    IconButton({opened=false}){Icon(Icons.Outlined.Close,"关闭资料")}
                }
                LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    item {
                        var catalog by rememberSaveable(task.id){mutableStateOf("")}
                        DetailDisclosure(if(catalog.isBlank())"资料目录 · 全部${library.points.size}个知识点" else "正在搜索当前资料"){
                            Field("搜索知识点",catalog,{catalog=it})
                            if(catalog.isNotBlank())TextButton({catalog=""}){Text("清除搜索")}
                            library.points.filter{catalog.isBlank() || (it.code+it.title).contains(catalog)}.forEach{p->
                                TextButton({code=p.code}){Text("${p.code} ${p.title}${if(p.code==selected.code)" · 当前" else ""}")}
                            }
                        }
                    }
                    item { Text("${library.title}\n原PDF第${selected.firstPage}–${selected.lastPage}页 · 正文摘录与原PDF均已内置",style=MaterialTheme.typography.bodySmall)
                        TextButton({vm.act{
                            val file=File(context.cacheDir,"materials/network-original.pdf").apply{parentFile!!.mkdirs()}
                            if(!file.exists())context.assets.open("network-original.pdf").use{input->file.outputStream().use{input.copyTo(it)}}
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){pdfPage=selected.firstPage}
                        }}){Text("打开本节原文 · 第${selected.firstPage}页")}
                        savedPdfPage?.takeIf{it!=selected.firstPage}?.let{page->
                            TextButton({vm.act{
                                val file=File(context.cacheDir,"materials/network-original.pdf").apply{parentFile!!.mkdirs()}
                                if(!file.exists())context.assets.open("network-original.pdf").use{input->file.outputStream().use{input.copyTo(it)}}
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){pdfPage=page}
                            }}){Text("继续上次阅读 · 第${page}页")}
                        }
                    }
                    item { SurfaceCard {
                        Text("今天先读这一小段",style=MaterialTheme.typography.titleMedium)
                        Text(selected.definition)
                        selected.explanations.firstOrNull()?.let{Text(it.h,style=MaterialTheme.typography.labelLarge);Text(it.t)}
                    } }
                    item { SurfaceCard { DetailDisclosure("其余讲解，按需再读") {
                        selected.explanations.drop(1).forEach{Text(it.h,style=MaterialTheme.typography.titleSmall);Text(it.t)}
                        selected.rules.forEach{Text(it)};Text(selected.trap)
                    } } }
                    item { Text("从第一道未完成例题继续",style=MaterialTheme.typography.titleMedium) }
                    selected.examples.forEach { example->
                        item { SurfaceCard {
                            val savedKey="local-answer:${task.nodeId}:${selected.code}:${example.no}"
                            val draftKey="local-draft:${task.id}:${selected.code}:${example.no}"
                            val legacyDraftKey="local-draft:${task.nodeId}:${selected.code}:${example.no}"
                            val savedAnswer=snapshot.record<String>(savedKey).orEmpty()
                            if(example.no==selected.examples.firstOrNull{it.no !in completed}?.no) {
                                Text("例题${example.no} · PDF第${example.page}页",style=MaterialTheme.typography.labelLarge)
                                Text(example.stem)
                                var answer by rememberSaveable(task.id,selected.code,example.no){mutableStateOf(snapshot.record<String>(draftKey) ?: snapshot.record<String>(legacyDraftKey) ?: "")}
                                var dirty by rememberSaveable(task.id,selected.code,example.no){mutableStateOf(false)}
                                var sealed by remember(task.id,selected.code,example.no){mutableStateOf(false)}
                                var ticket by remember(task.id,selected.code,example.no){mutableIntStateOf(vm.currentDraftEpoch(draftKey))}
                                val latestAnswer=rememberUpdatedState(answer)
                                val latestTicket=rememberUpdatedState(ticket)
                                val latestSealed=rememberUpdatedState(sealed)
                                LaunchedEffect(answer,ticket,sealed){
                                    if(!dirty || sealed)return@LaunchedEffect
                                    val epoch=ticket
                                    kotlinx.coroutines.delay(300)
                                    vm.flushText(draftKey,epoch,answer,"")
                                }
                                DisposableEffect(draftKey){onDispose{if(dirty && !latestSealed.value)vm.flushText(draftKey,latestTicket.value,latestAnswer.value,"")}}
                                Field("先写下你的答案 / 推导",answer,{dirty=true;sealed=false;answer=it},single=false)
                                val storedDraft=snapshot.record<String>(draftKey)
                                Text(when{
                                    sealed->"已提交。草稿不会再覆盖这条作答"
                                    storedDraft==answer->"草稿已保存，尚未提交"
                                    dirty->"正在保存草稿"
                                    else->"输入或清空都会保存。提交后才算完成这道例题"
                                },style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton({
                                    if(answer.isBlank()){vm.message.value="请先记录作答";return@TextButton}
                                    sealed=true
                                    ticket=vm.bumpDraftEpoch(draftKey)
                                    vm.actResult({
                                        vm.repo.putRecord(savedKey,answer)
                                        vm.repo.putRecord("local-work:${task.id}:${selected.code}:${example.no}","submitted")
                                        vm.repo.putRecord(exerciseKey,(completed+example.no).distinct())
                                        vm.repo.dao.deleteVersion(draftKey)
                                    }){err->
                                        if(err==null)vm.message.value="例题进度已保存"
                                        else {sealed=false;vm.message.value=err}
                                    }
                                }){Text("记录作答并完成此例题")}
                                DetailDisclosure("作答后查看答案与步骤") { Text(example.answer);example.solution.orEmpty().forEach{Text(it,style=MaterialTheme.typography.bodySmall)} }
                            } else DetailDisclosure("例题${example.no} · ${if(example.no in completed)"已完成 · 查看作答" else "留待后续"}（第${example.page}页）") {
                                Text(example.stem)
                                Text("我的作答",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                                Text(savedAnswer.ifBlank{"（这条旧记录没有保存作答内容）"},style=MaterialTheme.typography.bodyMedium)
                                if(example.no in completed)Text("这是已提交的例题。要改答案请先在下方重写；节点上的旧作答不会锁住以后的任务。",style=MaterialTheme.typography.bodySmall)
                                DetailDisclosure("查看参考答案") {Text(example.answer);example.solution.orEmpty().forEach{Text(it,style=MaterialTheme.typography.bodySmall)}}
                                if(example.no in completed){
                                    var revise by rememberSaveable(selected.code,example.no){mutableStateOf(savedAnswer)}
                                    Field("修改已提交的作答",revise,{revise=it},single=false)
                                    TextButton({vm.act("例题作答已修改"){require(revise.isNotBlank()){"请先写下作答"};vm.repo.putRecord(savedKey,revise);vm.repo.putRecord("local-work:${task.id}:${selected.code}:${example.no}","submitted")}}){Text("保存修改")}
                                }
                            }
                        } }
                    }
                }
            }
        }
    }
}

