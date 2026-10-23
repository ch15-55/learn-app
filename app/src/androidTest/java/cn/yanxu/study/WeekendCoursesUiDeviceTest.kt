package cn.yanxu.study

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyAvailability
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.engine.WeekendCourses
import cn.yanxu.study.ui.HorizonScreen
import cn.yanxu.study.ui.StudyViewModel
import cn.yanxu.study.ui.yanxuColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 计划页「拓展」筛选的**界面级**验收（跑在 release 候选包里）。
 *
 * 数据口径由 [WeekendCoursesDeviceTest] 核对；这里只核对界面：
 * 「全程」页的轮次筛选确实有第三个「拓展」芯片，点它之后列表只剩拓展任务，
 * 考研主线的基础 / 二轮任务不再出现。
 */
@RunWith(AndroidJUnit4::class)
class WeekendCoursesUiDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val friday = LocalDate.of(2026, 10, 23)

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        db = Room.inMemoryDatabaseBuilder(app, StudyDatabase::class.java).build()
        repo = Repository(app, db)
        repo.initialize(false)
        repo.dao.put(repo.snapshot().profile.copy(startDate = friday.toString(), onboarded = true, dailyMinutes = 600))
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("win-$it", it, 480, 1380) })
        repo.planFoundation(friday, LocalDateTime.of(2026, 10, 23, 19, 0))
    }

    private fun textsMatching(substring: String): List<String> =
        rule.onAllNodes(hasText(substring, substring = true))
            .fetchSemanticsNodes()
            .mapNotNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)
                    ?.joinToString(" ") { it.text }
            }

    @Test fun extensionChipExistsAndFiltersOutExamMainlineTasks() {
        val snapshot = runBlocking(Dispatchers.IO) { repo.snapshot() }
        assertTrue("夹具里应当有拓展任务", snapshot.tasks.any { it.kind == WeekendCourses.KIND })
        val vm = StudyViewModel(app)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme(colorScheme = yanxuColorScheme(false)) {
                        Surface { HorizonScreen(vm, snapshot, {}) }
                    }
                }
            }
            rule.waitForIdle()
            // 筛选芯片在懒加载列表的下方，必须先滚到它那一屏才谈得上"点它"。
            scrollTo("拓展")
            rule.onNodeWithText("拓展").assertExists()
            // 1) 筛选前，同一周里既有考研主线基础块，也有拓展块。
            scrollTo(" · 基础 · ", substring = true)
            assertTrue(
                "筛选前应当能看到考研主线基础块：${textsMatching(" · 基础 · ")}",
                textsMatching(" · 基础 · ").isNotEmpty()
            )
            // 2) 回到芯片并点「拓展」。
            scrollTo("拓展")
            rule.onNodeWithText("拓展").performClick()
            rule.waitForIdle()
            // 3) 筛选后列表里只剩拓展任务。
            scrollTo(" · 拓展 · ", substring = true)
            assertTrue(
                "点「拓展」后应当仍显示拓展块：${textsMatching(" · 拓展 · ")}",
                textsMatching(" · 拓展 · ").isNotEmpty()
            )
            assertTrue(
                "点「拓展」后仍显示考研主线基础块：${textsMatching(" · 基础 · ")}",
                textsMatching(" · 基础 · ").isEmpty()
            )
        }
    }

    /** 懒加载列表要滚到目标文本那一屏才谈得上"存在"。 */
    private fun scrollTo(text: String, substring: Boolean = false) {
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        val indices = lists.fetchSemanticsNodes().indices.reversed()
        for (i in indices) {
            if (runCatching { lists[i].performScrollToNode(hasText(text, substring = substring)) }.isSuccess) return
        }
        throw AssertionError("界面上滚不到文本：$text")
    }
}
