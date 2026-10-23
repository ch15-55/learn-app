package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import org.junit.Assert.*
import org.junit.Test

/**
 * 2026-10-22 排程均衡：按剩余工作量分配，让各科基础完成日接近。
 *
 * 这个测试是**前后对照**的可复算入口：
 * 同一份输入（课程目录、默认完整窗口、默认「每天没有课」、基础进度从头）、
 * 同一时钟、同一起点（2026-10-22）、同一剩余基础范围与个人窗口，
 * 旧口径（[SchedulePolicy.legacy]）与新口径（[SchedulePolicy.current]）各跑一遍，
 * 逐支打印：真实完成量、待学基础范围、估计剩余分钟、每周实际分配分钟、
 * 预计基础结束日、进入二轮时间；再给七支最早/最晚结束日差、最后一门完成日、
 * 内部未放入数与原因、计划总量与日均量。
 *
 * 两份报告落在 `app/build/schedule-balance-20261022/`（构建目录，已被 .gitignore 覆盖）。
 */
class ScheduleBalanceWorkloadTest {
    private val gson = Gson()
    private val from = LocalDate.of(2026, 10, 22)
    private val outDir = File("build/schedule-balance-20261022")

    // ---------- 基线输入 ----------

    private fun curriculumNodes(): List<SyllabusNode> {
        val assets = File(requireNotNull(System.getProperty("yanxu.assets")))
        return JsonParser.parseString(File(assets, "curriculum.json").readText()).asJsonObject
            .getAsJsonArray("nodes")
            .map { gson.fromJson(it, SyllabusNode::class.java) }
    }

    /** 默认完整时间窗口、默认「每天没有课」、基础进度从头的同一份快照。 */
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

    // ---------- 报告 ----------

    private data class TrackRow(
        val id: String,
        val name: String,
        val units: Int,
        val done: Int,
        val remainingMinutes: Int,
        val foundationMinutes: Int,
        val reviewMinutes: Int,
        val weeklyMinutes: Int,
        val end: String,
        val round2Start: String,
        val tasks: Int
    )

    private val mainTracks = IntensiveSchedule.MATH_TRACKS + IntensiveSchedule.CS_TRACKS

    private fun rows(p: FoundationProjection): List<TrackRow> = p.summary.tracks
        .filter { it.id in mainTracks }
        .map { row ->
            val tasks = p.tasks.filter { FoundationHorizon.sourceField(it.customSource, "学习线") == row.id }
            val foundation = tasks.filter { FoundationHorizon.isFoundationRound(FoundationHorizon.sourceField(it.customSource, "轮次")) }
            TrackRow(
                id = row.id, name = row.name, units = row.total, done = row.realDone,
                remainingMinutes = row.remainingMinutes,
                foundationMinutes = foundation.sumOf { it.minutes },
                reviewMinutes = tasks.sumOf { it.minutes } - foundation.sumOf { it.minutes },
                weeklyMinutes = row.weeklyMinutes,
                end = row.projectedFoundationEnd,
                round2Start = row.projectedRound2Start,
                tasks = tasks.size
            )
        }

    private fun report(s: StudySnapshot, p: FoundationProjection, label: String): String {
        val rows = rows(p)
        val ends = rows.map { it.end }.filter { it.isNotBlank() }
        val foundationTasks = p.tasks.filter { FoundationHorizon.isFoundationRound(FoundationHorizon.sourceField(it.customSource, "轮次")) }
        val totalMinutes = p.tasks.sumOf { it.minutes }
        val days = p.tasks.map { it.date }.distinct().size
        val unplaced = p.audit.count { it.state == "暂未安排" && it.trackId in mainTracks && !it.id.contains("#r2") }
        val sb = StringBuilder()
        sb.appendLine("== $label ==")
        sb.appendLine("起点=$from  截止=${FoundationHorizon.ROUND_ONE_END}  计划任务=${p.tasks.size}  基础任务=${foundationTasks.size}  计划总分钟=$totalMinutes  天数=$days  日均=${if (days > 0) totalMinutes / days else 0}")
        sb.appendLine("预计基础结束=${p.summary.foundationEnd}  完成=${p.summary.complete}  七支内部未放入=$unplaced")
        sb.appendLine("支 | 名称 | 单元 | 完成 | 估计剩余分钟 | 基础分钟 | 复习分钟 | 每周分钟 | 任务数 | 预计基础结束 | 进入二轮")
        rows.forEach { r ->
            sb.appendLine("${r.id} | ${r.name} | ${r.units} | ${r.done} | ${r.remainingMinutes} | ${r.foundationMinutes} | ${r.reviewMinutes} | ${r.weeklyMinutes} | ${r.tasks} | ${r.end} | ${r.round2Start}")
        }
        if (ends.isNotEmpty()) {
            val earliest = ends.min()
            val latest = ends.max()
            sb.appendLine("最早结束=$earliest 最晚结束=$latest 相差=${ChronoUnit.DAYS.between(LocalDate.parse(earliest), LocalDate.parse(latest))} 天")
        }
        p.summary.blockers.forEach { sb.appendLine("阻塞：$it") }
        p.audit.filter { it.state == "暂未安排" && it.trackId in mainTracks && !it.id.contains("#r2") }.take(12).forEach {
            sb.appendLine("未放入：${it.id} ${it.reason}")
        }
        // 抽样几天：每天各支排了几块、用了多少分钟、离当天目标还差多少。
        listOf("2026-10-22", "2026-11-10", "2026-11-24").forEach { date ->
            val rowsOfDay = p.tasks.filter { it.date == date }
            if (rowsOfDay.isEmpty()) return@forEach
            val perTrackDay = rowsOfDay.groupBy { FoundationHorizon.sourceField(it.customSource, "学习线") }
                .map { (track, list) -> "$track ${list.size}块/${list.sumOf { it.minutes }}分" }
                .joinToString(" ")
            val target = IntensiveSchedule.targetMinutes(s, LocalDate.parse(date))
            sb.appendLine("抽样 $date（${p.dayKinds[date]}）：总 ${rowsOfDay.sumOf { it.minutes }} 分钟 / 目标 $target 分钟：$perTrackDay")
        }
        p.audit.filter { it.id.startsWith("capacity:") }.take(6).forEach { sb.appendLine("容量审计：${it.reason}") }
        return sb.toString()
    }

    private fun write(name: String, text: String) {
        outDir.mkdirs()
        File(outDir, name).writeText(text, Charsets.UTF_8)
        println(text)
    }

    /**
     * 机器可读的对照数据：给 [tools/verify_schedule_balance.py] 复核用。
     *
     * 文本报告给人看，JSON 给脚本读——脚本判定的每个结论都能回到这份数据，
     * 不依赖人读一遍表格。
     */
    private fun writeJson(name: String, s: StudySnapshot, p: FoundationProjection, label: String) {
        val rows = rows(p)
        val ends = rows.map { it.end }.filter { it.isNotBlank() }
        val foundationTasks = p.tasks.count { FoundationHorizon.isFoundationRound(FoundationHorizon.sourceField(it.customSource, "轮次")) }
        val days = p.tasks.map { it.date }.distinct().size
        val unplaced = p.audit.count { it.state == "暂未安排" && it.trackId in mainTracks && !it.id.contains("#r2") }
        val obj = com.google.gson.JsonObject()
        obj.addProperty("policy", label)
        obj.addProperty("start", from.toString())
        obj.addProperty("roundOneEnd", FoundationHorizon.ROUND_ONE_END)
        obj.addProperty("tasks", p.tasks.size)
        obj.addProperty("foundationTasks", foundationTasks)
        obj.addProperty("totalMinutes", p.tasks.sumOf { it.minutes })
        obj.addProperty("days", days)
        obj.addProperty("minutesPerDay", if (days > 0) p.tasks.sumOf { it.minutes } / days else 0)
        obj.addProperty("foundationEnd", p.summary.foundationEnd)
        obj.addProperty("complete", p.summary.complete)
        obj.addProperty("unplacedMain", unplaced)
        obj.addProperty("earliestEnd", ends.minOrNull().orEmpty())
        obj.addProperty("latestEnd", ends.maxOrNull().orEmpty())
        obj.addProperty("spreadDays", if (ends.isEmpty()) 0 else ChronoUnit.DAYS.between(LocalDate.parse(ends.min()), LocalDate.parse(ends.max())))
        val arr = com.google.gson.JsonArray()
        rows.forEach { r ->
            val o = com.google.gson.JsonObject()
            o.addProperty("id", r.id); o.addProperty("name", r.name); o.addProperty("units", r.units)
            o.addProperty("done", r.done); o.addProperty("remainingMinutes", r.remainingMinutes)
            o.addProperty("foundationMinutes", r.foundationMinutes); o.addProperty("reviewMinutes", r.reviewMinutes)
            o.addProperty("weeklyMinutes", r.weeklyMinutes); o.addProperty("tasks", r.tasks)
            o.addProperty(
                "foundationTasks",
                p.tasks.count {
                    FoundationHorizon.sourceField(it.customSource, "学习线") == r.id &&
                        FoundationHorizon.isFoundationRound(FoundationHorizon.sourceField(it.customSource, "轮次"))
                }
            )
            o.addProperty("end", r.end); o.addProperty("round2Start", r.round2Start)
            arr.add(o)
        }
        obj.add("tracks", arr)
        // 全部基础单元 id（含未排入的），供题库线核对哪些单元还没有五题卷。
        // 2026-10-24：不再用「含 # 且不含 #r2/#keep」的字符串粗筛——那个粗筛把
        // `weekend:<日期>#<序号>` 这类**周末拓展课排课说明行**（不是单元）算成了基础单元，
        // 造成 308/155 与 306/153 两套口径。改用投影台账给出的权威基础单元集合，
        // 并按 [FoundationUnitClassifier] 逐行分类、把排除项与原因一起报出来；
        // 认不出来的行进 unknown，必须查清，不许静默丢掉。
        val authoritativeFoundationIds = p.unitLedger.map { it.unitId }.toSet()
        val classification = FoundationUnitClassifier.classify(p.audit, authoritativeFoundationIds)
        val units = com.google.gson.JsonArray()
        classification.foundationUnits.forEach { units.add(it) }
        obj.add("foundationUnits", units)
        obj.add("foundationUnitClassification", classification.toJson())
        // 2026-10-22：逐单元工时守恒台账。外部脚本据此复算
        // placedMinutes + keptMinutes + residualMinutes == blockMinutes（未真实完成的单元）。
        val ledger = com.google.gson.JsonArray()
        p.unitLedger.forEach { u ->
            val o = com.google.gson.JsonObject()
            o.addProperty("unitId", u.unitId); o.addProperty("track", u.track)
            o.addProperty("blockMinutes", u.blockMinutes); o.addProperty("realDone", u.realDone)
            o.addProperty("placedMinutes", u.placedMinutes); o.addProperty("keptMinutes", u.keptMinutes)
            o.addProperty("residualMinutes", u.residualMinutes); o.addProperty("reason", u.reason)
            ledger.add(o)
        }
        obj.add("unitLedger", ledger)
        // 2026-10-22：逐日真实容量利用。分基础未结束阶段与二轮阶段，上限由真实窗口推导，
        // 不用旧算法日均 + 5 当判据。
        obj.add("daily", dailyJson(s, p))
        obj.add("stages", stagesJson(s, p))
        outDir.mkdirs()
        File(outDir, name).writeText(gson.toJson(obj), Charsets.UTF_8)
    }

    /**
     * 逐日容量利用表：当天**合法可排容量**、90% 目标、实际任务分钟、闲置分钟与内部原因。
     *
     * 分母是 [IntensiveSchedule.grossCapacityMinutes]——由真实窗口、个人挡期、
     * 休息日与间隔推导出来的合法容量，不是旧算法的日均。
     */
    private fun dailyJson(s: StudySnapshot, p: FoundationProjection): com.google.gson.JsonArray {
        val lastFoundation = p.summary.tracks
            .filter { it.id in mainTracks }
            .map { it.projectedFoundationEnd }.filter { it.isNotBlank() }.maxOrNull().orEmpty()
        val reasons = p.audit.filter { it.id.startsWith("capacity:") }.associate { it.nodeId to it.reason }
        val arr = com.google.gson.JsonArray()
        p.tasks.map { it.date }.distinct().sorted().forEach { date ->
            val d = LocalDate.parse(date)
            val tasks = p.tasks.filter { it.date == date }
            val actual = tasks.sumOf { it.minutes }
            val capacity = IntensiveSchedule.grossCapacityMinutes(s, d)
            val target = IntensiveSchedule.targetMinutes(s, d)
            val o = com.google.gson.JsonObject()
            o.addProperty("date", date)
            o.addProperty("stage", if (lastFoundation.isBlank() || date <= lastFoundation) "基础阶段" else "二轮阶段")
            o.addProperty("dayKind", p.dayKinds[date].orEmpty())
            o.addProperty("capacityMinutes", capacity)
            o.addProperty("targetMinutes", target)
            o.addProperty("actualMinutes", actual)
            o.addProperty("idleMinutes", max(0, capacity - actual))
            o.addProperty("shortfallMinutes", max(0, target - actual))
            o.addProperty("tasks", tasks.size)
            o.addProperty("tracks", tasks.mapNotNull { FoundationHorizon.sourceField(it.customSource, "学习线").ifBlank { null } }.distinct().sorted().joinToString(","))
            o.addProperty("reason", reasons[date].orEmpty())
            arr.add(o)
        }
        return arr
    }

    /** 两阶段各自的容量利用统计：天数、平均利用率、周分位、最满与最空的一天。 */
    private fun stagesJson(s: StudySnapshot, p: FoundationProjection): com.google.gson.JsonArray {
        val all = dailyJson(s, p).map { it.asJsonObject }
        val out = com.google.gson.JsonArray()
        listOf("基础阶段", "二轮阶段").forEach { stage ->
            val rows = all.filter { it.get("stage").asString == stage }
            if (rows.isEmpty()) {
                val empty = com.google.gson.JsonObject()
                empty.addProperty("stage", stage); empty.addProperty("days", 0)
                empty.addProperty("note", "该阶段没有学习日")
                out.add(empty)
                return@forEach
            }
            val rates = rows.map { it.get("actualMinutes").asInt.toDouble() / max(1, it.get("capacityMinutes").asInt) }.sorted()
            val fullest = rows.maxByOrNull { it.get("actualMinutes").asInt }!!
            val emptiest = rows.minByOrNull { it.get("actualMinutes").asInt }!!
            val o = com.google.gson.JsonObject()
            o.addProperty("stage", stage)
            o.addProperty("days", rows.size)
            o.addProperty("capacityMinutes", rows.sumOf { it.get("capacityMinutes").asInt })
            o.addProperty("targetMinutes", rows.sumOf { it.get("targetMinutes").asInt })
            o.addProperty("actualMinutes", rows.sumOf { it.get("actualMinutes").asInt })
            o.addProperty("idleMinutes", rows.sumOf { it.get("idleMinutes").asInt })
            o.addProperty("meanUtilization", String.format("%.3f", rates.average()))
            o.addProperty("p25Utilization", String.format("%.3f", rates[(rates.size * 0.25).toInt().coerceAtMost(rates.size - 1)]))
            o.addProperty("p50Utilization", String.format("%.3f", rates[rates.size / 2]))
            o.addProperty("p75Utilization", String.format("%.3f", rates[(rates.size * 0.75).toInt().coerceAtMost(rates.size - 1)]))
            o.addProperty("fullestDate", fullest.get("date").asString)
            o.addProperty("fullestActual", fullest.get("actualMinutes").asInt)
            o.addProperty("fullestReason", fullest.get("reason").asString)
            o.addProperty("emptiestDate", emptiest.get("date").asString)
            o.addProperty("emptiestActual", emptiest.get("actualMinutes").asInt)
            o.addProperty("emptiestReason", emptiest.get("reason").asString)
            out.add(o)
        }
        return out
    }

    // ---------- 用例 ----------

    @Test
    fun legacyAndNewOnTheSameInput() {
        val s = baseline()
        val legacy = FoundationHorizon.project(s, from, 0, SchedulePolicy.legacy)
        val current = FoundationHorizon.project(s, from, 0, SchedulePolicy.current)
        val legacyText = report(s, legacy, "旧口径（2026-10-22 之前）")
        val currentText = report(s, current, "新口径（按剩余工作量分配）")
        write("legacy.txt", legacyText)
        write("current.txt", currentText)
        writeJson("legacy.json", s, legacy, "legacy")
        writeJson("current.json", s, current, "current")

        val legacyRows = rows(legacy)
        val currentRows = rows(current)
        assertEquals("七条基础分支都要有行", 7, currentRows.size)

        // 1) 最后一门基础完成日：新的不能更晚。
        val legacyEnd = legacy.summary.foundationEnd
        val currentEnd = current.summary.foundationEnd
        assertTrue("新口径的最后一门基础不应晚于旧口径：旧 $legacyEnd，新 $currentEnd", currentEnd <= legacyEnd)

        // 2) 七支结束日差距：新的不能更大。
        val spread = { p: FoundationProjection ->
            val ends = rows(p).map { it.end }.filter { it.isNotBlank() }.map { LocalDate.parse(it) }
            if (ends.isEmpty()) 0 else ChronoUnit.DAYS.between(ends.min(), ends.max()).toInt()
        }
        assertTrue("新的结束日差距不应更大：旧 ${spread(legacy)} 天，新 ${spread(current)} 天", spread(current) <= spread(legacy))

        // 3) 长线（高数、计网）拿到更多**实质基础工作**：排出的基础块更多，而且没有留尾巴。
        //    注意旧口径的块长是"按当天份额凑满"（高数每块 90 分钟），
        //    新口径的块长是这一单元**真实需要**的时长，所以总分钟不比旧的多，
        //    但同样的分钟买到更多真实步骤，而且不留未排入的尾巴。
        listOf("math", "net").forEach { id ->
            val before = legacyRows.first { it.id == id }
            val after = currentRows.first { it.id == id }
            val beforeTasks = legacy.tasks.count { FoundationHorizon.sourceField(it.customSource, "学习线") == id && FoundationHorizon.isFoundationRound(FoundationHorizon.sourceField(it.customSource, "轮次")) }
            val afterTasks = current.tasks.count { FoundationHorizon.sourceField(it.customSource, "学习线") == id && FoundationHorizon.isFoundationRound(FoundationHorizon.sourceField(it.customSource, "轮次")) }
            assertTrue(
                "$id 的实质基础工作应增加：块 $beforeTasks → $afterTasks，基础分钟 ${before.foundationMinutes} → ${after.foundationMinutes}",
                afterTasks > beforeTasks || after.foundationMinutes > before.foundationMinutes
            )
            assertTrue("$id 的单元应排完：新口径排了 $afterTasks 块，估计剩余 ${after.remainingMinutes} 分钟", afterTasks >= after.units)
            assertTrue("$id 的基础结束日应提前：旧 ${before.end}，新 ${after.end}", after.end < before.end)
        }
        // 4) 范围没有被删减：新口径排出的基础单元数不少于旧口径，且七支没有未排入的尾巴。
        val legacyUnits = legacy.audit.count { it.state == "已安排" || it.state == "已完成" }
        val currentUnits = current.audit.count { it.state == "已安排" || it.state == "已完成" }
        assertTrue("新口径排出的基础单元数不应少于旧口径：旧 $legacyUnits，新 $currentUnits", currentUnits >= legacyUnits)
        val unplacedMain = current.audit.count { it.state == "暂未安排" && it.trackId in mainTracks && !it.id.contains("#r2") }
        assertEquals("七支不该有未排入的基础内容", 0, unplacedMain)

        // 5) 截止日期前放不下的内容，不许记成已完成。
        current.audit.filter { it.id.contains("#") }.forEach {
            assertNotEquals("未放入的内容不能记成已完成或已安排", "已完成", it.state)
        }
    }

    /**
     * 2026-10-24：基础单元集合必须**等于**权威台账，且每一行都归得类。
     *
     * 旧口径用「含 `#` 且不含 `#r2/#keep`」粗筛，把周末拓展课的排课说明行
     * `weekend:<日期>#<序号>` 当成了基础单元，308/155 与 306/153 两套口径就是这么来的。
     * 这里用同一次投影核对：分类后的基础单元集合与台账**逐个相同**，
     * 并且没有任何一行落在「无法判定」或「重复身份」里。
     */
    @Test
    fun foundationUnitSetMatchesTheAuthoritativeLedger() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        val authoritative = p.unitLedger.map { it.unitId }.toSet()
        val report = FoundationUnitClassifier.classify(p.audit, authoritative)

        assertEquals("基础单元集合与权威台账不一致", authoritative, report.foundationUnits.toSet())
        assertEquals("审计行数应当与读到的行数一致", p.audit.size, report.rowsRead)
        assertEquals("没有任何一行应当落在「无法判定」", emptyList<String>(), report.unknown)
        assertEquals("没有任何一行应当是重复身份", emptyList<String>(), report.duplicates)
        // 基础单元 id 里不该出现周末排课说明行的形态（用 `:` 分隔日期）。
        assertEquals(
            "基础单元集合里混进了周末排课说明行",
            emptyList<String>(),
            report.foundationUnits.filter { it.contains(":") }
        )
        // 每一行都要有分类与原因，不允许出现「没有说法」的行。
        report.rows.forEach { r ->
            assertTrue("${r.unitId} 没有分类理由", r.reason.isNotBlank())
        }
        println(
            "[分类] 审计行 ${report.rowsRead}，权威基础单元 ${report.foundationExpected}，" +
                "基础首步 ${report.count(FoundationUnitCategory.FOUNDATION_FIRST)}、" +
                "基础续步 ${report.count(FoundationUnitCategory.FOUNDATION_CONTINUE)}，" +
                "排除 ${report.excludedCount()}，无法判定 ${report.unknown.size}，重复 ${report.duplicates.size}"
        )
    }

    @Test
    fun workloadModelUsesRealExerciseCounts() {
        val node = curriculumNodes().first { it.id == "math-049" }
        assertEquals("行列式的教材练习是 5 个三四阶行列式", 5, TrackWorkload.exerciseItems(node.exercises))
        val plan = TrackWorkload.planFor(node, OwnedBooks.sections(node.id))
        assertEquals("线代整章不能再当成一个小节：按内容量切成多步", true, plan.sections.first().size >= 2)
        assertTrue("每一步都要能放进一个学习块", plan.sections.first().all { it <= TrackWorkload.SESSION_CONTENT_MINUTES })
        // 没有可数练习条目的知识点要标成估计，不能假装精确。
        val loose = curriculumNodes().first { it.id == "cs-095" }
        assertEquals(0, TrackWorkload.exerciseItems(loose.exercises))
        assertTrue(TrackWorkload.planFor(loose, OwnedBooks.sections(loose.id)).estimated)
        // 块长 = 内容 + 定制五题 + 订正，不超过单任务上限。
        assertTrue(TrackWorkload.blockMinutes(45) <= TrackWorkload.MAX_UNIT_MINUTES)
        assertEquals(45 + TrackWorkload.QUIZ_MINUTES + TrackWorkload.QUIZ_CORRECT_MINUTES, TrackWorkload.blockMinutes(45))
    }

    @Test
    fun sameDayContinuationIsOrderedAndDoesNotCollide() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        // 数据库唯一索引是 date+nodeId+kind：同一天同一知识点不能有两条同类型任务。
        val keys = p.tasks.map { Triple(it.date, it.nodeId, it.kind) }
        assertEquals("同一天同一知识点同类型只能有一条", keys.size, keys.distinct().size)
        // 续块必须接在当天前一块后面，不能并行、不能倒序。
        val byDate = p.assignments.groupBy { it.date }
        byDate.forEach { (_, slots) ->
            val ordered = slots.sortedBy { it.startMinute }
            ordered.zipWithNext().forEach { (a, b) ->
                assertTrue("同一天的两块不能重叠：$a 与 $b", b.startMinute >= a.endMinute)
            }
        }
        // 续块仍然是基础。
        val continues = p.tasks.filter { it.kind == FoundationHorizon.FOUNDATION_CONTINUE_KIND }
        continues.forEach {
            assertTrue("续块仍然属于基础轮次", FoundationHorizon.isFoundationRound(FoundationHorizon.sourceField(it.customSource, "轮次")))
        }
    }

    @Test
    fun everyStudyDayKeepsTheWholeTrack() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        val missing = mutableListOf<String>()
        val weekendLog = mutableListOf<String>()
        // 2026-10-23：拓展日的"缺课"只在**该门课当天确实还有内容没排**时才算缺。
        // 一门课的最后一节排完以后，后面的周末它本来就不该再出现——那是课程结束，不是漏排。
        // placedSoFar 是**累计**数：每门课每个周末推进一节，走到最后一节就该收工。
        val placedSoFar = mutableMapOf<String, Int>()
        val missingBefore = mutableMapOf<String, Int>()
        p.dayKinds.keys.sorted().forEach { date ->
            WeekendCourses.courses.forEach { course -> missingBefore["$date#${course.id}"] = placedSoFar[course.id] ?: 0 }
            p.tasks.filter { it.date == date && it.kind == WeekendCourses.KIND }.forEach { task ->
                val course = WeekendCourses.byId[FoundationHorizon.sourceField(task.customSource, "学习线")] ?: return@forEach
                placedSoFar[course.id] = (placedSoFar[course.id] ?: 0) + 1
            }
        }
        p.dayKinds.forEach { (date, code) ->
            val tracks = p.tasks.filter { it.date == date }.mapNotNull { FoundationHorizon.sourceField(it.customSource, "学习线").ifBlank { null } }
            // 周末是拓展日（code=extend）：当天排的是六门拓展课，不是考研主线，
            // 它的合同是"当天还有内容的几门课都排上了"，由 WeekendCoursesTest 覆盖时段与身份口径。
            if (code == IntensiveSchedule.DayKind.EXTEND.code) {
                val want = WeekendCourses.coursesOn(LocalDate.parse(date).dayOfWeek)
                weekendLog += "$date 排到${tracks.filter { t -> want.any { it.id == t } }} 应上${want.map { it.id }}"
                want.forEach { course ->
                    val before = missingBefore["$date#${course.id}"] ?: 0
                    val finished = before >= course.sections.size
                    if (!finished && course.id !in tracks) missing += "$date extend 缺 ${course.id}（已排 $before/${course.sections.size} 节）"
                }
                return@forEach
            }
            val want = if (code == "math") listOf("math", "linear", "probability") else listOf("co", "net", "ds", "os")
            want.forEach { t -> if (!tracks.contains(t)) missing += "$date $t" }
        }
        println("缺覆盖：${missing.size} 天-支（主线 ${missing.count { !it.contains(" extend ") }}，拓展 ${missing.count { it.contains(" extend ") }}）：${missing.take(20)}")
        // 逐周末台账落盘：JVM 测试报告里的多行消息会被截断，这里留一份可复算的原文。
        outDir.mkdirs()
        val unplaced = p.audit.filter { it.id.startsWith("weekend:") }
            .joinToString("\n") { "${it.nodeId} ${it.reason}" }
        File(outDir, "weekend-coverage.txt").writeText(
            "拓展日逐日覆盖（起点 $from）\n" + weekendLog.joinToString("\n") +
                "\n\n周末未排入原因：\n$unplaced\n\n缺覆盖：$missing\n",
            Charsets.UTF_8
        )
        // 允许的例外只有一种：开学头几天，某一支的真实前置还没排到
        // （线代与概率的前置是"数列极限"，数学预备段排完才轮得到它们）。
        // 这不是漏排，是前置约束；排在这之前的支不能为了凑结构而跳过前置。
        val mainMissing = missing.filterNot { it.contains(" extend ") }
        assertTrue("主线缺覆盖的日子太多：${mainMissing.size} 处 ${mainMissing.take(10)}", mainMissing.size <= 12)
        // 2026-10-23：周六三门课之间有前置链（STM32 第 n 节要求单片机前 2n 节先排过），
        // 因此某个周六合法地只上一门课。跳过本身不是缺陷，**跳过却没有原因**才是：
        // 每一次"当天还有内容却没排上"，都必须有一条可复算的内部说明。
        missing.filter { it.contains(" extend ") }.forEach { gap ->
            val date = gap.substringBefore(' ')
            val id = gap.substringAfter("缺 ").substringBefore("（")
            val courseName = WeekendCourses.byId[id]?.name ?: id
            val reasons = p.audit.filter { it.id.startsWith("weekend:$date#") }
                .map { it.reason }
                .filter { it.startsWith(courseName) }
            assertTrue("$date 的 $courseName 还有内容却没排上，必须有可复算原因，实际：$reasons", reasons.isNotEmpty())
        }
        // 可复算：六门课的每一节都真的排进了计划，没有一节被容量悄悄吃掉。
        WeekendCourses.courses.forEach { course ->
            val placed = p.tasks.count { it.kind == WeekendCourses.KIND && it.nodeId == course.nodeId }
            assertEquals("${course.name} 的小节应全部排进计划", course.sections.size, placed)
        }
        mainMissing.forEach {
            val date = LocalDate.parse(it.substringBefore(' '))
            assertTrue("前置未到的例外只应出现在开头：$it", !date.isAfter(from.plusDays(12)))
        }
    }

    @Test
    fun repeatProjectionIsStable() {
        val s = baseline()
        val a = FoundationHorizon.project(s, from, 0, SchedulePolicy.current)
        val b = FoundationHorizon.project(s, from, 0, SchedulePolicy.current)
        assertEquals(a.tasks.map { it.id }, b.tasks.map { it.id })
        assertEquals(a.tasks.map { it.date }, b.tasks.map { it.date })
        assertEquals(a.tasks.map { it.kind }, b.tasks.map { it.kind })
        assertEquals(a.tasks.map { it.customSource }, b.tasks.map { it.customSource })
        assertEquals(a.dayKinds, b.dayKinds)
    }

    @Test
    fun finishedWorkStaysAndRemainingShrinks() {
        val s = baseline()
        val first = FoundationHorizon.project(s, from, 0, SchedulePolicy.current)
        val node = curriculumNodes().first { it.id == "math-008" }
        val unit = "math-008#0"
        val doneTask = LearningTask(
            "h6:$unit", node.id, from.minusDays(1).toString(), "已学", 45, "基础", status = "已完成",
            customSource = "轮次：基础\n单元：$unit\n学习线：math"
        )
        val attempt = PracticeAttempt("att-1", doneTask.id, node.id, from.minusDays(1).toString(), 80, 0, "知识点小测")
        val identity = StudyPlanVersion("task-identity:${doneTask.id}", 0, 6, gson.toJson(TaskIdentity("horizon", unit, 0)))
        val progressed = s.copy(
            tasks = s.tasks + doneTask,
            attempts = s.attempts + attempt,
            versions = s.versions + identity
        )
        val p = FoundationHorizon.project(progressed, from, 0, SchedulePolicy.current)
        // 历史的完成记录、成绩与任务身份都留着，不被重排抹掉。
        assertTrue(p.tasks.none { it.id == doneTask.id })
        assertEquals(1, progressed.attempts.count { it.id == "att-1" })
        // 剩余量按真实剩余重算：已完成的单元不再计入。
        val before = first.summary.tracks.first { it.id == "math" }
        val after = p.summary.tracks.first { it.id == "math" }
        assertTrue("已完成后剩余分钟应减少：前 ${before.remainingMinutes}，后 ${after.remainingMinutes}", after.remainingMinutes < before.remainingMinutes)
    }

    @Test
    fun dailyCapacityIsRespected() {
        val s = baseline()
        val p = FoundationHorizon.project(s, from, 0, SchedulePolicy.current)
        p.tasks.groupBy { it.date }.forEach { (date, tasks) ->
            val total = tasks.sumOf { it.minutes }
            val capacity = IntensiveSchedule.grossCapacityMinutes(s, LocalDate.parse(date))
            val target = IntensiveSchedule.targetMinutes(s, LocalDate.parse(date))
            assertTrue("$date 排了 $total 分钟，超过目标 $target", total <= target)
            assertTrue("$date 排了 $total 分钟，超过容量 $capacity", total <= capacity)
        }
    }

    /**
     * 长线拿更多、短线不消失：按剩余工作量分配以后，
     * 高数拿到的分钟明显多于线代，而线代、概率每天仍有**一个完整的学习块**，
     * 不是被按比例分到二十分钟就消失。
     */
    @Test
    fun longLineGetsMoreWhileShortLinesKeepAMeaningfulBlock() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        val rows = rows(p)
        val math = rows.first { it.id == "math" }
        val linear = rows.first { it.id == "linear" }
        val probability = rows.first { it.id == "probability" }
        assertTrue("高数的每周分钟应明显多于线代：${math.weeklyMinutes} vs ${linear.weeklyMinutes}", math.weeklyMinutes > linear.weeklyMinutes)
        assertTrue("高数的每周分钟应明显多于概率：${math.weeklyMinutes} vs ${probability.weeklyMinutes}", math.weeklyMinutes > probability.weeklyMinutes)
        // 短线在自己的学习日上仍然拿到一个 ≥45 分钟的整块（二轮与巩固是 30 分钟的复习块，不在此列）。
        listOf("linear", "probability").forEach { track ->
            val days = p.tasks.filter {
                FoundationHorizon.sourceField(it.customSource, "学习线") == track &&
                    FoundationHorizon.isFoundationRound(FoundationHorizon.sourceField(it.customSource, "轮次"))
            }.groupBy { it.date }
            assertTrue("$track 一天都没有基础安排", days.isNotEmpty())
            days.forEach { (date, tasks) ->
                assertTrue("$date 的 $track 基础只有 ${tasks.sumOf { it.minutes }} 分钟", tasks.sumOf { it.minutes } >= IntensiveSchedule.MIN_MEANINGFUL_BLOCK)
            }
        }
    }

    /** 二轮与巩固排在基础完成之后的一天，不能和基础同一天。 */
    @Test
    fun roundTwoStartsAfterTheFoundationEnds() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        rows(p).forEach { row ->
            if (row.end.isBlank() || row.round2Start.isBlank()) return@forEach
            assertTrue("${row.id} 的二轮比基础结束还早：${row.round2Start} < ${row.end}", row.round2Start > row.end)
        }
    }

    /**
     * 内容不能无去向消失：每个基础单元都要在审计表里有去向，
     * 任务不能重叠、不能越窗、不能超出当天容量，也不能出现同一知识点同一天同类型两条。
     */
    @Test
    fun everyUnitHasADestinationAndNoOverlap() {
        val s = baseline()
        val p = FoundationHorizon.project(s, from, 0, SchedulePolicy.current)
        val unitIds = p.audit.map { it.id }.toSet()
        val scheduled = p.tasks.filter { FoundationHorizon.isFoundationRound(FoundationHorizon.sourceField(it.customSource, "轮次")) }
            .map { FoundationHorizon.sourceField(it.customSource, "单元") }.toSet()
        assertTrue("有基础单元既没排入也没有审计去向", scheduled.all { it in unitIds })
        assertEquals("同一天同一知识点同类型只能有一条", p.tasks.map { Triple(it.date, it.nodeId, it.kind) }.distinct().size, p.tasks.size)
        p.assignments.groupBy { it.date }.values.forEach { slots ->
            val ordered = slots.sortedBy { it.startMinute }
            ordered.zipWithNext().forEach { (a, b) ->
                assertTrue("$a 与 $b 重叠", b.startMinute >= a.endMinute)
            }
        }
        p.assignments.forEach { slot ->
            val windows = s.availability.filter { it.dayOfWeek == LocalDate.parse(slot.date).dayOfWeek.value }
            assertTrue(
                "任务越出了可用窗口：${slot.startMinute}-${slot.endMinute}",
                windows.any { slot.startMinute >= it.startMinute && slot.endMinute <= it.endMinute }
            )
        }
    }

    /**
     * 未来的学习日类型按**剩余工作量**选：数学组剩得多就多排数学日。
     * 但两条主线都必须保持出现频率，不允许连排一长串单科。
     */
    @Test
    fun futureDayKindsFollowTheRemainingWorkload() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        val days = p.dayKinds.filterKeys { it >= from.toString() }
        val mathDays = days.count { it.value == "math" }
        val csDays = days.count { it.value == "cs" }
        assertTrue("数学日与 408 日的次数差太大：$mathDays vs $csDays", kotlin.math.abs(mathDays - csDays) <= days.size / 3)
        assertTrue("数学日一行都没有", mathDays > 0)
        assertTrue("408 日一行都没有", csDays > 0)
        // 不连排超过 2 天（同类学习日最多连续两天）
        val ordered = days.toSortedMap().toList()
        ordered.windowed(3).forEach { (a, b, c) ->
            assertTrue("$a/$b/$c 连排 3 天同类学习日", !(a.second == b.second && b.second == c.second))
        }
    }

    // ---------- 2026-10-22 工时守恒：下面 5 组是新增闸门，反例必须真的失败 ----------

    /**
     * 正例：每个未被真实完成的基础单元都满足
     * `placedMinutes + keptMinutes + residualMinutes == blockMinutes`。
     * 七支合计也必须对得上：已排入 + 明确待排 == 模型剩余分钟。
     */
    @Test
    fun everyUnitConservesItsOwnMinutes() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        assertTrue("台账为空，守恒无法复算", p.unitLedger.isNotEmpty())
        p.unitLedger.filter { !it.realDone }.forEach { u ->
            assertEquals(
                "单元 ${u.unitId} 分钟不守恒：排入 ${u.placedMinutes} + 保留 ${u.keptMinutes} + 待排 ${u.residualMinutes}，应为 ${u.blockMinutes}",
                u.blockMinutes,
                u.placedMinutes + u.keptMinutes + u.residualMinutes
            )
        }
        rows(p).forEach { row ->
            val units = p.unitLedger.filter { it.track == row.id && !it.realDone }
            val model = units.sumOf { it.blockMinutes }
            val placed = units.sumOf { it.placedMinutes + it.keptMinutes }
            val residual = units.sumOf { it.residualMinutes }
            assertEquals("${row.id} 台账分钟与模型剩余分钟不一致：$model vs ${row.remainingMinutes}", row.remainingMinutes, model)
            assertEquals("${row.id} 排入 + 待排 != 模型剩余：$placed + $residual vs $model", model, placed + residual)
        }
    }

    /**
     * 反例一：单元 id 全都有，但分钟不足——旧行为正是这样把整步记成已覆盖的。
     * 现在排入的每一分钟都必须等于该单元整步，不允许出现中间值。
     */
    @Test
    fun placedUnitIsNeverTruncatedBelowItsWholeContent() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        val truncated = p.unitLedger.filter { !it.realDone && it.placedMinutes in 1 until it.blockMinutes }
        assertTrue("存在被裁短的基础单元：${truncated.map { "${it.unitId}:${it.placedMinutes}/${it.blockMinutes}" }.take(5)}", truncated.isEmpty())
    }

    /**
     * 反例二：空档装不下整步时必须整步留待排，并把剩余分钟显式留在台账里，
     * 不能排一个 45 分钟的残块就把 95 分钟的步骤记成已覆盖。
     */
    @Test
    fun aUnitThatCannotFitWholeStaysUnplacedWithExplicitResidual() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        val auditState = p.audit.associate { it.id to it.state }
        p.unitLedger.filter { it.placedMinutes == 0 && !it.realDone }.forEach { u ->
            assertEquals("未排入的单元 ${u.unitId} 必须把整步分钟留在 residual 上", u.blockMinutes, u.residualMinutes)
            assertNotEquals("未排入的单元 ${u.unitId} 不该记成已安排", "已安排", auditState[u.unitId])
            assertTrue("未排入的单元 ${u.unitId} 必须给内部可核对的原因：${u.reason}", u.reason.isNotBlank())
        }
    }

    /** 反例三：多个残片不能靠"每个都记成已安排"来凑数——按单元逐条对账，不许跨单元挪用。 */
    @Test
    fun noCrossUnitMinuteBorrowing() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        val byTask = p.tasks.associateBy { it.id.removePrefix("h6:") }
        p.unitLedger.filter { it.placedMinutes > 0 }.forEach { u ->
            val task = byTask[u.unitId]
            assertNotNull("台账说排入了 ${u.unitId}，计划里却没有对应任务", task)
            assertEquals("任务 ${u.unitId} 的分钟与台账不一致：${task!!.minutes} vs ${u.placedMinutes}", u.placedMinutes, task.minutes)
        }
    }

    /**
     * 反例四：已有真实部分完成时，已完成单元不计入剩余，也不该被当成待排残片；
     * 没完成的单元按真实剩余分钟守恒，不能因为"同一天已经排过一块"就整段算完成。
     */
    @Test
    fun realDoneUnitsAreNotCountedAsRemainingAndNotAsResidual() {
        val s = baseline()
        val node = curriculumNodes().first { it.id == "math-008" }
        val unit = "math-008#0"
        val doneTask = LearningTask(
            "h6:$unit", node.id, from.minusDays(1).toString(), "已学", 45, "基础", status = "已完成",
            customSource = "轮次：基础\n单元：$unit\n学习线：math"
        )
        val attempt = PracticeAttempt("att-c1", doneTask.id, node.id, from.minusDays(1).toString(), 80, 0, "知识点小测")
        val identity = StudyPlanVersion("task-identity:${doneTask.id}", 0, 6, gson.toJson(TaskIdentity("horizon", unit, 0)))
        val p = FoundationHorizon.project(
            s.copy(tasks = s.tasks + doneTask, attempts = s.attempts + attempt, versions = s.versions + identity),
            from, 0, SchedulePolicy.current
        )
        val row = p.unitLedger.first { it.unitId == unit }
        assertTrue("真实完成的单元必须标成 realDone", row.realDone)
        assertEquals("真实完成的单元不再有剩余分钟", 0, row.residualMinutes)
        p.unitLedger.filter { !it.realDone }.forEach { u ->
            assertEquals("未完成单元 ${u.unitId} 分钟不守恒", u.blockMinutes, u.placedMinutes + u.keptMinutes + u.residualMinutes)
        }
    }

    /**
     * 反例五：内部待排必须有真实原因，不许用重复空任务把分钟凑平，
     * 也不许把未排完的支用截止日冒充结束日。
     */
    @Test
    fun unplacedMinutesAreInternalOnlyWithRealReason() {
        val p = FoundationHorizon.project(baseline(), from, 0, SchedulePolicy.current)
        val residual = p.unitLedger.filter { !it.realDone }
        residual.filter { it.residualMinutes > 0 }.forEach {
            assertTrue("内部待排必须有原因：${it.unitId}", it.reason.contains("待排"))
        }
        val unplacedTracks = residual.filter { it.residualMinutes > 0 }.map { it.track }.distinct()
        unplacedTracks.forEach { track ->
            val row = p.summary.tracks.firstOrNull { it.id == track }
            if (row != null && residual.any { it.track == track && it.residualMinutes > 0 }) {
                val claimed = p.audit.count { it.trackId == track && it.state == "已安排" && it.id in residual.map { r -> r.unitId } }
                val actual = residual.count { it.track == track && it.residualMinutes > 0 }
                assertEquals("$track 有 $actual 个单元仍有内部待排分钟，不该同时被记成已安排", 0, claimed)
            }
        }
    }
}
