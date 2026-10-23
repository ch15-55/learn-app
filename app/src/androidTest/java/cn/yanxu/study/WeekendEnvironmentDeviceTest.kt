package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyAvailability
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.engine.WeekendCourses
import cn.yanxu.study.engine.WeekendEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 周末课环境就绪状态的设备级正反例。
 *
 * 1. 什么都没确认 → 状态是"未确认"，材料写明当前可做的部分，真实实操不计入完成；
 * 2. 用户确认就绪 → 材料换成"已确认就绪"，完成判据才包含真实实操；
 * 3. 状态存在 versions 辅助表里，重开库后不丢（随备份走）；
 * 4. 不虚构就绪：没有记录就一定读成未确认；
 * 5. 缺可读正文的单元不排（缺材料仅内部保留）；有正文的单元照排并带教学正文。
 */
@RunWith(AndroidJUnit4::class)
class WeekendEnvironmentDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val saturday = LocalDate.of(2026, 10, 24)

    /** 一块"需要板卡"的合成单元：正文与题卷口径与真实单元一致，不依赖某一门课是否已写完。 */
    private val boardSection = WeekendCourses.Section(
        label = "合成单元",
        objective = "能说清时钟树与外设使能的关系",
        practice = "画出时钟树并标出每级分频",
        done = "能独立配置时钟并在调试器里验证",
        needsBoard = true,
        content = "时钟树：从外部晶振到各外设时钟，每一级都是分频。写清每一级的除数。",
        prepared = "先把时钟树画出来并标出各级分频值，不上板验证。",
        preparedDone = "能画出时钟树并算出各级分频值"
    )
    private val boardCourse = WeekendCourses.Course(
        id = "probe", name = "合成课程", dayOfWeek = java.time.DayOfWeek.SATURDAY,
        startMinute = 540, endMinute = 600, minutes = 60, prerequisite = null,
        material = "合成夹具", sections = listOf(boardSection)
    )

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        db = Room.databaseBuilder(app, StudyDatabase::class.java, "weekend-env.db").build()
        repo = Repository(app, db)
        repo.initialize(includePersonalSchedule = false)
        repo.saveProfile(
            app.repository.snapshot().profile.copy(startDate = saturday.toString(), onboarded = true),
            app.repository.snapshot().goal
        )
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("env-$it", it, 480, 1380) })
    }

    @After fun cleanup() {
        if (::db.isInitialized) db.close()
        app.deleteDatabase("weekend-env.db")
    }

    private fun plan(): StudySnapshot = runBlocking(Dispatchers.IO) {
        repo.planFoundation(saturday, LocalDateTime.of(2026, 10, 24, 8, 0))
        repo.snapshot()
    }

    private fun material(env: WeekendEnvironment.State): String =
        WeekendCourses.material(
            boardCourse, boardSection, 0, unitOf("probe", 0), 540, emptyList(), null, env
        )

    private fun criterion(text: String): String =
        text.lineSequence().map { it.trim() }.first { it.startsWith("完成判据：") }
            .substringAfter("完成判据：")

    /** 单元身份口径与 [WeekendCourses.Course.unitId] 一致：`<节点>#<小节>#<步>`。 */
    private fun unitOf(courseId: String, sectionIndex: Int): String =
        "${WeekendCourses.NODE_PREFIX}$courseId#$sectionIndex#0"

    @Test fun nothingConfirmedMeansNotReadyAndTheCriterionIsThePreparedOne() = runBlocking(Dispatchers.IO) {
        val state = WeekendEnvironment.read(repo.snapshot())
        assertFalse("没有记录时不能认为板卡已就绪", state.boardReady)
        assertFalse("没有记录时不能认为凭据已就绪", state.credentialsReady)
        val text = material(state)
        assertTrue("材料应写明板卡未确认：\n$text", text.contains("板卡与工程未确认"))
        assertTrue("材料应写明当前可做的部分：\n$text", text.contains("当前可做："))
        val done = criterion(text)
        assertTrue("未就绪时的判据应当只算准备与五题：$done", done.contains("待你确认环境后补做"))
        assertFalse("未就绪时不能声称做过板卡实验", text.contains("已完成硬件实验"))
    }

    @Test fun userConfirmationSwitchesTheMaterialAndSurvivesRestart() = runBlocking(Dispatchers.IO) {
        repo.setWeekendEnvironment(
            WeekendEnvironment.State(boardReady = true, toolchain = "CubeIDE 1.16 / GCC 13")
        )
        val text = material(WeekendEnvironment.read(repo.snapshot()))
        assertTrue("确认后材料应写明已就绪：\n$text", text.contains("板卡与工程已由你确认就绪"))
        assertTrue("确认后材料应带上工具链", text.contains("CubeIDE 1.16"))
        assertFalse("确认后判据应包含真实实操，不再是准备口径：${criterion(text)}",
            criterion(text).contains("待你确认环境后补做"))
        // 重开库：状态必须还在（存在 versions 辅助表里，随备份走）。
        db.close()
        db = Room.databaseBuilder(app, StudyDatabase::class.java, "weekend-env.db").build()
        repo = Repository(app, db)
        val state = WeekendEnvironment.read(repo.snapshot())
        assertTrue("重启后板卡就绪状态不能丢", state.boardReady)
        assertEquals("重启后工具链记录不能丢", "CubeIDE 1.16 / GCC 13", state.toolchain)
    }

    @Test fun everyCatalogUnitHasReadableContentAndScheduledUnitsCarryIt() = runBlocking(Dispatchers.IO) {
        val snapshot = plan()
        // 目录里的每个单元都必须有可读正文：正文还没写出来的小节属于"缺材料仅内部保留"，
        // 排课入口不排它，也不进前台计划/提醒/缺口清单。
        val noContent = WeekendCourses.courses.flatMap { c ->
            c.sections.withIndex()
                .filter { (_, s) -> !WeekendCourses.hasReadableContent(s) }
                .map { (i, _) -> unitOf(c.id, i) }
        }
        assertTrue("还有单元缺可读正文：$noContent", noContent.isEmpty())
        // 已写正文与题卷的单元照排，并带上教学正文。
        val mcu = snapshot.tasks.filter { it.nodeId == "weekend-mcu" }
        assertTrue("有正文的单元应当排进计划", mcu.isNotEmpty())
        mcu.forEach {
            assertTrue("材料应带可读教学正文：\n${it.customSource}", it.customSource.contains("教学正文："))
        }
        val plannedUnits = snapshot.tasks
            .filter { it.nodeId.startsWith(WeekendCourses.NODE_PREFIX) }
            .map { it.customSource.lineSequence().map { l -> l.trim() }.first { l -> l.startsWith("单元：") }.substringAfter("单元：") }
            .toSet()
        assertTrue("周末应当排进至少一个单元：$plannedUnits", plannedUnits.isNotEmpty())
        // 排进来的每个单元都必须有可读正文——这正是"缺正文不排"的反面。
        val blankScheduled = plannedUnits.filter { unit ->
            val parts = unit.removePrefix(WeekendCourses.NODE_PREFIX).split("#")
            val course = WeekendCourses.courses.firstOrNull { it.id == parts.getOrNull(0).orEmpty() }
            val index = parts.getOrNull(1)?.toIntOrNull() ?: -1
            course?.sections?.getOrNull(index)?.content?.isBlank() != false
        }
        assertTrue("没有正文的单元不应被排进计划：$blankScheduled", blankScheduled.isEmpty())
    }

    @Test fun everyScheduledWeekendUnitKeepsItsOwnIdentity() = runBlocking(Dispatchers.IO) {
        val snapshot = plan()
        val weekend = snapshot.tasks.filter { it.nodeId.startsWith(WeekendCourses.NODE_PREFIX) }
        assertTrue("周末应当有任务", weekend.isNotEmpty())
        weekend.forEach {
            val unit = it.customSource.lineSequence().map { l -> l.trim() }
                .first { l -> l.startsWith("单元：") }.substringAfter("单元：")
            assertEquals("任务号必须与申报单元一致", "h6:$unit", it.id)
        }
    }
}
