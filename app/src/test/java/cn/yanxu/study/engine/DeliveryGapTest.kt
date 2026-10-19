package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime

/** 1.7.17 独立验收发现缺口的窄回归；不依赖进程内单例，全部使用合成记录。 */
class DeliveryGapTest {
    private val gson = Gson()
    private val day = LocalDate.of(2026, 10, 19)
    private val node = SyllabusNode("cs-118", "cs", "p", "网络时延", "计网", "", "理解时延", "例题1", 1, "王道计网", "区别发送和传播", 1)

    private fun task(
        id: String = "t",
        date: String = day.toString(),
        status: String = "未开始",
        minutes: Int = 15,
        note: String = ""
    ) = LearningTask(id, node.id, date, "测试任务", minutes, status = status, note = note,
        customSource = "书籍：王道计网\n章节：1.2 网络时延\n版本：测试版")

    private fun version(id: String, value: Any) = StudyPlanVersion(id, 0, 0, gson.toJson(value))

    private fun snap(
        tasks: List<LearningTask> = listOf(task()),
        attempts: List<PracticeAttempt> = emptyList(),
        versions: List<StudyPlanVersion> = emptyList(),
        wrong: List<WrongQuestion> = emptyList()
    ) = StudySnapshot(
        profiles = listOf(UserProfile(semesterStart = "2026-09-07")),
        nodes = listOf(node),
        tasks = tasks,
        attempts = attempts,
        versions = versions,
        wrong = wrong
    )

    private fun attempt(id: String, date: String = day.toString(), mode: String = "基础", accuracy: Int = 100, independence: Int = 0, comment: String = "") =
        PracticeAttempt(id, "t", node.id, date, accuracy, independence, mode, comment)

    private fun wrong(id: String, taskId: String = "t", reason: String = "wrong-key") =
        WrongQuestion(id, taskId, node.id, null, "条件混淆", reason, "订正内容", day.toString())

    @Test
    fun c07SummaryCountsOnlyAttemptsOnTheRequestedDay() {
        val s = snap(listOf(task(status = "已完成")), listOf(
            attempt("yesterday", day.minusDays(1).toString()),
            attempt("today")
        ))
        val summary = s.dayDoneSummary(day.toString())
        assertTrue(summary.line.reached)
        assertEquals(1, summary.practiceCount)
    }

    @Test
    fun c01StopsAtCurrentWindowEndInsteadOfNextClass() {
        val s = snap().copy(
            availability = listOf(StudyAvailability("a", 1, 480, 490)),
            courses = listOf(CourseSchedule("c", "下一节课", 1, 600, 660))
        )
        val quick = s.quick15(LocalDateTime.of(2026, 10, 19, 8, 8))
        assertNull("窗口只剩2分钟不能推荐任务", quick.task)
        assertTrue(quick.reason.contains("没有一段连续时间"))
    }

    @Test
    fun c01KeepsBeforeClassBufferAndNeverShrinksAStep() {
        val s = snap().copy(
            availability = listOf(StudyAvailability("a", 1, 480, 720)),
            courses = listOf(CourseSchedule("c", "课程", 1, 570, 630))
        )
        val quick = s.quick15(LocalDateTime.of(2026, 10, 19, 9, 0))
        if (quick.task != null) assertTrue(9 * 60 + quick.minutes <= 570 - Planner.COURSE_BUFFER)
    }

    @Test
    fun f07SameTaskTwoWrongsBothKeepTheirIdentity() {
        val s = snap(wrong = listOf(wrong("one"), wrong("two")))
        val hits = s.searchAll("wrong-key").filter { it.kind == "错题" }
        assertEquals(setOf("one", "two"), hits.map { it.wrongId }.toSet())
    }

    @Test
    fun c18PaperPracticeIsPracticedButNeverObjective() {
        val batch = PaperResultBatch("b", "t", node.id, day.toString(), "王道计网", "1.2", listOf(PaperResultEntry(1, "错")))
        val s = snap(versions = listOf(version("paper-results:t", listOf(batch))))
        val rows = s.milestoneNodes()
        val row = rows.first { it.nodeId == node.id }
        assertTrue("纸书练习应出现在里程碑", row.practiced)
        assertFalse("纸书自评不能算客观验证", row.verified)
        assertEquals(1, row.paperBatchCount)
    }

    @Test
    fun c51SelfReportIsNotObjectiveVerification() {
        val s = snap(attempts = listOf(attempt("self", mode = "基础", accuracy = 100)))
        val book = s.shelfBooks().first()
        assertEquals(1, book.practiceCount)
        assertEquals(0, book.objectiveCount)
        assertEquals(0, book.independentSuccessCount)
        assertEquals(0, book.verifiedCount)
    }

    @Test
    fun c51GuessAndSameDayRepeatDoNotAddIndependentSuccessDays() {
        val guessed = QuizResult(questions = quiz(), selections = quiz().map { it.answers }, independence = 0, submittedAt = 1, guessFlags = List(5) { true })
        val perfect = QuizResult(questions = quiz(), selections = quiz().map { it.answers }, independence = 0, submittedAt = 2)
        val s = snap(attempts = listOf(
            attempt("guessed", mode = "知识点小测", comment = QuizResult.PREFIX + gson.toJson(guessed)),
            attempt("same-day-1", mode = "知识点小测", comment = QuizResult.PREFIX + gson.toJson(perfect)),
            attempt("same-day-2", mode = "知识点小测", comment = QuizResult.PREFIX + gson.toJson(perfect.copy(submittedAt = 3)))
        ))
        val book = s.shelfBooks().first()
        assertEquals(3, book.practiceCount)
        assertEquals(3, book.objectiveCount)
        assertEquals("同一天重复提交只算一个独立达标日期", 1, book.independentSuccessCount)
        assertEquals(1, book.verifiedCount)
    }

    @Test
    fun c20OldWrongNeverBorrowsAnotherEditionLocator() {
        val s = snap(versions = listOf(version("book-progress:${node.id}", BookProgress(node.id, "王道计网", "版本乙", "乙版99页"))))
        val link = s.materialForWrong(wrong("old"))
        assertFalse(link.locator.contains("乙版99页"))
        assertTrue(link.note.contains("版本") || link.note.contains("不推算"))
    }

    @Test
    fun c20SameBookEditionCanUseCurrentLocator() {
        val s = snap(versions = listOf(version("book-progress:${node.id}", BookProgress(node.id, "王道计网", "测试版", "第3页"))))
        val link = s.materialForWrong(wrong("same"))
        assertEquals("第3页", link.locator)
        assertEquals("测试版", link.edition)
    }

    @Test
    fun c41ClearsOnlyOldKnownCacheAndReportsActualBytes() {
        val root = Files.createTempDirectory("yanxu-c41").toFile()
        try {
            val cache = File(root, "cache").apply { mkdirs() }
            val capture = File(cache, "capture").apply { mkdirs() }
            val materials = File(cache, "materials").apply { mkdirs() }
            val old = File(capture, "old.jpg").apply { writeBytes(ByteArray(7)); setLastModified(System.currentTimeMillis() - 2 * 60 * 60 * 1000) }
            val fresh = File(capture, "fresh.jpg").apply { writeBytes(ByteArray(3)) }
            val activeRestore = File(cache, "restore-current/data.json").apply { parentFile!!.mkdirs(); writeText("synthetic") }
            val unknown = File(cache, "unknown-owned-file").apply { writeText("keep") }
            val pdf = File(materials, "network-original.pdf").apply { writeBytes(ByteArray(11)); setLastModified(System.currentTimeMillis() - 48 * 60 * 60 * 1000) }
            File(materials, ".active").writeText("active")
            val result = StorageAudit.clearCache(cache)
            assertEquals(7, result.deletedBytes)
            assertEquals(1, result.deletedFiles)
            assertEquals(0, result.failedFiles)
            assertFalse(old.exists())
            assertTrue(fresh.exists())
            assertTrue(activeRestore.exists())
            assertTrue(unknown.exists())
            assertTrue("活跃PDF资料不能被清", pdf.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun c53FaultReportOmitsAutomaticRawMessage() {
        val report = FaultReport.build(
            "1.7.17", 26, "emulator", "synthetic", 33, snap(),
            mapOf("theme" to "light"), FaultEntry("保存失败：私人笔记样例 /data/user/0/x", "保存失败", "2026-10-19"),
            "保存失败", "用户自己写的说明"
        )
        assertFalse(report.contains("私人笔记样例"))
        assertFalse(report.contains("/data/user"))
        assertTrue(report.contains("用户自己写的说明"))
        assertTrue(report.contains("\"autoMessageIncluded\": false"))
    }

    @Test
    fun c61ToolUseForcesAssistedIndependenceWithoutChangingScore() {
        assertEquals(1, effectiveQuizIndependence(0, null, toolAssisted = true))
        assertEquals(2, effectiveQuizIndependence(2, null, toolAssisted = true))
        assertEquals(0, effectiveQuizIndependence(0, null, toolAssisted = false))
        assertEquals(1, effectiveQuizIndependence(0, List(5) { true }, toolAssisted = false))
    }

    private fun quiz(): List<QuizQuestion> = (1..5).map { i ->
        QuizQuestion("q$i", "题干$i", listOf("A", "B", "C", "D"), listOf(1), "解析$i")
    }
}
