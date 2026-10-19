package cn.yanxu.study.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.VocabEntry
import cn.yanxu.study.engine.validateVocab
import cn.yanxu.study.engine.vocabEntries

/** C23：在真实阅读任务里收藏语境生词；复习时先看原句，再展开词义。 */
@Composable
fun VocabCaptureCard(vm: StudyViewModel, s: StudySnapshot, task: LearningTask, node: SyllabusNode) {
    var word by rememberSaveable(task.id) { mutableStateOf("") }
    var sentence by rememberSaveable(task.id) { mutableStateOf("") }
    var meaning by rememberSaveable(task.id) { mutableStateOf("") }
    var error by rememberSaveable(task.id) { mutableStateOf("") }
    val book = node.resource.substringBefore('：')
    val locator = s.progress(node.id).locator
    SurfaceCard {
        Text("英语语境生词", style = MaterialTheme.typography.titleMedium)
        Text("从你正在读的原句里收藏；不编黄皮书原文，也不脱离语境做方法题。", style = MaterialTheme.typography.bodySmall)
        Field("词 / 短语", word, { word = it; error = "" })
        OutlinedTextField(sentence, { sentence = it; error = "" }, Modifier.fillMaxWidth(), label = { Text("原句（从实际阅读中摘）") }, minLines = 2)
        Field("在这个句子里的意思", meaning, { meaning = it; error = "" })
        Text("来源：${book.ifBlank { "当前材料" }}${if (locator.isNotBlank()) " · $locator" else ""}", style = MaterialTheme.typography.labelSmall)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        TextButton({
            val problem = validateVocab(word, sentence, meaning)
            if (problem != null) { error = problem; return@TextButton }
            vm.act("已收藏到语境生词本") {
                vm.repo.addVocab(word, sentence, meaning, book, locator, task.id, node.id)
            }
            word = ""; sentence = ""; meaning = ""
        }) { Text("收藏这个词") }
    }
}

@Composable
fun VocabBookDialog(vm: StudyViewModel, s: StudySnapshot, close: () -> Unit) {
    val entries = s.vocabEntries()
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("语境生词本", style = MaterialTheme.typography.headlineSmall)
                        Text("先看原句，再展开词义；只收录你实际读到的句子。", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(close) { Text("关闭") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (entries.isEmpty()) {
                        Text("还没有收藏。打开英语阅读任务，在“英语语境生词”里添加。", style = MaterialTheme.typography.bodyMedium)
                    }
                    entries.forEach { entry -> VocabRow(vm, entry) }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun VocabRow(vm: StudyViewModel, entry: VocabEntry) {
    var revealed by rememberSaveable(entry.id) { mutableStateOf(false) }
    SurfaceCard {
        Text(entry.sentence, style = MaterialTheme.typography.bodyMedium)
        Text(entry.sourceBook.ifBlank { "来源未记" } + if (entry.sourceLocator.isNotBlank()) " · ${entry.sourceLocator}" else "", style = MaterialTheme.typography.labelSmall)
        if (revealed) {
            Text("词/短语：${entry.word}", style = MaterialTheme.typography.titleMedium)
            Text("此处词义：${entry.meaning}")
        } else {
            TextButton({ revealed = true }) { Text("先自己想，再展开词义") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (revealed) TextButton({ revealed = false }) { Text("收起") }
            TextButton({ vm.act("已从生词本删除") { vm.repo.deleteVocab(entry.id) } }) { Text("删除") }
        }
    }
}
