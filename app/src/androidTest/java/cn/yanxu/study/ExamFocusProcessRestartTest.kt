package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.CourseSchedule
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.finished
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyAvailability
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.progress
import cn.yanxu.study.data.putRecord
import cn.yanxu.study.data.record
import cn.yanxu.study.engine.ExamFocusMode
import cn.yanxu.study.engine.Planner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * 排程口径在**真正进程重启**后是否仍然生效。
 *
 * 与 `ExamFocusDeviceTest` 的区别：那里用的是新建 Repository 对象读内存库，**不算杀进程**；
 * 这里用磁盘上的持久化 Room 库（`r218-focus-restart.db`），阶段之间由**宿主机**执行
 * `adb shell am force-stop cn.yanxu.study` 结束 App 进程，阶段二、三在新进程里重新打开同一个库文件。
 *
 * 跑法（三阶段，阶段之间必须由宿主机杀进程）：
 * ```
 * adb shell am instrument -w -e ownedAvd <本轮AVD> -e class cn.yanxu.study.ExamFocusProcessRestartTest#phase1SeedAndSwitchToAvoidCourses ...
 * adb shell am force-stop cn.yanxu.study
 * adb shell am instrument -w -e ownedAvd <本轮AVD> -e class cn.yanxu.study.ExamFocusProcessRestartTest#phase2VerifyAfterRealProcessRestart ...
 * adb shell am force-stop cn.yanxu.study
 * adb shell am instrument -w -e ownedAvd <本轮AVD> -e class cn.yanxu.study.ExamFocusProcessRestartTest#phase3SwitchBackAndVerifyAfterSecondRestart ...
 * ```
 */
@RunWith(AndroidJUnit4::class)
class ExamFocusProcessRestartTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "r218-focus-restart.db"
    private val day: LocalDate = LocalDate.now()
    private val dow: Int = day.dayOfWeek.value

    private fun open(): Pair<StudyDatabase, Repository> {
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, dbName).build()
        return db to Repository(context, db)
    }

    /** 阶段一：播种数据 + 显式切到「避开上课时间」。 */
    @Test fun phase1SeedAndSwitchToAvoidCourses() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        context.deleteDatabase(dbName)
        val (db, repo) = open()
        try {
            repo.initialize(false)
            repo.dao.put(repo.snapshot().profile.copy(startDate = day.toString(), onboarded = false))
            repo.dao.clearAvailability()
            repo.dao.putAvailability((1..7).map { StudyAvailability("win-$it", it, 480, 900) })
            repo.dao.clearCourses()
            repo.dao.putCourses(listOf(
                CourseSchedule("personal:school", "大学课程：线性代数", dow, 600, 660,
                    exactDate = day.toString(), category = "大学课程"),
                CourseSchedule("block:keep", "个人挡期：体检", dow, 720, 780,
                    exactDate = day.toString(), category = "临时挡期")
            ))
            val node = repo.dao.nodes().first { it.prerequisites.isBlank() }.id
            // 先建成未开始的任务，再走正式入口 complete() 记成绩与书签，
            // 这样成绩、书签、完成状态都是产品自己写出来的，不是手工塞进去的。
            val done = LearningTask("r218-done", node, day.toString(), "阶段一的已完成任务", 30, "理解")
            repo.dao.putTasks(listOf(done))
            repo.complete(done, 88, 2, "", "理解", "阶段一写入的笔记", BookProgress(node, locator = "阶段一书签"))
            repo.putRecord("task-note-draft:r218-done", "阶段一留下的草稿")

            assertTrue("阶段一默认应当是「每天没有课」", ExamFocusMode.ignoresCourses(repo.snapshot()))
            repo.setExamFocusMode(false)
            assertFalse("阶段一应当已经切到「避开上课时间」", ExamFocusMode.ignoresCourses(repo.snapshot()))
        } finally {
            db.close()
        }
    }

    /** 阶段二：宿主机杀进程之后，新进程读同一份库。 */
    @Test fun phase2VerifyAfterRealProcessRestart() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        val (db, repo) = open()
        try {
            val s = repo.snapshot()
            assertFalse("真正杀进程重启后，用户显式选的「避开上课时间」必须仍然生效",
                ExamFocusMode.ignoresCourses(s))

            // 课程数据原样：不被模式切换或初始化改写
            assertEquals("课表条目数不应变化", 2, s.courses.size)
            assertEquals("大学课程", s.courses.first { it.id == "personal:school" }.category)
            assertEquals("临时挡期", s.courses.first { it.id == "block:keep" }.category)
            assertEquals("个人挡期不是课程，两种模式都继续挡", true,
                ExamFocusMode.isPersonalBlock(s.courses.first { it.id == "block:keep" }))

            // 占用口径：旧口径下学校课程也挡；新口径下学校课程不挡，个人挡期照挡
            val slots = Planner.freeSlots(s, day)
            assertTrue("「避开上课时间」下学校课程应当占住 600-660",
                slots.none { it.start < 660 && it.end > 600 })
            assertTrue("个人挡期在「避开上课时间」下应当照挡",
                slots.none { it.start < 780 && it.end > 720 })

            // 历史数据原样：任务、成绩、书签、草稿
            val task = s.tasks.first { it.id == "r218-done" }
            assertTrue("完成状态不应被改写（产品按完成→进入复习流程记为「等待复习」）", task.finished())
            assertTrue("阶段一的成绩必须还在", s.attempts.any { it.taskId == "r218-done" })
            assertEquals("阶段一书签必须还在", "阶段一书签", s.progress(task.nodeId).locator)
            assertEquals("阶段一草稿必须还在", "阶段一留下的草稿",
                s.record<String>("task-note-draft:r218-done"))
        } finally {
            db.close()
        }
    }

    /** 阶段三：切回「每天没有课」，再杀一次进程后复核。 */
    @Test fun phase3SwitchBackAndVerifyAfterSecondRestart() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        val (db, repo) = open()
        try {
            val s = repo.snapshot()
            assertFalse("阶段三开始时仍应是「避开上课时间」", ExamFocusMode.ignoresCourses(s))
            repo.setExamFocusMode(true)
            assertTrue("阶段三应当已经切回「每天没有课」", ExamFocusMode.ignoresCourses(repo.snapshot()))
        } finally {
            db.close()
        }
    }

    /** 阶段四：第二次杀进程之后，新口径仍然生效，历史数据仍在。 */
    @Test fun phase4VerifyIgnoreModeAfterSecondRestart() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        val (db, repo) = open()
        try {
            val s = repo.snapshot()
            assertTrue("第二次杀进程重启后，用户切回的「每天没有课」必须仍然生效",
                ExamFocusMode.ignoresCourses(s))
            val slots = Planner.freeSlots(s, day)
            assertTrue("「每天没有课」下学校课程不再占住 600-660",
                slots.any { it.start <= 600 && it.end >= 660 })
            assertTrue("个人挡期在「每天没有课」下仍然照挡",
                slots.none { it.start < 780 && it.end > 720 })
            assertEquals("课程数据仍然原样", 2, s.courses.size)
            assertTrue("阶段一的成绩仍然在", s.attempts.any { it.taskId == "r218-done" })
        } finally {
            db.close()
        }
    }
}
