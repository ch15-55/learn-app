package cn.yanxu.study.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import cn.yanxu.study.data.*
import cn.yanxu.study.guard.endExternalPicker
import cn.yanxu.study.guard.launchExternalPicker
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** C46：连续拍题队列。逐张本地保存，结束后手动分组归档；退出保留草稿，不自动 AI 上传。 */
@Composable
fun CaptureQueueDialog(vm: StudyViewModel, s: StudySnapshot, onClose: () -> Unit, onSaved: (List<String>) -> Unit) {
    PagePortal("wrong/capture-queue",onClose) {
    val context = LocalContext.current
    val candidates = remember(s.tasks) {
        s.tasks.filter { !it.finished() && it.status != "已延期" }
            .sortedWith(compareBy<LearningTask> { it.date }.thenBy { it.id }).take(12)
    }
    val draft = s.record<CaptureQueueDraft>("capture-queue-draft")
    var taskId by rememberSaveable { mutableStateOf(draft?.taskId?.ifBlank { null } ?: candidates.firstOrNull { it.date == LocalDate.now().toString() }?.id ?: candidates.firstOrNull()?.id.orEmpty()) }
    val task = candidates.find { it.id == taskId }
    val photos = remember { mutableStateListOf<QueuedPhoto>().apply { draft?.photos?.forEach { add(if (it.taskId.isBlank()) it.copy(taskId = draft.taskId) else it) } } }
    var note by rememberSaveable { mutableStateOf(draft?.note.orEmpty()) }
    var error by rememberSaveable { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<String?>(null) }

    fun nextGroup() = (photos.maxOfOrNull { it.group } ?: 0) + 1
    fun persist() {
        if (taskId.isNotBlank()) vm.persistCaptureDraft(CaptureQueueDraft(taskId, photos.toList(), note))
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        context.endExternalPicker()
        val text = photoUri ?: return@rememberLauncherForActivityResult
        val uri = text.toUri()
        if (success && taskId.isNotBlank()) {
            vm.attachRole(taskId, uri, ImageRoles.ORIGINAL, "连续拍题", false) { id, _ ->
                photos += QueuedPhoto(id, ImageRoles.ORIGINAL, nextGroup(), taskId); persist()
            }
        } else runCatching { context.contentResolver.delete(uri, null, null) }
        photoUri = null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        context.endExternalPicker()
        if (uri != null && taskId.isNotBlank()) {
            vm.attachRole(taskId, uri, ImageRoles.ORIGINAL, "连续拍题", false) { id, _ ->
                photos += QueuedPhoto(id, ImageRoles.ORIGINAL, nextGroup(), taskId); persist()
            }
        }
    }
    fun capture() {
        if (taskId.isBlank()) { error = "先选一道任务，题目会继承它的科目和书册"; return }
        val file = File(context.cacheDir, "queue-${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        photoUri = uri.toString()
        context.launchExternalPicker { camera.launch(uri) }
    }

    EntryForm(
        onDismissRequest = onClose,
        title = { Text("连续拍题") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("每拍一张先存本机；拍完再手动分组。多道题各成一组，同题多页/答案图可并到上一题。退出会保留草稿，不自动调用 AI。", style = MaterialTheme.typography.bodySmall)
                Text("归属任务", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    candidates.take(6).forEach { t ->
                        FilterChip(taskId == t.id, { taskId = t.id; persist() }, label = { Text(t.title.take(14)) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ capture() }) { Text("拍一张") }
                    OutlinedButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("从相册选") }
                    Text("${photos.size} 张", style = MaterialTheme.typography.labelMedium)
                }
                if (photos.isNotEmpty()) {
                    Text("分组与角色", style = MaterialTheme.typography.labelLarge)
                    photos.forEachIndexed { index, photo ->
                        SurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RoleThumb(vm, s, photo.imageId, "图 ${index + 1}", 100)
                                Column(Modifier.weight(1f)) {
                                    Text("第 ${photo.group} 题", style = MaterialTheme.typography.titleSmall)
                                    Text("归属：${s.tasks.find { it.id == photo.taskId }?.title ?: "未归属"}", style = MaterialTheme.typography.labelSmall)
                                    if (taskId.isNotBlank() && photo.taskId != taskId) TextButton({
                                        photos[index] = photo.copy(taskId = taskId); persist()
                                    }) { Text("改到当前任务") }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton({
                                            photos[index] = photo.copy(group = (photo.group - 1).coerceAtLeast(1)); persist()
                                        }) { Text("上一题") }
                                        TextButton({
                                            photos[index] = photo.copy(group = photo.group + 1); persist()
                                        }) { Text("下一题") }
                                    }
                                }
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(ImageRoles.ORIGINAL, ImageRoles.ANSWER, ImageRoles.CORRECTION).forEach { role ->
                                    FilterChip(photo.role == role, { photos[index] = photo.copy(role = role); persist() }, label = { Text(ImageRoles.label(role)) })
                                }
                            }
                            TextButton({
                                photos.removeAt(index); persist()
                            }) { Text("删除这张") }
                        }
                    }
                }
                Field("共同材料/跨页说明（可留空）", note, { note = it; persist() }, single = false)
                Text("每道题至少保留一张原题图；同一题的答案/另一页请归到同一组。归档后可在错题本逐题查看。", style = MaterialTheme.typography.labelSmall)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton({
                if (task == null || taskId.isBlank()) { error = "先选归属任务"; return@TextButton }
                if (photos.isEmpty()) { error = "先拍至少一张"; return@TextButton }
                if (photos.any { it.taskId.isBlank() }) { error = "有图片没有归属任务，先改到当前任务"; return@TextButton }
                val groups = photos.groupBy { it.taskId to it.group }
                    .entries.sortedWith(compareBy({ it.key.first }, { it.key.second }))
                    .map { (_, list) ->
                        if (list.none { it.role == ImageRoles.ORIGINAL }) { error = "每组至少一张原题图"; return@TextButton }
                        val task = s.tasks.find { it.id == list.first().taskId }
                        if (task == null) { error = "归属任务已不在今天的计划里"; return@TextButton }
                        CaptureGroup(task, list.map { ImageRole(it.imageId, it.role) })
                    }
                vm.saveCaptureQueueGroups(groups, note) { ids -> onSaved(ids) }
            }) { Text("归档 ${photos.map { it.group }.distinct().size} 题") }
        },
        dismissButton = { TextButton(onClose) { Text("先退出（保留草稿）") } }
    )
    }
}
