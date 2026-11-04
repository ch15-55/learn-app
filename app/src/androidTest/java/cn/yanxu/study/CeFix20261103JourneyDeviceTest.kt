package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizQuestion
import cn.yanxu.study.engine.paperExam
import cn.yanxu.study.ui.StudyTimerService
import cn.yanxu.study.ui.settings
import com.google.gson.JsonParser
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Registered serial MainActivity journeys; each frozen test APK/run has its own evidence identity.
 * Real UI actions only; Repository is used for initial synthetic initialization and readback.
 * ceRun identifies one shared synthetic archive across phases; runId is unique per invocation.
 * phase=onboard-study|quiz-complete|paper-seed|paper-read|material. Parent performs ordinary
 * HOME + am kill between paper-seed/read; this test never calls force-stop or changes the clock.
 */
@RunWith(AndroidJUnit4::class)
class CeFix20261103JourneyDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val args = InstrumentationRegistry.getArguments()
    private val ceRun = (args.getString("ceRun") ?: "CE-journey").also { require(it.matches(Regex("[A-Za-z0-9_-]+"))) }
    private val runId = (args.getString("runId") ?: System.currentTimeMillis().toString()).also { require(it.matches(Regex("[A-Za-z0-9_-]+"))) }
    private val phase = args.getString("phase") ?: "onboard-study"
    private val shared by lazy { File(app.getExternalFilesDir(null), "ce-fix-20261103/journey/$ceRun").apply { mkdirs() } }
    private val out by lazy { File(shared, "$phase-$runId").also { check(!it.exists()) { "Output exists; use a new runId" }; it.mkdirs() } }
    private var scenario: ActivityScenario<MainActivity>? = null
    private var sequence = 0
    private val results = mutableListOf<Map<String, Any?>>()
    private val quizModes = setOf("知识点小测", "应用小测")
    private fun snapshot() = runBlocking(Dispatchers.IO) { app.repository.snapshot() }
    private fun json(file: File, value: Any?) = file.writeText(app.repository.gson.toJson(value), Charsets.UTF_8)
    private fun capture(label: String) {
        val prefix = "${sequence.toString().padStart(3, '0')}-$label"
        runCatching { instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(out, "$prefix.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        } }.onFailure { File(out, "$prefix-screenshot-error.txt").writeText(it.stackTraceToString()) }
        runCatching {
            val roots = rule.onAllNodes(isRoot(), useUnmergedTree = true)
            File(out, "$prefix-semantics.txt").writeText(roots.fetchSemanticsNodes().indices.joinToString("\n") { roots[it].printToString() })
        }.onFailure { File(out, "$prefix-semantics-error.txt").writeText(it.stackTraceToString()) }
        runCatching { json(File(out, "$prefix-snapshot.json"), snapshot()) }
            .onFailure { File(out, "$prefix-snapshot-error.txt").writeText(it.stackTraceToString()) }
        runCatching { File(out, "$prefix-accessibility.txt").writeText(systemNodes().joinToString("\n") { "${it.viewIdResourceName}|${it.className}|${it.text}|${it.contentDescription}" }) }
    }
    private fun step(id: String, block: () -> Unit) {
        sequence++; capture("$id-before")
        val started = SystemClock.elapsedRealtime()
        try { block(); results += mapOf("id" to id, "status" to "passed", "elapsedMs" to SystemClock.elapsedRealtime()-started) }
        catch (e: Throwable) { results += mapOf("id" to id, "status" to "failed", "error" to e.stackTraceToString()); throw e }
        finally { capture("$id-after"); json(File(out, "results.json"), results) }
    }
    private fun optionalStep(id: String, block: () -> Unit) { runCatching { step(id, block) } }
    private fun launch(taskId: String? = null) {
        scenario?.close()
        val intent = Intent(app, MainActivity::class.java)
        if (taskId != null) intent.putExtra(MainActivity.EXTRA_WIDGET_TASK, taskId)
        scenario = ActivityScenario.launch(intent)
    }
    private fun show(matcher: SemanticsMatcher, timeout: Long = 45000): SemanticsNodeInteraction {
        fun visibleWindow(target: SemanticsMatcher): SemanticsMatcher =
            if (rule.onAllNodes(isDialog()).fetchSemanticsNodes(false).isNotEmpty())
                target and (isDialog() or hasAnyAncestor(isDialog())) else target
        rule.waitUntil(timeout) {
            val activePackage=instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()
            if(activePackage in setOf("com.android.permissioncontroller","com.google.android.permissioncontroller")) {
                capture("system-notification-permission")
                systemTap("Allow", "ALLOW", "允许")
            }
            val found = rule.onAllNodes(visibleWindow(matcher)).fetchSemanticsNodes(false).isNotEmpty()
            if (found) true else {
                val lists = rule.onAllNodes(visibleWindow(hasScrollToIndexAction()))
                lists.fetchSemanticsNodes(false).indices.reversed().any { i -> runCatching { lists[i].performScrollToNode(matcher) }.isSuccess }
            }
        }
        val node = rule.onAllNodes(visibleWindow(matcher)).onFirst()
        runCatching { node.performScrollTo() }
        return node
    }
    private fun tap(text: String, substring: Boolean = false) {
        val node = show(hasText(text, substring = substring))
        var previous = node.fetchSemanticsNode().boundsInRoot
        var stableAt = SystemClock.elapsedRealtime()
        rule.waitUntil(10000) {
            val current = node.fetchSemanticsNode().boundsInRoot
            if (current != previous) { previous = current; stableAt = SystemClock.elapsedRealtime() }
            SystemClock.elapsedRealtime() - stableAt >= 500
        }
        node.assertIsDisplayed().performClick(); rule.waitForIdle()
    }
    private fun tag(value: String) { show(hasTestTag(value)).performClick(); rule.waitForIdle() }
    private fun field(label: String, value: String, index: Int = 0) {
        val matcher = hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label)))
        show(matcher)
        val node = rule.onAllNodes(matcher)[index]
        runCatching { node.performScrollTo() }; node.performTextReplacement(value)
        rule.waitForIdle()
    }
    private fun bottom(label: String) {
        repeat(10) {
            if (rule.onAllNodesWithTag("bottom-navigation").fetchSemanticsNodes().isNotEmpty()) return@repeat
            pressBack(); SystemClock.sleep(250)
        }
        show(hasTestTag("bottom-navigation"))
        show(hasText(label) and hasAnyAncestor(hasTestTag("bottom-navigation"))).performClick(); rule.waitForIdle()
    }
    private fun pressBack() {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK")).use { it.readBytes() }
        rule.waitForIdle()
    }
    private fun waitSaved(check: (StudySnapshot) -> Boolean) {
        rule.waitUntil(60000) { check(snapshot()) }
    }
    private fun sharedTask(): String = File(shared, "onboard-task.txt").readText().trim()
    private fun questions(taskId: String) = snapshot().record<TaskQuizBinding>("task-quiz:$taskId")?.questions
        ?.also { assertEquals("production five required", 5, it.size) } ?: error("No actual production binding for $taskId")
    private fun choose(q: QuizQuestion, indices: List<Int>) {
        show(hasText(q.prompt))
        indices.forEach { tap("${'A'+it}. ${q.options[it]}") }
    }
    private fun openQuiz(taskId: String) {
        launch(taskId)
        show(hasText("知识点小测 · 5 题"))
        val s = snapshot(); val draft = s.record<QuizDraft>("quiz-draft:$taskId")
        val history = s.attempts.any { it.taskId == taskId && it.mode in quizModes }
        tap(if (history && draft?.active != true) "查看测验结果" else if (draft?.selections?.any { it != 0 } == true) "继续答题" else "开始 5 题小测")
    }
    private fun pauseVisibleTimer() {
        if (StudyTimerService.task.value == null) return
        val primary = hasTestTag("task-primary") and (hasText("暂停计时") or hasAnyDescendant(hasText("暂停计时")))
        if (rule.onAllNodes(primary).fetchSemanticsNodes().isNotEmpty()) show(primary).performClick()
        else if (rule.onAllNodesWithText("暂停计时").fetchSemanticsNodes().isNotEmpty()) tap("暂停计时")
        else tap("暂停")
        rule.waitUntil(15000) { StudyTimerService.task.value == null }
    }

    private fun onboardStudy() {
        step("fresh-initialization") {
            // Fixture reset is exclusive to the fresh onboarding phase. Stop/flush the previous
            // owned synthetic timer before deleting its DB, then clear the persistent settings.
            app.startService(Intent(app, StudyTimerService::class.java).setAction("stop"))
            runBlocking(Dispatchers.IO) {
                withTimeout(15000) {
                    while (StudyTimerService.task.value != null || app.getSharedPreferences("study-timer", 0).contains("task")) delay(50)
                }
                delay(300)
                app.stopService(Intent(app, StudyTimerService::class.java))
                app.settings.edit { it.clear() }
                app.database.clearAllTables()
                app.repository.initialize(includePersonalSchedule = true)
            }
            assertFalse(snapshot().profile.onboarded)
            launch()
            show(hasText("目标院校"))
        }
        step("ui-onboard") {
            field("目标院校", "CE合成院校"); field("专业 / 方向", "CE合成11408")
            field("预计初试日期 YYYY-MM-DD", "2027-12-25")
            field("开始学习日期 YYYY-MM-DD", LocalDate.now().toString())
            repeat(4) { tap("继续"); capture("onboard-page-${it+2}") }
            tap("稍后摸底")
            waitSaved { it.profile.onboarded && it.goal.school == "CE合成院校" && it.tasks.isNotEmpty() }
            show(hasTestTag("focus-task-primary"))
        }
        step("focus-start-pause-real-timer") {
            val title = rule.onNodeWithTag("focus-task-title", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
            check(!File(shared, "onboard-task.txt").exists()) { "Shared task already exists; preserve original archive" }
            tag("focus-task-primary")
            rule.waitUntil(15000) { StudyTimerService.task.value != null }
            val task = snapshot().tasks.single { it.id == StudyTimerService.task.value!! }
            assertEquals(title, task.title)
            assertEquals(LocalDate.now().toString(), task.date)
            File(shared, "onboard-task.txt").writeText(task.id)
            show(hasTestTag("task-primary"))
            SystemClock.sleep(6500)
            // The focus button starts study through the production entry. Do not replace it with VM calls.
            show(hasTestTag("task-primary") and (hasText("暂停计时") or hasAnyDescendant(hasText("暂停计时"))))
            tag("task-primary")
            waitSaved { it.sessions.any { session -> session.taskId == task.id && session.seconds > 0 } }
        }
        step("two-real-answers-leave-draft") {
            val taskId = sharedTask(); val qs = questions(taskId)
            tap("开始 5 题小测")
            val wrong = (0..3).first { it !in qs[0].answers }
            choose(qs[0], listOf(wrong)); tap("下一题")
            choose(qs[1], qs[1].answers); tap("下一题")
            rule.onNodeWithContentDescription("关闭测验").performClick()
            waitSaved { it.record<QuizDraft>("quiz-draft:$taskId")?.let { d -> d.active && d.selections.take(2).all { mask -> mask != 0 } } == true }
            json(File(out, "draft-readback.json"), snapshot().record<QuizDraft>("quiz-draft:$taskId"))
            pauseVisibleTimer()
        }
    }

    private fun quizComplete() {
        val taskId = sharedTask(); val qs = questions(taskId)
        var originalFirst: PracticeAttempt? = null
        step("resume-draft-submit-feedback") {
            val draft = snapshot().record<QuizDraft>("quiz-draft:$taskId") ?: error("Expected persisted partial draft")
            assertTrue(draft.active); openQuiz(taskId)
            val page = draft.page.coerceIn(0, 4)
            for (i in page..4) { choose(qs[i], qs[i].answers); if (i < 4) tap("下一题") }
            tap("独立完成，未参考答案"); tap("提交测验")
            waitSaved { it.attempts.any { a -> a.taskId == taskId && a.mode in quizModes } }
            val s = snapshot(); val first = s.attempts.filter { it.taskId == taskId && it.mode in quizModes }
                .minByOrNull { app.repository.quizResult(it)?.submittedAt ?: 0L }!!
            originalFirst = first
            assertEquals("four correct plus one deliberately wrong", 80, first.accuracy)
            assertTrue("wrong persisted", s.wrong.any { it.taskId == taskId })
            show(hasText("重做这次错题（1 题）"))
        }
        optionalStep("wrong-correction-real-ui") {
            rule.onNodeWithContentDescription("关闭测验").performClick()
            pauseVisibleTimer()
            bottom("复盘"); tag("entry:review/practice"); tag("entry:wrong/bank")
            val wrong = snapshot().wrong.first { it.taskId == taskId }
            tag("wrong-row:${wrong.id}")
            tap("更正标签")
            field("参考答案/订正", "CE合成订正：先核对题干条件，再逐项排除。")
            tap("保存更正")
            waitSaved { it.wrongMeta(wrong.id)?.userAnswer?.contains("CE合成订正") == true }
        }
        step("real-wrong-redo") {
            openQuiz(taskId); tap("重做这次错题（1 题）")
            choose(qs[0], qs[0].answers); tap("提交重做")
            waitSaved { it.record<cn.yanxu.study.engine.QuizRetrySession>("quiz-retry:$taskId")?.outcomeOf(qs[0].id)?.correct == true }
            show(hasText("重做做对了。"))
            assertEquals("original attempt must remain identical", originalFirst, snapshot().attempts.single { it.id == originalFirst!!.id })
        }
        step("independent-retest-and-report") {
            // The retest is an explicit second UI attempt, not a Repository score insertion.
            tap("下一题"); tap("下一题"); tap("下一题"); tap("下一题")
            tap("重新独立作答")
            for (i in 0..4) { choose(qs[i], qs[i].answers); if (i < 4) tap("下一题") }
            tap("独立完成，未参考答案"); tap("提交测验")
            waitSaved { it.attempts.count { a -> a.taskId == taskId && a.mode in quizModes } >= 2 }
            rule.onNodeWithContentDescription("关闭测验").performClick()
            pauseVisibleTimer()
        }
        step("complete-small-step-and-persist-learning-loop") {
            tap("完成这一小步 · 小测100%")
            val task = snapshot().tasks.single { it.id == taskId }
            if (task.customSource.startsWith("书籍：") && snapshot().nodes.single { it.id == task.nodeId }.subjectId != "cpp") {
                field("本次最后完成的题号（未做填0）", "0")
                field("下次接着读的章节 / 页码 / 段句", "CE合成：本小步末段，下次从同节下一段继续")
                fun imeState() = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("dumpsys input_method")).use { String(it.readBytes()) }
                File(out, "completion-ime-before-done.txt").writeText(imeState())
                show(hasSetTextAction() and (hasText("下次接着读的章节 / 页码 / 段句") or hasAnyDescendant(hasText("下次接着读的章节 / 页码 / 段句")))).performImeAction()
                rule.waitUntil(10000) {
                    val state = imeState()
                    val shown = Regex("""\b(?:mInputShown|inputShown)=(true|false)""").find(state) ?: error("Native IME state missing")
                    shown.groupValues[1] == "false"
                }
                File(out, "completion-ime-after-done.txt").writeText(imeState())
            }
            capture("completion-before-single-confirm")
            tap("确认并完成")
            waitSaved { it.tasks.firstOrNull { t -> t.id == taskId }?.finished() == true }
            val s = snapshot()
            assertNotNull("completion undo/history persisted", s.record<CompletionUndo>("completion-undo:$taskId"))
            assertTrue("completion audit persisted", s.record<List<CompletionAuditEntry>>("completion-audit").orEmpty().any { it.taskId == taskId && it.action == "完成" })
            assertTrue("mastery record persisted", s.mastery.any { it.nodeId == task.nodeId })
            assertTrue("review schedule persisted", s.reviews.any { it.nodeId == task.nodeId })
            assertEquals("original first test remains immutable", originalFirst, s.attempts.single { it.id == originalFirst!!.id })
            assertEquals(80, originalFirst!!.accuracy)
            pauseVisibleTimer()
            json(File(out, "completion-readback.json"), s)
        }
        step("learning-report-visible") {
            bottom("复盘"); tag("entry:review/report")
            show(hasText("报告仅依据已保存记录；不推断录取概率。"))
        }
    }

    private fun paperSeed() {
        launch()
        step("real-paper-start") {
            bottom("复盘"); tag("entry:review/exams"); tap("开始整卷限时复盘")
            field("试卷来源（如张宇八套卷）", "CE合成整卷-$ceRun")
            field("总时长（分钟）", "30"); field("题组数量 1–8", "3")
            tap("开始并计时")
            waitSaved { it.tasks.any { t -> t.kind == "整卷" && it.paperExam(t.id)?.source == "CE合成整卷-$ceRun" } }
            val task = snapshot().tasks.single { it.kind == "整卷" && snapshot().paperExam(it.id)?.source == "CE合成整卷-$ceRun" }
            check(!File(shared, "paper-task.txt").exists()) { "Do not overwrite previous paper identity" }
            File(shared, "paper-task.txt").writeText(task.id)
        }
        step("paper-scores-pause-leave") {
            SystemClock.sleep(6500)
            field("得分", "8", 0); field("得分", "7", 1); field("得分", "9", 2)
            tap("保存这组分"); tap("暂停计时")
            val id = File(shared, "paper-task.txt").readText()
            waitSaved { it.paperExam(id)?.groups?.map { g -> g.score } == listOf(8, 7, 9) }
            assertEquals("active", snapshot().paperExam(id)?.status)
            json(File(out, "paper-before-process-death.json"), snapshot())
            // Activity closes in finally. Parent records HOME+am kill and process disappearance.
        }
    }
    private fun paperRead() {
        val id = File(shared, "paper-task.txt").readText()
        step("paper-read-after-external-process-death") {
            assertEquals(listOf(8, 7, 9), snapshot().paperExam(id)?.groups?.map { it.score })
            launch(id); show(hasText("CE合成整卷-$ceRun", substring = true))
            field("失分原因/备注（可留空）", "CE合成：第二组计算核对不充分")
            tap("全部独立完成"); tap("未严格限时")
            show(hasText("结束整卷并保存")).performTouchInput { doubleClick() }
            waitSaved { it.paperExam(id)?.status == "done" && it.exams.any { e -> e.id == "paper:$id" } }
            val s = snapshot(); val exam = s.exams.single { it.id == "paper:$id" }
            assertEquals(24f, exam.score, 0.01f); assertEquals(30, exam.maximum)
            assertFalse(exam.timed); assertTrue(exam.independent)
            assertTrue(s.attempts.none { it.taskId == id })
            assertNull(s.record<String>("paper-exam-active"))
        }
        step("paper-grade-visible") { bottom("复盘"); tag("entry:review/exams"); show(hasText("CE合成整卷-$ceRun", substring = true)) }
    }

    private fun systemNodes(): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) { if (n == null) return; out += n; for (i in 0 until n.childCount) walk(n.getChild(i)) }
        walk(instrumentation.uiAutomation.rootInActiveWindow); return out
    }
    private fun systemTap(vararg labels: String, ancestorSuffix: String? = null, packageSuffix: String? = null) {
        var target: AccessibilityNodeInfo? = null
        val end = SystemClock.uptimeMillis() + 15000
        while (target == null && SystemClock.uptimeMillis() < end) {
            target = systemNodes().asSequence().filter { n ->
                var parent: AccessibilityNodeInfo? = n
                var inScope = ancestorSuffix == null
                while (parent != null && !inScope) {
                    inScope = parent.viewIdResourceName?.endsWith(ancestorSuffix!!) == true
                    parent = parent.parent
                }
                val packageOk = packageSuffix == null || n.packageName?.toString()?.contains(packageSuffix) == true
                inScope && packageOk && n.isVisibleToUser && labels.any { it.equals(n.text?.toString(), true) || it.equals(n.contentDescription?.toString(), true) }
            }.mapNotNull { matched ->
                var node = matched
                while (!node.isClickable && node.parent != null) node = node.parent
                node.takeIf { it.isClickable && it.isEnabled && it.isVisibleToUser }
            }.firstOrNull()
            if (target == null) SystemClock.sleep(200)
        }
        val node = target ?: error("Clickable system picker control absent: ${labels.toList()}")
        val bounds = android.graphics.Rect().also { node.getBoundsInScreen(it) }
        json(File(out, "system-click-${SystemClock.uptimeMillis()}.json"), mapOf("labels" to labels.toList(),
            "viewId" to node.viewIdResourceName, "text" to node.text?.toString(), "description" to node.contentDescription?.toString(),
            "clickable" to node.isClickable, "enabled" to node.isEnabled, "visible" to node.isVisibleToUser,
            "class" to node.className?.toString(), "bounds" to bounds.toShortString(), "ancestorSuffix" to ancestorSuffix))
        check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "System click failed: ${labels.toList()}" }
        SystemClock.sleep(400)
    }
    private fun downloads() {
        // A matching title/breadcrumb can remain behind the drawer. Select only its root row.
        if (systemNodes().none { it.viewIdResourceName?.endsWith("/roots_list") == true && it.isVisibleToUser }) {
            systemTap("Show roots", "显示根目录", "打开导航抽屉", "Open navigation drawer")
        }
        if (systemNodes().any { it.viewIdResourceName?.endsWith("/roots_list") == true && it.isVisibleToUser }) {
            systemTap("Downloads", "下载", ancestorSuffix = "/roots_list")
        } else {
            // Android 13 DocumentsUI 的 "Save to" 抽屉把 Downloads 作为可点击行，
            // 没有 roots_list 祖先；限定 documentsui 包，避免点中背后 App 的同名标题。
            systemTap("Downloads", "下载", packageSuffix = "documentsui")
        }
    }
    private fun stableState(s: StudySnapshot): Map<String, List<String>> {
        // Compare every persisted snapshot collection, not only convenient material markers.
        // Sorting removes DAO row ordering only. No fields/records or failing differences are dropped.
        return app.repository.gson.toJsonTree(s).asJsonObject.entrySet().associate { (name, value) ->
            name to if (value.isJsonArray) value.asJsonArray.map { it.toString() }.sorted() else listOf(value.toString())
        }
    }
    private fun verifyExportedDownloadsZip(fileName: String): StudySnapshot {
        val local = File(out, "exported-downloads-readback.zip")
        // Read only the named synthetic file that the real SAF UI just created. This does not
        // call Repository.export/preview/restore or replace any UI action.
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("cat /sdcard/Download/$fileName")).use { input ->
            local.outputStream().use { output -> input.copyTo(output) }
        }
        check(local.length() > 0) { "SAF export produced no readable Downloads ZIP" }
        val rows = mutableListOf<Map<String, Any?>>()
        val data = ZipFile(local).use { zip ->
            val entries = zip.entries().asSequence().toList()
            assertEquals("duplicate ZIP entries", entries.size, entries.map { it.name }.distinct().size)
            val names = entries.map { it.name }.toSet()
            assertTrue("required metadata", names.containsAll(setOf("data.json", "preferences.json", "checksums.json")))
            val sums = zip.getInputStream(zip.getEntry("checksums.json")).bufferedReader(Charsets.UTF_8).use {
                JsonParser.parseReader(it).asJsonObject
            }
            assertEquals("complete checksum entry set", names - "checksums.json", sums.keySet())
            entries.filter { it.name != "checksums.json" }.forEach { entry ->
                val md = MessageDigest.getInstance("SHA-256")
                var count = 0L
                zip.getInputStream(entry).use { input ->
                    val buffer = ByteArray(65536)
                    while (true) { val n = input.read(buffer); if (n < 0) break; md.update(buffer, 0, n); count += n }
                }
                val digest = md.digest().joinToString("") { "%02x".format(it) }
                assertEquals("ZIP checksum ${entry.name}", sums.get(entry.name).asString, digest)
                assertEquals("ZIP size ${entry.name}", entry.size, count)
                rows += mapOf("entry" to entry.name, "bytes" to count, "sha256" to digest)
            }
            val bundle = zip.getInputStream(zip.getEntry("data.json")).bufferedReader(Charsets.UTF_8).use {
                app.repository.gson.fromJson(it, BackupBundle::class.java)
            }
            assertEquals("yanxu-backup", bundle.format); assertEquals(1, bundle.version)
            bundle.data
        }
        json(File(out, "exported-zip-verification.json"), mapOf("path" to "/sdcard/Download/$fileName",
            "bytes" to local.length(), "entries" to rows, "expected" to rows.size, "read" to rows.size, "omitted" to 0))
        val fixed = File(shared, "export-baseline-$runId.json")
        check(!fixed.exists()) { "Do not overwrite previous export baseline" }
        json(fixed, data)
        json(File(shared, "export-request-snapshot-$runId.json"), snapshot())
        return data
    }
    private fun importTextThroughUi(name: String, body: String) {
        bottom("我的"); tag("entry:hub"); tag("entry:hub/search"); tap("资料内查找"); tap("导入")
        field("资料名称", name)
        field("粘贴文字/页码标记（如 [p12] 或 第12页）", body)
        tap("保存为可搜索文字")
        waitSaved { it.textMaterials().any { m -> m.name == name && m.text == body } }
    }
    private fun material() {
        launch()
        step("ui-text-import-search-reading") {
            importTextThroughUi("CE合成资料-$ceRun", "[p12] CEJOURNEYKEY 合成资料：学习反馈需要可追溯的作答证据。")
            field("关键词", "CEJOURNEYKEY")
            show(hasText("命中 1 处")); show(hasText("学习反馈需要可追溯的作答证据。", substring = true))
            // Current plain-text search renders its snippet; this is not a claim of a separate full-text reader.
            tap("关闭")
        }
        val fileName = "CE-journey-$ceRun.zip"
        var exported: StudySnapshot? = null
        step("real-backup-export-SAF") {
            json(File(shared, "before-export-request-$runId.json"), snapshot())
            bottom("我的"); tag("entry:me/backup-export"); tap("导出完整 ZIP 备份")
            downloads()
            val edit = systemNodes().firstOrNull { it.className?.toString() == "android.widget.EditText" }
                ?: error("SAF file-name edit absent")
            check(edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, fileName)
            }))
            capture("SAF-export-before-save")
            systemTap("Save", "SAVE", "保存")
            rule.waitUntil(15000) { instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() == app.packageName }
            show(hasText("完整备份已导出"))
            exported = verifyExportedDownloadsZip(fileName)
            assertTrue(exported!!.textMaterials().any { it.name == "CE合成资料-$ceRun" })
            json(File(out, "archive-export-baseline.json"), exported)
        }
        val temporaryName = "CE临时恢复差异-$ceRun-$runId"
        step("temporary-ui-material-before-restore") {
            val baseline = exported ?: error("No independently verified exported ZIP baseline")
            importTextThroughUi(temporaryName, "CE临时差异：这份资料创建于导出之后，成功恢复必须删除它。")
            val changed = snapshot()
            assertTrue(changed.textMaterials().any { it.name == temporaryName })
            assertFalse("restore must have an observable data difference", stableState(changed) == stableState(baseline))
            json(File(out, "archive-with-pre-restore-difference.json"), changed)
            tap("关闭")
        }
        step("real-backup-preview-restore-SAF") {
            bottom("我的"); tag("entry:me/backup-restore"); tap("选择备份并预览恢复")
            downloads(); systemTap(fileName)
            show(hasText("恢复备份？")); capture("restore-preview")
            val baseline = exported ?: error("No independently verified exported ZIP baseline")
            assertTrue("temporary material exists before confirmation", snapshot().textMaterials().any { it.name == temporaryName })
            tap("确认")
            show(hasText("备份已恢复"))
            waitSaved { s -> s.textMaterials().none { it.name == temporaryName } && stableState(s) == stableState(baseline) }
            val after = snapshot()
            assertTrue("post-export temporary data must disappear", after.textMaterials().none { it.name == temporaryName })
            assertEquals("all exported persisted objects read back, only DAO list ordering normalized", stableState(baseline), stableState(after))
            json(File(out, "archive-after-restore.json"), after)
        }
    }

    private fun adaptation() {
        launch()
        step("small-large-font-keyboard-and-cancel") {
            val before = snapshot().goal
            bottom("我的"); tag("entry:me/profile")
            show(hasSetTextAction() and (hasText("目标院校") or hasAnyDescendant(hasText("目标院校")))).performClick()
            field("目标院校", "CE小屏键盘草稿-$runId")
            SystemClock.sleep(800)
            val ime = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("dumpsys input_method")).use { String(it.readBytes()) }
            File(out, "keyboard-state.txt").writeText(ime)
            assertTrue("software keyboard actually visible", ime.contains("mInputShown=true") || ime.contains("inputShown=true"))
            show(hasText("保存并重排")).assertIsDisplayed()
            capture("keyboard-save-control-visible")
            pressBack(); tap("取消")
            assertEquals(before, snapshot().goal)
        }
        step("repeat-navigation-preserves-learning-records") {
            val before = snapshot()
            bottom("复盘"); bottom("复盘")
            val after = snapshot()
            assertEquals(before.attempts, after.attempts)
            assertEquals(before.exams, after.exams)
            assertEquals(before.textMaterials(), after.textMaterials())
        }
    }

    @Test fun realMainActivityJourneyPhases() {
        DeviceGuard.requireOwnedEmulator()
        var terminalError: String? = null
        try {
            when (phase) {
                "onboard-study" -> onboardStudy()
                "quiz-complete" -> quizComplete()
                "paper-seed" -> paperSeed()
                "paper-read" -> paperRead()
                "material" -> material()
                "adaptation" -> adaptation()
                else -> error("Unknown registered phase: $phase")
            }
            assertTrue("Optional steps also retain failure: $results", results.all { it["status"] == "passed" })
        } catch (e: Throwable) {
            terminalError = e.stackTraceToString()
            capture("terminal-failure"); File(out, "terminal-error.txt").writeText(e.stackTraceToString()); throw e
        } finally {
            val hadTerminalFailure = terminalError != null
            val pauseFailure = runCatching {
                step("phase-timer-paused") {
                    if (StudyTimerService.task.value != null && rule.onAllNodesWithContentDescription("关闭测验").fetchSemanticsNodes().isNotEmpty()) {
                        rule.onNodeWithContentDescription("关闭测验").performClick()
                    }
                    pauseVisibleTimer()
                    assertNull("Leave no foreground study timer before parent's ordinary process kill", StudyTimerService.task.value)
                    val timerPrefs = app.getSharedPreferences("study-timer", 0)
                    File(out, "phase-timer-state.json").writeText(app.repository.gson.newBuilder().serializeNulls().create().toJson(mapOf("ceRun" to ceRun, "runId" to runId, "phase" to phase,
                        "taskValue" to StudyTimerService.task.value, "secondsValue" to StudyTimerService.seconds.value,
                        "prefsHasTask" to timerPrefs.contains("task"), "prefsTask" to timerPrefs.getString("task", null),
                        "capturedAt" to java.time.ZonedDateTime.now().toString())))
                }
            }.exceptionOrNull()
            if (terminalError == null && pauseFailure != null) terminalError = pauseFailure.stackTraceToString()
            json(File(out, "phase-result.json"), mapOf("ceRun" to ceRun, "runId" to runId, "phase" to phase,
                "status" to if (terminalError == null && results.isNotEmpty() && results.all { it["status"] == "passed" }) "passed" else "failed",
                "terminalError" to terminalError,
                "javaTimezone" to java.time.ZoneId.systemDefault().id,
                "javaDateTime" to java.time.ZonedDateTime.now().toString(),
                "expectedStepIds" to when (phase) {
                    "onboard-study" -> listOf("fresh-initialization", "ui-onboard", "focus-start-pause-real-timer", "two-real-answers-leave-draft", "phase-timer-paused")
                    "quiz-complete" -> listOf("resume-draft-submit-feedback", "wrong-correction-real-ui", "real-wrong-redo", "independent-retest-and-report", "complete-small-step-and-persist-learning-loop", "learning-report-visible", "phase-timer-paused")
                    "paper-seed" -> listOf("real-paper-start", "paper-scores-pause-leave", "phase-timer-paused")
                    "paper-read" -> listOf("paper-read-after-external-process-death", "paper-grade-visible", "phase-timer-paused")
                    "adaptation" -> listOf("small-large-font-keyboard-and-cancel", "repeat-navigation-preserves-learning-records", "phase-timer-paused")
                    else -> listOf("ui-text-import-search-reading", "real-backup-export-SAF", "temporary-ui-material-before-restore", "real-backup-preview-restore-SAF", "phase-timer-paused")
                }, "results" to results, "externalProcessDeath" to "must be proven by parent's HOME/am kill logs, not by this test"))
            scenario?.close()
            if (pauseFailure != null && !hadTerminalFailure) throw pauseFailure
        }
    }
}
