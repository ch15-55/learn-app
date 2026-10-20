package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.FoundationSummary
import cn.yanxu.study.engine.TaskScopes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/**
 * §5：分层覆盖统计。14 天合成样本和一个“像学校一周”的可用窗口分开算，
 * 全程基础计划单独算，carry/延期单独算；不再用一份样本冒充全程结论。
 *
 * 输出写到外部文件目录，供 `adb pull` 取回：
 *  - quiz-coverage-207-layers.txt   分层汇总
 *  - quiz-coverage-207-mapping.tsv  逐任务精确缺稿映射（给独立出题复核线）
 */
@RunWith(AndroidJUnit4::class)
class CoverageLayersScanTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today: LocalDate = LocalDate.now()

    private val summary = StringBuilder()
    private val mapping = StringBuilder("layer\tdate\ttaskId\tunitId\tstep\tsubject\tkind\tstatus\treason\n")

    @Before fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        context.deleteDatabase("coverage-layers.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "coverage-layers.db").build()
        repo = Repository(context, db)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("coverage-layers.db")
    }

    private suspend fun availability(full: Boolean) {
        repo.dao.clearAvailability()
        if (full) {
            repo.dao.putAvailability((1..7).map { StudyAvailability("c-$it", it, 0, 1440) })
        } else {
            // 工作日放学后 19:00–22:30，周末 09:00–12:00 与 14:00–17:00。
            val rows = mutableListOf<StudyAvailability>()
            (1..5).forEach { d -> rows += StudyAvailability("c-$d-am", d, 19 * 60, 22 * 60 + 30) }
            (6..7).forEach { d ->
                rows += StudyAvailability("c-$d-am", d, 9 * 60, 12 * 60)
                rows += StudyAvailability("c-$d-pm", d, 14 * 60, 17 * 60)
            }
            repo.dao.putAvailability(rows)
        }
    }

    private data class Stats(
        val tasks: Int, val bound: Int, val stale: Int, val noScope: Int,
        val noPaper: Int, val vocab: Int, val rangeErrors: Int,
        val first: String, val last: String, val months: Map<String, Int>
    )

    private suspend fun scan(layer: String): Stats {
        val s = repo.snapshot()
        val tasks = s.tasks.filter { !it.finished() && it.status != "已延期" }.sortedBy { it.date }
        var bound = 0; var stale = 0; var noScope = 0; var noPaper = 0; var vocab = 0; var rangeErrors = 0
        val months = sortedMapOf<String, Int>()
        tasks.forEach { task ->
            val scope = TaskScopes.of(s, task)
            val view = taskQuiz(s, task)
            val binding = s.record<TaskQuizBinding>("task-quiz:${task.id}")
            var reason: String
            var status: String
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
            mapping.append("$layer\t${task.date}\t${task.id}\t$unit\t$step\t$subject\t${task.kind}\t$status\t$reason\n")
            val month = YearMonth.from(LocalDate.parse(task.date)).toString()
            months[month] = (months[month] ?: 0) + 1
        }
        return Stats(tasks.size, bound, stale, noScope, noPaper, vocab, rangeErrors,
            tasks.firstOrNull()?.date ?: "-", tasks.lastOrNull()?.date ?: "-", months)
    }

    private fun report(layer: String, config: String, st: Stats) {
        summary.appendLine("### $layer")
        summary.appendLine("配置：$config")
        summary.appendLine("适用任务：${st.tasks}　已绑定：${st.bound}　待重配：${st.stale}　无范围：${st.noScope}")
        summary.appendLine("真实缺稿：${st.noPaper}　词汇待记录：${st.vocab}　范围错误：${st.rangeErrors}")
        summary.appendLine("日期范围：${st.first} → ${st.last}　按月：${st.months.entries.joinToString { "${it.key}=${it.value}" }}")
        summary.appendLine()
    }

    @Test fun layerA_syntheticFourteenDaySample() = runBlocking {
        availability(full = true)
        repo.plan(today, days = 14, recalculate = true)
        val st = scan("A-14天合成")
        report("A-14天合成样本", "每日可用 0–1440 分钟，repo.plan(days=14)", st)
        assertTrue("样本应有任务", st.tasks > 0)
        assertEquals("合成样本不该出现范围错误", 0, st.rangeErrors)
        // 这是样本自身的边界：只覆盖 14 天，不能当作全程结论。
        assertTrue("14 天样本不应跨过 2026-11-10：${st.last}", st.last <= LocalDate.parse(today.toString()).plusDays(20).toString())
        flush("A")
    }

    @Test fun layerB_foundationToRoundOneEnd() = runBlocking {
        availability(full = true)
        repo.planFoundation(today)
        val s = repo.snapshot()
        val hr = s.record<FoundationSummary>(FoundationHorizon.RECORD)
        val st = scan("B-全程全天")
        report("B-全程基础（全天可用）", "每日可用 0–1440 分钟，planFoundation($today)", st)
        summary.appendLine("全程摘要：end=${hr?.foundationEnd} complete=${hr?.complete} blockers=${hr?.blockers} unfinished=${hr?.unfinished?.size}")
        summary.appendLine()
        assertEquals("全程计划不应出现范围错误", 0, st.rangeErrors)
        assertTrue("全程计划应至少排到 2026-12：${st.last}", st.last >= "2026-12-01")
        flush("B")
    }

    @Test fun layerC_schoolWeekWindows() = runBlocking {
        availability(full = false)
        repo.planFoundation(today)
        val s = repo.snapshot()
        val hr = s.record<FoundationSummary>(FoundationHorizon.RECORD)
        val st = scan("C-学期周窗口")
        report("C-学期周窗口（工作日 19:00–22:30，周末两段）", "planFoundation($today)", st)
        summary.appendLine("全程摘要：end=${hr?.foundationEnd} complete=${hr?.complete} blockers=${hr?.blockers} unfinished=${hr?.unfinished?.size}")
        summary.appendLine()
        assertEquals("受限窗口下也不该出现范围错误", 0, st.rangeErrors)
        flush("C")
    }

    @Test fun layerD_carryAndDeferDoNotInventPapers() = runBlocking {
        availability(full = false)
        repo.planFoundation(today)
        val before = repo.snapshot()
        val task = before.tasks.firstOrNull { it.date == today.toString() && TaskScopes.isReading(it.kind) }
            ?: before.tasks.first { it.date == today.toString() }
        repo.defer(task)
        val after = repo.snapshot()
        val carry = after.tasks.filter { it.id.startsWith("carry:") }
        var carryWithPaper = 0
        carry.forEach { c ->
            if (taskQuiz(after, c).questions.isNotEmpty()) carryWithPaper++
        }
        val st = scan("D-延期后")
        report("D-延期/carry", "对 ${task.id} 执行 defer，再扫描", st)
        summary.appendLine("carry 任务：${carry.size}　其中被塞卷：$carryWithPaper")
        summary.appendLine()
        assertEquals("续学任务不能领新卷", 0, carryWithPaper)
        flush("D")
    }

    /** JUnit 每个用例一个新实例，所以按层各写一个文件，避免后一层覆盖前一层。 */
    private fun flush(layer: String) {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        File(dir, "quiz-coverage-207-$layer.txt").writeText(
            "2.0.7 分层小测覆盖扫描（$today）\n层：$layer\n生成方式：CoverageLayersScanTest（合成库）\n\n" + summary
        )
        File(dir, "quiz-coverage-207-$layer-mapping.tsv").writeText(mapping.toString())
    }
}
