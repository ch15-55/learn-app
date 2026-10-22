package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class WrongBankTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))
    private val node = SyllabusNode("n1", "math", "", "极限", "第一章", "", "", "", 0, "高等数学", "", 1)
    private val node2 = SyllabusNode("n2", "cs", "", "Cache", "第三章", "", "", "", 0, "计组", "", 2)
    private fun wrong(id: String, nodeId: String = "n1", resolved: Boolean = false) =
        WrongQuestion(id, "t1", nodeId, null, "概念不清", "题干", "", "2026-10-20", resolved)
    private fun meta(id: String, nodeId: String = "n1", archived: Boolean = false, dispute: WrongDispute? = null, types: List<String> = listOf("概念不清")) =
        WrongMeta(id, "t1", nodeId, "识别", "求极限", errorTypes = types, baseDifficulty = 3, personalDifficulty = 5, archived = archived, disputed = dispute)
    private fun base(versions: List<StudyPlanVersion>) = StudySnapshot(
        nodes = listOf(node, node2), wrong = listOf(wrong("w1"), wrong("w2"), wrong("w3", resolved = true)), versions = versions
    )

    private fun event(id: String, day: String, correct: Boolean = true, hint: Boolean = false, source: String = "objective", at: Long = day.hashCode().toLong()) =
        WrongEvent(id, "w1", at, day, if (source == "self") WrongEvent.SELF_ATTEMPT else WrongEvent.ATTEMPT, correct,
            usedHint = hint, source = source, independence = if (source == "objective") 0 else 2)

    @Test fun `automatic pool always excludes archived and paused`() {
        val s = base(listOf(
            rec("wrong-meta:w1", meta("w1")),
            rec("wrong-meta:w2", meta("w2", dispute = WrongDispute("stem", "题干有误"))),
            rec("wrong-meta:w3", meta("w3", archived = true))
        ))
        val ids = s.wrongPool().map { it.wrong.id }
        assertEquals(listOf("w1"), ids)
        assertTrue(s.wrongPool(WrongFilter(status = "all"), includeArchived = false).none { it.wrong.id == "w3" })
        assertEquals(listOf("w3"), s.wrongPool(WrongFilter(status = "archived")).map { it.wrong.id })
        assertEquals(listOf("w2"), s.wrongPool(WrongFilter(status = "disputed")).map { it.wrong.id })
    }

    @Test fun `random pick never repeats or fills with archived`() {
        val s = base(listOf(rec("wrong-meta:w1", meta("w1")), rec("wrong-meta:w2", meta("w2")), rec("wrong-meta:w3", meta("w3", archived = true))))
        val pick = s.pickWrong(WrongFilter(), 5, seed = 7)
        assertEquals(2, pick.poolSize)
        assertEquals(2, pick.items.size)
        assertEquals(3, pick.shortfall)
        assertEquals(pick.items.map { it.wrong.id }.distinct().size, pick.items.size)
        assertTrue(pick.items.none { it.wrong.id == "w3" })
    }

    @Test fun `empty pool says so and adds nothing`() {
        val s = StudySnapshot(wrong = listOf(wrong("w1", resolved = true)))
        val pick = s.pickWrong(WrongFilter(), 5, 1)
        assertEquals(0, pick.poolSize)
        assertTrue(pick.items.isEmpty())
        assertTrue(pick.message.contains("不会用已会题"))
    }

    @Test fun `filters intersect dimensions and union inside one dimension`() {
        val s = StudySnapshot(
            nodes = listOf(node, node2),
            wrong = listOf(wrong("w1"), wrong("w2", nodeId = "n2")),
            versions = listOf(
                rec("wrong-meta:w1", meta("w1", types = listOf("概念不清"))),
                rec("wrong-meta:w2", meta("w2", nodeId = "n2", types = listOf("计算失误")))
            )
        )
        assertEquals(listOf("w1", "w2"), s.wrongPool(WrongFilter(subjectIds = setOf("math", "cs"))).map { it.wrong.id }.sorted())
        assertEquals(listOf("w1"), s.wrongPool(WrongFilter(subjectIds = setOf("math"), errorTypes = setOf("概念不清"))).map { it.wrong.id })
        assertTrue(s.wrongPool(WrongFilter(subjectIds = setOf("math"), errorTypes = setOf("计算失误"))).isEmpty())
        assertEquals(listOf("w2"), s.wrongPool(WrongFilter(personalDifficulty = setOf(5), subjectIds = setOf("cs"))).map { it.wrong.id })
    }

    @Test fun `unknown tags keep an untagged entry instead of disappearing`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            wrong = listOf(wrong("w1")),
            versions = listOf(rec("wrong-meta:w1", meta("w1").copy(errorTypes = emptyList(), baseDifficulty = 0, personalDifficulty = 0)))
        )
        assertEquals(listOf("w1"), s.wrongPool(WrongFilter(untaggedOnly = true)).map { it.wrong.id })
        assertEquals(listOf("w1"), s.wrongPool(WrongFilter()).map { it.wrong.id })
    }

    @Test fun `three effective correct answers on different days can archive only after confirmation`() {
        val meta = meta("w1")
        val events = listOf(event("e1", "2026-10-17"), event("e2", "2026-10-18"), event("e3", "2026-10-19"))
        val off = evaluateWrong(wrong("w1"), meta, events, WrongRuleSettings())
        assertFalse(off.eligible)
        assertTrue(off.reason.contains("未启用"))
        val on = evaluateWrong(wrong("w1"), meta, events, WrongRuleSettings(autoArchive = true, confirmedAt = 1))
        assertTrue(on.eligible)
        assertEquals(3, on.consecutive)
        assertTrue(archiveDecision(on, meta).archive)
    }

    @Test fun `hint and guess break the independent streak but incorrect answers reset`() {
        val rule = WrongRuleSettings(autoArchive = true, confirmedAt = 1, consecutive = 3)
        val meta = meta("w1")
        val hinted = listOf(event("e1", "2026-10-17"), event("e2", "2026-10-18", hint = true), event("e3", "2026-10-19"), event("e4", "2026-10-20"))
        val p1 = evaluateWrong(wrong("w1"), meta, hinted, rule)
        assertEquals(2, p1.consecutive)
        assertFalse(p1.eligible)
        val wrongAnswer = listOf(event("e1", "2026-10-17"), event("e2", "2026-10-18", correct = false), event("e3", "2026-10-19"))
        assertEquals(1, evaluateWrong(wrong("w1"), meta, wrongAnswer, rule).consecutive)
    }

    @Test fun `same day repeated answers do not satisfy distinct-day rule`() {
        val rule = WrongRuleSettings(autoArchive = true, confirmedAt = 1, consecutive = 3, distinctDays = true)
        val events = listOf(event("e1", "2026-10-19"), event("e2", "2026-10-19"), event("e3", "2026-10-19"))
        val p = evaluateWrong(wrong("w1"), meta("w1"), events, rule)
        assertEquals(3, p.consecutive)
        assertEquals(1, p.distinctDays)
        assertFalse(p.eligible)
        assertTrue(p.reason.contains("不同日期"))
    }

    @Test fun `three corrects across two dates do not archive`() {
        val rule = WrongRuleSettings(autoArchive = true, confirmedAt = 1, consecutive = 3, distinctDays = true)
        val twoDays = listOf(event("e1", "2026-10-17"), event("e2", "2026-10-18"), event("e3", "2026-10-18", at = 18))
        val p = evaluateWrong(wrong("w1"), meta("w1"), twoDays, rule)
        assertEquals(3, p.consecutive)
        assertEquals(2, p.distinctDays)
        assertFalse(p.eligible)
        val threeDays = listOf(event("e1", "2026-10-17"), event("e2", "2026-10-18"), event("e3", "2026-10-19", at = 19))
        assertTrue(evaluateWrong(wrong("w1"), meta("w1"), threeDays, rule).eligible)
    }

    @Test fun `self report counts only when the confirmed rule allows it`() {
        val events = listOf(event("e1", "2026-10-17", source = "self"), event("e2", "2026-10-18", source = "self"), event("e3", "2026-10-19", source = "self"))
        val strict = evaluateWrong(wrong("w1"), meta("w1"), events, WrongRuleSettings(autoArchive = true, confirmedAt = 1))
        assertEquals(0, strict.consecutive)
        val loose = evaluateWrong(wrong("w1"), meta("w1"), events, WrongRuleSettings(autoArchive = true, confirmedAt = 1, allowSelfReport = true))
        assertTrue(loose.eligible)
    }

    @Test fun `duplicate detection uses image hash and similar statement but never merges`() {
        val s = StudySnapshot(
            nodes = listOf(node),
            wrong = listOf(wrong("w1"), wrong("w2")),
            versions = listOf(
                rec("wrong-meta:w1", meta("w1").copy(statement = "求函数在x趋于0时的极限值", tags = listOf(ImageRole("i1", ImageRoles.ORIGINAL)))),
                rec("wrong-meta:w2", meta("w2").copy(statement = "求函数在 x 趋于 0 时的极限值")),
                rec("image-sha:i1", "abc")
            )
        )
        assertEquals(listOf("w1"), s.duplicateCandidates("n1", "求函数在x趋于0时的极限值", listOf("i1"), "w2").map { it.id })
        assertTrue(s.duplicateCandidates("n1", "完全不同的题目内容", emptyList(), "w1").isEmpty())
    }

    @Test fun `correction dictionary skips numbers and formula symbols`() {
        val entries = listOf(
            CorrectionEntry("c1", "高数十八讲", "高等数学十八讲"),
            CorrectionEntry("c2", "123", "456"),
            CorrectionEntry("c3", "x+y", "z")
        )
        val r = applyCorrections("打开高数十八讲，记下123和x+y", entries)
        assertEquals("打开高等数学十八讲，记下123和x+y", r.text)
        assertEquals(listOf("c1"), r.applied.map { it.id })
    }

    @Test fun `photo quality reports possible risks without blocking`() {
        val q = PhotoQualityCheck.assess(600, 800, 3.0, 30.0, 10.0, true)
        assertEquals("high", q.level)
        assertTrue(q.issues.any { it.contains("模糊") })
        assertTrue(PhotoQualityCheck.note.contains("不强制重拍"))
        assertEquals("ok", PhotoQualityCheck.assess(1600, 2000, 40.0, 120.0, 40.0, false).level)
    }

    @Test fun `archived item stays out even when filter is empty and data reloads`() {
        val s = base(listOf(rec("wrong-meta:w1", meta("w1").copy(archived = true))))
        repeat(3) { assertTrue(s.wrongPool(WrongFilter()).none { it.wrong.id == "w1" }) }
    }

    /**
     * N6 / I04：错题主筛选面板现在暴露 nodeIds 维度。同一筛选状态传给 wrongPool、
     * pickWrong、考前篮子都遵守，不会跨范围补题或用已会题凑数。
     */
    @Test fun `node ids filter selects only matching knowledge nodes`() {
        val s = StudySnapshot(
            nodes = listOf(node, node2),
            wrong = listOf(wrong("w1"), wrong("w2", nodeId = "n2")),
            versions = listOf(
                rec("wrong-meta:w1", meta("w1")),
                rec("wrong-meta:w2", meta("w2", nodeId = "n2"))
            )
        )
        assertEquals(listOf("w1"), s.wrongPool(WrongFilter(nodeIds = setOf("n1"))).map { it.wrong.id })
        assertEquals(listOf("w2"), s.wrongPool(WrongFilter(nodeIds = setOf("n2"))).map { it.wrong.id })
        assertEquals(listOf("w1", "w2"), s.wrongPool(WrongFilter(nodeIds = setOf("n1", "n2"))).map { it.wrong.id }.sorted())
        assertTrue(s.wrongPool(WrongFilter(nodeIds = setOf("n3"))).isEmpty())
    }

    /**
     * 错题本主筛选与考前篮子用同一 filter：随机复习在节点筛选后只取该节点下的题，
     * 不足时不跨节点补题，池子空了也要明确说没有。
     */
    @Test fun `pickWrong under node ids filter does not cross nodes and does not pad`() {
        val s = StudySnapshot(
            nodes = listOf(node, node2),
            wrong = listOf(wrong("w1"), wrong("w2", nodeId = "n2")),
            versions = listOf(
                rec("wrong-meta:w1", meta("w1")),
                rec("wrong-meta:w2", meta("w2", nodeId = "n2"))
            )
        )
        val onlyMath = s.pickWrong(WrongFilter(nodeIds = setOf("n1")), 5, seed = 1)
        assertEquals(1, onlyMath.poolSize)
        assertEquals(listOf("w1"), onlyMath.items.map { it.wrong.id })
        val onlyCs = s.pickWrong(WrongFilter(nodeIds = setOf("n2")), 5, seed = 1)
        assertEquals(listOf("w2"), onlyCs.items.map { it.wrong.id })
        val empty = s.pickWrong(WrongFilter(nodeIds = setOf("missing")), 3, seed = 1)
        assertEquals(0, empty.poolSize)
        assertTrue(empty.items.isEmpty())
        assertTrue(empty.message.contains("不会用已会题"))
    }

    /**
     * 节点维度与科目维度交叉取交集：选了"高数 + 节点n1"，既不属于高数又不属于 n1 的不入选。
     */
    @Test fun `node ids intersects with subject and other dimensions`() {
        val node3 = SyllabusNode("n3", "cs", "", "Cache 子主题", "第四章", "", "", "", 0, "计组", "", 3)
        val s = StudySnapshot(
            nodes = listOf(node, node2, node3),
            wrong = listOf(
                wrong("w1"),
                wrong("w2", nodeId = "n2"),
                wrong("w3", nodeId = "n3")
            ),
            versions = listOf(
                rec("wrong-meta:w1", meta("w1")),
                rec("wrong-meta:w2", meta("w2", nodeId = "n2")),
                rec("wrong-meta:w3", meta("w3", nodeId = "n3"))
            )
        )
        // 高数 + 节点n1 = w1
        assertEquals(listOf("w1"), s.wrongPool(WrongFilter(subjectIds = setOf("math"), nodeIds = setOf("n1"))).map { it.wrong.id })
        // 计组 + 任意节点 = w2 + w3
        assertEquals(listOf("w2", "w3"), s.wrongPool(WrongFilter(subjectIds = setOf("cs"))).map { it.wrong.id }.sorted())
        // 高数 + 计组节点 = 空（学科不匹配）
        assertTrue(s.wrongPool(WrongFilter(subjectIds = setOf("math"), nodeIds = setOf("n2", "n3"))).isEmpty())
    }
}
