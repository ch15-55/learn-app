package cn.yanxu.study.data

import cn.yanxu.study.engine.AiWire
import cn.yanxu.study.engine.AiWireImage
import cn.yanxu.study.engine.AiWireMessage
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class AiChatContextTest {
    private val gson = Gson()
    private fun rec(session: ChatSession) = StudyPlanVersion("chat-session:${session.id}", 0, 0, gson.toJson(session))

    private fun session(vararg messages: ChatMessage) = ChatSession(
        id = "s1", title = "测试会话", messages = messages.toList()
    )

    @Test fun secondTurnCarriesConfirmedHistoryWithRealRoles() {
        val s1 = session(
            ChatMessage("u1", ChatMessage.USER, "第一问：什么是导数？"),
            ChatMessage("a1", ChatMessage.ASSISTANT, "导数描述瞬时变化率。", ChatMessage.DONE),
            ChatMessage("u2", ChatMessage.USER, "那刚才那个式子怎么代入？")
        )
        val snap = StudySnapshot(versions = listOf(rec(s1)))
        val (messages, truncated) = snap.chatRequestMessages(s1)
        assertEquals(listOf("system", "user", "assistant", "user"), messages.map { it.role })
        assertTrue(messages[1].content.contains("第一问"))
        assertTrue(messages[2].content.contains("瞬时变化率"))
        assertTrue(messages[3].content.contains("刚才那个式子"))
        assertFalse(truncated)
    }

    @Test fun newSessionDoesNotInheritPreviousSession() {
        val old = session(ChatMessage("u1", ChatMessage.USER, "旧会话的题目"), ChatMessage("a1", ChatMessage.ASSISTANT, "旧回答"))
        val fresh = ChatSession("s2", "新对话")
        val snap = StudySnapshot(versions = listOf(rec(old), rec(fresh)))
        val (messages, _) = snap.chatRequestMessages(fresh)
        assertEquals(1, messages.size)
        assertEquals("system", messages.single().role)
        assertFalse(messages.any { it.content.contains("旧会话的题目") })
    }

    @Test fun failedAndRunningRepliesAreNotSentAsConfirmedHistory() {
        val s = session(
            ChatMessage("u1", ChatMessage.USER, "问题一"),
            ChatMessage("a1", ChatMessage.ASSISTANT, "失败半截", ChatMessage.FAILED, error = "超时"),
            ChatMessage("u2", ChatMessage.USER, "问题二"),
            ChatMessage("a2", ChatMessage.ASSISTANT, "", ChatMessage.RUNNING)
        )
        val snap = StudySnapshot(versions = listOf(rec(s)))
        val (messages, _) = snap.chatRequestMessages(s)
        assertFalse(messages.any { it.content.contains("失败半截") })
        assertTrue(messages.last().content.contains("问题二"))
    }

    @Test fun contextIsExplicitAndHistoryIsBounded() {
        val messages = (1..40).map { i ->
            ChatMessage("m$i", if (i % 2 == 0) ChatMessage.ASSISTANT else ChatMessage.USER, "消息$i " + "长".repeat(500))
        }
        val s = ChatSession("s3", messages = messages, context = ChatContext("pdf", "p1", "资料", excerpt = "只发送这一页", page = 2))
        val snap = StudySnapshot(versions = listOf(rec(s)))
        val (wire, truncated) = snap.chatRequestMessages(s)
        assertTrue(truncated)
        assertTrue(wire.any { it.role == "system" && it.content.contains("第 2 页") })
        assertTrue(wire.any { it.role == "system" && it.content.contains("只发送这一页") })
        assertTrue(wire.sumOf { it.content.length } <= ChatLimits.MAX_CONTEXT_CHARS + 4000)
    }

    @Test fun requestBodyKeepsRolesAndRejectsImagesOnAssistantMessages() {
        val body = AiWire.requestBodyMessages(
            "deepseek-flash",
            listOf(
                AiWireMessage("system", "系统"),
                AiWireMessage("user", "看图", listOf(AiWireImage("image/jpeg", byteArrayOf(1, 2, 3)))),
                AiWireMessage("assistant", "好"),
                AiWireMessage("user", "继续")
            )
        )
        val root = JsonParser.parseString(body).asJsonObject
        assertEquals(listOf("system", "user", "assistant", "user"), root.getAsJsonArray("messages").map { it.asJsonObject["role"].asString })
        assertFalse(root.has("response_format"))
        val invalid = runCatching {
            AiWire.requestBodyMessages("deepseek-flash", listOf(AiWireMessage("system", "s"), AiWireMessage("assistant", "a", listOf(AiWireImage("image/jpeg", byteArrayOf(1))))))
        }
        assertTrue(invalid.isFailure)
    }

    @Test fun chatLimitDoesNotSilentlyDropTheCurrentQuestion() {
        val long = "当前问题" + "字".repeat(ChatLimits.MAX_MESSAGE_CHARS + 100)
        val current = ChatMessage("u", ChatMessage.USER, long)
        val s = ChatSession("s4", messages = listOf(current))
        val snap = StudySnapshot(versions = listOf(rec(s)))
        val (wire, _) = snap.chatRequestMessages(s)
        assertEquals("当前问题不能被静默截断或丢弃", long, wire.last().content)
    }
}
