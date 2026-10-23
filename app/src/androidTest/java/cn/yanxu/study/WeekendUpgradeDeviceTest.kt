package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyAvailability
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.StudyPlanVersion
import cn.yanxu.study.data.record
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.IntensiveSchedule
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.WeekendCourses
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 2026-10-23 缺陷修复的设备级回归：升级用户拿不到周末拓展课。
 *
 * 真实缺陷：2.0.20 及更早没有周末规则，把周六周日记成了 math / cs；
 * 升级上来后这份"学习日类型"记录优先于周末判定，周六周日被钉成主线日，
 * 六门拓展课一条都排不上（实测：把那一行删掉后才恢复）。
 *
 * 这里用**独立的内存 Room**（不碰已安装 App 的学习库）复刻这条升级路径：
 * 1. 迁移：旧记录里的周末条目被纠正成拓展日，工作日的条目原样保留；
 * 2. 判定：即使库里**仍然**留着"周末=cs"的记录（迁移前、或从旧备份恢复），
 *    全程计划在周末也必须排拓展课，且不排考研主线。
 */
@RunWith(AndroidJUnit4::class)
class WeekendUpgradeDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val friday = LocalDate.of(2026, 10, 23)
    private val saturday = LocalDate.of(2026, 10, 24)
    private val sunday = LocalDate.of(2026, 10, 25)
    private val gson = Gson()

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        db = Room.inMemoryDatabaseBuilder(app, StudyDatabase::class.java).build()
        repo = Repository(app, db)
    }

    @After fun close() { if (::db.isInitialized) db.close() }

    /** 复刻旧版本留下的记录：周末被记成主线日，工作日是数学日。 */
    private suspend fun writeLegacyDayKinds() {
        repo.dao.putVersions(listOf(StudyPlanVersion(
            IntensiveSchedule.DAY_KIND_RECORD, System.currentTimeMillis(), Planner.RULE_VERSION,
            gson.toJson(mapOf(
                friday.toString() to "math",
                saturday.toString() to "cs",
                sunday.toString() to "math"
            ))
        )))
    }

    @Test fun legacyWeekendDayKindsAreRepairedOnInitialize() = runBlocking(Dispatchers.IO) {
        writeLegacyDayKinds()
        repo.initialize(includePersonalSchedule = false)
        val record = repo.snapshot().record<Map<String, String>>(IntensiveSchedule.DAY_KIND_RECORD).orEmpty()
        assertEquals("周六应被纠正成拓展日", "extend", record[saturday.toString()])
        assertEquals("周日应被纠正成拓展日", "extend", record[sunday.toString()])
        assertEquals("工作日的类型原样保留", "math", record[friday.toString()])
        // 迁移幂等：再跑一次不改变结果。
        repo.initialize(includePersonalSchedule = false)
        val again = repo.snapshot().record<Map<String, String>>(IntensiveSchedule.DAY_KIND_RECORD).orEmpty()
        assertEquals(again, record)
    }

    @Test fun weekendStillGetsExtensionCoursesWithLegacyRecordPresent() = runBlocking(Dispatchers.IO) {
        repo.initialize(includePersonalSchedule = false)
        // 迁移跑完之后**仍然**把旧记录写回去：判定本身必须独立于迁移也站得住。
        writeLegacyDayKinds()
        repo.dao.put(repo.snapshot().profile.copy(startDate = friday.toString(), onboarded = true))
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("win-$it", it, 480, 1380) })
        repo.planFoundation(friday, LocalDateTime.of(2026, 10, 23, 19, 0))
        val snap = repo.snapshot()
        val weekendDates = listOf(saturday.toString(), sunday.toString())
        val weekend = snap.tasks.filter { it.kind == WeekendCourses.KIND && it.date in weekendDates }
        assertTrue("周末应当排到拓展课，实际 ${weekend.map { it.id }}", weekend.isNotEmpty())
        val mainIds = snap.nodes
            .filter { IntensiveSchedule.trackOf(it) in (IntensiveSchedule.MATH_TRACKS + IntensiveSchedule.CS_TRACKS) }
            .map { it.id }.toSet()
        val mainOnWeekend = snap.tasks.filter {
            it.date in weekendDates && FoundationHorizon.isFoundationRound(it.kind) && it.nodeId in mainIds
        }
        assertTrue("周末不该再有考研主线基础块：${mainOnWeekend.map { it.id to it.date }}", mainOnWeekend.isEmpty())
    }
}
