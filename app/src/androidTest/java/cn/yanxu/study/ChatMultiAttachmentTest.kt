package cn.yanxu.study

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID

/** Only synthetic sessions/files on this run's explicitly owned emulator. No API calls. */
class ChatMultiAttachmentTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val store = ViewModelStore()
    private lateinit var vm: StudyViewModel
    private lateinit var sessionId: String
    private val files = mutableListOf<File>()
    private fun main(action: () -> Unit) = instrumentation.runOnMainSync(action)
    private fun await(check: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!check() && System.currentTimeMillis() < end) Thread.sleep(30)
        assertTrue("Expected attachment state not reached", check())
    }
    private fun saved() = runBlocking(Dispatchers.IO) { app.repository.snapshot().chatSession(sessionId)!! }
    private fun image(): Uri {
        val file = File(app.cacheDir, "multi-image-${UUID.randomUUID()}.png")
        val bitmap = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        files += file
        return Uri.fromFile(file)
    }
    private fun add(uris: List<Uri>, error: (String) -> Unit = {}) {
        main { vm.addChatAttachments(sessionId, uris, error) }
        await { sessionId !in vm.chatAttachmentBusy.value }
    }

    @Before fun setup() {
        val expected = InstrumentationRegistry.getArguments().getString("ownedAvd")
        assertEquals("A dedicated test emulator is required", "yanxu-chat-multiselect", expected)
        DeviceGuard.requireOwnedEmulator()
        main {
            vm = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[StudyViewModel::class.java]
        }
        await { vm.state.value != null && !vm.busy.value }
        sessionId = runBlocking(Dispatchers.IO) { app.repository.newChatSession().id }
        main { vm.refreshChats() }
        await { vm.chatSessions.value.any { it.id == sessionId } }
    }

    @After fun cleanup() {
        if (::sessionId.isInitialized) runBlocking(Dispatchers.IO) { app.repository.deleteChatSession(sessionId) }
        main { store.clear() }
        files.forEach { it.delete() }
    }

    @Test fun systemPickerReturnsAllSelectedImages() {
        val uris = List(6) { image() }
        val clip = ClipData.newRawUri("images", uris.first())
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        val picker = ActivityResultContracts.PickMultipleVisualMedia(ChatLimits.MAX_ATTACHMENTS)
        val intent = picker.createIntent(app, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        if (intent.action == MediaStore.ACTION_PICK_IMAGES) {
            assertEquals(6, intent.getIntExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, 0))
        } else {
            assertTrue(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        }
        val result = picker.parseResult(Activity.RESULT_OK, Intent().apply { clipData = clip })
        assertEquals(uris, result)
        assertEquals(6, ChatLimits.MAX_SEND_IMAGES)
    }

    @Test fun sixImagesPersistWithoutLosingNewDraftAndSendingWaitsForImport() {
        val uris = List(6) { image() }
        var sendError = ""
        main {
            vm.addChatAttachments(sessionId, uris)
            vm.saveChatDraft(sessionId, "下一条问题，保留文字")
            vm.sendChat(sessionId, "不能提前发送", onError = { sendError = it })
        }
        await { sessionId !in vm.chatAttachmentBusy.value }
        await { saved().draft == "下一条问题，保留文字" }
        val session = saved()
        assertEquals(6, session.draftAttachments.size)
        assertTrue(session.draftAttachments.all { File(File(app.filesDir, "chat-files"), it.fileName).isFile })
        assertTrue(sendError.contains("图片正在添加"))
        assertTrue(session.messages.isEmpty())
        main { vm.refreshChats() }
        await { vm.chatSessions.value.first { it.id == sessionId }.draftAttachments.size == 6 }
    }

    @Test fun invalidImageDoesNotDiscardValidSelectionsOrDraft() {
        val bad = File(app.cacheDir, "multi-invalid-${UUID.randomUUID()}.txt")
        bad.writeText("not an image")
        files += bad
        var error = ""
        add(listOf(image(), Uri.fromFile(bad), image())) { error = it }
        assertEquals(2, saved().draftAttachments.size)
        assertTrue(error.contains("已添加 2 张"))
    }

    @Test fun appendDeduplicateCapRemoveAndAddAgain() {
        val first = image()
        add(listOf(first, first))
        assertEquals(1, saved().draftAttachments.size)
        var error = ""
        add(List(7) { image() }) { error = it }
        assertEquals(6, saved().draftAttachments.size)
        assertTrue(error.contains("2 张未添加"))
        val removed = saved().draftAttachments.first().id
        main { vm.removeChatAttachment(sessionId, removed) }
        await { saved().draftAttachments.size == 5 }
        add(listOf(image()))
        assertEquals(6, saved().draftAttachments.size)
        assertTrue(saved().draftAttachments.none { it.id == removed })
    }
}
