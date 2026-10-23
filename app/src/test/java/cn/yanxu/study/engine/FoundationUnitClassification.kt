package cn.yanxu.study.engine

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * 2026-10-24：**基础单元统计的分类协议**。
 *
 * 旧口径用字符串粗筛「含 `#` 且不含 `#r2/#keep`」当作基础单元集合（见
 * [ScheduleBalanceWorkloadTest] 旧版 `foundationUnits`）。这个粗筛把
 * `weekend:<日期>#<序号>` 这类**周末拓展课的排课说明行**当成了基础单元——
 * 那不是单元，是一行「这一天某门课的第 N 节没排上」的说明（`ScopeRow.trackId = "周末拓展"`、
 * `nodeId` 为空），它带 `#` 所以被粗筛捞了进来。于是同一份输入出现两套口径：
 * 粗筛 308 个 / 缺 155，本协议 306 个 / 缺 153。
 *
 * 本协议按**真实轮次、主线学习线、单元身份**分类，并且**以投影台账
 * （[FoundationProjection.unitLedger]）为权威基础单元集合**：
 *
 * - 台账里的就是基础单元，按步序再分成**首步**与**续步**（续步是合法基础，不是二轮）；
 * - 台账外的每一行都**必须**被归到下面某个类别并报出原因，
 *   **认不出来的一律进 [FoundationUnitCategory.UNKNOWN]，不允许静默丢掉**——
 *   静默丢掉会让统计口径悄悄漂移，正是这次要修的那类问题；
 * - 同一 id 出现多次时，第一条按正常类别算，之后的记为 [FoundationUnitCategory.DUPLICATE]。
 *
 * 这里的分类**只决定「哪些算基础单元」**，不判学科内容，也不改排程算法。
 */
enum class FoundationUnitCategory(val label: String, val isFoundation: Boolean) {
    /** 基础首步：`<节点>#0`。 */
    FOUNDATION_FIRST("基础首步", true),

    /** 基础续步：`<节点>#0#N`（同一小节的后续步，仍属基础轮次）。 */
    FOUNDATION_CONTINUE("基础续步", true),

    /** 二轮单元：`<节点>#r2#<节>#<步>`。 */
    ROUND_TWO("二轮单元", false),

    /** 巩固单元：`<节点>#keep...`。 */
    KEEP("巩固单元", false),

    /** 周末拓展课的**实际内容单元**：`weekend-<课程>#<节>#<步>`。是真实内容，但属拓展课，不属考研基础。 */
    EXTENSION_CONTENT("周末拓展内容单元", false),

    /** 周末拓展课的**父节点/排课说明行**：`weekend:<日期>#<序号>`。**不是单元**，只是一行说明。 */
    EXTENSION_PARENT("周末拓展父节点/排课说明行", false),

    /** 其它非单元的排程说明行（容量审计、范围缺失、C++ 归并说明、学习日类型说明等）。 */
    PLANNING_NOTE("非单元的排程说明行", false),

    /** 重复身份：同一个 id 出现多次。 */
    DUPLICATE("重复身份", false),

    /** **认不出来**：分类器无法判定这一行是什么，必须报出来等人看。 */
    UNKNOWN("无法判定", false),
}

/** 单行的分类结果。 */
data class FoundationUnitClassification(
    val unitId: String,
    val trackId: String,
    val category: FoundationUnitCategory,
    val reason: String
)

/**
 * 一份投影的分类汇总。
 *
 * [rowsRead] 是读到的审计行数，[foundationExpected] 是权威基础单元集合的大小，
 * 两者不等是正常的——审计行里还包含二轮、说明行等非基础内容；
 * 但 [unknown] 与 [duplicates] 必须是空的，否则说明有行没被认出来。
 */
data class FoundationUnitClassificationReport(
    val rowsRead: Int,
    val foundationExpected: Int,
    val rows: List<FoundationUnitClassification>,
    val foundationUnits: List<String>,
    val unknown: List<String>,
    val duplicates: List<String>
) {
    fun count(category: FoundationUnitCategory): Int = rows.count { it.category == category }

    fun excludedCount(): Int = rows.count { !it.category.isFoundation }

    /** 机器可读明细：读取/期望/排除计数、各类计数与原因、未判定与重复身份。 */
    fun toJson(): JsonObject {
        val obj = JsonObject()
        obj.addProperty("rowsRead", rowsRead)
        obj.addProperty("foundationExpected", foundationExpected)
        obj.addProperty("foundationTotal", foundationUnits.size)
        obj.addProperty("foundationFirst", count(FoundationUnitCategory.FOUNDATION_FIRST))
        obj.addProperty("foundationContinue", count(FoundationUnitCategory.FOUNDATION_CONTINUE))
        obj.addProperty("excluded", excludedCount())
        obj.addProperty("unknownCount", unknown.size)
        obj.addProperty("duplicateCount", duplicates.size)
        val counts = JsonObject()
        FoundationUnitCategory.values().forEach { c -> counts.addProperty(c.name, count(c)) }
        obj.add("countsByCategory", counts)
        val excluded = JsonArray()
        rows.filter { !it.category.isFoundation }.forEach { r ->
            val o = JsonObject()
            o.addProperty("id", r.unitId)
            o.addProperty("trackId", r.trackId)
            o.addProperty("category", r.category.name)
            o.addProperty("reason", r.reason)
            excluded.add(o)
        }
        obj.add("excludedRows", excluded)
        val unknownArr = JsonArray()
        unknown.forEach { unknownArr.add(it) }
        obj.add("unknownIds", unknownArr)
        val dupArr = JsonArray()
        duplicates.forEach { dupArr.add(it) }
        obj.add("duplicateIds", dupArr)
        return obj
    }
}

/**
 * 基础单元分类器。
 *
 * 只用 [FoundationProjection.unitLedger] 给出的权威集合 + 审计行本身的信息，
 * 不做字符串猜测式的「像不像」判断；认不出来就是 [FoundationUnitCategory.UNKNOWN]。
 */
object FoundationUnitClassifier {
    /** 明确不是「单元」的说明行所属的学习线名。 */
    private val NON_UNIT_TRACKS = setOf("容量审计", "未归类", "cpp", "排程说明", "周末拓展")

    /**
     * 单元 id 的步序解析。
     *
     * - `<节点>#0` → 首步
     * - `<节点>#0#N` → 续步（N ≥ 1）
     * - `<节点>#r2#<i>#<s>` → 二轮
     * - `<节点>#keep...` → 巩固
     */
    private fun stepKind(unitId: String): String? {
        val hash = unitId.substringAfterLast('#', "")
        return when {
            unitId.contains("#r2") -> "r2"
            unitId.contains("#keep") -> "keep"
            hash.isEmpty() -> null
            hash == "0" -> "first"
            hash.toIntOrNull() != null -> "continue"
            else -> null
        }
    }

    /** 判断一个 id 是不是 `weekend-<课程>#<节>#<步>` 形式的周末拓展内容单元。 */
    private fun isExtensionContent(unitId: String): Boolean =
        unitId.startsWith("weekend-") && unitId.contains("#")

    /** 判断一个 id 是不是 `weekend:<日期>#<序号>` 形式的周末排课说明行。 */
    private fun isExtensionParent(unitId: String): Boolean =
        unitId.startsWith("weekend:") && unitId.contains("#")

    /**
     * 逐行分类。
     *
     * @param audit 投影的审计行（混合了基础单元、二轮单元与各种说明行）。
     * @param authoritativeFoundationIds 权威基础单元集合（投影台账里的 unitId）。
     */
    fun classify(
        audit: List<ScopeRow>,
        authoritativeFoundationIds: Set<String>
    ): FoundationUnitClassificationReport {
        val rows = audit.map { row ->
            val kind = stepKind(row.id)
            val category: FoundationUnitCategory
            val reason: String
            when {
                row.id in authoritativeFoundationIds -> {
                    category = when (kind) {
                        "first" -> FoundationUnitCategory.FOUNDATION_FIRST
                        "continue" -> FoundationUnitCategory.FOUNDATION_CONTINUE
                        else -> FoundationUnitCategory.UNKNOWN
                    }
                    reason = when (category) {
                        FoundationUnitCategory.FOUNDATION_FIRST ->
                            "权威基础单元集合内，步序为首步（${row.id.substringAfterLast('#')}）"
                        FoundationUnitCategory.FOUNDATION_CONTINUE ->
                            "权威基础单元集合内，同一小节的后续步（续步仍属基础轮次）"
                        else -> "在权威基础单元集合内，但步序形态认不出来：${row.id}"
                    }
                }
                kind == "r2" -> {
                    category = FoundationUnitCategory.ROUND_TWO
                    reason = "二轮单元，不计入基础缺卷"
                }
                kind == "keep" -> {
                    category = FoundationUnitCategory.KEEP
                    reason = "巩固单元，不计入基础缺卷"
                }
                isExtensionContent(row.id) -> {
                    category = FoundationUnitCategory.EXTENSION_CONTENT
                    reason = "周末拓展课的实际内容单元，属拓展课不属考研基础"
                }
                isExtensionParent(row.id) -> {
                    category = FoundationUnitCategory.EXTENSION_PARENT
                    reason = "周末拓展课的排课说明行（不是单元），不能当基础单元"
                }
                row.trackId in NON_UNIT_TRACKS || row.id.contains(":") -> {
                    category = FoundationUnitCategory.PLANNING_NOTE
                    reason = "非单元的排程说明行（学习线 ${row.trackId}），不计入基础缺卷"
                }
                else -> {
                    category = FoundationUnitCategory.UNKNOWN
                    reason = "既不在权威基础单元集合内，形态也认不出来，必须查清后才能统计"
                }
            }
            FoundationUnitClassification(row.id, row.trackId, category, reason)
        }

        // 同一 id 出现多次：第一条按正常类别算，之后的记为重复身份。
        val finalRows = rows.mapIndexed { index, r ->
            val dup = rows.take(index).any { it.unitId == r.unitId }
            if (dup && r.category != FoundationUnitCategory.UNKNOWN) {
                r.copy(
                    category = FoundationUnitCategory.DUPLICATE,
                    reason = "同一 id 在审计行里重复出现（第 ${index + 1} 次），不重复计入"
                )
            } else {
                r
            }
        }

        // 基础单元集合 = **权威集合本身**。审计行只是它的镜像：
        // 万一某个权威单元没在审计行里出现，那是**缺陷要报出来**，
        // 不能反过来把集合缩小——缩小会让缺卷数悄悄变小，正是这次要修的那类问题。
        val foundation = authoritativeFoundationIds.sorted()
        // 权威集合里没在审计行里作为基础行出现的单元，也要报出来（不能静默当成已覆盖）。
        val foundationRowIds = finalRows.filter { it.category.isFoundation }.map { it.unitId }.toSet()
        val missingFromAudit = authoritativeFoundationIds.filter { it !in foundationRowIds }.sorted()
        return FoundationUnitClassificationReport(
            rowsRead = finalRows.size,
            foundationExpected = authoritativeFoundationIds.size,
            rows = finalRows,
            foundationUnits = foundation,
            unknown = (finalRows.filter { it.category == FoundationUnitCategory.UNKNOWN }.map { it.unitId } + missingFromAudit).distinct().sorted(),
            duplicates = finalRows.filter { it.category == FoundationUnitCategory.DUPLICATE }.map { it.unitId }.distinct().sorted()
        )
    }
}
