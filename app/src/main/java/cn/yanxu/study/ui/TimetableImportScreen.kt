package cn.yanxu.study.ui

import android.net.Uri
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/**
 * F08：课表导入预览与确认。
 * 支持 .ics、每行一门的中文文本、以及用户主动发起的 AI 提取；
 * 三条路径都落到同一份 ParsedCourse 列表，经过同一套本地校验后才写入。
 */
@Composable
fun TimetableImportScreen(vm: StudyViewModel, s: StudySnapshot, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preset = remember { vm.repo.personalTimetable() }
    val periods = remember(s.courses) {
        appliedPeriodTimes(s.courses, preset, s.record<List<PeriodTime>>(PERSONAL_PERIOD_RECORD))
            ?: (0..4).map { i ->
                val pair = preset.getAsJsonArray("periodPairs")[i].asJsonArray
                PeriodTime(pair[0].asInt, pair[1].asInt)
            }
    }
    var semester by rememberSaveable { mutableStateOf(s.profile.semesterStart) }
    var text by rememberSaveable { mutableStateOf("") }
    val courseSaver=Saver<List<ParsedCourse>,String>(save={vm.repo.gson.toJson(it)},restore={vm.repo.gson.fromJson(it,Array<ParsedCourse>::class.java).toList()})
    var courses by rememberSaveable(stateSaver=courseSaver) { mutableStateOf<List<ParsedCourse>>(emptyList()) }
    EntryResult("course-fix"){value->readEntryArgs(value,CourseFixArgs::class.java)?.let{fixed->if(fixed.index in courses.indices)courses=courses.toMutableList().also{it[fixed.index]=fixed.course}}}
    var warnings by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var missing by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var unsupported by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var format by rememberSaveable { mutableStateOf("") }
    var sourceNote by rememberSaveable { mutableStateOf("") }
    var editIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmApply by rememberSaveable { mutableStateOf(false) }
    var aiScope by rememberSaveable { mutableStateOf(false) }
    var pendingImage by remember { mutableStateOf<AiWireImage?>(null) }
    var selectedImageUri by rememberSaveable { mutableStateOf<String?>(null) }
    var imageName by rememberSaveable { mutableStateOf("") }
    var canUndo by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    val aiBusy by vm.aiTimetableBusy.collectAsState()
    LaunchedEffect(selectedImageUri) {
        if (pendingImage == null) selectedImageUri?.let { raw ->
            runCatching { readTimetableImage(context, raw.toUri()) }
                .onSuccess { pendingImage = it }
                .onFailure { error = "无法恢复所选图片，请重新选择；已有课表候选未改变" }
        }
    }
    val semesterDate = runCatching { LocalDate.parse(semester) }.getOrNull()
    val preview = remember(courses, semester, s.courses) {
        semesterDate?.let { s.previewTimetable(courses, it, periods) }
    }
    val fingerprint = remember(s.courses, s.profile.semesterStart) { s.timetableFingerprint() }

    LaunchedEffect(Unit) { canUndo = runCatching { vm.repo.hasTimetableUndo() }.getOrDefault(false) }

    fun applyParsed(parsed: TimetableParse) {
        if (parsed.courses.isEmpty()) {
            error = (parsed.missing.firstOrNull() ?: "没有解析出课程") + "；已有候选未改变"
            return
        }
        courses = parsed.courses
        warnings = parsed.warnings
        missing = parsed.missing
        unsupported = parsed.unsupported
        format = parsed.format
        error = ""
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)!!.use { input ->
                    val buffer = ByteArray(4 * 1024 * 1024 + 1)
                    var read = 0
                    while (read < buffer.size) {
                        val n = input.read(buffer, read, buffer.size - read)
                        if (n <= 0) break
                        read += n
                    }
                    require(read <= 4 * 1024 * 1024) { "文件超过 4MB，请只导入当前学期的课表" }
                    buffer.copyOf(read)
                }
                val content = bytes.toString(Charsets.UTF_8)
                require(content.isNotBlank()) { "文件是空的或不是文本课表" }
                text = content
                sourceNote = "已读取文件，未上传"
                val parsed = TimetableParser.parse(content, semesterDate ?: LocalDate.now(), periods)
                applyParsed(parsed)
            }.onFailure { error = it.message ?: "无法读取这个文件" }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { readTimetableImage(context, uri) }.onSuccess { image ->
                    pendingImage = image
                    selectedImageUri = uri.toString()
                    imageName = uri.lastPathSegment ?: "课表截图"
                    error = ""
                    sourceNote = "已选一张课表截图；只有你点“发送识别”才会联网"
                }.onFailure { error = (it.message ?: "无法读取图片") + "；原有图片和候选未改变" }
            }
        }
    }

    PagePortal("plan/import",close) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    EntryBackButton(close)
                    Column(Modifier.weight(1f)) {
                        Text("导入课表", style = MaterialTheme.typography.headlineSmall)
                        Text("先识别、再校正、最后确认；确认前不会改现有计划。", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("学期第1周周一 YYYY-MM-DD", semester, { semester = it })
                    Text("首批支持：.ics 日历（每周/隔周重复）、每行一门的中文文本；不支持直接识别任意教务系统网页或图片里的所有小字。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        text, { text = it }, Modifier.fillMaxWidth(), minLines = 5,
                        label = { Text("粘贴课表文字或 ICS 内容") },
                        supportingText = { Text("示例：高等数学 周一 第1-2节 1-16周；英语 周三 08:00-09:40 双周") }
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button({
                            val date = semesterDate ?: run { error = "学期第1周日期格式无效"; return@Button }
                            val fixed = applyCorrections(text, s.corrections())
                            applyParsed(TimetableParser.parse(fixed.text, date, periods))
                            sourceNote = "本地解析，不联网" + if (fixed.applied.isEmpty()) "" else " · 纠错词典替换 ${fixed.applied.size} 处"
                        }) { Text("本地解析") }
                        OutlinedButton({ filePicker.launch("*/*") }) { Text("选 .ics/文本文件") }
                        OutlinedButton({ imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("选课表截图") }
                        OutlinedButton({
                            if (!vm.hasAiKey()) { error = "还没有配置本机 DeepSeek 密钥；可先用本地解析或 ICS" }
                            else if (text.isBlank() && pendingImage == null) error = "先粘贴文字或选择一张截图"
                            else { error = ""; aiScope = true }
                        }, enabled = !aiBusy) { Text(if (aiBusy) "识别中…" else "AI 提取") }
                    }
                    if (pendingImage != null) Text("已选截图：$imageName（${pendingImage!!.size / 1024} KB，仅在你确认后发送）", style = MaterialTheme.typography.bodySmall)
                    if (sourceNote.isNotBlank()) Text(sourceNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    if (missing.isNotEmpty()) missing.forEach { Text("待确认：$it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (unsupported.isNotEmpty()) unsupported.forEach { Text("暂不支持：$it", style = MaterialTheme.typography.bodySmall) }
                    if (warnings.isNotEmpty()) warnings.take(8).forEach { Text("提示：$it", style = MaterialTheme.typography.bodySmall) }
                    if (courses.isNotEmpty()) {
                        Text("识别结果（$format · ${courses.size} 条）· 点一条可校正", style = MaterialTheme.typography.titleMedium)
                        courses.forEachIndexed { index, course ->
                            SurfaceCard(Modifier.clickableRow { editIndex = index }) {
                                Row(Modifier.fillMaxWidth()) {
                                    Column(Modifier.weight(1f)) {
                                        Text(course.name, style = MaterialTheme.typography.titleMedium)
                                        Text(course.label() + if (course.location.isNotBlank()) " · ${course.location}" else "", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text("校正", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        TextButton({ courses = emptyList(); warnings = emptyList(); missing = emptyList() }) { Text("清空识别结果") }
                    }
                    preview?.let { p ->
                        SurfaceCard {
                            Text("应用前预览", style = MaterialTheme.typography.titleMedium)
                            Text(p.summary(), style = MaterialTheme.typography.bodySmall)
                            if (semesterDate?.dayOfWeek?.value != 1) Text("学期第1周必须从星期一开始。", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button({ confirmApply = true }, enabled = preview?.canApply == true && courses.isNotEmpty()) { Text("确认并应用课表") }
                        if (canUndo) OutlinedButton({ vm.undoTimetable { err -> if (err == null) canUndo = false } }) { Text("撤回上次导入") }
                    }
                    Text("应用后只重排未来未开始的安排；已完成、进行中、笔记、照片、计时和历史作答都保留。放不下的内容仍在内部保留，不展示为欠账。", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
    editIndex?.let { index ->
        courses.getOrNull(index)?.let { course ->
            CourseFixDialog(course, onDismiss = { editIndex = null },entryIndex=index) { fixed ->
                courses = courses.toMutableList().also { it[index] = fixed }
                editIndex = null
            }
        }
    }
    if (aiScope) {
        val imageCount = if (pendingImage != null) 1 else 0
        AlertDialog(
            onDismissRequest = { aiScope = false },
            title = { Text("发送前确认") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("服务：DeepSeek · https://api.deepseek.com · ${AiWire.DEFAULT_MODEL}", style = MaterialTheme.typography.bodySmall)
                    Text("将发送：${if (text.isNotBlank()) "粘贴的课表文字（${text.length} 字）" else ""}${if (text.isNotBlank() && imageCount > 0) "和" else ""}${if (imageCount > 0) "1 张你选的课表截图" else ""}。")
                    Text("图片和文字会发送给 DeepSeek，可能产生费用；图片单张不超过 30MiB。", style = MaterialTheme.typography.bodySmall)
                    Text("AI 只提取候选课程，应用前仍要经过本地冲突和周次校验。超时或结果未知时不会自动重发。", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton({
                    aiScope = false
                    val fixed = applyCorrections(text, s.corrections())
                    vm.aiExtractTimetable(fixed.text, pendingImage, semester, periods) { result ->
                        when (result) {
                            is AiTimetableResult.Success -> {
                                applyParsed(result.parse)
                                if (result.parse.courses.isNotEmpty()) sourceNote = "AI 提取完成，请逐条校正" + if (fixed.applied.isEmpty()) "" else " · 词典替换 ${fixed.applied.size} 处"
                            }
                            is AiTimetableResult.Failure -> error = result.message
                        }
                    }
                }) { Text("发送识别") }
            },
            dismissButton = { TextButton({ aiScope = false }) { Text("取消") } }
        )
    }
    if (confirmApply) {
        val p = preview
        AlertDialog(
            onDismissRequest = { confirmApply = false },
            title = { Text("应用这份课表？") },
            text = { Text((p?.summary() ?: "") + "\n\n会替换旧的个人/导入课程，其他手动安排保留；确认后可从本页撤回。") },
            confirmButton = {
                TextButton({
                    val date = semesterDate
                    if (date == null || p == null) { error = "请先解析出课程并检查学期日期"; confirmApply = false; return@TextButton }
                    vm.applyTimetable(courses, semester, fingerprint) { err ->
                        if (err == null) { canUndo = true; confirmApply = false; close() } else error = err
                    }
                }) { Text("确认应用") }
            },
            dismissButton = { TextButton({ confirmApply = false }) { Text("再看看") } }
        )
    }
}

private suspend fun readTimetableImage(context: android.content.Context, uri: Uri): AiWireImage = withContext(Dispatchers.IO) {
    val bytes = requireNotNull(context.contentResolver.openInputStream(uri)) { "无法读取图片，请重新选择" }.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            require(total <= AiWire.MAX_IMAGE_BYTES) { "图片超过发送上限，请缩小后重试" }
            out.write(buffer, 0, n)
        }
        out.toByteArray()
    }
    val mime = requireNotNull(AiWire.detectImageMime(bytes)) { "图片格式不支持，请选择 JPEG、PNG、WebP 或 GIF" }
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "图片无法解码，请重新选择" }
    require(maxOf(bounds.outWidth, bounds.outHeight) <= 8192) { "图片边长超过 8192 像素，请缩小后重试" }
    AiWireImage(mime, bytes)
}

private fun Modifier.clickableRow(block: () -> Unit): Modifier = this.clickable(onClick = block)
@Composable
fun CourseFixDialog(course: ParsedCourse, onDismiss: () -> Unit,entryIndex:Int=-1, onSave: (ParsedCourse) -> Unit) {
    PagePortal("plan/course-fix?args="+entryArgs(CourseFixArgs(entryIndex,course)),onDismiss) {
    var name by rememberSaveable { mutableStateOf(course.name) }
    var day by rememberSaveable { mutableStateOf(course.dayOfWeek.toString()) }
    var start by rememberSaveable { mutableStateOf(clock(course.startMinute)) }
    var end by rememberSaveable { mutableStateOf(clock(course.endMinute)) }
    var first by rememberSaveable { mutableStateOf(course.firstWeek.toString()) }
    var last by rememberSaveable { mutableStateOf(course.lastWeek.toString()) }
    var parity by rememberSaveable { mutableIntStateOf(course.parity) }
    var location by rememberSaveable { mutableStateOf(course.location) }
    var error by rememberSaveable { mutableStateOf("") }
    EntryForm(
        onDismissRequest = onDismiss,
        title = { Text("校正这一条") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("课程名", name, { name = it })
                Field("星期 1–7", day, { day = it }, numeric = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("开始 HH:mm", start, { start = it }, Modifier.weight(1f))
                    Field("结束 HH:mm", end, { end = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("开始周", first, { first = it }, Modifier.weight(1f), numeric = true)
                    Field("结束周", last, { last = it }, Modifier.weight(1f), numeric = true)
                }
                Choice("单双周", listOf("每周", "单周", "双周"), parity, { parity = it })
                Field("地点（可留空）", location, { location = it })
                Text("只改这一条；未确认前不会写入课表。", style = MaterialTheme.typography.bodySmall)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                val dayValue = day.toIntOrNull()
                val startValue = runCatching { parseClock(start) }.getOrNull()
                val endValue = runCatching { parseClock(end) }.getOrNull()
                val firstValue = first.toIntOrNull()
                val lastValue = last.toIntOrNull()
                if (name.isBlank() || dayValue !in 1..7 || startValue == null || endValue == null || startValue >= endValue ||
                    firstValue == null || lastValue == null || lastValue < firstValue
                ) { error = "请检查名称、星期、时间和周次"; return@TextButton }
                onSave(course.copy(name = name.trim(), dayOfWeek = dayValue!!, startMinute = startValue, endMinute = endValue, firstWeek = firstValue, lastWeek = lastValue, parity = parity, location = location))
            }) { Text("保存这一条") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } }
    )
    }
}
