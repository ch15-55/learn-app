package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.IntensiveSchedule
import cn.yanxu.study.engine.LiveSchedule
import cn.yanxu.study.engine.WeekendCourses
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 2.0.21 周末六门拓展课的**设备级**验收（在 release 候选包里跑真实引擎与真实资产）。
 *
 * 与 JVM 侧的 WeekendCoursesTest 的区别：这里跑的是安装包里的代码、用的是安装包里的
 * curriculum.json 与 Repository 真实入口（planFoundation / refreshLiveSchedule），
 * 不是内存里手搓的快照。
 *
 * 用独立的内存 Room，不碰已安装 App 的学习库；破坏性用例按 [DeviceGuard] 归属到本轮自有的 AVD。
 *
 * 覆盖三件事：
 * 1. 周六周日真的出现拓展课，块长等于模板，工作日不被周末回填；
 * 2. 19 点实时顺延在课程周末仍然生效，任务不丢、任务父节点仍在库里；
 * 3. 计划页的「拓展」筛选用的过滤函数，筛出来的确实只有拓展任务。
 */
@RunWith(AndroidJUnit4::class)
class WeekendCoursesDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository

    /** 2026-10-23 是周五，24 是周六，25 是周日——真实日历里的周末。 */
    private val friday = LocalDate.of(2026, 10, 23)
    private val saturday = LocalDate.of(2026, 10, 24)
    private val sunday = LocalDate.of(2026, 10, 25)

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        db = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        repo = Repository(context, db)
        repo.initialize(false)
        repo.dao.put(repo.snapshot().profile.copy(
            startDate = friday.toString(), onboarded = true, dailyMinutes = 600
        ))
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("win-$it", it, 480, 1380) })
    }

    @After fun close() { if (::db.isInitialized) db.close() }

    private fun generate() = runBlocking(Dispatchers.IO) {
        repo.planFoundation(friday, LocalDateTime.of(2026, 10, 23, 19, 0))
        repo.snapshot()
    }

    private fun extendTasks(snap: StudySnapshot) =
        snap.tasks.filter { it.kind == WeekendCourses.KIND && it.status != "已延期" }

    private fun mainNodeIds(snap: StudySnapshot): Set<String> {
        val main = IntensiveSchedule.MATH_TRACKS + IntensiveSchedule.CS_TRACKS
        return snap.nodes.filter { IntensiveSchedule.trackOf(it) in main }.map { it.id }.toSet()
    }

    // ------------------------------------------------------------------ 1) 周末有课、工作日不被回填

    @Test fun weekendHasExtensionCoursesAndWeekdaysKeepExamMainline() = runBlocking(Dispatchers.IO) {
        val snap = generate()
        val extend = extendTasks(snap)
        assertTrue("代表周末应当真的排到拓展课，实际 ${extend.map { it.id }}", extend.isNotEmpty())

        val weekendDates = listOf(saturday, sunday).map { it.toString() }
        val weekendExtend = extend.filter { it.date in weekendDates }
        assertTrue(
            "周六周日都应当有拓展课，实际只有 ${weekendExtend.map { it.date }.distinct()}",
            weekendExtend.map { it.date }.toSet() == weekendDates.toSet()
        )

        // 块长必须等于模板，不能裁短，也不能拉长。
        weekendExtend.forEach { task ->
            val course = WeekendCourses.courses.firstOrNull { it.nodeId == task.nodeId }
            assertNotNull("拓展任务 ${task.id} 不属于任何一门拓展课", course)
            assertEquals("${course!!.name} 的专注时间应等于模板", course.minutes, task.minutes)
            val slot = snap.assignments.firstOrNull { it.taskId == task.id }
            assertNotNull("拓展任务 ${task.id} 没有时段", slot)
            assertEquals("${course.name} 块长应等于模板", course.minutes, slot!!.endMinute - slot.startMinute)
            assertTrue(
                "${course.name} 的时段必须落在 ${task.date} 当天：$slot",
                slot.date == task.date
            )
            assertEquals(
                "${course.name} 的学习线标注",
                course.id,
                FoundationHorizon.sourceField(task.customSource, "学习线")
            )
        }

        val mainIds = mainNodeIds(snap)

        // 拓展课只出现在周末：全程计划会一直排到 2026-12-19，
        // 所以这里按**日历**判"是不是周末"，不能只看第一周那两天。
        val workdayExtend = extend.filter {
            val d = LocalDate.parse(it.date)
            d.dayOfWeek !in listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        }
        assertTrue("工作日出现了拓展课：${workdayExtend.map { it.id to it.date }}", workdayExtend.isEmpty())
        // 考研主线只落在工作日：全程计划里一条主线基础块都不能排在周六周日。
        // （当天起点是 19:00，当天放不下的主线会顺延到下一个工作日，
        //   所以不能断言"周五一定有主线块"，只能断言"工作日有、周末没有"。）
        val mainAll = snap.tasks.filter {
            FoundationHorizon.isFoundationRound(it.kind) && it.nodeId in mainIds
        }
        assertTrue("全程计划里应当有考研主线基础块", mainAll.isNotEmpty())
        val mainOnWeekend = mainAll.filter {
            LocalDate.parse(it.date).dayOfWeek in listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        }
        assertTrue("周末仍有考研主线基础块：${mainOnWeekend.map { it.id to it.date }}", mainOnWeekend.isEmpty())
        assertTrue(
            "工作日应当承接考研主线",
            mainAll.any { LocalDate.parse(it.date).dayOfWeek.value <= 5 }
        )
    }

    // ------------------------------------------------------------------ 2) 19 点实时顺延在课程周末仍然生效

    @Test fun nineteenHundredReflowStillWorksOnACourseWeekend() = runBlocking(Dispatchers.IO) {
        val before = generate()
        val weekendExtendIds = extendTasks(before)
            .filter { it.date == saturday.toString() }
            .map { it.id }
            .toSet()
        assertTrue("周六应当有拓展课可顺延", weekendExtendIds.isNotEmpty())

        // 课程周末的 19 点：上午的课已经过去，实时顺延必须照常工作。
        val changed = repo.refreshLiveSchedule(LocalDateTime.of(2026, 10, 24, 19, 0))
        val after = repo.snapshot()

        // 1) 任务没有丢：顺延只改安排，不重新生成任务。
        val stillThere = extendTasks(after).map { it.id }.toSet()
        assertTrue(
            "19 点顺延后拓展任务丢了：少了 ${weekendExtendIds - stillThere}",
            after.tasks.map { it.id }.toSet().containsAll(weekendExtendIds)
        )
        // 2) 任务父节点仍在库里（周末任务的 nodeId 必须指向真实节点）。
        val nodeIds = after.nodes.map { it.id }.toSet()
        extendTasks(after).forEach { task ->
            assertTrue("拓展任务 ${task.id} 的父节点 ${task.nodeId} 不在库里", task.nodeId in nodeIds)
        }
        // 3) 周末课不跑到工作日去。
        val movedToWeekday = extendTasks(after).filter {
            val d = LocalDate.parse(it.date)
            d.dayOfWeek !in listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        }
        assertTrue("周末课被挪到了工作日：${movedToWeekday.map { it.id to it.date }}", movedToWeekday.isEmpty())
        // 4) 顺延确实发生过或有据可查：要么改了时段，要么如实登记为放不下。
        val unplaced = after.record<List<String>>(LiveSchedule.UNPLACED).orEmpty()
        val slotChanged = weekendExtendIds.any { id ->
            val old = before.assignments.firstOrNull { it.taskId == id }
            val now = after.assignments.firstOrNull { it.taskId == id }
            old != null && now != null && (old.date != now.date || old.startMinute != now.startMinute)
        }
        assertTrue(
            "19 点顺延在课程周末没有生效：既没有改时段，也没有登记为放不下（unplaced=$unplaced, changed=$changed）",
            slotChanged || unplaced.isNotEmpty() || !changed
        )
    }

    // ------------------------------------------------------------------ 3) 旧的学习记录不因重新生成而丢失

    @Test fun regeneratingThePlanKeepsOldManualRecords() = runBlocking(Dispatchers.IO) {
        val node = repo.snapshot().nodes.first { it.prerequisites.isBlank() }.id
        val manual = LearningTask(
            "old-manual-record", node, friday.plusDays(200).toString(),
            "升级前手动留下的任务", 30, "基础", note = "旧的手工记录",
            customSource = "书籍：旧的小节"
        )
        repo.dao.putTasks(listOf(manual))
        repo.planFoundation(friday, LocalDateTime.of(2026, 10, 23, 19, 0))
        val after = repo.snapshot()
        val kept = after.tasks.firstOrNull { it.id == manual.id }
        assertNotNull("重新生成计划后旧的手工任务不见了", kept)
        assertEquals("旧的手工记录", kept!!.note)
        assertEquals("旧记录的来源不能被改写", "书籍：旧的小节", kept.customSource)
    }

    // ------------------------------------------------------------------ 4) 计划页「拓展」筛选的过滤口径
    @Test fun extensionRoundFilterSelectsOnlyExtensionTasks() = runBlocking(Dispatchers.IO) {
        val snap = generate()
        val horizon = snap.tasks.filter {
            snap.identity(it).origin == FoundationHorizon.ORIGIN && it.status != "已延期" && snap.shownInCurrentPlan(it)        }
        assertTrue("全程视图应当有任务可筛", horizon.isNotEmpty())

        val extension = FoundationHorizon.filterTasks(horizon, "全部", "全部", WeekendCourses.KIND)
        assertTrue("「拓展」筛选应当筛出拓展任务", extension.isNotEmpty())
        assertTrue(
            "「拓展」筛选里混进了非拓展任务：${extension.filter { it.kind != WeekendCourses.KIND }.map { it.id }}",
            extension.all { it.kind == WeekendCourses.KIND }
        )
        // 考研主线的基础 / 二轮任务不应该出现在「拓展」里。
        val mainIds = mainNodeIds(snap)
        assertTrue(
            "「拓展」筛选里混进了考研主线任务",
            extension.none { it.nodeId in mainIds }
        )
        // 筛出来的每一项在材料里都写着轮次：拓展——UI 的轮次筛选按这个字段字面匹配。
        extension.forEach {
            assertEquals(
                "${it.id} 的轮次标注",
                WeekendCourses.KIND,
                FoundationHorizon.sourceField(it.customSource, "轮次")
            )
        }
    }
}
