package cn.yanxu.study.engine

import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.progress

/**
 * R01：任务与教材学习单元的稳定关联。
 *
 * 全程计划任务（`h6:` 开头）自带「单元」声明，用申报的范围。
 * 默认计划任务（`r6:日期:节点:类型`）没有声明，这里按知识点、当前书签小节、
 * 任务类型和书目版本推导出唯一单元，供题卷匹配、范围指纹和缺卷原因共用。
 * 编号前缀只用来判断“是否已申报范围”，不靠字符串替换猜单元。
 */
data class TaskScope(
    val nodeId: String,
    val sectionIndex: Int,
    val stepIndex: Int,
    val round: String,
    val unitId: String,
    /** true 表示任务材料里写明了「单元」或任务号本身带单元，不是推导出来的。 */
    val declared: Boolean,
    /** 给人看的范围说明，用于缺卷原因和结果卡片。 */
    val label: String
)

object TaskScopes {
    const val BASE = "基础"
    const val ROUND2 = "二轮"
    const val KEEP = "二轮巩固"
    /** 2.0.10：二轮巩固内容单元的后缀，内容身份是 `<节点>#<小节>#keep`。 */
    const val KEEP_SUFFIX = "#keep"
    /** 旧版二轮巩固单元：把周次当成了内容范围，需要兼容解析。 */
    private val LEGACY_KEEP = Regex("^[a-z-]+#keep#\\d{4}-W\\d+$")

    /** 只读讲解、不先做本节习题的类型。题稿的 `#0` 步按这一类编写。 */
    private val readingKinds = setOf("理解", "回顾", "例题", "预习", "阅读", "精读", "概念")
    /** 明确进入二轮的训练类型。 */
    private val round2Kinds = setOf("提高", "真题", "模考")

    fun isReading(kind: String) = kind in readingKinds

    fun roundOf(task: LearningTask): String = when {
        task.kind == KEEP -> KEEP
        // 2026-11-04（deepseek-fix）：默认计划把二轮巩固块标成 kind=二轮，
        // 但内容单元仍是 `<节点>#<小节>#keep`；按声明单元统一轮次身份，
        // 让两种计划器对同一内容单元领到同一份二轮巩固卷。
        declaredUnit(task).endsWith(KEEP_SUFFIX) -> KEEP
        task.kind in round2Kinds || task.kind == ROUND2 -> ROUND2
        else -> BASE
    }

    /** 材料里申报的单元，或任务号本身携带的单元。没有则返回空串。 */
    fun declaredUnit(task: LearningTask): String {
        val written = FoundationHorizon.sourceField(task.customSource, "单元").trim()
        if (written.isNotBlank()) return written
        if (task.id.startsWith("h6:")) return task.id.removePrefix("h6:")
        return ""
    }

    /**
     * 解析单元编号：`节点#小节`、`节点#小节#步`、`节点#r2`、`节点#practice#n`、
     * `学习线#keep#年-周`。解析不出小节序号时返回 -1，但仍保留单元身份。
     */
    fun parseUnit(unit: String): ParsedUnit? {
        if (unit.isBlank()) return null
        val parts = unit.split('#')
        val node = parts.firstOrNull().orEmpty()
        if (node.isBlank()) return null
        val section = parts.getOrNull(1)?.toIntOrNull() ?: -1
        val step = parts.getOrNull(2)?.toIntOrNull() ?: if (section >= 0) 0 else -1
        return ParsedUnit(node, section, step)
    }

    data class ParsedUnit(val nodeId: String, val sectionIndex: Int, val stepIndex: Int)

    /** 申报范围：单元必须与任务知识点一致，否则不认这份声明。 */
    private fun declaredScope(task: LearningTask, unit: String): TaskScope? {
        val parsed = parseUnit(unit) ?: return null
        if (parsed.nodeId != task.nodeId) return null
        val round = roundOf(task)
        val label = when {
            unit.contains("#r2") -> "${task.nodeId} 二轮"
            unit.endsWith(KEEP_SUFFIX) -> "${task.nodeId} 第${parsed.sectionIndex + 1}节 · 二轮巩固"
            unit.contains("#keep#") -> "${task.nodeId} 二轮巩固"
            unit.contains("#practice#") -> "${task.nodeId} 词汇练习批次"
            unit.contains("#vocab#") -> "${task.nodeId} 第${parsed.stepIndex.coerceAtLeast(1)}批词"
            parsed.sectionIndex >= 0 && parsed.stepIndex > 0 -> "${task.nodeId} 第${parsed.sectionIndex + 1}节第${parsed.stepIndex + 1}步"
            parsed.sectionIndex >= 0 -> "${task.nodeId} 第${parsed.sectionIndex + 1}节"
            else -> unit
        }
        return TaskScope(task.nodeId, parsed.sectionIndex, parsed.stepIndex, round, unit, true, label)
    }

    /**
     * 2.0.10：旧版二轮巩固单元（`学习线#keep#年-周`）的兼容解析。
     *
     * 旧单元把周次当成了内容范围，解析不出小节与节点，所以这一类任务全部落「无范围」。
     * 这里按任务自身的节点和书签进度还原出具体范围，内容身份与新版一致，
     * 不删旧任务、不改旧完成记录。
     */
    private fun legacyKeepScope(s: StudySnapshot, task: LearningTask, unit: String): TaskScope? {
        if (!LEGACY_KEEP.matches(unit)) return null
        val node = s.nodes.firstOrNull { it.id == task.nodeId } ?: return null
        val total = OwnedBooks.sectionCount(node.id)
        val section = s.progress(node.id).sectionIndex.coerceIn(0, maxOf(0, total - 1))
        val content = FoundationHorizon.keepContentId(node.id, section)
        return TaskScope(node.id, section, 0, KEEP, content, true, "${node.title} · 二轮巩固")
    }

    /**
     * 解析任务对应的学习单元。默认计划按当前书签小节定位：
     * 只读类任务取本节第 1 步，练习类任务取本节第 2 步（本节只有一步时仍是第一步）。
     * 找不到知识点、自定义知识点、或书签已经超出本书章节时返回 null，不猜一个别的单元。
     */
    fun of(s: StudySnapshot, task: LearningTask): TaskScope? {
        val declared = declaredUnit(task)
        if (declared.isNotBlank()) {
            declaredScope(task, declared)?.let { return it }
            // 旧版二轮巩固单元按任务自身节点与书签进度还原范围，不让它继续挂在「无范围」上。
            legacyKeepScope(s, task, declared)?.let { return it }
            return null
        }
        val node = s.nodes.firstOrNull { it.id == task.nodeId } ?: return null
        if (node.id.startsWith("custom-")) return null
        val total = OwnedBooks.sectionCount(node.id)
        val progress = s.progress(node.id)
        val section = if (total <= 0) 0 else progress.sectionIndex.coerceIn(0, total - 1)
        val round = roundOf(task)
        if (round == ROUND2) {
            return TaskScope(node.id, -1, 0, ROUND2, "${node.id}#r2", false, "${node.title} 二轮")
        }
        if (round == KEEP) {
            return TaskScope(node.id, -1, 0, KEEP, "${node.id}#keep#derived", false, "${node.title} 二轮巩固")
        }
        val steps = FoundationHorizon.stepsOf(node, section)
        val step = if (isReading(task.kind) || steps <= 1) 0 else 1
        val unit = if (step <= 0) "${node.id}#$section" else "${node.id}#$section#$step"
        val sectionLabel = OwnedBooks.sections(node.id)?.getOrNull(section) ?: node.title
        val label = if (steps > 1) "「$sectionLabel」第${step + 1}/${steps}步" else "「$sectionLabel」"
        return TaskScope(node.id, section, step, BASE, unit, false, label)
    }
}
