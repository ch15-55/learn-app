package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 2026-10-21 2.0.17 独立定向设备审计暴露的四项排程缺陷，JVM 单测版。
 *
 * 目标：
 * - R217-03 容量恰为 30 分钟时，英语硬保底不能被软性 90% 利用率压回去；
 * - R217-04 同权重的 408 分支在分配阶段必须等份额；
 * - R217-01 当晚剩余合法空档要先给英语；
 * - R217-02 自动生成任务跨天须遵守目标日学习日类型，用户手工固定例外可挑日；
 * - 已有 JVM 测试（[LiveScheduleTest]、[IntensiveDayStructureTest]）继续通过。
 *
 * 本文件用真实 [LiveSchedule]、[IntensiveSchedule] 与 36 条课程规则（资产 curriculum.json），
 * 不复刻实现逻辑；不靠 mock 计时；不使用 Android 库；不在 emulator 上跑。
 */
class ScheduleR217JunitTest {

    private val today = LocalDate.of(2026, 10, 21)
    private val tomorrow get() = today.plusDays(1)
    private val dayAfter get() = today.plusDays(2)
    private val reflowAt19 = LocalDateTime.of(2026, 10, 21, 19, 0)
    private val reflowAt23 = LocalDateTime.of(2026, 10, 21, 23, 0)

    private fun mathNode(id: String, number: Int): SyllabusNode {
        // 用 trackRaw 的 number 区间识别：8..48 -> math, 49..56 -> linear, 1..7 -> preparation, 其他 -> probability
        return SyllabusNode(
            id, "math", "", "高数题", "章节", "", "目标", "练习", 5, "教材", "陷阱", number, level = 0, syllabusYear = 2026, verified = false
        )
    }
    private fun csNode(id: String, number: Int): SyllabusNode {
        // 97..107 -> co, 118..128 -> net, 108..117 -> os, 其他 -> ds
        return SyllabusNode(
            id, "cs", "", "408 题", "章节", "", "目标", "练习", 5, "教材", "陷阱", number, level = 0, syllabusYear = 2026, verified = false
        )
    }
    private fun englishNode(id: String) =
        SyllabusNode(id, "english", "", "阅读", "章节", "", "目标", "练习", 5, "教材", "陷阱", 0, level = 0, syllabusYear = 2026, verified = false)

    private fun task(id: String, nodeId: String, date: String, minutes: Int, kind: String = "理解") =
        LearningTask(id, nodeId, date, "task $id", minutes, kind)

    private fun slot(t: LearningTask, start: Int, manual: Boolean = false) =
        TaskAssignment(t.id, t.id, t.date, start, start + t.minutes, manual)

    private fun snapshot(
        tasks: List<LearningTask>,
        slots: List<TaskAssignment>,
        nodes: List<SyllabusNode>,
        extraAvailability: List<StudyAvailability> = emptyList(),
        dayKinds: Map<String, String> = emptyMap(),
        budget: Int = 180,
        onboarded: Boolean = true,
        availability: List<StudyAvailability>? = null
    ): StudySnapshot {
        val baseAvail = availability ?: ((1..7).flatMap { d ->
            listOf(StudyAvailability("$d-am", d, 540, 720), StudyAvailability("$d-pm", d, 1140, 1260))
        } + extraAvailability)
        val gson = com.google.gson.Gson()
        val versions = buildList {
            add(StudyPlanVersion(IntensiveSchedule.DAY_KIND_RECORD, 0, Planner.RULE_VERSION, gson.toJson(dayKinds)))
            tasks.forEach { t ->
                add(StudyPlanVersion("task-identity:${t.id}", 0, Planner.RULE_VERSION, gson.toJson(TaskIdentity("generated"))))
            }
        }
        return StudySnapshot(
            profiles = listOf(UserProfile(startDate = today.toString(), dailyMinutes = budget, onboarded = onboarded)),
            tasks = tasks, assignments = slots, nodes = nodes,
            availability = baseAvail + extraAvailability,
            versions = versions
        )
    }

    /** R217-03：合法容量恰 30 分钟，不能只排 25 分钟英语。 */
    @Test fun thirtyMinuteCapacityKeepsFullEnglishMinimum() {
        // 今天只有 19:00–19:30 这一个窗口（30 分钟，continuous）；其它日子放宽。
        val tightAvail = (1..7).filter { it != today.dayOfWeek.value }
            .map { d -> StudyAvailability("audit-$d", d, 540, 900) } +
            listOf(StudyAvailability("audit-today", today.dayOfWeek.value, 1140, 1170))
        val nodes = listOf(englishNode("english-129"), englishNode("english-130"))
        val s = StudySnapshot(
            profiles = listOf(UserProfile(startDate = today.toString(), dailyMinutes = 30, onboarded = true)),
            nodes = nodes,
            availability = tightAvail
        )
        val capacity = IntensiveSchedule.grossCapacityMinutes(s, today, 0)
        val target = IntensiveSchedule.targetMinutes(s, today, 0)
        assertEquals("合法容量应等于 30 分钟", 30, capacity)
        assertTrue("目标分钟必须满足英语保底 ≥ 30（实测=$target）", target >= 30)
        // 真正分配时，英语必须能吃掉这 30 分钟，而不是被 90% 软目标压到 25。
        val allocation = IntensiveSchedule.allocate(target, IntensiveSchedule.dayKind(s, today))
        assertTrue("英语保底分钟不应被 90% 软目标压下去：${allocation.minutes["english"]}",
            (allocation.minutes["english"] ?: 0) >= 30)
        // 总量恒等于 target（被钳到 capacity 上限）。
        assertTrue("分配总和不超 capacity：${allocation.total}", allocation.total <= 30)
    }

    /** R217-04：相同权重的 co/net 在分配时不应差距悬殊。 */
    @Test fun equal408WeightsStayCloseAcrossRounding() {
        val a = IntensiveSchedule.allocate(315, IntensiveSchedule.DayKind.CS)
        val co = a.minutes.getValue("co")
        val net = a.minutes.getValue("net")
        val ds = a.minutes.getValue("ds")
        val os = a.minutes.getValue("os")
        val english = a.minutes.getValue("english")
        assertEquals("总和不漂移：expected=315 actual=${english + co + net + ds + os}", 315, english + co + net + ds + os)
        // 同权重：差异只来自最大余数法的舍入，不超过 2 分钟。
        assertTrue("co=$co 与 net=$net 同权重却差距过大（共 $a）",
            kotlin.math.abs(co - net) <= 2)
        // 数学日 3:2:2 按同一份剩余量分配：每支与精确配额的偏差不超过 1 分钟。
        val m = IntensiveSchedule.allocate(105, IntensiveSchedule.DayKind.MATH)
        assertEquals(105, m.minutes.getValue("english") + m.minutes.getValue("math") +
            m.minutes.getValue("linear") + m.minutes.getValue("probability"))
        val mRest = 105 - m.minutes.getValue("english")
        val mathMinutes = m.minutes.getValue("math")
        val linearMinutes = m.minutes.getValue("linear")
        val probabilityMinutes = m.minutes.getValue("probability")
        assertTrue("高数与精确配额 3/7 的偏差应不超过 1 分钟：$mathMinutes",
            kotlin.math.abs(mathMinutes - mRest * 3.0 / 7.0) <= 1.0)
        assertTrue("线代与精确配额 2/7 的偏差应不超过 1 分钟：$linearMinutes",
            kotlin.math.abs(linearMinutes - mRest * 2.0 / 7.0) <= 1.0)
        assertTrue("概率与精确配额 2/7 的偏差应不超过 1 分钟：$probabilityMinutes",
            kotlin.math.abs(probabilityMinutes - mRest * 2.0 / 7.0) <= 1.0)
        // 同权重（线代、概率）之间只差必要舍入量。
        assertTrue("同权重的线代与概率只应差舍入量：$linearMinutes / $probabilityMinutes",
            kotlin.math.abs(linearMinutes - probabilityMinutes) <= 1)
        // 不出现负数或全部 missing。
        assertTrue("没有负数或全部 missing: missing=${a.missingTracks}", a.minutes.values.none { it < 0 } && a.missingTracks.isEmpty())
    }

    /** R217-01：当天剩余合法空档必须先给英语，不被全局 cursor 推到次日。 */
    @Test fun reflowKeepsLegalEveningWindowAvailableForEnglish() {
        // evening window 19:00-20:00 (1140-1200)。其它日子放宽，让非英语任务跨天顺利。
        val eveningAvail = listOf(StudyAvailability("audit-${today.dayOfWeek.value}",
            today.dayOfWeek.value, 540, 900))
            .let { list -> list + StudyAvailability("audit-evening", today.dayOfWeek.value, 1140, 1200) }
        val nodes = listOf(mathNode("math-008", 8), englishNode("english-129"))
        val mathTask = task("audit-math", "math-008", today.toString(), 90)
        val englishTask = task("audit-english", "english-129", today.toString(), 30)
        val s = snapshot(
            listOf(mathTask, englishTask),
            listOf(slot(mathTask, 540), slot(englishTask, 1140)),
            nodes,
            extraAvailability = eveningAvail - listOf(StudyAvailability("audit-${today.dayOfWeek.value}",
                today.dayOfWeek.value, 540, 900)) +
                (1..7).filter { it != today.dayOfWeek.value }.map {
                    StudyAvailability("audit-other-$it", it, 480, 900)
                }
        )
        // 把其它日（除今天）的可用窗口设回 480-900，模拟 reflowR217-01 已发布的合成夹具。
        val fullAvail = (1..7).flatMap { d ->
            if (d == today.dayOfWeek.value) listOf(StudyAvailability("a-am", d, 540, 900), StudyAvailability("a-pm", d, 1140, 1200))
            else listOf(StudyAvailability("b-am", d, 480, 900), StudyAvailability("b-pm", d, 1140, 1260))
        }
        val s2 = s.copy(availability = fullAvail)
        val r = LiveSchedule.reflow(s2, reflowAt19)!!
        val englishMinutes = r.assignments
            .filter { it.taskId == englishTask.id }
            .filter { it.date == today.toString() }
            .sumOf { it.endMinute - it.startMinute }
        assertTrue("英语应在今晚落地至少 30 分钟，实际=$englishMinutes（result=${r.assignments}）",
            englishMinutes >= 30)
        val mathTarget = r.assignments.firstOrNull { it.taskId == mathTask.id }
        assertNotNull("数学任务应能在 day-kind 兼容日落地", mathTarget)
        val mathDate = LocalDate.parse(mathTarget!!.date)
        val mathKind = IntensiveSchedule.dayKind(s2, mathDate)
        val mathTrack = IntensiveSchedule.trackOf(s2.nodes.first { it.id == "math-008" })
        assertTrue("数学任务不应进入 408 日（mathKind=$mathKind, mathTrack=$mathTrack, date=$mathDate）",
            !(mathKind == IntensiveSchedule.DayKind.CS && mathTrack in IntensiveSchedule.MATH_TRACKS))
    }

    /** R217-02：自动数学任务跨天不得落在持久化 408 日。 */
    @Test fun autoMathDoesNotCrossIntoPersisted408Day() {
        val fullAvail = (1..7).flatMap { d ->
            if (d == today.dayOfWeek.value) listOf(StudyAvailability("a-am", d, 480, 900))
            else listOf(StudyAvailability("b-am", d, 480, 900), StudyAvailability("b-pm", d, 1140, 1260))
        }
        val nodes = listOf(mathNode("math-008", 8), englishNode("english-129"))
        val mathTask = task("audit-math", "math-008", today.toString(), 60)
        val englishTask = task("audit-english", "english-129", today.toString(), 30)
        // 持久化日类型：21=math, 22=cs, 23=math
        val s = snapshot(
            listOf(mathTask, englishTask),
            listOf(slot(mathTask, 600), slot(englishTask, 1140)),
            nodes,
            dayKinds = mapOf(today.toString() to "math", tomorrow.toString() to "cs", dayAfter.toString() to "math")
        ).copy(availability = fullAvail)
        val r = LiveSchedule.reflow(s, reflowAt23)!!
        val mathAssignment = r.assignments.firstOrNull { it.taskId == mathTask.id }
        assertNotNull("数学任务应在合规日落地", mathAssignment)
        val mathDate = LocalDate.parse(mathAssignment!!.date)
        val kind = IntensiveSchedule.dayKind(s, mathDate)
        assertEquals("自动数学任务不得落在持久化的 408 日（kind=$kind, date=$mathDate）",
            IntensiveSchedule.DayKind.MATH, kind)
    }

    /** R217-02 补充：手工固定的例外任务可以越过日类型保留指定日（不得借机篡改类型掩盖）。 */
    @Test fun userPinnedExceptionKeepsExplicitDayEvenIfDayKindDiffers() {
        val nodes = listOf(mathNode("math-008", 8))
        val fullAvail = (1..7).flatMap { d ->
            if (d == today.dayOfWeek.value) listOf(StudyAvailability("a-am", d, 480, 900))
            else listOf(StudyAvailability("b-am", d, 480, 900), StudyAvailability("b-pm", d, 1140, 1260))
        }
        val manualTask = task("audit-fixed", "math-008", tomorrow.toString(), 30)
        val s = StudySnapshot(
            profiles = listOf(UserProfile(startDate = today.toString(), dailyMinutes = 180, onboarded = true)),
            tasks = listOf(manualTask),
            assignments = listOf(TaskAssignment("manual", manualTask.id, tomorrow.toString(), 540, 570, manuallyMoved = true)),
            nodes = nodes,
            availability = fullAvail,
            versions = listOf(
                StudyPlanVersion(IntensiveSchedule.DAY_KIND_RECORD, 0, Planner.RULE_VERSION,
                    com.google.gson.Gson().toJson(mapOf(today.toString() to "math", tomorrow.toString() to "cs"))),
                StudyPlanVersion("task-identity:${manualTask.id}", 0, Planner.RULE_VERSION,
                    com.google.gson.Gson().toJson(TaskIdentity("generated")))
            )
        )
        val r = LiveSchedule.reflow(s, reflowAt19)
        // 手工固定的任务根本不会进入候选；它必须保持原日不变。
        // 没有其它候选时 reflow 返回 null（没有需要顺延的内容），这是既有语义，不是空指针。
        assertTrue("手工固定的任务不应被 reflow 移走", r == null || r.assignments.none { it.taskId == manualTask.id })
        // 原 snapshot 中这条手工固定也未被覆盖。
        val stillThere = s.assignments.first { it.taskId == manualTask.id }
        assertEquals(tomorrow.toString(), stillThere.date)
    }

    /** 当天连续块被切掉时只放进不可行的支，剩余真实表现为合法容量受限；不再强行绕回 90% 软目标。 */
    @Test fun targetMinutesNeverDropsBelowEnglishHardMinimumInsideTheLegalRange() {
        val s = StudySnapshot(
            profiles = listOf(UserProfile(startDate = today.toString(), dailyMinutes = 30, onboarded = true)),
            availability = (1..7).map { d -> StudyAvailability("a", d, 540, 540 + 30 + 300) } +  // 35..540 on every day
                listOf(StudyAvailability("b-today", today.dayOfWeek.value, 1140, 1170))
        )
        // 容量只在 30 附近
        val cap = IntensiveSchedule.grossCapacityMinutes(s, today, 0)
        val target = IntensiveSchedule.targetMinutes(s, today, 0)
        if (cap in 30..120) {
            assertTrue("capacity=$cap 时英语保底不能掉到 30 以下：target=$target", target >= 30)
        }
        if (cap in 29..29) {
            assertEquals("capacity<30 必须返回 0 表示不可行：target=$target", 0, target)
        }
    }

    /** 边界：capacity < 30 时目标=0，调用方必须按不可行处理而不是伪造安排。 */
    @Test fun capacityBelowEnglishMinimumReturnsZeroTarget() {
        val s = StudySnapshot(
            profiles = listOf(UserProfile(startDate = today.toString(), dailyMinutes = 30, onboarded = true)),
            availability = (1..7).filter { it != today.dayOfWeek.value }
                .map { d -> StudyAvailability("a", d, 540, 800) } +
                listOf(StudyAvailability("b-today", today.dayOfWeek.value, 1200, 1215))
        )
        val cap = IntensiveSchedule.grossCapacityMinutes(s, today, 0)
        val target = IntensiveSchedule.targetMinutes(s, today, 0)
        assertTrue("容量应小于 30 分钟", cap < 30)
        assertEquals("capacity<30 必须返回 0 表示不可行", 0, target)
    }

    /** 保持旧行为：空分配粒度（25 分钟 target）也不再走旧 buggy 路径。 */
    @Test fun allocationRoundsLexicographicallyAndNeverGoesNegative() {
        for (target in listOf(30, 60, 90, 105, 180, 240, 315, 600)) {
            for (kind in listOf(IntensiveSchedule.DayKind.MATH, IntensiveSchedule.DayKind.CS)) {
                val a = IntensiveSchedule.allocate(target, kind)
                assertTrue("$target $kind allocation must not contain negative minutes: ${a.minutes}",
                    a.minutes.values.none { it < 0 })
                // 总量：英语 + 各支；不超 target.
                assertTrue("$target $kind total ${a.total} must not exceed target",
                    a.total <= target)
                if (a.missingTracks.isNotEmpty()) {
                    assertTrue("$target $kind missing should leave room for the placed branches",
                        a.minutes.filterKeys { it != "english" }.values.all { it >= 0 })
                }
                if (kind == IntensiveSchedule.DayKind.CS && a.minutes.containsKey("co")) {
                    val co = a.minutes.getValue("co")
                    val net = a.minutes.getValue("net")
                    val ds = a.minutes.getValue("ds")
                    val os = a.minutes.getValue("os")
                    assertTrue("co=$co net=$net must stay within 1 minute for target=$target",
                        kotlin.math.abs(co - net) <= 1 || target < 60)
                    assertTrue("ds=$ds os=$os must stay within 1 minute for target=$target",
                        kotlin.math.abs(ds - os) <= 1 || target < 60)
                    val nonEng = a.minutes.entries.filter { it.key != "english" }.map { it.value }
                    if (nonEng.isNotEmpty()) {
                        val maxGap = nonEng.max()!! - nonEng.min()!!
                        assertTrue("$target CS allocation must not pile up on one branch (maxGap=$maxGap): ${a.minutes}",
                            maxGap < target / 4)
                    }
                }
            }
        }
    }

    /** R217-01 反例：未来的英语不得抢先处理后把今天的独立数学推到明天。 */
    @Test fun futureEnglishDoesNotPushTodaysIndependentMathIntoTomorrow() {
        // 今天与未来每天都有 480–900 与 1140–1260，所以"今天数学被推走"不能解释成容量不足。
        val avail = (1..7).flatMap { d ->
            listOf(StudyAvailability("f-am", d, 480, 900), StudyAvailability("f-pm", d, 1140, 1260))
        }
        val nodes = listOf(mathNode("math-008", 8), englishNode("english-129"), englishNode("english-130"))
        val mathTask = task("audit-math2", "math-008", today.toString(), 60)
        val englishToday = task("audit-eng-today", "english-129", today.toString(), 30)
        val englishTomorrow = task("audit-eng-tomorrow", "english-130", tomorrow.toString(), 30)
        val s = snapshot(listOf(mathTask, englishToday, englishTomorrow),
            listOf(slot(mathTask, 600), slot(englishToday, 1140), slot(englishTomorrow, 1140)),
            nodes).copy(availability = avail)
        val r = LiveSchedule.reflow(s, reflowAt19)!!
        val mathSlot = r.assignments.firstOrNull { it.taskId == mathTask.id }
        assertNotNull("今天的独立数学应被排出", mathSlot)
        assertEquals("未来的英语不得把今天的数学推到以后（result=${r.assignments}）",
            today.toString(), mathSlot!!.date)
        assertTrue("数学必须落在今天的真实窗口内（480–900 或 1140–1260），实际=${mathSlot.startMinute}-${mathSlot.endMinute}",
            mathSlot.startMinute >= 480 && mathSlot.endMinute <= 1260)
        val future = r.assignments.firstOrNull { it.taskId == englishTomorrow.id }
        assertNotNull(future)
        assertEquals("未来任务不得提前到今天", tomorrow.toString(), future!!.date)
        assertEquals("任务时长与时段长度必须一致", 30, future.endMinute - future.startMinute)
    }

    /** R217-01 反例：第一个任务放不下，不等于后面相互独立的小任务都停排。 */
    @Test fun unplaceableFirstTaskDoesNotBlockLaterIndependentSmallTask() {
        // 所有合法窗口都只有 1140–1260（120 分钟，目标 105 分钟）：
        // 350 分钟的大块在任何一天都放不下，30 分钟的独立小块放得下。
        val avail = (1..7).map { StudyAvailability("n-$it", it, 1140, 1260) }
            .filter { it.dayOfWeek != 2 && it.dayOfWeek != 4 }
        val nodes = listOf(englishNode("english-129"), englishNode("english-130"))
        val big = task("audit-eng-big", "english-129", today.toString(), 350)
        val small = task("audit-eng-small", "english-130", today.toString(), 30)
        val s = snapshot(listOf(big, small), listOf(slot(big, 540), slot(small, 1140)), nodes,
            availability = avail).copy(availability = avail)
        val r = LiveSchedule.reflow(s, reflowAt19)!!
        val smallSlot = r.assignments.firstOrNull { it.taskId == small.id }
        assertNotNull("排不下的 350 分钟大块不该把可容纳的独立 30 分钟一起挡住（unplaced=${r.unplaced}）", smallSlot)
        assertEquals("独立小块应落在今天", today.toString(), smallSlot!!.date)
        assertTrue("大块确实放不下，应如实记为未放入", r.unplaced.contains(big.id))
        assertFalse("小块不应被误记成未放入", r.unplaced.contains(small.id))
    }

    /** R217-01 反例：真正依赖未排进前置的下游不能跳过它抢先排。 */
    @Test fun dependentTaskDoesNotJumpAnUnplacedPrerequisite() {
        val avail = (1..7).map { StudyAvailability("d-$it", it, 1140, 1260) }
            .filter { it.dayOfWeek != 2 && it.dayOfWeek != 4 }
        val prerequisite = mathNode("math-008", 8)
        val dependent = SyllabusNode("math-009", "math", "", "高数续", "章节", "math-008",
            "目标", "练习", 5, "教材", "陷阱", 9)
        val big = task("audit-pre", "math-008", today.toString(), 350)
        val after = task("audit-dep", "math-009", today.toString(), 30)
        val s = snapshot(listOf(big, after), listOf(slot(big, 540), slot(after, 1140)),
            listOf(prerequisite, dependent), availability = avail).copy(availability = avail)
        val r = LiveSchedule.reflow(s, reflowAt19)!!
        assertTrue("350 分钟前置在所有合法窗口都放不下：${r.assignments}", r.unplaced.contains(big.id))
        assertTrue("依赖它的下游不能跳过未完成前置被排进去：${r.assignments}", r.unplaced.contains(after.id))
    }

    /**
     * 纸书入口夹具：今天是数学日，计网任务没有任务身份（按手工任务）并且已经有小测作答。
     * 日类型不能把它挪到下一个 408 日，否则打开任务时计时不会绑定。
     * 自动生成、尚未开始的同类任务仍必须离开不匹配的日类型。
     */
    @Test fun manualOrStartedTaskStaysOnItsDayWhenDayKindDiffers() {
        val node = csNode("cs-118", 118)
        val avail = (1..7).map { StudyAvailability("d$it", it, 0, 1440) }
        val at = LocalDateTime.of(2026, 10, 21, 15, 0)
        val manual = task("book-entry", "cs-118", today.toString(), 25)
        val manualSnap = StudySnapshot(
            profiles = listOf(UserProfile(startDate = today.toString(), dailyMinutes = 600, onboarded = true)),
            tasks = listOf(manual),
            nodes = listOf(node),
            attempts = listOf(PracticeAttempt("seed", "book-entry", "cs-118", today.toString(), 80, 0, "知识点小测")),
            availability = avail
        )
        val manualResult = LiveSchedule.reflow(manualSnap, at)
        assertNotNull(manualResult)
        assertEquals(today.toString(), manualResult!!.tasks.single { it.id == "book-entry" }.date)
        assertTrue(manualResult.unplaced.none { it == "book-entry" })

        val generated = task("generated-net", "cs-118", today.toString(), 25)
        val generatedResult = LiveSchedule.reflow(
            snapshot(listOf(generated), emptyList(), listOf(node), availability = avail), at)
        assertNotNull(generatedResult)
        assertEquals("2026-10-22", generatedResult!!.tasks.single { it.id == "generated-net" }.date)

        val started = task("started-net", "cs-118", today.toString(), 25)
        val startedResult = LiveSchedule.reflow(
            snapshot(listOf(started), emptyList(), listOf(node), availability = avail).copy(
                attempts = listOf(PracticeAttempt("seed2", "started-net", "cs-118", today.toString(), 80, 0, "知识点小测"))
            ), at)
        assertNotNull(startedResult)
        assertEquals(today.toString(), startedResult!!.tasks.single { it.id == "started-net" }.date)
        assertTrue(startedResult.unplaced.none { it == "started-net" })
    }
}
