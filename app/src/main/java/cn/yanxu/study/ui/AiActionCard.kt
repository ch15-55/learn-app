package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yanxu.study.data.*

/**
 * 助手操作对应的实体类型。优先按 record.tool 推断；旧记录迁移后可能没有 tool，
 * 那时按 entityIds 是否命中已知领域做兜底。绝不把笔记/概念卡、错题、书签、课表
 * 之类的非任务实体导航到"打开任务"。
 */
internal enum class CardEntityType { Task, Note, Wrong, Bookmark, Timetable, Reminder, Backup, Other }

/**
 * F10 结果卡：先说结果，再给可展开的差异和撤回。
 * 预览类操作必须在这里确认；确认前没有任何业务数据被改动。
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun AiActionCard(
    vm: StudyViewModel,
    actionId: String,
    onOpenTask: (String) -> Unit = {},
    onOpenNote: (String) -> Unit = {},
    onOpenWrong: (String) -> Unit = {},
    onOpenBookmark: (String) -> Unit = {},
    onOpenTimetable: () -> Unit = {},
    onOpenReminder: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenHistory: () -> Unit = {}
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val record = s?.aiAction(actionId) ?: return
    var note by remember(actionId) { mutableStateOf("") }
    val statusText = when (record.status) {
        AiActionRecord.PENDING, AiActionRecord.RUNNING -> "正在执行…"
        AiActionRecord.PREVIEW -> "待确认 · 还没有改动数据"
        AiActionRecord.STALE -> "数据有变化 · 等待重新确认"
        AiActionRecord.DONE -> if (record.undoneAt > 0) "已撤回" else "已完成"
        AiActionRecord.FAILED -> "没有执行"
        AiActionRecord.CANCELLED -> "已取消"
        AiActionRecord.REVERTED -> "已撤回"
        else -> record.status
    }
    val failed = record.status == AiActionRecord.FAILED
    val entityType = remember(record.tool, record.entityIds.toString()) {
        detectEntityType(record, s)
    }
    val entityId = record.entityIds.firstOrNull().orEmpty()
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().testTag("ai-action:$actionId")
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("助手操作", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text(statusText, style = MaterialTheme.typography.labelSmall)
            }
            Text(record.summary, style = MaterialTheme.typography.bodyMedium)
            if (record.detail.isNotBlank() && record.status != AiActionRecord.DONE) {
                Text(record.detail.take(400), style = MaterialTheme.typography.bodySmall)
            }
            if (record.detail.isNotBlank()) {
                DetailDisclosure("查看具体差异与影响") {
                    Text(record.detail.take(4000), style = MaterialTheme.typography.bodySmall)
                    Text("操作编号 ${record.id.take(8)} · 来源：聊天助手 · 状态独立保存在本机", style = MaterialTheme.typography.labelSmall)
                }
            }
            // 按钮必须能换行：窄屏 + 大字号下「撤回 / 查看概念卡 / 操作记录」一行放不下，
            // 不换行的话最后一个按钮会被挤出屏幕右边，用户永远点不到。
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                when (record.status) {
                    AiActionRecord.PREVIEW, AiActionRecord.STALE -> {
                        Button({ vm.confirmAiAction(actionId) { note = it } }) { Text(if (record.status == AiActionRecord.STALE) "按最新差异确认" else "确认执行") }
                        TextButton({ vm.cancelAiAction(actionId) { note = it } }) { Text("取消") }
                    }
                    AiActionRecord.DONE -> {
                        if (record.undoneAt == 0L) {
                            val snapshot = s
                            if (snapshot != null && snapshot.canUndoAiAction(record)) {
                                TextButton({ vm.undoAiAction(actionId) { note = it } }) { Text("撤回") }
                            } else if (record.undoable && record.truncated) {
                                Text("撤回依据没有保存完整，不能撤回", style = MaterialTheme.typography.labelSmall)
                            } else {
                                Text("这次操作不支持撤回", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        EntityDirectButton(
                            type = entityType,
                            entityId = entityId,
                            onOpenTask = onOpenTask,
                            onOpenNote = onOpenNote,
                            onOpenWrong = onOpenWrong,
                            onOpenBookmark = onOpenBookmark,
                            onOpenTimetable = onOpenTimetable,
                            onOpenReminder = onOpenReminder,
                            onOpenBackup = onOpenBackup
                        )
                        // W02：批量操作要能逐项查看，不能只给第一个目标的入口。
                        if (record.entityIds.size > 1) {
                            var expanded by remember { mutableStateOf(false) }
                            TextButton({ expanded = !expanded }) {
                                Text(if (expanded) "收起 ${record.entityIds.size} 个目标" else "查看全部 ${record.entityIds.size} 个目标")
                            }
                            if (expanded) {
                                record.entityIds.forEach { id ->
                                    TextButton({
                                        when (entityType) {
                                            CardEntityType.Task -> onOpenTask(id)
                                            CardEntityType.Note -> onOpenNote(id)
                                            CardEntityType.Wrong -> onOpenWrong(id)
                                            CardEntityType.Bookmark -> onOpenBookmark(id)
                                            else -> Unit
                                        }
                                    }) { Text("打开：$id") }
                                }
                            }
                        }
                        TextButton(onOpenHistory) { Text("操作记录") }
                    }
                    else -> Unit
                }
                if (note.isNotBlank()) Text(note.take(120), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun EntityDirectButton(
    type: CardEntityType,
    entityId: String,
    onOpenTask: (String) -> Unit,
    onOpenNote: (String) -> Unit,
    onOpenWrong: (String) -> Unit,
    onOpenBookmark: (String) -> Unit,
    onOpenTimetable: () -> Unit,
    onOpenReminder: () -> Unit,
    onOpenBackup: () -> Unit
) {
    when (type) {
        CardEntityType.Task -> if (entityId.isNotBlank()) {
            TextButton({ onOpenTask(entityId) }) { Text("打开任务") }
        }
        CardEntityType.Note -> if (entityId.isNotBlank()) {
            TextButton({ onOpenNote(entityId) }) { Text("查看概念卡") }
        }
        CardEntityType.Wrong -> if (entityId.isNotBlank()) {
            TextButton({ onOpenWrong(entityId) }) { Text("查看错题") }
        }
        CardEntityType.Bookmark -> if (entityId.isNotBlank()) {
            TextButton({ onOpenBookmark(entityId) }) { Text("查看书签") }
        }
        CardEntityType.Timetable -> TextButton(onOpenTimetable) { Text("查看课表") }
        CardEntityType.Reminder -> TextButton(onOpenReminder) { Text("查看提醒设置") }
        CardEntityType.Backup -> TextButton(onOpenBackup) { Text("打开数据与备份") }
        CardEntityType.Other -> Unit
    }
}

/**
 * 识别 record 改动的真实实体类型。任务笔记修改的是任务本身（tasknotes.*），
 * 因此归到 Task 类别；notes.* 才是概念卡。两者绝对不能混淆。
 */
internal fun detectEntityType(record: AiActionRecord, snapshot: StudySnapshot?): CardEntityType {
    val tool = record.tool
    if (tool.isNotBlank()) {
        return when {
            tool.startsWith("data.") -> {
                val type = runCatching { com.google.gson.JsonParser.parseString(record.request).asJsonObject.getAsJsonObject("args").get("type").asString }.getOrNull()
                when (type) {
                    "wrongcontent" -> CardEntityType.Wrong
                    "difficulty" -> CardEntityType.Task
                    else -> CardEntityType.Other
                }
            }
            tool.startsWith("notes.") -> CardEntityType.Note
            tool.startsWith("tasknotes.") -> CardEntityType.Task
            tool.startsWith("wrong.") -> CardEntityType.Wrong
            tool.startsWith("bookmark.") -> CardEntityType.Bookmark
            tool.startsWith("timetable.") -> CardEntityType.Timetable
            tool.startsWith("reminders.") -> CardEntityType.Reminder
            tool.startsWith("backup.") -> CardEntityType.Backup
            tool.startsWith("task.") ||
                tool.startsWith("tasks.") ||
                tool.startsWith("paperresult.") ||
                tool.startsWith("score.") ||
                tool.startsWith("time.") -> CardEntityType.Task
            tool.startsWith("prefs.") ||
                tool.startsWith("undo.") -> CardEntityType.Other
            else -> fallbackByEntityIds(record.entityIds, snapshot)
        }
    }
    return fallbackByEntityIds(record.entityIds, snapshot)
}

internal fun fallbackByEntityIds(ids: List<String>, snapshot: StudySnapshot?): CardEntityType {
    val snap = snapshot ?: return CardEntityType.Other
    val id = ids.firstOrNull() ?: return CardEntityType.Other
    if (snap.tasks.any { it.id == id }) return CardEntityType.Task
    if (snap.conceptCards().any { it.id == id }) return CardEntityType.Note
    if (snap.wrong.any { it.id == id }) return CardEntityType.Wrong
    if (snap.courses.any { it.id == id }) return CardEntityType.Timetable
    return CardEntityType.Other
}
