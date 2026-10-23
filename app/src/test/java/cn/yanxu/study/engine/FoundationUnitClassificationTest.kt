package cn.yanxu.study.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-10-24：基础单元统计**分类协议**的正反自测。
 *
 * 这个协议要顶替旧的字符串粗筛（「含 `#` 且不含 `#r2/#keep`」），
 * 而旧粗筛最典型的错误就是把周末拓展课的**排课说明行** `weekend:<日期>#<序号>`
 * 当成基础单元。所以自测必须覆盖：
 *
 * - 正例：真实基础首步、基础续步（续步**是**合法基础）、二轮、巩固、
 *   周末拓展**内容单元**、周末拓展**父节点/说明行**、其它说明行；
 * - 反例：重复身份、**无法判定**的形态（不许静默丢掉）。
 *
 * 每条反例都要能真的被分类器抓出来，不能只断言一个总数。
 */
class FoundationUnitClassificationTest {

    private fun row(id: String, trackId: String = "math", nodeId: String = "") =
        ScopeRow(id, trackId, nodeId, "标签", "暂未安排", "原因")

    private fun classify(vararg rows: ScopeRow, authoritative: Set<String>) =
        FoundationUnitClassifier.classify(rows.toList(), authoritative)

    // ---------------- 正例 ----------------

    @Test fun foundationFirstStepIsFoundation() {
        val r = classify(row("math-001#0", "math", "math-001"), authoritative = setOf("math-001#0"))
        assertEquals(FoundationUnitCategory.FOUNDATION_FIRST, r.rows[0].category)
        assertTrue(r.rows[0].category.isFoundation)
        assertEquals(listOf("math-001#0"), r.foundationUnits)
        assertEquals(1, r.foundationExpected)
        assertEquals(0, r.excludedCount())
    }

    @Test fun foundationContinuationStepIsStillFoundation() {
        // 「基础续」是同一小节的后续步，属基础轮次，不能当成二轮排除掉。
        val r = classify(
            row("math-001#0#1", "math", "math-001"),
            authoritative = setOf("math-001#0", "math-001#0#1")
        )
        assertEquals(FoundationUnitCategory.FOUNDATION_CONTINUE, r.rows[0].category)
        assertTrue(r.rows[0].category.isFoundation)
        assertEquals(2, r.foundationUnits.size)
    }

    @Test fun roundTwoAndKeepAreExcludedWithReason() {
        val r = classify(
            row("math-001#r2#0#0", "math", "math-001"),
            row("math-002#keep#1", "math", "math-002"),
            authoritative = emptySet()
        )
        assertEquals(FoundationUnitCategory.ROUND_TWO, r.rows[0].category)
        assertEquals(FoundationUnitCategory.KEEP, r.rows[1].category)
        assertEquals(2, r.excludedCount())
        assertTrue(r.rows[0].reason.contains("二轮"))
        assertTrue(r.rows[1].reason.contains("巩固"))
    }

    @Test fun weekendContentUnitIsExtensionNotFoundation() {
        // 周末拓展课的**实际内容单元**是真实内容，但属拓展课，不能算考研基础。
        val r = classify(row("weekend-freertos#0#0", "周末拓展", "weekend-freertos"), authoritative = emptySet())
        assertEquals(FoundationUnitCategory.EXTENSION_CONTENT, r.rows[0].category)
        assertEquals(1, r.excludedCount())
        assertTrue(r.rows[0].reason.contains("拓展课"))
    }

    @Test fun weekendParentNoteRowIsNotAUnit() {
        // 旧粗筛就是把这一行算成基础单元的（308/155 与 306/153 的差就在这里）。
        val r = classify(row("weekend:2026-10-31#0", "周末拓展"), authoritative = emptySet())
        assertEquals(FoundationUnitCategory.EXTENSION_PARENT, r.rows[0].category)
        assertEquals(0, r.foundationUnits.size)
        assertEquals(1, r.excludedCount())
        assertTrue(r.rows[0].reason.contains("不是单元"))
    }

    @Test fun otherPlanningNotesAreExcluded() {
        val r = classify(
            row("capacity:2026-10-22", "容量审计"),
            row("english-vocabulary:scope", "english-vocabulary"),
            row("cs-081:folded", "cpp"),
            row("daykind:0", "排程说明"),
            authoritative = emptySet()
        )
        r.rows.forEach { assertEquals(FoundationUnitCategory.PLANNING_NOTE, it.category) }
        assertEquals(4, r.excludedCount())
        assertEquals(0, r.unknown.size)
    }

    // ---------------- 反例 ----------------

    @Test fun duplicateIdentityIsReported() {
        val r = classify(
            row("math-001#0", "math", "math-001"),
            row("math-001#0", "math", "math-001"),
            authoritative = setOf("math-001#0")
        )
        assertEquals(FoundationUnitCategory.FOUNDATION_FIRST, r.rows[0].category)
        assertEquals(FoundationUnitCategory.DUPLICATE, r.rows[1].category)
        assertEquals(listOf("math-001#0"), r.duplicates)
        // 重复身份不得让基础单元数虚增。
        assertEquals(1, r.foundationUnits.size)
    }

    @Test fun unknownShapeIsNotSilentlyDropped() {
        // 既不在权威集合里，形态也认不出来：必须报出来，不能静默当成已覆盖。
        val r = classify(row("mystery-unit", "math"), authoritative = emptySet())
        assertEquals(FoundationUnitCategory.UNKNOWN, r.rows[0].category)
        assertEquals(listOf("mystery-unit"), r.unknown)
        assertEquals(1, r.unknown.size)
        assertTrue(r.rows[0].reason.contains("认不出来"))
    }

    @Test fun authoritativeUnitMissingFromAuditIsReported() {
        // 权威集合里的单元没在审计行里出现 → 报出来，不许当成已覆盖。
        val r = classify(row("math-002#0", "math"), authoritative = setOf("math-001#0", "math-002#0"))
        assertTrue(r.unknown.contains("math-001#0"))
        assertEquals(listOf("math-001#0", "math-002#0"), r.foundationUnits)
    }

    @Test fun authoritativeUnitWithUnparsableStepIsReported() {
        // 权威集合里，但步序形态认不出来 → 同样是 UNKNOWN，不许默默算成基础。
        val r = classify(row("math-003#x", "math"), authoritative = setOf("math-003#x"))
        assertEquals(FoundationUnitCategory.UNKNOWN, r.rows[0].category)
        assertEquals(listOf("math-003#x"), r.unknown)
        // 权威集合本身仍是基础单元集合（台账说了算），但它没被认成首步/续步，必须报出来。
        assertEquals(listOf("math-003#x"), r.foundationUnits)
        assertEquals(0, r.count(FoundationUnitCategory.FOUNDATION_FIRST))
        assertEquals(0, r.count(FoundationUnitCategory.FOUNDATION_CONTINUE))
    }

    @Test fun oldCoarseFilterWouldHaveMiscountedTheWeekendParent() {
        // 旧口径的粗筛：含 `#` 且不含 `#r2/#keep`。
        val old = listOf("math-001#0", "weekend:2026-10-31#0")
            .filter { it.contains("#") && !it.contains("#r2") && !it.contains("#keep") }
        assertEquals(2, old.size) // 旧口径：把排课说明行也算成了基础单元
        val r = classify(
            row("math-001#0", "math", "math-001"),
            row("weekend:2026-10-31#0", "周末拓展"),
            authoritative = setOf("math-001#0")
        )
        assertEquals(1, r.foundationUnits.size) // 新口径：只有真单元
        assertEquals(1, r.excludedCount())
        assertEquals(0, r.unknown.size)
    }

    @Test fun reportCarriesReadExpectedExcludedCounts() {
        val r = classify(
            row("math-001#0", "math", "math-001"),
            row("math-001#0#1", "math", "math-001"),
            row("weekend:2026-11-14#0", "周末拓展"),
            row("capacity:2026-10-22", "容量审计"),
            authoritative = setOf("math-001#0", "math-001#0#1")
        )
        assertEquals(4, r.rowsRead)
        assertEquals(2, r.foundationExpected)
        assertEquals(2, r.foundationUnits.size)
        assertEquals(2, r.excludedCount())
        assertEquals(1, r.count(FoundationUnitCategory.FOUNDATION_FIRST))
        assertEquals(1, r.count(FoundationUnitCategory.FOUNDATION_CONTINUE))
        val json = r.toJson()
        assertEquals(4, json.get("rowsRead").asInt)
        assertEquals(2, json.get("foundationExpected").asInt)
        assertEquals(2, json.get("foundationTotal").asInt)
        assertEquals(2, json.get("excluded").asInt)
        assertEquals(0, json.get("unknownCount").asInt)
        assertEquals(2, json.getAsJsonArray("excludedRows").size())
    }
}
