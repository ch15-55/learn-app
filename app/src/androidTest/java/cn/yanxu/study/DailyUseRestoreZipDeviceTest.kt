package cn.yanxu.study

import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.RestoreCoordinator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * R1 的真实压缩包边界。协调器用 [CompletableDeferred] 固定先后，预览和恢复调用 [BackupManager]。
 * 文件放在独立目录，避免恢复时删掉模拟器上其他证据。这不是正式包验收。
 */
@RunWith(AndroidJUnit4::class)
class DailyUseRestoreZipDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val taskId = "r1-zip-task"
    private val markerId = "r1-live-marker"
    private lateinit var root: File
    private lateinit var isolated: Context
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private lateinit var backups: BackupManager
    private lateinit var zipA: File
    private lateinit var zipB: File
    private lateinit var liveZip: File
    private lateinit var savedPreferences: String
    private var imageBytes = ""

    private class IsolatedDirs(base: Context, private val root: File) : ContextWrapper(base) {
        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
        override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
        override fun getDataDir(): File = root.apply { mkdirs() }
    }

    private fun stages(): List<File> =
        isolated.cacheDir.listFiles()?.filter { it.isDirectory && it.name.startsWith("restore-") }.orEmpty()

    private fun titleOf(preview: RestorePreview): String =
        preview.bundle.data.tasks.first { it.id == taskId }.title

    private suspend fun reloadLive() {
        backups.restore(backups.preview(Uri.fromFile(liveZip)))
        assertEquals("原库标记", repo.dao.tasks().first { it.id == markerId }.title)
    }

    @Before fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        savedPreferences = app.repository.exportPreferences()
        root = File(app.cacheDir, "daily-use-r1-${System.nanoTime()}").apply { mkdirs() }
        isolated = IsolatedDirs(app, root)
        db = Room.inMemoryDatabaseBuilder(isolated, StudyDatabase::class.java).build()
        repo = Repository(isolated, db)
        repo.initialize(false)
        backups = BackupManager(repo)
        val day = LocalDate.now().toString()
        val seeded = repo.snapshot()
        repo.saveProfile(seeded.profile.copy(onboarded = true, startDate = day), seeded.goal)
        repo.dao.putTasks(listOf(LearningTask(taskId, "math-008", day, "边界A", 40, "基础", status = "已完成")))
        val jpeg = writeSyntheticJpeg(File(isolated.cacheDir, "a.jpg"), seed = 4)
        val extra = writeSyntheticJpeg(File(isolated.cacheDir, "a-extra.jpg"), seed = 9)
        repo.attach(taskId, Uri.fromFile(jpeg), "边界A题图", false)
        val extraId = repo.attach(taskId, Uri.fromFile(extra), "边界A额外题图", false)
        writeSyntheticPdf(File(isolated.cacheDir, "a.pdf"), "边界A PDF")
        repo.importPdf(Uri.fromFile(File(isolated.cacheDir, "a.pdf")), "边界A PDF")
        repo.dao.putAttempts(listOf(PracticeAttempt("r1-attempt", taskId, "math-008", day, 61, 1, "基础", "卷A记号")))
        zipA = File(isolated.cacheDir, "a.zip")
        backups.export(Uri.fromFile(zipA), recordExport = false)
        val extraImage = repo.snapshot().images.first { it.id == extraId }
        repo.removeImage(extraImage)
        repo.dao.putTasks(listOf(LearningTask(taskId, "math-008", day, "边界B", 25, "基础", status = "已完成")))
        repo.dao.deleteAttempt("r1-attempt")
        repo.dao.putAttempts(listOf(PracticeAttempt("r1-attempt-b", taskId, "math-008", day, 62, 1, "基础", "卷B记号")))
        zipB = File(isolated.cacheDir, "b.zip")
        backups.export(Uri.fromFile(zipB), recordExport = false)
        assertTrue("A 应比后选的 B 更大", zipA.length() > zipB.length())
        repo.dao.putTasks(listOf(LearningTask(markerId, "math-008", day, "原库标记", 15, "复习")))
        val liveImage = repo.snapshot().images.single { it.taskId == taskId }
        imageBytes = sha256Hex(File(repo.evidenceDir, liveImage.fileName))
        liveZip = File(isolated.cacheDir, "live.zip")
        backups.export(Uri.fromFile(liveZip), recordExport = false)
        assertTrue(stages().isEmpty())
    }

    @After fun tearDown() {
        runCatching { db.close() }
        runCatching { root.deleteRecursively() }
        runBlocking { runCatching { app.repository.restorePreferences(savedPreferences) } }
    }

    @Test(timeout = 180000) fun laterZipWinsAndLateStageIsDiscarded() = runBlocking {
        val discarded = mutableListOf<String>()
        val coord = RestoreCoordinator<RestorePreview> { preview ->
            discarded += preview.staging.absolutePath
            backups.discard(preview)
        }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val first = launch {
            coord.select {
                started.complete(Unit)
                gate.await()
                backups.preview(Uri.fromFile(zipA))
            }
        }
        started.await()
        coord.select { backups.preview(Uri.fromFile(zipB)) }
        val selected = coord.preview.value
        assertNotNull(selected)
        assertEquals("边界B", titleOf(selected!!))
        assertEquals(1, selected.bundle.data.images.size)
        gate.complete(Unit)
        first.join()
        assertEquals(selected.staging.absolutePath, coord.preview.value?.staging?.absolutePath)
        assertEquals("边界B", titleOf(coord.preview.value!!))
        assertEquals(listOf(selected.staging.name), stages().map { it.name })
        assertTrue(discarded.isNotEmpty())
        discarded.forEach { path ->
            assertNotEquals(selected.staging.absolutePath, path)
            assertFalse(File(path).exists())
        }
        assertEquals("原库标记", repo.dao.tasks().first { it.id == markerId }.title)
    }

    @Test(timeout = 180000) fun cancelledPreviewDoesNotReopen() = runBlocking {
        val coord = RestoreCoordinator<RestorePreview> { backups.discard(it) }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val first = launch {
            coord.select {
                started.complete(Unit)
                gate.await()
                backups.preview(Uri.fromFile(zipA))
            }
        }
        started.await()
        val decision = coord.cancel()
        assertTrue(decision is RestoreCoordinator.Cancel.Closed)
        gate.complete(Unit)
        first.join()
        assertEquals(RestoreCoordinator.Phase.IDLE, coord.phase.value)
        assertNull(coord.preview.value)
        assertTrue(stages().isEmpty())
        var restores = 0
        val confirm = coord.confirm { restores += 1; backups.restore(it) }
        assertTrue(confirm is RestoreCoordinator.Confirm.Ignored)
        assertEquals(0, restores)
        assertEquals("原库标记", repo.dao.tasks().first { it.id == markerId }.title)
    }

    @Test(timeout = 180000) fun restoringKeepsStageWhenCancelledOrPreviewedAgain() = runBlocking {
        reloadLive()
        val coord = RestoreCoordinator<RestorePreview> { backups.discard(it) }
        coord.select { backups.preview(Uri.fromFile(zipA)) }
        val claimed = coord.preview.value!!
        assertEquals("边界A", titleOf(claimed))
        val hold = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<File>()
        var restores = 0
        val running = launch {
            val outcome = coord.confirm { preview ->
                entered.complete(preview.staging)
                hold.await()
                backups.restore(preview)
                restores += 1
            }
            assertTrue(outcome is RestoreCoordinator.Confirm.Done)
        }
        val stage = entered.await()
        assertTrue(stage.isDirectory)
        assertTrue(coord.cancel() is RestoreCoordinator.Cancel.Blocked)
        assertTrue(coord.cancel() is RestoreCoordinator.Cancel.Blocked)
        assertTrue(stage.isDirectory)
        val second = coord.confirm { error("第二次确认不能启动恢复") }
        assertTrue(second is RestoreCoordinator.Confirm.Ignored)
        coord.select { backups.preview(Uri.fromFile(zipB)) }
        assertTrue(stage.isDirectory)
        assertEquals(listOf(stage.name), stages().map { it.name })
        assertEquals(RestoreCoordinator.Phase.RESTORING, coord.phase.value)
        hold.complete(Unit)
        running.join()
        assertEquals(1, restores)
        assertEquals("边界A", repo.dao.tasks().first { it.id == taskId }.title)
        assertFalse(repo.dao.tasks().any { it.id == markerId })
        assertTrue(stages().isEmpty())
        val image = repo.snapshot().images.first { it.taskId == taskId }
        val bitmap = BitmapFactory.decodeFile(File(repo.evidenceDir, image.fileName).absolutePath)
        assertNotNull(bitmap)
        assertTrue(bitmap.width > 0)
        bitmap.recycle()
        val pdf = repo.snapshot().pdfMaterials().first()
        assertEquals(1, pdfPageCount(File(File(isolated.filesDir, "pdf-materials"), pdf.fileName)))
    }

    @Test(timeout = 180000) fun failedRestoreKeepsOriginalFilesAndAllowsReselect() = runBlocking {
        reloadLive()
        val beforeTasks = repo.dao.tasks().map { it.id to it.title }.sortedBy { it.first }
        val beforeImage = imageBytes
        val coord = RestoreCoordinator<RestorePreview> { backups.discard(it) }
        coord.select { backups.preview(Uri.fromFile(zipA)) }
        val stage = coord.preview.value!!.staging
        val evidence = File(stage, "evidence").listFiles()?.firstOrNull { it.isFile }
        assertNotNull(evidence)
        assertTrue(evidence!!.delete())
        val outcome = coord.confirm { backups.restore(it) }
        assertTrue(outcome is RestoreCoordinator.Confirm.Failed)
        assertEquals(beforeTasks, repo.dao.tasks().map { it.id to it.title }.sortedBy { it.first })
        val liveImage = repo.snapshot().images.single { it.taskId == taskId }
        val liveFile = File(repo.evidenceDir, liveImage.fileName)
        assertTrue(liveFile.isFile)
        assertEquals(beforeImage, sha256Hex(liveFile))
        assertTrue(stages().isEmpty())
        assertEquals(RestoreCoordinator.Phase.IDLE, coord.phase.value)
        coord.select { backups.preview(Uri.fromFile(zipB)) }
        val again = coord.confirm { backups.restore(it) }
        assertTrue(again is RestoreCoordinator.Confirm.Done)
        assertEquals("卷B记号", repo.snapshot().attempts.first { it.id == "r1-attempt-b" }.comment)
        assertEquals("边界B", repo.dao.tasks().first { it.id == taskId }.title)
        assertFalse(repo.dao.tasks().any { it.id == markerId })
        val restored = repo.snapshot().images.single { it.taskId == taskId }
        val bitmap = BitmapFactory.decodeFile(File(repo.evidenceDir, restored.fileName).absolutePath)
        assertNotNull(bitmap)
        bitmap.recycle()
        assertTrue(stages().isEmpty())
    }
}
