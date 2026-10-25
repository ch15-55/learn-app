package cn.yanxu.study.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal data class EntryNavigation(val currentRoute:String,val open:(String)->Unit,val back:()->Unit,val reply:EntryReply?=null,val consumeReply:()->Unit={},val finish:(String,String)->Unit={_,_->})
internal val LocalEntryNavigation=staticCompositionLocalOf<EntryNavigation?>{null}

@Composable internal fun EntryResult(key:String,onResult:(String)->Unit) {
    val host=LocalEntryNavigation.current
    val result=host?.reply
    LaunchedEffect(result){if(result?.key==key){host.consumeReply();onResult(result.value)}}
}

@Composable internal fun EntryScope(route:String,content:@Composable ()->Unit) {
    val host=LocalEntryNavigation.current
    CompositionLocalProvider(LocalEntryNavigation provides host?.copy(currentRoute=route),content=content)
}

/** Old local-open calls become saved NavHost destinations, with no retained callback/object registry. */
@Composable internal fun PagePortal(route:String,closeSource:()->Unit,content:@Composable ()->Unit) {
    val host=LocalEntryNavigation.current
    if(host!=null && host.currentRoute!=route) {
        LaunchedEffect(route){closeSource();host.open(route)}
    } else content()
}

private fun entryIcon(route:String):ImageVector=when {
    route.startsWith("tools/") -> Icons.Outlined.Calculate
    route.startsWith("hub") -> Icons.Outlined.AutoStories
    route.startsWith("plan") -> Icons.Outlined.CalendarMonth
    route.startsWith("wrong") || route.startsWith("review") -> Icons.Outlined.Insights
    route.startsWith("ai") -> Icons.Outlined.ChatBubbleOutline
    route.contains("backup") || route.contains("safety") -> Icons.Outlined.Save
    else -> Icons.Outlined.Settings
}

@Composable internal fun EntryRow(route:String,summary:String="",title:String=EntryRoutes.spec(route).title,onOpen:(String)->Unit) {
    ListItem(
        headlineContent={Text(title,maxLines=2,overflow=TextOverflow.Ellipsis)},
        supportingContent=if(summary.isBlank())null else {{Text(summary,maxLines=1,overflow=TextOverflow.Ellipsis)}},
        leadingContent={Icon(entryIcon(route),null,tint=MaterialTheme.colorScheme.primary)},
        trailingContent={Icon(Icons.Outlined.ChevronRight,null)},
        colors=ListItemDefaults.colors(containerColor=MaterialTheme.colorScheme.background),
        modifier=Modifier.fillMaxWidth().heightIn(min=64.dp).testTag("entry:$route").clickable{onOpen(route)}
    )
}

@Composable internal fun EntryMenu(route:String,summaries:Map<String,String> = emptyMap(),onOpen:(String)->Unit) {
    val state=rememberLazyListState()
    var savedIndex by rememberSaveable{mutableIntStateOf(-1)}
    var savedOffset by rememberSaveable{mutableIntStateOf(0)}
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(lifecycleState) {
        if(lifecycleState==Lifecycle.State.RESUMED && savedIndex>=0) {
            state.scrollToItem(savedIndex,savedOffset)
            savedIndex=-1
        }
    }
    val open:(String)->Unit={target->savedIndex=state.firstVisibleItemIndex;savedOffset=state.firstVisibleItemScrollOffset;onOpen(target)}
    LazyColumn(Modifier.fillMaxSize().testTag("menu:$route"),state=state,contentPadding=PaddingValues(horizontal=20.dp,vertical=16.dp)) {
        EntryRoutes.menus.getValue(route).forEachIndexed { i,g ->
            if(g.title.isNotBlank())item(key="group:$i"){
                Text(g.title,Modifier.padding(top=if(i==0)0.dp else 24.dp,bottom=8.dp),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
            }
            g.routes.forEach { target ->item(key=target){EntryRow(target,summaries[target].orEmpty(),onOpen=open);HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.4f))} }
        }
    }
}

@Composable internal fun EntryHeader(title:@Composable ()->Unit,onBack:(()->Unit)?=null) {
    Surface(color=MaterialTheme.colorScheme.background) {
        Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(start=if(onBack==null)20.dp else 4.dp,end=20.dp,top=8.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically) {
            if(onBack!=null)IconButton(onBack){Icon(Icons.AutoMirrored.Outlined.ArrowBack,"返回")}
            Box(Modifier.weight(1f).testTag("page-title")){ProvideTextStyle(MaterialTheme.typography.titleLarge,content=title)}
        }
    }
}

@Composable internal fun EntryBackButton(back:()->Unit) {
    IconButton(back){Icon(Icons.AutoMirrored.Outlined.ArrowBack,"返回")}
}

@Composable internal fun EntryPage(title:String,onBack:()->Unit,content:@Composable ()->Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {EntryHeader({Text(title,maxLines=2,overflow=TextOverflow.Ellipsis)},onBack);Box(Modifier.weight(1f).fillMaxWidth()){content()}}
}

/** AlertDialog-shaped slots let existing editors keep validation and save callbacks unchanged. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun EntryForm(
    onDismissRequest:()->Unit,
    confirmButton:@Composable ()->Unit,
    modifier:Modifier=Modifier,
    dismissButton:(@Composable ()->Unit)?=null,
    title:(@Composable ()->Unit)?=null,
    text:(@Composable ()->Unit)?=null
) {
    Column(modifier.fillMaxSize().imePadding()) {
        EntryHeader(title ?: {},onDismissRequest)
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal=20.dp,vertical=12.dp)){text?.invoke()}
        HorizontalDivider()
        FlowRow(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(12.dp,Alignment.End)){dismissButton?.invoke();confirmButton()}
    }
}
