package cn.yanxu.study.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.AiErrors
import cn.yanxu.study.engine.AiWire
import java.time.Instant
import java.time.ZoneId

/**
 * “我的 → AI 与 DeepSeek”：清楚的全局 AI 入口。
 * 明确区分“密钥已保存”“认证可用（/models）”“生成调用已验证”，不把输入满 8 个字符当连接成功。
 */
@Composable
fun AiSettingsScreen(vm: StudyViewModel, s: StudySnapshot, onBack: () -> Unit, onOpenChat: () -> Unit) {
    val context = LocalContext.current
    val test by vm.aiTest.collectAsStateWithLifecycle()
    var keySaved by rememberSaveable { mutableStateOf(vm.hasAiKey()) }
    val hasKey = keySaved
    val connection = s.aiConnection()
    val generation = s.aiGeneration()
    val connectionOk = hasKey && connection?.ok == true && vm.isCurrentAiCredential(connection.credentialId)
    val generationOk = hasKey && generation?.ok == true && vm.isCurrentAiCredential(generation.credentialId)
    var key by remember { mutableStateOf("") }
    var editing by rememberSaveable(hasKey) { mutableStateOf(!hasKey) }
    var error by rememberSaveable { mutableStateOf("") }
    var savedNote by rememberSaveable { mutableStateOf("") }
    var showKey by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "返回") }
            Text("AI 与 DeepSeek", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onOpenChat) { Text("进入助手") }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text("配置一次，所有 AI 功能共用。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SurfaceCard {
                Text("API Key", style = MaterialTheme.typography.titleMedium)
                if (hasKey && !editing) {
                    Text("密钥已在本机加密保存", color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ editing = true; error = ""; savedNote = "" }) { Text("替换密钥") }
                        TextButton({ vm.removeAiKey { err ->
                            if (err != null) error = err else { keySaved = false; editing = true; savedNote = ""; key = "" }
                        } }) { Text("移除") }
                    }
                }
                if (editing || !hasKey) {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it; error = ""; savedNote = "" },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("粘贴 DeepSeek API Key") },
                        singleLine = true,
                        visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = { TextButton({ showKey = !showKey }) { Text(if (showKey) "隐藏" else "显示") } }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({
                            if (key.trim().length < 8) { error = "请粘贴完整的 DeepSeek API Key"; return@Button }
                            vm.saveAiKeyChecked(key) { err ->
                                if (err == null) {
                                    keySaved = true; key = ""; editing = false; showKey = false
                                    savedNote = "已保存，请测试连接。"
                                } else error = err
                            }
                        }) { Text("保存到本机") }
                        if (hasKey) TextButton({ editing = false; key = ""; showKey = false; error = "" }) { Text("取消") }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (savedNote.isNotBlank()) Text(savedNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                HorizontalDivider()
                when (val status = test) {
                    is AiTestUiState.Running -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("正在测试连接…") }
                    is AiTestUiState.Ok -> Text(if (status.selectedModelAvailable) "连接正常" else "认证通过，当前模型不可用", color = MaterialTheme.colorScheme.primary)
                    is AiTestUiState.Failed -> Text(statusMessage(status.kind, status.message), color = MaterialTheme.colorScheme.error)
                    AiTestUiState.Idle -> Text(if (connectionOk) "连接正常 · ${stamp(connection!!.at)}" else "当前密钥尚未通过连接测试", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton({ vm.testAiConnection() }, enabled = hasKey && test !is AiTestUiState.Running) {
                    Text(if (test is AiTestUiState.Running) "测试中…" else "测试连接")
                }
                Text("连接测试不生成内容；主动提问可能产生 API 费用。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onOpenChat, Modifier.fillMaxWidth()) { Text("进入 AI 助手") }
            TextButton({
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://platform.deepseek.com/api_keys".toUri())) }
                    .onFailure { vm.message.value = "没有可打开浏览器的应用；请手动访问 platform.deepseek.com" }
            }, Modifier.fillMaxWidth()) { Text("还没有密钥？前往 DeepSeek 创建") }
            SurfaceCard {
                DetailDisclosure("助手可以修改哪些数据") {
                    Text("可以直接要求助手调整任务、课表、书签、笔记、错题，以及个人资料、目标、生词、复习筛选、教材目录、复盘和空闲窗口。", style = MaterialTheme.typography.bodySmall)
                    Text("新增数据编辑会先展示差异，确认后保存。支持撤回的操作会提供撤回入口；窗口重排会提前说明影响。说“只分析、不要修改”时只查询。", style = MaterialTheme.typography.bodySmall)
                    Text("权限限于学习数据，不修改应用程序、数据结构、密钥或手机系统权限。", style = MaterialTheme.typography.bodySmall)
                }
                DetailDisclosure("服务与验证详情") {
                    Text("DeepSeek 官方 · ${AiWire.DEFAULT_MODEL}", style = MaterialTheme.typography.bodyMedium)
                    Text("https://api.deepseek.com", style = MaterialTheme.typography.bodySmall)
                    Text(if (generationOk) "最近生成成功 · ${stamp(generation!!.at)}" else "当前密钥尚未验证生成调用", style = MaterialTheme.typography.bodySmall)
                    if (generationOk && generation?.kind == AiErrors.TRUNCATED) Text("最近回答被截断，请勿视为完整结果。", color = MaterialTheme.colorScheme.error)
                    Text("保存密钥、连接测试、生成成功分别记录。更换密钥后需要重新验证。", style = MaterialTheme.typography.bodySmall)
                }
                DetailDisclosure("数据与隐私") {
                    // 2026-11-02（A35）：文案必须覆盖真实行为。
                    // 模型发出查询工具后，本地查询结果会**自动**进入下一次请求并上传，
                    // 用户并没有"选中"过这些内容，不能只说"选中的文字和图片才发送"。
                    Text("仅在你主动使用 AI 时发送。你选中的文字和图片会发给 DeepSeek；当模型调用本机查询工具（任务、课表、错题、笔记、书签、计时、偏好等）时，该次查询结果的摘要也会随下一次请求发给 DeepSeek。历史对话仅发送必要前文，图片只随本次消息发送。", style = MaterialTheme.typography.bodySmall)
                    Text("查询只读取本机学习数据，范围以工具清单为准；不会读取密钥、签名或系统配置。密钥只在本机加密保存，不进入 ZIP、日志和故障报告。完整 ZIP 包含对话文字、PDF 和附件。", style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun stamp(at: Long): String =
    if (at <= 0) "时间未知" else Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        .toLocalDateTime().toString().replace('T', ' ').take(16)

private fun statusMessage(kind: String, message: String): String = when (kind) {
    AiErrors.AUTH -> "密钥问题：$message"
    AiErrors.QUOTA -> "额度问题：$message"
    AiErrors.NETWORK -> "无网络或连接中断：$message"
    AiErrors.TIMEOUT -> "连接超时：$message"
    AiErrors.RATE -> "请求受限或服务繁忙：$message"
    AiErrors.SERVER -> "服务异常：$message"
    AiErrors.PARSE -> "返回格式异常：$message"
    else -> message
}
