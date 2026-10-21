package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.ExamFocusMode
import cn.yanxu.study.engine.Planner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 第零节口径的设备侧验证：默认「每天没有课」、切换后重启仍生效、个人挡期照挡、重复刷新不抖动。
 *
 * 只用独立的内存 Room，不碰已安装 App 的学习库；破坏性用例按 [DeviceGuard] 归属到本轮自有的 AVD。
 */
class ExamFocusDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val day = LocalDate.of(2026, 10, 21)
    private val dow = day.dayOfWeek.value

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        db = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        repo = Repository(context, db)
        repo.initialize(includePersonalSchedule = false)
        repo.dao.put(repo.snapshot().profile.copy(startDate = day.toString(), onboarded = false))
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("win-$it", it, 480, 900) })
    }

    @After fun close() { if (::db.isInitialized) db.close() }

    private suspend fun seedCourses() {
        repo.dao.clearCourses()
        repo.dao.putCourses(listOf(
            CourseSchedule("block:audit-personal", "个人挡期：体检", dow, 600, 660,
                exactDate = day.toString(), category = "临时挡期"),
            CourseSchedule("personal:school", "大学课程：线性代数", dow, 720, 780,
                exactDate = day.toString(), category = "大学课程")
        ))
    }

    private fun overlaps(slots: List<cn.yanxu.study.engine.MinuteSlot>, start: Int, end: Int) =
        slots.any { it.start < end && it.end > start }

    /** 1) 新装默认就是「每天没有课」；用户切回旧口径后，重开 App 仍然保持旧口径。 */
    @Test fun focusModeIsPersistedAndSurvivesRestart() = runBlocking(Dispatchers.IO) {
        assertTrue("新装没有记录时必须默认按「每天没有课」",
            ExamFocusMode.ignoresCourses(repo.snapshot()))
        repo.setExamFocusMode(false)
        val reopened = Repository(context, db)
        assertFalse("用户显式切回「避开上课时间」后，重开 App 不能被默认值改回去",
            ExamFocusMode.ignoresCourses(reopened.snapshot()))
        repo.setExamFocusMode(true)
        val reopenedAgain = Repository(context, db)
        assertTrue("用户切回「每天没有课」后，重开 App 仍然保持新口径",
            ExamFocusMode.ignoresCourses(reopenedAgain.snapshot()))
    }

    /** 2) 学校课程在「每天没有课」下不再挡排程；个人挡期两种模式下都照挡。 */
    @Test fun personalBlockStillBlocksWhileSchoolCourseIsIgnored() = runBlocking(Dispatchers.IO) {
        seedCourses()
        repo.setExamFocusMode(true)
        val ignored = Planner.freeSlots(repo.snapshot(), day)
        assertFalse("个人挡期在「每天没有课」模式下也必须挡住",
            overlaps(ignored, 600, 660))
        assertTrue("学校课程在「每天没有课」模式下不再挡排程，该时段应当可用",
            overlaps(ignored, 720, 780))

        repo.setExamFocusMode(false)
        val avoided = Planner.freeSlots(repo.snapshot(), day)
        assertFalse("个人挡期在「避开上课时间」模式下同样必须挡住",
            overlaps(avoided, 600, 660))
        assertFalse("学校课程在「避开上课时间」模式下必须挡住",
            overlaps(avoided, 720, 780))
    }

    /** 3) 同一时刻重复刷新不抖动：第二次不改动任何任务与时间。 */
    @Test fun repeatedLiveRefreshDoesNotShake() = runBlocking(Dispatchers.IO) {
        repo.dao.clearAvailability()
        repo.dao.putAvailability(listOf(StudyAvailability("win", dow, 540, 720)))
        val ds = day.toString()
        val t = LearningTask("r7:$ds:math-008:理解", "math-008", ds, "合成高数续学", 30, "理解")
        repo.dao.putTasks(listOf(t))
        repo.putRecord("task-identity:${t.id}", TaskIdentity("generated"))
        val now = day.atTime(10, 0)
        repo.refreshLiveSchedule(now)
        val first = repo.snapshot()
        val changed = repo.refreshLiveSchedule(now)
        val second = repo.snapshot()
        assertFalse("同一时刻重复刷新不应再改动任何安排", changed)
        assertEquals("重复刷新后任务集合必须一致",
            first.tasks.map { it.id to it.date }, second.tasks.map { it.id to it.date })
        assertEquals("重复刷新后时间安排必须一致",
            first.assignments.map { it.taskId to (it.date to it.startMinute to it.endMinute) },
            second.assignments.map { it.taskId to (it.date to it.startMinute to it.endMinute) })
    }
}
