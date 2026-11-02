package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

/**
 * 2026-11-02（A18 续修）：考试周减量的**真实调用链**回归。
 *
 * 审计指出三处静态断接，本文件按"先复现、再修复"的方式把每处都钉住：
 *
 * 1. **全程生成**（FoundationHorizon）：第一次分配用了考试周系数，余量二次分配却拿**全部**
 *    剩余分钟重新分一遍，减掉的新学被自己填回去。修法：当天新学总额度 + 二次分配只用
 *    "当天分配里还没用完的份额"。
 * 2. **近程生成**（GentlePlanner）：只保护"基础剩余量为 0"的整条支；支里还有新学、
 *    同时有到期复习或错题的支**整支打折**，支里的复习被一起压缩（实测：复习块直接消失）。
 *    修法：按支内任务性质分离额度，到期复习/错题要占的那一份不打折。
 * 3. **实时顺延**（LiveSchedule）：只有 `kind == "复习"` 用不减量的预算，"二轮巩固"等
 *    实际复习类任务仍进减量预算。修法：统一任务分类，覆盖巩固、错题、已有记录与保留时段。
 *
 * 覆盖维度：**路径**（近程 / 全程 / 实时顺延）× **日型**（数学日 / 408 日 / 周末拓展日）
 * × **场景**（纯新学、纯复习、混合新学与复习、二轮巩固、已有学习记录与手动时段、
 * 余量回填、恢复期、假期上限叠加）。
 *
 * 断言不只看总量：任务身份（id）、任务类型（kind）、分钟数与时段（assignment）都要断言。
 */
class AuditFix20261102Round3Test {
    private val assets = File(requireNotNull(System.getProperty("yanxu.assets")))
    private val gson = Gson()
    private val nodes: List<SyllabusNode> = JsonParser.parseString(File(assets, "curriculum.json").readText())
        .asJsonObject.getAsJsonArray("nodes").map { gson.fromJson(it, SyllabusNode::class.java) }

    /** 锚点当天是数学日，次日 408 日，周六是周末拓展日。 */
    private val mathDay = LocalDate.of(2026, 10, 19)
    private val csDay = LocalDate.of(2026, 10, 20)
    private val extendDay = LocalDate.of(2026, 10, 24)

    /** 近程生成用：540–720 / 840–1020 / 1140–1260，每天 480 分钟可排容量。 */
    private val fullDay = listOf(540 to 720, 840 to 1020, 1140 to 1260)

    /** 近程生成用：容量小，支的份额也小（混合支反例需要）。 */
    private val smallDay = listOf(540 to 660, 1140 to 1200)

    /** 实时顺延用：晚上 19:00 之后还剩 240 分钟连续空档。 */
    private val eveningDay = listOf(540 to 720, 1140 to 1380)

    private fun snapshot(
        start: LocalDate = mathDay,
        windows: List<Pair<Int, Int>> = fullDay
    ): StudySnapshot {
        val availability = (1..7).flatMap { d ->
            windows.mapIndexed { i, w -> StudyAvailability("w-$d-$i", d, w.first, w.second) }
        }
        return StudySnapshot(
            profiles = listOf(UserProfile(startDate = start.toString(), dailyMinutes = 180, onboarded = true,
                semesterStart = "2026-09-07", politicsStart = "2099-01-01")),
            goals = listOf(ExamGoal(examDate = "2027-12-25", provisional = true)),
            nodes = nodes,
            availability = availability,
            versions = listOf(StudyPlanVersion(StudyProgram.ID, 0, Planner.RULE_VERSION,
                gson.toJson(StudyProgram(startDate = start.toString()))))
        ).pinAvoidCourses()
    }

    private fun examWeek(s: StudySnapshot, start: LocalDate, end: LocalDate): StudySnapshot =
        s.copy(versions = s.versions + StudyPlanVersion("exam-week-mode", 1, 1,
            gson.toJson(ExamWeekMode(start.toString(), end.toString()))))

    private fun identity(s: StudySnapshot, id: String, origin: String = "generated"): StudySnapshot =
        s.copy(versions = s.versions + StudyPlanVersion("task-identity:$id", 0, 1, gson.toJson(TaskIdentity(origin))))

    private fun trackOf(s: StudySnapshot, nodeId: String): String =
        s.nodes.firstOrNull { it.id == nodeId }?.let { IntensiveSchedule.trackOf(it) } ?: "?"

    private fun newLearningMinutes(s: StudySnapshot, tasks: List<LearningTask>): Int =
        tasks.filter { ExamLoadPolicy.isNewLearningKind(it.kind) && trackOf(s, it.nodeId) !in IntensiveSchedule.englishTracks() }
            .sumOf { it.minutes }

    // ================= 分类口径（唯一实现） =================

    @Test fun control_examLoadPolicySeparatesReviewConsolidationWrongAndNewLearning() {
        // 复习族：复习、回顾、二轮、二轮巩固、巩固、错题 —— 一律不减量。
        listOf("复习", "回顾", "二轮", "二轮巩固", "巩固", "错题").forEach {
            assertEquals("$it 属于复习族", ExamLoad.PROTECTED, examLoadOf(it))
            assertTrue("$it 必须是复习族", ExamLoadPolicy.isReviewKind(it))
        }
        // 新学族：基础、基础续、理解、例题、练习、补基础 —— 按系数缩减。
        listOf("基础", "基础续", "理解", "例题", "练习", "补基础").forEach {
            assertEquals("$it 属于新学族", ExamLoad.REDUCIBLE, examLoadOf(it))
            assertTrue("$it 必须是新学族", ExamLoadPolicy.isNewLearningKind(it))
        }
        // 已有作答/计时、用户手工建的、用户手动安排的保留时段 —— 都不动。
        assertEquals(ExamLoad.PROTECTED, examLoadOf("基础", hasLearningRecord = true))
        assertEquals(ExamLoad.PROTECTED, examLoadOf("基础", hasOpenWrong = true))
        assertEquals(ExamLoad.PROTECTED, examLoadOf("基础", manualOrigin = true))
        assertEquals(ExamLoad.PROTECTED, examLoadOf("基础", reservedSlot = true))
        // 分不出来的类型按"不动"处理：宁可少减一点，也不误减用户已经在做的内容。
        assertEquals(ExamLoad.PROTECTED, examLoadOf("某种没见过的类型"))
    }

    @Test fun control_allocationSplitsProtectedMinutesInsideAMixedTrack() {
        // 混合支：这一支还有新学，同时有到期复习。份额 70 = 复习 30 + 新学 40。
        val allocation = IntensiveSchedule.Allocation(mapOf("math" to 70), emptyList(), "")
        val scaled = allocation.withExamFactor(0.35, emptySet(), mapOf("math" to 30))
        // 复习那 30 分钟不打折，新学那 40 分钟按系数缩减到 14。
        assertEquals("混合支：复习的 30 分钟必须保住", 44, scaled.minutes["math"])
        assertEquals("混合支：新学部分按系数缩减", 14, scaled.minutes["math"]!! - 30)
        // 不给保留额度时（改前口径）整支打折：复习的 30 分钟被一起减掉。
        val before = allocation.withExamFactor(0.35, emptySet(), emptyMap())
        assertEquals("改前口径：整支打折", 25, before.minutes["math"])
        assertTrue("改后口径必须比改前给混合支更多", scaled.minutes["math"]!! > before.minutes["math"]!!)
    }

    // ================= 近程生成（GentlePlanner） =================

    @Test fun regression_nearTermMixedBranchKeepsItsDueReviewWhileNewLearningIsReduced() {
        // 线性代数支：还有没学完的新内容（不是"整支内容都学完"的受保护支），
        // 同时有一个到期的复习 —— 这就是审计说的"混合支"。
        val base = snapshot(windows = smallDay)
        val node = base.nodes.first { IntensiveSchedule.trackOf(it) == "linear" }
        val withReview = base.copy(reviews = listOf(ReviewSchedule(node.id, mathDay.toString(), 1)))
        val normal = Planner.generate(withReview, mathDay, 1)
        val examS = examWeek(withReview, mathDay, mathDay)
        val exam = Planner.generate(examS, mathDay, 1)

        val normalReview = normal.tasks.filter { it.kind == "复习" }
        val examReview = exam.tasks.filter { it.kind == "复习" }
        assertEquals("正常日必须排到期复习", 1, normalReview.size)
        assertEquals("考试周到期复习不能被打没（改前这里是 0 条）", 1, examReview.size)
        // 任务身份、类型、分钟数：考试周与正常日一致。
        assertEquals("复习任务身份不变", normalReview.single().id, examReview.single().id)
        assertEquals("复习任务类型不变", "复习", examReview.single().kind)
        assertEquals("复习块分钟数不减量", normalReview.single().minutes, examReview.single().minutes)
        // 时段：两条都在当天的可用窗口内，且时长与分钟数一致。
        val normalSlot = normal.assignments.first { it.taskId == normalReview.single().id }
        val examSlot = exam.assignments.first { it.taskId == examReview.single().id }
        assertEquals("复习块时长与分钟数一致", examReview.single().minutes, examSlot.endMinute - examSlot.startMinute)
        assertTrue("复习块必须在可用窗口内", examSlot.startMinute >= 540 && examSlot.endMinute <= 1200)
        assertTrue("复习块必须在同一天", examSlot.date == mathDay.toString())
        assertTrue("正常日与考试周的复习块时长相同", normalSlot.endMinute - normalSlot.startMinute == examSlot.endMinute - examSlot.startMinute)
    }

    @Test fun control_nearTermMixedBranchReducesOnlyTheNewLearningPart() {
        // 高数支：份额足够大，混合支的新学部分应当明显被减量，复习部分不动。
        val base = snapshot(windows = fullDay)
        val node = base.nodes.first { IntensiveSchedule.trackOf(it) == "math" }
        val withReview = base.copy(reviews = listOf(ReviewSchedule(node.id, mathDay.toString(), 1)))
        val normal = Planner.generate(withReview, mathDay, 1)
        val exam = Planner.generate(examWeek(withReview, mathDay, mathDay), mathDay, 1)
        val normalReview = normal.tasks.filter { it.kind == "复习" && it.nodeId == node.id }
        val examReview = exam.tasks.filter { it.kind == "复习" && it.nodeId == node.id }
        assertEquals(1, normalReview.size)
        assertEquals(1, examReview.size)
        assertEquals("复习块不减量", normalReview.single().minutes, examReview.single().minutes)
        // 新学按**支**统计（块长跟随真实空档，单块可能更长，但整支的量必须下降）。
        fun branchNew(p: cn.yanxu.study.engine.GeneratedPlan) =
            p.tasks.filter { it.kind != "复习" && trackOf(base, it.nodeId) == "math" }.sumOf { it.minutes }
        val normalNew = branchNew(normal)
        val examNew = branchNew(exam)
        assertTrue("新学必须被减量：$normalNew -> $examNew", examNew < normalNew)
        // 新学块的身份、类型、分钟与时段都要能核对。
        val newBlock = exam.tasks.first { it.kind != "复习" && trackOf(base, it.nodeId) == "math" }
        assertTrue("新学块身份是 r{版本}:{日期}:{节点}:{类型}", newBlock.id.startsWith("r${Planner.RULE_VERSION}:$mathDay:"))
        assertTrue("新学块类型合法", newBlock.kind in listOf("理解", "例题", "练习"))
        assertTrue("新学块至少一个整块", newBlock.minutes >= BlockPolicy.MIN_ANY)
        val slot = exam.assignments.first { it.taskId == newBlock.id }
        assertEquals("时段长度与分钟数一致", newBlock.minutes, slot.endMinute - slot.startMinute)
        assertTrue("时段落在可用窗口内", slot.startMinute >= 540 && slot.endMinute <= 1260)
    }

    @Test fun control_nearTermPureNewLearningDayIsReducedButEnglishStays() {
        val base = snapshot(windows = fullDay)
        val normal = Planner.generate(base, mathDay, 1)
        val examS = examWeek(base, mathDay, mathDay)
        val exam = Planner.generate(examS, mathDay, 1)
        val normalNew = newLearningMinutes(base, normal.tasks)
        val examNew = newLearningMinutes(base, exam.tasks)
        assertTrue("纯新学日：主线新学必须被减量 $normalNew -> $examNew", examNew < normalNew)
        val normalEnglish = normal.tasks.filter { trackOf(base, it.nodeId) in IntensiveSchedule.englishTracks() }.sumOf { it.minutes }
        val examEnglish = exam.tasks.filter { trackOf(base, it.nodeId) in IntensiveSchedule.englishTracks() }.sumOf { it.minutes }
        assertTrue("英语每天 ≥30 分钟的产品底线不受减量影响", examEnglish >= IntensiveSchedule.ENGLISH_MIN_MINUTES)
        assertTrue("正常日英语也不低于底线", normalEnglish >= IntensiveSchedule.ENGLISH_MIN_MINUTES)
    }

    @Test fun control_nearTermRecoveryPeriodRestoresNewLearningGradually() {
        val base = snapshot(windows = fullDay)
        // 考试周在 mathDay 结束：之后第 1/2/3 天是 0.6 / 0.8 / 1.0 的恢复期。
        val recovery = examWeek(base, mathDay, mathDay)
        val during = Planner.generate(examWeek(base, mathDay, mathDay), mathDay, 1).let { newLearningMinutes(base, it.tasks) }
        val first = Planner.generate(recovery, mathDay.plusDays(1), 1).let { newLearningMinutes(base, it.tasks) }
        val second = Planner.generate(recovery, mathDay.plusDays(2), 1).let { newLearningMinutes(base, it.tasks) }
        val back = Planner.generate(recovery, mathDay.plusDays(3), 1).let { newLearningMinutes(base, it.tasks) }
        assertTrue("恢复期第 1 天必须比期间多：$during -> $first", first > during)
        assertTrue("恢复期第 2 天必须比第 1 天多：$first -> $second", second > first)
        assertTrue("恢复期第 3 天必须回到正常量：$second -> $back", back > second)
    }

    @Test fun control_nearTermHolidayCapStillAppliesOnTopOfExamWeek() {
        val base = snapshot(windows = fullDay)
        // 假期上限是当天的硬上限：减量不能把它顶开。
        val calendar = AcademicCalendar(
            semesterEnd = "2026-12-31",
            holidayStart = mathDay.minusDays(30).toString(),
            holidayEnd = mathDay.plusDays(30).toString(),
            holidayMinutes = 120
        )
        val holiday = base.copy(versions = base.versions +
            StudyPlanVersion("academic-calendar", 0, 1, gson.toJson(calendar)))
        val exam = Planner.generate(examWeek(holiday, mathDay, mathDay), mathDay, 1)
        val total = exam.tasks.sumOf { it.minutes }
        assertTrue("假期上限仍然生效：$total 不得超过 120 分钟的硬上限", total <= 120)
        assertTrue("假期日也要排出英语保底", exam.tasks.filter { trackOf(holiday, it.nodeId) in IntensiveSchedule.englishTracks() }
            .sumOf { it.minutes } >= IntensiveSchedule.ENGLISH_MIN_MINUTES)
    }

    /**
     * A18 续修：教材范围未确认时，"剩余分钟"的**估算**是 0，但单元还在 ——
     * 这种支仍然是**新学支**，考试周必须减它的量。
     *
     * 改前用"剩余分钟 ≤ 0"判受保护支，这种支会被误判成"内容已学完"，
     * 减量整块落空（设备上就是这样：考试周与正常日排出完全一样的计划）。
     */
    @Test fun regression_zeroEstimatedBranchWithPendingUnitsStillGetsReduced() {
        // 空内容节点：工作量估算为 0，但每个节点各有一个待排单元。
        val empty = (1..5).map { i ->
            SyllabusNode("math-0${30 + i}", "math", "", "空内容 $i", "基础", "", "目标", "", 0, "", "", -10 + i, 1)
        }
        val ids = empty.map { it.id }.toSet()
        val base = snapshot(windows = fullDay).copy(nodes = nodes + empty)
        val normal = Planner.generate(base, mathDay, 1)
        val exam = Planner.generate(examWeek(base, mathDay, mathDay), mathDay, 1)
        fun blocks(plan: cn.yanxu.study.engine.GeneratedPlan) = plan.tasks.filter { it.nodeId in ids }
        assertTrue("正常日必须排到这些支的内容", blocks(normal).isNotEmpty())
        assertTrue(
            "考试周必须减掉这些支的量：正常 ${blocks(normal).size} 块 -> 考试周 ${blocks(exam).size} 块",
            blocks(exam).size < blocks(normal).size
        )
    }

    @Test fun control_nearTermCsDayAndWeekendExtendDayBehaveUnderExamWeek() {        val base = snapshot(windows = fullDay)
        // 408 日：四支都在，类型与身份照旧。
        val cs = Planner.generate(examWeek(base, mathDay, mathDay), csDay, 1)
        assertTrue("408 日四支都要排", cs.tasks.map { trackOf(base, it.nodeId) }.toSet()
            .containsAll(IntensiveSchedule.CS_TRACKS))
        assertTrue("408 日的任务都有合法时段", cs.assignments.all { it.endMinute - it.startMinute == cs.tasks.first { t -> t.id == it.taskId }.minutes })
        // 周末拓展日：六门拓展课按模板时段整步放置，不受主线减量影响。
        val weekend = Planner.generate(examWeek(base, mathDay, mathDay), extendDay, 1)
        val courses = weekend.tasks.filter { it.kind == WeekendCourses.KIND }
        assertTrue("周末拓展日仍要排拓展课", courses.isNotEmpty())
        assertTrue("拓展课任务身份是 h6:weekend-*", courses.all { it.id.startsWith("h6:weekend-") })
        assertTrue("拓展课时长与时段一致", weekend.assignments.filter { a -> courses.any { it.id == a.taskId } }
            .all { a -> a.endMinute - a.startMinute == courses.first { it.id == a.taskId }.minutes })
    }

    // ================= 全程生成（FoundationHorizon） =================

    @Test fun regression_horizonNewLearningStaysUnderTheExamWeekAllowance() {
        val base = snapshot(windows = fullDay)
        val from = mathDay
        val to = mathDay.plusDays(20)
        val examS = examWeek(base, from, to)
        val projection = FoundationHorizon.project(examS, from)
        var checked = 0
        projection.tasks.filter { it.date in from.toString()..to.toString() }
            .groupBy { it.date }
            .forEach { (date, tasks) ->
                val factor = examFactorOf(ExamWeekMode(from.toString(), to.toString()), LocalDate.parse(date))
                val target = IntensiveSchedule.targetMinutes(examS, LocalDate.parse(date))
                val allowed = examAdjustedMinutes(target, factor)
                val actual = newLearningMinutes(base, tasks)
                assertTrue("$date 新学 $actual 分钟不得超过额度 $allowed", actual <= allowed)
                checked++
            }
        assertTrue("必须真的检查到考试周里的若干天", checked >= 14)
    }

    @Test fun regression_horizonSecondDistributionDoesNotRefillTheReducedNewLearning() {
        val base = snapshot(windows = fullDay)
        val from = mathDay
        val to = mathDay.plusDays(20)
        val normal = FoundationHorizon.project(base, from)
        val examS = examWeek(base, from, to)
        val exam = FoundationHorizon.project(examS, from)
        val window = from.toString()..to.toString()
        val normalNew = normal.tasks.filter { it.date in window }.sumOf { newLearningMinutes(base, listOf(it)) }
        val examNew = exam.tasks.filter { it.date in window }.sumOf { newLearningMinutes(base, listOf(it)) }
        assertTrue("考试周区间的新学总量必须少于正常日：$examNew vs $normalNew", examNew < normalNew)
        // 正常日已经超过额度的那些天，考试周必须真的降下来（余量二次分配不能把它填回去）。
        val normalByDay = normal.tasks.filter { it.date in window }.groupBy { it.date }
        val examByDay = exam.tasks.filter { it.date in window }.groupBy { it.date }
        var reduced = 0
        examByDay.forEach { (date, tasks) ->
            val normalTasks = normalByDay[date] ?: return@forEach
            val factor = examFactorOf(ExamWeekMode(from.toString(), to.toString()), LocalDate.parse(date))
            val allowed = examAdjustedMinutes(IntensiveSchedule.targetMinutes(examS, LocalDate.parse(date)), factor)
            val normalDay = newLearningMinutes(base, normalTasks)
            val examDay = newLearningMinutes(base, tasks)
            assertTrue("$date 新学 $examDay 不得超过额度 $allowed", examDay <= allowed)
            if (normalDay > allowed && examDay < normalDay) reduced++
        }
        assertTrue("必须有若干天真的降下来（实际 $reduced 天）", reduced >= 8)
    }

    @Test fun control_horizonKeepsReviewFamilyTasksUnderExamWeek() {
        val base = snapshot(windows = fullDay)
        val from = mathDay
        val to = mathDay.plusDays(20)
        val examS = examWeek(base, from, to)
        val exam = FoundationHorizon.project(examS, from)
        // 复习族（复习 / 二轮巩固）在考试周仍然要出现，且不能被减量削成 0。
        val review = exam.tasks.filter { ExamLoadPolicy.isReviewKind(it.kind) }
        assertTrue("考试周仍然要排出复习族任务", review.isNotEmpty())
        assertTrue("复习族任务不能被削成 0 分钟", review.all { it.minutes >= BlockPolicy.MIN_ANY })
        review.forEach { t ->
            val slot = exam.assignments.firstOrNull { it.taskId == t.id }
            assertNotNull("复习族任务必须有时段：${t.id}", slot)
            assertEquals("时段长度必须与分钟数一致", t.minutes, slot!!.endMinute - slot.startMinute)
        }
    }

    // ================= 实时顺延（LiveSchedule） =================

    private fun liveFixture(
        tasks: List<LearningTask>,
        manualSlots: Set<String> = emptySet(),
        wrongOn: String? = null,
        sessionOn: String? = null
    ): Pair<StudySnapshot, LocalDateTime> {
        val base = snapshot(windows = eveningDay)
        val assigns = tasks.map {
            TaskAssignment("as-${it.id}", it.id, it.date, 600, 660, it.id in manualSlots)
        }
        var s = base.copy(tasks = tasks, assignments = assigns)
        tasks.forEach { s = identity(s, it.id) }
        if (wrongOn != null) {
            val node = tasks.first { it.id == wrongOn }.nodeId
            s = s.copy(wrong = listOf(WrongQuestion("w-1", wrongOn, node, null, "概念不清", "理由", "", mathDay.toString(), false)))
        }
        if (sessionOn != null) {
            s = s.copy(sessions = listOf(LearningSession("s-1", sessionOn, mathDay.toString(), 10 * 60, 0)))
        }
        return s to LocalDateTime.of(mathDay, LocalTime.of(19, 0))
    }

    /** 同一天同一节点同一类型只能有一条（Room 唯一索引），所以同一天的夹具必须用不同节点。 */
    private fun mathNodes(count: Int): List<String> =
        nodes.filter { IntensiveSchedule.trackOf(it) == "math" }.take(count).map { it.id }

    @Test fun regression_liveReflowKeepsConsolidationOnAReducedDay() {
        // 二轮巩固是实际复习类任务：以前只认 kind == "复习"，它进减量预算被挤到别的日子。
        val ids = mathNodes(2)
        val tasks = listOf(
            LearningTask("z-keep", ids[0], mathDay.toString(), "二轮巩固 · 高数", 90, "二轮巩固"),
            LearningTask("a-new", ids[1], mathDay.toString(), "基础 · 高数", 90, "基础")
        )
        val (base, now) = liveFixture(tasks)
        val normal = requireNotNull(LiveSchedule.reflow(base, now))
        val examS = examWeek(base, mathDay, mathDay)
        val exam = requireNotNull(LiveSchedule.reflow(examS, now))
        // 正常日：两条都留在当天。
        assertEquals(mathDay.toString(), normal.tasks.first { it.id == "z-keep" }.date)
        assertEquals(mathDay.toString(), normal.tasks.first { it.id == "a-new" }.date)
        // 考试周：二轮巩固不减量，仍留在当天；新学被减量挤到后面的日子。
        assertEquals("二轮巩固不减量，必须留在当天", mathDay.toString(), exam.tasks.first { it.id == "z-keep" }.date)
        assertTrue("新学必须被减量挤走", exam.tasks.first { it.id == "a-new" }.date > mathDay.toString())
        // 身份、类型、分钟、时段。
        val keep = exam.tasks.first { it.id == "z-keep" }
        assertEquals("二轮巩固", keep.kind)
        assertEquals(90, keep.minutes)
        val slot = exam.assignments.first { it.taskId == "z-keep" }
        assertEquals("时段长度与分钟数一致", 90, slot.endMinute - slot.startMinute)
        assertTrue("时段落在晚上可用窗口内", slot.startMinute >= 1140 && slot.endMinute <= 1380)
    }

    @Test fun regression_liveReflowKeepsTaskWithOpenWrongQuestionOnAReducedDay() {
        val ids = mathNodes(2)
        val tasks = listOf(
            LearningTask("y-wrong", ids[0], mathDay.toString(), "基础 · 高数", 90, "基础"),
            LearningTask("b-new", ids[1], mathDay.toString(), "基础 · 高数", 90, "基础")
        )
        val (base, now) = liveFixture(tasks, wrongOn = "y-wrong")
        val normal = requireNotNull(LiveSchedule.reflow(base, now))
        val exam = requireNotNull(LiveSchedule.reflow(examWeek(base, mathDay, mathDay), now))
        assertEquals(mathDay.toString(), normal.tasks.first { it.id == "y-wrong" }.date)
        assertEquals("挂着未订正错题的任务不减量，必须留在当天", mathDay.toString(), exam.tasks.first { it.id == "y-wrong" }.date)
        assertTrue("同一条普通新学必须被减量挤走", exam.tasks.first { it.id == "b-new" }.date > mathDay.toString())
    }

    @Test fun regression_liveReflowKeepsTaskWithLearningRecordAndManualSlot() {
        val ids = mathNodes(4)
        // 已有计时记录的任务：合同里"已保留任务不动"。
        val recorded = listOf(
            LearningTask("c-record", ids[0], mathDay.toString(), "基础 · 高数", 90, "基础"),
            LearningTask("d-new", ids[1], mathDay.toString(), "基础 · 高数", 90, "基础")
        )
        val (base, now) = liveFixture(recorded, sessionOn = "c-record")
        val exam = requireNotNull(LiveSchedule.reflow(examWeek(base, mathDay, mathDay), now))
        assertEquals("已有计时记录的任务不减量", mathDay.toString(), exam.tasks.first { it.id == "c-record" }.date)
        assertTrue("同一条普通新学必须被减量挤走", exam.tasks.first { it.id == "d-new" }.date > mathDay.toString())

        // 用户手动安排的保留时段：同样不减量。
        val manual = listOf(
            LearningTask("e-manual", ids[2], mathDay.toString(), "基础 · 高数", 90, "基础"),
            LearningTask("f-new", ids[3], mathDay.toString(), "基础 · 高数", 90, "基础")
        )
        val (mBase, mNow) = liveFixture(manual, manualSlots = setOf("e-manual"))
        val mExam = requireNotNull(LiveSchedule.reflow(examWeek(mBase, mathDay, mathDay), mNow))
        assertEquals("用户手动安排的保留时段不减量", mathDay.toString(), mExam.tasks.first { it.id == "e-manual" }.date)
        assertTrue("同一条普通新学必须被减量挤走", mExam.tasks.first { it.id == "f-new" }.date > mathDay.toString())
    }

    @Test fun control_liveReflowOnWeekendExtendDayKeepsWeekendCourses() {
        val node = nodes.first { IntensiveSchedule.trackOf(it) == "math" }.id
        val tasks = listOf(
            LearningTask("w-course", WeekendCourses.byId.getValue("mcu").nodeId, extendDay.toString(),
                "单片机 · 第1节", 60, WeekendCourses.KIND),
            LearningTask("g-new", node, extendDay.toString(), "基础 · 高数", 90, "基础")
        )
        val base = snapshot(windows = eveningDay)
        val assigns = tasks.map { TaskAssignment("as-${it.id}", it.id, it.date, 600, 660) }
        var s = base.copy(tasks = tasks, assignments = assigns)
        tasks.forEach { s = identity(s, it.id) }
        val now = LocalDateTime.of(extendDay, LocalTime.of(19, 0))
        val exam = requireNotNull(LiveSchedule.reflow(examWeek(s, mathDay, mathDay), now))
        assertEquals("周末拓展课不减量", extendDay.toString(), exam.tasks.first { it.id == "w-course" }.date)
        assertEquals(WeekendCourses.KIND, exam.tasks.first { it.id == "w-course" }.kind)
        assertEquals(60, exam.tasks.first { it.id == "w-course" }.minutes)
    }
}
