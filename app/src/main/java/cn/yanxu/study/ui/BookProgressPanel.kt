package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.OwnedBooks
import cn.yanxu.study.engine.tocLocate
import cn.yanxu.study.engine.tocPageLabel

@Composable fun BookProgressPanel(vm:StudyViewModel,s:StudySnapshot,node:SyllabusNode) {
    val saved=s.progress(node.id)
    val count=OwnedBooks.sectionCount(node.id)
    val sectionName=OwnedBooks.location(node.id,saved.sectionIndex+1)
    val tocEntry=s.tocLocate(saved.book.ifBlank{node.resource},node.title)
    var calibrationOpen by rememberSaveable(node.id){mutableStateOf(false)}
    var book by rememberSaveable(node.id,saved.book){mutableStateOf(saved.book)}
    var edition by rememberSaveable(node.id,saved.edition){mutableStateOf(saved.edition)}
    var locator by rememberSaveable(node.id,saved.locator){mutableStateOf(saved.locator)}
    var exercise by rememberSaveable(node.id,saved.nextExercise){mutableStateOf(saved.nextExercise)}
    // 勾选绑定当前已保存的小节。推进后小节号变化，勾选回到未完成，避免第二次保存把下一节也标完成。
    var finished by rememberSaveable(node.id,saved.sectionIndex){mutableStateOf(false)}
    var vocabulary by rememberSaveable(node.id,saved.vocabulary){mutableStateOf(saved.vocabulary)}
    var passage by rememberSaveable(node.id,saved.passage){mutableStateOf(saved.passage)}
    DetailDisclosure("我的书签 · 接着读的位置") {
        TextButton({calibrationOpen=true}){Text("校准已学起点")}
        Text(if(saved.sectionIndex>=count)"这个知识点的小节都已记完。再保存只更新页码和下一题。"
            else "当前小节：${sectionName ?: "第${saved.sectionIndex+1}节"}。只有勾选「本小节已完成」并保存，才会进入下一节。",
            style=MaterialTheme.typography.bodySmall)
        tocEntry?.let{Text("目录定位：${it.chapter} ${it.title} · ${tocPageLabel(it)}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)}
        saved.archivedSections().lastOrNull()?.let { Text("上一小节的位置已归档，不会写成当前小节的确认进度。",style=MaterialTheme.typography.bodySmall) }
        Field("接着读的位置：章节 / 页码 / 段句",locator,{locator=it})
        Field("下次从第几题开始",exercise,{exercise=it},numeric=true)
        Row(Modifier.fillMaxWidth().toggleable(value=finished,role=Role.Checkbox,onValueChange={finished=it}),verticalAlignment=Alignment.CenterVertically){
            Checkbox(finished,null)
            Text(if(saved.sectionIndex>=count)"保持整个知识点已完成" else "本小节内容和对应练习已完成")
        }
        DetailDisclosure("书名、版本和英语材料") {
            Field("书名（留空沿用任务材料）",book,{book=it})
            Field("版本 / 真题年份与篇号",edition,{edition=it})
            if(node.subjectId=="english") {
                Text("已记录实际词汇${s.record<List<String>>("vocabulary-history").orEmpty().size}词 · 当前知识点完成${saved.completedUnits}小步；不等于整本词书或考纲词汇已掌握。",style=MaterialTheme.typography.bodySmall)
                Field("本次实际词汇，至少5行，格式 word=语境义",vocabulary,{vocabulary=it},single=false)
                Field("本次精读原句（可手动摘录）",passage,{passage=it},single=false)
                Text(if(node.id=="english-129")"词汇补测会使用这里的词表与语境义；阅读补测不读取这里的摘录。先保存，再进入测验。"
                    else "这里的词句只用于词汇复习；阅读小测是自编能力补测，不使用所录原句，也不冒充黄皮书原题。先保存，再进入测验。")
            }
        }
        TextButton({vm.act(null){ saveBookmark(vm,s,node,saved,count,finished,book,edition,locator,exercise,vocabulary,passage) }}){Text("保存书签")}
    }
    if(calibrationOpen)StartCalibrationDialog(vm,s,node){calibrationOpen=false}
}

/**
 * W01：书签保存逻辑抽成共用函数，内嵌面板与独立对话框走同一条路径，
 * 避免两处规则漂移。
 */
private suspend fun saveBookmark(
    vm: StudyViewModel, s: StudySnapshot, node: SyllabusNode,
    saved: BookProgress, count: Int, finished: Boolean,
    book: String, edition: String, locator: String, exercise: String,
    vocabulary: String, passage: String
) {
    require(locator.isNotBlank()) { "请填写下次接着读的位置" }
    require(nextExerciseError(exercise) == null) { nextExerciseError(exercise) ?: "下一题请填写正整数" }
    val progress = saved.commitSection(saved.sectionIndex, finished, count, book, edition, locator, exercise.trim(), vocabulary, passage)
    if (node.subjectId == "english" && vocabulary.isNotBlank()) require(progress.wordPairs().size >= 5) { "请至少填写5组不重复的词和语境义" }
    vm.repo.putRecord("book-progress:${node.id}", progress)
    if (node.subjectId == "english") vm.repo.putRecord("book-cursor:english", progress)
    val today = java.time.LocalDate.now().toString()
    val current = vm.repo.snapshot().tasks.filter { it.nodeId == node.id && !it.finished() && it.date <= today }
    vm.repo.bindScheduledQuizzes(current)
    vm.repo.plan(java.time.LocalDate.now().plusDays(1), recalculate = true)
    val snap = vm.repo.snapshot()
    vm.message.value = bookmarkNotice(node.id, node.subjectId, progress.wordPairs().size, current) { taskQuiz(snap, it).questions.size }
}

/**
 * W01：从"卡住了"对话框直达的书签编辑对话框。
 * 任务页的书签区默认折叠，滚动过去用户看不到内容；这里给一个真正可见的入口，
 * 保存走与内嵌面板完全相同的规则（见 saveBookmark）。
 */
@Composable
fun TaskBookmarkDialog(vm: StudyViewModel, s: StudySnapshot, node: SyllabusNode, close: () -> Unit) {
    val saved = s.progress(node.id)
    val count = OwnedBooks.sectionCount(node.id)
    val sectionName = OwnedBooks.location(node.id, saved.sectionIndex + 1)
    val tocEntry = s.tocLocate(saved.book.ifBlank { node.resource }, node.title)
    var book by rememberSaveable(node.id, saved.book) { mutableStateOf(saved.book) }
    var edition by rememberSaveable(node.id, saved.edition) { mutableStateOf(saved.edition) }
    var locator by rememberSaveable(node.id, saved.locator) { mutableStateOf(saved.locator) }
    var exercise by rememberSaveable(node.id, saved.nextExercise) { mutableStateOf(saved.nextExercise) }
    var finished by rememberSaveable(node.id, saved.sectionIndex) { mutableStateOf(false) }
    var error by rememberSaveable(node.id) { mutableStateOf("") }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f).heightIn(max = 620.dp), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("我的书签 · 接着读的位置", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (saved.sectionIndex >= count) "这个知识点的小节都已记完。再保存只更新页码和下一题。"
                    else "当前小节：${sectionName ?: "第${saved.sectionIndex + 1}节"}。只有勾选「本小节已完成」并保存，才会进入下一节。",
                    style = MaterialTheme.typography.bodySmall
                )
                tocEntry?.let { Text("目录定位：${it.chapter} ${it.title} · ${tocPageLabel(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                Field("书名（留空沿用任务材料）", book, { book = it })
                Field("版本 / 真题年份与篇号", edition, { edition = it })
                Field("接着读的位置：章节 / 页码 / 段句", locator, { locator = it })
                Field("下次从第几题开始", exercise, { exercise = it }, numeric = true)
                Row(Modifier.fillMaxWidth().toggleable(value = finished, role = Role.Checkbox, onValueChange = { finished = it }), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(finished, null)
                    Text(if (saved.sectionIndex >= count) "保持整个知识点已完成" else "本小节内容和对应练习已完成")
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton({
                        vm.actResult({
                            saveBookmark(vm, s, node, saved, count, finished, book, edition, locator, exercise, "", "")
                        }) { err -> if (err == null) close() else error = err }
                    }) { Text("保存书签") }
                    TextButton(close) { Text("关闭") }
                }
            }
        }
    }
}
