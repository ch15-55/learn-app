package cn.yanxu.study

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * §4：ZIP 边界。设计承诺是“缺附件时明确拒绝，不静默丢资料”，
 * 所以导出必须抛错而不是少写一个条目；损坏包必须给出可读失败而不是把原库弄坏。
 */
@RunWith(AndroidJUnit4::class)
class BackupEdgeCasesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private lateinit var backups: BackupManager
    private lateinit var dir: File

    @Before fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        context.deleteDatabase("backup-edge.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "backup-edge.db").build()
        repo = Repository(context, db)
        backups = BackupManager(repo)
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = LocalDate.now().toString()), s.goal)
        dir = File(context.cacheDir, "backup-edge").apply { mkdirs() }
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("backup-edge.db")
    }

    @Test fun missingAttachmentStopsTheExport() = runBlocking {
        val now = System.currentTimeMillis()
        repo.dao.putTasks(listOf(LearningTask("edge-t", "math-008", LocalDate.now().toString(), "边界", 30, "理解")))
        // 记录里有一张照片，但文件不存在——这是“库和文件不同步”的真实情况。
        repo.dao.putImages(listOf(EvidenceImage("edge-img", "edge-t", "missing-photo.jpg", now, "缺文件")))
        val out = File(dir, "missing.zip")
        val error = runCatching { backups.export(Uri.fromFile(out)) }.exceptionOrNull()
        assertNotNull("缺附件时不能静默导出成功", error)
        val message = generateSequence(error) { it.cause }.mapNotNull { it.message }.joinToString(" | ")
        assertTrue("应明确说明附件丢失，实际：$message", message.contains("附件丢失") || message.contains("missing-photo.jpg"))
        assertFalse("失败时不应留下半个包被当成备份", out.exists() && out.length() > 0 && message.isBlank())
    }

    @Test fun corruptArchiveIsRejectedWithoutTouchingTheLibrary() = runBlocking {
        val before = repo.snapshot()
        val bad = File(dir, "corrupt.zip")
        bad.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x01, 0x02, 0x03))
        val error = runCatching { backups.preview(Uri.fromFile(bad)) }.exceptionOrNull()
        assertNotNull("损坏包必须报错，不能当成空备份", error)
        val after = repo.snapshot()
        assertEquals("失败的预览不应改动任务", before.tasks.map { it.id }.toSet(), after.tasks.map { it.id }.toSet())
        assertEquals("失败的预览不应改动版本记录", before.versions.size, after.versions.size)
    }
}
