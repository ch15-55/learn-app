package cn.yanxu.study.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.TaskGuide
import cn.yanxu.study.engine.StudyMaterials

val Blue=Color(0xFF557294)
val Teal=Color(0xFF386957)
val Warm=Color(0xFFF6F7F1)
fun yanxuColorScheme(dark:Boolean)=if(dark)darkColorScheme(
    primary=Color(0xFFA8D9D0),onPrimary=Color(0xFF073C36),primaryContainer=Color(0xFF234D46),onPrimaryContainer=Color(0xFFC8EEE6),
    secondary=Color(0xFFB8C9E4),secondaryContainer=Color(0xFF2D4059),onSecondaryContainer=Color(0xFFDCE7F7),
    background=Color(0xFF111A19),surface=Color(0xFF111A19),surfaceContainerLow=Color(0xFF1A2523),
    surfaceContainer=Color(0xFF202E2B),surfaceContainerHigh=Color(0xFF2B3935),surfaceContainerHighest=Color(0xFF32423C),onBackground=Color(0xFFE4EBE6),
    onSurface=Color(0xFFE4EBE6),onSurfaceVariant=Color(0xFFA8BBB2),outlineVariant=Color(0xFF344B43))
else lightColorScheme(
    primary=Teal,onPrimary=Color.White,primaryContainer=Color(0xFFDCEDE5),onPrimaryContainer=Color(0xFF214B40),
    secondary=Blue,secondaryContainer=Color(0xFFE4EBF5),onSecondaryContainer=Color(0xFF304763),
    background=Warm,surface=Warm,surfaceContainerLow=Color(0xFFFFFEFA),surfaceContainer=Color(0xFFF0F2EB),
    surfaceContainerHigh=Color(0xFFE8EDE4),surfaceContainerHighest=Color(0xFFE7ECE2),onBackground=Color(0xFF243B33),onSurface=Color(0xFF243B33),onSurfaceVariant=Color(0xFF63766B),
    outline=Color(0xFF7C8D82),outlineVariant=Color(0xFFDFE5DA))
val subjectNames=mapOf("math" to "数学一","cs" to "408","cpp" to "C++","english" to "英语一","politics" to "政治",cn.yanxu.study.engine.WeekendCourses.SUBJECT_ID to cn.yanxu.study.engine.WeekendCourses.PARENT)
fun clock(minute: Int)="%02d:%02d".format(minute/60,minute%60)
fun parseClock(value: String, allowEndOfDay: Boolean=false): Int {
    val a=value.trim().split(':'); require(a.size==2){"时间请写成 HH:mm"}
    val h=a[0].toInt(); val m=a[1].toInt()
    if(h==24 && m==0){ require(allowEndOfDay){"开始时间不能写成 24:00。结束时间可以是 24:00。"}; return 1440 }
    require(h in 0..23 && m in 0..59){"时间请写成 HH:mm，不能是 24:01 或其他超出 00:00–23:59 的时刻。"}
    return h*60+m
}

@Composable fun Field(label: String,value: String,onValue: (String)->Unit,modifier: Modifier=Modifier,single: Boolean=true,numeric: Boolean=false,decimal: Boolean=false,error: String?=null) {
    val focus=androidx.compose.ui.platform.LocalFocusManager.current
    OutlinedTextField(value,onValue,modifier.fillMaxWidth(),label={Text(label)},singleLine=single,shape=RoundedCornerShape(14.dp),
        isError=error!=null,
        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(
            keyboardType=when{decimal->androidx.compose.ui.text.input.KeyboardType.Decimal;numeric->androidx.compose.ui.text.input.KeyboardType.Number;else->androidx.compose.ui.text.input.KeyboardType.Text},
            imeAction=if(single)androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default),
        keyboardActions=androidx.compose.foundation.text.KeyboardActions(onDone={focus.clearFocus()}),
        supportingText=error?.let{{Text(it)}}
    )
}
@Composable fun Section(title: String,caption: String?=null,content: @Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
        if(caption!=null)Text(caption,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}
@Composable fun SurfaceCard(modifier: Modifier=Modifier,contentPadding: Dp=20.dp,content: @Composable ColumnScope.()->Unit) {
    Card(modifier.fillMaxWidth(),shape=RoundedCornerShape(24.dp),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.55f)),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(contentPadding),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
    }
}
@Composable fun Choice(label: String,choices: List<String>,selected: Int,onSelect: (Int)->Unit) {
    Text(label,style=MaterialTheme.typography.labelLarge)
    Column(Modifier.selectableGroup(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        choices.forEachIndexed { i,s ->
            Surface(shape=RoundedCornerShape(14.dp),color=if(i==selected)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().selectable(selected=i==selected,role=Role.RadioButton,onClick={onSelect(i)}).padding(horizontal=12.dp,vertical=10.dp).heightIn(min=32.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    RadioButton(i==selected,null); Text(s,style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
@Composable fun TaskCard(t: LearningTask,s: StudySnapshot,modifier: Modifier=Modifier,onQuiz:(()->Unit)?=null,onClick: ()->Unit) {
    val node=s.nodes.find{it.id==t.nodeId}
    val assignment=s.assignments.find{it.taskId==t.id}
    val evidence=s.images.count{it.taskId==t.id}
    val done=t.status in listOf("已完成","等待复习")
    val progress by animateFloatAsState(if(done)1f else Integer.bitCount(t.steps)/5f,label="taskProgress")
    Card(onClick,modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.65f)),colors=CardDefaults.cardColors(containerColor=if(done)MaterialTheme.colorScheme.primaryContainer.copy(alpha=.45f) else MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                Surface(modifier=Modifier.weight(1f,fill=false),color=MaterialTheme.colorScheme.secondaryContainer,shape=RoundedCornerShape(8.dp)) {
                    Text("${subjectNames[node?.subjectId] ?: "学习"} · ${t.kind}",Modifier.padding(horizontal=9.dp,vertical=5.dp),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSecondaryContainer,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
                Text("${t.minutes} 分钟",Modifier.padding(start=8.dp),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary,maxLines=1,softWrap=false)
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(t.title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                Icon(Icons.AutoMirrored.Outlined.ArrowForward,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.primary)
            }
            val phase=when{done->"已完成";t.status=="未开始" && t.steps==0->"未开始";t.steps!=0->"专注中";else->"待收尾"}
            Text(listOf(phase,assignment?.let{clock(it.startMinute)+"–"+clock(it.endMinute)} ?: "待安排",t.status).distinct().joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(s.isCarried(t))Text(if(assignment==null)"顺延待安排 · 不额外加量" else "上次未完成 · 优先续学",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
            if(t.customSource.startsWith("书籍：")) {
                val material=StudyMaterials.fields(t.customSource)
                Text(material["章节"].orEmpty(),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                Text(material["今天只读"].orEmpty(),style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(material["今天只做"].orEmpty(),style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis)
            } else node?.let { Text(TaskGuide.forTask(t,it).output,style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis) }
            if(progress>0)LinearProgressIndicator(progress={progress},Modifier.fillMaxWidth().height(4.dp),color=MaterialTheme.colorScheme.primary,trackColor=MaterialTheme.colorScheme.surfaceContainerHigh,drawStopIndicator={})
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(if(done)"本次学习已完成" else "${Integer.bitCount(t.steps)} / 5 步",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                val entry=if(node?.id?.startsWith("custom-")==true)null else s.quizEntry(t)
                if(entry!=null)Text(if(entry=="answer")"定制小测 · 5题" else QuizLabels.short(entry),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(evidence>0)Text("$evidence 份学习证据",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(onQuiz!=null && s.quizEntry(t)=="answer")OutlinedButton(onQuiz,Modifier.fillMaxWidth()){Text("做5道题")}
            else if(onQuiz!=null && s.quizEntry(t)=="review")OutlinedButton(onQuiz,Modifier.fillMaxWidth()){Text("查看测验结果")}
        }
    }
}
@Composable fun PageHeader(title: String,caption: String,eyebrow: String) {
    Column(Modifier.fillMaxWidth().padding(24.dp,24.dp,24.dp,16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(eyebrow,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
        Text(title,style=MaterialTheme.typography.headlineSmall)
        Text(caption,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * 可折叠区。
 *
 * initiallyExpanded=true 用于"打开就要看到内容"的场景：
 * 从卡住对话框直接打开书签面板时，默认折叠的话用户只看到一行标题，
 * 根本看不到"接着读的位置"字段。
 */
@Composable
fun DetailDisclosure(
    title: String,
    modifier: Modifier=Modifier,
    initiallyExpanded: Boolean=false,
    content: @Composable ColumnScope.()->Unit
) {
    var expanded by rememberSaveable{ mutableStateOf(initiallyExpanded) }
    val angle by animateFloatAsState(if(expanded)180f else 0f,label="disclosure")
    Column(modifier.fillMaxWidth()) {
        TextButton({expanded=!expanded},Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=0.dp,vertical=8.dp)) {
            Text(title,Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
            Icon(Icons.Outlined.ExpandMore,if(expanded)"收起$title" else "展开$title",Modifier.rotate(angle))
        }
        AnimatedVisibility(expanded,enter=expandVertically(tween(240))+fadeIn(tween(180)),exit=shrinkVertically(tween(200))+fadeOut(tween(120))) {
            Column(Modifier.padding(bottom=8.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
        }
    }
}

@Composable fun PageContent(index: Int,modifier: Modifier=Modifier,content: @Composable (Int)->Unit) {
    val holder=rememberSaveableStateHolder()
    AnimatedContent(index,modifier,transitionSpec={
        val direction=if(targetState>initialState)1 else -1
        (fadeIn(tween(220))+slideInHorizontally(tween(260)){it*direction/16}) togetherWith fadeOut(tween(120)) using SizeTransform(clip=false)
    },contentAlignment=Alignment.TopStart,label="pageContent") { page->
        holder.SaveableStateProvider(page){content(page)}
    }
}
@Composable fun Confirm(title: String,text: String,onDismiss: ()->Unit,onConfirm: ()->Unit) {
    AlertDialog(onDismiss,title={Text(title)},text={Text(text)},confirmButton={TextButton(onConfirm){Text("确认")}},dismissButton={TextButton(onDismiss){Text("取消")}})
}
@Composable fun Metric(label: String,value: String,modifier: Modifier=Modifier) {
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)) { Text(value,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.SemiBold); Text(label,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
}
