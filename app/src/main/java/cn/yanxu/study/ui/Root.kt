package cn.yanxu.study.ui

import android.app.Activity
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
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

@Composable fun YanXuRoot(vm: StudyViewModel, initialTaskId: String? = null) {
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
        var widgetConsumed by rememberSaveable{androidx.compose.runtime.mutableStateOf(false)}
        LaunchedEffect(initialTaskId,s?.profile?.onboarded,s?.tasks?.size){
            if(widgetConsumed || initialTaskId.isNullOrBlank())return@LaunchedEffect
            val snap=s ?: return@LaunchedEffect
            if(!snap.profile.onboarded)return@LaunchedEffect
            val task=snap.tasks.find{it.id==initialTaskId} ?: return@LaunchedEffect
            widgetConsumed=true
            // C29：桌面卡片点击是主动学习入口。重复点击同一任务不会重开会话。
            if(task.date==LocalDate.now().toString() && !task.finished() && task.status!="已延期")vm.startTimer(task)
            nav.navigate(RouteIds.task(task.id)){launchSingleTop=true}
        }
        val entry by nav.currentBackStackEntryAsState()
        val route=entry?.destination?.route ?: "today"
        Scaffold(snackbarHost={SnackbarHost(snackbar)},bottomBar={
            AnimatedVisibility(s?.profile?.onboarded==true && !route.startsWith("task") && !route.startsWith("quiz") && !route.startsWith("ai"),enter=fadeIn(tween(180))+expandVertically(tween(240)),exit=fadeOut(tween(120))+shrinkVertically(tween(240))) {
            NavigationBar(containerColor=MaterialTheme.colorScheme.surfaceContainerLow,tonalElevation=0.dp) {
                listOf(Triple("today","今日",Icons.Outlined.WbSunny),Triple("plan","计划",Icons.Outlined.CalendarMonth),Triple("review","复盘",Icons.Outlined.Insights),Triple("me","我的",Icons.Outlined.PersonOutline)).forEach { (r,label,icon)->
                    NavigationBarItem(selected=route==r,onClick={if(route!=r)nav.navigate(r){popUpTo("today"){saveState=true};launchSingleTop=true;restoreState=true}},icon={Icon(icon,null)},label={Text(label)},colors=NavigationBarItemDefaults.colors(indicatorColor=MaterialTheme.colorScheme.primaryContainer,selectedIconColor=MaterialTheme.colorScheme.primary))
                }
            }
            }
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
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
                    val direction=if(listOf("today","plan","review","me").indexOf(targetState.destination.route)>=listOf("today","plan","review","me").indexOf(initialState.destination.route))1 else -1
                    fadeIn(tween(240))+slideInHorizontally(tween(280)){it*direction/14}
                },exitTransition={fadeOut(tween(160))},
                    popEnterTransition={fadeIn(tween(240))+slideInHorizontally(tween(280)){-it/14}},
                    popExitTransition={fadeOut(tween(160))}) {
                    composable("today"){TodayScreen(vm,snapshot,openQuiz={nav.navigate(RouteIds.quiz(it))},onOpenHub={tab->nav.navigate("hub/$tab")},onOpenReview={nav.navigate("review"){launchSingleTop=true}},onOpenAi={nav.navigate("ai")}){nav.navigate(RouteIds.task(it))}}
                    composable("plan"){PlanScreen(vm,snapshot,openQuiz={nav.navigate(RouteIds.quiz(it))}){nav.navigate(RouteIds.task(it))}}
                    composable("review"){ReviewScreen(vm,snapshot,onOpenHub={tab->nav.navigate("hub/$tab")},onAskAi={id->nav.navigate("ai/wrong/${RouteIds.encode(id)}")}){nav.navigate(RouteIds.task(it))}}
                    composable("me"){MeScreen(vm,snapshot,onOpenHub={tab->nav.navigate("hub/$tab")},onOpenAi={nav.navigate("ai")},onOpenAiSettings={nav.navigate("ai-settings")})}
                    composable("hub/{tab}"){ back-> StudyHubScreen(vm,snapshot,back.arguments?.getString("tab")?.toIntOrNull() ?: 0,openTask={nav.navigate(RouteIds.task(it))},onAskAi={type,id,page->nav.navigate("ai/$type/${RouteIds.encode(id)}?page=$page")}){nav.popBackStack()} }
                    composable("task/{id}",enterTransition={fadeIn(tween(240))+slideInHorizontally(tween(300)){it/5}},popExitTransition={fadeOut(tween(180))+slideOutHorizontally(tween(260)){it/5}}){ back-> TaskScreen(vm,snapshot,RouteIds.decode(back.arguments?.getString("id")),onOpenTask={nav.navigate(RouteIds.task(it))},onAskAi={id->nav.navigate("ai/task/${RouteIds.encode(id)}")}){nav.popBackStack()} }
                    composable("quiz/{id}"){ back-> TaskScreen(vm,snapshot,RouteIds.decode(back.arguments?.getString("id")),initialQuiz=true,onOpenTask={nav.navigate(RouteIds.task(it))},onAskAi={id->nav.navigate("ai/task/${RouteIds.encode(id)}")}){nav.popBackStack()} }
                    composable("ai"){ AiChatScreen(vm,onBack={nav.popBackStack()},onOpenSettings={nav.navigate("ai-settings")}) }
                    composable("ai-settings"){ AiSettingsScreen(vm,snapshot,onBack={nav.popBackStack()},onOpenChat={nav.navigate("ai"){launchSingleTop=true}}) }
                    composable("ai/{type}/{id}?page={page}"){ back->
                        AiChatScreen(
                            vm,
                            contextType=back.arguments?.getString("type"),
                            contextId=RouteIds.decode(back.arguments?.getString("id")),
                            contextPage=back.arguments?.getString("page")?.toIntOrNull() ?: 0,
                            onBack={nav.popBackStack()},
                            onOpenSettings={nav.navigate("ai-settings")}
                        )
                    }
                }
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                val timing by vm.timerTask.collectAsStateWithLifecycle()
                if(snapshot?.profile?.onboarded==true && timing!=null && !route.startsWith("task") && !route.startsWith("quiz")) {
                    Surface(Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp),shape=RoundedCornerShape(20.dp),tonalElevation=3.dp) {
                        Row(Modifier.padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text("计时进行中",style=MaterialTheme.typography.labelLarge)
                            TextButton({vm.pauseTimer()}){Text("暂停")}
                        }
                    }
                }
            }
        }
    }
}
