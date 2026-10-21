package cn.yanxu.study.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import java.time.LocalDate

@Composable fun Onboarding(vm: StudyViewModel,s: StudySnapshot) {
    var step by rememberSaveable{mutableIntStateOf(0)}
    var school by rememberSaveable{mutableStateOf(s.goal.school)}
    var major by rememberSaveable{mutableStateOf(s.goal.major)}
    var exam by rememberSaveable{mutableStateOf(s.goal.examDate)}
    var start by rememberSaveable{mutableStateOf(maxOf(LocalDate.now(),LocalDate.parse(s.profile.startDate)).toString())}
    var minutes by rememberSaveable{mutableStateOf("120")}
    var base by rememberSaveable{mutableIntStateOf(0)}
    var courseDialog by remember{mutableStateOf(false)}
    val diagnostics=remember{vm.repo.curriculum.getAsJsonArray("diagnostics").map{it.asJsonObject}}
    val scores=remember{mutableStateMapOf<String,Int>()}
    val busy by vm.busy.collectAsState()
    val focus=LocalFocusManager.current
    val keyboard=LocalSoftwareKeyboardController.current
    val scroll=rememberScrollState()
    LaunchedEffect(step){scroll.scrollTo(0)}
    BackHandler(enabled=step>0){step--}
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(scroll).padding(24.dp),verticalArrangement=Arrangement.spacedBy(20.dp)) {
        Spacer(Modifier.height(12.dp))
        Text("研序 / YANXU",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
        AnimatedContent(step,label="onboardingTitle") { page->Text(listOf("让准备，有序发生。","从你真正掌握的地方开始。","先找到舒服的学习节奏。","给大学课程留出时间。","做一次轻量摸底。 ")[page],style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.SemiBold) }
        Text("${step+1} / 5  ·  全部数据保存在你的设备",style=MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(progress={(step+1)/5f},Modifier.fillMaxWidth())
        PageContent(step) { page->Column(verticalArrangement=Arrangement.spacedBy(20.dp)) { when(page) {
            0 -> {
                Field("目标院校",school,{school=it}); Field("专业 / 方向",major,{major=it})
                Field("预计初试日期 YYYY-MM-DD",exam,{exam=it}); Text("这里填的是预计考试日期，不是一轮截止日期。一轮可见安排仍到 2027-03-31。教材适用年份不能用来推出考试日期。",style=MaterialTheme.typography.bodySmall)
                Field("开始学习日期 YYYY-MM-DD",start,{start=it})
                SurfaceCard { Text("11408 · 长期目标 410 分"); Text("数学一 135 · 408 130 · 英语一 75 · 政治 70。可在「我的」中修改；目标不代表录取保证。",style=MaterialTheme.typography.bodySmall) }
            }
            1 -> { Choice("选择当前基础",listOf("从基础重建开始","课程学过，但需要系统巩固","能做基础题，想逐项摸底"),base,{base=it}); Text("这个选择只用于引导，实际掌握度由你的摸底与后续独立练习建立。"); Text("摸底可跳过，之后在知识树逐项确认。") }
            2 -> { Field("每天学习总时长参考（25–360 分钟）",minutes,{minutes=it}); Text("这个数字只是你的整体目标参考。每天实际排多少由当天真实可排容量决定：个人挡期与正常作息先扣掉，剩余容量的约 90% 排进去。默认按「每天没有课」计算，不再为课程压低分母；从第一天就是高强度，不再从 25 分钟起步往上加，也没有 180 分钟封顶。"); Text("英语优先晚上；数学优先白天、408（计组计网、数据结构、操作系统）优先下午，无合适时段才换时段。")
                val chosen=minutes.toIntOrNull()
                if(chosen!=null)Text("参考值 $chosen 分钟/天；当天实际安排以真实容量为准。",style=MaterialTheme.typography.bodySmall) }
            3 -> {
                Text(if(s.courses.any{it.id.startsWith("personal:")})"已载入的课表会直接用于安排，不会被另一份预设课表覆盖。保存前仍可以改。" else "还没有载入课表。可以先补充固定课；默认按「每天没有课」全力考研，课表照常保存，也可以在设置里切回避让。")
                if(s.courses.isNotEmpty())Text("已载入 ${s.courses.distinctBy{listOf(it.name,it.dayOfWeek,it.startMinute,it.endMinute)}.size} 组课程，按实际周次显示；${if(cn.yanxu.study.engine.ExamFocusMode.ignoresCourses(s))"当前不占用学习时间" else "排程按实际周次避让"}。")
                s.courses.distinctBy{listOf(it.name,it.dayOfWeek,it.startMinute,it.endMinute)}.take(5).forEach{Text("${it.name} · 周${it.dayOfWeek} ${clock(it.startMinute)}–${clock(it.endMinute)}")}
                OutlinedButton({courseDialog=true}){Text("添加课程 / 不可学习时间")}
                Text("可以稍后在「计划 → 课表」里继续设置。",style=MaterialTheme.typography.bodySmall)
            }
            4 -> diagnostics.forEach { d->
                val id=d["nodeId"].asString
                SurfaceCard {
                    Text(d["question"].asString,fontWeight=FontWeight.Medium)
                    var show by rememberSaveable{mutableStateOf(false)}
                    TextButton({show=!show}){Text(if(show)"收起参考答案" else "独立尝试后查看参考答案")}
                    if(show)Text(d["answer"].asString)
                    Choice("如实自评",listOf("独立完成","需要提示","看答案后才会","完全不会"),scores[id] ?: -1,{scores[id]=it})
                }
            }
        } } }
        if(step==4)TextButton({
            focus.clearFocus();keyboard?.hide()
            val valid=runCatching { LocalDate.parse(start); LocalDate.parse(exam); require(minutes.toInt() in 25..360 && school.isNotBlank()) }.isSuccess
            if(!valid){vm.message.value="请检查日期、学校和学习时间";return@TextButton}
            vm.act("已跳过摸底，第一周计划已生成"){
                vm.repo.saveProfile(s.profile.copy(startDate=start,dailyMinutes=minutes.toInt(),onboarded=true),s.goal.copy(school=school,major=major,examDate=exam),emptyMap())
                val prior=cn.yanxu.study.engine.StudyProgram.from(s)
                vm.repo.saveProgram((prior?:cn.yanxu.study.engine.StudyProgram(startDate=start)).copy(enabled=true,startDate=start,initialMinutes=minutes.toInt(),ceilingMinutes=minutes.toInt()),replan=false)
                vm.repo.planFoundation(maxOf(LocalDate.now(),LocalDate.parse(start)))
            }
        }){Text("稍后摸底")}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if(step>0)OutlinedButton({step--},Modifier.weight(1f)){Text("上一步")}
            Button({
                focus.clearFocus();keyboard?.hide()
                if(step<4) {
                    val valid=runCatching { LocalDate.parse(start); LocalDate.parse(exam); require(minutes.toInt() in 25..360 && school.isNotBlank()) }.isSuccess
                    if(valid)step++ else vm.message.value="请检查日期、学校和学习时间"
                } else vm.act("第一周计划已生成") {
                    vm.repo.saveProfile(s.profile.copy(startDate=start,dailyMinutes=minutes.toInt(),onboarded=true),s.goal.copy(school=school,major=major,examDate=exam),scores.toMap())
                    val prior=cn.yanxu.study.engine.StudyProgram.from(s)
                vm.repo.saveProgram((prior?:cn.yanxu.study.engine.StudyProgram(startDate=start)).copy(enabled=true,startDate=start,initialMinutes=minutes.toInt(),ceilingMinutes=minutes.toInt()),replan=false)
                    vm.repo.planFoundation(maxOf(LocalDate.now(),LocalDate.parse(start)))
                }
            },Modifier.weight(1f),enabled=!busy){Text(if(step==4)"建立我的学习计划" else "继续")}
        }
        Spacer(Modifier.height(20.dp))
    }
    if(courseDialog)CourseEditor(vm,null,{courseDialog=false})
}
