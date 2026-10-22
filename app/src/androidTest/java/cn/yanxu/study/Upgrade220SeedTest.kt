package cn.yanxu.study

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.Paint
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.CourseSchedule
import cn.yanxu.study.data.EvidenceImage
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.PdfMaterial
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyAvailability
import cn.yanxu.study.data.StudyDatabase
import cn.yanxu.study.data.bindTaskQuiz
import cn.yanxu.study.data.putRecord
import cn.yanxu.study.engine.QuizQuestion
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 在已安装的 2.0.19 正式包上播种。只用该版本已有的库和文件 API。
 * 清库发生在覆盖升级之前，升级那一步本身不卸载、不清库。
 */
@RunWith(AndroidJUnit4::class)
class Upgrade220SeedTest {
    @Test fun seedLearningFilesBeforeUpgrade() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        val context = ApplicationProvider.getApplicationContext<YanXuApp>()
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(context, db)
        try {
            db.clearAllTables()
            repo.initialize(false)
            val today = LocalDate.now()
            val snap = repo.snapshot()
            repo.saveProfile(snap.profile.copy(onboarded = true, startDate = today.toString()), snap.goal)
            repo.dao.clearAvailability()
            repo.dao.putAvailability((1..7).map { StudyAvailability("upg220-$it", it, 540, 1260) })
            repo.dao.clearCourses()
            repo.dao.putCourses(listOf(
                CourseSchedule("personal:upg220-school", "大学课程：线性代数", today.dayOfWeek.value,
                    600, 660, exactDate = today.toString(), category = "大学课程"),
                CourseSchedule("block:upg220-keep", "个人挡期：体检", today.dayOfWeek.value,
                    720, 780, exactDate = today.toString(), category = "临时挡期")
            ))
            val node = repo.dao.nodes().first { it.prerequisites.isBlank() }.id
            val done = LearningTask("upg220-done", node, today.toString(), "升级前的已完成任务", 30, "理解")
            repo.dao.putTasks(listOf(done))
            repo.complete(done, 88, 2, "", "理解", "升级前留下的笔记",
                BookProgress(node, locator = "升级前的书签"))
            val manual = LearningTask("upg220-manual", node, today.plusDays(200).toString(),
                "升级前手动绑定的任务", 30, "基础", note = "升级前的手工记录",
                customSource = "书籍：升级前的小节")
            repo.dao.putTasks(listOf(manual))
            repo.putRecord("task-note-draft:upg220-manual", "升级前的草稿")
            val questions = (0..4).map { i ->
                QuizQuestion("upg220-q$i", "升级前题目 $i", listOf("甲", "乙", "丙", "丁"),
                    listOf(0), "升级前的解析", applied = i == 4, coversCurrent = true)
            }
            repo.bindTaskQuiz(manual.id, questions, questions.map { it.applied == true }, "升级前的知识点")

            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.BLUE)
            val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
            bitmap.recycle()
            val photo = File(repo.evidenceDir, "upg220-photo.jpg")
            photo.writeBytes(jpeg)
            repo.dao.putImages(listOf(EvidenceImage("upg220-img", "upg220-done", photo.name, 1L, "升级前的照片")))

            val pdfDir = File(context.filesDir, "pdf-materials").apply { mkdirs() }
            val pdf = File(pdfDir, "upg220-note.pdf")
            val document = PdfDocument()
            val page = document.startPage(PdfDocument.PageInfo.Builder(200, 200, 1).create())
            page.canvas.drawText("升级前的讲义", 24f, 48f, Paint())
            document.finishPage(page)
            FileOutputStream(pdf).use { document.writeTo(it) }
            document.close()
            repo.putRecord("pdf-materials", listOf(PdfMaterial("upg220-pdf", "升级前的讲义", pdf.name, 1, 1L)))

            val after = repo.snapshot()
            assertTrue(after.tasks.any { it.id == "upg220-done" })
            assertTrue(after.attempts.any { it.taskId == "upg220-done" && it.accuracy == 88 })
            assertTrue(photo.isFile && photo.length() > 20)
            assertTrue(pdf.isFile && pdf.readBytes().take(5).toByteArray().decodeToString() == "%PDF-")
        } finally {
            db.close()
        }
    }
}
