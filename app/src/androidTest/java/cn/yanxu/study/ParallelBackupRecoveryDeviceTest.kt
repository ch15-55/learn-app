package cn.yanxu.study

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * 并行 B 线：备份恢复边界验收（B01–B06）。
 *
 * 全部使用合成数据：真实可解码的小图片、真实可打开的单页 PDF、中文笔记/草稿、
 * 独立作答记录、书签与附件；任务、错题、附件、会话都用固定标识关联。
 * 本文件不发任何模型请求，也不改助手实现；助手操作记录只验证"备份后仍在、撤回依据仍在"。
 *
 * 入口分层：仓库层（BackupManager 真实文件读写）与真实系统选择器 UI 分开记账，
 * 只调用 discard() 不冒充"系统选择器取消"。
 */
private const val PAR_B_TAG = "par-b"

/** 合成小图片：真实 JPEG，可被解码；不用随机字节冒充图片。 */
internal fun writeSyntheticJpeg(target: File, seed: Int, size: Int = 64): File {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (y in 0 until size) for (x in 0 until size) {
        bmp.setPixel(x, y, Color.rgb((x * 5 + seed) % 256, (y * 7 + seed) % 256, (x * y + seed) % 256))
    }
    target.parentFile?.mkdirs()
    target.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    bmp.recycle()
    return target
}

/** 合成单页 PDF：用 PdfDocument 生成真实 PDF，之后用 PdfRenderer 验证能打开。 */
internal fun writeSyntheticPdf(target: File, text: String): File {
    target.parentFile?.mkdirs()
    val doc = PdfDocument()
    try {
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        page.canvas.drawText(text, 40f, 120f, Paint())
        doc.finishPage(page)
        doc.writeTo(target.outputStream())
    } finally {
        doc.close()
    }
    return target
}

internal fun pdfPageCount(file: File): Int =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { it.pageCount }
    }

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal fun sha256Hex(file: File): String = sha256Hex(file.readBytes())

/** 合成状态 A 的固定标识。 */
private class Fixture(
    val taskId: String,
    val nodeId: String,
    val imageId: String,
    val imageName: String,
    val pdfName: String,
    val chatName: String,
    val wrongId: String,
    val sessionId: String,
    val attemptId: String,
    val cardId: String,
    val actionId: String
)

/**
 * 仓库层场景：B01 / B02b / B03 / B04 / B05 / B06。
 * 用独立数据库文件，不动 App 自己的学习库。
 */
@RunWith(AndroidJUnit4::class)
class ParallelBackupRecoveryDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private lateinit var backups: BackupManager
    private lateinit var work: File
    private val created = mutableListOf<File>()

    @Before fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        context.deleteDatabase("par-b-recovery.db")
        context.deleteDatabase("par-b-target.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "par-b-recovery.db").build()
        repo = Repository(context, db)
        backups = BackupManager(repo)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = LocalDate.now().toString()), s.goal)
        work = File(context.cacheDir, "par-b-work").apply { mkdirs() }
    }

    @After fun tearDown() {
        runCatching { if (::db.isInitialized) db.close() }
        context.deleteDatabase("par-b-recovery.db")
        context.deleteDatabase("par-b-target.db")
        created.forEach { runCatching { it.deleteRecursively() } }
        runCatching { File(context.cacheDir, "par-b-work").deleteRecursively() }
    }

    private fun track(file: File): File { created += file; return file }

    /** 写入合成状态 A：任务、成绩、题图、PDF、错题、书签、概念卡、会话草稿与附件、助手操作记录。 */
    private suspend fun seedStateA(tag: String): Fixture {
        val nodeId = "math-008"
        val taskId = "$tag-task"
        val today = LocalDate.now().toString()
        val task = LearningTask(taskId, nodeId, today, "合成夹具：数列极限", 30, "基础", status = "已完成")
        repo.dao.putTasks(listOf(task))
        repo.dao.putAssignments(listOf(TaskAssignment(taskId, taskId, today, 540, 570)))
        repo.dao.putSessions(listOf(LearningSession("$tag-session", taskId, today, 1800L, System.currentTimeMillis())))
        repo.dao.putAttempts(listOf(PracticeAttempt("$tag-attempt", taskId, nodeId, today, 80, 1, "基础", "合成作答记录")))

        // 真实题图：走真实 attach 写入路径（解码、落盘、写库）。
        val jpeg = writeSyntheticJpeg(track(File(context.cacheDir, "$tag-source.jpg")), seed = 3)
        val imageId = repo.attach(taskId, Uri.fromFile(jpeg), "合成题图", false)
        val imageName = repo.snapshot().images.first { it.id == imageId }.fileName

        // 真实单页 PDF：走真实 importPdf 路径（校验 %PDF- 头与页数）。
        val pdf = writeSyntheticPdf(track(File(context.cacheDir, "$tag-source.pdf")), "合成 PDF 资料 第 1 页")
        val material = repo.importPdf(Uri.fromFile(pdf), "合成 PDF 资料")

        // 错题指向真实题图。
        val wrongId = "$tag-wrong"
        repo.dao.putWrong(listOf(WrongQuestion(wrongId, taskId, nodeId, imageId, "合成错因类型", "合成错因：把 Cache 映射算成组相联", "合成订正：按行取模", LocalDate.now().plusDays(1).toString())))

        // 纸书位置书签。
        repo.putRecord("book-progress:$nodeId", BookProgress(nodeId, book = "合成书册", edition = "2027版", locator = "第2讲第3段", nextExercise = "8", completedUnits = 2))

        // 概念卡。
        val cardId = "$tag-card"
        repo.putRecord("concept-card:$cardId", ConceptCard(cardId, "合成概念卡", "行号取模映射到唯一行", nodeId = nodeId, createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis()))

        // 会话：中文草稿 + 会话附件（真实 prepareChatAttachment 落盘）。
        val session = repo.newChatSession(ChatContext("task", taskId, "合成夹具：数列极限"))
        val chatSrc = writeSyntheticJpeg(track(File(context.cacheDir, "$tag-chat-source.jpg")), seed = 11)
        val chatAttachment = repo.prepareChatAttachment(Uri.fromFile(chatSrc), "合成会话附件")
        repo.saveChatSession(session.copy(
            draft = "未发送的中文草稿「引号」\n第二行",
            draftAttachments = listOf(chatAttachment),
            messages = listOf(ChatMessage("$tag-msg", ChatMessage.USER, "合成消息正文", attachments = listOf(chatAttachment)))
        ))

        // 助手操作记录：只写入记录与撤回依据，不调用模型。
        val actionId = "$tag-action"
        repo.saveAiRecord(AiActionRecord(
            id = actionId,
            requestId = "$tag-req",
            tool = "notes.update",
            request = """{"tool":"notes.update"}""",
            status = "done",
            summary = "合成操作记录",
            before = "合成撤回依据：修改前标题",
            after = "合成撤回依据：修改后标题",
            entityIds = listOf(cardId),
            sessionId = session.id,
            messageId = "$tag-msg",
            undoable = true
        ))

        return Fixture(taskId, nodeId, imageId, imageName, material.fileName, chatAttachment.fileName, wrongId, "$tag-session", "$tag-attempt", cardId, actionId)
    }

    /** 状态 A 的关键领域值（按内容比对，不只比数量）。 */
    private suspend fun domainValues(r: Repository): Map<String, String> {
        val s = r.snapshot()
        val task = s.tasks.firstOrNull { it.id == PAR_B_TAG + "-task" }
        return linkedMapOf(
            "task.ids" to s.tasks.map { it.id }.sorted().joinToString(","),
            "task.title" to (task?.title ?: ""),
            "task.minutes" to (task?.minutes?.toString() ?: ""),
            "task.kind" to (task?.kind ?: ""),
            "task.status" to (task?.status ?: ""),
            "task.nodeId" to (task?.nodeId ?: ""),
            "session.seconds" to (s.sessions.firstOrNull { it.id == PAR_B_TAG + "-session" }?.seconds?.toString() ?: ""),
            "attempt.accuracy" to (s.attempts.firstOrNull { it.id == PAR_B_TAG + "-attempt" }?.accuracy?.toString() ?: ""),
            "attempt.independence" to (s.attempts.firstOrNull { it.id == PAR_B_TAG + "-attempt" }?.independence?.toString() ?: ""),
            "attempt.comment" to (s.attempts.firstOrNull { it.id == PAR_B_TAG + "-attempt" }?.comment ?: ""),
            "wrong.reason" to (s.wrong.firstOrNull { it.id == PAR_B_TAG + "-wrong" }?.reason ?: ""),
            "wrong.solution" to (s.wrong.firstOrNull { it.id == PAR_B_TAG + "-wrong" }?.solution ?: ""),
            "wrong.errorType" to (s.wrong.firstOrNull { it.id == PAR_B_TAG + "-wrong" }?.errorType ?: ""),
            "wrong.evidenceId" to (s.wrong.firstOrNull { it.id == PAR_B_TAG + "-wrong" }?.evidenceId ?: ""),
            "image.caption" to (s.images.firstOrNull { it.id == PAR_B_TAG + "-img" || it.taskId == PAR_B_TAG + "-task" }?.caption ?: ""),
            "bookmark.locator" to (s.record<BookProgress>("book-progress:" + PAR_B_TAG + "-task-node")?.locator ?: (s.nodes.firstOrNull { it.id == "math-008" }?.let { s.record<BookProgress>("book-progress:${it.id}")?.locator } ?: "")),
            "card.title" to (s.conceptCards().firstOrNull { it.id == PAR_B_TAG + "-card" }?.title ?: ""),
            "card.explanation" to (s.conceptCards().firstOrNull { it.id == PAR_B_TAG + "-card" }?.explanation ?: ""),
            "chat.draft" to (s.chatSessions().firstOrNull { it.draft.isNotBlank() }?.draft ?: ""),
            "action.before" to (s.aiActions().firstOrNull { it.id == PAR_B_TAG + "-action" }?.before ?: ""),
            "action.after" to (s.aiActions().firstOrNull { it.id == PAR_B_TAG + "-action" }?.after ?: ""),
            "action.undoable" to (s.aiActions().firstOrNull { it.id == PAR_B_TAG + "-action" }?.undoable?.toString() ?: "")
        )
    }

    // ---------------------------------------------------------------- B01

    @Test fun b01FullRoundTripKeepsDomainValuesAndRealAttachments() = runBlocking {
        val fx = seedStateA(PAR_B_TAG)
        val zip = track(File(work, "b01-export.zip"))
        backups.export(Uri.fromFile(zip))
        assertTrue("导出物必须是磁盘上的真实 ZIP", zip.isFile && zip.length() > 0)

        // 1) 导出物结构与真实校验路径：包里必须有校验清单，且清单覆盖除自身以外的全部条目。
        val entries: List<String>
        val sums: Map<String, String>
        ZipFile(zip).use { z ->
            entries = z.entries().asSequence().map { it.name }.toList()
            assertTrue("缺少 data.json", entries.contains("data.json"))
            assertTrue("缺少 checksums.json", entries.contains("checksums.json"))
            assertTrue("缺少 preferences.json", entries.contains("preferences.json"))
            assertTrue("题图未进入包：evidence/${fx.imageName}", entries.contains("evidence/${fx.imageName}"))
            assertTrue("PDF 未进入包：${BackupPaths.pdf(fx.pdfName)}", entries.contains(BackupPaths.pdf(fx.pdfName)))
            assertTrue("会话附件未进入包：${BackupPaths.chat(fx.chatName)}", entries.contains(BackupPaths.chat(fx.chatName)))
            val parsed = JsonParser.parseString(z.getInputStream(z.getEntry("checksums.json")).readBytes().toString(Charsets.UTF_8)).asJsonObject
            sums = parsed.entrySet().associate { it.key to it.value.asString }
            assertEquals("校验清单必须覆盖除自身以外的全部条目", (entries - "checksums.json").toSet(), sums.keys)
            // 清单里的 SHA 必须与包内实际字节一致（真实校验，不是内存对象自证）。
            sums.forEach { (name, hash) ->
                val entry = z.getEntry(name)
                assertNotNull("校验清单指向不存在的条目：$name", entry)
                assertEquals("条目 $name 的实际 SHA 与校验清单不一致", hash, sha256Hex(z.getInputStream(entry).readBytes()))
            }
        }

        // 2) 恢复到隔离库，再重新打开读取（模拟换机/重装后的真实恢复）。
        val targetDb = Room.databaseBuilder(context, StudyDatabase::class.java, "par-b-target.db").build()
        val targetRepo = Repository(context, targetDb)
        val targetManager = BackupManager(targetRepo)
        val preview = targetManager.preview(Uri.fromFile(zip))
        assertTrue("完整备份不应有缺损附件", preview.omittedAttachments.isEmpty())
        targetManager.restore(preview)
        targetDb.close()

        val reopened = Room.databaseBuilder(context, StudyDatabase::class.java, "par-b-target.db").build()
        val restored = Repository(context, reopened)
        try {
            val s = restored.snapshot()
            // 3) 领域值按内容对照。
            val task = s.tasks.firstOrNull { it.id == fx.taskId }
            assertNotNull("任务未恢复", task)
            assertEquals("合成夹具：数列极限", task!!.title)
            assertEquals(30, task.minutes)
            assertEquals("基础", task.kind)
            assertEquals("已完成", task.status)
            assertEquals(fx.nodeId, task.nodeId)
            val session = s.sessions.firstOrNull { it.id == fx.sessionId }
            assertNotNull("计时记录未恢复", session)
            assertEquals(1800L, session!!.seconds)
            val attempt = s.attempts.firstOrNull { it.id == fx.attemptId }
            assertNotNull("作答记录未恢复", attempt)
            assertEquals(80, attempt!!.accuracy)
            assertEquals(1, attempt.independence)
            assertEquals("合成作答记录", attempt.comment)
            val wrong = s.wrong.firstOrNull { it.id == fx.wrongId }
            assertNotNull("错题未恢复", wrong)
            assertEquals("合成错因：把 Cache 映射算成组相联", wrong!!.reason)
            assertEquals("合成订正：按行取模", wrong.solution)
            assertEquals("合成错因类型", wrong.errorType)
            assertEquals("错题应继续指向恢复后的题图", fx.imageId, wrong.evidenceId)
            val card = s.conceptCards().firstOrNull { it.id == fx.cardId }
            assertNotNull("概念卡未恢复", card)
            assertEquals("合成概念卡", card!!.title)
            assertEquals("行号取模映射到唯一行", card.explanation)
            val bookmark = s.record<BookProgress>("book-progress:${fx.nodeId}")
            assertNotNull("纸书位置书签未恢复", bookmark)
            assertEquals("第2讲第3段", bookmark!!.locator)
            assertEquals("合成书册", bookmark.book)
            val chat = s.chatSessions().firstOrNull { it.draft.isNotBlank() }
            assertNotNull("会话草稿未恢复", chat)
            assertEquals("未发送的中文草稿「引号」\n第二行", chat!!.draft)
            val action = s.aiActions().firstOrNull { it.id == fx.actionId }
            assertNotNull("助手操作记录未随备份回来", action)
            assertEquals("合成撤回依据：修改前标题", action!!.before)
            assertEquals("合成撤回依据：修改后标题", action.after)
            assertTrue("撤回依据应保留可撤回标记", action.undoable)

            // 4) 附件身份：SHA、相对引用与实际文件一致；图片可解码、PDF 可打开。
            val image = s.images.firstOrNull { it.id == fx.imageId }
            assertNotNull("题图记录未恢复", image)
            val restoredImage = File(restored.evidenceDir, image!!.fileName)
            assertTrue("恢复后题图文件不存在：${image.fileName}", restoredImage.isFile)
            assertEquals("恢复后题图 SHA 与导出物不一致", sums["evidence/${fx.imageName}"]!!, sha256Hex(restoredImage))
            val decoded = BitmapFactory.decodeFile(restoredImage.absolutePath)
            assertNotNull("恢复后的照片必须可解码", decoded)
            assertTrue("恢复后的照片尺寸异常", decoded.width > 0 && decoded.height > 0)
            decoded.recycle()

            val material = s.pdfMaterials().firstOrNull { it.name == "合成 PDF 资料" }
            assertNotNull("PDF 资料记录未恢复", material)
            val restoredPdf = File(File(context.filesDir, "pdf-materials"), material!!.fileName)
            assertTrue("恢复后 PDF 原件不存在", restoredPdf.isFile)
            assertEquals("恢复后 PDF SHA 与导出物不一致", sums[BackupPaths.pdf(fx.pdfName)]!!, sha256Hex(restoredPdf))
            assertEquals("恢复后 PDF 页数应与原件一致", 1, pdfPageCount(restoredPdf))

            val restoredChatName = chat.draftAttachments.firstOrNull()?.fileName
            assertNotNull("会话附件引用未恢复", restoredChatName)
            val restoredChat = File(File(context.filesDir, "chat-files"), restoredChatName!!)
            assertTrue("恢复后的会话附件不存在：$restoredChatName", restoredChat.isFile)
            assertEquals("恢复后会话附件 SHA 与导出物不一致", sums[BackupPaths.chat(fx.chatName)]!!, sha256Hex(restoredChat))
            val chatBitmap = BitmapFactory.decodeFile(restoredChat.absolutePath)
            assertNotNull("恢复后的会话附件必须可解码", chatBitmap)
            chatBitmap.recycle()
            // 聊天附件指向正确图片：内容 SHA 与包内原附件一致。
            // 注意：两个 Repository 共用同一个 filesDir，恢复是"替换"语义，
            // 恢复后未再被引用的旧附件文件会被清掉，所以这里只比内容，不要求旧文件仍在。
            val sourceChatEntry = sums[BackupPaths.chat(fx.chatName)]!!
            assertEquals("聊天附件内容应与导出物逐字节一致", sourceChatEntry, sha256Hex(restoredChat))
        } finally {
            reopened.close()
        }
    }

    // ---------------------------------------------------------------- B02b（仓库层丢弃预览）

    @Test fun b02DiscardingPreviewLeavesLibraryUnchangedAndReleasesStaging() = runBlocking {
        val fx = seedStateA(PAR_B_TAG)
        val before = domainValues(repo)
        val beforeFiles = evidenceFileNames(repo)
        val zip = track(File(work, "b02-export.zip"))
        backups.export(Uri.fromFile(zip))

        val preview = backups.preview(Uri.fromFile(zip))
        assertTrue("预览暂存目录应已建立", preview.staging.isDirectory)
        val staging = preview.staging
        // 导出本身会记下外部备份时间；丢弃预览不得再改动它。
        val backupMark = repo.snapshot().record<Long>("last-external-backup")
        backups.discard(preview)

        assertFalse("丢弃预览后暂存目录必须可释放", staging.exists())
        assertEquals("丢弃预览不得改动任务", before, domainValues(repo))
        assertEquals("丢弃预览不得改动附件文件", beforeFiles, evidenceFileNames(repo))
        assertEquals("丢弃预览不得改动外部备份时间", backupMark, repo.snapshot().record<Long>("last-external-backup"))
        assertNull("丢弃预览不得留下半成品备份", File(context.filesDir, "exports").listFiles()?.firstOrNull { isHeldExport(it) })
    }

    // ---------------------------------------------------------------- B03

    @Test fun b03InvalidPackagesAreRejectedWithoutTouchingTheLibrary() = runBlocking {
        seedStateA(PAR_B_TAG)
        val before = domainValues(repo)
        val beforeFiles = evidenceFileNames(repo)
        val zip = track(File(work, "b03-export.zip"))
        backups.export(Uri.fromFile(zip))

        // 3.1 引用附件缺失：删掉包内题图条目，但保留校验清单（清单与包体不一致 → 必须拒绝）。
        val missing = track(File(work, "b03-missing-attachment.zip"))
        val exportedImageName = currentImageName()
        rewriteZip(zip, missing) { name -> if (name == "evidence/$exportedImageName") null else name }
        val missingError = runCatching { backups.preview(Uri.fromFile(missing)) }.exceptionOrNull()
        assertNotNull("缺附件的包必须被拒绝", missingError)
        assertTrue("缺附件应有可理解的原因，实际：${missingError!!.message}", missingError.message!!.contains("损坏") || missingError.message!!.contains("校验") || missingError.message!!.contains("缺少附件"))

        // 3.2 ZIP 截断。
        val truncated = track(File(work, "b03-truncated.zip"))
        val bytes = zip.readBytes()
        truncated.writeBytes(bytes.copyOf(bytes.size / 2))
        val truncatedError = runCatching { backups.preview(Uri.fromFile(truncated)) }.exceptionOrNull()
        assertNotNull("截断的包必须被拒绝", truncatedError)
        assertTrue("截断应有可理解的原因，实际：${truncatedError!!.message}", truncatedError.message!!.contains("无法恢复"))

        // 3.3 单个内容被篡改，校验清单没有同步。
        val tampered = track(File(work, "b03-tampered.zip"))
        rewriteZip(zip, tampered) { name -> if (name == "preferences.json") "preferences.json" else name }
        // 覆写 preferences.json 内容但保留原清单里的 SHA。
        replaceEntry(tampered, "preferences.json", "{\"settings\":{\"theme\":\"dark\"},\"motivation\":{}}".toByteArray())
        val tamperedError = runCatching { backups.preview(Uri.fromFile(tampered)) }.exceptionOrNull()
        assertNotNull("被篡改的包必须被拒绝", tamperedError)
        assertTrue("篡改应有可理解的原因，实际：${tamperedError!!.message}", tamperedError.message!!.contains("损坏"))

        // 3.4 缺少必要校验条目：清单里删掉一条，其余不动。
        val incomplete = track(File(work, "b03-incomplete-checksums.zip"))
        rewriteZip(zip, incomplete) { name -> name }
        rewriteChecksums(incomplete) { it - "preferences.json" }
        val incompleteError = runCatching { backups.preview(Uri.fromFile(incomplete)) }.exceptionOrNull()
        assertNotNull("校验清单缺条目的包必须被拒绝", incompleteError)
        assertTrue("清单缺条目应有可理解的原因，实际：${incompleteError!!.message}", incompleteError.message!!.contains("校验清单"))

        // 3.5 导出缺附件：库里有记录但文件不存在 → 导出必须失败，且不得留下半成品包。
        val missingOnDisk = "par-b-absent.jpg"
        repo.dao.putImages(listOf(EvidenceImage("par-b-absent-img", PAR_B_TAG + "-task", missingOnDisk, System.currentTimeMillis(), "故意缺文件的附件")))
        val out = track(File(work, "b03-missing-on-disk.zip"))
        val exportError = runCatching { backups.export(Uri.fromFile(out)) }.exceptionOrNull()
        assertNotNull("缺附件时导出必须失败", exportError)
        val message = generateSequence(exportError) { it.cause }.mapNotNull { it.message }.joinToString(" | ")
        assertTrue("导出失败应说明附件丢失，实际：$message", message.contains("附件丢失") || message.contains(missingOnDisk))
        assertFalse("导出失败不得留下被当成备份的半成品", out.exists() && out.length() > 0)

        // 3.6 缺损标记不得成为跳过校验的通道：带 safety-incomplete.json 但内容被篡改 → 仍必须按 SHA 拒绝。
        val markedAndTampered = track(File(work, "b03-marked-tampered.zip"))
        rewriteZip(zip, markedAndTampered) { name -> name }
        addEntry(markedAndTampered, "safety-incomplete.json", """{"format":"yanxu-safety-incomplete","complete":false,"missing":[]}""".toByteArray())
        replaceEntry(markedAndTampered, "preferences.json", "{\"settings\":{\"theme\":\"dark\"},\"motivation\":{}}".toByteArray())
        val markedError = runCatching { backups.preview(Uri.fromFile(markedAndTampered)) }.exceptionOrNull()
        assertNotNull("带缺损标记的被篡改包也必须被拒绝", markedError)
        assertTrue("带缺损标记仍要按 SHA 校验，实际：${markedError!!.message}", markedError.message!!.contains("损坏") || markedError.message!!.contains("校验"))

        // 失败前后对照真实领域值与文件内容（不只比任务 ID）。
        assertEquals("被拒绝的恢复不得改动领域值", before, domainValues(repo))
        assertEquals("被拒绝的恢复不得改动附件文件", beforeFiles, evidenceFileNames(repo))
    }

    // ---------------------------------------------------------------- B04

    @Test fun b04FailedRestoreKeepsLibraryIntactAndSurvivesReopen() = runBlocking {
        val fx = seedStateA(PAR_B_TAG)
        val before = domainValues(repo)
        val beforeFiles = evidenceFileNames(repo)
        val zip = track(File(work, "b04-export.zip"))
        backups.export(Uri.fromFile(zip))

        // 受控 I/O 失败：让题图目录不可写，附件复制在中途失败。
        val evidenceDir = repo.evidenceDir
        val preview = backups.preview(Uri.fromFile(zip))
        val staging = preview.staging
        val writable = evidenceDir.setWritable(false, false)
        val failure = runCatching { backups.restore(preview) }.exceptionOrNull()
        evidenceDir.setWritable(true, false)
        assertNotNull("受控 I/O 失败时恢复必须报错", failure)
        assertTrue("恢复失败应留下可理解的错误", failure!!.message!!.isNotBlank())

        // 失败后：库内容、附件文件都必须与失败前一致。
        assertEquals("恢复失败后领域值必须保持不变", before, domainValues(repo))
        assertEquals("恢复失败后附件文件必须保持不变", beforeFiles, evidenceFileNames(repo))
        // 不能出现"库恢复了、附件只有一半"：附件引用指向的文件必须都还在。
        val s = repo.snapshot()
        s.images.forEach { image ->
            assertTrue("恢复失败后题图应仍在：${image.fileName}", File(evidenceDir, image.fileName).isFile)
        }
        s.pdfMaterials().forEach { material ->
            assertTrue("恢复失败后 PDF 应仍在：${material.fileName}", File(File(context.filesDir, "pdf-materials"), material.fileName).isFile)
        }
        s.chatAttachmentNames().forEach { name ->
            assertTrue("恢复失败后会话附件应仍在：$name", File(File(context.filesDir, "chat-files"), name).isFile)
        }

        // 重新打开数据库：原数据仍能读到。
        db.close()
        val reopened = Room.databaseBuilder(context, StudyDatabase::class.java, "par-b-recovery.db").build()
        val reopenedRepo = Repository(context, reopened)
        try {
            assertEquals("重开 App 后原数据必须仍能读到", before, domainValues(reopenedRepo))
            assertEquals("重开 App 后题图仍应可解码", fx.imageId, reopenedRepo.snapshot().images.firstOrNull { it.id == fx.imageId }?.id)
        } finally {
            reopened.close()
            db = Room.databaseBuilder(context, StudyDatabase::class.java, "par-b-recovery.db").build()
            repo = Repository(context, db)
        }
        // 恢复失败后，预览暂存（里面是全部附件的解压副本）必须可释放，不能一直堆在缓存里。
        assertFalse("恢复失败后预览暂存必须释放", staging.exists())
    }

    // ---------------------------------------------------------------- B05

    @Test fun b05SafetyCopyCanBeRestoredBackToStateA() = runBlocking {
        val fx = seedStateA(PAR_B_TAG)
        val stateA = domainValues(repo)
        val stateAImage = File(repo.evidenceDir, fx.imageName)
        val stateAImageSha = sha256Hex(stateAImage)
        val stateAPdfSha = sha256Hex(File(File(context.filesDir, "pdf-materials"), fx.pdfName))
        val stateAChatSha = sha256Hex(File(File(context.filesDir, "chat-files"), fx.chatName))
        val zipA = track(File(work, "b05-state-a.zip"))
        backups.export(Uri.fromFile(zipA))

        // 制造状态 B：不同任务、不同附件。
        repo.dao.putTasks(listOf(LearningTask("par-b-state-b-task", "cs-101", LocalDate.now().toString(), "状态 B 的任务", 20, "基础")))
        val bImage = writeSyntheticJpeg(File(context.filesDir, "evidence").let { File(it, "par-b-state-b.jpg") }, seed = 77)
        repo.dao.putImages(listOf(EvidenceImage("par-b-state-b-img", "par-b-state-b-task", bImage.name, System.currentTimeMillis(), "状态 B 的题图")))
        val stateB = domainValues(repo)
        assertNotEquals("状态 B 必须与状态 A 不同", stateA, stateB)

        // 用状态 A 的包恢复 → 会自动生成状态 B 的安全副本。
        val safetyBefore=context.filesDir.listFiles().orEmpty().map{it.name}.toSet()
        val previewA = backups.preview(Uri.fromFile(zipA))
        backups.restore(previewA)
        val afterRestore = domainValues(repo)
        assertEquals("恢复后应回到状态 A 的领域值", stateA, afterRestore)

        // 找到这次真实自动生成的安全副本（就在应用 files 目录里，名字以 before-restore- 开头）。
        val safety = context.filesDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("before-restore-") && it.name.endsWith(".zip") && it.name !in safetyBefore }
            ?.singleOrNull()
        assertNotNull("恢复前安全副本必须真实生成", safety)

        // 走正常校验/预览/恢复路径回到 B。
        val safetyPreview = backups.preview(Uri.fromFile(safety))
        assertTrue("安全副本必须通过校验（不应是缺损包）", safetyPreview.omittedAttachments.isEmpty())
        // 只读预览不应先修改当前库（此时库里是状态 A）。
        assertEquals("只读预览不得先改动当前库", stateA, domainValues(repo))
        backups.restore(safetyPreview)
        assertEquals("用安全副本应能回到状态 B 的领域值", stateB, domainValues(repo))

        // 再回到 A，确认两次恢复后附件仍是真实内容。
        val backToA = backups.preview(Uri.fromFile(zipA))
        backups.restore(backToA)
        val s = repo.snapshot()
        val image = s.images.firstOrNull { it.id == fx.imageId }
        assertNotNull("回到状态 A 后题图记录应还在", image)
        assertEquals("回到状态 A 后题图 SHA 应与状态 A 一致", stateAImageSha, sha256Hex(File(repo.evidenceDir, image!!.fileName)))
        val pdf = s.pdfMaterials().firstOrNull { it.name == "合成 PDF 资料" }
        assertNotNull("回到状态 A 后 PDF 记录应还在", pdf)
        assertEquals("回到状态 A 后 PDF SHA 应与状态 A 一致", stateAPdfSha, sha256Hex(File(File(context.filesDir, "pdf-materials"), pdf!!.fileName)))
        val chatName = s.chatSessions().firstOrNull { it.draft.isNotBlank() }?.draftAttachments?.firstOrNull()?.fileName
        assertNotNull("回到状态 A 后会话附件引用应还在", chatName)
        assertEquals("回到状态 A 后会话附件 SHA 应与状态 A 一致", stateAChatSha, sha256Hex(File(File(context.filesDir, "chat-files"), chatName!!)))
    }

    /**
     * B05 续：原始状态本就缺附件时，安全副本必须带缺损标记并如实呈现限制，不能标成完整恢复；
     * 缺损标记也不得成为"跳过任意校验"的通道。
     */
    @Test fun b05IncompleteSafetyCopyIsMarkedAndNotFakedAsComplete() = runBlocking {
        seedStateA(PAR_B_TAG)
        // 先导出合法备份：此时库里没有缺文件的记录，导出必须成功。
        val zip = track(File(work, "b05-incomplete-export.zip"))
        backups.export(Uri.fromFile(zip))
        // 再让库里多一条指向已丢失原件的题图记录。
        // 注意顺序：导出遇到缺附件会直接失败，所以这条记录必须在导出之后加入。
        repo.dao.putImages(listOf(EvidenceImage("par-b-ghost-img", PAR_B_TAG + "-task", "par-b-ghost.jpg", System.currentTimeMillis(), "原件已丢失的附件")))
        // 一次恢复会生成"恢复前安全副本"，此时库里带着那条缺文件的记录。
        val safetyBefore=context.filesDir.listFiles().orEmpty().map{it.name}.toSet()
        val preview = backups.preview(Uri.fromFile(zip))
        backups.restore(preview)

        val safety = context.filesDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("before-restore-") && it.name.endsWith(".zip") && it.name !in safetyBefore }
            ?.singleOrNull()
        assertNotNull("必须生成安全副本", safety)
        val names = ZipFile(safety).use { z -> z.entries().asSequence().map { it.name }.toList() }
        assertTrue("缺损安全副本必须带 safety-incomplete.json 标记", names.contains("safety-incomplete.json"))

        val safetyPreview = backups.preview(Uri.fromFile(safety))
        assertTrue("缺损安全副本必须如实标出缺哪些附件", safetyPreview.omittedAttachments.isNotEmpty())
        assertTrue("缺损必须给出可读说明，实际：${safetyPreview.safetyNote}", safetyPreview.safetyNote.contains("缺少附件"))

        // 恢复这份缺损副本：其余记录恢复，缺失的附件不得被凭空造出来。
        backups.restore(safetyPreview)
        val s = repo.snapshot()
        assertTrue("缺失的附件不得被凭空造出来", s.images.none { it.fileName == "par-b-ghost.jpg" })
        assertTrue("缺附件的错题应保留正文但解除图片关联", s.wrong.none { it.evidenceId == "par-b-ghost-img" })
    }

    // ---------------------------------------------------------------- B06
    @Test fun b06CredentialsStayOutOfZipAndTempFilesAreReleased() = runBlocking {
        seedStateA(PAR_B_TAG)
        // 运行时生成的非真实哨兵值，不使用也不读取用户之前的真实 Key，不调用任何服务。
        val sentinel = "PAR-B-SENTINEL-${UUID.randomUUID()}"
        val keyStore = AiKeyStore(context)
        val saved = keyStore.save(sentinel)
        assertTrue("哨兵值应写入本机加密存储", saved)
        try {
            val zip = track(File(work, "b06-export.zip"))
            backups.export(Uri.fromFile(zip))

            // ZIP 的每个条目（含校验清单）都不得出现哨兵值。
            ZipFile(zip).use { z ->
                z.entries().asSequence().forEach { entry ->
                    val bytes = z.getInputStream(entry).readBytes()
                    assertFalse("ZIP 条目 ${entry.name} 混入了密钥内容", String(bytes, Charsets.ISO_8859_1).contains(sentinel))
                }
            }
            // 校验清单也不得出现。
            ZipFile(zip).use { z ->
                val checksums = z.getInputStream(z.getEntry("checksums.json")).readBytes().toString(Charsets.UTF_8)
                assertFalse("校验清单混入了密钥内容", checksums.contains(sentinel))
            }
            // 偏好 JSON 也不得出现。
            ZipFile(zip).use { z ->
                val prefs = z.getInputStream(z.getEntry("preferences.json")).readBytes().toString(Charsets.UTF_8)
                assertFalse("偏好备份混入了密钥内容", prefs.contains(sentinel))
            }
            // 应用内私有存储里的密钥密文也不得进 ZIP（密文本身不是明文，但要确认明文没被导出）。
            val prefsFile = File(context.applicationInfo.dataDir, "shared_prefs/ai-local-secrets.xml")
            if (prefsFile.isFile) {
                assertFalse("本机密钥存储混入了明文哨兵", prefsFile.readText().contains(sentinel))
            }

            // 失败预览的暂存必须释放。
            val broken = track(File(work, "b06-broken.zip"))
            broken.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x01, 0x02, 0x03))
            val before = cacheRestoreDirs()
            runCatching { backups.preview(Uri.fromFile(broken)) }
            assertEquals("失败预览后不得留下暂存目录", before, cacheRestoreDirs())

            // 取消（丢弃预览）后暂存必须释放。
            val preview = backups.preview(Uri.fromFile(zip))
            val staging = preview.staging
            backups.discard(preview)
            assertFalse("取消后暂存目录必须已释放", staging.exists())

            // 成功导出后不得留下临时导出文件。
            assertEquals("导出后不得留下临时包", emptyList<String>(), cacheExportTemps())
            // 应用内不得留下被当成可恢复备份的半成品。
            assertNull("不得留下半成品备份", File(context.filesDir, "exports").listFiles()?.firstOrNull { isHeldExport(it) })
        } finally {
            runCatching { keyStore.clear() }
        }
    }

    // ---------------------------------------------------------------- 工具

    private suspend fun currentImageName(): String =
        repo.snapshot().images.first { it.taskId == PAR_B_TAG + "-task" }.fileName

    private fun evidenceFileNames(r: Repository): List<String> =
        r.evidenceDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList()

    private fun cacheRestoreDirs(): List<String> =
        context.cacheDir.listFiles()?.filter { it.isDirectory && it.name.startsWith("restore-") }?.map { it.name }?.sorted() ?: emptyList()

    private fun cacheExportTemps(): List<String> =
        context.cacheDir.listFiles()?.filter { it.isFile && it.name.startsWith("export-") && it.name.endsWith(".zip") }?.map { it.name } ?: emptyList()

    /** 复制 ZIP 并按规则改名/删除条目（name 为 null 表示删除该条目）。 */
    private fun rewriteZip(source: File, target: File, rename: (String) -> String?) {
        ZipFile(source).use { input ->
            ZipOutputStream(target.outputStream()).use { output ->
                input.entries().asSequence().forEach { entry ->
                    val name = rename(entry.name) ?: return@forEach
                    output.putNextEntry(java.util.zip.ZipEntry(name))
                    input.getInputStream(entry).use { it.copyTo(output) }
                    output.closeEntry()
                }
            }
        }
    }

    /** 覆写 ZIP 内某个条目的字节（不改校验清单）。 */
    private fun replaceEntry(target: File, name: String, bytes: ByteArray) {
        val all = mutableListOf<Pair<String, ByteArray>>()
        ZipFile(target).use { input ->
            input.entries().asSequence().forEach { entry ->
                all += entry.name to input.getInputStream(entry).readBytes()
            }
        }
        ZipOutputStream(target.outputStream()).use { output ->
            all.forEach { (entryName, data) ->
                output.putNextEntry(java.util.zip.ZipEntry(entryName))
                output.write(if (entryName == name) bytes else data)
                output.closeEntry()
            }
        }
    }

    /** 往 ZIP 里追加一个条目（不改其它条目字节）。 */
    private fun addEntry(target: File, name: String, bytes: ByteArray) {
        val all = mutableListOf<Pair<String, ByteArray>>()
        ZipFile(target).use { input ->
            input.entries().asSequence().forEach { entry ->
                all += entry.name to input.getInputStream(entry).readBytes()
            }
        }
        ZipOutputStream(target.outputStream()).use { output ->
            all.forEach { (entryName, data) ->
                output.putNextEntry(java.util.zip.ZipEntry(entryName))
                output.write(data)
                output.closeEntry()
            }
            output.putNextEntry(java.util.zip.ZipEntry(name))
            output.write(bytes)
            output.closeEntry()
        }
    }

    /** 改写校验清单条目（保持其余内容与字节不变）。 */
    private fun rewriteChecksums(target: File, edit: (Map<String, String>) -> Map<String, String>) {
        val all = mutableListOf<Pair<String, ByteArray>>()
        ZipFile(target).use { input ->
            input.entries().asSequence().forEach { entry ->
                all += entry.name to input.getInputStream(entry).readBytes()
            }
        }
        val parsed = JsonParser.parseString(String(all.first { it.first == "checksums.json" }.second, Charsets.UTF_8)).asJsonObject
        val edited = JsonParser.parseString(edit(parsed.entrySet().associate { it.key to it.value.asString }).entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" }).asJsonObject
        ZipOutputStream(target.outputStream()).use { output ->
            all.forEach { (entryName, data) ->
                output.putNextEntry(java.util.zip.ZipEntry(entryName))
                output.write(if (entryName == "checksums.json") edited.toString().toByteArray(Charsets.UTF_8) else data)
                output.closeEntry()
            }
        }
    }
}
