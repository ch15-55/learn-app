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
        val s = snapshot(BookProgress("math-008", sectionIndex = 0))
        val task = defaultTask("练习")
        val scope = TaskScopes.of(s, task)!!
        assertEquals("math-008#0#1", scope.unitId)
        assertNull("题稿只写到讲解步，不能把 #0 的卷贴到练习步", catalog.match(scope, task))
    }

    @Test fun newSectionRejectsTheOldPaper() {
        // cs-118 有两节：题稿只写了第2节，所以推进到第1节时不能拿第2节的卷。
        val first = snapshot(BookProgress("cs-118", sectionIndex = 0))
        val earlier = defaultTask("理解", nodeId = "cs-118")
        assertEquals("cs-118#0", TaskScopes.of(first, earlier)!!.unitId)
        assertNull(catalog.match(TaskScopes.of(first, earlier)!!, earlier))

        val second = snapshot(BookProgress("cs-118", sectionIndex = 1))
        val later = defaultTask("理解", nodeId = "cs-118")
        val scope = TaskScopes.of(second, later)!!
        assertEquals("cs-118#1", scope.unitId)
        assertEquals(5, catalog.match(scope, later)!!.questions.size)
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
