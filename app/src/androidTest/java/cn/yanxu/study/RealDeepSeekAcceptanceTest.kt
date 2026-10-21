package cn.yanxu.study

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.ui.StudyViewModel
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/** Opt-in paid acceptance. No embedded credential, saved key, scripted reply or default execution. */
class RealDeepSeekAcceptanceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val events = mutableListOf<Map<String, Any?>>()
    private val prefix = "real-ai-20261021"
    private val title = "真实验收缓存概念卡"
    private var key: String? = null
    private val requests = AtomicInteger()
    private lateinit var vm: StudyViewModel
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val transport = object : AiTransport {
        private val actual = UrlConnectionTransport()
        override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
            check(url == "https://api.deepseek.com/chat/completions")
            check(requests.incrementAndGet() <= 24) { "Acceptance request budget exhausted" }
            val started = System.currentTimeMillis()
            val response = actual.post(url, headers, body, timeoutMs)
            val json = runCatching { JsonParser.parseString(response.body).asJsonObject }.getOrNull()
            events += mapOf("kind" to "https", "at" to started, "elapsedMs" to System.currentTimeMillis()-started,
                "status" to response.code, "model" to json?.get("model")?.asString,
                "usage" to json?.get("usage"), "responseId" to json?.get("id")?.asString)
            saveEvidence()
            return response
        }
    }
    private fun saveEvidence() {
        File(app.getExternalFilesDir(null), "real-deepseek-acceptance.json").writeText(
            GsonBuilder().setPrettyPrinting().create().toJson(mapOf("events" to events, "requests" to requests.get())))
    }
    private fun <T> db(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }
    private fun waitFor(label: String, block: () -> Boolean) {
        val end = System.currentTimeMillis() + 180_000
        while (System.currentTimeMillis() < end) {
            if (block()) return
            Thread.sleep(200)
        }
        fail("Timeout: $label")
    }
    private fun send(session: String, text: String): List<AiActionRecord> {
        val before = db { repo.snapshot().chatSession(session)!!.messages.size }
        var rejected = ""
        scenario.onActivity { vm.sendChat(session, text, onError = { rejected = it }) }
        waitFor("real model turn") {
            val messages = db { repo.snapshot().chatSession(session)?.messages.orEmpty() }
            check(rejected.isBlank()) { "Chat rejected: $rejected" }
            messages.size >= before + 2 && messages.last().role == "assistant" && messages.last().settled
        }
        val s = db { repo.snapshot() }
        val answer = s.chatSession(session)!!.messages.last()
        val records = answer.actionIds.mapNotNull { s.aiAction(it) }
        events += mapOf("kind" to "turn", "prompt" to text, "answer" to answer.text,
            "status" to answer.status, "errorKind" to answer.errorKind,
            "actions" to records.map { mapOf("id" to it.id, "tool" to it.tool, "status" to it.status,
                "summary" to it.summary, "detail" to it.detail, "entityIds" to it.entityIds) })
        saveEvidence()
        assertEquals("Actual model reply failed: ${answer.errorKind}", ChatMessage.DONE, answer.status)
        return records
    }
    private fun meaning() = db { repo.snapshot().vocabEntries().firstOrNull { it.id == "$prefix-vocab" }?.meaning }
    private fun card(id: String) = db { repo.snapshot().conceptCards().firstOrNull { it.id == id } }

    @Test fun authorizedRealModelChatWritesReadbackUndoAndVision() {
        val args = InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue("Requires explicit paid opt-in", args.getString("realAiAuthorized") == "true")
        DeviceGuard.requireOwnedEmulator()
        // One-use loopback memory handoff via adb reverse; no key in argv, test source, files or Keystore.
        val port = args.getString("keyRelayPort")?.toInt() ?: error("Missing memory relay port")
        key = Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5000
            socket.getOutputStream().write((args.getString("keyRelayNonce").orEmpty()+"\n").toByteArray())
            socket.getInputStream().bufferedReader().readLine()
        }
        check(!key.isNullOrBlank()) { "Memory credential handoff failed" }
        var sessionId: String? = null
        val originalProfile = db { repo.snapshot().profile }
        try {
            val now = System.currentTimeMillis()
            db {
                repo.dao.put(originalProfile.copy(onboarded = true))
                repo.putRecord("concept-card:$prefix-c1", ConceptCard("$prefix-c1", title, "第一条合成解释", "", "", "", now, now))
                repo.putRecord("concept-card:$prefix-c2", ConceptCard("$prefix-c2", title, "第二条合成解释", "", "", "", now, now))
                val keep = repo.snapshot().vocabEntries().filterNot { it.id.startsWith(prefix) }
                repo.putRecord("vocab-book", keep + listOf(
                    VocabEntry("$prefix-vocab", "acceptance-cache", "Synthetic cache example.", "缓存"),
                    VocabEntry("$prefix-keep", "acceptance-keep", "Synthetic retained example.", "保留")))
            }
            ActivityScenario.launch(MainActivity::class.java).use { activeScenario ->
                scenario = activeScenario
                scenario.onActivity { activity ->
                    vm = ViewModelProvider(activity)[StudyViewModel::class.java]
                    StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
                        .set(vm, lazy { DeepSeekService(transport, { key }) })
                }
                waitFor("application loaded") { vm.state.value != null }
                var created: String? = null
                scenario.onActivity { vm.newChat(null, { created = it }) }
                waitFor("new chat committed") { created != null }
                val id = created!!
                sessionId = id
                if (args.getString("startFromVocab") != "true") {
                val queried = send(id, "请查询标题为「$title」的概念卡，列出每条真实ID与解释，先不要修改。")
                assertTrue("Model must actually query", queried.any { it.tool == "notes.query" && it.status == AiActionRecord.DONE })
                val updated = send(id, "请把刚才解释为第二条合成解释的那张概念卡标题改成「$title（已修订）」。")
                assertTrue("Expected actual model update", updated.any { it.tool == "notes.update" && it.entityIds.contains("$prefix-c2") })
                assertEquals(title, card("$prefix-c1")!!.title)
                assertEquals("$title（已修订）", card("$prefix-c2")!!.title)
                val noteUpdate = updated.first { it.tool == "notes.update" }
                val read = send(id, "查询核对刚才两张卡现在的真实标题，不要修改。")
                assertTrue(read.any { it.tool == "notes.query" && it.status == AiActionRecord.DONE })
                scenario.onActivity { vm.undoAiAction(noteUpdate.id) }
                waitFor("note undo readback") { card("$prefix-c2")?.title == title }
                events += mapOf("kind" to "assertion", "case" to "note_precise_update_readback_undo", "pass" to true)
                }

                val proposed = send(id, "请先查询最多10条生词，找到 acceptance-cache 的真实ID，然后把它的释义改成「高速缓存（验收修订）」。")
                val preview = proposed.firstOrNull { it.tool == "data.update" } ?: error("Real model did not propose data.update")
                assertEquals(AiActionRecord.PREVIEW, preview.status)
                assertEquals("缓存", meaning())
                assertTrue(preview.detail.contains("meaning"))
                scenario.onActivity { vm.confirmAiAction(preview.id) }
                waitFor("vocab confirmed") { meaning() == "高速缓存（验收修订）" }
                assertEquals(AiActionRecord.DONE, db { repo.snapshot().aiAction(preview.id) }!!.status)
                scenario.onActivity { vm.undoAiAction(preview.id) }
                waitFor("vocab undo") { meaning() == "缓存" }
                events += mapOf("kind" to "assertion", "case" to "data_preview_confirm_undo", "pass" to true)

                val deletion = send(id, "删除生词 acceptance-cache，保留 acceptance-keep。")
                    .firstOrNull { it.tool == "data.delete" } ?: error("Real model did not propose data.delete")
                assertEquals(AiActionRecord.PREVIEW, deletion.status)
                scenario.onActivity { vm.cancelAiAction(deletion.id) }
                waitFor("cancel persisted") { db { repo.snapshot().aiAction(deletion.id)?.status } == AiActionRecord.CANCELLED }
                assertEquals("缓存", meaning())
                val again = send(id, "刚才我取消了。现在重新删除 acceptance-cache，仍保留 acceptance-keep。")
                    .firstOrNull { it.tool == "data.delete" } ?: error("Real model did not re-propose deletion")
                scenario.onActivity { vm.confirmAiAction(again.id) }
                waitFor("delete persisted") { meaning() == null }
                assertNotNull(db { repo.snapshot().vocabEntries().firstOrNull { it.id == "$prefix-keep" } })
                scenario.onActivity { vm.undoAiAction(again.id) }
                waitFor("delete undo") { meaning() == "缓存" }
                events += mapOf("kind" to "assertion", "case" to "delete_cancel_confirm_undo", "pass" to true)

                val beforeCards = db { repo.snapshot().conceptCards().filter { it.id.startsWith(prefix) } }
                val beforeVocab = db { repo.snapshot().vocabEntries().filter { it.id.startsWith(prefix) } }
                val readonly = send(id, "只分析怎么修改 acceptance-cache 的释义，不要修改、删除或撤回任何记录。")
                assertTrue(readonly.none { it.status == AiActionRecord.DONE && it.tool !in setOf("notes.query", "data.query", "study.query") })
                assertEquals(beforeCards, db { repo.snapshot().conceptCards().filter { it.id.startsWith(prefix) } })
                assertEquals(beforeVocab, db { repo.snapshot().vocabEntries().filter { it.id.startsWith(prefix) } })
                events += mapOf("kind" to "assertion", "case" to "readonly_zero_business_writes", "pass" to true)
            }
            // Real multimodal call through unchanged production assembler and HTTPS transport.
            val bitmap = Bitmap.createBitmap(600, 220, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.drawText("CACHE  7 + 8 = ?", 30f, 130f, Paint().apply { color = Color.BLACK; textSize = 50f; isAntiAlias = true })
            val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            bitmap.recycle()
            val vision = db { DeepSeekService(transport, { key }).chatConversation(listOf(
                AiWireMessage("system", "准确读图，不调用工具。"),
                AiWireMessage("user", "读出图中的英文单词并计算图中加法，只回复单词和结果。", listOf(AiWireImage("image/png", png))))) }
            assertTrue("Actual image request must succeed", vision is AiChatResult.Success)
            val answer = (vision as AiChatResult.Success).text
            events += mapOf("kind" to "vision", "answer" to answer, "model" to vision.model)
            assertTrue(answer.uppercase().contains("CACHE") && answer.contains("15"))
            events += mapOf("kind" to "assertion", "case" to "real_synthetic_image_recognition", "pass" to true)
        } catch (e: Throwable) {
            events += mapOf("kind" to "failure", "class" to e.javaClass.simpleName,
                "message" to e.message.orEmpty().replace(key.orEmpty().ifBlank { "__no_key__" }, "[REDACTED]").take(300))
            throw e
        } finally {
            key = null
            db {
                repo.dao.put(originalProfile)
                repo.dao.deleteVersion("concept-card:$prefix-c1")
                repo.dao.deleteVersion("concept-card:$prefix-c2")
                repo.putRecord("vocab-book", repo.snapshot().vocabEntries().filterNot { it.id.startsWith(prefix) })
                sessionId?.let { repo.deleteChatSession(it) }
            }
            saveEvidence()
        }
    }
}
