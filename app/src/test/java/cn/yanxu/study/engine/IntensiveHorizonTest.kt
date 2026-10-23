package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.junit.Assert.*
import org.junit.Test

/**
 * 高强度双主线的全程基础计划。
 *
 * 覆盖：英语每天 ≥ 30 分钟、数学日三支齐全、408 日四支齐全、
 * 线代/概率/数据结构/操作系统不再等学期末、基础结束后继续排二轮、
 * 放不下的内容有内部去向、一轮计划覆盖到 2027-03-31。
 */
class IntensiveHorizonTest {
    private val day = LocalDate.of(2026, 10, 19)
    private val gson = Gson()

    private fun node(id: String, subject: String, parent: String, title: String, order: Int, prereq: String = "") =
        SyllabusNode(id, subject, parent, title, title, prereq, "理解${title}的适用条件", "配套基础练习", 4, "待核实教材", "", order)

    private fun windows(rest: Set<Int> = emptySet()) = (1..7).map { d ->
        if (d in rest) StudyAvailability("rest-$d", d, 0, 1440, true)
        else StudyAvailability("win-$d", d, 8 * 60, 22 * 60)
    }

    private fun snap(
        nodes: List<SyllabusNode>,
        start: String = day.toString(),
        minutes: Int = 25,
        tasks: List<LearningTask> = emptyList(),
        assignments: List<TaskAssignment> = emptyList(),
        versions: List<StudyPlanVersion> = emptyList(),
        courses: List<CourseSchedule> = emptyList(),
        subjects: List<Subject> = emptyList(),
        politics: String = "2099-01-01",
        exam: String = "2027-12-25",
        semester: String = "2026-09-07",
        availability: List<StudyAvailability> = windows(),
        mastery: List<MasteryRecord> = emptyList(),
        attempts: List<PracticeAttempt> = emptyList()
    ) = StudySnapshot(
        profiles = listOf(UserProfile(startDate = start, dailyMinutes = minutes, onboarded = true, semesterStart = semester, politicsStart = politics)),
        goals = listOf(ExamGoal(examDate = exam, provisional = true)),
        nodes = nodes, tasks = tasks, assignments = assignments, versions = versions, courses = courses, subjects = subjects,
        availability = availability, mastery = mastery, attempts = attempts
    )

    /** 七条主学习线 + 英语两条基础线 + 一条 C++（应当被融入 408，不再单独排主线）。 */
    private fun allTracks(): List<SyllabusNode> = listOf(
        node("math-008", "math", "custom:math", "极限与连续", 1),
        node("math-009", "math", "custom:math", "导数与微分", 2),
        node("math-049", "math", "custom:linear", "行列式", 3),
        node("math-050", "math", "custom:linear", "矩阵运算", 4),
        node("math-057", "math", "custom:probability", "随机事件与概率", 5),
        node("math-058", "math", "custom:probability", "条件分布", 6),
        node("cs-097", "cs", "custom:co", "系统层次结构", 7),
        node("cs-098", "cs", "custom:co", "数据的表示和运算", 8),
        node("cs-118", "cs", "custom:net", "计算机网络概述", 9),
        node("cs-119", "cs", "custom:net", "物理层", 10),
        node("cs-001", "cs", "custom:ds", "线性表", 11),
        node("cs-002", "cs", "custom:ds", "二叉树", 12),
        node("cs-108", "cs", "custom:os", "操作系统概述", 13),
        node("cs-109", "cs", "custom:os", "进程与线程", 14, "cs-108"),
        node("english-129", "english", "english", "词汇摸底与词根", 15),
        node("english-130", "english", "english", "句子主干与基本成分", 16),
        node("english-131", "english", "english", "时态、语态与非谓语", 17),
        node("cpp-067", "cpp", "cpp", "编译运行与输入输出", 18)
    )

    private fun trackOf(task: LearningTask) = FoundationHorizon.sourceField(task.customSource, "学习线")
    private fun unitOf(task: LearningTask) = FoundationHorizon.sourceField(task.customSource, "单元")

    private fun pure(s: StudySnapshot, from: LocalDate = day): FoundationProjection {
        val mastery = s.mastery; val versions = s.versions; val tasks = s.tasks; val attempts = s.attempts
        val projected = FoundationHorizon.project(s, from)
        // 投影是只读的：不写掌握、不写书签、不动已有任务。
        assertSame(mastery, s.mastery); assertSame(versions, s.versions)
        assertSame(tasks, s.tasks); assertSame(attempts, s.attempts)
        projected.tasks.forEach {
            assertFalse(it.id.contains(it.date))
            assertFalse(it.customSource.contains(it.date))
            assertTrue(it.note.isBlank())
            assertEquals(it.id, projected.assignments.first { a -> a.taskId == it.id }.id)
        }
        val keys = projected.tasks.map { Triple(it.date, it.nodeId, it.kind) }
        assertEquals(keys.size, keys.distinct().size)
        assertEquals(projected.tasks.size, projected.tasks.map { it.id }.distinct().size)
        projected.assignments.groupBy { it.date }.values.forEach { slots ->
            slots.sortedBy { it.startMinute }.zipWithNext().forEach { assertTrue(it.second.startMinute >= it.first.endMinute) }
        }
        projected.tasks.groupBy { it.date }.forEach { (date, rows) ->
            val kept = s.tasks.filter { it.date == date && it.status != "已延期" && !FoundationHorizon.replaces(s, it, from) }
            assertTrue(rows.sumOf { it.minutes } + kept.sumOf { it.minutes } <= Planner.suggestedMinutes(s, LocalDate.parse(date)))
        }
        return projected
    }

    @Test fun fourteenDaysHaveEnglishAndBothMainlines() {
        val s = snap(allTracks())
        val p = pure(s)
        val byDate = p.tasks.groupBy { it.date }
        (0 until 14).forEach { offset ->
            val date = day.plusDays(offset.toLong())
            val rows = byDate[date.toString()].orEmpty()
            assertTrue("$date 没有排任何任务", rows.isNotEmpty())
            val english = rows.filter { trackOf(it) == "english-vocabulary" || trackOf(it) == "english-reading" }
            assertTrue("$date 英语只学了 ${english.sumOf { it.minutes }} 分钟", english.sumOf { it.minutes } >= IntensiveSchedule.ENGLISH_MIN_MINUTES)
            assertTrue(
                "$date 英语没有同时安排词汇与阅读",
                english.map { trackOf(it) }.toSet().containsAll(setOf("english-vocabulary", "english-reading"))
            )
            val kind = p.dayKinds[date.toString()]
            assertNotNull("$date 没有确定学习日类型", kind)
            val tracks = rows.map { trackOf(it) }.toSet()
            // 2026-10-23：周六、周日是拓展日，英语保底照旧，但"数学三支/408 四支齐全"
            // 这条合同不适用于拓展日；拓展日的合同（六门课 6/6、块长、时段、不叠主线）
            // 由 WeekendCoursesTest 单独核对，两边不互相顶替。
            if (kind == "extend") {
                assertTrue("$date 是拓展日，却没有排到拓展课程：$tracks", rows.any { it.kind == WeekendCourses.KIND })
                return@forEach
            }
            if (kind == "math") {
                assertTrue("$date 是数学日，三支不齐：$tracks", tracks.containsAll(setOf("math", "linear", "probability")))
            } else {
                assertTrue("$date 是 408 日，四支不齐：$tracks", tracks.containsAll(setOf("co", "net", "ds", "os")))
            }
        }
    }

    @Test fun lateTracksOpenFromTheStudyStartInsteadOfSemesterEnd() {
        val s = snap(allTracks())
        val p = pure(s)
        val gate = FoundationHorizon.semesterEnd(s)
        assertTrue(gate.isAfter(day))
        listOf("linear", "probability", "ds", "os").forEach { track ->
            assertEquals("$track 不该再等学期末", day, FoundationHorizon.opensOn(s, track))
            val rows = p.tasks.filter { trackOf(it) == track && it.kind == "基础" }
            assertTrue("$track 没有排进基础", rows.isNotEmpty())
            rows.forEach { assertFalse("$track 排在了开放日之前", LocalDate.parse(it.date).isBefore(FoundationHorizon.opensOn(s, track))) }
            assertTrue("$track 还在学期末之后才排", rows.minOf { it.date } < gate.toString())
        }
        // 数学日与 408 日的主线也确认真的排进去了，不只是"允许排"。
        listOf("math", "linear", "probability", "co", "net", "ds", "os").forEach { track ->
            assertTrue("$track 没有排进基础", p.tasks.any { trackOf(it) == track && it.kind == "基础" })
        }
    }

    @Test fun finishedFoundationKeepsAppearingWithRound2OnItsOwnDays() {
        val s = snap(allTracks())
        val p = pure(s)
        val mathBase = p.tasks.filter { trackOf(it) == "math" && it.kind == "基础" }
        assertTrue(mathBase.isNotEmpty())
        val lastBase = mathBase.maxOf { it.date }
        val laterMathDays = (0 until 40)
            .map { day.plusDays(it.toLong()).toString() }
            .filter { (p.dayKinds[it] == "math") && it > lastBase }
        assertTrue("基础之后没有数学日了", laterMathDays.isNotEmpty())
        laterMathDays.forEach { date ->
            val rows = p.tasks.filter { it.date == date && trackOf(it) == "math" && it.kind in setOf("二轮", "二轮巩固") }
            assertTrue("高数基础结束后 $date 没有继续排二轮", rows.isNotEmpty())
            assertTrue(rows.all { FoundationHorizon.sourceField(it.customSource, "轮次") in setOf("二轮", "二轮巩固") })
        }
        // 408 侧同样不能因为基础排完就消失。
        val csBase = p.tasks.filter { trackOf(it) == "co" && it.kind == "基础" }
        val lastCs = csBase.maxOf { it.date }
        val laterCsDays = (0 until 40)
            .map { day.plusDays(it.toLong()).toString() }
            .filter { (p.dayKinds[it] == "cs") && it > lastCs }
        assertTrue(laterCsDays.isNotEmpty())
        laterCsDays.forEach { date ->
            assertTrue("计组基础结束后 $date 没有继续排二轮", p.tasks.any { it.date == date && trackOf(it) == "co" && it.kind in setOf("二轮", "二轮巩固") })
        }
    }

    @Test fun contentThatDoesNotFitKeepsAnInternalDestination() {
        val start = LocalDate.of(2027, 3, 1)
        val nodes = (1..40).map { node("m-$it", "math", "custom:math", "高数单元$it", it) } + allTracks()
        val s = snap(nodes, start = start.toString())
        val p = FoundationHorizon.project(s, start)
        assertTrue("放不下的内容没有内部去向", p.summary.unfinished.isNotEmpty())
        val unplaced = p.audit.filter { it.state == "暂未安排" }
        assertTrue("审计里没有暂未安排的行", unplaced.isNotEmpty())
        unplaced.forEach { assertTrue("暂未安排没有原因：${it.id}", it.reason.isNotBlank()) }
        // 前台只展示真实排进去的任务：缺口清单不写进展示字段。
        assertFalse(p.summary.examNote.contains("暂未安排"))
        assertFalse(p.summary.capacityNote.contains("暂未安排"))
        p.summary.unfinished.forEach { id ->
            assertTrue("放不下的内容被写成了已排任务：$id", p.tasks.none { unitOf(it) == id })
        }
        // 内部审计要说明原因分类，不是笼统一句"时间不足"。
        val reasons = p.audit.filter { it.trackId == "容量审计" }.map { it.reason }
        assertTrue(reasons.any { it.contains("块长约束") || it.contains("前置") || it.contains("内容已排完") || it.contains("容量不足") })
    }

    @Test fun planCoversRoundOneEndAndKeepsChapterOrder() {
        val nodes = allTracks()
        val s = snap(nodes)
        val p = pure(s)
        assertTrue(p.tasks.all { it.date <= FoundationHorizon.ROUND_ONE_END })
        assertTrue("计划没有覆盖到一轮目标日", p.tasks.any { it.date == FoundationHorizon.ROUND_ONE_END })
        val order = nodes.associate { it.id to it.order }
        p.tasks.filter { it.kind == "基础" }.groupBy { trackOf(it) }.forEach { (track, rows) ->
            val sequence = rows.sortedBy { it.date }.map { order[it.nodeId] ?: 0 }
            assertEquals("$track 的章节顺序乱了：$sequence", sequence.sorted(), sequence)
        }
    }

    @Test fun predictedPrerequisitesAreNeverWrittenAsLearned() {
        val nodes = listOf(
            node("b-1", "math", "custom:math", "后续", 1, "a-1"),
            node("a-1", "math", "custom:math", "前置", 2)
        ) + allTracks()
        val s = snap(nodes)
        val p = pure(s)
        val a = p.tasks.first { it.nodeId == "a-1" && it.kind == "基础" }
        val b = p.tasks.first { it.nodeId == "b-1" && it.kind == "基础" }
        // 前置必须先完成：要么在前一天，要么在同一天的前一块之后。
        // 同一天按先后排多块是允许的，后块以完成前块为条件，不绕过前置。
        val aEnd = p.assignments.first { it.taskId == a.id }.endMinute
        val bStart = p.assignments.first { it.taskId == b.id }.startMinute
        assertTrue("前置没有排在后面", a.date < b.date || (a.date == b.date && bStart >= aEnd))
        assertTrue(FoundationHorizon.sourceField(b.customSource, "依赖").contains("a-1"))
        assertFalse(Planner.prerequisitesMet(nodes.first { it.id == "b-1" }, s.mastery))
        assertTrue("投影写了掌握度", s.mastery.isEmpty())
        // 二轮巩固的前置没完成时只能标成预测依赖。
        p.tasks.filter { it.kind == "二轮巩固" }.forEach { task ->
            val deps = FoundationHorizon.sourceField(task.customSource, "依赖")
            assertTrue(task.customSource, deps == "无" || deps.contains("预测依赖"))
        }
    }

    @Test fun cppIsFoldedIntoCsAndNeverBlocksIt() {
        val s = snap(allTracks())
        val p = pure(s)
        assertTrue("C++ 仍然被单独排成主线任务", p.tasks.none { it.nodeId.startsWith("cpp-") })
        assertTrue("C++ 仍然占着一条学习线", p.summary.tracks.none { it.id == "cpp" })
        listOf("co", "net", "ds", "os").forEach { track ->
            assertTrue("$track 被 C++ 挡住了", p.tasks.any { trackOf(it) == track && it.kind == "基础" })
        }
        val csTask = p.tasks.first { trackOf(it) in setOf("co", "net", "ds", "os") && it.kind == "基础" }
        assertTrue("408 的材料里没有 C++ 的最小代码练习", csTask.customSource.contains("最小代码练习"))
        // C++ 的去向留在内部，不进前台缺口清单。
        assertTrue(p.audit.any { it.trackId == "cpp" && it.state == "已融入408" })
        assertTrue(p.summary.unfinished.none { it.startsWith("cpp-") })
    }

    @Test fun dayKindsAreExposedBalancedAndMatchTheAnchor() {
        val s = snap(allTracks())
        val p = pure(s)
        assertTrue("没有给出学习日类型", p.dayKinds.isNotEmpty())
        val first14 = (0 until 14).map { day.plusDays(it.toLong()).toString() }
        first14.forEach { assertTrue("$it 没有学习日类型", p.dayKinds.containsKey(it)) }
        // 2026-10-22（排程均衡）：未来的日类型按**剩余工作量**选，
        // 不再机械地 1:1 交替。但两条主线都必须保持出现频率，
        // 不允许连排一长串单科把另一条整段忘掉。
        assertTrue("前 14 天里没有数学日", first14.any { p.dayKinds[it] == "math" })
        assertTrue("前 14 天里没有 408 日", first14.any { p.dayKinds[it] == "cs" })
        assertTrue("数学日太少：${first14.count { p.dayKinds[it] == "math" }}", first14.count { p.dayKinds[it] == "math" } >= 4)
        assertTrue("408 日太少：${first14.count { p.dayKinds[it] == "cs" }}", first14.count { p.dayKinds[it] == "cs" } >= 4)
        first14.windowed(3).forEach { (a, b, c) ->
            assertTrue("学习日类型连排 3 天：$a/$b/$c", !(p.dayKinds[a] == p.dayKinds[b] && p.dayKinds[b] == p.dayKinds[c]))
        }
        // 已经开始的那一天仍按锚点走：已定的当天类型不换。
        assertEquals("学习起点当天的类型应与锚点一致", IntensiveSchedule.dayKind(s, day).code, p.dayKinds[day.toString()])
        // 旧记录没有这个字段时按空 map 读，行为退回锚点交替。
        assertTrue(s.record<Map<String, String>>(IntensiveSchedule.DAY_KIND_RECORD).isNullOrEmpty())
    }
}
