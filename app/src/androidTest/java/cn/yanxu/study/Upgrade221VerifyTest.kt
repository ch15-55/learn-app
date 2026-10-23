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
import cn.yanxu.study.engine.WeekendCourses
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2.0.20 → 2.0.21 覆盖升级后的读回。
 *
 * 夹具由**已安装的 2.0.20 正式包**播种（Upgrade220SeedTest，用 2.0.20 自带的测试包跑），
 * 中间只做 `adb install -r`：不卸载、不清库。升级后用本包读回同样的记录。
 *
 * 本用例只读，不改已安装 App 的学习库，避免影响后续套件。
 */
@RunWith(AndroidJUnit4::class)
class Upgrade221VerifyTest {
    @Test fun upgradedArchiveAnswerBookmarkImageAndPdfRemain() = runBlocking {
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

            // 5) 2.0.21 的迁移把周末六门课的父节点补进库里，而且**没有动**既有记录。
            val weekendNodes = snap.nodes.filter { it.subjectId == WeekendCourses.SUBJECT_ID }
            assertEquals("周末六门课的父节点应补齐", 6, weekendNodes.size)
            assertEquals(
                "周末父节点的身份应与产品定义一致",
                WeekendCourses.courses.map { it.nodeId }.toSet(),
                weekendNodes.map { it.id }.toSet()
            )
            assertEquals(
                "既有学习记录不能被迁移改动",
                2,
                snap.tasks.count { it.id.startsWith("upg220-") }
            )
            assertEquals(
                "既有成绩不能被迁移改动",
                1,
                snap.attempts.count { it.taskId == "upg220-done" }
            )
        } finally {
            db.close()
        }
    }
}
