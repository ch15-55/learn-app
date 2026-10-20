package cn.yanxu.study

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

/** Explicit two-stage 2.0.3 -> 2.0.4 upgrade, without clearing data between stages. */
class Deep204UpgradeTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val receipt get() = File(app.getExternalFilesDir(null), "deep204-upgrade-seed.json")
    @Before fun owned() {
        assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
    }
    @Test fun seedOn203() = runBlocking(Dispatchers.IO) {
        assertEquals("seed", InstrumentationRegistry.getArguments().getString("upgradeStage"))
        val repo = app.repository
        app.database.clearAllTables(); repo.initialize(false)
        val s = repo.snapshot(); repo.saveProfile(s.profile.copy(onboarded = true), s.goal)
        repo.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
        val task = LearningTask("deep204-upgrade-task", "cs-118", LocalDate.now().toString(), "合成升级记录", 30, note = "升级前的学习笔记")
        repo.dao.putTasks(listOf(task)); repo.saveSession(task, "deep204-upgrade-time", 360)
        val image = File(app.cacheDir, "deep204-upgrade.jpg")
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }; bitmap.recycle()
        repo.attach(task.id, Uri.fromFile(image), "合成题图", false)
        repo.putRecord("book-progress:cs-118", BookProgress("cs-118", locator = "1.2", sectionIndex = 1))
        val chat = repo.newChatSession()
        repo.saveChatSession(chat.copy(messages = listOf(ChatMessage("upgrade-user", ChatMessage.USER, "合成提问"), ChatMessage("upgrade-reply", ChatMessage.ASSISTANT, "合成回答")), draft = "未发送的草稿"))
        assertTrue(AiKeyStore(app).save("deep204-upgrade-synthetic-only"))
        receipt.writeText(repo.gson.toJson(repo.snapshot()))
    }
    @Test fun verifyOn204() = runBlocking(Dispatchers.IO) {
        assertEquals("verify", InstrumentationRegistry.getArguments().getString("upgradeStage"))
        val repo = app.repository
        val old = repo.gson.fromJson(receipt.readText(), StudySnapshot::class.java)
        val current = repo.snapshot()
        assertEquals(old.tasks, current.tasks)
        assertEquals(old.sessions, current.sessions)
        assertEquals(old.images, current.images)
        assertEquals(old.progress("cs-118"), current.progress("cs-118"))
        assertEquals(old.chatSessions(), current.chatSessions())
        current.images.forEach { assertTrue(File(repo.evidenceDir, it.fileName).isFile) }
        val keys = AiKeyStore(app)
        assertTrue(keys.hasKey()); assertTrue(keys.credentialId().isNotBlank())
        keys.clear()
    }
}
