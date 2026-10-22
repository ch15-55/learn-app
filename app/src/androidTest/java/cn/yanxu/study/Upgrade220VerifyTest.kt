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
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 覆盖安装 2.0.20 并冷启动、force-stop 之后读回。不卸载，不清库。
 */
@RunWith(AndroidJUnit4::class)
class Upgrade220VerifyTest {
    @Test fun upgradedArchiveAnswerBookmarkImageAndPdfRemain() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<YanXuApp>()
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(context, db)
        try {
            repo.initialize(false)
            val snap = repo.snapshot()
            val done = snap.tasks.firstOrNull { it.id == "upg220-done" }
            assertNotNull("升级前的已完成任务必须还在", done)
            assertTrue(done!!.finished())
            val manual = snap.tasks.firstOrNull { it.id == "upg220-manual" }
            assertNotNull(manual)
            assertEquals("升级前的手工记录", manual!!.note)
            val attempt = snap.attempts.firstOrNull { it.taskId == "upg220-done" }
            assertNotNull(attempt)
            assertEquals(88, attempt!!.accuracy)
            assertEquals("升级前的书签", snap.progress(done.nodeId).locator)
            assertEquals("升级前的草稿", snap.record<String>("task-note-draft:upg220-manual"))
            assertTrue(snap.versions.any { it.id == "task-quiz:upg220-manual" })

            val image = snap.images.firstOrNull { it.id == "upg220-img" }
            assertNotNull(image)
            val photo = File(repo.evidenceDir, image!!.fileName)
            assertTrue(photo.isFile)
            val decoded = BitmapFactory.decodeFile(photo.absolutePath)
            assertNotNull("升级前的照片必须还能解码", decoded)
            decoded!!.recycle()

            val material = snap.pdfMaterials().firstOrNull { it.id == "upg220-pdf" }
            assertNotNull(material)
            val pdf = File(File(context.filesDir, "pdf-materials"), material!!.fileName)
            assertTrue(pdf.isFile)
            val pages = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { it.pageCount }
            }
            assertEquals(1, pages)
        } finally {
            db.close()
        }
    }
}
