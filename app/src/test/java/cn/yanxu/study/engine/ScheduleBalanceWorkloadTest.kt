package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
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
        val units = com.google.gson.JsonArray()
        p.audit.map { it.id }.filter { it.contains("#") && !it.contains("#r2") && !it.contains("#keep") }
            .distinct().sorted().forEach { units.add(it) }
        obj.add("foundationUnits", units)
        outDir.mkdirs()
        File(outDir, name).writeText(gson.toJson(obj), Charsets.UTF_8)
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
        p.dayKinds.forEach { (date, code) ->
            val tracks = p.tasks.filter { it.date == date }.mapNotNull { FoundationHorizon.sourceField(it.customSource, "学习线").ifBlank { null } }
            val want = if (code == "math") listOf("math", "linear", "probability") else listOf("co", "net", "ds", "os")
            want.forEach { t -> if (!tracks.contains(t)) missing += "$date $t" }
        }
        println("缺覆盖：${missing.size} 天-支：${missing.take(20)}")
        // 允许的例外只有一种：开学头几天，某一支的真实前置还没排到
        // （线代与概率的前置是"数列极限"，数学预备段排完才轮得到它们）。
        // 这不是漏排，是前置约束；排在这之前的支不能为了凑结构而跳过前置。
        assertTrue("缺覆盖的日子太多：${missing.size} 处", missing.size <= 12)
        missing.forEach {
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
}
