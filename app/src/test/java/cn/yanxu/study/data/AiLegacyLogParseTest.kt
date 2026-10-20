package cn.yanxu.study.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * 2.0.6 的单行日志能不能被 2.0.7 解析出来——迁移读不到就等于没迁移。
 * 这里的 JSON 与设备上 seed 的字段集完全一致（2.0.6 没有 undoable /
 * previewFingerprint / truncated / round）。
 */
class AiLegacyLogParseTest {
    private val legacyJson = """
    [
      {
        "id": "act-206-1",
        "requestId": "req-206-1",
        "tool": "task.move",
        "request": "{\"tool\":\"task.move\",\"requestId\":\"req-206-1\",\"args\":{}}",
        "status": "done",
        "summary": "把「数列极限」移到 10-21 早上",
        "detail": "旧版本记录",
        "before": "{\"date\":\"2026-10-20\",\"startMinute\":1140}",
        "after": "{\"date\":\"2026-10-21\",\"startMinute\":540}",
        "entityIds": ["t-206-a"],
        "sessionId": "s-206",
        "messageId": "m2",
        "createdAt": 1792484000000,
        "confirmedAt": 1792484100000,
        "undoneAt": 0,
        "reason": ""
      }
    ]
    """.trimIndent()

    @Test fun legacyRowParsesIntoRecords() {
        val type = object : TypeToken<List<AiActionRecord>>() {}.type
        val list: List<AiActionRecord>? = Gson().fromJson(legacyJson, type)
        assertNotNull("旧行必须能解析成记录列表", list)
        assertEquals(1, list!!.size)
        assertEquals("act-206-1", list[0].id)
        assertEquals("done", list[0].status)
        // 2.0.6 没有这些字段：Gson 会给出 null / false，迁移必须容忍。
        assertEquals("", list[0].previewFingerprint ?: "")
        assertEquals(false, list[0].undoable)
    }
}
