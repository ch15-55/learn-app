package cn.yanxu.study

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.AiChatScreen
import cn.yanxu.study.ui.StudyViewModel
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

/** 合成图和假传输；点击实际聊天界面，未请求真实服务或系统图片选择器。 */
@RunWith(AndroidJUnit4::class)
class AiImageConsentDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val sourceFiles = mutableListOf<File>()
    private var owned = false
    private var sessionId = ""
    private fun snapshot() = runBlocking(Dispatchers.IO) { repo.snapshot() }
    private fun main(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    @Before fun setUp() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        owned = true
        app.database.clearAllTables()
        repo.initialize(false)
        val state = repo.snapshot()
        repo.saveProfile(state.profile.copy(onboarded = true), state.goal)
    }

    @After fun tearDown() = runBlocking(Dispatchers.IO) {
        if (owned) {
            if (sessionId.isNotBlank()) runCatching { repo.deleteChatSession(sessionId) }
            app.database.clearAllTables()
            sourceFiles.forEach { it.delete() }
        }
    }

    private fun image(seed: Int): Uri {
        val file = File(app.cacheDir, "consent-${UUID.randomUUID()}.png")
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.rgb(seed * 50, 120, 160))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        sourceFiles += file
        return Uri.fromFile(file)
    }

    @Test fun cancelPreservesImagesAndQuestionThenConfirmSendsExactlyOnce() {
        val requests = ConcurrentLinkedQueue<String>()
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                requests.add(body.toString(Charsets.UTF_8))
                return AiHttpResponse(200, """{"choices":[{"message":{"content":"合成回答"},"finish_reason":"stop"}],"model":"deepseek-flash"}""")
            }
        }
        val question = "识别图片里的文字"
        val session = runBlocking(Dispatchers.IO) {
            val created = repo.newChatSession()
            sessionId = created.id
            val attachments = listOf(repo.prepareChatAttachment(image(1)), repo.prepareChatAttachment(image(2)))
            created.copy(draft = question, draftAttachments = attachments).also { repo.saveChatSession(it) }
        }
        lateinit var vm: StudyViewModel
        main { vm = StudyViewModel(app) }
        rule.waitUntil(30000) { vm.state.value != null }
        main {
            val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
            delegate.set(vm, lazy { DeepSeekService(transport, { "synthetic-consent-test-key" }) })
            vm.chatSessions.value = listOf(session)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent { MaterialTheme { AiChatScreen(vm, initialSessionId = session.id, onBack = {}, onOpenSettings = {}) } }
            }
            rule.waitUntil(30000) { rule.onAllNodesWithContentDescription("发送").fetchSemanticsNodes().isNotEmpty() }
            rule.waitUntil(30000) { rule.onAllNodes(hasSetTextAction() and hasText(question)).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithContentDescription("发送").performClick()
            rule.onNodeWithText("发送图片前确认").assertExists()
            rule.onNodeWithText("2 张图片和问题发送给 DeepSeek，可能产生费用", substring = true).assertExists()
            assertEquals("确认前不能发起请求", 0, requests.size)
            rule.onNodeWithText("取消").performClick()
            rule.onNodeWithText("发送图片前确认").assertDoesNotExist()
            assertEquals("取消不能发起请求", 0, requests.size)
            val draft = snapshot().chatSession(session.id)!!
            assertEquals("取消后保留问题", question, draft.draft)
            assertEquals("取消后保留两张图片", 2, draft.draftAttachments.size)
            assertTrue("取消后没有产生消息", draft.messages.isEmpty())
            rule.onNode(hasSetTextAction() and hasText(question)).assertExists()

            rule.onNodeWithContentDescription("发送").performClick()
            rule.onNodeWithText("发送图片前确认").assertExists()
            rule.onNodeWithText("发送", useUnmergedTree = true).performClick()
            rule.waitUntil(30000) { requests.isNotEmpty() }
            rule.waitUntil(30000) { snapshot().chatSession(session.id)?.messages?.lastOrNull()?.status == ChatMessage.DONE }
            assertEquals("一次确认只发起一次请求", 1, requests.size)
            val root = JsonParser.parseString(requests.single()).asJsonObject
            assertEquals("deepseek-flash", root["model"].asString)
            val user = root.getAsJsonArray("messages").map { it.asJsonObject }.last { it["role"].asString == "user" }
            val blocks = user.getAsJsonArray("content")
            assertEquals("文字和两张图片", 3, blocks.size())
            assertEquals(question, blocks[0].asJsonObject["text"].asString)
            assertEquals(2, blocks.count { it.asJsonObject["type"].asString == "image_url" })
            assertTrue(blocks[1].asJsonObject.getAsJsonObject("image_url")["url"].asString.startsWith("data:image/jpeg;base64,"))
            assertEquals(2, snapshot().chatSession(session.id)!!.messages.first { it.role == ChatMessage.USER }.attachments.size)
        }
    }
}
