package cn.yanxu.study.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.yanxu.study.data.*
import cn.yanxu.study.data.explanations
import cn.yanxu.study.engine.AiExplainResult
import cn.yanxu.study.engine.ExplainFeedback
import cn.yanxu.study.engine.statementFingerprint

/** C25：用户主动讲题；AI 只指出遗漏/跳跃，不写客观正确或掌握。 */
@Composable
fun ExplainDialog(vm: StudyViewModel, s: StudySnapshot, wrong: WrongQuestion, meta: WrongMeta, onClose: () -> Unit) {
    var text by rememberSaveable(wrong.id) { mutableStateOf("") }
    var feedback by remember(wrong.id) { mutableStateOf<ExplainFeedback?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val history = s.explanations(wrong.id).lastOrNull()
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("我来讲这道题") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("用自己的话简短说条件、方法和关键步骤。AI 只指出遗漏与推理跳跃，不给完整答案，也不把讲解记成客观正确或已掌握。", style = MaterialTheme.typography.bodySmall)
                Text(meta.statement.ifBlank { wrong.reason }.take(300), style = MaterialTheme.typography.bodySmall)
                Field("我的解释", text, { text = it; error = "" }, single = false)
                Button({
                    if (text.isBlank()) { error = "先写一两句再请 AI"; return@Button }
                    busy = true; error = ""
                    // 2026-11-02（A36）：请求发出后解释文本仍可编辑。
                    // 这里固定**发起时**的题干与解释，回调不再读当前编辑框，
                    // 旧反馈不会被绑到后来改写的解释上。
                    val statementAtRequest = meta.statement.ifBlank { wrong.reason }
                    val textAtRequest = text
                    // 2026-11-02（A36 复核）：请求发出时记下题面指纹。反馈落库前要比对，
                    // 题干改过、对象被换掉或删掉时，迟到的反馈不能写进库。
                    val fingerprintAtRequest = statementFingerprint(
                        statementAtRequest,
                        meta.roles(ImageRoles.ORIGINAL) + meta.roles(ImageRoles.CORRECTION),
                        meta.aiRevision
                    )
                    vm.explainWrong(statementAtRequest, textAtRequest) { result ->
                        when (result) {
                            is AiExplainResult.Success -> {
                                feedback = result.feedback
                                vm.saveExplanation(wrong.id, textAtRequest, result.content, true, fingerprintAtRequest)
                            }
                            is AiExplainResult.Failure -> {
                                error = result.message
                                vm.saveExplanation(wrong.id, textAtRequest, "", false, fingerprintAtRequest)
                            }
                        }
                        busy = false
                    }
                }, enabled = !busy) { Text(if (busy) "请 AI 看解释…" else "请 AI 指出遗漏") }
                feedback?.let { f ->
                    SurfaceCard {
                        if (f.unclear) Text("解释太短，AI 无法判断；先补一句条件或方法。", color = MaterialTheme.colorScheme.error)
                        if (f.strengths.isNotEmpty()) Text("讲清楚的部分：${f.strengths.joinToString("；")}", style = MaterialTheme.typography.bodySmall)
                        if (f.omissions.isNotEmpty()) Text("可能遗漏：${f.omissions.joinToString("；")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        if (f.jumps.isNotEmpty()) Text("推理跳跃：${f.jumps.joinToString("；")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        if (f.nextQuestion.isNotBlank()) Text("可以继续自问：${f.nextQuestion}", style = MaterialTheme.typography.bodySmall)
                        Text("反馈只作参考；不记客观正确、不写掌握，也不要求继续长输入。", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                history?.let {
                    Text("上次讲题：${it.explanation.take(80)}${if (it.explanation.length > 80) "…" else ""}", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = { TextButton({ if (!busy) onClose() }) { Text("关闭") } }
    )
}
