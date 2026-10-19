package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class FormulaReferenceTest {
    @Test fun `search matches title and formula text`() {
        assertTrue(FormulaReference.search("极限").any { it.id == "limit-def" })
        assertTrue(FormulaReference.search("链式").any { it.id == "chain-rule" })
        assertTrue(FormulaReference.search("det").any { it.id == "invertible-matrix" })
        assertTrue(FormulaReference.search("不存在的关键词").isEmpty())
    }

    @Test fun `every entry states conditions boundary and source`() {
        FormulaReference.entries.forEach {
            assertTrue(it.id.isNotBlank())
            assertTrue(it.formula.isNotBlank())
            assertTrue(it.conditions.isNotBlank())
            assertTrue(it.boundary.isNotBlank())
            assertTrue(it.source.isNotBlank())
        }
    }

    @Test fun `entries do not claim specific textbook pages`() {
        FormulaReference.entries.forEach {
            assertFalse("不应伪造教材页码：${it.id}", Regex("第\\s*\\d+\\s*页|P\\d+").containsMatchIn(it.source))
            assertTrue(it.source.contains("未核对"))
        }
    }

    @Test fun `blank query returns the full set`() {
        assertEquals(FormulaReference.entries.size, FormulaReference.search("   ").size)
    }

    @Test fun `lookup records filter by task`() {
        val a = FormulaLookup("t1", "limit-def")
        val b = FormulaLookup("t2", "power-rule")
        val list = listOf(a, b)
        assertEquals(listOf(a), list.filter { it.taskId == "t1" })
    }
}
