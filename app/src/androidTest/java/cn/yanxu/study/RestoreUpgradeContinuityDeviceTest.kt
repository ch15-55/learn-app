package cn.yanxu.study

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import java.io.File
import java.time.LocalDate

private const val UPG_TAG = "upgrade-2d16"

/**
 * 2.0.15 → 2.0.16 覆盖升级的数据连续性（不卸载、不清库）。
 *
 * 分两段跑，各自对着当时装在设备上的那个包：
 * - `-e upgradeStage seed`  ：在**已发行 2.0.15** 上写入本轮合成夹具，并把快照存到应用外部 files 目录；
 * - `-e upgradeStage verify`：在**新包 2.0.16** 上读回同一份夹具，逐项比对**内容**（不只比行数），
 *   并确认题图仍能解码、PDF 仍能打开、会话附件仍在。
 *
 * 夹具是合成数据：可解码 JPEG、可用 PdfRenderer 打开的单页 PDF、中文草稿、书签、作答记录、计时记录。
 */
class RestoreUpgradeContinuityDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val day = LocalDate.now()
    private val taskId = "$UPG_TAG-task"
    private val nodeId = "math-008"
    private val seedFile get() = File(app.getExternalFilesDir(null), "restore-upgrade-seed.json")

    private fun stage(): String? = InstrumentationRegistry.getArguments().getString("upgradeStage")

    private fun snapshot() = runBlocking(Dispatchers.IO) { app.repository.snapshot() }

    @Test fun seedStateOnOldPackage() = runBlocking(Dispatchers.IO) {
        Assume.assumeTrue("需要 -e upgradeStage seed", stage() == "seed")
        DeviceGuard.requireOwnedEmulator()
        val r = app.repository
        app.database.clearAllTables()
        r.initialize(false)
        val s = r.snapshot()
        r.saveProfile(s.profile.copy(onboarded = true, startDate = day.toString()), s.goal)
        r.dao.clearTasks(); r.dao.clearCourses()
        r.dao.putTasks(listOf(LearningTask(taskId, nodeId, day.toString(), "升级保留夹具任务", 30, "基础", status = "已完成")))
        r.dao.putAssignments(listOf(TaskAssignment(taskId, taskId, day.toString(), 540, 570)))
        r.dao.putSessions(listOf(LearningSession("$UPG_TAG-session", taskId, day.toString(), 1800L, System.currentTimeMillis())))
        r.dao.putAttempts(listOf(PracticeAttempt("$UPG_TAG-attempt", taskId, nodeId, day.toString(), 82, 1, "基础", "升级前的合成作答")))
        r.putRecord("book-progress:$nodeId", BookProgress(nodeId, book = "升级保留书册", edition = "2027版", locator = "第4讲第2段", nextExercise = "9", completedUnits = 3))

        val jpeg = writeSyntheticJpeg(File(app.cacheDir, "$UPG_TAG-source.jpg"), seed = 21)
        val imageId = r.attach(taskId, Uri.fromFile(jpeg), "升级前的题图", false)
        val pdf = writeSyntheticPdf(File(app.cacheDir, "$UPG_TAG-source.pdf"), "升级保留 PDF 第 1 页")
        val material = r.importPdf(Uri.fromFile(pdf), "升级保留 PDF")
        val chatSrc = writeSyntheticJpeg(File(app.cacheDir, "$UPG_TAG-chat-source.jpg"), seed = 33)
        val attachment = r.prepareChatAttachment(Uri.fromFile(chatSrc), "升级前的会话附件")
        val session = r.newChatSession(ChatContext("task", taskId, "升级保留夹具任务"))
        r.saveChatSession(session.copy(
            draft = "升级前的草稿「引号」\n第二行",
            draftAttachments = listOf(attachment),
            messages = listOf(ChatMessage("$UPG_TAG-msg", ChatMessage.USER, "升级前的消息正文", attachments = listOf(attachment)))
        ))

        val before = r.snapshot()
        seedFile.writeText(r.gson.toJson(before))
        assertTrue("合成夹具应已写入", before.tasks.any { it.id == taskId })
        assertTrue("题图应已写入", before.images.any { it.id == imageId })
        assertEquals("PDF 夹具应已写入", material.fileName, before.pdfMaterials().first().fileName)
    }

    @Test fun verifyStateAfterInPlaceUpgrade() = runBlocking(Dispatchers.IO) {
        Assume.assumeTrue("需要 -e upgradeStage verify", stage() == "verify")
        val r = app.repository
        assertTrue("缺少升级前快照", seedFile.isFile)
        val old = r.gson.fromJson(seedFile.readText(), StudySnapshot::class.java)
        val now = r.snapshot()

        // 逐项比对内容（不是只比总行数）。
        val oldTask = old.tasks.first { it.id == taskId }
        val newTask = now.tasks.firstOrNull { it.id == taskId }
        assertNotNull("升级后合成任务必须还在", newTask)
        assertEquals("任务标题必须原样", oldTask.title, newTask!!.title)
        assertEquals("任务时长必须原样", oldTask.minutes, newTask.minutes)
        assertEquals("任务状态必须原样", oldTask.status, newTask.status)
        assertEquals("任务知识点必须原样", oldTask.nodeId, newTask.nodeId)

        val oldAttempt = old.attempts.first { it.id == "$UPG_TAG-attempt" }
        val newAttempt = now.attempts.firstOrNull { it.id == "$UPG_TAG-attempt" }
        assertNotNull("升级后作答记录必须还在", newAttempt)
        assertEquals("正确率必须原样", oldAttempt.accuracy, newAttempt!!.accuracy)
        assertEquals("独立度必须原样", oldAttempt.independence, newAttempt.independence)
        assertEquals("评语必须原样", oldAttempt.comment, newAttempt.comment)

        val oldSession = old.sessions.first { it.id == "$UPG_TAG-session" }
        assertEquals("计时秒数必须原样", oldSession.seconds, now.sessions.first { it.id == "$UPG_TAG-session" }.seconds)
        assertEquals("书签必须原样", old.record<BookProgress>("book-progress:$nodeId")?.locator, now.record<BookProgress>("book-progress:$nodeId")?.locator)
        assertEquals("草稿必须原样", old.chatSessions().first { it.draft.isNotBlank() }.draft, now.chatSessions().first { it.draft.isNotBlank() }.draft)

        // 附件：内容身份一致、文件仍在、仍可解码/打开。
        assertEquals("题图引用必须原样", old.images.map { it.fileName }.sorted(), now.images.map { it.fileName }.sorted())
        assertEquals("PDF 引用必须原样", old.pdfMaterials().map { it.fileName }.sorted(), now.pdfMaterials().map { it.fileName }.sorted())
        assertEquals("会话附件必须原样", old.chatAttachmentNames().sorted(), now.chatAttachmentNames().sorted())
        now.images.forEach { image ->
            val file = File(r.evidenceDir, image.fileName)
            assertTrue("题图文件应仍在：${image.fileName}", file.isFile)
            assertNotNull("题图应仍能解码：${image.fileName}", BitmapFactory.decodeFile(file.absolutePath))
        }
        now.pdfMaterials().forEach { material ->
            val file = File(File(app.filesDir, "pdf-materials"), material.fileName)
            assertTrue("PDF 文件应仍在：${material.fileName}", file.isFile)
            assertEquals("PDF 应仍能打开：${material.fileName}", 1, pdfPageCount(file))
        }
    }
}
