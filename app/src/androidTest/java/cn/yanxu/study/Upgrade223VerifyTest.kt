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
 * 2.0.22 → 2.0.23 覆盖升级后的读回。
 *
 * 夹具由**已发布的 2.0.22 正式包**播种（Upgrade220SeedTest，用 2.0.22 自带的测试包跑），
 * 中间只做 `adb install -r`：不卸载、不清库。升级后用本包读回同样的记录。
 *
 * 与上一轮的 Upgrade221VerifyTest 分开写：本轮除了「升级不丢数据」之外，
 * 还要证明**本轮新增的 10 份基础卷在装机资产里真的能被领到**，
 * 而不只是「JSON 里多了 10 份卷」。
 *
 * 本用例只读已安装 App 的学习库，不改动它，避免影响后续套件。
 */
@RunWith(AndroidJUnit4::class)
class Upgrade223VerifyTest {
    @Test fun upgradedDataSurvivesAndNewBatchTenPapersAreBindable() = runBlocking {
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

            // 6) 本轮新增的 10 份基础卷确实在**装机资产**里，且每一份都是五题、
            //    覆盖当前内容、答案下标合法；不是「仓库里有、装到手机上没有」。
            val batch = listOf(
                "math-001#0", "math-001#0#1", "math-001#0#2",
                "math-002#0", "math-002#0#1", "math-003#0#1",
                "math-004#0#1", "math-005#0#1", "cs-097#0", "cs-118#0"
            )
            val catalog = repo.horizonQuizzes
            val byUnit = catalog.papers.associateBy { it.unitId }
            val missing = mutableListOf<String>()
            batch.forEach { unit ->
                val paper = byUnit[unit]
                when {
                    paper == null -> missing += "$unit：装机资产里没有这一份"
                    paper.questions.size != 5 -> missing += "$unit：只有 ${paper.questions.size} 题"
                    paper.kind != TaskScopes.BASE -> missing += "$unit：轮次登记成 ${paper.kind}"
                    paper.taskId != "h6:$unit" -> missing += "$unit：taskId 与单元不一致"
                    paper.questions.any { it.coversCurrent != true } ->
                        missing += "$unit：有题不覆盖当前内容"
                    paper.questions.any { q -> q.answers.isEmpty() || q.answers.any { a -> a !in 0..3 } } ->
                        missing += "$unit：答案下标不合法"
                }
            }
            assertEquals("以下单元在装机资产里不可用：", emptyList<String>(), missing)
            println("[223] 装机资产里本批 10 份卷全部可用：${batch.joinToString("、")}")
            println("[223] 装机资产卷数=${catalog.papers.size}")
        } finally {
            db.close()
        }
    }
}