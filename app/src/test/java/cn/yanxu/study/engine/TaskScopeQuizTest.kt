package cn.yanxu.study.engine

import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.QuizMiss
import cn.yanxu.study.data.StudyPlanVersion
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.SyllabusNode
import cn.yanxu.study.data.quizMissText
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * R01：默认计划任务（r6:日期:节点:类型）必须能解析出真实的教材单元，
 * 并只在单元、知识点和轮次都对上时领取那五题。范围变了就不能拿旧卷冒充。
 */
class TaskScopeQuizTest {
    private val catalog = HorizonQuizCatalog.parse(asset("horizon_task_quizzes.json").readText())

    private fun asset(name: String) =
        listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.isFile }

    private fun node(id: String, subject: String = "math", order: Int = 8) = SyllabusNode(
        id = id, subjectId = subject, parentId = "", title = "数列极限", chapter = "高等数学 · 函数、极限与连续",
        prerequisites = "", objective = "理解数列极限的定义与性质", exercises = "例题与习题",
        count = 5, resource = "张宇", pitfalls = "", order = order
    )

    private fun snapshot(progress: BookProgress? = null): StudySnapshot {
        val versions = if (progress == null) emptyList() else listOf(
            StudyPlanVersion("book-progress:${progress.nodeId}", 1L, 6, Gson().toJson(progress))
        )
        return StudySnapshot(
            nodes = listOf(node("math-008", order = 8), node("math-016", order = 16), node("cs-118", subject = "cs", order = 118)),
            versions = versions
        )
    }

    private fun defaultTask(kind: String, nodeId: String = "math-008", date: String = "2026-10-20") =
        LearningTask("r6:$date:$nodeId:$kind", nodeId, date, "数列极限 · $kind", 30, kind)

    @Test fun defaultReadingTaskResolvesTheSectionAndGetsTheAuthoredPaper() {
        val s = snapshot(BookProgress("math-008", sectionIndex = 0))
        val task = defaultTask("理解")
        val scope = TaskScopes.of(s, task)!!
        assertEquals("math-008#0", scope.unitId)
        assertEquals(0, scope.sectionIndex)
        assertEquals(TaskScopes.BASE, scope.round)
        assertFalse(scope.declared)
        val paper = catalog.match(scope, task)!!
        assertEquals("math-008#0", paper.unitId)
        assertEquals("assess-h6-2026-11-06-math-008-s0-v1", paper.assessmentId)
        assertEquals(5, paper.questions.size)
    }

    @Test fun practiceStepDoesNotBorrowTheReadingPaper() {
        // 2026-10-24：续补轮给 math-008#0#1（练习步）补了它自己那份卷，
        // 原来「练习步没有卷 → 拿不到 #0 的卷」的前提整体失效。
        // 要测的规则本身没变：**范围变了就不能拿别的步/别的节的卷顶上**，
        // 也不需要依赖「有没有缺口」这种会随补卷消失的前提。
        // 现在直接断言身份：练习步只能领 math-008#0#1 自己的卷，卷身份与讲解步不同；
        // 目录里真的没有卷的范围更不能借 #0 的。
        val s = snapshot(BookProgress("math-008", sectionIndex = 0))
        val task = defaultTask("练习")
        val scope = TaskScopes.of(s, task)!!
        assertEquals("math-008#0#1", scope.unitId)
        val paper = catalog.match(scope, task)
        assertNotNull("练习步现在有自己的卷", paper)
        assertEquals("练习步只能领 math-008#0#1 的卷", "math-008#0#1", paper!!.unitId)
        assertEquals(5, paper.questions.size)
        val reading = defaultTask("理解")
        val readingPaper = catalog.match(TaskScopes.of(s, reading)!!, reading)!!
        assertNotEquals(
            "练习步不能拿讲解步（#0）的卷顶上",
            readingPaper.assessmentId, paper.assessmentId
        )
        // 目录里没有卷的那一步：拿不到卷，更不能借讲解步的。
        val missing = LearningTask("h6:math-008#0#9", "math-008", "2026-10-20", "没有卷的步", 30, "基础",
            customSource = "单元：math-008#0#9")
        val missingScope = TaskScopes.of(s, missing)
        assertNotNull("声明了单元就能解析出范围", missingScope)
        assertNull("目录里没有这一份，就不能拿到卷", catalog.match(missingScope!!, missing))
    }

    @Test fun newSectionRejectsTheOldPaper() {
        // 2026-10-23：本用例原来拿 cs-118 当「第 2 节有卷、第 1 节没卷」的例子，
        // 首批 10 份基础缺卷轮给 cs-118#0 补了卷；复查后**全库**已没有
        // 「某节有卷、另一节没卷」的多节节点，原来的前提整体失效。
        //
        // 要测的规则本身没变，也不需要依赖「有没有缺口」这种会随补卷消失的前提：
        // **范围变了就不能拿别的节的卷顶上**。这里直接断言身份——
        // 书签在不同小节时，领到的必须是那一节自己的卷，assessmentId 也要跟着换。
        val cs118First = snapshot(BookProgress("cs-118", sectionIndex = 0))
        val a = defaultTask("理解", nodeId = "cs-118")
        val scopeA = TaskScopes.of(cs118First, a)!!
        assertEquals("cs-118#0", scopeA.unitId)
        val paperA = catalog.match(scopeA, a)!!
        assertEquals("第 1 节只能领 cs-118#0 的卷", "cs-118#0", paperA.unitId)
        assertEquals(5, paperA.questions.size)

        val cs118Second = snapshot(BookProgress("cs-118", sectionIndex = 1))
        val b = defaultTask("理解", nodeId = "cs-118")
        val scopeB = TaskScopes.of(cs118Second, b)!!
        assertEquals("cs-118#1", scopeB.unitId)
        val paperB = catalog.match(scopeB, b)!!
        assertEquals("第 2 节只能领 cs-118#1 的卷", "cs-118#1", paperB.unitId)
        assertEquals(5, paperB.questions.size)
        assertNotEquals(
            "换节之后卷身份必须跟着换，不能把第 1 节的卷当第 2 节用",
            paperA.assessmentId, paperB.assessmentId
        )

        // 小节维度之外，步长维度同样不能借：练习步现在有自己的卷，
        // 拿到的必须是练习步那一份，不能是讲解步（#0）那份。
        val readingStep = snapshot(BookProgress("math-008", sectionIndex = 0))
        assertNotNull("math-008#0 有卷", catalog.match(TaskScopes.of(readingStep, defaultTask("理解"))!!, defaultTask("理解")))
        val practiceStep = defaultTask("练习")
        val practiceScope = TaskScopes.of(readingStep, practiceStep)!!
        val practicePaper = catalog.match(practiceScope, practiceStep)
        assertNotNull("math-008#0#1 现在有自己的卷", practicePaper)
        assertEquals("练习步只能领 math-008#0#1 的卷", "math-008#0#1", practicePaper!!.unitId)
        assertNotEquals(
            "不能把讲解步（#0）的卷贴到练习步",
            catalog.match(TaskScopes.of(readingStep, defaultTask("理解"))!!, defaultTask("理解"))!!.assessmentId,
            practicePaper.assessmentId
        )
    }

    @Test fun progressBeyondTheBookIsClampedNotGuessed() {
        val s = snapshot(BookProgress("math-008", sectionIndex = 9))
        val scope = TaskScopes.of(s, defaultTask("理解"))!!
        assertEquals("书签越界时收回本书最后一节，不造出第10节", "math-008#0", scope.unitId)
    }

    @Test fun declaredUnitStillWins() {
        val s = snapshot(BookProgress("math-016", sectionIndex = 0))
        val task = LearningTask("h6:math-016#0", "math-016", "2026-10-20", "中值定理", 30, "基础",
            customSource = "书籍：张宇\n单元：math-016#0")
        val scope = TaskScopes.of(s, task)!!
        assertTrue(scope.declared)
        assertEquals("math-016#0", scope.unitId)
        assertNotNull(catalog.match(scope, task))
    }

    @Test fun declaredUnitForAnotherNodeIsRejected() {
        val s = snapshot(BookProgress("math-016", sectionIndex = 0))
        val task = LearningTask("h6:math-999#0", "math-016", "2026-10-20", "挪用单元", 30, "基础",
            customSource = "单元：math-999#0")
        assertNull(TaskScopes.of(s, task))
    }

    @Test fun roundTwoTaskUsesTheRoundTwoPaper() {
        val s = snapshot(BookProgress("math-008", sectionIndex = 0))
        val task = defaultTask("提高")
        val scope = TaskScopes.of(s, task)!!
        assertEquals("math-008#r2", scope.unitId)
        assertEquals(TaskScopes.ROUND2, scope.round)
        assertEquals("二轮", catalog.match(scope, task)?.kind)
    }

    @Test fun everyCatalogPaperKeepsItsDeclaredIdentity() {
        assertTrue(catalog.papers.all {
            it.taskId == "h6:${it.unitId}" || it.taskId == "r6:${it.unitId}"
        })
        assertEquals(catalog.papers.size, catalog.papers.map { it.unitId }.distinct().size)
    }

    @Test fun missingScopeExplainsItselfInsteadOfSayingPreparing() {
        val task = defaultTask("理解", nodeId = "not-a-node")
        assertNull(TaskScopes.of(StudySnapshot(), task))
        assertEquals("无法定位这项任务在书里的范围；请补齐本书章节后重开", quizMissText(QuizMiss.NO_SCOPE))
        assertTrue(quizMissText(QuizMiss.NO_PAPER, "第3讲 第1/2步").contains("第3讲 第1/2步"))
        assertFalse(quizMissText(QuizMiss.NO_PAPER).contains("准备中"))
    }
}
