package cn.yanxu.study

import android.content.Intent
import android.os.Build
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.StudyAvailability
import cn.yanxu.study.data.TaskAssignment
import cn.yanxu.study.data.TaskIdentity
import cn.yanxu.study.data.finished
import cn.yanxu.study.data.putRecord
import cn.yanxu.study.data.saveProgram
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.GentlePlanner
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.ui.StudyTimerService
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** 真实按钮：课表里改休息日，全程不出现截止日之后的月份。 */
class Round1710UiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val day = LocalDate.now()
    private val keptId = "h6:math-008#0"

    @Before fun seed() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.stopService(Intent(app, StudyTimerService::class.java))
        StudyTimerService.task.value = null
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        app.database.clearAllTables()
        val repo = app.repository
        repo.initialize(includePersonalSchedule = false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = day.toString(), dailyMinutes = 40), s.goal)
        repo.dao.clearTasks()
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("win-$it", it, 8 * 60, 22 * 60) })
        repo.saveProgram(StudyProgram(startDate = day.toString(), initialMinutes = 40, ceilingMinutes = 180), false)
        val nodes = repo.dao.nodes()
        val node = nodes.first { it.id == "math-008" }.copy(prerequisites = "")
        val next = nodes.first { GentlePlanner.track(it) == "co" }.copy(prerequisites = "")
        repo.dao.clearNodes()
        repo.dao.putNodes(listOf(node, next))
        val source = "轮次：基础\n单元：math-008#0\n学习线：math\n范围：审计用保留任务"
        repo.dao.putTasks(listOf(LearningTask(keptId, node.id, "2027-04-02", "审计用保留任务", 25, "基础", note = "已有笔记须保留", customSource = source)))
        repo.dao.putAssignments(listOf(TaskAssignment(keptId, keptId, "2027-04-02", 8 * 60, 8 * 60 + 25)))
        repo.putRecord("task-identity:$keptId", TaskIdentity(FoundationHorizon.ORIGIN, "math-008#0", 0))
        repo.planFoundation(day, day.atStartOfDay())
    }

    @Test fun restDayFormAndHiddenAprilChip() {
        val weekday = runBlocking(Dispatchers.IO) {
            val open = app.repository.snapshot().tasks.filter { it.id != keptId && !it.finished() }
            assertTrue("休息日验收需要一条还没开始的预排", open.isNotEmpty())
            open.minOf { LocalDate.parse(it.date).dayOfWeek.value }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(30000) { rule.onAllNodesWithText("计划").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("计划").performClick()
            rule.onNodeWithText("课表与时间").performScrollTo().performClick()
            rule.onNodeWithText("编辑学习窗口 / 休息日").performScrollTo().performClick()
            rule.waitUntil(10000) { rule.onAllNodesWithText("学习窗口与休息日").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("周$weekday").performClick()
            rule.onNodeWithText("这一天休息").performClick()
            rule.onNodeWithText("保存改过的星期").performClick()
            rule.waitUntil(120000) { rule.onAllNodesWithText("学习窗口已保存").fetchSemanticsNodes().isNotEmpty() }
            val afterRest = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
            assertTrue(afterRest.tasks.none { it.id != keptId && !it.finished() && LocalDate.parse(it.date).dayOfWeek.value == weekday })
            rule.onNodeWithText("全程").performScrollTo().performClick()
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("清除筛选"))
            assertEquals(0, rule.onAllNodesWithText("2027-04").fetchSemanticsNodes().size)
            val kept = runBlocking(Dispatchers.IO) { app.repository.snapshot().tasks.single { it.id == keptId } }
            assertEquals("已有笔记须保留", kept.note)
            assertEquals("2027-04-02", kept.date)
            assertFalse(kept.finished())
        }
    }
}
