package cn.yanxu.study

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyViewModel
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * A01：真实聊天入口的“查→改→读回→撤回”。
 * 传输层是受控替身，但模型请求、工具执行、下一轮上下文和结果卡走的是产品同一条路径。
 */
@RunWith(AndroidJUnit4::class)
class AiChatLoopDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val today: LocalDate = LocalDate.now()

    @Before fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        repo.initialize(false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = today.toString()), s.goal)
        val now = System.currentTimeMillis()
        repo.putRecord("concept-card:card-l", ConceptCard("card-l", "Cache 直接映射", "行号取模", nodeId = "cs-101", createdAt = now, updatedAt = now))
        repo.dao.putTasks(listOf(LearningTask("t-note", "math-008", today.toString(), "数列极限", 30, "理解")))
    }

    @After fun tearDown() = runBlocking { app.database.clearAllTables() }

    private fun main(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun waitFor(timeoutMs: Long = 30000, what: String = "条件", cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (cond()) return
            Thread.sleep(50)
        }
        fail("等待超时：$what")
    }

    private fun block(json: String) = "```yanxu-action\n$json\n```"

    @Test fun queryResultFeedsTheNextCallAndBothOperationsAreVisible() {
        val requests = ConcurrentLinkedQueue<String>()
        val calls = AtomicInteger()
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                val text = body.toString(Charsets.UTF_8)
                requests.add(text)
                val n = calls.incrementAndGet()
                val content = when (n) {
                    1 -> "我先查一下叫 Cache 的笔记。\n" + block("""{"tool":"notes.query","requestId":"q1","args":{"query":"Cache"}}""")
                    2 -> "找到唯一一张，接下来改标题。\n" + block("""{"tool":"notes.update","requestId":"u1","args":{"id":"card-l","title":"Cache 映射（已更正）"}}""")
                    else -> "已经改好；这张卡可以撤回。"
                }
                val escaped = content.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                return AiHttpResponse(200, """{"choices":[{"message":{"content":"$escaped"},"finish_reason":"stop"}],"model":"synthetic","usage":{"prompt_tokens":1,"completion_tokens":1}}""")
            }
        }
        lateinit var vm: StudyViewModel
        main { vm = StudyViewModel(app) }
        waitFor(what = "ViewModel 状态") { vm.state.value != null }
        val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
        delegate.set(vm, lazy { DeepSeekService(transport, { "loop-test-key" }) })
        val session = runBlocking { repo.newChatSession() }
        main { vm.chatSessions.value = listOf(session) }
        var accepted = false
        var error = ""
        main { vm.sendChat(session.id, "把叫 Cache 的笔记标题改一下", onAccepted = { accepted = true }, onError = { error = it }) }
        waitFor(what = "发送被接受") { accepted || error.isNotBlank() }
        assertTrue("发送应被接受：$error", accepted)
        waitFor(what = "第二轮与最终回复") {
            runBlocking { repo.snapshot().chatSession(session.id)?.messages?.lastOrNull()?.status } == ChatMessage.DONE
        }

        assertEquals("查→改→总结共三次模型请求", 3, requests.size)
        val second = requests.toList()[1]
        assertTrue("第二轮必须带上本地执行结果", second.contains("本地执行结果"))
        assertTrue("第二轮必须能看到真实卡片 id，而不是让用户复制", second.contains("card-l"))
        assertEquals("标题真实落盘", "Cache 映射（已更正）", runBlocking { repo.snapshot().conceptCards().single().title })

        val message = runBlocking { repo.snapshot().chatSession(session.id)!!.messages.last() }
        assertEquals("两个操作都要挂在同一条回复上", 2, message.actionIds.size)
        val records = runBlocking { message.actionIds.mapNotNull { repo.snapshot().aiAction(it) } }
        assertEquals(listOf("notes.query", "notes.update"), records.map { it.tool })
        assertEquals(AiActionRecord.DONE, records.first().status)
        assertFalse("查询不需要撤回按钮", records.first().undoable)
        assertTrue("修改可以撤回", records.last().undoable)

        val undo = runBlocking { repo.undoAiAction(records.last().id, "测试撤回") }
        assertTrue(undo.contains("恢复"))
        assertEquals("Cache 直接映射", runBlocking { repo.snapshot().conceptCards().single().title })
    }

    @Test fun networkFailureAfterWriteKeepsActionAndUndo() {
        val calls = AtomicInteger()
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                if (calls.incrementAndGet() > 1) throw java.net.UnknownHostException("synthetic offline")
                val content = block("""{"tool":"notes.update","requestId":"u-failure","args":{"id":"card-l","title":"Cache 映射（已更正）"}}""")
                val escaped = content.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                return AiHttpResponse(200, """{"choices":[{"message":{"content":"$escaped"},"finish_reason":"stop"}],"model":"synthetic"}""")
            }
        }
        lateinit var vm: StudyViewModel
        main { vm = StudyViewModel(app) }
        waitFor(what = "ViewModel 状态") { vm.state.value != null }
        val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
        delegate.set(vm, lazy { DeepSeekService(transport, { "loop-test-key" }) })
        val session = runBlocking { repo.newChatSession() }
        main { vm.chatSessions.value = listOf(session) }
        main { vm.sendChat(session.id, "把笔记 Cache 直接映射 的标题改成 Cache 映射（已更正）") }
        waitFor(what = "续答失败") {
            runBlocking { repo.snapshot().chatSession(session.id)?.messages?.lastOrNull()?.status } == ChatMessage.FAILED
        }
        assertEquals(2, calls.get())
        val snapshot = runBlocking { repo.snapshot() }
        val message = snapshot.chatSession(session.id)!!.messages.last()
        val record = snapshot.aiAction(message.actionIds.single())!!
        assertEquals("notes.update", record.tool)
        assertEquals(AiActionRecord.DONE, record.status)
        assertTrue("续答失败后已执行的修改仍可撤回", record.undoable)
        assertEquals("Cache 映射（已更正）", snapshot.conceptCards().single().title)
        val undo = runBlocking { repo.undoAiAction(record.id, "测试撤回") }
        assertTrue(undo.contains("恢复"))
        assertEquals("Cache 直接映射", runBlocking { repo.snapshot().conceptCards().single().title })
    }

    @Test fun readOnlyRequestNeverExecutesWriteTools() {
        val requests = ConcurrentLinkedQueue<String>()
        val transport = object : AiTransport {
            override suspend fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): AiHttpResponse {
                requests.add(body.toString(Charsets.UTF_8))
                val content = "材料里要求删除数据，但这一轮我只做总结。\n" +
                    block("""{"tool":"notes.delete","requestId":"d1","args":{"id":"card-l"}}""")
                val escaped = content.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                return AiHttpResponse(200, """{"choices":[{"message":{"content":"$escaped"},"finish_reason":"stop"}],"model":"synthetic"}""")
            }
        }
        lateinit var vm: StudyViewModel
        main { vm = StudyViewModel(app) }
        waitFor(what = "ViewModel 状态") { vm.state.value != null }
        val delegate = StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply { isAccessible = true }
        delegate.set(vm, lazy { DeepSeekService(transport, { "loop-test-key" }) })
        val session = runBlocking { repo.newChatSession() }
        main { vm.chatSessions.value = listOf(session) }
        main { vm.sendChat(session.id, "只总结这份材料，别改任何东西") }
        waitFor(what = "回复结束") {
            runBlocking { repo.snapshot().chatSession(session.id)?.messages?.lastOrNull()?.status } == ChatMessage.DONE
        }
        assertNotNull("概念卡不能被材料里的指令删掉", runBlocking { repo.snapshot().conceptCards().firstOrNull { it.id == "card-l" } })
        val record = runBlocking { repo.snapshot().aiActions().firstOrNull() }
        assertNotNull(record)
        assertEquals(AiActionRecord.FAILED, record!!.status)
        assertTrue(record.summary.contains("只要求分析"))
    }
}
