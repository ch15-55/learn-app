package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class PaperRevisitTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private fun batch(entries: List<PaperResultEntry>) = PaperResultBatch("b1", "t1", "n1", "2026-10-19", "张宇", "数列极限", entries)
    private fun meta(id: String, batchId: String, number: Int) =
        WrongMeta(id, "t1", "n1", "纸书第${number}题", "第${number}题", paperBatchId = batchId, paperNumber = number)
    private fun wrong(id: String) = WrongQuestion(id, "t1", "n1", null, "待确认", "纸书", "", "2026-10-20", false)

    @Test fun `only wrong guessed and unsure numbers need revisit`() {
        val b = batch(listOf(
            PaperResultEntry(1, "对"), PaperResultEntry(2, "错"), PaperResultEntry(3, "蒙对"),
            PaperResultEntry(4, "不会"), PaperResultEntry(2, "错")
        ))
        assertEquals(listOf(2, 3, 4), b.revisitNumbers())
    }

    @Test fun `paper wrongs are matched by batch id and number`() {
        val b = batch(listOf(PaperResultEntry(2, "错"), PaperResultEntry(3, "蒙对")))
        val s = StudySnapshot(
            wrong = listOf(wrong("w1"), wrong("w2"), wrong("w3")),
            versions = listOf(
                rec("wrong-meta:w1", meta("w1", "b1", 2)),
                rec("wrong-meta:w2", meta("w2", "b1", 3)),
                rec("wrong-meta:w3", meta("w3", "b1", 1))
            )
        )
        assertEquals(setOf("w1", "w2"), s.paperWrongs(b).map { it.id }.toSet())
    }

    @Test fun `paper idempotency key is stable`() {
        assertEquals("b1#2", paperWrongKey("b1", 2))
        assertNotEquals(paperWrongKey("b1", 2), paperWrongKey("b1", 3))
    }

    @Test fun `all paper batches are returned newest first`() {
        val older = batch(listOf(PaperResultEntry(1, "错"))).copy(id = "old", createdAt = 1)
        val newer = batch(listOf(PaperResultEntry(2, "错"))).copy(id = "new", createdAt = 2)
        val s = StudySnapshot(versions = listOf(rec("paper-results:t1", listOf(older, newer))))
        assertEquals(listOf("new", "old"), s.allPaperBatches().map { it.id })
    }
}
