package cn.yanxu.study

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
import java.io.File
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/**
 * RAI01 / RAI02 的最小真实复验：只跑本轮两条自然指令，不重跑识图与历史场景。
 *
 * - 原始局部否定句必须能改第二张概念卡，第一张原样。
 * - 普通生词修改句（不告诉模型查询上限）必须走“查真实 id → 预览 → 确认 → 读回 → 撤回”。
 *
 * 本轮最多 10 次生成请求（含工具回灌）。没有凭据时整条用例跳过，不使用替身模型。
 */
class RealDeepSeekNegationQueryTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val events = mutableListOf<Map<String, Any?>>()
    private val prefix = "real-ai-neg-20261021"
    private val title = "真实验收缓存概念卡"
    private var key: String? = null
    private val requests = AtomicInteger()
    private lateinit var vm: StudyViewModel
    private lateinit var scenario: ActivityScenario<MainActivity>

    private val transport = object : AiTransport {
        private val actual = UrlConnectionTransport()
        override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
            check(url == "https://api.deepseek.com/chat/completions")
            check(requests.incrementAndGet() <= 10) { "Real re-verification request budget exhausted" }
            val started = System.currentTimeMillis()
            val response = actual.post(url, headers, body, timeoutMs)
            val json = runCatching { JsonParser.parseString(response.body).asJsonObject }.getOrNull()
            events += mapOf("kind" to "https", "at" to started, "elapsedMs" to System.currentTimeMillis() - started,
                "status" to response.code, "model" to json?.get("model")?.asString,
                "usage" to json?.get("usage"), "responseId" to json?.get("id")?.asString)
            saveEvidence()
            return response
        }
    }

    private fun saveEvidence() {
        File(app.getExternalFilesDir(null), "real-deepseek-negation-query.json").writeText(
            GsonBuilder().setPrettyPrinting().create().toJson(mapOf("events" to events, "requests" to requests.get()))
        )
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
                "summary" to it.summary, "detail" to it.detail, "entityIds" to it.entityIds, "reason" to it.reason) })
        saveEvidence()
        assertEquals("Actual model reply failed: ${answer.errorKind}", ChatMessage.DONE, answer.status)
        return records
    }

    private fun card(id: String) = db { repo.snapshot().conceptCards().firstOrNull { it.id == id } }
    private fun meaning() = db { repo.snapshot().vocabEntries().firstOrNull { it.id == "$prefix-vocab" }?.meaning }

    @Test fun localNegationUpdatesNamedCardAndOrdinaryVocabEditPreviews() {
        val args = InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue("Requires explicit paid opt-in", args.getString("realAiAuthorized") == "true")
        DeviceGuard.requireOwnedEmulator()
        val port = args.getString("keyRelayPort")?.toInt() ?: error("Missing memory relay port")
        key = Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5000
            socket.getOutputStream().write((args.getString("keyRelayNonce").orEmpty() + "\n").toByteArray())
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
                repo.putRecord("vocab-book", keep + listOf(VocabEntry("$prefix-vocab", "acceptance-cache", "Synthetic cache example.", "缓存")))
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

                val queried = send(id, "请查询标题为「$title」的概念卡，列出每条真实ID与解释，先不要修改。")
                assertTrue("Model must actually query", queried.any { it.tool == "notes.query" && it.status == AiActionRecord.DONE })

                // RAI01 原始句：模型自己选第二张，App 不得因为“第一条不要动”把整轮判成只读。
                val updated = send(id, "把刚才解释为第二条合成解释的那张概念卡标题改成「$title（已修订）」，第一条不要动。")
                val noteUpdate = updated.firstOrNull { it.tool == "notes.update" } ?: error("Real model did not propose notes.update")
                assertEquals(AiActionRecord.DONE, noteUpdate.status)
                assertTrue(noteUpdate.entityIds.contains("$prefix-c2"))
                assertEquals("$title（已修订）", card("$prefix-c2")?.title)
                assertEquals("第一张必须原样", title, card("$prefix-c1")?.title)
                events += mapOf("kind" to "assertion", "case" to "partial_negation_updates_named_card_only", "pass" to true)

                // RAI02 普通句：不告诉模型查询上限，它应先查真实 id，再提出预览。
                val proposed = send(id, "请把生词 acceptance-cache 的释义改成「高速缓存（验收修订）」，其它内容保持不变。")
                val preview = proposed.firstOrNull { it.tool == "data.update" } ?: error("Real model did not propose data.update")
                assertEquals(AiActionRecord.PREVIEW, preview.status)
                assertEquals("确认前零写入", "缓存", meaning())
                scenario.onActivity { vm.confirmAiAction(preview.id) }
                waitFor("vocab confirmed") { meaning() == "高速缓存（验收修订）" }
                assertEquals(AiActionRecord.DONE, db { repo.snapshot().aiAction(preview.id) }!!.status)
                scenario.onActivity { vm.undoAiAction(preview.id) }
                waitFor("vocab undo") { meaning() == "缓存" }
                events += mapOf("kind" to "assertion", "case" to "ordinary_vocab_edit_preview_confirm_undo", "pass" to true)
            }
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
