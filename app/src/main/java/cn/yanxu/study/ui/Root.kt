package cn.yanxu.study.ui

import android.app.Activity
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.core.app.NotificationManagerCompat
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.*
import cn.yanxu.study.data.finished
import java.time.LocalDate

@Composable fun YanXuRoot(vm: StudyViewModel, initialTaskId: String? = null, onWidgetTaskConsumed: () -> Unit = {}) {
    val theme by vm.theme.collectAsStateWithLifecycle()
    val dark=theme=="dark" || (theme=="system" && isSystemInDarkTheme())
    val view=LocalView.current
    SideEffect {
        (view.context as? Activity)?.let { activity->
            WindowCompat.getInsetsController(activity.window,view).apply {
                isAppearanceLightStatusBars=!dark
                isAppearanceLightNavigationBars=!dark
            }
        }
    }
    val colors=yanxuColorScheme(dark)
    MaterialTheme(colorScheme=colors,typography=Typography(
        headlineMedium=TextStyle(fontWeight=FontWeight.SemiBold,fontSize=28.sp,lineHeight=39.sp,letterSpacing=(-0.6).sp),
        headlineSmall=TextStyle(fontWeight=FontWeight.SemiBold,fontSize=24.sp,lineHeight=34.sp,letterSpacing=(-0.4).sp),
        titleLarge=TextStyle(fontWeight=FontWeight.SemiBold,fontSize=21.sp,lineHeight=30.sp),
        titleMedium=TextStyle(fontWeight=FontWeight.Medium,fontSize=16.sp,lineHeight=25.sp),
        bodyMedium=TextStyle(fontSize=14.sp,lineHeight=23.sp),bodySmall=TextStyle(fontSize=12.sp,lineHeight=19.sp)
    ),shapes=Shapes(small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(18.dp),large=RoundedCornerShape(24.dp))) {
        val s by vm.state.collectAsStateWithLifecycle()
        val busy by vm.busy.collectAsStateWithLifecycle()
        val scheduleUpdating by vm.scheduleUpdating.collectAsStateWithLifecycle()
        val scheduleError by vm.scheduleError.collectAsStateWithLifecycle()
        val draftPersistence by vm.draftPersistence.collectAsStateWithLifecycle()
        val firstContent=remember { java.util.concurrent.atomic.AtomicBoolean() }
        val firstInteractive=remember { java.util.concurrent.atomic.AtomicBoolean() }
        LaunchedEffect(s!=null,busy) {
            if(s!=null) {
                withFrameNanos { }
                if(firstContent.compareAndSet(false,true))android.util.Log.i("YanXuStartup","contentFrameAtMs=${android.os.SystemClock.elapsedRealtime()}")
                if(!busy && firstInteractive.compareAndSet(false,true))android.util.Log.i("YanXuStartup","interactiveFrameAtMs=${android.os.SystemClock.elapsedRealtime()}")
            }
        }
        val msg by vm.message.collectAsStateWithLifecycle()
        val roastEnabled by vm.roastNotifications.collectAsStateWithLifecycle()
        val notificationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(!granted)vm.message.value="通知未开启，欠任务狠话会保留在首页"}
        LaunchedEffect(s?.profile?.onboarded,roastEnabled) {
            val context=view.context
            if(s?.profile?.onboarded==true && roastEnabled && Build.VERSION.SDK_INT>=33) {
                val prefs=context.getSharedPreferences("motivation-history",android.content.Context.MODE_PRIVATE)
                if(!prefs.getBoolean("notification-asked",false)) {
                    prefs.edit().putBoolean("notification-asked",true).apply()
                    if(!NotificationManagerCompat.from(context).areNotificationsEnabled())notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        val snackbar=remember{SnackbarHostState()}
        LaunchedEffect(msg) { msg?.let { snackbar.showSnackbar(it); vm.message.value=null } }
        val lifecycle=LocalLifecycleOwner.current
        DisposableEffect(lifecycle) {
            val observer=LifecycleEventObserver { _,e->
                if(e==Lifecycle.Event.ON_START){vm.reconcileSchedule();TodayWidgetProvider.refresh(view.context)}
            }
            lifecycle.lifecycle.addObserver(observer); onDispose{lifecycle.lifecycle.removeObserver(observer)}
        }
        val nav=rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        var widgetConsumed by rememberSaveable(initialTaskId){androidx.compose.runtime.mutableStateOf(false)}
        LaunchedEffect(initialTaskId,s?.profile?.onboarded,s?.tasks?.size,entry?.destination?.route){
            if(widgetConsumed || initialTaskId.isNullOrBlank())return@LaunchedEffect
            val snap=s ?: return@LaunchedEffect
            if(!snap.profile.onboarded)return@LaunchedEffect
            val task=snap.tasks.find{it.id==initialTaskId} ?: return@LaunchedEffect
            // 导航图还没建立就跳转，NavController 会抛「Navigation graph has not been set」直接崩掉。
            // entry 为 null 说明 NavHost 还没设置图；把它放进 key，图就绪后这个副作用会自己再跑一次。
            if(entry==null)return@LaunchedEffect
            widgetConsumed=true
            // C29：桌面卡片点击是主动学习入口。重复点击同一任务不会重开会话。
            // F09：与标题、继续、开始专注共用同一入口策略，今天可执行任务进入即计时并联动管控。
            if(task.date==LocalDate.now().toString() && !task.finished() && task.status!="已延期")vm.enterTaskForStudy(task)
            nav.navigate(RouteIds.task(task.id)){launchSingleTop=true}
            onWidgetTaskConsumed()
        }
        val route=entry?.destination?.route ?: "today"
        val rawReply by (entry?.savedStateHandle?.getStateFlow<String?>("entry-reply",null) ?: remember{kotlinx.coroutines.flow.MutableStateFlow<String?>(null)}).collectAsStateWithLifecycle()
        val reply=readEntryArgs(rawReply,EntryReply::class.java)
        val openPage:(String)->Unit={target->
            if(target=="me/guard")view.context.startActivity(android.content.Intent(view.context,cn.yanxu.study.guard.FocusGuardActivity::class.java))
            else nav.navigate(target){launchSingleTop=true;restoreState=EntryRoutes.restorable(target)}
        }
        val backPage:()->Unit={
            val current=nav.currentBackStackEntry
            if(current!=null && EntryRoutes.restorable(current.destination.route.orEmpty()))nav.popBackStack(current.destination.id,true,true)
            else nav.popBackStack()
        }
        fun closePage(owner:String):()->Unit={if(nav.currentBackStackEntry?.id==owner)backPage()}
        // 字号由 Text 自行响应；容器不再按字号重复放大。
        val timerTaskId by vm.timerTask.collectAsStateWithLifecycle()
        val timerSeconds by vm.timerSeconds.collectAsStateWithLifecycle()
        CompositionLocalProvider(LocalEntryNavigation provides EntryNavigation(route,openPage,backPage,reply,{entry?.savedStateHandle?.set<String?>("entry-reply",null)},{key,value->nav.previousBackStackEntry?.savedStateHandle?.set("entry-reply",entryArgs(EntryReply(key,value)));backPage()})) {
        Scaffold(snackbarHost={},bottomBar={
            Column(if(s?.profile?.onboarded==true && route in EntryRoutes.top)Modifier else Modifier.navigationBarsPadding()) {
                // 为提示条保留布局空间，避免覆盖任务页底部主操作。
                SnackbarHost(snackbar,Modifier.testTag("status-snackbar"))
                val persistenceStatus=listOfNotNull(if(scheduleUpdating)"正在更新学习安排" else null,scheduleError,draftPersistence).joinToString(" · ")
                if(persistenceStatus.isNotBlank())Surface(color=MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=3.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(persistenceStatus,Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,maxLines=2)
                        if(scheduleError!=null)TextButton({vm.reconcileSchedule()}){Text("重试")}
                    }
                }
                // R07：离开任务页后仍能看到当前计时并暂停/返回，不重新加会遮住首页的大悬浮条。
                val active=timerTaskId?.let{id->s?.tasks?.find{it.id==id}}
                if(active!=null && route!="today" && !route.startsWith("task")) {
                    Surface(color=MaterialTheme.colorScheme.surfaceContainerLow,tonalElevation=2.dp,modifier=Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=2.dp).heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text("学习中 ${"%02d:%02d".format(timerSeconds/60,timerSeconds%60)}",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge,maxLines=1)
                            TextButton({vm.pauseTimer()}){Text("暂停")}
                            TextButton({nav.navigate(RouteIds.task(active.id)){launchSingleTop=true}}){Text("回到任务")}
                        }
                    }
                }
                AnimatedVisibility(s?.profile?.onboarded==true && route in EntryRoutes.top,enter=fadeIn(tween(180))+expandVertically(tween(240)),exit=fadeOut(tween(120))+shrinkVertically(tween(240))) {
                NavigationBar(containerColor=MaterialTheme.colorScheme.surfaceContainerLow,tonalElevation=0.dp,modifier=Modifier.heightIn(min=80.dp).testTag("bottom-navigation")) {
                    listOf(Triple("today","今日",Icons.Outlined.WbSunny),Triple("plan","计划",Icons.Outlined.CalendarMonth),Triple("review","复盘",Icons.Outlined.Insights),Triple("me","我的",Icons.Outlined.PersonOutline)).forEach { (r,label,icon)->
                        NavigationBarItem(selected=route==r,onClick={if(route!=r)nav.navigate(r){popUpTo("today"){saveState=true};launchSingleTop=true;restoreState=true}},icon={Icon(icon,null)},label={Text(label,maxLines=1)},colors=NavigationBarItemDefaults.colors(indicatorColor=MaterialTheme.colorScheme.primaryContainer,selectedIconColor=MaterialTheme.colorScheme.primary))
                    }
                }
                }
            }
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).testTag("destination:$route")) {
                val snapshot=s
                val startupError by vm.startupError.collectAsStateWithLifecycle()
                if(snapshot==null && startupError!=null)Column(Modifier.align(Alignment.Center).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Text(startupError ?: "",color=MaterialTheme.colorScheme.error)
                    Text("这次没有清空本机学习记录。可以重试打开；打开之后仍可从「我的」导出备份。",style=MaterialTheme.typography.bodySmall)
                    Button({vm.openLibrary()}){Text("重试")}
                }
                else if(snapshot==null)CircularProgressIndicator(Modifier.align(Alignment.Center))
                else if(!snapshot.profile.onboarded)Onboarding(vm,snapshot)
                else NavHost(nav,"today",enterTransition={
                    val roots=listOf("today","plan","review","me")
                    val direction=if(targetState.destination.route !in roots || initialState.destination.route !in roots || roots.indexOf(targetState.destination.route)>=roots.indexOf(initialState.destination.route))1 else -1
                    fadeIn(tween(240))+slideInHorizontally(tween(280)){it*direction/14}
                },exitTransition={fadeOut(tween(160))},
                    popEnterTransition={fadeIn(tween(240))+slideInHorizontally(tween(280)){-it/14}},
                    popExitTransition={fadeOut(tween(160))}) {
                    entryLeafPages(vm,snapshot,openPage,backPage,::closePage)
                    composable("today"){TodayScreen(vm,snapshot,onOpen=openPage,openQuiz={nav.navigate(RouteIds.quiz(it))},onOpenHub={tab->openPage(EntryRoutes.hub(tab))},onOpenReview={nav.navigate("review"){launchSingleTop=true}},onOpenAi={nav.navigate("ai")}){nav.navigate(RouteIds.task(it))}}
                    composable("today/more?date={date}"){owner->
                        val date=owner.arguments?.getString("date") ?: LocalDate.now().toString()
                        EntryPage("更多今日信息",backPage){EntryMenu("today/more",onOpen={openPage(if(it.startsWith("today/"))it+"?date="+date else it)})}
                    }
                    listOf("progress","capacity","continuations","rollover").forEach{part->composable("today/$part?date={date}"){owner->
                        val target="today/$part"
                        EntryPage(EntryRoutes.spec(target).title,backPage){TodayScreen(vm,snapshot,page=target,selectedDate=owner.arguments?.getString("date"),onOpen=openPage){openPage(RouteIds.task(it))}}
                    }}
                    composable("plan"){PlanScreen(vm,snapshot,onOpen=openPage,openQuiz={nav.navigate(RouteIds.quiz(it))}){nav.navigate(RouteIds.task(it))}}
                    composable("plan/manage"){EntryPage("计划管理",backPage){EntryMenu("plan/manage",summaries=mapOf("me/program" to "备考与拓展的学习规则","plan/knowledge" to "知识点、前置关系与掌握情况","plan/curriculum" to "按日期概览各科任务与用时","plan/horizon" to "查看全程每天的预排任务"),onOpen=openPage)}}
                    composable("plan/knowledge"){EntryPage("知识树",backPage){KnowledgeTree(vm,snapshot){openPage(RouteIds.task(it))}}}
                    composable("plan/curriculum"){EntryPage("学习路线",backPage){CurriculumScreen(vm)}}
                    composable("plan/timetable"){EntryPage("课表与时间",backPage){CourseScreen(vm,snapshot)}}
                    composable("plan/horizon"){EntryPage("全程计划",backPage){HorizonScreen(vm,snapshot){openPage(RouteIds.task(it))}}}
                    composable("plan/replan"){EntryPage("重排预览与撤回",backPage){PlanReplanScreen(vm,snapshot)}}
                    composable("plan/rules"){EntryPage("排程口径",backPage){Column(Modifier.padding(20.dp)){Text("课程、缓冲和挡期先占用时间，备考使用剩余窗口。未来安排会根据真实掌握情况调整。点击任务编辑，长按上下拖动可每次调整15分钟；冲突时保留原安排。");EntryRow("me/capacity",onOpen=openPage)}}}
                    listOf("windows","import","block","exam-week","academic","semester","personal").forEach{part->composable("plan/$part"){owner->EntryScope("plan/$part"){
                        val close=closePage(owner.id)
                        when(part){
                            "windows"->AvailabilityEditor(vm,snapshot,close)
                            "import"->TimetableImportScreen(vm,snapshot,close)
                            "block"->BlockTimeDialog(vm,snapshot,close)
                            "exam-week"->ExamWeekDialog(vm,snapshot,close)
                            "academic"->AcademicCalendarDialog(vm,snapshot,close)
                            "semester"->SemesterSwitchDialog(vm,snapshot,close)
                            else->PersonalTimetableEditor(vm,close)
                        }
                    }}}
                    composable("plan/course/{id}"){owner->val id=RouteIds.decode(owner.arguments?.getString("id"));EntryScope("plan/course/"+RouteIds.encode(id)){CourseEditor(vm,snapshot.courses.find{it.id==id},closePage(owner.id))}}
                    composable("review"){ReviewScreen(vm,snapshot,openPage)}
                    composable("review/report"){EntryPage("学习报告",backPage){Statistics(vm,snapshot)}}
                    composable("review/practice"){EntryPage("错题与复习",backPage){PracticeHome(snapshot,openPage)}}
                    composable("review/daily"){EntryPage("每日复盘",backPage){ReflectionScreen(vm,snapshot)}}
                    composable("review/exams"){EntryPage("考试记录",backPage){ExamsScreen(vm,snapshot){openPage(RouteIds.task(it))}}}
                    composable("review/queue"){EntryPage("知识点复习队列",backPage){KnowledgeReviewQueue(vm,snapshot){openPage(RouteIds.task(it))}}}
                    composable("review/paper"){EntryPage("纸书回访",backPage){PaperReviewPage(vm,snapshot,openPage)}}
                    composable("wrong/random"){EntryPage("随机复习",backPage){RandomWrongPage(vm,snapshot,openPage)}}
                    composable("review/vocabulary"){owner->EntryScope("review/vocabulary"){VocabBookDialog(vm,snapshot,closePage(owner.id))}}
                    composable("wrong/bank"){owner->EntryScope("wrong/bank"){WrongBankScreen(vm,snapshot,{openPage(RouteIds.task(it))},closePage(owner.id),{openPage("ai-settings")},{openPage("ai/wrong/"+RouteIds.encode(it))})}}
                    composable("wrong/compare-select"){owner->EntryScope("wrong/compare-select"){WrongComparePicker(snapshot,closePage(owner.id)){openPage("wrong/compare/"+RouteIds.encode(it.joinToString(",")))}}}
                    composable("wrong/compare/{ids}"){owner->
                        val ids=RouteIds.decode(owner.arguments?.getString("ids")).split(',').filter{it.isNotBlank()}
                        EntryScope("wrong/compare/"+RouteIds.encode(ids.joinToString(","))){WrongCompareDialog(snapshot,ids,closePage(owner.id)){openPage(RouteIds.task(it))}}
                    }
                    composable("wrong/review/{ids}"){owner->
                        val ids=RouteIds.decode(owner.arguments?.getString("ids")).split(',').filter{it.isNotBlank()}
                        EntryScope("wrong/review/"+RouteIds.encode(ids.joinToString(","))){ReviewRoundDialog(vm,snapshot,ids,closePage(owner.id))}
                    }
                    listOf("bank-detail","detail","repractice").forEach{kind->composable("wrong/$kind/{id}"){owner->
                        val id=RouteIds.decode(owner.arguments?.getString("id"))
                        val wrong=snapshot.wrong.find{it.id==id}
                        EntryScope("wrong/$kind/"+RouteIds.encode(id)) {
                            if(wrong==null)EntryPage("错题",backPage){Text("这条错题已移除。",Modifier.padding(20.dp))}
                            else when(kind) {
                                "bank-detail"->WrongBankDetail(vm,snapshot,wrong,{openPage(RouteIds.task(it))},closePage(owner.id),{openPage("ai-settings")},{openPage("ai/wrong/"+RouteIds.encode(it))})
                                "detail"->WrongDetailDialog(vm,snapshot,wrong,closePage(owner.id)){openPage(RouteIds.task(it))}
                                else->WrongRepracticePage(vm,snapshot,wrong,closePage(owner.id))
                            }
                        }
                    }}
                    composable("review/reflection/{day}"){owner->val day=RouteIds.decode(owner.arguments?.getString("day"));EntryScope("review/reflection/"+RouteIds.encode(day)){ReflectionHistoryEditor(vm,snapshot,day,closePage(owner.id))}}
                    composable("review/exam/{id}"){owner->val id=RouteIds.decode(owner.arguments?.getString("id"));EntryScope("review/exam/"+RouteIds.encode(id)){ExamEditor(vm,snapshot.exams.find{it.id==id},id,closePage(owner.id))}}
                    composable("me"){MeScreen(vm,snapshot,onOpen=openPage)}
                    composable("me/profile"){owner->EntryScope("me/profile"){ProfileEditor(vm,snapshot,closePage(owner.id))}}
                    composable("me/capacity"){owner->EntryScope("me/capacity"){StudyProgramEditor(vm,snapshot,closePage(owner.id))}}
                    composable("me/operations"){owner->EntryScope("me/operations"){OperationHistoryDialog(vm,snapshot,closePage(owner.id))}}
                    composable("me/data"){EntryPage("数据与备份",backPage){EntryMenu("me/data",onOpen=openPage)}}
                    EntryRoutes.specs.filter{it.route.startsWith("me/") && it.route !in setOf("me/profile","me/capacity","me/operations","me/guard","me/data")}.forEach { page->
                        composable(page.route){EntryPage(page.title,backPage){MeDetailScreen(vm,snapshot,page.route,openPage)}}
                    }
                    composable("hub"){EntryPage("学习工具",backPage){EntryMenu("hub",onOpen=openPage)}}
                    composable("task/{id}/notes"){owner->TaskNotesPage(vm,snapshot,RouteIds.decode(owner.arguments?.getString("id")),closePage(owner.id))}
                    composable("task/{id}/photos"){owner->TaskScreen(vm,snapshot,RouteIds.decode(owner.arguments?.getString("id")),page="photos",back=closePage(owner.id))}
                    composable("task/{id}/bookmarks"){owner->
                        val id=RouteIds.decode(owner.arguments?.getString("id"))
                        val node=snapshot.tasks.find{it.id==id}?.let{task->snapshot.nodes.find{it.id==task.nodeId}}
                        EntryPage("书签与接着读的位置",closePage(owner.id)){if(node!=null)Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(20.dp)){BookProgressPanel(vm,snapshot,node,initiallyExpanded=true)} else Text("任务已移除。")}
                    }
                    (0..5).forEach { tab->
                        val target=EntryRoutes.hub(tab)
                        composable(target){StudyHubScreen(vm,snapshot,tab,openTask={openPage(RouteIds.task(it))},onAskAi={type,id,page->openPage("ai/$type/${RouteIds.encode(id)}?page=$page")},back=backPage)}
                    }
                    listOf("tools/calculator","tools/base","tools/units","tools/math","tools/cpp","tools/hardware","tools/formulas").forEachIndexed { tool,target->
                        composable(target){StudyToolScreen(vm,tool,backPage)}
                    }
                    composable("hub/{tab}"){ back->
                        val target=EntryRoutes.hub(back.arguments?.getString("tab")?.toIntOrNull() ?: 0)
                        LaunchedEffect(target){nav.navigate(target){popUpTo(back.destination.id){inclusive=true};launchSingleTop=true;restoreState=true}}
                    }
                    composable("task/{id}",enterTransition={fadeIn(tween(240))+slideInHorizontally(tween(300)){it/5}},popExitTransition={fadeOut(tween(180))+slideOutHorizontally(tween(260)){it/5}}){ back-> TaskScreen(vm,snapshot,RouteIds.decode(back.arguments?.getString("id")),onOpenTask={nav.navigate(RouteIds.task(it))},onAskAi={id->nav.navigate("ai/task/${RouteIds.encode(id)}")},onOpenHub={tab->openPage(EntryRoutes.hub(tab))}){nav.popBackStack()} }
                    composable("quiz/{id}"){ back-> TaskScreen(vm,snapshot,RouteIds.decode(back.arguments?.getString("id")),initialQuiz=true,onOpenTask={nav.navigate(RouteIds.task(it))},onAskAi={id->nav.navigate("ai/task/${RouteIds.encode(id)}")},onOpenHub={tab->openPage(EntryRoutes.hub(tab))}){nav.popBackStack()} }
                    composable("ai"){ AiChatScreen(vm,onBack={nav.popBackStack()},onOpenSettings={nav.navigate("ai-settings")},onOpenTask={nav.navigate(RouteIds.task(it))},onOpenNote={id->vm.setFocus("note",id);openPage("hub/cards")},onOpenWrong={id->openPage("wrong/bank-detail/"+RouteIds.encode(id))},onOpenBookmark={id->vm.setFocus("bookmark",id);openPage("hub/books")},onOpenTimetable={openPage("plan/timetable")},onOpenReminder={openPage("me/notifications")},onOpenBackup={openPage("me/data")}) }
                    composable("ai-settings"){ AiSettingsScreen(vm,snapshot,onBack={nav.popBackStack()},onOpenChat={nav.navigate("ai"){launchSingleTop=true}}) }
                    composable("ai/{type}/{id}?page={page}"){ back->
                        AiChatScreen(
                            vm,
                            contextType=back.arguments?.getString("type"),
                            contextId=RouteIds.decode(back.arguments?.getString("id")),
                            contextPage=back.arguments?.getString("page")?.toIntOrNull() ?: 0,
                            onBack={nav.popBackStack()},
                            onOpenSettings={nav.navigate("ai-settings")},
                            onOpenTask={nav.navigate(RouteIds.task(it))},
                            onOpenNote={id->vm.setFocus("note",id);openPage("hub/cards")},
                            onOpenWrong={id->openPage("wrong/bank-detail/"+RouteIds.encode(id))},
                            onOpenBookmark={id->vm.setFocus("bookmark",id);openPage("hub/books")},
                            onOpenTimetable={openPage("plan/timetable")},
                            onOpenReminder={openPage("me/notifications")},
                            onOpenBackup={openPage("me/data")}
                        )
                    }
                }
                // Register after NavHost so system back uses the same saved-state policy as the toolbar.
                BackHandler(enabled=EntryRoutes.restorable(route)){backPage()}
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                // 页面精简：撤掉底部悬浮“计时进行中”条。它与快捷入口重叠、并与任务页/FocusHero/通知栏的暂停按钮重复；
                // 计时状态在任务页状态条与首页焦点卡上如实展示，全局暂停走计时通知的操作按钮。
            }
        }
        }
    }
}
