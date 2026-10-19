package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime

/** R09–R16 的产品行为回归，不依赖 Android UI。 */
class Remediation203FeaturesTest {
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 0, 0, gson.toJson(value))
    private val today = LocalDate.now().toString()
    private val node = SyllabusNode("n1", "math", "", "导数", "第3讲", "", "", "", 5, "", "", 1)
    private fun task(id: String = "t1", status: String = "未开始", source: String = "", date: String = today) =
        LearningTask(id, "n1", date, "任务$id", 30, status = status, customSource = source)

    @Test fun r10ShelfVerifiedCountRequiresObjectiveIndependentScore() {
        val s = StudySnapshot(
            tasks = listOf(task(status = "等待复习", source = "书籍：张宇高数\n章节：第3讲")),
            nodes = listOf(node),
            attempts = listOf(PracticeAttempt("a1", "t1", "n1", today, 100, 0, "基础")),
            versions = listOf(rec("book-progress:n1", BookProgress("n1", "张宇高数", "2027版", "第3讲p20")))
        )
        assertEquals(0, s.shelfBooks().single().verifiedCount)
    }

    @Test fun r11WrongMaterialDoesNotBorrowAnotherEditionsPage() {
        val wrong = WrongQuestion("w1", "t1", "n1", null, "概念", "题", "", today, false)
        val s = StudySnapshot(
            tasks = listOf(task(source = "书籍：王道计组\n版本：2024版\n章节：第2章")),
            nodes = listOf(node),
            wrong = listOf(wrong),
            versions = listOf(
                rec("wrong-meta:w1", WrongMeta("w1", "t1", "n1", "识别", "题", sourceBook = "王道计组", sourceEdition = "2026版", sourceLocator = "P10")),
                rec("book-progress:n1", BookProgress("n1", "王道计组", "2024版", "P99"))
            )
        )
        val link = s.materialForWrong(wrong)
        assertEquals("P10", link.locator)
        assertFalse(link.locator.contains("99"))
    }

    @Test fun r12TwoWrongsWithSameTextHaveDistinctSearchIdentity() {
        val w1 = WrongQuestion("w1", "t1", "n1", null, "审题偏差", "同一个错因", "", today, false)
        val w2 = WrongQuestion("w2", "t1", "n1", null, "审题偏差", "同一个错因", "", today, false)
        val s = StudySnapshot(tasks = listOf(task()), nodes = listOf(node), wrong = listOf(w1, w2))
        val hits = s.searchAll("同一个错因").filter { it.kind == "错题" }
        assertEquals(2, hits.size)
        assertEquals(setOf("w1", "w2"), hits.mapNotNull { it.wrongId }.toSet())
    }

    @Test fun r13PracticeCountUsesAnswerDateNotTaskCompletionDate() {
        val yesterday = LocalDate.now().minusDays(1).toString()
        val s = StudySnapshot(
            tasks = listOf(task(status = "已完成")),
            nodes = listOf(node),
            attempts = listOf(
                PracticeAttempt("old", "t1", "n1", yesterday, 80, 0, "基础"),
                PracticeAttempt("new", "t1", "n1", today, 90, 0, "基础")
            )
        )
        assertEquals(1, s.dayDoneSummary(today).practiceCount)
    }

    @Test fun r14PaperPracticeCountsAsPracticedButNotVerified() {
        val batch = PaperResultBatch("b1", "t1", "n1", today, "张宇", "第3讲", listOf(PaperResultEntry(1, "错")))
        val s = StudySnapshot(
            tasks = listOf(task(status = "已完成")),
            nodes = listOf(node),
            versions = listOf(rec("paper-results:t1", listOf(batch)))
        )
        val row = s.milestoneNodes().single { it.nodeId == "n1" }
        assertTrue(row.practiced)
        assertTrue(row.practiceEvidence.contains("纸书"))
        assertFalse(row.verified)
    }

    @Test fun r15QuickStepRespectsWindowEndAndCourseBufferAndBudget() {
        val date = LocalDate.of(2026, 10, 19)
        val s = StudySnapshot(
            tasks = listOf(task(date = date.toString())),
            nodes = listOf(node),
            availability = listOf(StudyAvailability("a", 1, 480, 490)),
            courses = listOf(CourseSchedule("c", "课", 1, 600, 660))
        )
        val step = s.quick15(LocalDateTime.of(2026, 10, 19, 8, 8))
        assertNull(step.task)
        assertTrue(step.reason.contains("不足") || step.reason.contains("分钟"))
    }

    @Test fun r16FaultReportNeverCopiesRawExceptionText() {
        val s = StudySnapshot(nodes = listOf(node), profiles = listOf(UserProfile(onboarded = true)))
        val report = FaultReport.build(
            "2.0.3", 46, "Test", "M", 33, s, emptyMap(),
            FaultEntry("SYNTHETIC_PRIVATE_NOTE_9f3", "保存操作", today),
            "保存失败", "用户自己写的说明"
        )
        assertFalse(report.contains("SYNTHETIC_PRIVATE_NOTE_9f3"))
        assertTrue(report.contains("\"code\": \"save\""))
        assertTrue(report.contains("用户自己写的说明"))
    }

    @Test fun r09UnknownAndActiveFilesSurviveCacheClear() {
        val root = Files.createTempDirectory("yanxu-cache").toFile()
        try {
            File(root, "thumbnails").mkdirs(); File(root, "thumbnails/a").writeBytes(ByteArray(10))
            File(root, "unknown.bin").writeBytes(ByteArray(10))
            File(root, "restore-active").mkdirs(); File(root, "restore-active/x").writeBytes(ByteArray(10))
            File(root, "export-pending.zip").writeBytes(ByteArray(10))
            assertEquals(10, StorageAudit.clearCache(root))
            assertFalse(File(root, "thumbnails/a").exists())
            assertTrue(File(root, "unknown.bin").exists())
            assertTrue(File(root, "restore-active/x").exists())
            assertTrue(File(root, "export-pending.zip").exists())
        } finally { root.deleteRecursively() }
    }
}
