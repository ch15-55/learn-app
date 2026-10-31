package cn.yanxu.study.engine

import cn.yanxu.study.data.AvailabilityTemplate
import cn.yanxu.study.data.ExamGoal
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.SyllabusNode
import cn.yanxu.study.data.UserProfile
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/**
 * 2026-10-23（审计 P1 第二条）：「每任务一份五题卷」缺口的**可复算**清点。
 *
 * 此前这个缺口只有一句「152/306 有卷」的自述：既不能被外部脚本复算，
 * 也说不清缺的是「还没写稿」还是「稿写了没进资产」。本用例把口径固定下来：
 *
 * 1. 用**当前实际排程范围**（默认课程目录、默认窗口、起点 2026-10-22、截止一轮目标）投影，
 *    取出真正排进计划的基础单元与二轮单元；
 * 2. 与资产 `horizon_task_quizzes.json` 的 `papers[].unitId` 对齐，分成已覆盖 / 缺卷；
 * 3. 逐条写出缺口（单元 id、学习线、知识点、小节）到 `build/quiz-volume-coverage-20261023/gap.json`，
 *    并打印覆盖计数，供题库线按批取用。
 *
 * 这是**清点**，不是验收：它只能说明哪些单元还没有卷，
 * 不能证明已有卷的学术正确性，也不能替代冻结重建回比。
 *
 * [knownMissingFoundation] / [knownMissingRoundTwo] 是**缺口上限门**：补齐一批就下调一档，
 * 任何回退都会让本用例失败。它不是"已覆盖"的声明，改动时必须附上真实清点数字。
 */
class QuizVolumeCoverageTest {
    private val gson = Gson()
    private val from = LocalDate.of(2026, 10, 22)

    /**
     * 缺口上限门（按 [app/src/test 的实际投影]复算后逐批下调）：
     * 2026-10-23 基线 154 / 86；补写 h6:cs-081#0#1 后为 **153 / 86**。
     * 2026-10-23 首批 10 份基础缺卷轮补齐 10 个单元后为 **143 / 86**
     * （新增 10 卷 × 5 题，单元见 tools/rebuild_assets.py EXAM_H6_PAPERS 的来源说明）。
     * 2026-10-23 续补轮再补齐 20 个基础缺卷单元后为 **123 / 86**
     * （再新增 20 卷 × 5 题，单元清单同上 EXAM_H6_PAPERS 来源说明）。
     * 2026-10-24 续补轮（批次 foundation-next20b-20261024）再补齐 20 个基础缺卷单元后为 **103 / 86**
     * （再新增 20 卷 × 5 题，单元清单见 tools/rebuild_assets.py EXAM_H6_PAPERS 的来源说明）。
     * 补齐一批就下调一档；任何回退（卷被删、单元身份漂移）都会让本用例失败。
     */
    // 2026-10-31：公开可靠构词来源补 english-129#0 首步一卷，实算 103→102。
    private val knownMissingFoundation = 102
    private val knownMissingRoundTwo = 66

    private val outDir = File("build/quiz-volume-coverage-20261024")

    private fun assetsDir(): File = File(requireNotNull(System.getProperty("yanxu.assets")))

    private fun curriculumNodes(): List<SyllabusNode> {
        val file = File(assetsDir(), "curriculum.json")
        return JsonParser.parseString(file.readText()).asJsonObject.getAsJsonArray("nodes")
            .map { gson.fromJson(it, SyllabusNode::class.java) }
    }

    /** 与 ScheduleBalanceWorkloadTest 同一份基线输入：同一起点、同一窗口、基础进度从头。 */
    private fun baseline(): StudySnapshot = StudySnapshot(
        profiles = listOf(
            UserProfile(
                startDate = from.toString(), dailyMinutes = 120, onboarded = true,
                semesterStart = "2026-09-07", politicsStart = "2099-01-01"
            )
        ),
        goals = listOf(ExamGoal(examDate = "2027-12-25", provisional = true)),
        nodes = curriculumNodes(),
        availability = AvailabilityTemplate.defaults()
    )

    private fun papers(): List<JsonObject> {
        val asset = File(assetsDir(), "horizon_task_quizzes.json")
        assertTrue("题卷资产不存在：$asset", asset.isFile)
        return JsonParser.parseString(asset.readText()).asJsonObject.getAsJsonArray("papers")
            .map { it.asJsonObject }
    }

    @Test fun assetPapersAreStructurallyComplete() {
        val all = papers()
        assertTrue("资产里一卷都没有：先核对资产是否被换掉，不要当成'全部已覆盖'", all.isNotEmpty())
        val blank = all.filter { it.get("unitId")?.asString.orEmpty().isBlank() }
        assertTrue("unitId 为空的卷：${blank.size} 条", blank.isEmpty())
        val notFive = all.filter { it.getAsJsonArray("questions")?.size() != 5 }
        assertTrue("不是五题的卷：${notFive.map { it.get("unitId")?.asString }}", notFive.isEmpty())
        val ids = all.map { it.get("unitId").asString }
        assertEquals("同一 unitId 出现多卷", ids.size, ids.distinct().size)
        println("[覆盖] 资产卷数=${ids.size}，unitId 为空=0，非五题=0，重复 unitId=0")
    }

    @Test fun scheduledUnitGapIsCountedAndWritten() {
        val projection = FoundationHorizon.project(baseline(), from)
        val covered = papers().map { it.get("unitId").asString }.toSet()

        // 两个口径都要报，不能只挑好看的那个：
        // - planned：这一轮**真的排进计划**的基础任务单元；
        // - all：投影的全部基础单元（含一轮目标前没能排进来的，如未开放的政治）。
        // 审计与 verify_schedule_balance 用的是 all；只报 planned 会让数字凭空变小。
        val foundationTasks = projection.tasks.filter { FoundationHorizon.isFoundationRound(it.kind) }
        val planned = foundationTasks.map { FoundationHorizon.sourceField(it.customSource, "单元") }
            .filter { it.isNotBlank() }.distinct().sorted()
        val allUnits = projection.unitLedger.map { it.unitId }.distinct().sorted()
        val roundTwo = projection.tasks.filter { it.kind == "二轮" }
            .map { it.id.removePrefix("h6:") }.filter { it.isNotBlank() }.distinct().sorted()

        assertTrue("基础单元一个都没排出来：先核对排程，再谈配卷", planned.isNotEmpty())
        assertEquals("同一基础单元 id 在计划里出现多次", planned.size, planned.distinct().size)
        assertTrue("排进计划的单元应当是全部基础单元的子集：planned=${planned.size}, all=${allUnits.size}", planned.size <= allUnits.size)
        assertEquals("排进计划的单元都应当在台账里", emptyList<String>(), planned.filterNot { it in allUnits })

        val missingPlanned = planned.filterNot { it in covered }
        val missingAll = allUnits.filterNot { it in covered }
        val missingRoundTwo = roundTwo.filterNot { it in covered }

        val detailByUnit = foundationTasks.associateBy { FoundationHorizon.sourceField(it.customSource, "单元") }
        val lines = mutableListOf<String>()
        lines += """  "from": "$from","""
        lines += """  "plannedFoundationUnits": ${planned.size},"""
        lines += """  "allFoundationUnits": ${allUnits.size},"""
        lines += """  "plannedFoundationCovered": ${planned.size - missingPlanned.size},"""
        lines += """  "plannedFoundationMissing": ${missingPlanned.size},"""
        lines += """  "allFoundationMissing": ${missingAll.size},"""
        lines += """  "roundTwoUnits": ${roundTwo.size},"""
        lines += """  "roundTwoCovered": ${roundTwo.size - missingRoundTwo.size},"""
        lines += """  "roundTwoMissing": ${missingRoundTwo.size},"""
        lines += """  "missingFoundation": ["""
        missingAll.forEachIndexed { index, unit ->
            val task = detailByUnit[unit]
            val track = task?.let { FoundationHorizon.sourceField(it.customSource, "学习线") }.orEmpty()
            val section = task?.let { FoundationHorizon.sourceField(it.customSource, "小节") }.orEmpty()
            // 出题卷要按真实任务的日期、分钟与难度定位范围，这些直接来自投影，不是估算。
            val date = task?.date.orEmpty()
            val minutes = task?.minutes ?: 0
            val difficulty = task?.difficulty ?: 0
            lines += """    { "unitId": "$unit", "track": "$track", "nodeId": "${unit.substringBefore('#')}", """ +
                """"section": "$section", "plannedThisRound": ${unit in planned}, """ +
                """"taskDate": "$date", "taskMinutes": $minutes, "taskDifficulty": $difficulty }""" +
                if (index < missingAll.lastIndex) "," else ""
        }
        lines += """  ],"""
        lines += """  "missingRoundTwo": ["""
        missingRoundTwo.forEachIndexed { index, unit ->
            lines += """    "$unit"""" + if (index < missingRoundTwo.lastIndex) "," else ""
        }
        lines += """  ],"""
        // 2026-10-24：把**全部**权威基础单元 id 一并落盘。
        // 有了它，外部脚本就能把本工具的完整单元集合与 tools/verify_schedule_balance.py
        // 读到的 foundationUnits 做**集合差**核对，而不是只比总数。
        lines += """  "allFoundationUnitIds": ["""
        allUnits.forEachIndexed { index, unit ->
            lines += """    "$unit"""" + if (index < allUnits.lastIndex) "," else ""
        }
        lines += """  ],"""
        lines += """  "allRoundTwoUnitIds": ["""
        roundTwo.forEachIndexed { index, unit ->
            lines += """    "$unit"""" + if(index<roundTwo.lastIndex)"," else ""
        }
        lines += """  ]"""
        outDir.mkdirs()
        File(outDir, "gap.json").writeText("{\n" + lines.joinToString("\n") + "\n}\n", Charsets.UTF_8)

        println(
            "[覆盖] 实际排程范围：排入计划的基础单元 ${planned.size}（已有卷 ${planned.size - missingPlanned.size}、缺 ${missingPlanned.size}）；" +
                "投影全部基础单元 ${allUnits.size}，缺 ${missingAll.size}；二轮单元 ${roundTwo.size}（已有卷 ${roundTwo.size - missingRoundTwo.size}、缺 ${missingRoundTwo.size}）"
        )
        println("[覆盖] 缺口清单：${File(outDir, "gap.json").absolutePath}")
        assertEquals(
            "已覆盖 + 缺卷必须正好等于全部基础单元数",
            allUnits.size,
            allUnits.count { it in covered } + missingAll.size
        )
        assertEquals(
            "已覆盖 + 缺卷必须正好等于排进计划的基础单元数",
            planned.size,
            planned.count { it in covered } + missingPlanned.size
        )
        assertTrue("基础缺卷回退：${missingAll.size} > $knownMissingFoundation", missingAll.size <= knownMissingFoundation)
        assertTrue("二轮缺卷回退：${missingRoundTwo.size} > $knownMissingRoundTwo", missingRoundTwo.size <= knownMissingRoundTwo)
    }

    /**
     * 2026-10-23（首批 10 份基础缺卷轮）新增：**只导出**，不改上面两个用例的任何判定。
     *
     * 出题卷的 `scope.fingerprint` 按既有协议是
     * `sha256(taskId + "\n" + 任务 customSource 全文)[:12]`（见既有 manifest 的 fingerprintInput）。
     * customSource 只在排程投影里存在，仓库里拿不到，所以在投影现场把它连同
     * 任务日期、分钟、难度、小节一并落到 build/，由 Python 侧复算指纹。
     *
     * 这个用例**不判定任何东西**，只保证「取到的输入是真的、条数对得上」。
     */
    @Test fun scopeInputsAreExportedForAuthorship() {
        val projection = FoundationHorizon.project(baseline(), from)
        val foundationTasks = projection.tasks.filter { FoundationHorizon.isFoundationRound(it.kind) }
        val detailByUnit = foundationTasks.associateBy { FoundationHorizon.sourceField(it.customSource, "单元") }
        assertEquals(
            "同一基础单元 id 在计划里出现多次",
            detailByUnit.size, detailByUnit.keys.size
        )
        val out = File("build/foundation-next20b-20261024")
        out.mkdirs()
        val rows = detailByUnit.entries.sortedBy { it.key }.joinToString(",\n") { (unit, task) ->
            """    { "unitId": "$unit", "taskId": "${task.id}", "nodeId": "${task.nodeId}", """ +
                """"date": "${task.date}", "minutes": ${task.minutes}, "difficulty": ${task.difficulty}, """ +
                """"kind": "${task.kind}", "section": "${FoundationHorizon.sourceField(task.customSource, "小节")}", """ +
                """"track": "${FoundationHorizon.sourceField(task.customSource, "学习线")}", """ +
                """"customSource": ${gson.toJson(task.customSource)} }"""
        }
        File(out, "scope-inputs.json").writeText(
            "{\n\"from\": \"$from\",\n\"units\": [\n$rows\n]\n}\n", Charsets.UTF_8
        )
        println("[scope] 已排基础单元 ${detailByUnit.size} 条的投影输入 -> ${File(out, "scope-inputs.json").absolutePath}")
        assertTrue("导出为空", detailByUnit.isNotEmpty())
    }

    /**
     * 2026-10-23 新增：首批 10 份基础缺卷**逐一核对能真正绑上**。
     *
     * 只把卷放进资产不算接入。这里走的是运行时的真实匹配路径：
     * 投影出这个单元的任务 → `TaskScopes.of` 解析范围 → `HorizonQuizCatalog.match` 匹配，
     * 三步都要过，而且必须拿到那 5 道题。任何一个单元匹配不到都要报出单元 id 与原因，
     * 不能只报一个总数。
     */
    @Test fun firstBatchTenUnitsBindThroughTheNormalMatchPath() {
        val batch = listOf(
            "math-001#0", "math-001#0#1", "math-001#0#2",
            "math-002#0", "math-002#0#1", "math-003#0#1",
            "math-004#0#1", "math-005#0#1", "cs-097#0", "cs-118#0"
        )
        val projection = FoundationHorizon.project(baseline(), from)
        val snapshot = baseline()
        val catalog = HorizonQuizCatalog.parse(
            File(assetsDir(), "horizon_task_quizzes.json").readText()
        )
        val byUnit = projection.tasks
            .filter { FoundationHorizon.isFoundationRound(it.kind) }
            .associateBy { FoundationHorizon.sourceField(it.customSource, "单元") }
        val nodes = snapshot.nodes.associateBy { it.id }

        assertEquals("这一批应当正好 10 个单元", 10, batch.size)
        val unbound = mutableListOf<String>()
        val bound = mutableListOf<String>()
        batch.forEach { unit ->
            val task = byUnit[unit]
            if (task == null) {
                unbound += "$unit：这一轮根本没排进计划"
                return@forEach
            }
            val scope = TaskScopes.of(snapshot, task)
            if (scope == null) {
                unbound += "$unit：范围解析失败（no_scope）"
                return@forEach
            }
            if (scope.unitId != unit) {
                unbound += "$unit：解析出的单元是 ${scope.unitId}，与申报不一致"
                return@forEach
            }
            val paper = catalog.match(scope, task)
            if (paper == null) {
                unbound += "$unit：资产里没有匹配的卷（round=${scope.round}）"
                return@forEach
            }
            if (paper.questions.size != 5) {
                unbound += "$unit：匹配到的卷只有 ${paper.questions.size} 题"
                return@forEach
            }
            if (paper.questions.any { it.coversCurrent != true }) {
                unbound += "$unit：匹配到的卷里有不覆盖当前内容的题"
                return@forEach
            }
            bound += "$unit → ${paper.taskId}（${paper.kind}，${paper.questions.size} 题）"
        }
        bound.forEach { println("[绑定] $it") }
        assertEquals("以下单元没能通过正常入口绑上：", emptyList<String>(), unbound)
        assertEquals("绑定成功的单元数不对", 10, bound.size)

        // 反例身份：明确不存在的单元不许被当成合法卷
        val fakeTask = byUnit["math-001#0"]!!
        val fakeScope = TaskScopes.of(
            snapshot,
            fakeTask.copy(
                id = "h6:math-999#0",
                nodeId = "math-999",
                customSource = fakeTask.customSource.replace("单元：math-001#0", "单元：math-999#0")
            )
        )
        if (fakeScope != null) {
            assertNull("虚构身份 math-999#0 不该匹配到任何卷", catalog.match(fakeScope, byUnit["math-001#0"]!!))
        }
        println("[绑定] 虚构身份 math-999#0 被拒绝")
    }

    /**
     * 2026-10-23 续补轮新增：再下一批 20 份基础缺卷**逐一核对能真正绑上**。
     *
     * 与首批 10 个单元同一套真实三步：投影出这个单元的任务 → `TaskScopes.of` 解析范围 →
     * `HorizonQuizCatalog.match` 匹配，并且必须拿到那 5 道题、每题都覆盖当前内容。
     * 任何一个单元匹配不到都要报出单元 id 与原因，不能只报一个总数。
     */
    @Test fun nextBatchTwentyUnitsBindThroughTheNormalMatchPath() {
        val batch = listOf(
            "math-006#0#1", "math-008#0#1", "cs-097#0#1", "cs-118#0#1", "math-009#0#1",
            "math-010#0#1", "math-057#0#1", "cs-119#0#1", "math-011#0#1", "math-049#0#1",
            "cs-083#0#1", "math-012#0#1", "math-050#0#1", "math-058#0#1", "cs-098#0#1",
            "math-013#0#1", "math-059#0#1", "cs-084#0#1", "cs-112#0#1", "cs-120#0#1"
        )
        val projection = FoundationHorizon.project(baseline(), from)
        val snapshot = baseline()
        val catalog = HorizonQuizCatalog.parse(
            File(assetsDir(), "horizon_task_quizzes.json").readText()
        )
        val byUnit = projection.tasks
            .filter { FoundationHorizon.isFoundationRound(it.kind) }
            .associateBy { FoundationHorizon.sourceField(it.customSource, "单元") }

        assertEquals("这一批应当正好 20 个单元", 20, batch.size)
        assertEquals("这一批的单元 id 不能重复", 20, batch.distinct().size)
        val unbound = mutableListOf<String>()
        val bound = mutableListOf<String>()
        batch.forEach { unit ->
            val task = byUnit[unit]
            if (task == null) {
                unbound += "$unit：这一轮根本没排进计划"
                return@forEach
            }
            val scope = TaskScopes.of(snapshot, task)
            if (scope == null) {
                unbound += "$unit：范围解析失败（no_scope）"
                return@forEach
            }
            if (scope.unitId != unit) {
                unbound += "$unit：解析出的单元是 ${scope.unitId}，与申报不一致"
                return@forEach
            }
            val paper = catalog.match(scope, task)
            if (paper == null) {
                unbound += "$unit：资产里没有匹配的卷（round=${scope.round}）"
                return@forEach
            }
            if (paper.questions.size != 5) {
                unbound += "$unit：匹配到的卷只有 ${paper.questions.size} 题"
                return@forEach
            }
            if (paper.questions.any { it.coversCurrent != true }) {
                unbound += "$unit：匹配到的卷里有不覆盖当前内容的题"
                return@forEach
            }
            if (paper.questions.map { it.id }.distinct().size != 5) {
                unbound += "$unit：匹配到的卷里题号重复"
                return@forEach
            }
            bound += "$unit → ${paper.taskId}（${paper.kind}，${paper.questions.size} 题）"
        }
        bound.forEach { println("[绑定] $it") }
        assertEquals("以下单元没能通过正常入口绑上：", emptyList<String>(), unbound)
        assertEquals("绑定成功的单元数不对", 20, bound.size)

        // 这 20 份卷在资产里各出现一次、每份正好 5 题
        val newPapers = catalog.papers.filter { paper -> batch.any { paper.unitId == it } }
        assertEquals("资产里这批卷的份数不对", 20, newPapers.size)
        newPapers.forEach { paper ->
            assertEquals("${paper.unitId} 的题数不对", 5, paper.questions.size)
            assertEquals("${paper.unitId} 的 taskId 必须是 h6:<unitId>",
                "h6:${paper.unitId}", paper.taskId)
        }

        // 反例身份：明确不存在的单元不许被当成合法卷
        val sampleTask = byUnit["math-006#0#1"]!!
        val fakeScope = TaskScopes.of(
            snapshot,
            sampleTask.copy(
                id = "h6:math-998#0",
                nodeId = "math-998",
                customSource = sampleTask.customSource.replace("单元：math-006#0#1", "单元：math-998#0")
            )
        )
        if (fakeScope != null) {
            assertNull("虚构身份 math-998#0 不该匹配到任何卷", catalog.match(fakeScope, sampleTask))
        }
        println("[绑定] 虚构身份 math-998#0 被拒绝")
    }

    /**
     * 2026-10-24 续补轮（批次 foundation-next20b-20261024）新增：本轮 20 份基础缺卷
     * **逐一核对能真正绑上**，并核对**虚构身份**与**错节身份**都被拒。
     *
     * 与前两批同一套真实三步：投影出这个单元的任务 → `TaskScopes.of` 解析范围 →
     * `HorizonQuizCatalog.match` 匹配，并且必须拿到那 5 道题、每题都覆盖当前内容。
     * 任何一个单元匹配不到都要报出单元 id 与原因，不能只报一个总数。
     */
    @Test fun foundationNext20bBatchBindThroughTheNormalMatchPath() {
        val batch = listOf(
            "cs-118#1#1", "cs-097#1#1", "math-010#0#2", "cs-119#1#1", "math-011#0#2",
            "math-050#0#2", "cs-098#1#1", "math-012#0#2", "math-014#0#1", "math-051#0#1",
            "math-052#0#1", "math-060#0#1", "cs-085#0#1", "cs-100#0#1", "cs-120#1#1",
            "math-015#0#1", "cs-113#0#1", "cs-121#0#1", "math-016#0#1", "math-053#0#1"
        )
        val projection = FoundationHorizon.project(baseline(), from)
        val snapshot = baseline()
        val catalog = HorizonQuizCatalog.parse(
            File(assetsDir(), "horizon_task_quizzes.json").readText()
        )
        val byUnit = projection.tasks
            .filter { FoundationHorizon.isFoundationRound(it.kind) }
            .associateBy { FoundationHorizon.sourceField(it.customSource, "单元") }

        assertEquals("这一批应当正好 20 个单元", 20, batch.size)
        assertEquals("这一批的单元 id 不能重复", 20, batch.distinct().size)
        val unbound = mutableListOf<String>()
        val bound = mutableListOf<String>()
        batch.forEach { unit ->
            val task = byUnit[unit]
            if (task == null) {
                unbound += "$unit：这一轮根本没排进计划"
                return@forEach
            }
            val scope = TaskScopes.of(snapshot, task)
            if (scope == null) {
                unbound += "$unit：范围解析失败（no_scope）"
                return@forEach
            }
            if (scope.unitId != unit) {
                unbound += "$unit：解析出的单元是 ${scope.unitId}，与申报不一致"
                return@forEach
            }
            val paper = catalog.match(scope, task)
            if (paper == null) {
                unbound += "$unit：资产里没有匹配的卷（round=${scope.round}）"
                return@forEach
            }
            if (paper.questions.size != 5) {
                unbound += "$unit：匹配到的卷只有 ${paper.questions.size} 题"
                return@forEach
            }
            if (paper.questions.any { it.coversCurrent != true }) {
                unbound += "$unit：匹配到的卷里有不覆盖当前内容的题"
                return@forEach
            }
            if (paper.questions.map { it.id }.distinct().size != 5) {
                unbound += "$unit：匹配到的卷里题号重复"
                return@forEach
            }
            if (paper.taskId != "h6:$unit") {
                unbound += "$unit：匹配到的卷 taskId 是 ${paper.taskId}"
                return@forEach
            }
            bound += "$unit → ${paper.taskId}（${paper.kind}，${paper.questions.size} 题）"
        }
        bound.forEach { println("[绑定] $it") }
        assertEquals("以下单元没能通过正常入口绑上：", emptyList<String>(), unbound)
        assertEquals("绑定成功的单元数不对", 20, bound.size)

        // 这 20 份卷在资产里各出现一次、每份正好 5 题
        val newPapers = catalog.papers.filter { paper -> batch.any { paper.unitId == it } }
        assertEquals("资产里这批卷的份数不对", 20, newPapers.size)
        newPapers.forEach { paper ->
            assertEquals("${paper.unitId} 的题数不对", 5, paper.questions.size)
            assertEquals("${paper.unitId} 的 taskId 必须是 h6:<unitId>",
                "h6:${paper.unitId}", paper.taskId)
        }

        // 反例身份：虚构节点（math-998#0）与错节（math-006#0#99）都必须被拒。
        // 范围解析层拒掉、或匹配层拒掉，都算「被拒」；两层都没拒住才算失败。
        fun rejected(fakeUnit: String, templateUnit: String): String {
            val template = byUnit[templateUnit]
                ?: throw AssertionError("$fakeUnit：模板单元 $templateUnit 这一轮没排进计划，反例造不出来")
            val fakeTask = template.copy(
                id = "h6:$fakeUnit",
                nodeId = fakeUnit.substringBefore('#'),
                customSource = template.customSource.replace("单元：$templateUnit", "单元：$fakeUnit")
            )
            val fakeScope = TaskScopes.of(snapshot, fakeTask)
                ?: return "$fakeUnit：在范围解析层就被拒绝（no_scope）"
            assertNull("虚构/错节身份 $fakeUnit 不该匹配到任何卷", catalog.match(fakeScope, fakeTask))
            return "$fakeUnit：在卷匹配层被拒绝"
        }
        println("[绑定] 虚构身份 ${rejected("math-998#0", "math-010#0#2")}")
        println("[绑定] 错节身份 ${rejected("math-006#0#99", "math-006#0#1")}")
    }
}
