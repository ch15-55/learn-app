package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.FormulaLookup
import cn.yanxu.study.engine.formulaLookups

suspend fun Repository.recordFormulaLookup(taskId: String, formulaId: String) = db.withTransaction {
    val s = snapshot()
    val entry = FormulaLookup(taskId, formulaId)
    putRecord("formula-lookups", (s.formulaLookups() + entry).takeLast(200))
    appendOperation("formula-lookup", formulaId, "在任务 $taskId 中查看公式，记为辅助")
    recordActiveQuizAssistance("公式速查", taskId)
    Unit
}
