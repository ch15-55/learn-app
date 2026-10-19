package cn.yanxu.study.ui

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// ---------------------------------------------------------------------------
// C39 备份健康检查
// ---------------------------------------------------------------------------

@Composable
fun BackupHealthSection(vm: StudyViewModel, s: StudySnapshot) {
    val context = LocalContext.current
    var health by remember { mutableStateOf<BackupHealth?>(null) }
    var error by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    val last = s.record<Long>("last-external-backup") ?: 0L
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            checking = true; error = ""
            vm.actResult({ health = vm.backups.inspect(uri) }) { err ->
                checking = false
                if (err != null) error = err
            }
        }
    }
    SurfaceCard {
        Text("备份健康检查", style = MaterialTheme.typography.titleMedium)
        Text(
            if (last > 0) "最近一次实际写入设备外的备份：${formatTime(last)}" else "还没有记录到成功写入设备外的备份。",
            style = MaterialTheme.typography.bodySmall
        )
        Text("只读检查用户选定的 ZIP：核对 checksums.json、data.json 和附件清单，检查后立即释放临时预览；不会恢复覆盖当前数据。", style = MaterialTheme.typography.bodySmall)
        Button({ pick.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = !checking) {
            Text(if (checking) "检查中" else "选择备份文件做只读检查")
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        health?.let { BackupHealthDialog(it) { health = null } }
    }
}

@Composable
private fun BackupHealthDialog(h: BackupHealth, close: () -> Unit) {
    AlertDialog(
        close,
        title = { Text("备份健康检查结果") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(h.name, style = MaterialTheme.typography.titleMedium)
                Text("仍可访问：${if (h.accessible) "是" else "否"}", style = MaterialTheme.typography.bodyMedium)
                Text("文件大小：${if (h.bytes >= 0) formatBytes(h.bytes) else "提供方未返回"}", style = MaterialTheme.typography.bodySmall)
                Text("备份导出时间：${h.exportedAt}", style = MaterialTheme.typography.bodySmall)
                Text("检查范围：任务 ${h.tasks}、练习 ${h.attempts}、附件 ${h.images}、错题 ${h.wrong}", style = MaterialTheme.typography.bodySmall)
                Text(if (h.checksumVerified) "校验：checksums.json 与 data.json 通过" else "校验：未通过", style = MaterialTheme.typography.bodySmall, color = if (h.checksumVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                if (h.missingAttachments.isNotEmpty()) {
                    Text("缺失附件 ${h.missingAttachments.size} 个：${h.missingAttachments.take(5).joinToString("、")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else Text("附件清单：未发现缺失", style = MaterialTheme.typography.bodySmall)
                Text(h.scope, style = MaterialTheme.typography.bodySmall)
                if (h.note.isNotBlank()) Text(h.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("“导出过”不等于“已验证可恢复”；这里只做了用户选定文件的只读检查，没有恢复覆盖。", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(close) { Text("关闭") } }
    )
}

// ---------------------------------------------------------------------------
// C41 存储空间
// ---------------------------------------------------------------------------

@Composable
fun StorageSection(vm: StudyViewModel) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var confirming by remember { mutableStateOf<StorageCategory?>(null) }
    var categories by remember { mutableStateOf<List<StorageCategory>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf("") }
    LaunchedEffect(refresh) {
        loading = true
        loadError = ""
        val result = runCatching {
            withContext(Dispatchers.IO) {
                StorageAudit.audit(
                    cacheDir = context.cacheDir,
                    filesDir = context.filesDir,
                    evidenceDir = vm.repo.evidenceDir,
                    exportsDir = File(context.filesDir, "exports"),
                    dbFile = context.getDatabasePath("yanxu.db")
                )
            }
        }
        loading = false
        result.onSuccess { categories = it }.onFailure { loadError = it.message ?: "无法统计存储空间" }
    }
    SurfaceCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("存储空间", style = MaterialTheme.typography.titleMedium)
            TextButton({ refresh++ }, enabled = !loading) { Text(if (loading) "统计中" else "刷新") }
        }
        Text("分开显示原始附件、待导出备份、安全副本、数据库和可重建缓存。清理前先看影响。", style = MaterialTheme.typography.bodySmall)
        if (loadError.isNotBlank()) Text(loadError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        val rows = categories
        if (rows == null && loading) Text("正在统计，不阻塞其他页面操作。", style = MaterialTheme.typography.bodySmall)
        rows?.forEach { category ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(category.label, style = MaterialTheme.typography.bodyMedium)
                    Text(category.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(formatBytes(category.bytes), style = MaterialTheme.typography.labelMedium)
                    if (category.clearable) TextButton({ confirming = category }) { Text("清理") }
                    else Text("保留", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
        }
        Text("只清理旧的相机暂存和未被打开的内置资料副本；未知文件、活跃导出/恢复/分享与待分享附件保留。", style = MaterialTheme.typography.labelSmall)
    }
    confirming?.let { category ->
        Confirm(
            "清理${category.label}？",
            "只会删除明确可重建且已过保护期的缓存，最多 ${formatBytes(category.bytes)}。原始照片、错题、待导出备份、恢复前安全副本、数据库和未知文件都不会删除；部分失败会如实显示。",
            { confirming = null },
            {
                confirming = null
                var result: CacheClearResult? = null
                vm.actResult({ withContext(Dispatchers.IO) { result = StorageAudit.clearCache(context.cacheDir) } }) { err ->
                    refresh++
                    val cleared = result
                    vm.message.value = when {
                        err != null -> err
                        cleared == null -> "缓存清理没有返回结果，请刷新后查看"
                        cleared.failedFiles > 0 -> "已清理 ${formatBytes(cleared.deletedBytes)}（${cleared.deletedFiles} 个文件）；另有 ${cleared.failedFiles} 个删除失败，已保留"
                        cleared.deletedFiles == 0 -> "没有可清理的已知旧缓存；未知或活跃文件已保留"
                        else -> "已清理 ${formatBytes(cleared.deletedBytes)}（${cleared.deletedFiles} 个文件），其余文件已保留"
                    }
                }
            }
        )
    }
}

// ---------------------------------------------------------------------------
// C53 脱敏故障报告
// ---------------------------------------------------------------------------

@Composable
fun FaultReportSection(vm: StudyViewModel, s: StudySnapshot) {
    val context = LocalContext.current
    val theme by vm.theme.collectAsState()
    val reminders by vm.reminders.collectAsState()
    var open by remember { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf(FaultReport.categories.first()) }
    var note by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<String?>(null) }
    val versionInfo = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            (info.versionName ?: "") to PackageInfoCompat.getLongVersionCode(info)
        }.getOrDefault("" to 0L)
    }
    val preview = remember(category, note, s.versions, versionInfo) {
        FaultReport.build(
            version = versionInfo.first,
            versionCode = versionInfo.second,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            sdk = Build.VERSION.SDK_INT,
            snapshot = s,
            preferences = mapOf(
                "theme" to theme,
                "reminders" to reminders.toString(),
                "breakReminder" to s.breakSettings().enabled.toString()
            ),
            lastFault = s.lastFault(),
            category = category,
            note = note
        )
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = pending
        pending = null
        if (uri != null && text != null) {
            vm.act("脱敏故障报告已导出") {
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    ?: error("无法写入所选位置")
            }
        }
    }
    SurfaceCard {
        Text("脱敏故障报告", style = MaterialTheme.typography.titleMedium)
        Text("从最近一次实际错误整理版本、必要设备信息和有限操作类别；先预览，再由你主动导出。默认不带题图、学习笔记、API密钥、完整数据库或助手状态。", style = MaterialTheme.typography.bodySmall)
        Text("最近错误：${s.lastFault()?.let { "${it.source} · ${it.message.take(80)}" } ?: "没有记录到错误"}", style = MaterialTheme.typography.labelSmall)
        OutlinedButton({ open = true }) { Text("整理并预览报告") }
    }
    if (open) {
        AlertDialog(
            { open = false },
            title = { Text("脱敏故障报告预览") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("操作类别", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FaultReport.categories.forEach { c -> FilterChip(category == c, { category = c }, label = { Text(c) }) }
                    }
                    Field("补充说明（最多300字，可留空）", note, { note = it }, single = false)
                    Text("预览", style = MaterialTheme.typography.labelLarge)
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp)) {
                        Text(preview, Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(10.dp), style = MaterialTheme.typography.labelSmall)
                    }
                    Text("导出后仍由你决定发给谁；不会自动联系任何人。", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                TextButton({
                    pending = preview
                    open = false
                    export.launch("YanXu-fault-${LocalDate.now()}.json")
                }) { Text("预览无误，导出") }
            },
            dismissButton = { TextButton({ open = false }) { Text("取消") } }
        )
    }
}

// ---------------------------------------------------------------------------
// C09 / C59 文案与休息设置
// ---------------------------------------------------------------------------

@Composable
fun MotivationAndBreakSettings(vm: StudyViewModel, s: StudySnapshot) {
    val prefs = s.motivationPreferences()
    val breakSettings = s.breakSettings()
    var saving by remember { mutableStateOf(false) }
    SurfaceCard {
        Text("文案场景与休息提醒", style = MaterialTheme.typography.titleMedium)
        Text("开始、卡住、收尾可分别选择鼓励或狠话；点文案仍会换句并记住近期不重复。错误提示继续走页面提示，不反复弹窗。", style = MaterialTheme.typography.bodySmall)
        MotivationChoiceRow(vm, "开始", prefs.start) { value -> prefs.copy(start = value) }
        MotivationChoiceRow(vm, "卡住", prefs.stuck) { value -> prefs.copy(stuck = value) }
        MotivationChoiceRow(vm, "收尾", prefs.finish) { value -> prefs.copy(finish = value) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("专注休息提醒", Modifier.weight(1f))
            Switch(breakSettings.enabled, { enabled ->
                if (!saving) {
                    saving = true
                    vm.actResult({ vm.repo.putRecord("break-settings", breakSettings.copy(enabled = enabled)) }) { err ->
                        saving = false
                        if (err != null) vm.message.value = err
                    }
                }
            })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(25, 45, 60).forEach { minutes ->
                FilterChip(breakSettings.intervalMinutes == minutes, {
                    if (!saving) {
                        saving = true
                        vm.actResult({ vm.repo.putRecord("break-settings", breakSettings.copy(intervalMinutes = minutes)) }) { err ->
                            saving = false
                            if (err != null) vm.message.value = err
                        }
                    }
                }, label = { Text("$minutes 分钟") })
            }
        }
        Text("提醒只在任务计时里出现，可点“做完这一步再提醒”。它不会自动暂停计时、扣时或解除管控，也不改变 F09 尚未确定的规则。", style = MaterialTheme.typography.labelSmall)
    }
}

// ---------------------------------------------------------------------------
// helpers
// ---------------------------------------------------------------------------

@Composable
private fun MotivationChoiceRow(
    vm: StudyViewModel,
    label: String,
    current: String,
    update: (String) -> MotivationPreferences
) {
    var saving by remember { mutableStateOf(false) }
    Text(label, style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Voice.entries.forEach { voice ->
            FilterChip(current == voice.name, {
                if (!saving) {
                    saving = true
                    vm.actResult({ vm.repo.putRecord("motivation-preferences", update(voice.name)) }) { err ->
                        saving = false
                        if (err != null) vm.message.value = err
                    }
                }
            }, label = { Text(voice.label) })
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble(); var index = 0
    while (value >= 1024 && index < units.lastIndex) { value /= 1024; index++ }
    return if (index == 0) "${bytes} B" else "%.1f %s".format(value, units[index])
}

private fun formatTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime().toString().take(16)
