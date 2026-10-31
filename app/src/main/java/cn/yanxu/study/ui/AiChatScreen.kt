package cn.yanxu.study.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.AiErrors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId

/**
 * 真正的多轮 AI 对话页：历史会话、真实多轮上下文、草稿、附件、停止与重试。
 * 首版使用非流式请求：等待期间可停止、可离开、可查看旧消息；不做假打字动画。
 */
@Composable
fun AiChatScreen(
    vm: StudyViewModel,
    initialSessionId: String? = null,
    contextType: String? = null,
    contextId: String? = null,
    contextPage: Int = 0,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTask: (String) -> Unit = {},
    onOpenNote: (String) -> Unit = {},
    onOpenWrong: (String) -> Unit = {},
    onOpenBookmark: (String) -> Unit = {},
    onOpenTimetable: () -> Unit = {},
    onOpenReminder: () -> Unit = {},
    onOpenBackup: () -> Unit = {}
) {
    val context = LocalContext.current
    val sessions by vm.chatSessions.collectAsStateWithLifecycle()
    val busy by vm.chatBusy.collectAsStateWithLifecycle()
    val attachmentBusy by vm.chatAttachmentBusy.collectAsStateWithLifecycle()
    // 快照必须作为 Compose 状态收集：直接读 StateFlow.value 会在组合期取值，
    // 既不随快照变化刷新，也会触发 lint 的 StateFlowValueCalledInComposition。
    val operationState by vm.state.collectAsStateWithLifecycle()
    var sessionId by rememberSaveable { mutableStateOf(initialSessionId) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    var created by rememberSaveable { mutableStateOf(initialSessionId != null) }
    var historyShown by rememberSaveable { mutableStateOf(false) }
    val session = sessions.find { it.id == sessionId }
    val running = busy.contains(sessionId) || session?.running != null
    val attaching = attachmentBusy.contains(sessionId)
    var pickerSessionId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { vm.refreshChats() }
    LaunchedEffect(sessionId) {
        if (sessionId == null && !created) {
            created = true
            val chatContext = if (!contextType.isNullOrBlank() && !contextId.isNullOrBlank()) vm.chatContext(contextType, contextId, contextPage) else null
            vm.newChat(chatContext, onReady = { sessionId = it }, onError = { error = it })
        }
    }

    var input by rememberSaveable(sessionId) { mutableStateOf(session?.draft.orEmpty()) }
    var draftLoaded by remember(sessionId) { mutableStateOf(false) }
    LaunchedEffect(sessionId, session?.id) {
        if (!draftLoaded && session != null) { input = session.draft; draftLoaded = true }
    }
    val listState = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }.collect { (scrolling, canForward) ->
            if (scrolling) follow = !canForward
        }
    }
    val messageKey = session?.messages?.lastOrNull()?.let { "${it.id}:${it.status}:${it.text.length}" }
    // 跳去目标页（概念卡/任务/错题/书签）时记住当前视口，回来时回到同一处，
    // 否则会被「自动跟到最新消息」甩到会话末尾，刚才那张卡要找不回来。
    var returnAnchorIndex by rememberSaveable { mutableStateOf(-1) }
    var returnAnchorOffset by rememberSaveable { mutableStateOf(0) }
    fun captureReturnAnchor() {
        returnAnchorIndex = listState.firstVisibleItemIndex
        returnAnchorOffset = listState.firstVisibleItemScrollOffset
    }
    LaunchedEffect(messageKey) {
        val count = session?.messages?.size ?: 0
        if (count == 0) return@LaunchedEffect
        val anchor = returnAnchorIndex
        if (anchor in 0 until count) {
            // 有返回锚点：先回到刚才那张卡所在的位置，别跳到末尾。
            returnAnchorIndex = -1
            listState.scrollToItem(anchor.coerceAtMost(count - 1), returnAnchorOffset)
        } else if (follow) {
            listState.animateScrollToItem(count - 1)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ChatLimits.MAX_ATTACHMENTS)) { uris ->
        val target = pickerSessionId
        pickerSessionId = null
        if (target != null && uris.isNotEmpty()) {
            error = ""
            vm.addChatAttachments(target, uris) { error = it }
        }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    // 键盘弹起、或屏幕本身很矮（横屏）时，可用高度不够分：
    // 这时固定区必须让位给输入框，否则大字号 + 长草稿会把输入框挤成 0 高，用户根本没法打字。
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val configuration = LocalConfiguration.current
    val narrowLargeText = configuration.screenWidthDp <= 360 && configuration.fontScale >= 1.25f
    var manageImages by rememberSaveable(sessionId) { mutableStateOf(false) }
    var confirmImageSend by rememberSaveable(sessionId) { mutableStateOf(false) }
    var confirmImageRetry by rememberSaveable(sessionId) { mutableStateOf<String?>(null) }
    fun sendNow() {
        val id = sessionId ?: return
        if (attaching) { error = "图片正在添加，请完成后再发送"; return }
        if (running) { error = "这次回复还在进行中，重复点击不会再次发送"; return }
        val attachments = session?.draftAttachments.orEmpty()
        if (input.isBlank() && attachments.isEmpty()) { error = "先输入问题，或选择一张图片"; return }
        val text = input
        follow = true
        vm.sendChat(id, text, onAccepted = {
            error = ""
            if (input == text) { input = ""; keyboard?.hide() }
            else vm.saveChatDraft(id, input)
        }) { err -> error = err }
    }
    fun send() {
        if (session?.draftAttachments?.isNotEmpty() == true) confirmImageSend = true
        else sendNow()
    }

    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        // 用避让系统区域后的实际高度；整窗配置高度不能表示横屏键盘上方还剩多少空间。
        val shortScreen = maxHeight < 400.dp
        val shortScreenWithIme = maxHeight < 240.dp || (shortScreen && imeVisible)
        val hideBanner = imeVisible || shortScreen
        val compactAttachments = imeVisible || shortScreen || narrowLargeText
        Column(Modifier.fillMaxSize()) {
        if (!shortScreenWithIme) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "返回") }
            Column(Modifier.weight(1f)) {
                Text(session?.displayTitle ?: "AI 助手", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                if (!compactAttachments) Text("DeepSeek · 多轮对话", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (listState.canScrollForward) {
                IconButton({ follow = true; scope.launch { listState.animateScrollToItem((session?.messages?.size ?: 1) - 1) } }) {
                    Icon(Icons.Outlined.ArrowDownward, "回到底部")
                }
            }
            IconButton({ historyOpen = true }) { Icon(Icons.Outlined.History, "历史会话") }
            IconButton({
                vm.newChat(null, onReady = { sessionId = it; draftLoaded = false }, onError = { error = it })
            }) { Icon(Icons.Outlined.Add, "新对话") }
        }
        if (!vm.hasAiKey() && !hideBanner) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    // 短文案：窄屏大字号下这句太长会折成两行，白白吃掉输入区的高度。
                    Text("请先配置密钥", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onOpenSettings) { Text("去设置") }
                }
            }
        }
        if (!shortScreenWithIme) session?.context?.let { ctx ->
            SurfaceCard(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("已带入：${ctx.sourceLabel.ifBlank { ctx.title }}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    TextButton({ sessionId?.let(vm::clearChatContext) }) { Text("移除") }
                }
                if (ctx.excerpt.isNotBlank()) {
                    DetailDisclosure("查看将发送的上下文（${ctx.excerpt.length} 字${if (ctx.page != null) " · 第 ${ctx.page} 页" else ""}）") {
                        Text(ctx.excerpt.take(3000), style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("只带入位置标签，没有附加正文；不会自动上传整本书或全部资料。", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        // 回到底部入口位于标题栏，不遮挡列表里的操作卡。
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (session == null || session.messages.isEmpty()) {
                    item {
                        SurfaceCard {
                            Text("今天想弄懂什么？", style = MaterialTheme.typography.titleLarge)
                            Text("直接提问，或添加题目图片。图片会压缩，细小文字请核对。", style = MaterialTheme.typography.bodyMedium)
                            Text("回答仅供学习参考；涉及记录的操作以你的要求和确认范围为准。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(session?.messages.orEmpty(), key = { it.id }) { message ->
                    ChatBubble(vm, message, running = running && message.id == session?.running?.id,
                        onRetry = {
                            val previous = session?.messages?.takeWhile { it.id != message.id }?.lastOrNull { it.role == ChatMessage.USER }
                            if (previous?.attachments?.isNotEmpty() == true) confirmImageRetry = message.id
                            else sessionId?.let { vm.retryChat(it, message.id) { err -> error = err } }
                        },
                        onOpenTask = { id -> captureReturnAnchor(); onOpenTask(id) },
                        onOpenNote = { id -> captureReturnAnchor(); onOpenNote(id) },
                        onOpenWrong = { id -> captureReturnAnchor(); onOpenWrong(id) },
                        onOpenBookmark = { id -> captureReturnAnchor(); onOpenBookmark(id) },
                        onOpenTimetable = onOpenTimetable,
                        onOpenReminder = onOpenReminder, onOpenBackup = onOpenBackup,
                        onOpenHistory = { historyShown = true })
                }
            }
        }
        session?.running?.let { msg ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("正在思考…", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelSmall)
                TextButton({ sessionId?.let { vm.stopChat(it) } }) { Text("停止") }
            }
        }
        if (attaching) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
            Text("正在添加图片…", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelSmall)
        }
        if (!shortScreenWithIme) session?.draftAttachments?.takeIf { it.isNotEmpty() }?.let { attachments ->
            // 短屏和键盘弹起时收起缩略图，保留数量和费用提示，为输入框留出空间。
            if (!compactAttachments) {
                Text("已添加 ${attachments.size}/${ChatLimits.MAX_ATTACHMENTS} 张，可多选", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelSmall)
                // 费用与去向必须在发送前说清楚：单独一行，最多两行，正常字号下只占一行。
                // 不能和附件挤在同一条横向滚动条里——说明比缩略图长，会把附件顶出屏幕看不见。
                Text(
                    "图片会发给 DeepSeek，可能产生费用",
                    Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            } else {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("已添加 ${attachments.size}/${ChatLimits.MAX_ATTACHMENTS} 张 · DeepSeek 可能收费", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, maxLines = 2)
                    TextButton({ keyboard?.hide(); manageImages = true }, enabled = !attaching) { Text("管理") }
                }
            }
            if (!compactAttachments) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                attachments.forEach { attachment -> DraftAttachment(vm, sessionId ?: "", attachment, enabled = !attaching) }
            }
        }
        if (error.isNotBlank()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(error, Modifier.weight(1f), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton({ error = "" }) { Text("知道了") }
            }
        }
        Surface(tonalElevation = 3.dp) {
            Row(Modifier.fillMaxWidth().imePadding().padding(8.dp), verticalAlignment = Alignment.Bottom) {
                // 附件与发送是聊天页最常点的两个按钮：图标本身是 40dp，
                // 这里把可点区域补到 48dp（无障碍推荐的最小触摸目标）。
                IconButton(
                    {
                        pickerSessionId = sessionId
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    enabled = sessionId != null && !running && !attaching && (session?.draftAttachments?.size ?: 0) < ChatLimits.MAX_ATTACHMENTS,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(Icons.Outlined.Image, "添加图片（可多选，最多 ${ChatLimits.MAX_ATTACHMENTS} 张）")
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        if (it.length <= ChatLimits.MAX_DRAFT_CHARS) {
                            input = it
                            sessionId?.let { id -> vm.saveChatDraft(id, it) }
                        } else error = "草稿最多 ${ChatLimits.MAX_DRAFT_CHARS} 字，请分段输入；原稿已保留"
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("问点什么…") },
                    shape = RoundedCornerShape(20.dp),
                    supportingText = if (input.length > ChatLimits.MAX_MESSAGE_CHARS) ({ Text("单次最多 ${ChatLimits.MAX_MESSAGE_CHARS} 字，请分段发送", color = MaterialTheme.colorScheme.error) }) else null,
                    maxLines = if (compactAttachments) 2 else 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() })
                )
                IconButton(
                    onClick = { send() },
                    enabled = sessionId != null && !running && !attaching && (input.isNotBlank() || (session?.draftAttachments?.isNotEmpty() == true)),
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(Icons.Outlined.Send, "发送")
                }
            }
        }
    }

    }

    if (manageImages) {
        AlertDialog(
            onDismissRequest = { manageImages = false },
            title = { Text("管理图片") },
            text = {
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    session?.draftAttachments.orEmpty().forEach { attachment ->
                        DraftAttachment(vm, sessionId ?: "", attachment, enabled = !attaching)
                    }
                    if (session?.draftAttachments.isNullOrEmpty()) Text("没有待发送的图片")
                }
            },
            confirmButton = { TextButton({ manageImages = false }) { Text("完成") } }
        )
    }

    if (confirmImageSend) {
        AlertDialog(
            onDismissRequest = { confirmImageSend = false },
            title = { Text("发送图片前确认") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("将把 ${session?.draftAttachments?.size ?: 0} 张图片和问题发送给 DeepSeek，可能产生费用。处理操作时图片可能随上下文再次发送；图片会压缩，请核对细小文字。")
                }
            },
            confirmButton = { TextButton({ confirmImageSend = false; sendNow() }) { Text("发送") } },
            dismissButton = { TextButton({ confirmImageSend = false }) { Text("取消") } }
        )
    }
    confirmImageRetry?.let { messageId ->
        AlertDialog(
            onDismissRequest = { confirmImageRetry = null },
            title = { Text("重新发送图片") },
            text = { Text("重试会再次把图片和问题发送给 DeepSeek，可能产生费用。上次请求是否计费请到服务平台核对。") },
            confirmButton = { TextButton({ confirmImageRetry = null; sessionId?.let { vm.retryChat(it, messageId) { err -> error = err } } }) { Text("重新发送") } },
            dismissButton = { TextButton({ confirmImageRetry = null }) { Text("取消") } }
        )
    }

    if (historyShown) {
        operationState?.let { snap -> OperationHistoryDialog(vm, snap) { historyShown = false } }
    }
    if (historyOpen) {
        SessionHistoryDialog(
            sessions = sessions,
            currentId = sessionId,
            onDismiss = { historyOpen = false },
            onOpen = { historyOpen = false; sessionId = it; draftLoaded = false; error = "" },
            onDelete = { id ->
                vm.deleteChat(id)
                if (id == sessionId) { historyOpen = false; onBack() }
            },
            onNew = { historyOpen = false; vm.newChat(null, onReady = { sessionId = it; draftLoaded = false }, onError = { error = it }) }
        )
    }
}

@Composable
private fun ChatBubble(
    vm: StudyViewModel,
    message: ChatMessage,
    running: Boolean,
    onRetry: () -> Unit,
    onOpenTask: (String) -> Unit = {},
    onOpenNote: (String) -> Unit = {},
    onOpenWrong: (String) -> Unit = {},
    onOpenBookmark: (String) -> Unit = {},
    onOpenTimetable: () -> Unit = {},
    onOpenReminder: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenHistory: () -> Unit = {}
) {
    val isUser = message.role == ChatMessage.USER
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
        Surface(
            modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 0.96f),
            shape = RoundedCornerShape(18.dp),
            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = if (isUser) 0.dp else 2.dp
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (isUser) "我" else "AI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // 协议块只给执行层看，气泡里不把 JSON 堆给用户。
                val shown = if (isUser) message.text else stripActionBlocks(message.text)
                if (shown.isNotBlank()) MessageText(shown, isUser)
                if (!isUser) {
                    // A01：一条回复可能包含多个操作，逐个展示，不只显示最后一个。
                    val ids = if (message.actionIds.isNotEmpty()) message.actionIds
                        else listOfNotNull(message.actionId.takeIf { it.isNotBlank() })
                    ids.forEach { id ->
                        AiActionCard(
                            vm, id,
                            onOpenTask = onOpenTask,
                            onOpenNote = onOpenNote,
                            onOpenWrong = onOpenWrong,
                            onOpenBookmark = onOpenBookmark,
                            onOpenTimetable = onOpenTimetable,
                            onOpenReminder = onOpenReminder,
                            onOpenBackup = onOpenBackup,
                            onOpenHistory = onOpenHistory
                        )
                    }
                }
                message.attachments.forEach { attachment -> MessageAttachment(vm, attachment) }
                when (message.status) {
                    ChatMessage.RUNNING -> Text("等待回复…", style = MaterialTheme.typography.labelSmall)
                    ChatMessage.TRUNCATED -> {
                        Text("已截断 · 这不是完整回答", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        if (message.actionIds.isEmpty() && message.actionId.isBlank()) TextButton(onRetry) { Text("重试这次回答") }
                        else Text("请先查看操作卡；需要继续时发送新问题。", style = MaterialTheme.typography.labelSmall)
                    }
                    ChatMessage.FAILED -> {
                        Text(message.error.ifBlank { AiErrors.message(message.errorKind) }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        if (message.actionIds.isEmpty() && message.actionId.isBlank()) TextButton(onRetry) { Text("重试（不重复提问）") }
                        else Text("请先查看操作卡；需要继续时发送新问题。", style = MaterialTheme.typography.labelSmall)
                    }
                    ChatMessage.CANCELLED -> {
                        Text("已停止生成；服务端是否已执行/计费无法由客户端确认。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (message.actionIds.isEmpty() && message.actionId.isBlank()) TextButton(onRetry) { Text("重新生成") }
                        else Text("请先查看操作卡；需要继续时发送新问题。", style = MaterialTheme.typography.labelSmall)
                    }
                    ChatMessage.DONE -> {
                        if (!isUser && message.model.isNotBlank()) Text(message.model, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!isUser && shown.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton({
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("AI 回答", shown))
                        }) { Text("复制回答") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageText(text: String, isUser: Boolean) {
    val context = LocalContext.current
    val parts = remember(text) { splitCodeFences(text) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.forEach { part ->
            if (part.first) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(part.second.substringBefore('\n').ifBlank { "代码" }.take(40), style = MaterialTheme.typography.labelSmall)
                            TextButton({
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("代码", part.second))
                            }) { Text("复制") }
                        }
                        val h = rememberScrollState()
                        SelectionContainer {
                            Text(
                                part.second.trimEnd(),
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                                softWrap = false,
                                modifier = Modifier.horizontalScroll(h)
                            )
                        }
                    }
                }
            } else if (part.second.isNotBlank()) {
                SelectionContainer {
                    Text(part.second.trimEnd(), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

private val actionFence = Regex("```yanxu-action[\\s\\S]*?```")

/** 操作协议块由执行层消费，气泡里去掉；普通代码块仍原样显示。 */
private fun stripActionBlocks(text: String): String = text.replace(actionFence, "").trimEnd()

/** 只按 ``` 围栏切分，不假装渲染 Markdown；公式保持可复制的纯文本。 */
private fun splitCodeFences(text: String): List<Pair<Boolean, String>> {
    val out = mutableListOf<Pair<Boolean, String>>()
    var index = 0
    while (index < text.length) {
        val start = text.indexOf("```", index)
        if (start < 0) { out += false to text.substring(index); break }
        if (start > index) out += false to text.substring(index, start)
        val lineEnd = text.indexOf('\n', start + 3).let { if (it < 0) text.length else it }
        val end = text.indexOf("```", lineEnd)
        if (end < 0) { out += false to text.substring(start); break }
        val code = text.substring(lineEnd, end)
        out += true to code
        index = end + 3
    }
    return out
}

@Composable
private fun DraftAttachment(vm: StudyViewModel, sessionId: String, attachment: ChatAttachment, enabled: Boolean = true) {
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            AttachmentThumb(vm, attachment, 44)
            Text(attachment.label.ifBlank { "图片" }, Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelSmall)
            TextButton({ vm.removeChatAttachment(sessionId, attachment.id) }, enabled = enabled) { Text("移除") }
        }
    }
}

@Composable
private fun MessageAttachment(vm: StudyViewModel, attachment: ChatAttachment) {
    Column {
        AttachmentThumb(vm, attachment, 180)
        Text("${attachment.label.ifBlank { "图片" }} · ${attachment.bytes / 1024}KB · 已随本次消息发送", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AttachmentThumb(vm: StudyViewModel, attachment: ChatAttachment, maxHeight: Int) {
    val bitmap by produceState<Bitmap?>(null, attachment.fileName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(File(vm.repo.context.filesDir, "chat-files"), attachment.fileName)
                if (!file.isFile) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 900) sample *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }
    bitmap?.let { Image(it.asImageBitmap(), "会话图片", Modifier.heightIn(max = maxHeight.dp)) }
}

@Composable
private fun SessionHistoryDialog(
    sessions: List<ChatSession>,
    currentId: String?,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNew: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("历史会话") },
        text = {
            Column {
                if (sessions.isEmpty()) Text("还没有历史会话。", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(sessions, key = { it.id }) { session ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton({ onOpen(session.id) }, Modifier.weight(1f)) {
                                Column(horizontalAlignment = Alignment.Start) {
                                    Text((if (session.id == currentId) "● " else "") + session.displayTitle, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                    Text("${stamp(session.updatedAt)} · ${session.messages.size} 条消息", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton({ onDelete(session.id) }) { Text("删除") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onNew) { Text("新对话") } },
        dismissButton = { TextButton(onDismiss) { Text("关闭") } }
    )
}

private fun stamp(at: Long): String =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime().toString().replace('T', ' ').take(16)
