package cn.yanxu.study.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import cn.yanxu.study.data.PassageRef
import cn.yanxu.study.data.SyllabusNode
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.clearEnglishScope
import cn.yanxu.study.data.passagesFromBookToc
import cn.yanxu.study.data.readingScope
import cn.yanxu.study.data.saveReadingScope
import cn.yanxu.study.data.saveVocabularyScope
import cn.yanxu.study.data.vocabularyScope
import cn.yanxu.study.engine.bookTocs

/**
 * 2.0.11：英语两条基础线的**范围确认**入口。
 *
 * 放在任务页的书签区里（用户本来就在这里记书名与版本），复用已有的
 * 教材目录索引作为篇目来源，不另造一套英语管理系统。
 *
 * 两件事分开：
 * - 「登记样例」只留下证据，范围仍按「待核实」处理；
 * - 「确认整本范围」才写入 complete + 确认时间，触发计划更新。
 * 确认范围**不代表已经背完/已掌握**，App 不写掌握、不写完成。
 */
@Composable
fun EnglishScopePanel(vm: StudyViewModel, s: StudySnapshot, node: SyllabusNode) {
    if (node.subjectId != "english") return
    if (node.id == "english-129") VocabularyScopeSection(vm, s) else ReadingScopeSection(vm, s)
}

@Composable
private fun VocabularyScopeSection(vm: StudyViewModel, s: StudySnapshot) {
    val scope = s.vocabularyScope()
    var book by rememberSaveable { mutableStateOf(scope?.book.orEmpty()) }
    var edition by rememberSaveable { mutableStateOf(scope?.edition.orEmpty()) }
    var words by rememberSaveable { mutableStateOf(scope?.totalWords?.toString().orEmpty()) }
    var units by rememberSaveable { mutableStateOf(scope?.unitCount?.toString().orEmpty()) }
    var sample by rememberSaveable { mutableStateOf(scope?.sampleWords?.joinToString("，").orEmpty()) }

    Text("词汇范围：${scope?.summary() ?: "还没有登记过词书范围"}", style = MaterialTheme.typography.bodySmall)
    Text(
        "这里只登记**词书的总量与单元划分**，不用逐词抄。词表首页只能证明样例，"+
            "不能证明整本词表完整；确认范围也不等于你已经背完这些词。",
        style = MaterialTheme.typography.bodySmall
    )
    Field("词书名", book, { book = it })
    Field("版次", edition, { edition = it })
    Field("词书总词数", words, { words = it }, numeric = true)
    Field("词书单元数（背诵批次）", units, { units = it }, numeric = true)
    Field("样例词（可选，逗号分隔）", sample, { sample = it })
    Row {
        TextButton({
            vm.act(null) {
                val text = vm.repo.saveVocabularyScope(
                    book = book, edition = edition,
                    totalWords = words.toIntOrNull() ?: 0,
                    unitCount = units.toIntOrNull() ?: 0,
                    sampleWords = sample.split("，", ",", "、").map { it.trim() }.filter { it.isNotBlank() },
                    source = "用户手填", confirmed = false, replan = false
                )
                vm.message.value = text
            }
        }) { Text("只登记样例（不确认整本）") }
        Button({
            vm.act(null) {
                val text = vm.repo.saveVocabularyScope(
                    book = book, edition = edition,
                    totalWords = words.toIntOrNull() ?: 0,
                    unitCount = units.toIntOrNull() ?: 0,
                    sampleWords = sample.split("，", ",", "、").map { it.trim() }.filter { it.isNotBlank() },
                    source = "用户手填", confirmed = true
                )
                vm.message.value = text
            }
        }) { Text("确认整本词表范围") }
    }
    if (scope != null) {
        TextButton({
            vm.act(null) { vm.message.value = vm.repo.clearEnglishScope("vocabulary") }
        }) { Text("撤回词汇范围确认") }
    }
}

@Composable
private fun ReadingScopeSection(vm: StudyViewModel, s: StudySnapshot) {
    val scope = s.readingScope()
    val tocs = s.bookTocs()
    var book by rememberSaveable { mutableStateOf(scope?.book ?: tocs.firstOrNull()?.book.orEmpty()) }
    var edition by rememberSaveable { mutableStateOf(scope?.edition ?: tocs.firstOrNull()?.edition.orEmpty()) }
    val passages = s.passagesFromBookToc(book, edition)

    Text("阅读篇目范围：${scope?.summary() ?: "还没有登记过篇目范围"}", style = MaterialTheme.typography.bodySmall)
    if (tocs.isEmpty()) {
        Text(
            "还没有任何教材目录。先到「学习 → 书架 → 教材目录索引」把这本真题册的目录拍或粘进来，" +
                "App 才会知道有哪些篇目、页码核实到哪一行。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
        )
        return
    }
    Text("目录里可用的书：", style = MaterialTheme.typography.labelLarge)
    Column {
        tocs.forEach { toc ->
            TextButton({
                book = toc.book; edition = toc.edition
            }) { Text("${toc.book}（${toc.edition}）· ${toc.entries.size} 条") }
        }
    }
    Text(
        if (passages.isEmpty()) "选中的书在目录里没有条目，换一本或先补录目录。"
        else "选中《$book》$edition：目录 ${passages.size} 条，其中页码已核实 ${passages.count { it.pageVerified == true }} 条。",
        style = MaterialTheme.typography.bodySmall
    )
    Row {
        TextButton({
            vm.act(null) {
                val text = vm.repo.saveReadingScope(
                    book = book, edition = edition, passages = passages,
                    source = "教材目录索引", confirmed = false, replan = false
                )
                vm.message.value = text
            }
        }) { Text("只登记篇目（不确认范围）") }
        Button({
            vm.act(null) {
                val text = vm.repo.saveReadingScope(
                    book = book, edition = edition, passages = passages,
                    source = "教材目录索引", confirmed = true
                )
                vm.message.value = text
            }
        }) { Text("确认篇目范围") }
    }
    if (scope != null) {
        TextButton({
            vm.act(null) { vm.message.value = vm.repo.clearEnglishScope("reading") }
        }) { Text("撤回篇目范围确认") }
    }
}

/** 供测试与其它入口复用：把已确认的篇目清单转成可读文字。 */
fun passageSummary(passages: List<PassageRef>): String =
    passages.joinToString("；") { it.identity() }
