package cn.yanxu.study.ui

import android.content.Intent
import android.net.Uri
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
    var key by rememberSaveable { mutableStateOf("") }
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
            SurfaceCard {
                Text("当前服务", style = MaterialTheme.typography.titleMedium)
                Text("服务商：DeepSeek 官方")
                Text("服务地址：https://api.deepseek.com")
                Text("模型：${AiWire.DEFAULT_MODEL}（实际请求使用这个模型名）")
                Text("这是唯一一套全局密钥，对话、错题分析、OCR、分题、目录、课表提取共用；不需要分别配置。", style = MaterialTheme.typography.bodySmall)
            }

            SurfaceCard {
                Text("当前状态", style = MaterialTheme.typography.titleMedium)
                StatusLine(
                    if (hasKey) "已保存" else "未配置",
                    if (hasKey) "密钥已保存（本机加密存储）" else "密钥尚未保存（不会把输入内容当成已连接）",
                    hasKey
                )
                StatusLine(
                    if (connection?.ok == true) "可用" else "未验证",
                    "认证可用" + (connection?.let { " · ${stamp(it.at)}" } ?: "（点下方测试连接）"),
                    connection?.ok == true
                )
                StatusLine(
                    if (generation?.ok == true) "已验证" else "未验证",
                    "生成调用已验证" + (generation?.let { " · ${it.model.ifBlank { AiWire.DEFAULT_MODEL }} · ${stamp(it.at)}" } ?: "（需要一次真实对话成功）"),
                    generation?.ok == true
                )
                if (generation?.kind == AiErrors.TRUNCATED) {
                    Text("最近一次生成被截断，不应把那次回答当成完整结果。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                Text("“密钥已保存”只说明本机写入成功；认证是否可用要看测试连接；生成调用是否成功要看真实对话。三者不能互相替代。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SurfaceCard {
                Text("API Key", style = MaterialTheme.typography.titleMedium)
                if (hasKey && !editing) {
                    Text("已保存（出于安全原因不显示完整值）", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ editing = true; error = ""; savedNote = "" }) { Text("替换密钥") }
                        TextButton({ vm.removeAiKey { err -> if (err != null) error = err else { keySaved = false; editing = true; savedNote = "" } } }) { Text("移除") }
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
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(showKey, { showKey = it })
                        Text("显示输入内容", Modifier.padding(top = 12.dp))
                    }
                    Text("只保存到本机 Android Keystore 加密存储；不会进入学习 ZIP、故障报告、请求日志、截图证据或 Git。", style = MaterialTheme.typography.labelSmall)
                    Text("保存成功后会收起输入框；保存失败会保留输入并允许重试，不会先关闭再显示假成功。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({
                            if (key.trim().length < 8) { error = "密钥长度不足；请粘贴完整的 DeepSeek API Key"; return@Button }
                            vm.saveAiKeyChecked(key) { err ->
                                if (err == null) {
                                    keySaved = true
                                    key = ""
                                    editing = false
                                    savedNote = "保存成功；可以点“测试连接”单独验证认证。"
                                } else error = err
                            }
                        }) { Text("保存到本机") }
                        if (hasKey) TextButton({ editing = false; key = ""; error = "" }) { Text("取消") }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (savedNote.isNotBlank()) Text(savedNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            SurfaceCard {
                Text("测试连接", style = MaterialTheme.typography.titleMedium)
                Text("先用 GET /models 验证认证和模型列表，不调用生成接口，因此不会产生生成费用。只有真实发消息才会生成内容并可能计费。", style = MaterialTheme.typography.bodySmall)
                when (val state = test) {
                    is AiTestUiState.Running -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("正在查询模型列表…", style = MaterialTheme.typography.bodySmall) }
                    is AiTestUiState.Ok -> {
                        Text("认证可用，模型列表 ${state.models.size} 个。", color = MaterialTheme.colorScheme.primary)
                        if (state.selectedModelAvailable) Text("${AiWire.DEFAULT_MODEL} 在返回的模型列表中。")
                        else Text("${AiWire.DEFAULT_MODEL} 不在返回列表中；请求可能失败，请核对官方模型名。", color = MaterialTheme.colorScheme.error)
                    }
                    is AiTestUiState.Failed -> Text(statusMessage(state.kind, state.message), color = MaterialTheme.colorScheme.error)
                    AiTestUiState.Idle -> Text("尚未测试。", style = MaterialTheme.typography.bodySmall)
                }
                Button({ vm.testAiConnection() }, enabled = test !is AiTestUiState.Running) {
                    Text(if (test is AiTestUiState.Running) "测试中…" else "测试连接")
                }
                Text("状态区分：未配置、密钥无效、余额不足、无网络、超时、限流、服务异常、返回格式错误。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SurfaceCard {
                Text("在哪里创建 Key", style = MaterialTheme.typography.titleMedium)
                Text("请自己打开 DeepSeek 开放平台创建 API Key。不要发给 AI 聊天助手，不要粘贴到提示词、截图或 Git；本 App 不会要求你填写 endpoint、Header 或 JSON。", style = MaterialTheme.typography.bodySmall)
                Text("https://platform.deepseek.com/api_keys", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://platform.deepseek.com/api_keys"))) }
                        .onFailure { vm.message.value = "没有可打开浏览器的应用；请手动访问 platform.deepseek.com" }
                }) { Text("打开 DeepSeek 开放平台") }
            }

            SurfaceCard {
                Text("数据与隐私", style = MaterialTheme.typography.titleMedium)
                Text("学习照片、笔记、任务和对话默认保存在本机。只有你主动使用对应 AI 功能时，选中的文字、图片或页码内容才会通过 HTTPS 发往 DeepSeek 官方服务用于本次请求；不是所有资料自动上传，也不是完全不上传。")
                Text("密钥不会混进聊天上下文；历史对话只发送必要的已确认前文，附图只随本次消息发送。", style = MaterialTheme.typography.bodySmall)
                Text("完整 ZIP 备份包含对话文字、PDF 原件和会话附件；密钥始终排除。进度 JSON 不包含对话附件。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Button(onOpenChat, Modifier.fillMaxWidth()) { Text("进入 AI 助手") }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StatusLine(badge: String, text: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = {}, label = { Text(badge) }, leadingIcon = {
            Text(if (ok) "✓" else "…", color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        })
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}

private fun stamp(at: Long): String =
    if (at <= 0) "时间未知" else Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        .toLocalDateTime().toString().replace('T', ' ').take(16)

private fun statusMessage(kind: String, message: String): String = when (kind) {
    AiErrors.AUTH -> "未配置或密钥无效：$message"
    AiErrors.QUOTA -> "余额不足或额度用尽：$message"
    AiErrors.NETWORK -> "无网络或连接中断：$message"
    AiErrors.TIMEOUT -> "连接超时：$message"
    AiErrors.RATE -> "请求受限或服务繁忙：$message"
    AiErrors.SERVER -> "服务异常：$message"
    AiErrors.PARSE -> "返回格式异常：$message"
    else -> message
}
