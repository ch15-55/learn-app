package cn.yanxu.study

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyViewModel
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.UnknownHostException
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * 2026-10-27 AI 图片可靠性：真实入口的图片选择 → 发送 → 请求格式 → 结果核对。
 *
 * 传输层是受控替身，**不调用任何外部服务**；请求组装、会话落盘、失败状态与恢复逻辑走产品同一条路径。
 * 用例只碰合成图片与合成会话，不读取或上传用户真实题图。
 */
@RunWith(AndroidJUnit4::class)
class AiImageReliabilityDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val files = mutableListOf<File>()
    private var sessionId = ""

    private fun main(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun waitFor(what: String, timeoutMs: Long = 30_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (cond()) return
            Thread.sleep(50)
        }
        throw AssertionError("等待超时：$what")
    }

    private fun saved() = runBlocking(Dispatchers.IO) { repo.snapshot().chatSession(sessionId)!! }

    /** 合成图：白色 64×64 PNG，内容确定，可安全编码进请求体做格式断言。 */
    private fun syntheticImage(seed: Int = 7): Uri {
        val file = File(app.cacheDir, "aiimg-${UUID.randomUUID()}.png")
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.rgb(seed * 10 % 256, 120, 200))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        files += file
        return Uri.fromFile(file)
    }

    private fun newViewModel(transport: AiTransport): StudyViewModel {
        lateinit var vm: StudyViewModel
        main { vm = StudyViewModel(app) }
        waitFor("ViewModel 就绪") { vm.state.value != null }
        val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
        delegate.set(vm, lazy { DeepSeekService(transport, { "device-image-test-key" }) })
        return vm
    }

    @Before fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = LocalDate.now().toString()), s.goal)
    }

    @After fun tearDown() = runBlocking {
        if (sessionId.isNotBlank()) runCatching { repo.deleteChatSession(sessionId) }
        app.database.clearAllTables()
        files.forEach { it.delete() }
    }

    private fun openSession(vm: StudyViewModel) {
        sessionId = runBlocking { repo.newChatSession().id }
        main { vm.chatSessions.value = listOf(runBlocking { repo.snapshot().chatSession(sessionId)!! }) }
    }

    /** 记录请求体并回一个普通文本回答；替身不产生任何计费调用。 */
    private class Recorder(
        private val content: String = "这是回答",
        private val finish: String = "stop",
        private val offline: Boolean = false
    ) : AiTransport {
        val bodies = ConcurrentLinkedQueue<String>()
        val calls = AtomicInteger()
        override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
            calls.incrementAndGet()
            bodies.add(body.toString(Charsets.UTF_8))
            if (offline) throw UnknownHostException("synthetic offline")
            val escaped = content.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            return AiHttpResponse(
                200,
                """{"choices":[{"message":{"content":"$escaped"},"finish_reason":"$finish"}],"model":"deepseek-flash","usage":{"prompt_tokens":1,"completion_tokens":1}}"""
            )
        }
    }

    private fun userContentBlock(root: com.google.gson.JsonObject): com.google.gson.JsonArray {
        val messages = root.getAsJsonArray("messages")
        val user = messages.map { it.asJsonObject }.single { it["role"].asString == "user" }
        return user.getAsJsonArray("content")
    }

    @Test fun selectedImageTravelsWithTheQuestionAsADataUrl() {
        val recorder = Recorder()
        val vm = newViewModel(recorder)
        openSession(vm)

        main { vm.addChatAttachments(sessionId, listOf(syntheticImage())) }
        waitFor("附件落盘") { sessionId !in vm.chatAttachmentBusy.value }
        assertEquals("一张图必须进入草稿附件", 1, saved().draftAttachments.size)

        var error = ""
        main { vm.sendChat(sessionId, "识别这道题并解释思路", onError = { error = it }) }
        waitFor("回复完成") { saved().messages.lastOrNull()?.status == ChatMessage.DONE }
        assertTrue("发送不应报错：$error", error.isBlank())

        assertEquals("一次发送只应有一个请求", 1, recorder.calls.get())
        val root = JsonParser.parseString(recorder.bodies.first()).asJsonObject
        assertEquals("必须用支持图片的模型", "deepseek-flash", root["model"].asString)
        val blocks = userContentBlock(root)
        assertEquals("文字块 + 图片块", 2, blocks.size())
        assertEquals("text", blocks[0].asJsonObject["type"].asString)
        assertEquals("识别这道题并解释思路", blocks[0].asJsonObject["text"].asString)
        assertEquals("image_url", blocks[1].asJsonObject["type"].asString)
        val url = blocks[1].asJsonObject.getAsJsonObject("image_url")["url"].asString
        assertTrue("图片必须以 base64 data URL 发送：${url.take(40)}", url.startsWith("data:image/jpeg;base64,"))
        assertTrue("data URL 必须带实际内容", url.length > 200)

        val user = saved().messages.first { it.role == ChatMessage.USER }
        assertEquals("图片挂在用户消息上", 1, user.attachments.size)
        val file = File(File(app.filesDir, "chat-files"), user.attachments.first().fileName)
        assertTrue("发送后图片副本仍在本机", file.isFile && file.length() > 0)
        assertEquals("用户消息本身也要留下原问题", "识别这道题并解释思路", user.text)
    }

    @Test fun imageOnlySendStillCarriesADefaultQuestion() {
        val recorder = Recorder()
        val vm = newViewModel(recorder)
        openSession(vm)
        main { vm.addChatAttachments(sessionId, listOf(syntheticImage(3))) }
        waitFor("附件落盘") { sessionId !in vm.chatAttachmentBusy.value }

        var error = ""
        main { vm.sendChat(sessionId, "   ", onError = { error = it }) }
        waitFor("回复完成") { saved().messages.lastOrNull()?.status == ChatMessage.DONE }
        assertTrue("只有图片也应该能发送：$error", error.isBlank())
        val blocks = userContentBlock(JsonParser.parseString(recorder.bodies.first()).asJsonObject)
        assertEquals("仍然要有文字块说明要做什么", "text", blocks[0].asJsonObject["type"].asString)
        assertTrue("默认问题要说明先不要给完整答案", blocks[0].asJsonObject["text"].asString.contains("不要直接给完整答案"))
        assertEquals("图片块仍在", "image_url", blocks[1].asJsonObject["type"].asString)
    }

    @Test fun emptySendIsRejectedBeforeAnyRequest() {
        val recorder = Recorder()
        val vm = newViewModel(recorder)
        openSession(vm)
        var error = ""
        main { vm.sendChat(sessionId, "", onError = { error = it }) }
        waitFor("错误提示") { error.isNotBlank() }
        assertTrue("空输入必须说明下一步：$error", error.contains("先输入问题"))
        assertEquals("空输入不得发出任何请求", 0, recorder.calls.get())
        assertTrue("空输入不得写入任何消息", saved().messages.isEmpty())
    }

    @Test fun doubleTapSendsOnlyOneRequest() {
        val recorder = Recorder()
        val vm = newViewModel(recorder)
        openSession(vm)
        main { vm.addChatAttachments(sessionId, listOf(syntheticImage(5))) }
        waitFor("附件落盘") { sessionId !in vm.chatAttachmentBusy.value }

        var error = ""
        main {
            vm.sendChat(sessionId, "看图", onError = { error = it })
            vm.sendChat(sessionId, "看图", onError = { error = it })
        }
        waitFor("回复完成") { saved().messages.lastOrNull()?.status == ChatMessage.DONE }
        Thread.sleep(800)
        assertEquals("重复点击不得重复计费", 1, recorder.calls.get())
        assertEquals("只插入一条用户消息", 1, saved().messages.count { it.role == ChatMessage.USER })
        assertTrue("第二次点击必须给出说明：$error", error.contains("还在进行中"))
    }

    @Test fun tooManyImagesAreRejectedWithNextStepAndKeepTheRest() {
        val recorder = Recorder()
        val vm = newViewModel(recorder)
        openSession(vm)
        var error = ""
        main { vm.addChatAttachments(sessionId, List(7) { syntheticImage(it + 1) }, onError = { error = it }) }
        waitFor("附件导入结束") { sessionId !in vm.chatAttachmentBusy.value }
        assertEquals("最多保留上限张数", ChatLimits.MAX_ATTACHMENTS, saved().draftAttachments.size)
        assertTrue("超限必须说明下一步：$error", error.contains("张"))
        assertEquals("超限不得发出请求", 0, recorder.calls.get())
    }

    @Test fun networkFailureKeepsTheImageAndShowsARetryableError() {
        val recorder = Recorder(offline = true)
        val vm = newViewModel(recorder)
        openSession(vm)
        main { vm.addChatAttachments(sessionId, listOf(syntheticImage(9))) }
        waitFor("附件落盘") { sessionId !in vm.chatAttachmentBusy.value }
        val attachmentName = saved().draftAttachments.first().fileName

        main { vm.sendChat(sessionId, "看图") }
        waitFor("失败状态") { saved().messages.lastOrNull()?.status == ChatMessage.FAILED }
        val message = saved().messages.last()
        assertTrue("断网提示必须让用户知道可重试：${message.error}", message.error.contains("重试") || message.error.contains("网络"))
        assertEquals("原问题必须留在本机", 1, saved().messages.count { it.role == ChatMessage.USER })
        val file = File(File(app.filesDir, "chat-files"), attachmentName)
        assertTrue("失败后原图副本不能被删掉", file.isFile && file.length() > 0)
    }

    @Test fun truncatedAnswerIsShownAsIncompleteNotAsAFullAnswer() {
        val recorder = Recorder(content = "半截回答", finish = "length")
        val vm = newViewModel(recorder)
        openSession(vm)
        main { vm.sendChat(sessionId, "看图") }
        waitFor("截断状态") { saved().messages.lastOrNull()?.status == ChatMessage.TRUNCATED }
        val message = saved().messages.last()
        assertEquals("截断时保留可展示的部分", "半截回答", message.text)
        assertTrue("截断必须标明不是完整回答：${message.error}", message.error.contains("截断"))
        assertEquals("截断不得记成一次完整生成", "truncated", message.errorKind)
    }

    @Test fun restartingTheAppTurnsAStuckReplyIntoARetryableFailure() {
        val recorder = Recorder()
        val vm = newViewModel(recorder)
        openSession(vm)
        // 模拟进程被杀前留下的“等待中”回复。
        val now = System.currentTimeMillis()
        val user = ChatMessage("m-user", ChatMessage.USER, "看图")
        val stuck = ChatMessage("m-assistant", ChatMessage.ASSISTANT, "", ChatMessage.RUNNING, at = now + 1)
        runBlocking {
            repo.saveChatSession(
                repo.snapshot().chatSession(sessionId)!!.copy(messages = listOf(user, stuck))
            )
        }
        main { vm.refreshChats() }
        waitFor("恢复为可重试失败") {
            saved().messages.lastOrNull()?.status == ChatMessage.FAILED
        }
        val message = saved().messages.last()
        assertTrue("恢复提示必须说明可能已计费：${message.error}", message.error.contains("计费"))
        assertTrue("原问题必须还在，可以手动重试", saved().messages.any { it.role == ChatMessage.USER })
        assertEquals("恢复本身不得自动重新发请求", 0, recorder.calls.get())
    }

    @Test fun anImageQuestionCannotAuthorizeAnyWrite() {
        val recorder = Recorder()
        val vm = newViewModel(recorder)
        openSession(vm)
        main { vm.addChatAttachments(sessionId, listOf(syntheticImage(11))) }
        waitFor("附件落盘") { sessionId !in vm.chatAttachmentBusy.value }
        val before = runBlocking { repo.snapshot().conceptCards().size }
        main { vm.sendChat(sessionId, "识别这张题目") }
        waitFor("回复完成") { saved().messages.lastOrNull()?.status == ChatMessage.DONE }
        val actions = runBlocking { repo.snapshot().aiActions() }
        assertTrue("看图提问不得产生任何操作记录：${actions.map { it.tool }}", actions.isEmpty())
        assertEquals("学习数据不得被改动", before, runBlocking { repo.snapshot().conceptCards().size })
    }

    @Test fun theKeyNeverReachesTheRequestBodyOrTheStoredFaultRecord() {
        val secret = "device-secret-key-must-not-leak"
        val bodies = ConcurrentLinkedQueue<String>()
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                bodies.add(body.toString(Charsets.UTF_8))
                throw UnknownHostException("synthetic offline")
            }
        }
        lateinit var vm: StudyViewModel
        main { vm = StudyViewModel(app) }
        waitFor("ViewModel 就绪") { vm.state.value != null }
        val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
        delegate.set(vm, lazy { DeepSeekService(transport, { secret }) })
        openSession(vm)
        main { vm.sendChat(sessionId, "看图") }
        waitFor("失败状态") { saved().messages.lastOrNull()?.status == ChatMessage.FAILED }
        assertFalse("请求体里不能出现密钥", bodies.any { it.contains(secret) })
        val message = saved().messages.last()
        assertFalse("失败提示里不能出现密钥：${message.error}", message.error.contains(secret))

        // 再走一条会写“最近故障”的真实路径，确认故障报告里也不会混进密钥。
        val bad = File(app.cacheDir, "aiimg-invalid-${UUID.randomUUID()}.txt")
        bad.writeText("not an image")
        files += bad
        main { vm.addChatAttachments(sessionId, listOf(Uri.fromFile(bad))) }
        waitFor("故障记录落盘") { runBlocking { repo.snapshot().record<FaultEntry>("last-fault") } != null }
        val fault = runBlocking { repo.snapshot().record<FaultEntry>("last-fault") }
        assertNotNull("应当留下故障记录", fault)
        assertFalse("故障记录里不能出现密钥：${fault?.message}", fault?.message?.contains(secret) == true)
    }
}
