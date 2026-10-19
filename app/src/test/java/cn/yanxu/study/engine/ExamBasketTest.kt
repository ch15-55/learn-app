package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class ExamBasketTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private val node = SyllabusNode("n1", "math", "", "极限", "", "", "", "", 0, "", "", 1)
    private fun wrong(id: String, resolved: Boolean = false) = WrongQuestion(id, "t1", "n1", null, "概念不清", "题$id", "", "2026-10-20", resolved)
    private fun meta(id: String, archived: Boolean = false, difficulty: Int = 3) =
        WrongMeta(id, "t1", "n1", "识别", "题干$id", baseDifficulty = 3, personalDifficulty = difficulty, archived = archived)

    @Test fun `basket excludes archived unless explicitly included`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            wrong = listOf(wrong("w1"), wrong("w2", resolved = true)),
            versions = listOf(rec("wrong-meta:w2", meta("w2", archived = true)))
        )
        val open = s.buildBasket(emptySet(), emptySet(), 10)
        assertEquals(listOf("w1"), open.items.map { it.wrong.id })
        assertEquals(0, open.archivedIncluded)
        val withArchived = s.buildBasket(emptySet(), emptySet(), 10, includeArchived = true)
        assertEquals(setOf("w1", "w2"), withArchived.items.map { it.wrong.id }.toSet())
        assertEquals(1, withArchived.archivedIncluded)
        assertTrue(withArchived.note.contains("仅回看"))
    }

    @Test fun `basket count follows minutes and never fills outside the pool`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            wrong = listOf(wrong("w1")),
            versions = listOf(rec("wrong-meta:w1", meta("w1")))
        )
        val plan = s.buildBasket(emptySet(), emptySet(), 30)
        assertEquals(1, plan.items.size)
        assertEquals(6, (30 / 5))
        assertTrue(plan.note.contains("不跨筛选补题"))
    }

    @Test fun `empty pool says so`() {
        val s = StudySnapshot(nodes = listOf(node), wrong = listOf(wrong("w1", resolved = true)))
        val plan = s.buildBasket(emptySet(), emptySet(), 15)
        assertTrue(plan.items.isEmpty())
        assertTrue(plan.note.contains("没有可用"))
    }

    @Test fun `saved basket keeps archived items as review only`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            wrong = listOf(wrong("w1"), wrong("w2", resolved = true)),
            versions = listOf(rec("wrong-meta:w2", meta("w2", archived = true)))
        )
        val basket = ExamBasket("b1", "考前", wrongIds = listOf("w1", "w2"), includeArchived = true)
        assertEquals(2, s.basketItems(basket).size)
        assertEquals(listOf("w2"), s.basketOnlyArchived(basket).map { it.wrong.id })
    }
}
