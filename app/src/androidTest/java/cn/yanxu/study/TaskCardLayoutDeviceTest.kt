package cn.yanxu.study

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.WeekendCourses
import cn.yanxu.study.ui.TaskCard
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class TaskCardLayoutDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private fun checkDuration(width: Int, scale: Float, subject: String) {
        DeviceGuard.requireOwnedEmulator()
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        val node = SyllabusNode("custom-ui-card", subject, "", "合成知识点", "合成章节", "", "", "", 0, "", "", 1)
        val task = LearningTask("ui-card", node.id, "2026-10-26", "核对任务卡显示边界", 25, "基础续")
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK, "")).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    MaterialTheme { Box(Modifier.width(width.dp)) { TaskCard(task, StudySnapshot(nodes = listOf(node)), onClick = {}) } }
                }
            } }
            val duration = rule.onNodeWithText("25 分钟", useUnmergedTree = true)
            duration.assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            duration.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(1, layouts.size)
            assertEquals("Duration should stay on one line at $width/$scale", 1, layouts.single().lineCount)
            assertFalse("Duration width overflow at $width/$scale", layouts.single().didOverflowWidth)
            assertFalse("Duration height overflow at $width/$scale", layouts.single().didOverflowHeight)
            println("TASK_CARD width=$width fontScale=$scale read=1 expected=1 missing=0 durationVisible=1")
        }
    }
    @Test fun largeWeekendLabelKeepsDurationVisible() = checkDuration(220, 2f, WeekendCourses.SUBJECT_ID)
    @Test fun narrowMathCardKeepsDurationVisible() = checkDuration(180, 1.6f, "math")
}
