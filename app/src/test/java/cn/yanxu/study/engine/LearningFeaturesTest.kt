package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime

class LearningFeaturesTest {
    private val gson = Gson()

    private fun node(
        id: String = "n1",
        subject: String = "math",
        title: String = "导数",
        prerequisites: String = "",
        resource: String = "张宇高等数学"
    ) = SyllabusNode(id, subject, "p", title, "高数 · 导数", prerequisites, "理解导数定义", "教材例题1-3", 3, resource, "注意可导与连续", 1)

    private fun task(
        id: String = "t1",
        nodeId: String = "n1",
        date: String = LocalDate.now().toString(),
        status: String = "未开始",
        minutes: Int = 30,
        note: String = "",
        customSource: String = ""
    ) = LearningTask(id, nodeId, date, "导数基础", minutes, "基础", status, 0, note, "", 1, customSource)

    private fun snap(
        tasks: List<LearningTask> = emptyList(),
        nodes: List<SyllabusNode> = emptyList(),
        attempts: List<PracticeAttempt> = emptyList(),
        wrong: List<WrongQuestion> = emptyList(),
        sessions: List<LearningSession> = emptyList(),
        versions: List<StudyPlanVersion> = emptyList(),
        images: List<EvidenceImage> = emptyList(),
        reflections: List<DailyReflection> = emptyList(),
        mastery: List<MasteryRecord> = emptyList(),
        assignments: List<TaskAssignment> = emptyList(),
        courses: List<CourseSchedule> = emptyList(),
        availability: List<StudyAvailability> = emptyList()
    ) = StudySnapshot(
        profiles = listOf(UserProfile(startDate = "2026-10-01", semesterStart = "2026-09-07")),
        nodes = nodes,
        tasks = tasks,
        attempts = attempts,
        wrong = wrong,
        sessions = sessions,
        versions = versions,
        images = images,
        reflections = reflections,
        mastery = mastery,
        assignments = assignments,
        courses = courses,
        availability = availability
    ).pinAvoidCourses() // 2026-10-21 第零节：旧的课程避让回归，显式钉在「避开上课时间」模式。

    // F03 / C07 -----------------------------------------------------------------
    @Test
    fun dailyLineExcludesDeferredHiddenAndSupersededAndKeepsExtraStudySeparate() {
        val today = LocalDate.now().toString()
        val hiddenDate = LocalDate.parse(FoundationHorizon.ROUND_ONE_END).plusDays(1).toString()
        val versions = listOf(
            StudyPlanVersion("task-identity:hidden", 0, 0, gson.toJson(TaskIdentity("horizon"))),
            StudyPlanVersion("task-identity:superseded", 0, 0, gson.toJson(TaskIdentity("superseded")))
        )
        val s = snap(
            tasks = listOf(
                task("done", status = "等待复习"),
                task("pending"),
                task("deferred", status = "已延期"),
                task("hidden", date = hiddenDate),
                task("superseded")
            ),
            sessions = listOf(LearningSession("s1", "done", today, 600, 0), LearningSession("s2", "other", today, 1800, 0)),
            versions = versions
        )
        val line = s.dailyLine(today)
        assertEquals(2, line.total)
        assertEquals(1, line.completed)
        assertEquals(1, line.pending)
        assertFalse(line.reached)
        assertEquals(30, line.extraMinutes)
        assertEquals(40, line.actualMinutes)
        // 额外30分钟没有把总项数或完成线加高。
        assertEquals(2, line.total)
        assertEquals("今天还在进行", line.titleText)
        assertTrue(line.lineText.contains("正在进行"))
        assertTrue(line.lineText.contains("还剩 1 项"))
        assertTrue(line.lineText.contains("下一步："))
        assertFalse(line.lineText.contains("做到这里就够了"))
        assertFalse(line.lineText.contains("收工"))

        val allDone = s.copy(tasks = s.tasks.map { if (it.id == "pending") it.copy(status = "已完成") else it }).dailyLine(today)
        assertTrue(allDone.reached)
        assertEquals(2, allDone.total)
        assertEquals("今天到这里就够了", allDone.titleText)
        assertTrue(allDone.lineText.contains("已经全部完成"))

        val fresh = s.copy(tasks = listOf(task("pending"))).dailyLine(today)
        assertEquals(0, fresh.completed)
        assertEquals("今天还没开始", fresh.titleText)
        assertTrue(fresh.lineText.contains("还没开始"))
        assertTrue(fresh.lineText.contains("还剩 1 项"))
        assertFalse(fresh.reached)

        val empty = s.dailyLine("2099-01-01")
        assertTrue(empty.emptyDay)
        assertFalse(empty.reached)
        assertEquals(0, empty.total)
        assertEquals("今天没有排任务", empty.titleText)
        assertFalse(empty.lineText.contains("全部完成"))
    }

    @Test
    fun dayDoneSummaryShowsRealDoneAndNextStartWithoutAddingTasks() {
        val today = LocalDate.now().toString()
        val tomorrow = LocalDate.now().plusDays(1).toString()
        val done = task("done", status = "已完成")
        val next = task("next", date = tomorrow)
        val s = snap(tasks = listOf(done, next), sessions = listOf(LearningSession("s", "done", today, 1200, 0)))
        val summary = s.dayDoneSummary(today)
        assertTrue(summary.line.reached)
        assertEquals(20, summary.actualMinutes)
        assertEquals("next", summary.nextTask?.id)
        assertTrue(summary.nextText.contains("导数基础"))
    }

    // F06 -----------------------------------------------------------------------
    @Test
    fun difficultyAdviceNeverClaimsToChangeObjectiveScore() {
        val advice = difficultyAdvice("吃力", effectiveMinutes = 18, plannedMinutes = 30, accuracy = 90)
        assertTrue(advice.contains("不改正确率"))
        assertTrue(advice.contains("有效 18 分钟"))
        assertFalse(advice.contains("已提高掌握"))
    }

    // C01 -----------------------------------------------------------------------
    @Test
    fun quick15RefusesDuringClassAndWhenNoPrerequisiteEvidence() {
        val date = LocalDate.of(2026, 10, 19) // Monday
        val availability = listOf(StudyAvailability("a", 1, 480, 720))
        val course = CourseSchedule("c", "高等数学课", 1, 540, 600)
        val blockedNode = node(prerequisites = "p1")
        val blockedTask = task()
        val s = snap(
            tasks = listOf(blockedTask), nodes = listOf(blockedNode), courses = listOf(course),
            availability = availability, mastery = listOf(MasteryRecord("p1", state = 0))
        )
        val during = s.quick15(LocalDateTime.of(2026, 10, 19, 9, 30))
        assertNull(during.task)
        assertTrue(during.reason.contains("上课"))

        val before = s.quick15(LocalDateTime.of(2026, 10, 19, 8, 0))
        assertNull(before.task)
        assertTrue(before.reason.contains("没有可推进"))
    }

    @Test
    fun quick15RecommendsOnlyAnExistingTaskAndSmallStep() {
        val date = LocalDate.of(2026, 10, 19)
        val s = snap(
            tasks = listOf(task(date = date.toString(), minutes = 30)),
            nodes = listOf(node()),
            availability = listOf(StudyAvailability("a", 1, 480, 720)),
            courses = listOf(CourseSchedule("c", "课", 1, 600, 660)),
            assignments = listOf(TaskAssignment("a1", "t1", date.toString(), 660, 690))
        )
        val step = s.quick15(LocalDateTime.of(2026, 10, 19, 8, 0))
        assertEquals("t1", step.task?.id)
        assertTrue(step.minutes in 5..15)
        assertTrue(step.stepText.isNotBlank())
        // 不临时生成任务：唯一任务仍是原来那一项。
        assertEquals(1, s.tasks.size)
    }

    // F07 -----------------------------------------------------------------------
    @Test
    fun searchFindsRealRecordTypesAndDoesNotExposeHiddenPlanContent() {
        val today = LocalDate.now().toString()
        val hiddenDate = LocalDate.parse(FoundationHorizon.ROUND_ONE_END).plusDays(1).toString()
        val versions = listOf(
            StudyPlanVersion("task-identity:hidden", 0, 0, gson.toJson(TaskIdentity("horizon"))),
            StudyPlanVersion("task-identity:t1", 0, 0, gson.toJson(TaskIdentity("manual"))),
            StudyPlanVersion("task-note-draft:t1", 0, 0, gson.toJson("草稿里的拉格朗日")),
            StudyPlanVersion("book-progress:n1", 0, 0, gson.toJson(BookProgress("n1", "张宇高数", "2027版", "第3讲第2页"))),
            StudyPlanVersion("concept-card:c1", 0, 0, gson.toJson(ConceptCard("c1", "可导必连续", "连续不一定可导", "f(x)=|x|", "分段点", "n1")))
        )
        val s = snap(
            tasks = listOf(task("t1", note = "今天弄懂导数定义"), task("hidden", date = hiddenDate)),
            nodes = listOf(node()),
            wrong = listOf(WrongQuestion("w1", "t1", "n1", null, "概念不清", "混淆可导与连续", "", today, false)),
            images = listOf(EvidenceImage("img", "t1", "a.jpg", 0, "手写极限步骤")),
            reflections = listOf(DailyReflection(today, "理解了导数", "计算慢", "明天先做例题")),
            versions = versions
        )
        assertTrue(s.searchAll("导数定义").any { it.kind == "笔记" })
        assertTrue(s.searchAll("拉格朗日").any { it.kind == "笔记草稿" })
        assertTrue(s.searchAll("第3讲").any { it.kind == "书签" })
        assertTrue(s.searchAll("可导必连续").any { it.kind == "概念卡" })
        assertTrue(s.searchAll("混淆可导").any { it.kind == "错题" })
        assertTrue(s.searchAll("手写极限").any { it.kind == "照片说明" })
        assertTrue(s.searchAll("计算慢").any { it.kind == "复盘" })
        assertTrue(s.searchAll("隐藏独有词").isEmpty())
    }

    // C58 / C51 ----------------------------------------------------------------
    @Test
    fun todayBooksDedupeByBookAndSkipDeferred() {
        val today = LocalDate.now().toString()
        val src = "书籍：张宇《基础30讲》\n章节：第3讲 导数\n今天只读：定义段\n今天只做：例题1"
        val s = snap(tasks = listOf(
            task("a", customSource = src),
            task("b", customSource = src),
            task("deferred", status = "已延期", customSource = src)
        ))
        val books = s.todayBooks(today)
        assertEquals(1, books.size)
        assertEquals(listOf("a", "b"), books.first().taskIds)
        assertEquals("张宇《基础30讲》", books.first().book)
    }

    @Test
    fun shelfKeepsReadPracticeWrongAndVerifiedSeparate() {
        val today = LocalDate.now().toString()
        val s = snap(
            tasks = listOf(task("t1", status = "等待复习", customSource = "书籍：张宇高数\n章节：第3讲")),
            nodes = listOf(node()),
            attempts = listOf(PracticeAttempt("p1", "t1", "n1", today, 90, 0, "知识点小测")),
            wrong = listOf(WrongQuestion("w1", "t1", "n1", null, "计算错误", "漏负号", "", today, false)),
            versions = listOf(StudyPlanVersion("book-progress:n1", 0, 0, gson.toJson(BookProgress("n1", "张宇高数", "2027版", "第3讲p20"))))
        )
        val book = s.shelfBooks().first()
        assertEquals("张宇高数", book.book)
        assertEquals(1, book.readCount)
        assertEquals(1, book.practiceCount)
        assertEquals(1, book.wrongCount)
        assertEquals(1, book.verifiedCount)
        assertEquals("第3讲p20", book.nodes.first().locator)
    }

    // C18 / C45 ----------------------------------------------------------------
    @Test
    fun milestoneDoesNotTreatSelfReportAsObjectiveVerification() {
        val today = LocalDate.now().toString()
        val s = snap(
            tasks = listOf(task("t1", status = "等待复习"), task("t2", nodeId = "n2", status = "等待复习")),
            nodes = listOf(node("n1"), node("n2", title = "连续")),
            attempts = listOf(
                PracticeAttempt("a1", "t1", "n1", today, 100, 0, "基础"),
                PracticeAttempt("a2", "t2", "n2", today, 90, 0, "知识点小测")
            )
        )
        val rows = s.milestoneNodes()
        val self = rows.first { it.nodeId == "n1" }
        val objective = rows.first { it.nodeId == "n2" }
        assertTrue(self.practiced)
        assertFalse(self.verified)
        assertTrue(objective.verified)
        assertFalse(self.verifyEvidence.contains("独立客观"))
    }

    // C57 -----------------------------------------------------------------------
    @Test
    fun savedFilterUsesCombinationAndExcludesResolved() {
        val today = LocalDate.now().toString()
        val s = snap(
            nodes = listOf(node("n1"), node("n2", subject = "cs")),
            wrong = listOf(
                WrongQuestion("w1", "t1", "n1", null, "概念不清", "a", "", today, false),
                WrongQuestion("w2", "t2", "n1", null, "计算错误", "b", "", today, false),
                WrongQuestion("w3", "t3", "n1", null, "概念不清", "c", "", today, true),
                WrongQuestion("w4", "t4", "n2", null, "概念不清", "d", "", today, false)
            )
        )
        val rows = s.filterWrongQuestions("math", "unresolved", "概念不清", today)
        assertEquals(listOf("w1"), rows.map { it.id })
        assertEquals(3, s.filterWrongQuestions("all", "unresolved", "all", today).size)
        assertEquals(3, s.filterWrongQuestions("all", "all", "概念不清", today).size)
    }

    // C19 / C49 ----------------------------------------------------------------
    @Test
    fun questionCardContainsNoPrivateNoteOrAnswerExplanation() {
        val question = QuizQuestion("q1", "求 f(x)=|x| 在0处是否可导", listOf("可导", "不可导", "连续但不可导", "无法判断"), listOf(2), "左导不等于右导，这是解析答案。")
        val snapshot = QuizWrongSnapshot(question, listOf(QuizWrongAttempt("2026-10-19", listOf(0), question.options)), null)
        val wrong = WrongQuestion("w1", "t1", "n1", null, "概念不清", "我把连续当成可导", "yanxu-wrong-v1:" + gson.toJson(snapshot), LocalDate.now().toString(), false)
        val s = snap(tasks = listOf(task("t1", note = "私密笔记不要带出去")), nodes = listOf(node()), wrong = listOf(wrong))
        val text = s.questionCardText(wrong)
        assertTrue(text.contains("求 f(x)=|x|"))
        assertTrue(text.contains("我把连续当成可导"))
        assertFalse(text.contains("私密笔记"))
        assertFalse(text.contains("解析答案"))
        assertFalse(text.contains("左导不等于右导"))
    }

    @Test
    fun materialLinkReportsMissingInsteadOfInventingPages() {
        val wrong = WrongQuestion("w1", "t1", "n1", null, "概念不清", "a", "", LocalDate.now().toString(), false)
        val s = snap(tasks = listOf(task("t1")), nodes = listOf(node(resource = "")))
        val link = s.materialForWrong(wrong)
        assertFalse(link.found)
        assertTrue(link.note.contains("不推算") || link.note.contains("不编") || link.note.contains("没有关联"))
    }

    // C61 -----------------------------------------------------------------------
    @Test
    fun calculatorHandlesPrecedenceDecimalsNegativesAndErrors() {
        assertEquals(7.0, StudyCalculator.evaluate("1+2*3"), 0.0001)
        assertEquals(9.0, StudyCalculator.evaluate("(1+2)*3"), 0.0001)
        assertEquals(4.0, StudyCalculator.evaluate("-2*3+10"), 0.0001)
        assertEquals(2.5, StudyCalculator.evaluate("5/2"), 0.0001)
        assertEquals("0.3", StudyCalculator.format(StudyCalculator.evaluate("0.1+0.2")))
        assertThrows(IllegalArgumentException::class.java) { StudyCalculator.evaluate("1/0") }
        assertThrows(IllegalArgumentException::class.java) { StudyCalculator.evaluate("1++") }
        assertThrows(IllegalArgumentException::class.java) { StudyCalculator.evaluate("()") }
        assertThrows(IllegalArgumentException::class.java) { StudyCalculator.evaluate("abc") }
    }

    @Test
    fun baseAndUnitConversionAreLocalAndValidated() {
        assertEquals("10", StudyCalculator.convertBase("1010", 2, 10))
        assertEquals("FF", StudyCalculator.convertBase("255", 10, 16))
        assertEquals("-101", StudyCalculator.convertBase("-5", 10, 2))
        assertThrows(IllegalArgumentException::class.java) { StudyCalculator.convertBase("2", 2, 10) }
        assertEquals(1000.0, StudyCalculator.convertUnit(1.0, "长度", "km", "m"), 0.0001)
        assertEquals(1.0, StudyCalculator.convertUnit(1024.0, "数据", "MB", "GB"), 0.0001)
        assertThrows(IllegalArgumentException::class.java) { StudyCalculator.convertUnit(1.0, "长度", "km", "kg") }
    }

    // C41 -----------------------------------------------------------------------
    @Test
    fun storageAuditOnlyClearsCache() {
        val root = Files.createTempDirectory("yanxu-storage").toFile()
        try {
            val cache = File(root, "cache").apply { mkdirs() }
            val files = File(root, "files").apply { mkdirs() }
            val evidence = File(files, "evidence").apply { mkdirs() }
            val exports = File(files, "exports").apply { mkdirs() }
            val db = File(root, "yanxu.db")
            File(cache, "thumbnails").mkdirs()
            File(cache, "thumbnails/a.bin").writeBytes(ByteArray(100))
            File(cache, "tmp.bin").writeBytes(ByteArray(20))
            File(cache, "restore-active").mkdirs()
            File(cache, "restore-active/part.json").writeBytes(ByteArray(10))
            File(cache, "export-pending.zip").writeBytes(ByteArray(30))
            File(evidence, "a.jpg").writeBytes(ByteArray(200))
            File(exports, "yanxu-backup.zip").writeBytes(ByteArray(300))
            File(files, "before-restore-1.zip").writeBytes(ByteArray(50))
            db.writeBytes(ByteArray(400))
            val rows = StorageAudit.audit(cache, files, evidence, exports, db)
            assertEquals(160, rows.first { it.key == "cache" }.bytes)
            assertEquals(200, rows.first { it.key == "evidence" }.bytes)
            assertEquals(300, rows.first { it.key == "exports" }.bytes)
            assertTrue(rows.first { it.key == "cache" }.clearable)
            assertFalse(rows.first { it.key == "evidence" }.clearable)
            // 正在使用的白名单对象也不删。
            assertEquals(0, StorageAudit.clearCache(cache, setOf("thumbnails")))
            assertTrue(File(cache, "thumbnails/a.bin").exists())
            // 只清理确认可重建的白名单；未知文件、恢复暂存、待导出副本都保留。
            assertEquals(100, StorageAudit.clearCache(cache))
            assertFalse(File(cache, "thumbnails/a.bin").exists())
            assertTrue(File(cache, "tmp.bin").exists())
            assertTrue(File(cache, "restore-active/part.json").exists())
            assertTrue(File(cache, "export-pending.zip").exists())
            assertTrue(File(evidence, "a.jpg").exists())
            assertTrue(File(exports, "yanxu-backup.zip").exists())
            assertTrue(db.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    // C53 -----------------------------------------------------------------------
    @Test
    fun faultReportExcludesPrivateRecords() {
        val s = snap(
            tasks = listOf(task("t1", note = "私密学习笔记")),
            images = listOf(EvidenceImage("i", "t1", "private.jpg", 0, "私人题图")),
            wrong = listOf(WrongQuestion("w", "t1", "n1", null, "概念", "私密错因", "", LocalDate.now().toString(), false))
        )
        val report = FaultReport.build(
            version = "1.7.17", versionCode = 26, manufacturer = "Test", model = "M", sdk = 33,
            snapshot = s, preferences = mapOf("theme" to "light"), lastFault = FaultEntry("保存失败", "测试", "2026-10-19"),
            category = "保存失败", note = "用户主动写的说明"
        )
        assertTrue(report.contains("1.7.17"))
        assertTrue(report.contains("保存失败"))
        assertFalse(report.contains("私密学习笔记"))
        assertFalse(report.contains("私人题图"))
        assertFalse(report.contains("私密错因"))
        assertTrue(report.contains("题图与原始附件"))
    }
}
