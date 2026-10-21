package cn.yanxu.study

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.ui.StudyTimerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * P02：墙钟与跨日的任务状态对账。
 *
 * 固定同一份历史真实配置（课表 36 条、可用时段 21 段、学期起点、日预算、学习方案），
 * **只改变 now 这一个因素**，分别在早晨、窗口临近结束、当日已无剩余空档、次日重开
 * 四个时点重排，然后逐条对账：
 *
 * 1. **没有无去向的消失**：上一轮还在计划里、且没有真实完成也没有延期的内容单元，
 *    这一轮要么仍在计划里，要么有明确的内部记录（未放入 / 一轮目标前没有排入）。
 * 2. **没有重复分配**：一个任务最多一条时段；时段与任务同一天、落在可用窗口内、
 *    互不重叠，也不压到课程和课前课后缓冲。
 * 3. **学习状态不因重排丢失**：已完成、已提交作答、有有效草稿的任务，
 *    重排后仍是完成、成绩还在、草稿还在；未开始的预测计划和已发生的学习记录分开处理。
 * 4. **放不下的内容只在内部保留**：可展示的说明里没有“放不下”的清单，
 *    内部记录里同一内容不重复累加，界面也不展示这份清单（PLAN06）。
 *
 * 时间通过 planFoundation/plan 的 now 参数注入，不改宿主时间，也不占用别人的设备。
 */
@RunWith(AndroidJUnit4::class)
class WallClockReconciliationTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val today: LocalDate = LocalDate.now()
    private val tag = "wallclock-212"

    @Before
    fun setUp() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.stopService(Intent(app, StudyTimerService::class.java))
        delay(250)
        StudyTimerService.task.value = null
        StudyTimerService.seconds.value = 0
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        app.database.clearAllTables()
        repo.initialize(false)
        applyHistoricalRealConfiguration()
    }

    /** 与重放测试同源：App 自带课表 + 默认三段窗口 + 导出过的学期/预算/方案。 */
    private suspend fun applyHistoricalRealConfiguration() {
        val preset = repo.personalTimetable()
        val pairs = preset.getAsJsonArray("periodPairs").map {
            val pair = it.asJsonArray
            PeriodTime(pair[0].asInt, pair[1].asInt)
        }
        repo.applyPersonalTimetable(pairs, preset["semesterStart"].asString)
        val s = repo.snapshot()
        repo.saveProfile(
            s.profile.copy(
                onboarded = true, startDate = "2026-10-18", dailyMinutes = 120,
                semesterStart = preset["semesterStart"].asString,
                politicsStart = "2027-07-01", reviewIntervals = "1,3,7,14,30"
            ),
            s.goal.copy(
                examDate = "2027-12-25", math = 135, cs = 130, english = 75, politics = 70,
                subjects = "101 / 201 / 301 / 408"
            )
        )
        repo.saveProgram(
            StudyProgram(enabled = true, startDate = "2026-10-18", initialMinutes = 180, dailyStep = 2, ceilingMinutes = 180),
            replan = false
        )
    }

    /** 内容单元身份：优先用计划里写的单元，其次用任务身份，最后退回任务号。 */
    private fun unitOf(t: LearningTask, s: StudySnapshot): String {
        val ident = s.identity(t)
        if (ident.parentId.isNotBlank()) return ident.parentId
        val written = FoundationHorizon.sourceField(t.customSource, "单元")
        if (written.isNotBlank()) return written
        return t.id.removePrefix("h6:")
    }

    /** 某个内容单元这一轮有没有被排进计划。 */
    private fun placedUnits(s: StudySnapshot): Set<String> =
        s.tasks.map { unitOf(it, s) }.filter { it.isNotBlank() }.toSet()

    /** 内部记录里提到的单元（含未放入）。 */
    private fun auditedUnits(s: StudySnapshot): Set<String> =
        s.record<List<ScopeRow>>(FoundationHorizon.AUDIT).orEmpty().map { it.id }.toSet()

    /** 当前轮的审计表（逐单元的去向：状态 + 原因）。 */
    private fun auditRows(s: StudySnapshot): List<ScopeRow> =
        s.record<List<ScopeRow>>(FoundationHorizon.AUDIT).orEmpty()

    /**
     * 二轮巩固的**内容身份**：`<节点>#<小节>#keep`。
     * 它的调度身份是 `<学习线>#keep#年-周`，两者在 2.0.10 起就是分开的：
     * 审计表按内容身份记录基础与二轮单元，二轮巩固的内容身份不在审计表里，
     * 由缺稿映射审计（219 / 183）逐行覆盖——这是已知且唯一的例外。
     */
    private fun isKeepContentId(id: String): Boolean = id.endsWith("#keep")

    /**
     * 二轮巩固的**周次调度身份**：`<学习线>#keep#年-周`。
     * 它每周都变，不是内容身份，不能混进内容单元的审计表冒充"有去向"。
     */
    private fun isKeepScheduledId(id: String): Boolean = id.contains("#keep#")

    /**
     * 词汇练习单元：`<节点>#practice#N`。
     * 它是词汇批次（`<节点>#vocab#N`）的练习步，不是独立的内容单元，
     * 审计表按批次记去向，所以练习步不单独出现在审计表里。
     */
    private fun isVocabPracticeId(id: String): Boolean = id.contains("#practice#")

    private fun dump(name: String, value: Any) {
        File(app.getExternalFilesDir(null), "$tag-$name.json")
            .writeText(repo.gson.toJson(value))
    }

    // ---------------------------------------------------------------- 用例 1

    /**
     * 四个时点重排，逐轮对账：没有无去向的消失、没有重复分配、学习状态不丢。
     */
    @Test
    fun wallClockRoundsKeepEveryUnitAccountedFor() = runBlocking(Dispatchers.IO) {
        val from = maxOf(today, LocalDate.parse(repo.snapshot().profile.startDate))
        val clocks = listOf(
            "当日早晨 09:00" to LocalDateTime.of(today, LocalTime.of(9, 0)),
            "窗口临近结束 16:40" to LocalDateTime.of(today, LocalTime.of(16, 40)),
            "当日末尾 19:30" to LocalDateTime.of(today, LocalTime.of(19, 30)),
            "次日重开 08:00" to LocalDateTime.of(today.plusDays(1), LocalTime.of(8, 0))
        )
        var previous: StudySnapshot? = null
        var previousLabel = ""
        val rounds = mutableListOf<Map<String, Any>>()
        val lostRounds = mutableListOf<Map<String, Any>>()
        for ((label, now) in clocks) {
            repo.planFoundation(from, now)
            val s = repo.snapshot()
            val placed = placedUnits(s)
            val audited = auditedUnits(s)
            // 当前轮审计表：基础与二轮单元逐个有去向，状态与原因必须与实际相符。
            val audit = auditRows(s)
            val auditById = audit.associateBy { it.id }
            // 命名空间纯净：二轮巩固的周次调度身份（<学习线>#keep#年-周）不是内容身份，
            // 不能混进内容单元的审计表冒充"有去向"。
            val keepScheduledIds = audit.map { it.id }.filter { isKeepScheduledId(it) }
            assertTrue(
                "审计表混进了二轮巩固的周次调度身份：$keepScheduledIds",
                keepScheduledIds.isEmpty()
            )
            // 审计表里有两类行：内容单元的去向，和"范围待核实/范围缺失"的提醒行。
            // 两者分开核对，不能把提醒行当成内容单元的去向，也不能反过来。
            val contentRows = audit.filter { !it.id.contains(":") && it.trackId != "未归类" }
            val noticeRows = audit.filter { it !in contentRows }
            // 内容单元：状态与原因必须齐全，不能只写一个词。
            contentRows.forEach { row ->
                assertTrue(
                    "去向状态必须明确（${row.id}）：${row.state}",
                    row.state in setOf("已完成", "已安排", "暂未安排")
                )
                assertTrue("去向原因不能为空（${row.id}）", row.reason.isNotBlank())
            }
            // 提醒行：同样必须有原因，不能只有状态。
            noticeRows.forEach { row ->
                assertTrue("提醒行必须写明原因（${row.id}）", row.reason.isNotBlank())
            }
            // 当前快照里真正有任务的内容单元。
            val taskUnits = s.tasks.map { unitOf(it, s) }.filter { it.isNotBlank() }.toSet()
            // 审计表说"已安排"的，库里必须真的有这个单元的任务，不能凭空写。
            val scheduledWithoutTask = audit.filter { it.state == "已安排" }.map { it.id }
                .filter { id -> !isKeepContentId(id) && id !in taskUnits }
            assertTrue(
                "审计表写成已安排，但库里没有这个单元的任何任务：$scheduledWithoutTask",
                scheduledWithoutTask.isEmpty()
            )
            // 审计表说"暂未安排"的，理由不能写着已排入。
            val pendingSayingScheduled = audit.filter { it.state == "暂未安排" }
                .filter { it.reason.contains("已排入") }.map { it.id }
            assertTrue(
                "审计表写成暂未安排，理由却写的是已排入：$pendingSayingScheduled",
                pendingSayingScheduled.isEmpty()
            )
            // 当前计划窗口里真正带时段的内容单元。
            val plannedUnits = s.assignments.filter { it.date >= from.toString() }
                .mapNotNull { a -> s.tasks.firstOrNull { it.id == a.taskId } }
                .map { unitOf(it, s) }.filter { it.isNotBlank() }.toSet()
            // 两类明确列出的例外：二轮巩固的内容身份、词汇练习步。
            // 它们不是审计表覆盖的内容单元，但也不能悄悄放过——数量与名单都要落盘。
            val plannedExcluded = plannedUnits.filter { isKeepContentId(it) || isVocabPracticeId(it) }
            val plannedTracked = plannedUnits - plannedExcluded.toSet()
            // 在计划里带时段的单元，审计表必须逐个有行。
            val missingRow = plannedTracked.filter { it !in auditById }
            assertTrue(
                "这些已排入计划的内容单元在当前轮审计表里没有去向：$missingRow",
                missingRow.isEmpty()
            )
            // 二轮单元的"已完成"必须有已完成的任务作依据
            // （基础单元的"已完成"来自纸书小节，不对应任务）。
            audit.filter { it.state == "已完成" && it.id.endsWith("#r2") }.forEach { row ->
                assertTrue(
                    "二轮单元写成已完成，但没有已完成的任务：${row.id}",
                    s.tasks.any { it.finished() && unitOf(it, s) == row.id }
                )
            }
            val assignments = s.assignments.groupBy { it.taskId }
            val duplicates = assignments.filter { it.value.size > 1 }.keys
            assertTrue("同一任务不能有多条时段（$label）：$duplicates", duplicates.isEmpty())
            // 时段与任务同一天，且落在可用窗口内
            val windows = s.availability.filter { !it.rest }
            s.assignments.forEach { a ->
                val task = s.tasks.firstOrNull { it.id == a.taskId }
                assertNotNull("时段指向不存在的任务：${a.taskId}（$label）", task)
                assertEquals("时段与任务必须同一天（$label）", task!!.date, a.date)
                val day = LocalDate.parse(a.date)
                val inWindow = windows.any {
                    it.dayOfWeek == day.dayOfWeek.value && it.startMinute <= a.startMinute && a.endMinute <= it.endMinute
                }
                assertTrue("时段越出可用窗口（$label）：$a", inWindow)
                // 不压到课程和课前课后缓冲
                s.courses.filter { s.courseActiveOn(it, day) }.forEach { c ->
                    val overlap = a.startMinute < c.endMinute + Planner.COURSE_BUFFER &&
                        a.endMinute > c.startMinute - Planner.COURSE_BUFFER
                    assertFalse("时段压到课程（$label）：$a vs ${c.name}", overlap)
                }
            }
            // 同一天的任务时段互不重叠
            s.assignments.groupBy { it.date }.forEach { (date, rows) ->
                val sorted = rows.sortedBy { it.startMinute }
                sorted.zipWithNext { x, y ->
                    assertTrue("同一天时段重叠（$label）：$date $x $y", y.startMinute >= x.endMinute)
                }
            }
            val previousSnapshot = previous
            if (previousSnapshot != null) {
                // 1) 没有无去向的消失
                //    上一轮在计划里的内容单元，这一轮要么仍在计划里，要么在**当前轮**审计表里有明确去向。
                //    旧写法减的是上一轮的审计表：审计表覆盖全部基础与二轮单元，减完必然为空，
                //    这条断言恒真、证明不了任何事；这里改成用当前轮审计表逐单元核对状态与原因。
                val lost = placedUnits(previousSnapshot) - placed
                val lostTracked = lost.filter { !isKeepContentId(it) && !isVocabPracticeId(it) }
                val noDestination = lostTracked.filter { it !in auditById }
                assertTrue(
                    "这些内容单元既不在计划里，当前轮审计表也没有去向：$noDestination",
                    noDestination.isEmpty()
                )
                lostTracked.forEach { u ->
                    val row = auditById.getValue(u)
                    // 它这一轮确实没被排进计划：状态只能是"暂未安排"或"已完成"，
                    // 写成"已安排"就与事实矛盾。
                    assertTrue(
                        "掉出计划的内容单元状态与实际不符（$u）：${row.state} / ${row.reason}",
                        row.state == "暂未安排" || row.state == "已完成"
                    )
                }
                lostRounds += mapOf("from" to previousLabel, "to" to label, "lost" to lost.sorted())
                // 2) 学习状态不因重排丢失
                previousSnapshot.tasks.filter { it.finished() }.forEach { done ->
                    val nowTask = s.tasks.firstOrNull { it.id == done.id }
                    assertNotNull("已完成的任务被重排删掉了（$previousLabel → $label）：${done.id}", nowTask)
                    assertTrue("已完成的任务不应退回未开始（$previousLabel → $label）：${done.id}", nowTask!!.finished())
                }
                val attemptIds = previousSnapshot.attempts.map { it.id }.toSet()
                val keptAttempts = s.attempts.map { it.id }.toSet()
                assertTrue("重排丢了作答记录（$previousLabel → $label）", attemptIds.all { it in keptAttempts })
                val draftIds = previousSnapshot.versions.filter { it.id.startsWith("quiz-draft:") }.map { it.id }.toSet()
                val keptDrafts = s.versions.filter { it.id.startsWith("quiz-draft:") }.map { it.id }.toSet()
                assertTrue("重排丢了答题草稿（$previousLabel → $label）", draftIds.all { it in keptDrafts })
            }
            rounds += mapOf(
                "clock" to label,
                "now" to now.toString(),
                "tasks" to s.tasks.size,
                "assignments" to s.assignments.size,
                "placedUnits" to placed.size,
                "auditedUnits" to audited.size,
                "placedSample" to placed.sorted().take(40),
                "round2Placed" to placed.filter { it.endsWith("#r2") }.sorted(),
                "keepPlaced" to placed.filter { it.contains("#keep#") }.sorted(),
                "auditSample" to audited.sorted().take(20),
                "auditRound2" to audited.filter { it.endsWith("#r2") }.sorted(),
                "auditStates" to audit.groupingBy { it.state }.eachCount(),
                "auditPendingSample" to audit.filter { it.state == "暂未安排" }.map { it.id to it.reason }.take(10),
                "plannedKeepContent" to plannedUnits.filter { isKeepContentId(it) }.sorted(),
                "plannedVocabPracticeCount" to plannedUnits.count { isVocabPracticeId(it) },
                "unfinished" to s.record<FoundationSummary>(FoundationHorizon.RECORD)?.unfinished.orEmpty().size
            )
            // 每轮都先落盘：断言失败时也要留下这一轮的完整状态，不能只留一句报错。
            dump("rounds", rounds)
            previous = s
            previousLabel = label
        }
        dump("rounds", rounds)
        dump("lostRounds", lostRounds)
        assertTrue("四个时点都必须真的排出计划", rounds.all { (it["tasks"] as Int) > 0 })
        // 1) 没有无去向的消失：
        //    基础与二轮单元由审计表逐个列出去向（已完成/已安排/暂未安排），
        //    每一轮都在循环里按**当前轮**审计表逐单元核对过状态与原因。
        //    唯一例外是"二轮巩固"的**周次调度身份**（<学习线>#keep#年-周）：
        //    它每周都变，本来就不是内容身份，不能用来判断内容有没有消失；
        //    二轮巩固的内容身份是 <节点>#<小节>#keep，由缺稿映射审计（219/183）逐行覆盖。
        // 每一轮里都已经逐单元核对过：掉出计划的单元在**当前轮**审计表里有明确去向
        // （有行、状态明确、原因非空），见循环内的断言。
        // 掉出计划本身是允许的——重排本来就会把挤不下的单元挪走；
        // 不允许的是"掉了却没人接"。
        // 这里做跨轮汇总，并把三类身份分开记账，不混成一张表。
        val lostAll = lostRounds.flatMap { (it["lost"] as List<*>) }.map { it.toString() }
        val lostTracked = lostAll.filterNot { isKeepContentId(it) || isVocabPracticeId(it) }
        val lostKeep = lostAll.filter { isKeepContentId(it) }
        val lostVocab = lostAll.filter { isVocabPracticeId(it) }
        val finalSnapshot = repo.snapshot()
        val finalPlaced = placedUnits(finalSnapshot)
        val finalAuditIds = auditRows(finalSnapshot).map { it.id }.toSet()
        val unexplained = lostTracked.filter { it !in finalPlaced && it !in finalAuditIds }
        assertTrue(
            "这些内容单元掉出计划后既不在计划里，也没有任何内部去向：$unexplained",
            unexplained.isEmpty()
        )
        // 二轮巩固与词汇练习步这两类例外必须显式记账，不能悄悄放过。
        dump("lostKeep", lostKeep)
        dump("lostVocabPractice", lostVocab)
    }

    // ---------------------------------------------------------------- 用例 2

    /**
     * 放不下的内容只在内部保留：可展示的说明里没有它，内部记录不重复累加，
     * 今日页也不展示这份清单（PLAN06）。
     */
    @Test
    fun unplacedContentStaysInternalAndIsNotShown() = runBlocking(Dispatchers.IO) {
        val from = maxOf(today, LocalDate.parse(repo.snapshot().profile.startDate))
        // 造一个真的"放不下"的场景：同一天三条**同科目**的到期复习。
        // 一天一个科目最多两块（BlockPolicy.MAX_BLOCKS_PER_SUBJECT），第三条必然放不下。
        // 前提是这些复习的前置知识已掌握，否则它们不会进入待排队列。
        repo.dao.putMastery(listOf(
            MasteryRecord("math-001", state = 3),
            MasteryRecord("math-002", state = 3),
            MasteryRecord("math-003", state = 3),
            MasteryRecord("math-004", state = 3),
            MasteryRecord("math-005", state = 3)
        ))
        repo.dao.putReviews(listOf(
            ReviewSchedule("math-001", today.toString()),
            ReviewSchedule("math-008", today.toString()),
            ReviewSchedule("math-006", today.toString())
        ))
        // 近程生成器（GentlePlanner）才会写“放不下”的说明；全程方案不写这一条。
        // 越晚排，当天越放不下；从最晚的时点开始试，取第一个真的放不下的时点。
        val clocks = listOf(
            "当日末尾 19:30" to LocalDateTime.of(today, LocalTime.of(19, 30)),
            "窗口临近结束 16:40" to LocalDateTime.of(today, LocalTime.of(16, 40)),
            "当日早晨 09:00" to LocalDateTime.of(today, LocalTime.of(9, 0))
        )
        var chosen = ""
        var chosenNow: LocalDateTime = clocks.last().second
        var unplaced = ""
        var note = ""
        var first: StudySnapshot? = null
        for ((label, now) in clocks) {
            repo.plan(from, recalculate = true, now = now)
            val s = repo.snapshot()
            val u = s.record<String>("plan-unplaced:$from").orEmpty()
            if (u.isNotBlank()) {
                chosen = label
                chosenNow = now
                unplaced = u
                note = s.record<String>("plan-note:$from").orEmpty()
                first = s
                break
            }
        }
        dump("unplacedProbe", mapOf("chosen" to chosen, "unplaced" to unplaced))
        assertTrue("这些时点里应当有放不下的内容，否则这条用例没有意义", unplaced.isNotBlank())
        assertFalse("可展示的说明里不能混进放不下的清单（PLAN06）", note.contains("待安排"))
        // 放不下的内容没有变成任务，也没有被误记完成
        assertTrue(
            "放不下的内容不应出现在任务里",
            first!!.tasks.none { it.title.contains("待安排") }
        )
        assertTrue(
            "放不下的内容不应被记成完成",
            first!!.tasks.none { it.status == "已完成" && it.title.contains("待安排") }
        )
        // 同一天再排一次：内部记录覆盖，不累加重复条目
        repo.plan(from, recalculate = true, now = chosenNow)
        val second = repo.snapshot()
        val lines = second.record<String>("plan-unplaced:$from").orEmpty()
            .lineSequence().filter { it.isNotBlank() }.toList()
        assertEquals("未放入记录里不应出现重复条目", lines.size, lines.distinct().size)
        assertFalse(
            "可展示的说明里仍然不能有放不下的清单（PLAN06）",
            second.record<String>("plan-note:$from").orEmpty().contains("待安排")
        )
        dump("unplaced", mapOf("first" to unplaced, "second" to lines))

        // 界面上不能出现“放不下的复习”这类清单
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(20000) {
                rule.onAllNodesWithText("今日", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            rule.waitForIdle()
            assertTrue(
                "今日页不应展示放不下的清单（PLAN06）",
                rule.onAllNodesWithText("今天放不下的复习", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "今日页不应出现“待安排”的放不下条目（PLAN06）",
                rule.onAllNodesWithText("待安排：", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            )
        }
    }
}
