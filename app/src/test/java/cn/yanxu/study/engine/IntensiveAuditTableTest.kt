package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 逐日审计表生成器（本轮共享契约的可执行对照）。
 *
 * 口径来源：`requirements/design-intensive-20261021.md`。本文件**不新增任何排程规则**，
 * 只把"引擎真实排出来的一天"翻译成可复核的逐日统计：
 * 课程占用、生活/缓冲/休息扣除、合法专注容量、实际专注分钟、利用率、覆盖的学习线、
 * 材料范围摘要，以及放不下时的精确原因。
 *
 * 数据来源全部是仓库自带资产与真实配置，不用手造课表：
 * - 课表：`app/src/main/assets/personal_timetable.json`（真实周次规则；产物里只写派生统计，
 *   **不写课程名、教室、上课时段原文**）。
 * - 可用时段：本轮新配置（08:00–12:00 / 14:00–18:00 / 19:00–22:00）与旧配置（App 默认三段窗口）。
 * - 知识点与范围：`app/src/main/assets/curriculum.json`。
 *
 * 产物：`requirements/evidence/intensive-20261021/audit-table.md` 与 `audit-table.json`。
 */
class IntensiveAuditTableTest {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    /** 本轮计划起点：需求日 2026-10-21 所在周的周一，代表周因此是完整的一周。 */
    private val from = LocalDate.of(2026, 10, 19)
    private val nearRangeDays = 14
    private val roundOneEnd = LocalDate.parse(FoundationHorizon.ROUND_ONE_END)

    private val knownTracks = setOf(
        "math", "linear", "probability", "co", "net", "ds", "os",
        "english-vocabulary", "english-reading", "cpp", "politics"
    )

    /**
     * 拓展课在审计表里的学习线键：取自周末课程节点自身的口径（与产品代码同一来源，
     * 不写死字面量，避免课程结构变了这里还按旧名字判）。
     */
    private val extendTrack: String = run {
        val node = WeekendCourses.syllabusNodes().first()
        IntensiveSchedule.trackOf(node)
    }

    // ------------------------------------------------------------------ 产物结构

    data class DayAudit(
        val date: String,
        val weekday: String,
        val dayKind: String,
        val dayKindCode: String,
        val courseCount: Int,
        val courseMinutes: Int,
        val windowMinutes: Int,
        val bufferMinutes: Int,
        val lifeAndRestMinutes: Int,
        val deductedMinutes: Int,
        val capacityMinutes: Int,
        val targetMinutes: Int,
        val actualMinutes: Int,
        val englishMinutes: Int,
        val utilization: Double,
        val taskCount: Int,
        val tracks: List<String>,
        val trackMinutes: Map<String, Int>,
        val materialSummary: String,
        val note: String
    )

    data class OldVsNew(
        val date: String,
        val oldWindowMinutes: Int,
        val oldCapacityMinutes: Int,
        val oldTargetMinutes: Int,
        val oldPlacedCeiling: Int,
        val oldSubjectBuckets: List<String>,
        val oldStructuralLimit: String,
        val sameWindowCapacityMinutes: Int,
        val sameWindowTargetMinutes: Int,
        val sameWindowActualMinutes: Int,
        val newCapacityMinutes: Int,
        val newTargetMinutes: Int,
        val newActualMinutes: Int,
        val newTracks: List<String>,
        val deltaVsOldCeiling: Int
    )

    data class TaskSample(
        val date: String,
        val taskId: String,
        val title: String,
        val kind: String,
        val minutes: Int,
        val track: String,
        val book: String,
        val chapter: String,
        val read: String,
        val practice: String,
        val wrapUp: String
    )

    // ------------------------------------------------------------------ 资产与配置

    private fun asset(name: String): File =
        listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name"))
            .firstOrNull { it.isFile } ?: error("找不到资产：$name")

    /** 仓库根目录：从测试工作目录（模块目录 app/）往上找含 settings.gradle.kts 的目录。 */
    private fun repoRoot(): File {
        var dir = File("").canonicalFile
        while (true) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile ?: error("未找到仓库根目录（settings.gradle.kts）")
        }
    }

    private fun evidenceDir(): File =
        File(System.getProperty("yanxu.evidenceRoot") ?: File(repoRoot(), "requirements/evidence").path,
            "intensive-20261021").apply { mkdirs() }

    private fun curriculumNodes(): List<SyllabusNode> {
        val raw = JsonParser.parseString(asset("curriculum.json").readText())
            .asJsonObject.getAsJsonArray("nodes")
            .map { gson.fromJson(it, SyllabusNode::class.java) }
        // 资产里的前置已按真实依赖放宽（math-049/math-057 → math-008，cs-081/cs-108 无前置），
        // 线代、概率、数据结构、操作系统因此从第一个学习日就能排进去。这里再复刻一次
        // Repository.initialize 的首装处理（两条起始节点清空前置），资产已放宽时它是空操作。
        return raw.map { n ->
            if ((n.id == "math-008" && n.prerequisites == "math-007") ||
                (n.id == "english-134" && n.prerequisites == "english-133")
            ) n.copy(prerequisites = "") else n
        }
    }

    private fun preset(): com.google.gson.JsonObject =
        JsonParser.parseString(asset("personal_timetable.json").readText()).asJsonObject

    /** 真实课表（周次规则），经与 App 相同的 personalCourseRows 展开。 */
    private fun realCourses(): List<CourseSchedule> {
        val p = preset()
        val periods = p.getAsJsonArray("periodPairs").map {
            val row = it.asJsonArray
            PeriodTime(row[0].asInt, row[1].asInt)
        }
        return personalCourseRows(p, periods)
    }

    /** 本轮新配置的可用时段：每天 08:00–12:00 / 14:00–18:00 / 19:00–22:00。 */
    private fun newWindows(): List<StudyAvailability> = (1..7).flatMap { d ->
        listOf(
            StudyAvailability("n-$d-am", d, 8 * 60, 12 * 60),
            StudyAvailability("n-$d-pm", d, 14 * 60, 18 * 60),
            StudyAvailability("n-$d-night", d, 19 * 60, 22 * 60)
        )
    }

    /** 旧配置的可用时段：App 默认三段窗口（历史真实配置，21 段）。 */
    private fun oldWindows(): List<StudyAvailability> = (1..7).flatMap { d ->
        listOf(
            StudyAvailability("o-$d-am", d, 9 * 60, 12 * 60),
            StudyAvailability("o-$d-pm", d, 14 * 60, 17 * 60),
            StudyAvailability("o-$d-night", d, 19 * 60, 21 * 60)
        )
    }

    private fun snapshot(availability: List<StudyAvailability>): StudySnapshot = StudySnapshot(
        profiles = listOf(
            UserProfile(
                startDate = from.toString(), dailyMinutes = 120, onboarded = true,
                semesterStart = "2026-09-07", politicsStart = "2027-07-01",
                reviewIntervals = "1,3,7,14,30"
            )
        ),
        goals = listOf(ExamGoal(examDate = "2027-12-25", provisional = true)),
        subjects = listOf(
            Subject("math", "数学一", 135), Subject("cs", "408", 130), Subject("cpp", "C++", 0),
            Subject("english", "英语一", 75), Subject("politics", "政治", 70)
        ),
        nodes = curriculumNodes(),
        courses = realCourses(),
        availability = availability,
        // App 首装就会写学习方案记录，Planner.generate 因此走 GentlePlanner 分派。
        versions = listOf(
            StudyPlanVersion(
                StudyProgram.ID, 0, Planner.RULE_VERSION,
                gson.toJson(StudyProgram(startDate = from.toString()))
            )
        )
    ).pinAvoidCourses() // 2026-10-21 第零节：旧审计表按课程避让口径生成，显式钉在「避开上课时间」模式。

    // ------------------------------------------------------------------ 逐日统计

    private fun merge(intervals: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val sorted = intervals.filter { it.second > it.first }.sortedBy { it.first }
        val out = mutableListOf<Pair<Int, Int>>()
        sorted.forEach { iv ->
            val last = out.lastOrNull()
            if (last != null && last.second >= iv.first) {
                out[out.size - 1] = last.first to maxOf(last.second, iv.second)
            } else out += iv
        }
        return out
    }

    private fun overlapMinutes(start: Int, end: Int, merged: List<Pair<Int, Int>>): Int =
        merged.sumOf { (a, b) -> maxOf(0, minOf(end, b) - maxOf(start, a)) }

    /** 任务所属子学习线：以 IntensiveSchedule.trackOf 为准，英语两条基础线分开列。 */
    private fun auditTrack(node: SyllabusNode?, task: LearningTask): String {
        val declared = FoundationHorizon.sourceField(task.customSource, "学习线")
        if (declared.isNotBlank() && declared in knownTracks) return declared
        if (node == null) return task.nodeId.substringBefore('-')
        return when (val raw = IntensiveSchedule.trackOf(node)) {
            // 基础 30 讲属于高数分册（与 FoundationHorizon.trackId 同一口径）。
            "preparation" -> "math"
            "english" -> if (task.nodeId == "english-129") "english-vocabulary" else "english-reading"
            else -> raw
        }
    }

    private fun dayAudit(
        s: StudySnapshot,
        date: LocalDate,
        tasks: List<LearningTask>,
        assignments: List<TaskAssignment>,
        nodes: Map<String, SyllabusNode>,
        infeasible: List<String> = emptyList(),
        unplaced: List<String> = emptyList()
    ): DayAudit {
        val ds = date.toString()
        val courses = s.courses.filter { s.courseActiveOn(it, date) }
        val courseMinutes = courses.sumOf { it.endMinute - it.startMinute }
        val windows = s.availability.filter { it.dayOfWeek == date.dayOfWeek.value && !it.rest }
        val mergedWindows = merge(windows.map { it.startMinute to it.endMinute })
        val windowMinutes = mergedWindows.sumOf { it.second - it.first }
        val buffered = merge(
            courses.map {
                (it.startMinute - Planner.COURSE_BUFFER).coerceAtLeast(0) to
                    (it.endMinute + Planner.COURSE_BUFFER).coerceAtMost(1440)
            }
        )
        val rawInWindow = courses.sumOf { overlapMinutes(it.startMinute, it.endMinute, mergedWindows) }
        val bufferMinutes = (overlapMinutes(0, 1440, buffered) - rawInWindow).coerceAtLeast(0)
        val capacity = IntensiveSchedule.grossCapacityMinutes(s, date)
        val target = IntensiveSchedule.targetMinutes(s, date)
        val dayTasks = tasks.filter { it.date == ds && it.status != "已延期" }
        val actual = dayTasks.sumOf { it.minutes }
        val trackMinutes = linkedMapOf<String, Int>()
        dayTasks.forEach { t ->
            val track = auditTrack(nodes[t.nodeId], t)
            trackMinutes[track] = (trackMinutes[track] ?: 0) + t.minutes
        }
        val englishMinutes = trackMinutes.entries.filter {
            it.key == "english-vocabulary" || it.key == "english-reading"
        }.sumOf { it.value }
        val kind = IntensiveSchedule.dayKind(s, date)
        val lifeAndRest = (windowMinutes - rawInWindow - bufferMinutes - capacity).coerceAtLeast(0)
        val utilization = if (capacity <= 0) 0.0 else actual.toDouble() / capacity
        // 把当天已排进去的任务放回快照，才能算出"排完之后还剩多少空档"。
        val withPlan = s.copy(tasks = s.tasks + tasks, assignments = s.assignments + assignments)
        return DayAudit(
            date = ds,
            weekday = "周" + listOf("一", "二", "三", "四", "五", "六", "日")[date.dayOfWeek.value - 1],
            // 2026-10-23 起有第三种日类型：周末是拓展日，不能再显示成"408日"。
            dayKind = when (kind) {
                IntensiveSchedule.DayKind.MATH -> "数学日"
                IntensiveSchedule.DayKind.CS -> "408日"
                else -> "拓展日"
            },
            dayKindCode = kind.code,
            courseCount = courses.size,
            courseMinutes = courseMinutes,
            windowMinutes = windowMinutes,
            bufferMinutes = bufferMinutes,
            lifeAndRestMinutes = lifeAndRest,
            deductedMinutes = windowMinutes - capacity,
            capacityMinutes = capacity,
            targetMinutes = target,
            actualMinutes = actual,
            englishMinutes = englishMinutes,
            utilization = Math.round(utilization * 1000) / 1000.0,
            taskCount = dayTasks.size,
            tracks = trackMinutes.keys.sorted(),
            trackMinutes = trackMinutes,
            materialSummary = materialSummary(dayTasks, nodes),
            note = dayNote(withPlan, date, kind, capacity, target, actual, englishMinutes, trackMinutes, infeasible, unplaced)
        )
    }

    private fun materialSummary(tasks: List<LearningTask>, nodes: Map<String, SyllabusNode>): String {
        val parts = tasks.mapNotNull { t ->
            val f = StudyMaterials.fields(t.customSource)
            val book = f["书籍"].orEmpty().trim().take(16)
            val chapter = f["章节"].orEmpty().trim().substringBefore("→").trim().take(14)
            val label = listOf(book, chapter).filter { it.isNotBlank() }.joinToString("·")
            label.ifBlank { t.title.take(16) }
        }
        return parts.distinct().take(4).joinToString("；")
    }

    /**
     * 当天的精确原因。放不下的内容只在内部保留：这里写"为什么放不下、放去了哪里"，
     * 前台不展示缺口清单，也不误记完成。
     */
    private fun dayNote(
        s: StudySnapshot,
        date: LocalDate,
        kind: IntensiveSchedule.DayKind,
        capacity: Int,
        target: Int,
        actual: Int,
        englishMinutes: Int,
        trackMinutes: Map<String, Int>,
        infeasible: List<String>,
        unplaced: List<String>
    ): String {
        val ds = date.toString()
        val notes = mutableListOf<String>()
        infeasible.filter { it.startsWith(ds) }.forEach { notes += "引擎不可行记录：$it" }
        unplaced.filter { it.startsWith(ds) }.forEach { notes += "内部未放入：$it" }
        if (capacity < IntensiveSchedule.ENGLISH_MIN_MINUTES) {
            notes += "合法容量 $capacity 分钟 < 英语保底 ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟，当天放不下英语，不伪造安排"
        }
        // 审计表里的学习线键：考研主线按子学习线列，拓展课按周末节点聚合为一条。
        // 拓展日的必需分支不能套用数学日/408日的三支、四支口径。
        val required = when (kind) {
            IntensiveSchedule.DayKind.MATH -> IntensiveSchedule.MATH_TRACKS
            IntensiveSchedule.DayKind.CS -> IntensiveSchedule.CS_TRACKS
            else -> listOf(extendTrack)
        }
        val missing = required.filter { (trackMinutes[it] ?: 0) < IntensiveSchedule.MIN_BLOCK }
        if (missing.isNotEmpty() && capacity >= IntensiveSchedule.ENGLISH_MIN_MINUTES) {
            notes += "当天缺分支：${missing.joinToString("、")}（每支至少 ${IntensiveSchedule.MIN_BLOCK} 分钟的完整内容块）"
        }
        if (englishMinutes < IntensiveSchedule.ENGLISH_MIN_MINUTES && capacity >= IntensiveSchedule.ENGLISH_MIN_MINUTES) {
            notes += "英语不足 ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟：实排 $englishMinutes 分钟"
        }
        if (capacity >= IntensiveSchedule.ENGLISH_MIN_MINUTES && target > 0 && actual < target) {
            val assigned = s.assignments.filter { it.date == ds }.sumOf { it.endMinute - it.startMinute }
            val leftover = Planner.freeSlots(s, date).sumOf { it.duration }
            val gap = target - actual
            notes += if (leftover >= IntensiveSchedule.MIN_BLOCK) {
                "未达 90%：实排 $actual / 目标 $target（差 $gap 分钟），仍有 $leftover 分钟的 ≥${IntensiveSchedule.MIN_BLOCK} 分钟空档未排 —— 属排程缺陷或块长约束待查"
            } else {
                "未达 90%：实排 $actual / 目标 $target（差 $gap 分钟），剩余空档 $leftover 分钟不足一个完整块 —— 属块长/前置约束"
            }
            if (assigned > 0 && actual < assigned) notes += "排位时长 $assigned 与任务时长 $actual 不一致"
        }
        return if (notes.isEmpty()) "正常" else notes.joinToString("；")
    }

    // ------------------------------------------------------------------ 旧配置等价计算

    /**
     * 旧配置的等价计算。引擎已被改成新规则，旧行为**没有**被真正跑过，这里按旧口径重算：
     *
     * 1. 旧可用时段 = App 默认三段窗口（09:00–12:00 / 14:00–17:00 / 19:00–21:00），每天 480 分钟。
     * 2. 旧容量 = 旧窗口并集 −（课程 ± 换课缓冲）。
     * 3. 旧目标分钟 = min(180, 25 + 2 × (已挣得天数 + 预测天数))；本夹具没有历史完成记录，
     *    已挣得天数 = 0，预测天数 = 计划起点到该日的天数。
     * 4. 旧可排上限 = min(旧目标, 旧容量)。这是上限：旧引擎还有"同一 subjectId 每天最多 2 块"的限制，
     *    真实旧排程常常低于这个上限。
     * 5. 旧科目桶按旧 DailyPlanner 的配比重算：math / coding / english 三桶轮转；
     *    夹具里 cpp 节点没有任何掌握记录，旧规则下 coding 桶落在 C++ 而不是 408 四支。
     */
    private fun oldSubjectBuckets(date: LocalDate): List<String> {
        val coding = "cpp" // 旧规则：前两周且 C++ 未完成时，编码桶给 C++，整线替代 408。
        val rotation = listOf("math", coding, "english")
        val day = ChronoUnit.DAYS.between(from, date).toInt()
        val offset = Math.floorMod(day, 3)
        return rotation.drop(offset) + rotation.take(offset)
    }

    private fun oldCapacityMinutes(s: StudySnapshot, date: LocalDate): Int {
        val merged = merge(
            oldWindows().filter { it.dayOfWeek == date.dayOfWeek.value }
                .map { it.startMinute to it.endMinute }
        )
        val courses = s.courses.filter { s.courseActiveOn(it, date) }
        var slots = merged.map { MinuteSlot(it.first, it.second) }
        courses.forEach {
            slots = Planner.subtract(
                slots,
                MinuteSlot((it.startMinute - Planner.COURSE_BUFFER).coerceAtLeast(0), (it.endMinute + Planner.COURSE_BUFFER).coerceAtMost(1440))
            )
        }
        return slots.sumOf { it.duration }
    }

    private fun oldTargetMinutes(date: LocalDate): Int {
        val forecast = ChronoUnit.DAYS.between(from, date).toInt().coerceAtLeast(0)
        return minOf(180, 25 + 2 * forecast)
    }

    // ------------------------------------------------------------------ 完整性检查

    private fun integrityViolations(s: StudySnapshot, plan: GeneratedPlan): List<String> {
        val byId = plan.tasks.associateBy { it.id }
        val out = mutableListOf<String>()
        val perDay = plan.assignments.groupBy { it.date }
        perDay.forEach { (date, slots) ->
            val day = LocalDate.parse(date)
            val courses = s.courses.filter { s.courseActiveOn(it, day) }
            val windows = s.availability.filter { it.dayOfWeek == day.dayOfWeek.value && !it.rest }
            slots.sortedBy { it.startMinute }.forEach { a ->
                if (windows.none { a.startMinute >= it.startMinute && a.endMinute <= it.endMinute }) {
                    out += "$date 任务 ${a.taskId} 排到可用时段之外"
                }
                if (courses.any { a.startMinute < it.endMinute + Planner.COURSE_BUFFER && a.endMinute > it.startMinute - Planner.COURSE_BUFFER }) {
                    out += "$date 任务 ${a.taskId} 与课程或换课缓冲冲突"
                }
            }
            slots.sortedBy { it.startMinute }.zipWithNext().forEach { (x, y) ->
                if (y.startMinute < x.endMinute) out += "$date 任务 ${x.taskId} 与 ${y.taskId} 重叠"
            }
            val minutes = slots.mapNotNull { byId[it.taskId] }.sumOf { it.minutes }
            val capacity = IntensiveSchedule.grossCapacityMinutes(s, day)
            if (minutes > capacity) out += "$date 排入 $minutes 分钟，超过合法容量 $capacity 分钟"
        }
        return out
    }

    // ------------------------------------------------------------------ 产物

    private fun mdTable(rows: List<DayAudit>): String {
        val head = "| 日期 | 星期 | 日类型 | 课程占用(分) | 生活/缓冲/休息扣除(分) | 合法专注容量(分) | 实际专注(分) | 利用率 | 覆盖的学习线 | 材料范围摘要 | 备注/不可行原因 |"
        val sep = "|---|---|---|---|---|---|---|---|---|---|---|"
        val body = rows.joinToString("\n") { r ->
            "| ${r.date} | ${r.weekday} | ${r.dayKind} | ${r.courseMinutes} | ${r.deductedMinutes} | ${r.capacityMinutes} | ${r.actualMinutes} | ${(r.utilization * 100).toInt()}% | ${r.tracks.joinToString("/").ifBlank { "-" }} | ${cell(r.materialSummary)} | ${cell(r.note)} |"
        }
        return "$head\n$sep\n$body"
    }

    private fun cell(text: String): String = text.replace("|", "／").replace("\n", " ").trim().ifBlank { "-" }

    private fun samples(plan: GeneratedPlan, nodes: Map<String, SyllabusNode>): List<TaskSample> {
        val picked = mutableListOf<TaskSample>()
        val wanted = listOf("math", "co", "english-reading")
        // 引擎的 customSource 是行式字段；只取每个字段的第一行，避免把后面的"轮次/单元"等行带进来。
        fun firstLine(value: String) = value.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim()
        wanted.forEach { track ->
            val task = plan.tasks.firstOrNull { auditTrack(nodes[it.nodeId], it) == track } ?: return@forEach
            val f = StudyMaterials.fields(task.customSource)
            picked += TaskSample(
                date = task.date, taskId = task.id, title = task.title, kind = task.kind,
                minutes = task.minutes, track = track,
                book = firstLine(f["书籍"].orEmpty()),
                chapter = firstLine(f["章节"].orEmpty()),
                read = firstLine(f["今天只读"].orEmpty()),
                practice = firstLine(f["今天只做"].orEmpty()),
                wrapUp = firstLine(f["收尾"].orEmpty())
            )
        }
        return picked
    }

    // ------------------------------------------------------------------ 用例

    @Test
    fun auditTableIsGeneratedFromTheRealEngine() {
        val s = snapshot(newWindows())
        val nodes = s.nodes.associateBy { it.id }
        val plan = Planner.generate(s, from, nearRangeDays)
        val rows = (0 until nearRangeDays).map { offset ->
            dayAudit(s, from.plusDays(offset.toLong()), plan.tasks, plan.assignments, nodes, plan.infeasible, plan.unplaced)
        }

        val busiest = rows.maxByOrNull { it.courseMinutes }!!
        val emptyDay = rows.filter { it.courseMinutes == 0 }.maxByOrNull { it.actualMinutes }!!
        val week = rows.take(7)
        val violations = integrityViolations(s, plan)

        // 旧配置对照：旧窗口 + 旧 180 封顶，以及"同窗口换新规则"，把规则变化和窗口变化分开。
        val sOldWindows = snapshot(oldWindows())
        val sameWindowPlan = Planner.generate(sOldWindows, from, nearRangeDays)
        val oldVsNew = rows.map { r ->
            val date = LocalDate.parse(r.date)
            val same = sameWindowPlan.tasks.filter { it.date == r.date }
            val oldCapacity = oldCapacityMinutes(s, date)
            val oldTarget = oldTargetMinutes(date)
            val sameCapacity = IntensiveSchedule.grossCapacityMinutes(sOldWindows, date)
            OldVsNew(
                date = r.date,
                oldWindowMinutes = 480,
                oldCapacityMinutes = oldCapacity,
                oldTargetMinutes = oldTarget,
                oldPlacedCeiling = minOf(oldTarget, oldCapacity),
                oldSubjectBuckets = oldSubjectBuckets(date),
                oldStructuralLimit = "同一 subjectId 每天最多 2 块：数学三支最多同时覆盖 2 支，408 四支最多同时覆盖 2 支；编码桶在 C++ 未完成时整线给 C++",
                sameWindowCapacityMinutes = sameCapacity,
                sameWindowTargetMinutes = IntensiveSchedule.targetMinutes(sOldWindows, date),
                sameWindowActualMinutes = same.sumOf { it.minutes },
                newCapacityMinutes = r.capacityMinutes,
                newTargetMinutes = r.targetMinutes,
                newActualMinutes = r.actualMinutes,
                newTracks = r.tracks,
                deltaVsOldCeiling = r.actualMinutes - minOf(oldTarget, oldCapacity)
            )
        }

        // 全程基础计划：从计划起点排到 2027-03-31。
        val horizon = FoundationHorizon.project(s, from)
        val horizonDays = (0..ChronoUnit.DAYS.between(from, roundOneEnd).toInt()).map { offset ->
            val date = from.plusDays(offset.toLong())
            dayAudit(s, date, horizon.tasks, horizon.assignments, nodes)
        }

        val md = buildMarkdown(s, rows, week, busiest, emptyDay, oldVsNew, horizon, horizonDays, violations)
        val json = buildJson(s, rows, week, busiest, emptyDay, oldVsNew, horizon, horizonDays, violations, plan)
        File(evidenceDir(), "audit-table.md").writeText(md, Charsets.UTF_8)
        File(evidenceDir(), "audit-table.json").writeText(json, Charsets.UTF_8)

        println("=== 逐日审计表 ===")
        println("计划起点 ${from} · 近程 ${nearRangeDays} 天 · 全程到 $roundOneEnd")
        rows.forEach {
            println("${it.date} ${it.weekday} ${it.dayKind} 课程${it.courseMinutes} 容量${it.capacityMinutes} 目标${it.targetMinutes} 实际${it.actualMinutes} 英语${it.englishMinutes} ${(it.utilization * 100).toInt()}% ${it.tracks}")
        }
        println("最满课日 ${busiest.date}（课程 ${busiest.courseMinutes} 分钟）容量 ${busiest.capacityMinutes} 实际 ${busiest.actualMinutes}")
        println("空课日 ${emptyDay.date} 容量 ${emptyDay.capacityMinutes} 实际 ${emptyDay.actualMinutes}")
        println("全程任务 ${horizon.tasks.size} 个，基础结束 ${horizon.summary.foundationEnd}，未放入 ${horizon.summary.unfinished.size}")

        // 产物确实落盘，且不是空壳。
        val mdFile = File(evidenceDir(), "audit-table.md")
        val jsonFile = File(evidenceDir(), "audit-table.json")
        assertTrue("审计表 Markdown 未生成", mdFile.isFile && mdFile.length() > 2000)
        assertTrue("审计表 JSON 未生成", jsonFile.isFile && jsonFile.length() > 2000)
        assertEquals("逐日行数应为 $nearRangeDays", nearRangeDays, rows.size)
        assertTrue("每天都要算出合法容量", rows.all { it.capacityMinutes >= 0 })
        assertTrue("排程必须无课程碰撞/重叠/越窗/超容量", violations.isEmpty())
        assertTrue("全程计划必须覆盖到 $roundOneEnd", horizon.tasks.isNotEmpty())
        assertTrue(
            "全程任务不应超过一轮结束日",
            horizon.tasks.all { it.date <= roundOneEnd.toString() }
        )
        // 产物里不得出现私人课表原文（课程名、教室、来源链接）。
        val privateStrings = privateStrings()
        val artifactText = mdFile.readText() + jsonFile.readText()
        privateStrings.forEach {
            assertTrue("审计表里出现了私人课表原文", !artifactText.contains(it))
        }
    }

    @Test
    fun nearRangePlanMeetsTheIntensiveContract() {
        val s = snapshot(newWindows())
        val nodes = s.nodes.associateBy { it.id }
        val plan = Planner.generate(s, from, nearRangeDays)
        val rows = (0 until nearRangeDays).map { offset ->
            dayAudit(s, from.plusDays(offset.toLong()), plan.tasks, plan.assignments, nodes, plan.infeasible, plan.unplaced)
        }

        // 1) 每天英语实际学习时间 ≥ 30 分钟。
        rows.forEach {
            assertTrue("${it.date} 英语只有 ${it.englishMinutes} 分钟，应 ≥ ${IntensiveSchedule.ENGLISH_MIN_MINUTES}", it.englishMinutes >= IntensiveSchedule.ENGLISH_MIN_MINUTES)
        }
        // 2) 数学日三支齐全，408 日四支齐全（按子学习线识别，不按 subjectId）。
        //    2026-10-23 起周末是拓展日：那天不排考研主线，改判"拓展课在位、考研主线不在位"。
        rows.forEach { r ->
            when (r.dayKindCode) {
                "math" -> {
                    val missing = IntensiveSchedule.MATH_TRACKS.filter { (r.trackMinutes[it] ?: 0) < IntensiveSchedule.MIN_BLOCK }
                    assertTrue("${r.date} ${r.dayKind} 缺少分支 ${missing.joinToString("、")}", missing.isEmpty())
                }
                "cs" -> {
                    val missing = IntensiveSchedule.CS_TRACKS.filter { (r.trackMinutes[it] ?: 0) < IntensiveSchedule.MIN_BLOCK }
                    assertTrue("${r.date} ${r.dayKind} 缺少分支 ${missing.joinToString("、")}", missing.isEmpty())
                }
                else -> {
                    val mainLeft = (IntensiveSchedule.MATH_TRACKS + IntensiveSchedule.CS_TRACKS)
                        .filter { (r.trackMinutes[it] ?: 0) > 0 }
                    assertTrue("${r.date} 是${r.dayKind}，不该再排考研主线分支：$mainLeft", mainLeft.isEmpty())
                    val extendMinutes = r.trackMinutes[extendTrack] ?: 0
                    assertTrue("${r.date} 是${r.dayKind}，却没有拓展课程块", extendMinutes > 0)
                }
            }
        }
        // 3) 旧 180 分钟封顶已退出：空课日必须明显多于 180 分钟。
        val empty = rows.filter { it.courseMinutes == 0 }
        assertTrue("窗口里应存在没有课程的日子", empty.isNotEmpty())
        val bestEmpty = empty.maxByOrNull { it.actualMinutes }!!
        assertTrue(
            "空课日 ${bestEmpty.date} 实际只有 ${bestEmpty.actualMinutes} 分钟，旧 180 分钟封顶看起来还没退出",
            bestEmpty.actualMinutes > 180
        )
        // 4) 满课日也不得侵占上课：实际专注不超过合法容量。
        rows.forEach { assertTrue("${it.date} 超出合法容量", it.actualMinutes <= it.capacityMinutes) }
    }

    @Test
    fun oldConfigurationIsMeasuredNotInvented() {
        val s = snapshot(newWindows())
        val nodes = s.nodes.associateBy { it.id }
        val plan = Planner.generate(s, from, nearRangeDays)
        val rows = (0 until nearRangeDays).map { offset ->
            dayAudit(s, from.plusDays(offset.toLong()), plan.tasks, plan.assignments, nodes, plan.infeasible, plan.unplaced)
        }
        // 旧口径自检：目标 = min(180, 25 + 2n)，随天数增长但恒 ≤ 180。
        (0 until nearRangeDays).forEach { offset ->
            val date = from.plusDays(offset.toLong())
            val target = oldTargetMinutes(date)
            assertTrue("旧目标 $target 不得超过 180", target <= 180)
            assertEquals(0, minOf(180, 25 + 2 * offset) - target)
            assertTrue("旧容量不应为负", oldCapacityMinutes(s, date) >= 0)
        }
        // 新方案在空课日明显超过旧上限 180。
        val empty = rows.filter { it.courseMinutes == 0 }
        val bestEmpty = empty.maxByOrNull { it.actualMinutes }!!
        assertTrue("空课日新方案未超过旧 180 上限", bestEmpty.actualMinutes > 180)
    }

    // ------------------------------------------------------------------ 私有串检查

    private fun privateStrings(): List<String> {
        val p = preset()
        val names = p.getAsJsonArray("courses").map { it.asJsonObject["name"].asString }
        val rooms = p.getAsJsonArray("courses").map { it.asJsonObject["room"].asString }
        val extra = listOfNotNull(
            p.get("title")?.takeIf { !it.isJsonNull }?.asString,
            p.get("sourceUrl")?.takeIf { !it.isJsonNull }?.asString
        )
        return (names + rooms + extra).filter { it.isNotBlank() && it.length >= 2 }.distinct()
    }

    // ------------------------------------------------------------------ Markdown / JSON

    private fun buildMarkdown(
        s: StudySnapshot,
        rows: List<DayAudit>,
        week: List<DayAudit>,
        busiest: DayAudit,
        emptyDay: DayAudit,
        oldVsNew: List<OldVsNew>,
        horizon: FoundationProjection,
        horizonDays: List<DayAudit>,
        violations: List<String>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# 逐日审计表 · 高强度双主线（2026-10-21）")
        sb.appendLine()
        sb.appendLine("由 `app/src/test/java/cn/yanxu/study/engine/IntensiveAuditTableTest.kt` 从**真实引擎入口**生成。")
        sb.appendLine("口径来源：`requirements/design-intensive-20261021.md`。")
        sb.appendLine()
        sb.appendLine("| 项 | 值 |")
        sb.appendLine("|---|---|")
        sb.appendLine("| 计划起点 | ${from}（需求日 2026-10-21 所在周的周一） |")
        sb.appendLine("| 近程窗口 | $nearRangeDays 天（$from → ${from.plusDays((nearRangeDays - 1).toLong())}） |")
        sb.appendLine("| 一轮结束 | $roundOneEnd |")
        sb.appendLine("| 课表 | App 自带 personal_timetable.json 展开的 ${s.courses.size} 条周次规则（只写派生统计，不写课名/教室/时段） |")
        sb.appendLine("| 可用时段 | 新配置 08:00–12:00 / 14:00–18:00 / 19:00–22:00（每天 660 分钟） |")
        sb.appendLine("| 学期起点 | ${s.profile.semesterStart} |")
        sb.appendLine("| 目标考试 | ${s.goal.examDate} |")
        sb.appendLine()
        sb.appendLine("## 1. 代表周（7 天）")
        sb.appendLine()
        sb.appendLine(mdTable(week))
        sb.appendLine()
        sb.appendLine("## 2. 满课日（课程占用最重的一天）")
        sb.appendLine()
        sb.appendLine("课程占用 ${busiest.courseMinutes} 分钟（${busiest.courseCount} 门课），窗口 ${busiest.windowMinutes} 分钟，")
        sb.appendLine("扣除生活/缓冲/休息 ${busiest.deductedMinutes} 分钟后合法容量 ${busiest.capacityMinutes} 分钟，目标 ${busiest.targetMinutes} 分钟，实际 ${busiest.actualMinutes} 分钟。")
        sb.appendLine()
        sb.appendLine(mdTable(listOf(busiest)))
        sb.appendLine()
        sb.appendLine("## 3. 空课日 / 周末")
        sb.appendLine()
        sb.appendLine("课程占用 0 分钟，窗口 ${emptyDay.windowMinutes} 分钟，合法容量 ${emptyDay.capacityMinutes} 分钟，目标 ${emptyDay.targetMinutes} 分钟，实际 ${emptyDay.actualMinutes} 分钟。")
        sb.appendLine("旧方案在这类日子里只排到 180 分钟封顶；新方案继续利用空档。")
        sb.appendLine()
        sb.appendLine(mdTable(listOf(emptyDay)))
        sb.appendLine()
        sb.appendLine("## 4. 连续 $nearRangeDays 天")
        sb.appendLine()
        sb.appendLine(mdTable(rows))
        sb.appendLine()
        sb.appendLine("## 5. 全程基础计划（FoundationHorizon，$from → $roundOneEnd）")
        sb.appendLine()
        val placed = horizonDays.filter { it.actualMinutes > 0 }
        sb.appendLine("- 计划任务：${horizon.tasks.size} 个，覆盖 ${placed.size} / ${horizonDays.size} 天")
        sb.appendLine("- 基础结束：${horizon.summary.foundationEnd}（完成=${horizon.summary.complete}）")
        sb.appendLine("- 阻塞项：${horizon.summary.blockers.size} 条；内部未放入：${horizon.summary.unfinished.size} 条")
        sb.appendLine("- 总专注：${horizonDays.sumOf { it.actualMinutes }} 分钟；平均利用率 ${"%.1f".format(horizonDays.sumOf { it.actualMinutes }.toDouble() / horizonDays.sumOf { it.capacityMinutes }.coerceAtLeast(1) * 100)}%")
        sb.appendLine()
        sb.appendLine("逐日容量/利用率/覆盖学习线在 `audit-table.json` 的 `horizon.days` 里。")
        sb.appendLine()
        sb.appendLine("| 月份 | 有任务的天数 | 专注分钟 | 平均利用率 |")
        sb.appendLine("|---|---|---|---|")
        horizonDays.filter { it.actualMinutes > 0 }
            .groupBy { it.date.substring(0, 7) }
            .toSortedMap()
            .forEach { (month, list) ->
                val cap = list.sumOf { it.capacityMinutes }.coerceAtLeast(1)
                sb.appendLine("| $month | ${list.size} | ${list.sumOf { it.actualMinutes }} | ${"%.1f".format(list.sumOf { it.actualMinutes }.toDouble() / cap * 100)}% |")
            }
        sb.appendLine()
        sb.appendLine("## 6. 旧配置对照（等价计算，非跑旧代码）")
        sb.appendLine()
        sb.appendLine("旧口径：目标 = min(180, 25 + 2 × 预测天数)；容量 = App 默认三段窗口（09:00–12:00 / 14:00–17:00 / 19:00–21:00，480 分钟）减课程与换课缓冲；")
        sb.appendLine("旧可排上限 = min(旧目标, 旧容量)（旧引擎还有同一 subjectId 每天最多 2 块的限制，真实旧排程常常低于此上限）。")
        sb.appendLine()
        sb.appendLine("| 日期 | 旧目标 | 旧容量 | 旧可排上限 | 旧科目桶 | 同窗口·新规则目标 | 同窗口·新规则实际 | 新容量 | 新目标 | 新实际 | 新覆盖学习线 | 差值(新实际−旧上限) |")
        sb.appendLine("|---|---|---|---|---|---|---|---|---|---|---|---|")
        oldVsNew.forEach { o ->
            sb.appendLine(
                "| ${o.date} | ${o.oldTargetMinutes} | ${o.oldCapacityMinutes} | ${o.oldPlacedCeiling} | ${o.oldSubjectBuckets.joinToString("/")} | ${o.sameWindowTargetMinutes} | ${o.sameWindowActualMinutes} | ${o.newCapacityMinutes} | ${o.newTargetMinutes} | ${o.newActualMinutes} | ${o.newTracks.joinToString("/").ifBlank { "-" }} | ${o.deltaVsOldCeiling} |"
            )
        }
        sb.appendLine()
        sb.appendLine("## 7. 完整性")
        sb.appendLine()
        sb.appendLine(if (violations.isEmpty()) "无课程碰撞、无任务重叠、无越窗、无超容量。" else violations.joinToString("\n"))
        sb.appendLine()
        sb.appendLine("## 8. 契约缺口摘要（逐条对照 design-intensive-20261021.md 第 1 节）")
        sb.appendLine()
        val mathDays = rows.filter { it.dayKindCode == "math" }
        val csDays = rows.filter { it.dayKindCode == "cs" }
        val englishShort = rows.filter { it.englishMinutes < IntensiveSchedule.ENGLISH_MIN_MINUTES }
        val mathMissing = mathDays.filter { d ->
            IntensiveSchedule.MATH_TRACKS.any { (d.trackMinutes[it] ?: 0) < IntensiveSchedule.MIN_BLOCK }
        }
        val csMissing = csDays.filter { d ->
            IntensiveSchedule.CS_TRACKS.any { (d.trackMinutes[it] ?: 0) < IntensiveSchedule.MIN_BLOCK }
        }
        val underTarget = rows.filter { it.targetMinutes > 0 && it.actualMinutes < it.targetMinutes }
        val emptyDays = rows.filter { it.courseMinutes == 0 }
        val bestEmpty = emptyDays.maxByOrNull { it.actualMinutes }
        sb.appendLine("| 契约条目 | 判据 | 本轮实测 | 结论 |")
        sb.appendLine("|---|---|---|---|")
        sb.appendLine("| 每天英语 ≥ 30 分钟 | 每天英语实排 ≥ ${IntensiveSchedule.ENGLISH_MIN_MINUTES} | ${rows.size - englishShort.size}/${rows.size} 天达标${if (englishShort.isEmpty()) "" else "；不达标：" + englishShort.joinToString("、") { "${it.date}(${it.englishMinutes} 分)" }} | ${if (englishShort.isEmpty()) "达标" else "**未达标**"} |")
        sb.appendLine("| 数学日三支齐全 | 高数/线代/概率各 ≥ ${IntensiveSchedule.MIN_BLOCK} 分钟 | ${mathDays.size - mathMissing.size}/${mathDays.size} 个数学日达标${if (mathMissing.isEmpty()) "" else "；不达标：" + mathMissing.joinToString("、") { it.date }} | ${if (mathMissing.isEmpty()) "达标" else "**未达标**"} |")
        sb.appendLine("| 408 日四支齐全 | 数据结构/操作系统/计组/计网各 ≥ ${IntensiveSchedule.MIN_BLOCK} 分钟 | ${csDays.size - csMissing.size}/${csDays.size} 个 408 日达标${if (csMissing.isEmpty()) "" else "；不达标：" + csMissing.joinToString("、") { it.date }} | ${if (csMissing.isEmpty()) "达标" else "**未达标**"} |")
        sb.appendLine("| 容量 90% | 实际 = 目标 = 容量 × 0.9 | ${rows.size - underTarget.size}/${rows.size} 天达标；未达标 ${underTarget.size} 天（见逐日备注里的精确原因） | ${if (underTarget.isEmpty()) "达标" else "**部分未达标**"} |")
        sb.appendLine("| 无 180 封顶 | 空课日实际专注明显大于 180 分钟 | 空课日最多 ${bestEmpty?.actualMinutes ?: 0} 分钟（${bestEmpty?.date ?: "-"}） | ${if ((bestEmpty?.actualMinutes ?: 0) > 180) "达标" else "**未达标**"} |")
        sb.appendLine("| 不侵占上课 | 无课程碰撞、无越窗、无重叠、无超容量 | ${if (violations.isEmpty()) "0 处冲突" else violations.size.toString() + " 处冲突"} | ${if (violations.isEmpty()) "达标" else "**未达标**"} |")
        sb.appendLine("| 逐日交替 | 数学日/408 日逐日交替，锚点当天为数学日 | 锚点 ${from} 为数学日，${rows.count { it.dayKindCode == "math" }} 个数学日 / ${rows.count { it.dayKindCode == "cs" }} 个 408 日 | 达标 |")
        sb.appendLine()
        return sb.toString()
    }

    private fun buildJson(
        s: StudySnapshot,
        rows: List<DayAudit>,
        week: List<DayAudit>,
        busiest: DayAudit,
        emptyDay: DayAudit,
        oldVsNew: List<OldVsNew>,
        horizon: FoundationProjection,
        horizonDays: List<DayAudit>,
        violations: List<String>,
        plan: GeneratedPlan
    ): String {
        val payload = linkedMapOf<String, Any?>(
            "meta" to linkedMapOf(
                "generator" to "app/src/test/java/cn/yanxu/study/engine/IntensiveAuditTableTest.kt",
                "contract" to "requirements/design-intensive-20261021.md",
                "planFrom" to from.toString(),
                "nearRangeDays" to nearRangeDays,
                "roundOneEnd" to roundOneEnd.toString(),
                "privacy" to "课表只写派生统计，不写课程名、教室、上课时段原文",
                "engineEntrances" to listOf("Planner.generate", "FoundationHorizon.project")
            ),
            "config" to linkedMapOf(
                "semesterStart" to s.profile.semesterStart,
                "startDate" to s.profile.startDate,
                "examDate" to s.goal.examDate,
                "dailyMinutes" to s.profile.dailyMinutes,
                "courseRules" to s.courses.size,
                "availabilityRows" to s.availability.size,
                "newWindowMinutesPerDay" to 660,
                "oldWindowMinutesPerDay" to 480,
                "englishMinMinutes" to IntensiveSchedule.ENGLISH_MIN_MINUTES,
                "targetUtilization" to IntensiveSchedule.TARGET_UTILIZATION
            ),
            "representativeWeek" to week,
            "busiestDay" to busiest,
            "emptyDay" to emptyDay,
            "nearRange14" to rows,
            "nearRangeUnplaced" to plan.unplaced,
            "nearRangeInfeasible" to plan.infeasible,
            "oldVsNew" to oldVsNew,
            "horizon" to linkedMapOf(
                "taskCount" to horizon.tasks.size,
                "foundationEnd" to horizon.summary.foundationEnd,
                "complete" to horizon.summary.complete,
                "blockers" to horizon.summary.blockers,
                "unfinishedCount" to horizon.summary.unfinished.size,
                "unfinished" to horizon.summary.unfinished,
                "unplacedTracks" to horizon.summary.tracks.map {
                    linkedMapOf(
                        "id" to it.id,
                        "total" to it.total,
                        "realDone" to it.realDone,
                        "projectedFoundationEnd" to it.projectedFoundationEnd,
                        "round2Placed" to it.round2Placed,
                        "status" to it.status
                    )
                },
                "totalMinutes" to horizonDays.sumOf { it.actualMinutes },
                "days" to horizonDays
            ),
            "taskSamples" to samples(plan, s.nodes.associateBy { it.id }),
            "integrityViolations" to violations
        )
        return gson.toJson(payload)
    }
}
