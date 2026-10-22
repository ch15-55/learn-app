package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.FoundationSummary
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.ScopeRow
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.engine.TaskScopes
import cn.yanxu.study.engine.courseActiveOn
import com.google.gson.GsonBuilder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/**
 * 2.0.8 收口后的真实课表重放与范围诊断。
 *
 * 三个用例互不共用状态（每个用例前清库），但都在同一台自有模拟器、同一时钟、
 * 同一题库下跑：
 *
 * 1. [replayHistoricalRealConfiguration] 用历史真实配置（课表 36 条、可用时段 21 段、
 *    学期起点 2026-09-07、日预算 120 分钟、学习方案起步 180 分钟）在 2.0.8 上重放，
 *    走正常领域入口生成**全新**计划，再对整份计划做可完成性对账。
 * 2. [narrowWindowOnRealTimetable] 在同一份真实课表上做“窗口收窄 → 正常保存 → 未来任务对账”，
 *    区分配置变更未对账、真正排位越界和未复现。
 * 3. [deferLineageBeforeAfter] 在**同一库、同一时钟、同一配置、同一题库**下固定
 *    before → 延期一项 → 正常重排 → after，按任务 ID、父子续学关系、稳定教材单元与范围身份
 *    建立谱系，逐条解释绑定数变化，而不是把两个独立样本相减。
 *
 * 所有输出写到应用外部文件目录，供 `adb pull` 取回；输出里不写真实课名与院校信息。
 */
@RunWith(AndroidJUnit4::class)
class RealTimetableReplayTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val gson = GsonBuilder().setPrettyPrinting().create()

    private val today: LocalDate = LocalDate.now()
    private val dbName = "replay-208.db"

    @Before
    fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        context.deleteDatabase(dbName)
        db = Room.databaseBuilder(context, StudyDatabase::class.java, dbName).build()
        repo = Repository(context, db)
        // 不自动套用课表与学习方案：下面按历史真实配置显式写入，来源逐条可查。
        repo.initialize(false)
    }

    @After
    fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase(dbName)
    }

    // ------------------------------------------------------------------ 用例 1

    @Test
    fun replayHistoricalRealConfiguration() = runBlocking {
        applyHistoricalRealConfiguration()
        val from = maxOf(today, LocalDate.parse(repo.snapshot().profile.startDate))
        repo.planFoundation(from, LocalDateTime.of(today, LocalTime.of(9, 0)))

        val s = repo.snapshot()
        val days = analyseDays(s)
        val coverage = coverageScan(s, "REAL")
        val summary = s.record<FoundationSummary>(FoundationHorizon.RECORD)
        val audit = s.record<List<ScopeRow>>(FoundationHorizon.AUDIT).orEmpty()
        val program = s.versions.firstOrNull { it.id == StudyProgram.ID }
            ?.let { gson.fromJson(it.description, StudyProgram::class.java) }

        val report = ReplayReport(
            meta = ReplayMeta(
                appVersion = "2.0.8", versionCode = 51,
                deviceDate = today.toString(), planFrom = from.toString(),
                semesterStart = s.profile.semesterStart,
                clock = "planFoundation(now=${LocalDateTime.of(today, LocalTime.of(9, 0))})",
                configSource = "历史真实配置重放：课表与可用时段取自 App 自带 personal_timetable.json 与默认三段窗口；" +
                    "学期起点、日预算与学习方案取自 2026-10-18 导出的用户设置。旧 tasks/assignments/mastery/成绩/versions 一律未还原。"
            ),
            config = ReplayConfig(
                courses = s.courses.size, availabilityRows = s.availability.size,
                dailyMinutes = s.profile.dailyMinutes, program = program,
                semesterWeeks = s.courses.maxOfOrNull { it.lastWeek } ?: 0
            ),
            plan = ReplayPlanStats(
                tasks = s.tasks.size, assignments = s.assignments.size,
                first = s.tasks.minOfOrNull { it.date } ?: "",
                last = s.tasks.maxOfOrNull { it.date } ?: "",
                byMonth = s.tasks.groupBy { YearMonth.from(LocalDate.parse(it.date)).toString() }
                    .mapValues { it.value.size }.toSortedMap()
            ),
            foundation = ReplayFoundation(
                end = summary?.foundationEnd ?: "", complete = summary?.complete ?: false,
                unfinished = summary?.unfinished.orEmpty(),
                blockers = summary?.blockers.orEmpty(),
                capacityNote = summary?.capacityNote.orEmpty(),
                examNote = summary?.examNote.orEmpty(),
                scopeRows = audit.map { ReplayScopeRow(it.id, it.trackId, it.nodeId, it.label, it.state, it.reason) }
            ),
            coverage = coverage.summary,
            days = days,
            weeks = weeklyView(days)
        )
        write("replay-208-real-report.json", gson.toJson(report))
        write("replay-208-real-days.tsv", daysTsv(days))
        write("replay-208-real-coverage.tsv", coverage.rows)

        // 真实课表确实被装进来了：36 条周次规则、21 段可用时段。
        assertEquals("真实课表应装入 36 条周次规则", 36, s.courses.size)
        assertEquals("真实可用时段应为 21 段", 21, s.availability.size)
        // 计划必须是**新生成**的全程任务，不含旧导出里的 r6 任务。
        assertTrue("重放计划不应含旧导出任务号", s.tasks.none { it.id.startsWith("r6:") })
        assertTrue("重放计划应产出全程任务", s.tasks.any { it.id.startsWith("h6:") })
    }

    // ------------------------------------------------------------------ 用例 2

    @Test
    fun narrowWindowOnRealTimetable() = runBlocking {
        applyHistoricalRealConfiguration()
        val from = maxOf(today, LocalDate.parse(repo.snapshot().profile.startDate))
        repo.planFoundation(from, LocalDateTime.of(today, LocalTime.of(9, 0)))

        val saturday = 6
        // 场景 A：各收窄 60 分钟（14:00–17:00 → 14:00–16:00，19:00–21:00 → 19:00–20:00）。
        // 场景 B：继续收窄到放不下原来的任务（14:00–14:30、19:00–19:15），逼出真实的改期。
        val scenarioA = listOf(
            StudyAvailability("6-a", saturday, 540, 720),
            StudyAvailability("6-b", saturday, 840, 960),
            StudyAvailability("6-c", saturday, 1140, 1200)
        )
        val scenarioB = listOf(
            StudyAvailability("6-a", saturday, 540, 720),
            StudyAvailability("6-b", saturday, 840, 870),
            StudyAvailability("6-c", saturday, 1140, 1155)
        )

        val base = repo.snapshot()
        val a = narrowRound(base, scenarioA, saturday, "A")
        val b = narrowRound(repo.snapshot(), scenarioB, saturday, "B")

        val window = ReplayWindowReport(
            meta = ReplayMeta(
                "2.0.8", 51, today.toString(), today.toString(), base.profile.semesterStart,
                "窗口收窄走 Repository.saveAvailability（正常保存入口），随后由 plan(recalculate=true) 正常重排",
                "场景 A：周六 09:00–12:00 / 14:00–16:00 / 19:00–20:00（各收窄 60 分钟）；" +
                    "场景 B：在 A 基础上再收到 14:00–14:30 与 19:00–19:15（放不下原任务，逼出改期）"
            ),
            before = ReplayWindowSide(base.tasks.size, base.tasks.count { taskQuiz(base, it).questions.size == 5 }, base.assignments.size),
            after = ReplayWindowSide(repo.snapshot().tasks.size, repo.snapshot().tasks.count { taskQuiz(repo.snapshot(), it).questions.size == 5 }, repo.snapshot().assignments.size),
            delta = ReplayWindowDelta(
                moved = a.moved + b.moved, removed = a.removed + b.removed,
                added = a.added + b.added, outside = a.outside + b.outside,
                beforeFutureTasks = a.beforeFuture, afterFutureTasks = b.afterFuture
            ),
            rounds = listOf(a.summary, b.summary)
        )
        write("replay-208-window-report.json", gson.toJson(window))
        write("replay-208-window-rows.tsv", (a.rows + b.rows).joinToString("\n"))

        // 收窄窗口后不得把任务排到新窗口外，也不得静默丢掉未来任务。
        assertEquals("场景 A 收窄后不应有任务排在新窗口外", 0, a.outside)
        assertEquals("场景 B 收窄后不应有任务排在新窗口外", 0, b.outside)
        // 任务 id 会随周次或小步重写。核对的是材料里的「单元」，以及这一轮自己的未放入清单。
        // 不拿消失的任务条数去比另一轮 unfinished 的长度。
        assertEquals(
            "场景 A 这些单元既不在计划里，也没有记入这一轮的未放入：${a.missing.joinToString("；")}",
            emptyList<String>(), a.missing
        )
        assertEquals(
            "场景 B 这些单元既不在计划里，也没有记入这一轮的未放入：${b.missing.joinToString("；")}",
            emptyList<String>(), b.missing
        )
        assertTrue(
            "场景 B 收窄到放不下原任务，应当改日期、改时段，或把单元记入未放入。改位=${b.changed} 未放入=${b.parked}",
            b.changed + b.parked > 0
        )
    }

    private data class NarrowResult(
        val summary: ReplayWindowRound, val rows: List<String>,
        val moved: Int, val removed: Int, val added: Int, val outside: Int,
        val beforeFuture: Int, val afterFuture: Int,
        val missing: List<String>, val changed: Int, val parked: Int
    ) {
        val shifted: Int get() = summary.shifted
    }

    /** 材料「单元」是内容身份。同一单元换了任务 id，仍算还在计划里。 */
    private fun contentUnit(task: LearningTask): String =
        FoundationHorizon.sourceField(task.customSource, "单元").ifBlank { task.id.removePrefix("h6:") }

    private fun slot(snapshot: StudySnapshot, task: LearningTask): String {
        val assignment = snapshot.assignments.find { it.taskId == task.id }
        return "${task.date}#${assignment?.startMinute ?: -1}#${assignment?.endMinute ?: -1}"
    }

    private fun account(before: StudySnapshot, after: StudySnapshot): Triple<List<String>, Int, Int> {
        val unfinished = after.record<FoundationSummary>(FoundationHorizon.RECORD)?.unfinished.orEmpty().toSet()
        val afterByUnit = after.tasks.filter { it.date >= today.toString() }.groupBy { contentUnit(it) }
        val missing = mutableListOf<String>()
        var changed = 0
        var parked = 0
        val seen = mutableSetOf<String>()
        before.tasks.filter { it.date >= today.toString() }.forEach { task ->
            val unit = contentUnit(task)
            if (!seen.add(unit)) return@forEach
            val next = afterByUnit[unit].orEmpty()
            val beforeSlot = slot(before, task)
            if (next.isEmpty()) {
                if (unit in unfinished || task.nodeId in unfinished) parked++
                else missing += "$unit 之前在 $beforeSlot，之后不在计划里，未放入也没有这个单元或知识点 ${task.nodeId}"
            } else if (next.none { slot(after, it) == beforeSlot }) changed++
        }
        return Triple(missing, changed, parked)
    }

    private suspend fun narrowRound(
        before: StudySnapshot,
        newSaturday: List<StudyAvailability>,
        saturday: Int,
        label: String
    ): NarrowResult {
        val beforeRows = before.tasks.filter { it.date >= today.toString() }.map { it.id }.toSet()
        val beforeAssign = before.assignments.associateBy { it.taskId }
        val beforeBound = before.tasks.count { taskQuiz(before, it).questions.size == 5 }

        repo.saveAvailability(saturday, newSaturday)

        val after = repo.snapshot()
        val afterRows = after.tasks.filter { it.date >= today.toString() }.map { it.id }.toSet()
        val afterAssign = after.assignments.associateBy { it.taskId }
        val afterBound = after.tasks.count { taskQuiz(after, it).questions.size == 5 }

        val rows = mutableListOf<String>()
        rows += "# 场景 $label"
        rows += "taskId\tkept\tmoved\tremoved\tadded\tbeforeDate\tafterDate\tbeforeStart\tbeforeEnd\tafterStart\tafterEnd\tinNewWindow\tbeforeBound\tafterBound"
        val ids = (beforeRows + afterRows).sorted()
        var moved = 0; var removed = 0; var added = 0; var outside = 0; var shifted = 0
        ids.forEach { id ->
            val b = before.tasks.find { it.id == id }
            val a = after.tasks.find { it.id == id }
            val ba = beforeAssign[id]; val aa = afterAssign[id]
            val isMoved = b != null && a != null && b.date != a.date
            // 同一天内改时段也要算改期：窗口收窄通常先改当天时段，再改日期。
            val isShifted = b != null && a != null && b.date == a.date &&
                (ba?.startMinute != aa?.startMinute || ba?.endMinute != aa?.endMinute)
            val isAdded = b == null && a != null
            val isRemoved = b != null && a == null
            if (isMoved) moved++
            if (isShifted) shifted++
            if (isAdded) added++
            if (isRemoved) removed++
            val inWindow = aa == null || after.availability
                .filter { it.dayOfWeek == LocalDate.parse(a!!.date).dayOfWeek.value }
                .any { aa.startMinute >= it.startMinute && aa.endMinute <= it.endMinute }
            if (!inWindow) outside++
            val bb = b != null && taskQuiz(before, b).questions.size == 5
            val ab = a != null && taskQuiz(after, a).questions.size == 5
            rows += listOf(
                id, (b != null && a != null).toString(), isMoved.toString(), isRemoved.toString(), isAdded.toString(),
                b?.date ?: "-", a?.date ?: "-",
                ba?.startMinute?.toString() ?: "-", ba?.endMinute?.toString() ?: "-",
                aa?.startMinute?.toString() ?: "-", aa?.endMinute?.toString() ?: "-",
                inWindow.toString(), bb.toString(), ab.toString()
            ).joinToString("\t")
        }
        val summary = ReplayWindowRound(
            label = label,
            windows = newSaturday.sortedBy { it.startMinute }.joinToString(" / ") { "${it.startMinute}-${it.endMinute}" },
            beforeTasks = before.tasks.size, afterTasks = after.tasks.size,
            beforeBound = beforeBound, afterBound = afterBound,
            moved = moved, shifted = shifted, removed = removed, added = added, outside = outside,
            beforeFutureTasks = beforeRows.size, afterFutureTasks = afterRows.size
        )
        val (missing, changed, parked) = account(before, after)
        return NarrowResult(summary, rows, moved + shifted, removed, added, outside, beforeRows.size, afterRows.size, missing, changed, parked)
    }

    // ------------------------------------------------------------------ 用例 3

    @Test
    fun deferLineageBeforeAfter() = runBlocking {
        // 用 2.0.8 收口报告里的“学期周窗口”配置复现同一组数字，才能和旧结论逐项对比。
        repo.dao.clearAvailability()
        repo.dao.putAvailability(semesterWeekWindows())
        val s0 = repo.snapshot()
        repo.saveProfile(s0.profile.copy(onboarded = true, startDate = today.toString()), s0.goal)
        repo.planFoundation(today)

        val before = repo.snapshot()
        val beforeCoverage = coverageScan(before, "C-BEFORE")
        val target = before.tasks.firstOrNull { it.date == today.toString() && TaskScopes.isReading(it.kind) }
            ?: before.tasks.first { it.date == today.toString() }
        val beforeState = lineageState(before)

        repo.defer(target)

        val after = repo.snapshot()
        val afterCoverage = coverageScan(after, "C-AFTER")
        val afterState = lineageState(after)

        val rows = mutableListOf<String>()
        rows += "taskId\tinBefore\tinAfter\tbeforeDate\tafterDate\tbeforeUnit\tafterUnit\tbeforeKind\tafterKind\t" +
            "beforeBound\tafterBound\tafterMissReason\tparentId\tcarry\tverdict"
        val ids = (beforeState.keys + afterState.keys).sorted()
        val verdicts = mutableMapOf<String, Int>()
        ids.forEach { id ->
            val b = beforeState[id]; val a = afterState[id]
            val verdict = classify(b, a)
            verdicts[verdict] = (verdicts[verdict] ?: 0) + 1
            rows += listOf(
                id, (b != null).toString(), (a != null).toString(),
                b?.date ?: "-", a?.date ?: "-", b?.unit ?: "-", a?.unit ?: "-",
                b?.kind ?: "-", a?.kind ?: "-",
                b?.bound?.toString() ?: "-", a?.bound?.toString() ?: "-",
                a?.miss ?: "-", a?.parent ?: "-", (a?.carry ?: false).toString(), verdict
            ).joinToString("\t")
        }

        val lineage = ReplayLineageReport(
            meta = ReplayMeta(
                "2.0.8", 51, today.toString(), today.toString(), before.profile.semesterStart,
                "同一库/同一时钟/同一配置/同一题库：planFoundation(today) → defer(${target.id}) → 正常重排",
                "配置：学期周窗口（工作日 19:00–22:30，周末 09:00–12:00 与 14:00–17:00），与 2.0.8 收口报告 C 层一致"
            ),
            before = beforeCoverage.summary,
            after = afterCoverage.summary,
            deferredTask = target.id,
            verdicts = verdicts.entries.sortedBy { it.key }.map { ReplayVerdictCount(it.key, it.value) },
            bindingDelta = bindingDelta(beforeState, afterState),
            lostPaper = lostPaperDetail(beforeState, afterState),
            unfinished = after.record<FoundationSummary>(FoundationHorizon.RECORD)?.unfinished.orEmpty()
        )
        write("replay-208-lineage-report.json", gson.toJson(lineage))
        write("replay-208-lineage-rows.tsv", rows.joinToString("\n"))
        write("replay-208-lineage-before-coverage.tsv", beforeCoverage.rows)
        write("replay-208-lineage-after-coverage.tsv", afterCoverage.rows)

        // 2.0.10：二轮巩固有了具体范围，「无范围」应当归零；这些任务转为「缺稿」。
        println("C-BEFORE tasks=${beforeCoverage.summary.tasks} bound=${beforeCoverage.summary.bound} " +
            "noScope=${beforeCoverage.summary.noScope} noPaper=${beforeCoverage.summary.noPaper} " +
            "stale=${beforeCoverage.summary.stale} vocab=${beforeCoverage.summary.vocab}")
        assertEquals("有合法范围的任务不应再报无范围", 0, beforeCoverage.summary.noScope)
        assertEquals("待重配应为 0", 0, beforeCoverage.summary.stale)
        assertEquals("范围错误应为 0", 0, beforeCoverage.summary.rangeErrors)
        // 2.0.9 修复：延期重排只改了计划时长时，同范围的任务不该失去合法卷。
        assertEquals("延期后不应再有“待重配”（同范围却失去合法卷）", 0, afterCoverage.summary.stale)
        val lostSameScope = (beforeState.keys intersect afterState.keys).count { id ->
            val b = beforeState[id]!!
            val a = afterState[id]!!
            b.bound && !a.bound && b.unit == a.unit
        }
        assertEquals("同范围却失去合法卷的任务数", 0, lostSameScope)
    }

    // ------------------------------------------------------------------ 配置

    /**
     * 历史真实配置。来源逐条可查：
     * - 课表：App 自带 personal_timetable.json（20 组课程 / 36 条周次规则），经真实入口 applyPersonalTimetable 装入。
     * - 可用时段：App 默认三段窗口（09:00–12:00 / 14:00–17:00 / 19:00–21:00），共 21 段。
     * - 学期起点 2026-09-07、日预算 120 分钟、目标科目分数：2026-10-18 导出的用户设置。
     * - 学习方案：起步 180 分钟、每次 +2、上限 180，起始日 2026-10-18（导出的 study-program 记录）。
     *
     * 旧 tasks/assignments/mastery/成绩/versions 记录一律不还原。
     */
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

    private fun semesterWeekWindows(): List<StudyAvailability> {
        val rows = mutableListOf<StudyAvailability>()
        (1..5).forEach { d -> rows += StudyAvailability("c-$d-am", d, 19 * 60, 22 * 60 + 30) }
        (6..7).forEach { d ->
            rows += StudyAvailability("c-$d-am", d, 9 * 60, 12 * 60)
            rows += StudyAvailability("c-$d-pm", d, 14 * 60, 17 * 60)
        }
        return rows
    }

    // ------------------------------------------------------------------ 覆盖扫描

    /**
     * 与 2.0.8 收口报告同口径的逐任务扫描：已绑定 / 待重配 / 无范围 / 真实缺稿 / 词汇待记录 / 范围错误。
     * 额外统计独立学习单元数与其中缺稿的单元数，供去重后的出题交接使用。
     */
    private fun coverageScan(s: StudySnapshot, layer: String): ReplayCoverage {
        val tasks = s.tasks.filter { !it.finished() && it.status != "已延期" }.sortedBy { it.date }
        var bound = 0; var stale = 0; var noScope = 0; var noPaper = 0; var vocab = 0; var rangeErrors = 0
        val units = linkedMapOf<String, String>()
        val rows = StringBuilder("layer\tdate\ttaskId\tunitId\tstep\tsubject\tkind\tstatus\treason\tbook\tchapter\taction\tdeps\n")
        tasks.forEach { task ->
            val scope = TaskScopes.of(s, task)
            val view = taskQuiz(s, task)
            val binding = s.record<TaskQuizBinding>("task-quiz:${task.id}")
            var reason: String; var status: String
            when {
                view.questions.size == 5 -> {
                    bound++; status = "已绑定"; reason = "ok"
                    if (scope == null || (binding != null && binding.unitId.isNotBlank() && binding.unitId != scope.unitId)) {
                        rangeErrors++; status = "范围错误"
                    }
                }
                view.stale -> { stale++; status = "待重配"; reason = "stale" }
                else -> {
                    val miss = s.record<QuizMiss>("quiz-miss:${task.id}")?.reason
                    when (miss) {
                        QuizMiss.VOCAB_WAITING -> { vocab++; status = "词汇待记录"; reason = "vocab_waiting" }
                        QuizMiss.NO_SCOPE -> { noScope++; status = "无范围"; reason = "no_scope" }
                        else -> { noPaper++; status = "缺稿"; reason = miss ?: view.reason.ifBlank { "no_paper" } }
                    }
                }
            }
            val unit = scope?.unitId ?: ""
            val subject = unit.substringBefore('-').ifBlank { task.nodeId.substringBefore('-') }
            val step = scope?.stepIndex ?: -1
            if (unit.isNotBlank()) {
                val key = "${scope?.round}|${scope?.nodeId}|${scope?.sectionIndex}|${scope?.stepIndex}"
                if (!units.containsKey(key)) units[key] = if (status == "缺稿") "缺稿" else status
            }
            val fields = cn.yanxu.study.engine.StudyMaterials.fields(task.customSource)
            val book = fields["书籍"].orEmpty()
            val chapter = fields["章节"].orEmpty()
            val action = fields["今天只做"].orEmpty()
            val deps = fields["依赖"].orEmpty()
            rows.append("$layer\t${task.date}\t${task.id}\t$unit\t$step\t$subject\t${task.kind}\t$status\t$reason\t$book\t$chapter\t$action\t$deps\n")
        }
        return ReplayCoverage(
            summary = ReplayCoverageSummary(tasks.size, bound, stale, noScope, noPaper, vocab, rangeErrors,
                units.size, units.values.count { it == "缺稿" }),
            rows = rows.toString()
        )
    }

    // ------------------------------------------------------------------ 每日对账

    private fun analyseDays(s: StudySnapshot): List<ReplayDay> {
        val byDate = s.tasks.groupBy { it.date }
        val dates = byDate.keys.sorted()
        return dates.map { date ->
            val day = LocalDate.parse(date)
            val tasks = byDate[date].orEmpty().filter { it.status != "已延期" }
            val assign = s.assignments.filter { it.date == date }
                .filter { a -> s.tasks.any { it.id == a.taskId && it.status != "已延期" } }
                .sortedBy { it.startMinute }
            val windows = s.availability.filter { it.dayOfWeek == day.dayOfWeek.value && !it.rest }
            val merged = mergeIntervals(windows.map { it.startMinute to it.endMinute })
            val windowMinutes = merged.sumOf { it.second - it.first }
            val courses = s.courses.filter { s.courseActiveOn(it, day) }
            val courseMinutes = courses.sumOf { it.endMinute - it.startMinute }
            // 真正空档：窗口并集 减去 课程±15分钟缓冲的并集（重叠缓冲不重复扣）。
            val freeGaps = subtractIntervals(
                merged,
                mergeIntervals(courses.map {
                    (it.startMinute - Planner.COURSE_BUFFER).coerceAtLeast(0) to
                        (it.endMinute + Planner.COURSE_BUFFER).coerceAtMost(1440)
                })
            )
            val freeGapMinutes = freeGaps.sumOf { it.second - it.first }
            val scheduled = assign.sumOf { it.endMinute - it.startMinute }
            val remainingFreeMinutes = Planner.freeSlots(s, day).sumOf { it.duration }
            // 最长连续块：相邻时段之间留 Planner.BREAK_MINUTES 断开的任务块。
            var best = 0; var cur = 0; var prevEnd: Int? = null
            assign.forEach { a ->
                cur = if (prevEnd == null || a.startMinute - prevEnd!! > Planner.BREAK_MINUTES) a.endMinute - a.startMinute
                else cur + (a.endMinute - a.startMinute)
                best = maxOf(best, cur); prevEnd = a.endMinute
            }
            val longest = best
            // 科目切换：按时间顺序数相邻任务科目变化。
            val subjects = assign.mapNotNull { a -> s.tasks.find { it.id == a.taskId } }
                .map { it.nodeId.substringBefore('-') }
            val switches = subjects.zipWithNext().count { it.first != it.second }
            val courseCollisions = assign.count { a -> courses.any { a.startMinute < it.endMinute && a.endMinute > it.startMinute } }
            val bufferViolations = assign.count { a ->
                courses.any { a.startMinute < it.endMinute + Planner.COURSE_BUFFER && a.endMinute > it.startMinute - Planner.COURSE_BUFFER }
            }
            val overflow = assign.count { a ->
                windows.none { a.startMinute >= it.startMinute && a.endMinute <= it.endMinute }
            }
            val overlaps = assign.zipWithNext().count { (x, y) -> y.startMinute < x.endMinute }
            val tight = assign.zipWithNext().count { (x, y) -> y.startMinute - x.endMinute in 0 until Planner.BREAK_MINUTES }
            val budget = Planner.suggestedMinutes(s, day)
            val loadRatio = if (budget <= 0) 0.0 else scheduled.toDouble() / budget
            val verdict = when {
                courseCollisions > 0 -> "不可完成：任务与课程重叠"
                overflow > 0 -> "不可完成：排到窗口外"
                overlaps > 0 -> "不可完成：任务互相重叠"
                scheduled > budget -> "不可完成：超出当日预算"
                bufferViolations > 0 -> "紧张但可完成：与课程缓冲冲突"
                tight > 0 -> "紧张但可完成：任务间隔不足"
                freeGapMinutes - scheduled < 15 -> "紧张但可完成：空档不足"
                else -> "可完成"
            }
            val dayTasks = assign.mapNotNull { a ->
                val t = s.tasks.find { it.id == a.taskId } ?: return@mapNotNull null
                val scope = TaskScopes.of(s, t)
                val material = t.customSource
                ReplayDayTask(
                    id = t.id, nodeId = t.nodeId, subject = t.nodeId.substringBefore('-'), kind = t.kind,
                    minutes = t.minutes, start = a.startMinute, end = a.endMinute,
                    unit = scope?.unitId ?: "", scopeLabel = scope?.label ?: "",
                    materialKeys = materialKeys(material),
                    mentionsQuiz = material.contains("小测") || material.contains("五题"),
                    mentionsCorrection = material.contains("订正"),
                    mentionsWrapUp = material.contains("收尾"),
                    carry = t.id.startsWith("carry:")
                )
            }
            ReplayDay(
                date, day.dayOfWeek.value, budget, windowMinutes, courses.size, courseMinutes,
                freeGapMinutes, scheduled, remainingFreeMinutes, longest, switches, dayTasks.size,
                courseCollisions, bufferViolations, overflow, overlaps, tight,
                Math.round(loadRatio * 1000) / 1000.0, verdict, dayTasks
            )
        }
    }

    private fun materialKeys(material: String): List<String> =
        material.lineSequence().map { it.substringBefore('：').trim() }
            .filter { it.isNotBlank() && material.contains("$it：") }
            .distinct().toList()

    // ------------------------------------------------------------------ 谱系

    private fun lineageState(s: StudySnapshot): Map<String, ReplayTaskState> = s.tasks.associate { task ->
        val scope = TaskScopes.of(s, task)
        val identity = s.identity(task)
        val binding = s.record<TaskQuizBinding>("task-quiz:${task.id}")
        task.id to ReplayTaskState(
            id = task.id, date = task.date, kind = task.kind, unit = scope?.unitId ?: "",
            nodeId = task.nodeId, bound = taskQuiz(s, task).questions.size == 5,
            miss = s.record<QuizMiss>("quiz-miss:${task.id}")?.reason ?: "",
            parent = identity.parentId, carry = task.id.startsWith("carry:"),
            scopeText = stableQuizScope(task.customSource),
            fingerprint = quizScopeFingerprint(task, s.progress(task.nodeId)),
            bindingFingerprint = binding?.fingerprint.orEmpty(),
            bindingUnit = binding?.unitId.orEmpty()
        )
    }

    private fun classify(b: ReplayTaskState?, a: ReplayTaskState?): String = when {
        b == null && a == null -> "两侧都不存在"
        b == null -> "新增任务"
        a == null -> "被移除"
        b.unit != a.unit -> "范围变化：学习单元已变"
        b.date != a.date -> "同范围改期"
        b.bound && !a.bound -> "同范围却失去合法卷"
        b.bound && a.bound -> "同范围仍绑定"
        !b.bound && a.bound -> "同范围新拿到合法卷"
        else -> "同范围仍缺卷"
    }

    private fun bindingDelta(before: Map<String, ReplayTaskState>, after: Map<String, ReplayTaskState>): List<ReplayBindingRow> =
        before.filterValues { it.bound }.map { (id, b) ->
            val a = after[id]
            ReplayBindingRow(
                id, b.unit, true, a?.bound == true, b.date, a?.date ?: "",
                a?.miss ?: if (a == null) "任务已不在计划中" else ""
            )
        }.sortedWith(compareByDescending<ReplayBindingRow> { it.afterBound }.thenBy { it.unit })

    /**
     * “同范围却失去合法卷”的最小反例：单元没变、日期变了，但卷没了。
     * 这里同时记下改期前后的学习范围文本与指纹，用来判断是内容真的变了，
     * 还是只有页码/依赖之类的附带字段变了。
     */
    private fun lostPaperDetail(
        before: Map<String, ReplayTaskState>,
        after: Map<String, ReplayTaskState>
    ): List<ReplayLostPaper> = before.filterValues { it.bound }.mapNotNull { (id, b) ->
        val a = after[id] ?: return@mapNotNull null
        if (a.bound || b.unit != a.unit) return@mapNotNull null
        ReplayLostPaper(
            taskId = id, unit = b.unit, nodeId = b.nodeId,
            beforeDate = b.date, afterDate = a.date,
            beforeScopeText = b.scopeText, afterScopeText = a.scopeText,
            scopeTextChanged = b.scopeText != a.scopeText,
            beforeFingerprint = b.fingerprint, afterFingerprint = a.fingerprint,
            bindingFingerprint = a.bindingFingerprint,
            fingerprintMatchesBinding = a.bindingFingerprint == a.fingerprint,
            afterMiss = a.miss
        )
    }.sortedBy { it.taskId }

    // ------------------------------------------------------------------ 输出

    private fun mergeIntervals(list: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val sorted = list.sortedBy { it.first }
        val out = mutableListOf<Pair<Int, Int>>()
        sorted.forEach { iv ->
            val last = out.lastOrNull()
            if (last == null) out += iv
            else if (iv.first <= last.second) out[out.size - 1] = last.first to maxOf(last.second, iv.second)
            else out += iv
        }
        return out
    }

    private fun subtractIntervals(base: List<Pair<Int, Int>>, blocked: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        var current = base
        blocked.forEach { b ->
            current = current.flatMap { s ->
                if (b.second <= s.first || b.first >= s.second) listOf(s)
                else listOf(s.first to minOf(s.second, b.first), maxOf(s.first, b.second) to s.second)
                    .filter { it.second > it.first }
            }
        }
        return current
    }

    private fun write(name: String, content: String) {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        File(dir, name).writeText(content)
    }

    private fun daysTsv(days: List<ReplayDay>): String {
        val sb = StringBuilder()
        sb.append("date\tdow\tbudget\twindowMinutes\tcourseCount\tcourseMinutes\tfreeGapMinutes\tscheduledMinutes\t" +
            "remainingFreeMinutes\tlongestBlock\tsubjectSwitches\ttaskCount\tcourseCollisions\tbufferViolations\t" +
            "windowOverflow\ttaskOverlaps\ttightGaps\tloadRatio\tverdict\n")
        days.forEach { d ->
            sb.append(listOf(
                d.date, d.dayOfWeek, d.budget, d.windowMinutes, d.courseCount, d.courseMinutes, d.freeGapMinutes,
                d.scheduledMinutes, d.remainingFreeMinutes, d.longestBlock, d.subjectSwitches, d.taskCount,
                d.courseCollisions, d.bufferViolations, d.windowOverflow, d.taskOverlaps, d.tightGaps,
                d.loadRatio, d.verdict
            ).joinToString("\t"))
            sb.append("\n")
        }
        return sb.toString()
    }

    private fun weeklyView(days: List<ReplayDay>): List<ReplayWeek> {
        val byWeek = days.groupBy {
            val d = LocalDate.parse(it.date)
            d.minusDays((d.dayOfWeek.value - 1).toLong())
        }
        return byWeek.entries.sortedBy { it.key }.map { (start, rows) ->
            ReplayWeek(
                start = start.toString(), end = rows.maxOf { it.date },
                days = rows.size,
                freeGap = rows.sumOf { it.freeGapMinutes },
                scheduled = rows.sumOf { it.scheduledMinutes },
                budget = rows.sumOf { it.budget },
                worstLoad = rows.maxOfOrNull { it.loadRatio } ?: 0.0,
                infeasible = rows.count { it.verdict.startsWith("不可完成") },
                tight = rows.count { it.verdict.startsWith("紧张") }
            )
        }
    }
}

// ---------------------------------------------------------------------- 输出模型

data class ReplayMeta(
    val appVersion: String, val versionCode: Int, val deviceDate: String, val planFrom: String,
    val semesterStart: String, val clock: String, val configSource: String
)

data class ReplayConfig(
    val courses: Int, val availabilityRows: Int, val dailyMinutes: Int,
    val program: StudyProgram?, val semesterWeeks: Int
)

data class ReplayPlanStats(
    val tasks: Int, val assignments: Int, val first: String, val last: String, val byMonth: Map<String, Int>
)

data class ReplayScopeRow(
    val id: String, val trackId: String, val nodeId: String, val label: String, val state: String, val reason: String
)

data class ReplayFoundation(
    val end: String, val complete: Boolean, val unfinished: List<String>,
    val blockers: List<String>, val capacityNote: String, val examNote: String, val scopeRows: List<ReplayScopeRow>
)

data class ReplayCoverageSummary(
    val tasks: Int = 0, val bound: Int = 0, val stale: Int = 0, val noScope: Int = 0,
    val noPaper: Int = 0, val vocab: Int = 0, val rangeErrors: Int = 0,
    val units: Int = 0, val missingUnits: Int = 0
)

data class ReplayCoverage(val summary: ReplayCoverageSummary, val rows: String)

data class ReplayDayTask(
    val id: String, val nodeId: String, val subject: String, val kind: String, val minutes: Int,
    val start: Int, val end: Int, val unit: String, val scopeLabel: String,
    val materialKeys: List<String>, val mentionsQuiz: Boolean, val mentionsCorrection: Boolean,
    val mentionsWrapUp: Boolean, val carry: Boolean
)

data class ReplayDay(
    val date: String, val dayOfWeek: Int, val budget: Int, val windowMinutes: Int, val courseCount: Int,
    val courseMinutes: Int, val freeGapMinutes: Int, val scheduledMinutes: Int, val remainingFreeMinutes: Int,
    val longestBlock: Int, val subjectSwitches: Int, val taskCount: Int, val courseCollisions: Int,
    val bufferViolations: Int, val windowOverflow: Int, val taskOverlaps: Int, val tightGaps: Int,
    val loadRatio: Double, val verdict: String, val tasks: List<ReplayDayTask>
)

data class ReplayWeek(
    val start: String, val end: String, val days: Int, val freeGap: Int, val scheduled: Int,
    val budget: Int, val worstLoad: Double, val infeasible: Int, val tight: Int
)

data class ReplayReport(
    val meta: ReplayMeta, val config: ReplayConfig, val plan: ReplayPlanStats, val foundation: ReplayFoundation,
    val coverage: ReplayCoverageSummary, val days: List<ReplayDay>, val weeks: List<ReplayWeek>
)

data class ReplayWindowSide(val tasks: Int, val bound: Int, val assignments: Int)

data class ReplayWindowDelta(
    val moved: Int, val removed: Int, val added: Int, val outside: Int,
    val beforeFutureTasks: Int, val afterFutureTasks: Int
)

data class ReplayWindowRound(
    val label: String, val windows: String,
    val beforeTasks: Int, val afterTasks: Int, val beforeBound: Int, val afterBound: Int,
    val moved: Int, val shifted: Int, val removed: Int, val added: Int, val outside: Int,
    val beforeFutureTasks: Int, val afterFutureTasks: Int
)

data class ReplayWindowReport(
    val meta: ReplayMeta, val before: ReplayWindowSide, val after: ReplayWindowSide,
    val delta: ReplayWindowDelta, val rounds: List<ReplayWindowRound>
)

data class ReplayVerdictCount(val verdict: String, val count: Int)

data class ReplayBindingRow(
    val taskId: String, val unit: String, val beforeBound: Boolean, val afterBound: Boolean,
    val beforeDate: String, val afterDate: String, val afterMiss: String
)

data class ReplayTaskState(
    val id: String, val date: String, val kind: String, val unit: String, val nodeId: String,
    val bound: Boolean, val miss: String, val parent: String, val carry: Boolean,
    /** 学习范围文本与指纹，用来判断“学习内容是否真的变了”。 */
    val scopeText: String = "", val fingerprint: String = "",
    val bindingFingerprint: String = "", val bindingUnit: String = ""
)

data class ReplayLostPaper(
    val taskId: String, val unit: String, val nodeId: String,
    val beforeDate: String, val afterDate: String,
    val beforeScopeText: String, val afterScopeText: String, val scopeTextChanged: Boolean,
    val beforeFingerprint: String, val afterFingerprint: String,
    val bindingFingerprint: String, val fingerprintMatchesBinding: Boolean,
    val afterMiss: String
)

data class ReplayLineageReport(
    val meta: ReplayMeta, val before: ReplayCoverageSummary, val after: ReplayCoverageSummary,
    val deferredTask: String, val verdicts: List<ReplayVerdictCount>,
    val bindingDelta: List<ReplayBindingRow>, val lostPaper: List<ReplayLostPaper>,
    val unfinished: List<String>
)
