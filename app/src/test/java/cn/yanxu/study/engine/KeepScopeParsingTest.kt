package cn.yanxu.study.engine

import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.SyllabusNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0.10：二轮巩固任务的范围解析。
 *
 * 原来的二轮巩固单元是 `学习线#keep#年-周`：第一段是学习线而不是知识点，
 * 第二段解析不出小节，所以这一类任务全部落「无范围」，既配不上卷，也说不清复习什么。
 * 现在内容单元是 `<节点>#<小节>#keep`，调度身份（周次）与内容身份分开。
 */
class KeepScopeParsingTest {
    private val node = SyllabusNode(
        "cs-097", "cs", "chapter", "最短路径", "数据结构 → 最短路径", "",
        "Dijkstra、Floyd及负权限制", "练习", 5, "王道《2027年数据结构考研复习指导》", "易混点", 97
    )
    private val snapshot = StudySnapshot(nodes = listOf(node))

    private fun task(id: String, unit: String, nodeId: String = "cs-097", kind: String = "二轮巩固") =
        LearningTask(id, nodeId, "2027-02-11", "二轮巩固 · 最短路径", 30, kind, customSource = "单元：$unit")

    @Test fun keepContentUnitResolvesToConcreteNodeAndSection() {
        val scope = TaskScopes.of(snapshot, task("h6:cs-097#0#keep", "cs-097#0#keep"))
        assertNotNull("二轮巩固单元应解析出范围", scope)
        assertEquals("cs-097", scope!!.nodeId)
        assertEquals(0, scope.sectionIndex)
        assertEquals("cs-097#0#keep", scope.unitId)
        assertEquals(TaskScopes.KEEP, scope.round)
        assertTrue("范围标签要说明是二轮巩固", scope.label.contains("二轮巩固"))
    }

    @Test fun keepUnitIsNotTheFoundationStepUnit() {
        val keep = TaskScopes.of(snapshot, task("h6:cs-097#0#keep", "cs-097#0#keep"))!!
        val foundation = TaskScopes.of(snapshot, task("h6:cs-097#0", "cs-097#0", kind = "基础"))!!
        assertNotEquals("二轮巩固与讲解/练习步必须是不同单元，卷不能互借", keep.unitId, foundation.unitId)
    }

    @Test fun keepUnitIsNotTheRoundTwoUnit() {
        val keep = TaskScopes.of(snapshot, task("h6:cs-097#0#keep", "cs-097#0#keep"))!!
        val round2 = TaskScopes.of(snapshot, task("h6:cs-097#r2", "cs-097#r2", kind = "二轮"))!!
        assertNotEquals("二轮巩固与二轮必须是不同单元，卷不能互借", keep.unitId, round2.unitId)
    }

    @Test fun legacyKeepUnitStillResolvesToAConcreteScope() {
        // 旧单元：学习线#keep#年-周。按任务自身节点与书签进度还原，不删旧任务、不改旧完成记录。
        val scope = TaskScopes.of(snapshot, task("h6:cs#keep#2027-W9", "cs#keep#2027-W9"))
        assertNotNull("旧版二轮巩固单元也应解析出具体范围", scope)
        assertEquals("cs-097", scope!!.nodeId)
        assertEquals(TaskScopes.KEEP, scope.round)
        assertTrue("旧单元还原出的内容身份应与新版一致", scope.unitId.endsWith("#keep"))
        assertNotEquals("旧单元不能直接当内容身份", "cs#keep#2027-W9", scope.unitId)
    }

    @Test fun unrelatedDeclaredUnitStillHasNoScope() {
        // 真正解析不出来的申报单元仍然没有范围：不放宽校验。
        assertNull(
            "与任务知识点不一致的申报单元仍应无范围",
            TaskScopes.of(snapshot, task("h6:other#0#keep", "other-001#0#keep", nodeId = "cs-097"))
        )
    }

    @Test fun keepContentIdIsStableAndDistinct() {
        assertEquals("cs-097#0#keep", FoundationHorizon.keepContentId("cs-097", 0))
        assertEquals("cs-097#2#keep", FoundationHorizon.keepContentId("cs-097", 2))
        assertNotEquals(
            FoundationHorizon.keepContentId("cs-097", 0),
            FoundationHorizon.keepContentId("cs-097", 1)
        )
    }

    @Test fun keepScopeIsIndependentOfBookmarkProgressAfterUpgrade() {
        // 同一节点同一小节，无论书签往后走了多少，内容身份不变（周次只是调度身份）。
        val first = TaskScopes.of(snapshot, task("h6:cs-097#0#keep", "cs-097#0#keep"))
        val later = TaskScopes.of(
            snapshot.copy(versions = listOf(cn.yanxu.study.data.StudyPlanVersion("book-progress:cs-097", 0L, 6, ""))),
            task("h6:cs-097#0#keep", "cs-097#0#keep")
        )
        assertEquals(first!!.unitId, later!!.unitId)
    }
}
