package cn.yanxu.study

import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.finished
import cn.yanxu.study.data.pdfMaterials
import cn.yanxu.study.data.progress
import cn.yanxu.study.data.record
import cn.yanxu.study.engine.TaskScopes
import cn.yanxu.study.engine.WeekendCourses
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2.0.24 → 2.0.25 覆盖升级后的读回。
 *
 * 夹具由**已发布的 2.0.24 正式包**播种（Upgrade220SeedTest，用 2.0.24 自带的测试包跑），
 * 中间只做 `adb install -r`：不卸载、不清库。升级后用本包读回同样的记录。
 *
 * 与 Upgrade224VerifyTest 的差别只有一处：除上一轮续补的 20 份卷外，
 * 还要证明**本轮续补的 20 份基础卷在装机资产里真的能被领到**，
 * 而不只是「仓库里有、装到手机上没有」；同时确认上一轮那 20 份**仍在**（资产只增不改）。
 *
 * 读回用的是**同一批确定身份**的任务与学习记录（upg220-done / upg220-manual 及其
 * 成绩、书签、草稿、题卷绑定、照片、PDF），不是只比任务总数。
 *
 * 本用例只读已安装 App 的学习库，不改动它，避免影响后续套件。
 */
@RunWith(AndroidJUnit4::class)
class Upgrade225VerifyTest {
    @Test fun upgradedDataSurvivesAndNextBatchTwentyPapersAreBindable() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<YanXuApp>()
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(context, db)
        try {
            repo.initialize(false)
            val snap = repo.snapshot()

            // 1) 升级前的已完成任务还在，状态还是已完成。
            val done = snap.tasks.firstOrNull { it.id == "upg220-done" }
            assertNotNull("升级前的已完成任务必须还在", done)
            assertTrue(done!!.finished())
            assertEquals("升级前的手工记录还在", "升级前的手工记录",
                snap.tasks.firstOrNull { it.id == "upg220-manual" }?.note)

            // 2) 成绩、书签、草稿、五题绑定都没丢。
            val attempt = snap.attempts.firstOrNull { it.taskId == "upg220-done" }
            assertNotNull("升级前的成绩必须还在", attempt)
            assertEquals(88, attempt!!.accuracy)
            assertEquals("升级前的书签", snap.progress(done.nodeId).locator)
            assertEquals("升级前的草稿", snap.record<String>("task-note-draft:upg220-manual"))
            assertTrue(snap.versions.any { it.id == "task-quiz:upg220-manual" })

            // 3) 照片还能解码。
            val image = snap.images.firstOrNull { it.id == "upg220-img" }
            assertNotNull("升级前的照片记录必须还在", image)
            val photo = File(repo.evidenceDir, image!!.fileName)
            assertTrue(photo.isFile)
            val decoded = BitmapFactory.decodeFile(photo.absolutePath)
            assertNotNull("升级前的照片必须还能解码", decoded)
            decoded!!.recycle()

            // 4) PDF 还在，页数没变。
            val material = snap.pdfMaterials().firstOrNull { it.id == "upg220-pdf" }
            assertNotNull(material)
            val pdf = File(File(context.filesDir, "pdf-materials"), material!!.fileName)
            assertTrue(pdf.isFile)
            val pages = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { it.pageCount }
            }
            assertEquals(1, pages)

            // 5) 周末六门课的父节点还在，且既有记录没被动过。
            val weekendNodes = snap.nodes.filter { it.subjectId == WeekendCourses.SUBJECT_ID }
            assertEquals("周末六门课的父节点应补齐", 6, weekendNodes.size)
            assertEquals(
                "周末父节点的身份应与产品定义一致",
                WeekendCourses.courses.map { it.nodeId }.toSet(),
                weekendNodes.map { it.id }.toSet()
            )
            assertEquals("既有学习记录不能被迁移改动", 2, snap.tasks.count { it.id.startsWith("upg220-") })
            assertEquals("既有成绩不能被迁移改动", 1, snap.attempts.count { it.taskId == "upg220-done" })

            // 6) 本轮续补的 20 份基础卷确实在**装机资产**里，且每一份都是五题、
            //    覆盖当前内容、答案下标合法；不是「仓库里有、装到手机上没有」。
            val batch = listOf(
                "cs-118#1#1", "cs-097#1#1", "math-010#0#2", "cs-119#1#1", "math-011#0#2",
                "math-050#0#2", "cs-098#1#1", "math-012#0#2", "math-014#0#1", "math-051#0#1",
                "math-052#0#1", "math-060#0#1", "cs-085#0#1", "cs-100#0#1", "cs-120#1#1",
                "math-015#0#1", "cs-113#0#1", "cs-121#0#1", "math-016#0#1", "math-053#0#1"
            )
            // 上一轮续补的 20 份也必须仍在：资产接入是「只增不改」。
            val previousBatch = listOf(
                "math-006#0#1", "math-008#0#1", "cs-097#0#1", "cs-118#0#1", "math-009#0#1",
                "math-010#0#1", "math-057#0#1", "cs-119#0#1", "math-011#0#1", "math-049#0#1",
                "cs-083#0#1", "math-012#0#1", "math-050#0#1", "math-058#0#1", "cs-098#0#1",
                "math-013#0#1", "math-059#0#1", "cs-084#0#1", "cs-112#0#1", "cs-120#0#1"
            )
            val catalog = repo.horizonQuizzes
            val byUnit = catalog.papers.associateBy { it.unitId }
            val missing = mutableListOf<String>()
            fun checkBatch(label: String, units: List<String>) {
                units.forEach { unit ->
                    val paper = byUnit[unit]
                    when {
                        paper == null -> missing += "$label $unit：装机资产里没有这一份"
                        paper.questions.size != 5 -> missing += "$label $unit：只有 ${paper.questions.size} 题"
                        paper.kind != TaskScopes.BASE -> missing += "$label $unit：轮次登记成 ${paper.kind}"
                        paper.taskId != "h6:$unit" -> missing += "$label $unit：taskId 与单元不一致"
                        paper.nodeId != unit.substringBefore('#') -> missing += "$label $unit：知识点登记成 ${paper.nodeId}"
                        paper.questions.any { it.coversCurrent != true } ->
                            missing += "$label $unit：有题不覆盖当前内容"
                        paper.questions.any { q -> q.answers.isEmpty() || q.answers.any { a -> a !in 0..3 } } ->
                            missing += "$label $unit：答案下标不合法"
                        paper.questions.map { it.id }.distinct().size != 5 ->
                            missing += "$label $unit：题号重复"
                    }
                }
            }
            checkBatch("[本轮]", batch)
            checkBatch("[上一轮]", previousBatch)
            assertEquals("以下单元在装机资产里不可用：", emptyList<String>(), missing)
            println("[225] 装机资产里本轮 20 份卷全部可用：${batch.joinToString("、")}")
            println("[225] 上一轮 20 份卷仍在装机资产里（资产只增不改）")
            println("[225] 装机资产卷数=${catalog.papers.size}，题数=${catalog.papers.sumOf { it.questions.size }}")
        } finally {
            db.close()
        }
    }
}
