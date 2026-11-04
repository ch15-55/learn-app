package cn.yanxu.study.engine

import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.StudyPlanVersion
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.SyllabusNode
import cn.yanxu.study.data.optionOrderSensitive
import cn.yanxu.study.data.shuffleOptionsForBinding
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * 2026-11-04（deepseek-fix）：
 * 1. 默认计划把二轮巩固块标成 kind=二轮、内容单元是 `<节点>#<节>#keep`；
 *    全程计划标成 kind=二轮巩固、同一内容单元。两者必须按同一轮次身份领同一份卷。
 * 2. 运行时目录只保留 h6 可匹配卷；r6 历史日卷迁入归档，保留原身份。
 * 3. math-050-c3 的跨学科 FIFO 题必须换成矩阵与逆矩阵题，cs-114-c3 保留。
 */
class DeepFix20261104RuleTest {
    private fun asset(name: String) =
        listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.isFile }

    private val catalog = HorizonQuizCatalog.parse(asset("horizon_task_quizzes.json").readText())
    private val bank = Gson().fromJson(asset("task_quizzes.json").readText(), QuizBank::class.java)

    private data class ArchiveCatalog(val format: String, val version: Int, val papers: List<HorizonQuizPaper>)

    private val archive = Gson().fromJson(
        asset("archive/horizon_task_quizzes_r6_archive.json").readText(),
        ArchiveCatalog::class.java
    )

    private fun node(id: String, subject: String, order: Int, title: String) = SyllabusNode(
        id = id, subjectId = subject, parentId = "", title = title, chapter = "",
        prerequisites = "", objective = "当前节点的核心概念与计算", exercises = "例题与习题",
        count = 5, resource = "", pitfalls = "", order = order
    )

    private fun snapshot(progress: BookProgress, vararg nodes: SyllabusNode): StudySnapshot =
        StudySnapshot(
            nodes = nodes.toList(),
            versions = listOf(
                StudyPlanVersion("book-progress:${progress.nodeId}", 1L, 6, Gson().toJson(progress))
            )
        )

    private fun keepTask(kind: String, unit: String, nodeId: String, date: String = "2026-11-11") =
        LearningTask(
            "r7:$date:$nodeId:$kind", nodeId, date, "二轮 · 当前小节", 30, kind,
            customSource = "书籍：张宇《基础30讲》\n单元：$unit\n目标：当前节点的核心概念与计算"
        )

    @Test fun defaultPlannerKeepUnitResolvesAsKeepRoundAndBindsTheNewPaper() {
        val s = snapshot(BookProgress("math-049", sectionIndex = 0), node("math-049", "math", 49, "行列式"))
        val task = keepTask("二轮", "math-049#0#keep", "math-049")
        val scope = TaskScopes.of(s, task)!!
        assertEquals("math-049#0#keep", scope.unitId)
        assertEquals(TaskScopes.KEEP, scope.round)
        assertTrue("范围标签要说明二轮巩固：${scope.label}", scope.label.contains("二轮巩固"))
        val paper = catalog.match(scope, task)
        assertNotNull("默认计划二轮巩固块必须领到新补卷", paper)
        assertEquals("math-049#0#keep", paper!!.unitId)
        assertEquals("二轮巩固", paper.kind)
        assertEquals(5, paper.questions.size)
    }

    @Test fun foundationPlannerKeepUnitBindsTheSamePaper() {
        val s = snapshot(BookProgress("cs-108", sectionIndex = 0), node("cs-108", "cs", 108, "操作系统概念与系统调用"))
        val task = keepTask("二轮巩固", "cs-108#0#keep", "cs-108", date = "2026-11-12")
        val scope = TaskScopes.of(s, task)!!
        assertEquals(TaskScopes.KEEP, scope.round)
        val paper = catalog.match(scope, task)
        assertNotNull(paper)
        assertEquals("cs-108#0#keep", paper!!.unitId)
        assertEquals(5, paper.questions.size)
    }

    @Test fun keepPaperStillRejectsWrongNodeAndWrongUnit() {
        val paperScope = TaskScope("math-049", 0, 0, TaskScopes.KEEP, "math-049#0#keep", true, "第1节 · 二轮巩固")
        val wrongNode = keepTask("二轮", "math-049#0#keep", "cs-108")
        assertNull("知识点不一致不能借卷", catalog.match(paperScope, wrongNode))
        val wrongUnit = paperScope.copy(unitId = "math-049#r2")
        assertNull("轮次/单元不一致不能借卷", catalog.match(wrongUnit, keepTask("二轮", "math-049#r2", "math-049")))
    }

    @Test fun runtimeCatalogKeepsOnlyReachableH6Papers() {
        assertEquals("运行时卷数应为 514 - 25 + 3 = 492", 492, catalog.papers.size)
        assertTrue("运行时不能再有 r6 前缀卷", catalog.papers.none { it.taskId.startsWith("r6:") })
        catalog.papers.forEach { p ->
            assertEquals("taskId 必须是 h6:<unitId>：${p.taskId}", "h6:${p.unitId}", p.taskId)
            assertEquals("每卷必须五题：${p.unitId}", 5, p.questions.size)
            assertTrue("每题必须声明考查当前范围：${p.unitId}", p.questions.all { it.coversCurrent == true })
        }
        assertEquals(catalog.papers.size, catalog.papers.map { it.taskId }.distinct().size)
        assertEquals(catalog.papers.size, catalog.papers.map { it.unitId }.distinct().size)
        assertEquals(
            catalog.papers.flatMap { p -> p.questions.map { it.id } }.size,
            catalog.papers.flatMap { p -> p.questions.map { it.id } }.distinct().size
        )
    }

    @Test fun archivePreservesTwentyFiveHistoricalPapersWithOriginalIdentity() {
        assertEquals("yanxu-horizon-quizzes-archive", archive.format)
        assertEquals(1, archive.version)
        assertEquals(25, archive.papers.size)
        archive.papers.forEach { p ->
            assertTrue("归档必须保留 r6 原始身份：${p.taskId}", p.taskId.startsWith("r6:"))
            assertEquals("归档卷必须保留五题：${p.unitId}", 5, p.questions.size)
        }
        assertEquals(25, archive.papers.map { it.taskId }.distinct().size)
    }

    @Test fun math050CrossSubjectDuplicateIsReplacedAndCs114Kept() {
        val math050c3 = bank.nodes.getValue("math-050").first { it.id == "math-050-c3" }
        assertFalse("math-050-c3 不能还是 FIFO 页面置换题", math050c3.prompt.contains("FIFO"))
        assertTrue("math-050-c3 必须回到矩阵与逆矩阵范围", math050c3.prompt.contains("可逆矩阵"))
        val cs114c3 = bank.nodes.getValue("cs-114").first { it.id == "cs-114-c3" }
        assertTrue("cs-114-c3 的计算机学科内容必须保留", cs114c3.prompt.contains("FIFO") && cs114c3.prompt.contains("缺页"))
        assertEquals(150, bank.nodes.size)
        assertTrue(bank.nodes.values.all { it.size == 10 })
    }

    @Test fun newKeepPapersHaveMixedAppliedCoverageAndNoPromptDuplicates() {
        val newUnits = setOf("math-049#0#keep", "cs-108#0#keep", "math-057#0#keep")
        val papers = catalog.papers.filter { it.unitId in newUnits }
        assertEquals(3, papers.size)
        papers.forEach { p ->
            assertEquals(5, p.questions.size)
            assertTrue("新卷至少一道应用题：${p.unitId}", p.questions.any { it.applied == true })
            assertTrue("新卷至少一道基础题：${p.unitId}", p.questions.any { it.applied != true })
            assertTrue(p.questions.all { it.coversCurrent == true && it.options.size == 4 && it.answers.isNotEmpty() })
        }
        val prompts = catalog.papers.flatMap { p -> p.questions.map { it.prompt } } +
            bank.nodes.values.flatMap { qs -> qs.map { it.prompt } }
        assertEquals("运行时应无逐字重复题干", prompts.size, prompts.distinct().size)
    }

    @Test fun shufflePreservesCorrectTextAndMultiSelectMapping() {
        val q = QuizQuestion("shuffle-q", "关于当前知识点的判断，正确的有：", listOf("甲", "乙", "丙", "丁"),
            listOf(0, 2), "【正确】甲与丙正确。", applied = true, coversCurrent = true, difficulty = 2)
        val shuffled = shuffleOptionsForBinding(listOf(q), "task\u0001assessment").single()
        assertEquals("题干身份不能变", q.prompt, shuffled.prompt)
        assertEquals("题目内容身份（题干+选项集合+正确选项文本）不能变", q.stableKey(), shuffled.stableKey())
        assertEquals("正确选项文本必须随排列移动",
            q.answers.map { q.options[it] }.sorted(), shuffled.answers.map { shuffled.options[it] }.sorted())
        assertEquals("选项集合不能变", q.options.toSet(), shuffled.options.toSet())
        assertTrue("可重排题不应保持原顺序", q.options != shuffled.options || q.answers != shuffled.answers)
        assertTrue("多选答案仍全部落在选项范围内", shuffled.answers.all { it in shuffled.options.indices })
        assertTrue("多选评分仍按集合判对", shuffled.correct(shuffled.answers.toSet()))
        assertFalse("少选不能判对", shuffled.correct(setOf(shuffled.answers.first())))
    }

    @Test fun shuffleIsStableForTheSameSeed() {
        val q = QuizQuestion("seed-q", "题干", listOf("甲", "乙", "丙", "丁"), listOf(1),
            "【正确】乙。", coversCurrent = true, difficulty = 2)
        val a = shuffleOptionsForBinding(listOf(q), "seed-a").single()
        val b = shuffleOptionsForBinding(listOf(q), "seed-a").single()
        assertEquals("同一绑定种子必须给出同一排列", a, b)
        val variants = (1..4).map { seed ->
            shuffleOptionsForBinding(listOf(q), "seed-$seed").single().options
        }
        assertTrue("不同种子至少要产生一种不同排列", variants.toSet().size >= 2)
    }

    @Test fun orderSensitiveQuestionsKeepTheirOriginalOrder() {
        val crossReference = QuizQuestion("ref-q", "题干", listOf("甲", "以上都对", "丙", "丁"), listOf(1),
            "【正确】以上都对。", coversCurrent = true, difficulty = 2)
        assertTrue("跨选项指代必须识别为顺序敏感", optionOrderSensitive(crossReference))
        assertEquals("顺序敏感题必须保持原序与原答案", crossReference,
            shuffleOptionsForBinding(listOf(crossReference), "seed").single())
        val lettered = QuizQuestion("letter-q", "题干", listOf("A. 甲", "B. 乙", "C. 丙", "D. 丁"), listOf(2),
            "【正确】丙。", coversCurrent = true, difficulty = 2)
        assertTrue("自带字母前缀的选项必须识别为顺序敏感", optionOrderSensitive(lettered))
        assertEquals("字母前缀题必须保持原序", lettered, shuffleOptionsForBinding(listOf(lettered), "seed").single())
    }

    @Test fun keepRoundNormalizationDoesNotChangeOrdinaryRoundTwo() {
        val s = snapshot(BookProgress("math-049", sectionIndex = 0), node("math-049", "math", 49, "行列式"))
        val task = keepTask("二轮", "math-049#r2", "math-049")
        val scope = TaskScopes.of(s, task)!!
        assertEquals("普通 #r2 单元仍是二轮", TaskScopes.ROUND2, scope.round)
        assertEquals("math-049#r2", scope.unitId)
    }
}
