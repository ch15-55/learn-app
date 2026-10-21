package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.finished
import cn.yanxu.study.data.progress
import cn.yanxu.study.data.record
import cn.yanxu.study.engine.ExamFocusMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2.0.17 → 2.0.18 覆盖升级的**读回阶段**：在升级后的 2.0.18 正式包上运行。
 *
 * 前提：宿主机已经执行
 *   1. 安装 2.0.17 正式包 → 运行 [Upgrade218SeedTest] 播种 → 结束 App 进程；
 *   2. `adb install -r` 覆盖安装 2.0.18 正式包 → 启动一次 App（让 Room 迁移与初始化真的跑一遍）；
 *   3. 运行本类读回同一份 `yanxu.db`。
 *
 * 这里核的不只是"装上了"，而是**任务、成绩、书签、草稿、课表、可用时间**逐条还在，
 * 以及升级后的排程口径按新规则生效（无记录时默认「每天没有课」，显式切换后持久化）。
 */
@RunWith(AndroidJUnit4::class)
class Upgrade218VerifyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun upgradedDataIsIntactAndNewModeApplies() = runBlocking {
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(context, db)
        try {
            // 升级后第一次真实初始化（App 启动时也会做一次）
            repo.initialize(false)
            val s = repo.snapshot()

            // 1) 任务与状态
            val done = s.tasks.firstOrNull { it.id == "upg218-done" }
            assertNotNull("升级前的已完成任务必须还在", done)
            assertTrue("完成状态不能被升级改写（产品记为「等待复习」）", done!!.finished())
            val manual = s.tasks.firstOrNull { it.id == "upg218-manual" }
            assertNotNull("升级前的手工任务必须还在", manual)
            assertEquals("任务笔记不能丢", "升级前的手工记录", manual!!.note)

            // 2) 成绩 / 作答记录
            val attempts = s.attempts.filter { it.taskId == "upg218-done" }
            assertTrue("升级前的成绩必须还在", attempts.isNotEmpty())
            assertEquals("成绩数值不能被改写", 88, attempts.first().accuracy)

            // 3) 书签
            assertEquals("升级前的书签必须还在", "升级前的书签", s.progress(done.nodeId).locator)

            // 4) 草稿
            assertEquals("升级前的草稿必须还在", "升级前的草稿",
                s.record<String>("task-note-draft:upg218-manual"))

            // 5) 五题绑定
            assertTrue("升级前的五题绑定必须还在", s.versions.any { it.id == "task-quiz:upg218-manual" })

            // 6) 课表数据原样（模式切换与初始化都不得改写课表）
            val school = s.courses.firstOrNull { it.id == "personal:upg218-school" }
            val block = s.courses.firstOrNull { it.id == "block:upg218-keep" }
            assertNotNull("学校课程必须还在", school)
            assertNotNull("个人挡期必须还在", block)
            assertEquals("大学课程", school!!.category)
            assertEquals("临时挡期", block!!.category)
            assertEquals("课程名不能变", "大学课程：线性代数", school.name)

            // 7) 可用时间窗口原样
            assertTrue("可用时间窗口必须还在", s.availability.any { it.startMinute == 540 && it.endMinute == 1260 })

            // 8) 升级后的排程口径：没有记录时默认「每天没有课」；显式切换后持久化
            assertTrue("升级后的 App 默认应当是「每天没有课」", ExamFocusMode.ignoresCourses(s))
            repo.setExamFocusMode(false)
            assertFalse("显式切回「避开上课时间」后应当生效", ExamFocusMode.ignoresCourses(repo.snapshot()))
            assertTrue("切模式不得改写课表", repo.snapshot().courses.size == s.courses.size)
            assertTrue("切模式不得改写任务", repo.snapshot().tasks.any { it.id == "upg218-done" })
        } finally {
            db.close()
        }
    }
}
