package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.ui.StudyTimerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** 本轮整改的设备入口窄验：C09、C40、C19/C49 角色图。只在本任务自有 AVD 上运行。 */
class Gap1713UiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val day = LocalDate.now()
    private val id = "gap1713-task"
    private val title = "本轮整改设备合成任务"
    private lateinit var oldPrefs: String
    private val files = mutableListOf<File>()

    private fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().toString(Charsets.UTF_8) }
    }
    private fun snapshot() = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
    private fun waitText(text: String) = rule.waitUntil(20000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) {
        waitText(text)
        val node = rule.onAllNodesWithText(text).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        rule.waitForIdle()
    }
    private fun scroll(text: String) {
        rule.waitForIdle()
        val lists = rule.onAllNodes(hasScrollToIndexAction())
        for (i in lists.fetchSemanticsNodes().indices.reversed()) {
            if (runCatching { lists[i].performScrollToNode(hasText(text)) }.isSuccess) return
        }
        waitText(text)
        runCatching { rule.onAllNodesWithText(text).onFirst().performScrollTo() }
    }
    private fun capture(name: String) {
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        File(app.getExternalFilesDir(null), "gap1713-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        app.stopService(Intent(app, StudyTimerService::class.java)); delay(250)
        StudyTimerService.task.value = null; StudyTimerService.seconds.value = 0
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        val r = app.repository
        app.database.clearAllTables()
        r.initialize(false)
        oldPrefs = r.exportPreferences()
        r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false,"theme":"light"},"motivation":{"notification-asked":true}}""")
        val s = r.snapshot()
        r.saveProfile(s.profile.copy(onboarded = true, startDate = day.toString()), s.goal)
        r.saveProgram(StudyProgram(startDate = day.toString(), initialMinutes = 30, ceilingMinutes = 180), false)
        r.dao.clearTasks(); r.dao.clearCourses(); r.dao.clearAvailability()
        r.dao.putAvailability((1..7).map { StudyAvailability("gap1713-$it", it, 480, 1320) })
        r.dao.putNodes(listOf(r.dao.nodes().first { it.id == "cs-118" }.copy(prerequisites = "")))
        r.dao.putVersions(listOf(StudyPlanVersion(PERSONAL_TIMETABLE_VERSION, System.currentTimeMillis(), Planner.RULE_VERSION, "合成课表已确认")))
        r.putRecord(FoundationHorizon.RECORD, FoundationSummary(day.toString(), false, emptyList(), "", "", "", 0, emptyList(), emptyList()))
        r.dao.putTasks(listOf(LearningTask(id, "cs-118", day.toString(), title, 30, customSource = "书籍：${OwnedBooks.book("cs-118")}\n章节：$title\n今天只读：本步的计网定义")))
        r.putRecord("book-progress:cs-118", BookProgress("cs-118", locator = "原书签", nextExercise = ""))
        Unit
    }

    @After fun finish() = runBlocking {
        app.stopService(Intent(app, StudyTimerService::class.java)); delay(250)
        StudyTimerService.task.value = null
        app.getSharedPreferences("study-timer", 0).edit().clear().commit()
        app.repository.restorePreferences(oldPrefs)
        files.forEach { it.delete() }
        Unit
    }

    private fun image(name: String): EvidenceImage {
        val file = File(app.repository.evidenceDir, name).also { files += it }
        val bmp = Bitmap.createBitmap(240, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.WHITE)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bmp.recycle()
        return EvidenceImage(name, id, file.name, System.currentTimeMillis(), "合成角色图")
    }

    private fun seedWrong(withRoles: Boolean = false) = runBlocking(Dispatchers.IO) {
        val r = app.repository
        val original = image("gap1713-original-${UUID.randomUUID()}.jpg")
        val correction = image("gap1713-correction-${UUID.randomUUID()}.jpg")
        r.dao.putImages(listOf(original, correction))
        r.dao.putWrong((0..1).map { i ->
            val q = QuizQuestion("gap1713-q$i", "合成网络时延题$i", listOf("发送时延", "传播时延", "排队时延", "处理时延"), listOf(i), "解析标记应该隐藏$i", coversCurrent = true)
            val snap = QuizWrongSnapshot(q, listOf(QuizWrongAttempt(day.toString(), listOf(3), q.options)))
            WrongQuestion("gap1713-w$i", id, "cs-118", original.id, "错误类型$i", "需要区分发送与传播", WRONG_SNAPSHOT_PREFIX + r.gson.toJson(snap), day.toString())
        })
        if (withRoles) {
            r.putRecord("wrong-meta:gap1713-w0", WrongMeta(
                wrongId = "gap1713-w0", taskId = id, nodeId = "cs-118",
                statement = "合成网络时延题0",
                tags = listOf(ImageRole(original.id, ImageRoles.ORIGINAL), ImageRole(correction.id, ImageRoles.CORRECTION)),
                sourceBook = "王道计网", sourceEdition = "测试版", sourceLocator = "第3页"
            ))
        }
        r.dao.putAttempts(listOf(PracticeAttempt("gap1713-attempt", id, "cs-118", day.toString(), 80, 0, "知识点小测")))
        Unit
    }

    private fun wrongPage() {
        waitText("今日"); tap("复盘"); tap("错题与复习"); waitText("保存当前筛选")
    }

    private fun openTask() {
        waitText("今日"); scroll(title)
        rule.onAllNodesWithText(title, useUnmergedTree = true).onFirst().performClick(); waitText("学习任务")
    }

    @Test fun c09FinishUsesSelectedRoastLibraryAndCanChangeLine() {
        runBlocking(Dispatchers.IO) {
            val r = app.repository
            r.putRecord("motivation-preferences", MotivationPreferences(finish = "ROAST"))
            r.dao.putTasks(listOf(r.snapshot().tasks.first { it.id == id }.copy(status = "已完成")))
        }
        val lines = app.assets.open("roasts.txt").bufferedReader().useLines { it.filter { v -> v.isNotBlank() }.toList() }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitText("今日")
            scroll("看看今天的收工反馈")
            tap("看看今天的收工反馈")
            waitText("今天可以到这里")
            try {
                rule.waitUntil(5000) { lines.any { line -> rule.onAllNodesWithText(line).fetchSemanticsNodes().isNotEmpty() } }
            } catch (e: Throwable) {
                capture("c09-finish-missing-roast")
                throw AssertionError("收尾已选狠话，但收工弹窗没有显示狠话库文案", e)
            }
            capture("c09-finish-roast")
        }
    }

    @Test fun c40EvidenceImageCanOpenSystemChooserAndCancelKeepsRecords() {
        seedWrong()
        ActivityScenario.launch(MainActivity::class.java).use {
            wrongPage()
            scroll("提问卡片")
            tap("提问卡片")
            waitText("提问卡片 · 先预览再决定")
            val before = snapshot().wrong
            tap("主动分享题图与文字")
            val deadline = System.currentTimeMillis() + 10000
            while (System.currentTimeMillis() < deadline && !shell("dumpsys activity activities").contains("ChooserActivity")) Thread.sleep(200)
            val activities = shell("dumpsys activity activities")
            if (!activities.contains("ChooserActivity")) {
                capture("c40-chooser-missing")
                throw AssertionError("真实题图应能打开系统分享选择器；实际未出现 ChooserActivity")
            }
            shell("input keyevent 4")
            waitText("提问卡片 · 先预览再决定")
            assertEquals("取消分享不能改错题记录", before, snapshot().wrong)
            capture("c40-share-cancel")
        }
    }

    @Test fun c19c49OriginalAndCorrectionRolesStaySeparated() {
        seedWrong(withRoles = true)
        ActivityScenario.launch(MainActivity::class.java).use {
            wrongPage()
            scroll("原题/作答/订正")
            tap("原题/作答/订正")
            waitText("原题 / 我的作答 / 订正")
            waitText("原题图")
            assertTrue(rule.onAllNodesWithText("参考答案/订正图").fetchSemanticsNodes().isEmpty())
            tap("展开订正与答案")
            waitText("参考答案/订正图")
            capture("c19c49-roles")
        }
    }

    @Test fun c60MainlineReturnOpensSavedPdfPage() {
        runBlocking(Dispatchers.IO) {
            val r = app.repository
            r.putRecord("mainline-bookmark", MainlineBookmark(id, "cs-118", title, locator = "原书签", book = "王道计网", edition = "测试版", pdfPage = 3))
            r.putRecord("mainline-return", MainlineReturn(id, 3))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openTask()
            waitText("计网原资料 · 离线PDF")
            rule.waitUntil(20000) { rule.onAllNodesWithText("3 /", substring = true).fetchSemanticsNodes().isNotEmpty() }
            capture("c60-mainline-pdf-page")
            tap("返回讲解")
            waitText("学习任务")
        }
    }

    @Test fun c61LeavingActiveQuizToUseToolIsRecordedAsAssisted() {
        runBlocking(Dispatchers.IO) {
            val r = app.repository
            val q = (0..4).map { i ->
                QuizQuestion("gap1713-tool-$i", "合成计算题$i", listOf("7", "8", "9", "10"), listOf(0), "先乘后加", coversCurrent = true)
            }
            r.bindTaskQuiz(id, q, objective = "合成计算知识")
        }
        fun chooseFirst() {
            waitText("知识点小测")
            val matcher = hasText("A.", substring = true)
            val lists = rule.onAllNodes(hasScrollToIndexAction())
            lists[lists.fetchSemanticsNodes().size - 1].performScrollToNode(matcher)
            rule.onAllNodes(matcher).onLast().performClick()
        }
        fun openTask() {
            waitText("今日"); scroll(title)
            rule.onAllNodesWithText(title, useUnmergedTree = true).onFirst().performClick(); waitText("学习任务")
        }
        fun hub() {
            waitText("今日")
            tap("我的")
            waitText("我的学习档案")
            scroll("搜索")
            tap("搜索")
            waitText("学习工具")
        }
        fun input(label: String, value: String) {
            val node = rule.onNode(hasSetTextAction() and hasText(label))
            runCatching { node.performScrollTo() }
            node.performTextReplacement(value)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openTask()
            scroll("开始 5 题小测")
            rule.onNodeWithText("开始 5 题小测").performClick()
            rule.waitForIdle()
            android.util.Log.e("Gap1713", "rootsAfterClick=" + rule.onAllNodes(isRoot()).fetchSemanticsNodes().size)
            chooseFirst()
            rule.onNodeWithContentDescription("关闭测验").performClick()
            rule.onNodeWithContentDescription("返回").performClick()
            hub()
            tap("工具")
            input("算式（支持 + − × ÷、括号、小数和负数）", "1+2*3")
            tap("计算")
            waitText("= 7")
            val draft = snapshot().record<QuizDraft>("quiz-draft:$id")
            assertNotNull(draft)
            assertTrue("草稿应记录答题开始时间", (draft?.startedAt ?: 0) > 0)
            rule.onNodeWithContentDescription("返回").performClick()
            tap("今日")
            openTask()
            tap("继续答题")
            for (i in 1..4) {
                tap("下一题")
                chooseFirst()
            }
            tap("独立完成，未参考答案")
            tap("提交测验")
            rule.waitUntil(20000) { snapshot().attempts.any { it.taskId == id && it.mode == "知识点小测" } }
            val attempt = snapshot().attempts.first { it.taskId == id && it.mode == "知识点小测" }
            val result = app.repository.quizResult(attempt)
            assertNotNull(result)
            assertTrue("工具使用应标在本次试卷结果里", result!!.toolAssisted)
            assertNotEquals("使用工具后不能仍记为独立", 0, attempt.independence)
            capture("c61-tool-assisted")
        }
    }
}
