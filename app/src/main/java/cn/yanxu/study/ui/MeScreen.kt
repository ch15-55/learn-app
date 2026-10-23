package cn.yanxu.study.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import cn.yanxu.study.data.*
import cn.yanxu.study.guard.endExternalPicker
import cn.yanxu.study.guard.launchExternalPicker
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.engine.ExamFocusMode
import cn.yanxu.study.engine.WeekendEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable fun MeScreen(vm: StudyViewModel,s: StudySnapshot,onOpenHub:(Int)->Unit={},onOpenAi:()->Unit={},onOpenAiSettings:()->Unit={}) {
    val context=LocalContext.current
    var edit by remember{mutableStateOf(false)}
    var operationsOpen by remember{mutableStateOf(false)}
    var programEdit by remember{mutableStateOf(false)}
    val program=remember(s.versions){StudyProgram.from(s)}
    val restore by vm.restorePreview.collectAsStateWithLifecycle()
    var plan by remember{mutableStateOf<ImportedPlan?>(null)}
    var planOver by remember{mutableStateOf<Pair<android.net.Uri,String>?>(null)}
    var undo by remember{mutableStateOf(false)}
    var undoBudget by remember{mutableStateOf<String?>(null)}
    var notificationAsked by rememberSaveable{mutableStateOf(false)}
    val theme by vm.theme.collectAsState()
    val reminders by vm.reminders.collectAsState()
    val scheduleReminders by vm.scheduleReminders.collectAsState()
    val widgetPrivacy by vm.widgetPrivacy.collectAsState()
    val privacyMask by vm.privacyMask.collectAsState()
    val roastRollover by vm.roastRollover.collectAsState()
    val hour by vm.reminderHour.collectAsState()
    val roastNotify by vm.roastNotifications.collectAsState()
    val rolloverMinute by vm.rolloverMinute.collectAsState()
    var boundary by remember(rolloverMinute){mutableStateOf(clock(rolloverMinute))}
    var hourText by remember(hour){mutableStateOf(hour.toString())}
    var correctionOld by rememberSaveable{mutableStateOf("")}
    var correctionNew by rememberSaveable{mutableStateOf("")}
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")){uri->
        context.endExternalPicker();if(uri!=null)vm.act("完整备份已导出"){vm.backups.export(uri)}
    }
    val heldWriteState=rememberSaveable{mutableStateOf<String?>(null)}
    val writeHeld=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")){uri->
        context.endExternalPicker()
        if(uri==null){
            vm.message.value="已取消写入：未选择外部文件。原备份仍在应用内，点击它旁边的“写入新的空文件”即可重试。"
        } else {
            val source=resolveHeldFile(context,heldWriteState.value)
            if(source==null){
                heldWriteState.value=null
                vm.message.value="保存的备份已失效（文件不存在或已被移动），请重新导出备份，再写入新的空文件。"
            } else {
                vm.actResult({vm.backups.republishHeld(uri,source)}){err->
                    if(err==null){
                        heldWriteState.value=null
                        vm.message.value="备份已写入所选的新文件"
                    } else vm.message.value=err
                }
            }
        }
    }
    val load=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        context.endExternalPicker();if(uri!=null){
        if(vm.timerTask.value!=null)vm.message.value="请先暂停学习计时再恢复"
        else vm.previewBackup(uri)
    }}
    val progress=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        context.endExternalPicker();if(uri!=null)vm.act("学习进度已导出，不包含原始照片"){vm.backups.exportProgress(uri)}
    }
    val importPlan=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        context.endExternalPicker();if(uri!=null)vm.actResult({
        val preview=vm.backups.previewPlan(uri);withContext(Dispatchers.Main){plan=preview}
    }){err->
        if(err==null)Unit
        else if(err.contains("全天已有"))planOver=uri to err
        else vm.message.value=err
    }}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        notificationAsked=true
        if(granted)vm.setReminders(true,hour) else vm.message.value="未授予通知权限。若系统不再询问，请打开系统通知设置"
    }
    val roastPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->vm.message.value=if(granted)"欠任务通知已就绪" else "狠话会保留在首页，任务仍会自动顺延"}
    LazyColumn(contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(24.dp)) {
        item { Text("个人空间 / ME",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary);Spacer(Modifier.height(12.dp));Text("我的学习档案",style=MaterialTheme.typography.headlineMedium);Text("本地保存 · 无需登录 · 离线可用",Modifier.padding(top=8.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { SurfaceCard {
            Text(s.goal.school,style=MaterialTheme.typography.titleLarge);Text(s.goal.major)
            Text("${s.goal.subjects} · 目标 ${s.goal.math+s.goal.cs+s.goal.english+s.goal.politics} 分")
            Text("${s.goal.examDate}${if(s.goal.provisional)"（预计日期，待官方公布）" else ""}")
            val todayTarget=program?.takeIf{it.enabled}?.minutes(s,LocalDate.now()) ?: -1
            Text(if(todayTarget>0)"双主线 · 今日目标 $todayTarget 分钟（当天可排容量的 90%）" else if(todayTarget==0)"双主线 · 今日没有可排容量，不安排学习" else "每天 ${s.profile.dailyMinutes} 分钟 · ${s.profile.startDate} 开始")
            // 第零节：默认按「每天没有课」全力考研；这里保留一个简洁的恢复入口，切完不会被下次启动改回来。
            val ignoreCourses=ExamFocusMode.ignoresCourses(s)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Text(if(ignoreCourses)"按没有课安排（全力考研）" else "避开上课时间",Modifier.weight(1f))
                Switch(ignoreCourses,{vm.setExamFocusMode(it)})
            }
            Text(ExamFocusMode.description(ignoreCourses),style=MaterialTheme.typography.bodySmall)
            TextButton({edit=true}){Text("编辑目标与规划规则")}
        } }
        item { SurfaceCard {
            Text("AI 与 DeepSeek",style=MaterialTheme.typography.titleMedium)
            Text(if(vm.hasAiKey())"密钥已保存在本机加密存储" else "尚未配置密钥；可以先进入设置，不需要先创建错题",style=MaterialTheme.typography.bodySmall)
            val connection=s.aiConnection()
            val generation=s.aiGeneration()
            Text("认证：${if(connection?.ok==true) "测试通过" else "未验证"} · 生成：${if(generation?.ok==true) "已真实验证" else "未验证"}",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Button(onOpenAiSettings){Text("配置密钥")}
                OutlinedButton(onOpenAi){Text("打开 AI 助手")}
            }
            Text("对话、错题分析、OCR、分题、目录和课表共用这一套密钥；实际模型 ${cn.yanxu.study.engine.AiWire.DEFAULT_MODEL}。",style=MaterialTheme.typography.labelSmall)
        } }
        item { SurfaceCard {
            Text("按你手头的书，双主线推进",style=MaterialTheme.typography.titleMedium)
            Text("张宇高数·线代·概率三册 · 王道 408 四科（计组、计网、数据结构、操作系统）· 黄皮书词汇与阅读")
            Text(if(program?.enabled==true)"每天英语实际学习至少 30 分钟；另一条主线在数学日（高数、线代、概率）与 408 日（数据结构、操作系统、计组、计网）之间逐日交替，当天该分支都排上。每天时长按当天真实可排容量自动算：课程、挡期与正常作息先扣掉，剩余容量的约 90% 排进去，没有起步和封顶。上课与休息优先。" else "双主线排程已暂停，使用常规安排。",style=MaterialTheme.typography.bodySmall)
            TextButton({programEdit=true}){Text("调整容量口径与排程起始日")}
        } }
        item { SurfaceCard {
            Text("学习工具与个人档案",style=MaterialTheme.typography.titleMedium)
            Text("搜索、概念卡、书架、里程碑、今日用书、计算与换算。入口集中在这里和首页快捷区，不把长内容堆进首屏。",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                TextButton({onOpenHub(0)}){Text("搜索")}
                TextButton({onOpenHub(1)}){Text("概念卡")}
                TextButton({onOpenHub(2)}){Text("书架")}
                TextButton({onOpenHub(3)}){Text("里程碑")}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                TextButton({onOpenHub(4)}){Text("今日用书")}
                TextButton({onOpenHub(5)}){Text("学习工具")}
                TextButton({operationsOpen=true}){Text("最近操作")}
            }
        } }
        item { Section("手机管控","一小时专注；退出需三次确认，每次等待3秒。放行QQ、微信及必要系统界面。") {
            Button({context.startActivity(android.content.Intent(context,cn.yanxu.study.guard.FocusGuardActivity::class.java))}) { Text("打开手机管控") }
        } }
        item {
            val env = remember(s.versions) { WeekendEnvironment.read(s) }
            var boardReady by remember(env) { mutableStateOf(env.boardReady) }
            var credentialsReady by remember(env) { mutableStateOf(env.credentialsReady) }
            var boardNote by remember(env) { mutableStateOf(env.boardNote) }
            var credentialsNote by remember(env) { mutableStateOf(env.credentialsNote) }
            var toolchain by remember(env) { mutableStateOf(env.toolchain) }
            var model by remember(env) { mutableStateOf(env.model) }
            Section("周末拓展课环境", "板卡、配套工程与模型凭据只有你确认后才算就绪；未确认时这些单元先做理论准备与明确标注的模拟练习，真实实操不会被记成已完成。") {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("板卡与配套工程已确认可用",Modifier.weight(1f))
                    Switch(boardReady,{boardReady=it})
                }
                Field("板卡/工程备注（型号、板卡、接线等）",boardNote,{boardNote=it})
                Field("工具链版本（未核实可留空）",toolchain,{toolchain=it})
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("模型凭据已配置并确认可用",Modifier.weight(1f))
                    Switch(credentialsReady,{credentialsReady=it})
                }
                Field("凭据备注（服务与模型）",credentialsNote,{credentialsNote=it})
                Field("使用的模型（未核实可留空）",model,{model=it})
                TextButton({vm.setWeekendEnvironment(WeekendEnvironment.State(
                    boardReady=boardReady,boardNote=boardNote,
                    credentialsReady=credentialsReady,credentialsNote=credentialsNote,
                    toolchain=toolchain,model=model))}){Text("保存环境状态")}
                Text("当前状态：板卡${if(env.boardReady)"已确认就绪" else "未确认"} · 凭据${if(env.credentialsReady)"已确认可用" else "未配置"}",style=MaterialTheme.typography.bodySmall)
            }
        }
        item { Section("显示与提醒") {
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) { listOf("system" to "跟随系统","light" to "浅色","dark" to "深色").forEach{(key,label)->FilterChip(theme==key,{vm.setTheme(key)},label={Text(label)})} }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("每日学习 / 到期复习提醒",Modifier.weight(1f).padding(top=12.dp))
                Switch(reminders,{enabled->if(enabled && Build.VERSION.SDK_INT>=33)permission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.setReminders(enabled,hour)})
            }
            Field("提醒时间（小时，0–23）",hourText,{hourText=it},numeric=true)
            TextButton({val h=hourText.toIntOrNull();if(h!=null && h in 0..23)vm.setReminders(reminders,h) else vm.message.value="请输入0至23的小时"}){Text(if(hourText.toIntOrNull()==hour)"提醒时间已生效：${hour}时" else "保存提醒时间")}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("按真实课表避开上课与静默时段（大致时间）",Modifier.weight(1f).padding(top=12.dp))
                Switch(scheduleReminders,{vm.setScheduleReminders(it)})
            }
            Text("只在当前计划里的任务/复习到期时提醒；避开课程前后15分钟和22:30–07:00。系统后台限制可能让实际送达更晚，不承诺准时。",style=MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("桌面今日卡片：遮挡任务标题与材料",Modifier.weight(1f).padding(top=12.dp))
                Switch(widgetPrivacy,{vm.setWidgetPrivacy(it)})
            }
            Text("桌面卡片只显示当前计划里的任务；点击进入同一任务和唯一计时。遮挡后只显示“学习安排”。",style=MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("隐私遮挡：隐藏成绩、状态与个性话术",Modifier.weight(1f).padding(top=12.dp))
                Switch(privacyMask,{vm.setPrivacyMask(it)})
            }
            Text("开启后首页完成线、学习报告数字、任务状态和鼓励/狠话会隐藏；任务、材料、错题和计时入口仍可用。这是应用内文字遮挡，不是只阻止截屏。",style=MaterialTheme.typography.bodySmall)
            Text(if(hourText.toIntOrNull()==hour)"当前生效的是 ${hour} 时。改数字后要点保存才会换时间。" else "输入的 ${hourText} 时还未保存，现在仍是 ${hour} 时。",style=MaterialTheme.typography.bodySmall)
            val notificationsOn=if(Build.VERSION.SDK_INT>=33)ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED else androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
            val activity=context as? Activity
            val permanent=notificationAsked && !notificationsOn && activity!=null && Build.VERSION.SDK_INT>=33 && !ActivityCompat.shouldShowRequestPermissionRationale(activity,Manifest.permission.POST_NOTIFICATIONS)
            if(!notificationsOn){
                Text(if(permanent)"通知权限已被永久拒绝，系统不会再弹出请求。" else "通知未开启时，提醒只留在页面里。",style=MaterialTheme.typography.bodySmall)
                TextButton({context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName))}){Text("打开系统通知设置")}
            }
        } }
        item { Section("狠话督学与文案") {
            Text("${vm.repo.motivation.size(Voice.ENCOURAGEMENT)}句鼓励 · ${vm.repo.motivation.size(Voice.ROAST)}句狠话，点文案换下一句；看过的句子本机记住，全部看完后停止切换。")
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("未完成任务：自动顺延",Modifier.weight(1f).padding(top=12.dp))
                Switch(roastRollover,{vm.setRoastRollover(it)})
            }
            Row{Text("未完成任务：发送狠话通知",Modifier.weight(1f));Switch(roastNotify,{vm.setRolloverPreferences(it,rolloverMinute)})}
            Field("日结时间 HH:mm（00:00–07:00）",boundary,{boundary=it})
            TextButton({vm.act{vm.setRolloverPreferences(roastNotify,parseClock(boundary))}}){Text("保存日结时间")}
            Text("默认07:00静默结算，已设置的时间会保留。系统后台可能延后，打开App会补处理。通知与自动顺延分别控制，旧任务按当日额度分批续学。",style=MaterialTheme.typography.bodySmall)
            TextButton({if(Build.VERSION.SDK_INT>=33)roastPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName))}){Text("开启欠任务通知权限")}
        } }
        item { Section("识别纠错词典","从你明确的校正形成书名/术语候选；只替换确定的词，不自动改数字或公式符号，原始识别保留。") {
            val entries=s.corrections()
            if(entries.isEmpty())Text("还没有词条。导入课表或校正题干后，可以把确认过的写法加进来。",style=MaterialTheme.typography.bodySmall)
            entries.take(20).forEach{e->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                    Text("${e.wrong} → ${e.right} · 用过 ${e.count} 次",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                    TextButton({vm.act("已删除这条纠错词；原始识别没有清空"){vm.repo.deleteCorrection(e.id)}}){Text("删除")}
                }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Field("原识别",correctionOld,{correctionOld=it},Modifier.weight(1f))
                Field("正确写法",correctionNew,{correctionNew=it},Modifier.weight(1f))
            }
            TextButton({
                vm.act("已加入纠错词典"){vm.repo.saveCorrection(correctionOld,correctionNew)}
                correctionOld="";correctionNew=""
            },enabled=correctionOld.trim().length>=2 && correctionNew.isNotBlank()){Text("加入词典")}
            Text("词典只在本机使用，随学习 ZIP 备份；不会上传到模型。",style=MaterialTheme.typography.labelSmall)
        } }
        item { Section("数据备份与恢复","ZIP包含完整学习档案、题图、PDF 原件、对话文字与会话附件；密钥不进入 ZIP。恢复前校验版本、文件路径和SHA-256，并保留恢复前安全副本。") {
            Button({context.launchExternalPicker{export.launch("YanXu-backup-${LocalDate.now()}.zip")}}){Text("导出完整 ZIP 备份")}
            OutlinedButton({context.launchExternalPicker{load.launch(arrayOf("application/zip","application/octet-stream"))}}){Text("选择备份并预览恢复")}
            BackupHealthSection(vm,s)
            val safety=java.io.File(vm.repo.context.filesDir.path).listFiles()?.filter{it.name.startsWith("before-restore-") && it.extension=="zip"}?.sortedByDescending{it.lastModified()}?.take(3) ?: emptyList()
            val restoreNote by vm.restoreFailureNote.collectAsStateWithLifecycle()
            if(!restoreNote.isNullOrBlank()){
                Text(restoreNote!!,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodyMedium)
                Text("可以直接点下面一份安全副本重新预览。这条说明留在列表里，不挡按钮。",style=MaterialTheme.typography.bodySmall)
            }
            safety.forEach{file->
                val stamp=java.time.Instant.ofEpochMilli(file.lastModified()).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString().take(19)
                val id=file.name.removePrefix("before-restore-").removeSuffix(".zip")
                TextButton({vm.previewBackup(android.net.Uri.fromFile(file))}){Text("恢复前安全副本：$stamp · $id")}
            }
            val held=java.io.File(vm.repo.context.filesDir,"exports").listFiles()?.filter{isHeldExport(it)}?.sortedByDescending{it.lastModified()}.orEmpty()
            if(held.isNotEmpty()){
                Text("下面是还没写到设备外的备份。外部位置读不到或已有文件时，原文件不会被盖掉。",style=MaterialTheme.typography.bodySmall)
                held.forEach{file->
                    Text(file.name,style=MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        TextButton({
                            runCatching{
                                val uri=FileProvider.getUriForFile(context,"${context.packageName}.files",file)
                                val send=Intent(Intent.ACTION_SEND).setType(if(file.extension=="json")"application/json" else "application/zip").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                context.launchExternalPicker{context.startActivity(Intent.createChooser(send,"取出备份"))}
                            }.onFailure{vm.message.value="无法取出这份备份，请改用写入新文件"}
                        }){Text("取出")}
                        TextButton({heldWriteState.value=file.name;context.launchExternalPicker{writeHeld.launch(file.name)}}){Text("写入新的空文件")}
                    }
                }
            }
        } }
        item { StorageSection(vm) }
        item { FaultReportSection(vm,s) }
        item { MotivationAndBreakSettings(vm,s) }
        item { Section("与 Codex 协作","导出学习进度，请Codex根据JSON Schema生成新计划，确认差异后导入。这条导出/导入链路不需要 AI 密钥，也不会上传原文。") {
            OutlinedButton({context.launchExternalPicker{progress.launch("YanXu-progress-${LocalDate.now()}.json")}}){Text("导出学习进度 JSON")}
            OutlinedButton({context.launchExternalPicker{importPlan.launch(arrayOf("application/json","text/plain","application/octet-stream"))}}){Text("导入新计划并预览")}
            TextButton({undo=true},enabled=s.versions.any{it.undoJson.isNotBlank()}){Text("撤销最近导入的计划")}
            s.versions.filter{it.undoJson.isNotBlank() || it.id==PERSONAL_TIMETABLE_VERSION}.take(3).forEach{Text(it.description,style=MaterialTheme.typography.bodySmall)}
        } }
        item {
            // longVersionCode 需要 API 28；用 androidx 兼容方法，API 26/27 上不再静默取空。
            val appVersion=runCatching{context.packageManager.getPackageInfo(context.packageName,0).let{"${it.versionName}（${PackageInfoCompat.getLongVersionCode(it)}）"}}.getOrDefault("")
            SurfaceCard { DetailDisclosure("研序 $appVersion · 关于你的数据") {
            Text("学习照片、笔记和对话默认保存在设备内；密钥只在 Android Keystore 加密存储。应用不要求账号，也没有广告。只有你主动使用对应 AI 功能时，选中的文字、图片或页码内容才通过 HTTPS 发往 DeepSeek 官方服务；不是所有资料自动上传，也不是完全不上传。卸载将移除本地数据，请定期导出备份。")
            Text("图片通过系统相机、照片选择器获取。自评与正确率用于安排复习，不提供自动批改或录取预测。",style=MaterialTheme.typography.bodySmall)
            Text("教材版本是手头的2026年12月考试适用书，封面年份不是考试年份。知识结构参考年份写在各知识点上。考试日期是目标里的${s.goal.examDate}${if(s.goal.provisional)"，目前仍是预计日期" else ""}。",style=MaterialTheme.typography.bodySmall)
        } } }
    }
    if(edit)ProfileEditor(vm,s){edit=false}
    if(programEdit)StudyProgramEditor(vm,s){programEdit=false}
    restore?.let{r->Confirm("恢复备份？","备份含 ${r.bundle.data.tasks.size} 项任务、${r.bundle.data.images.size} 份附件、${r.bundle.data.attempts.size} 次练习。当前数据将被替换；恢复前自动保存本地安全副本。${if(r.safetyNote.isBlank())"" else "\n\n"+r.safetyNote}",
        {vm.dismissRestorePreview()},
        {vm.confirmRestore()})}
    planOver?.let{(uri,text)->Confirm("这一天会超过全天额度",text+"\n\n确认后才导入，不会静默加量。",{planOver=null},{
        vm.actResult({val preview=vm.backups.previewPlan(uri,true);withContext(Dispatchers.Main){plan=preview;planOver=null}}){err->if(err!=null)vm.message.value=err}
    })}
    plan?.let{p->
        val replace=p.replacedIds.size
        val detail=p.tasks.take(8).joinToString("\n"){t->"${t.date} ${p.assignments.find{it.taskId==t.id}?.let{clock(it.startMinute)} ?: ""} · ${t.title} · ${t.minutes}分钟"}
        Confirm("应用新计划？","将替换 $replace 项未开始任务，导入 ${p.tasks.size} 项。学习记录会保留，可在开始学习前撤销。\n\n$detail${if(p.tasks.size>8)"\n其余${p.tasks.size-8}项" else ""}",{plan=null},{vm.act("新计划已导入"){vm.backups.applyPlan(p);withContext(Dispatchers.Main){plan=null}}})
    }
    if(undo)Confirm("撤销计划导入？","恢复导入前的未开始任务、时段和来源。若导入任务已有学习记录，将保留记录并拒绝覆盖。当前额度装不下时会先问你，不会悄悄加量或截断。",{undo=false},{
        vm.actResult({vm.backups.undoPlan()}){err->
            undo=false
            if(err==null)vm.message.value="已撤销导入"
            else if(err.contains("当前每日额度"))undoBudget=err
            else vm.message.value=err
        }
    })
    undoBudget?.let{text->Confirm("当前额度装不下原计划",text+"\n\n可以按原时长恢复，这一天会超过当前额度；也可以先不撤销。",{undoBudget=null},{
        vm.act("已按原计划恢复，这一天超过当前额度"){vm.backups.undoPlan(true)}
        undoBudget=null
    })}
    if(operationsOpen)OperationHistoryDialog(vm,s){operationsOpen=false}
}

@Composable fun ProfileEditor(vm: StudyViewModel,s: StudySnapshot,close: ()->Unit) {
    var school by remember{mutableStateOf(s.goal.school)};var major by remember{mutableStateOf(s.goal.major)};var date by remember{mutableStateOf(s.goal.examDate)}
    var provisional by remember{mutableStateOf(s.goal.provisional)};var minutes by remember{mutableStateOf(s.profile.dailyMinutes.toString())}
    var growth by remember{mutableStateOf(s.profile.willingToIncrease)};var start by remember{mutableStateOf(s.profile.startDate)};var semester by remember{mutableStateOf(s.profile.semesterStart)}
    var politicsStart by remember{mutableStateOf(s.profile.politicsStart)};var intervals by remember{mutableStateOf(s.profile.reviewIntervals)}
    var math by remember{mutableStateOf(s.goal.math.toString())};var cs by remember{mutableStateOf(s.goal.cs.toString())};var english by remember{mutableStateOf(s.goal.english.toString())};var politics by remember{mutableStateOf(s.goal.politics.toString())}
    var subjects by remember{mutableStateOf(s.goal.subjects)};var alternatives by remember{mutableStateOf(s.goal.alternatives)}
    AlertDialog(close,title={Text("目标与学习规则")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Field("目标院校",school,{school=it});Field("专业方向",major,{major=it});Field("备选院校",alternatives,{alternatives=it},single=false)
        Field("考试科目代码",subjects,{subjects=it});Text("内置课程按11408组织，改变科目后请同步调整学习材料。",style=MaterialTheme.typography.bodySmall)
        Field("初试 YYYY-MM-DD",date,{date=it});Row{Checkbox(provisional,{provisional=it});Text("预计日期，尚待官方公布",Modifier.padding(top=12.dp))}
        Field("数学目标（0–150）",math,{math=it},numeric=true);Field("408目标（0–150）",cs,{cs=it},numeric=true);Field("英语目标（0–100）",english,{english=it},numeric=true);Field("政治目标（0–100）",politics,{politics=it},numeric=true)
        if(StudyProgram.from(s)?.enabled!=true)Field("每日目标参考分钟（20–600）",minutes,{minutes=it},numeric=true)
        Field("学习开始 YYYY-MM-DD",start,{start=it});Field("学期第1周周一 YYYY-MM-DD",semester,{semester=it})
        Field("政治开始 YYYY-MM-DD",politicsStart,{politicsStart=it});Field("复习间隔天数（递增，英文逗号分隔）",intervals,{intervals=it})
        if(StudyProgram.from(s)?.enabled!=true)Text("每天实际排多少按当天真实可排容量算：课程、挡期与正常作息先扣掉，剩下容量的约 90% 排进去。没有逐级增长阶段，也不追着补。",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton({vm.act("目标已保存，后续计划已更新"){
        require(school.isNotBlank() && major.isNotBlank())
        vm.repo.saveProfile(s.profile.copy(startDate=start,dailyMinutes=minutes.toInt(),willingToIncrease=growth,semesterStart=semester,politicsStart=politicsStart,reviewIntervals=intervals),
            s.goal.copy(school=school,major=major,examDate=date,provisional=provisional,math=math.toInt(),cs=cs.toInt(),english=english.toInt(),politics=politics.toInt(),subjects=subjects,alternatives=alternatives))
        vm.repo.planFoundation(maxOf(LocalDate.now(),LocalDate.parse(start)))
        withContext(Dispatchers.Main){close()}
    }}){Text("保存并重排")}},dismissButton={TextButton(close){Text("取消")}})
}
private fun resolveHeldFile(context:Context,name:String?):java.io.File? {
    if(name.isNullOrBlank())return null
    val dir=java.io.File(context.filesDir,"exports")
    val file=java.io.File(dir,name)
    val sameDir=runCatching{file.canonicalFile.parentFile?.canonicalPath ?: ""}.getOrDefault("")
    return if(file.isFile && isHeldExport(file) && sameDir==dir.canonicalPath) file else null
}


