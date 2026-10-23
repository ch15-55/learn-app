package cn.yanxu.study

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.yanxuColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * 诊断探针（只取证，不改产品）：复刻 QuizRetryUiDeviceTest 的首页场景，
 * 把"今天每条任务的小测入口状态"写进外部文件，供宿主机复算。
 */
@RunWith(AndroidJUnit4::class)
class QuizHomeEntryProbeTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val today = LocalDate.now()

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val s = app.repository.snapshot()
        app.repository.saveProfile(s.profile.copy(startDate = today.toString(), onboarded = true), s.goal)
        app.repository.dao.putAvailability((1..7).map { StudyAvailability("quiz-$it", it, 0, 1440) })
    }

    @Test fun dumpHomeQuizEntryStates() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(30000) { rule.onAllNodesWithText("把今天，学扎实。").fetchSemanticsNodes().isNotEmpty() }
            rule.waitForIdle()
            val lines = mutableListOf<String>()
            lines += "today=${today} weekday=${today.dayOfWeek}"
            val snap = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
            val todays = snap.tasks.filter { it.date == today.toString() && it.status != "已延期" }
                .sortedBy { item -> snap.assignments.find { it.taskId == item.id }?.startMinute ?: 1440 }
            lines += "todayTasks=${todays.size}"
            todays.forEach { t ->
                val questions = runBlocking(Dispatchers.IO) { app.repository.questions(snap, t) }
                val entry = snap.quizEntry(t)
                val scope = cn.yanxu.study.engine.TaskScopes.of(snap, t)
                val binding = snap.record<TaskQuizBinding>("task-quiz:${t.id}")
                lines += "task id=${t.id} kind=${t.kind} node=${t.nodeId} title=${t.title} " +
                    "start=${snap.assignments.find { it.taskId == t.id }?.startMinute} " +
                    "questions=${questions.size} entry=$entry scopeUnit=${scope?.unitId} " +
                    "bindingUnit=${binding?.unitId} bindingQ=${binding?.questions?.size} " +
                    "miss=${snap.record<QuizMiss>("quiz-miss:${t.id}")?.reason}"
            }
            // 首页上"做5道题"按钮到底有没有、在不在首屏
            val visible = rule.onAllNodesWithText("做5道题").fetchSemanticsNodes().size
            var afterScroll = -1
            val lists = rule.onAllNodes(hasScrollToIndexAction())
            for (i in lists.fetchSemanticsNodes().indices.reversed()) {
                if (runCatching { lists[i].performScrollToNode(hasText("做5道题")) }.isSuccess) {
                    afterScroll = rule.onAllNodesWithText("做5道题").fetchSemanticsNodes().size
                    break
                }
            }
            lines += "quizButtonOnFirstScreen=$visible quizButtonAfterScroll=$afterScroll"
            File(app.getExternalFilesDir(null), "quiz-home-probe.txt").writeText(lines.joinToString("\n"))
            println(lines.joinToString("\n"))
        }
    }
}
