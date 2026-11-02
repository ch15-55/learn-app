package cn.yanxu.study.data

import com.google.gson.Gson
import java.security.MessageDigest

/**
 * 2026-11-02（A30）：撤回依据的"当前值未变"判据。
 *
 * after 为空表示**没有可比对的快照**（旧记录缺这一项）。
 * 2026-11-02 复核后改为保守策略：缺 after 就**不放行** ——
 * 没有快照就无从判断"之后有没有被改过"，拿旧快照回滚会覆盖后来的手工修改。
 */
fun undoUnchanged(after: String, current: String): Boolean = after.isNotBlank() && after == current

/** 确认前发现撤回依据放不下时抛出。调用方必须回滚本事务里的领域写入，再另存一条失败说明。 */
internal class BasisTooLarge(message: String) : IllegalStateException(message)

internal data class UndoBasisHeader(
    val shards: Int = 0,
    val sha256: String = "",
    val beforeBytes: Int = 0,
    val afterBytes: Int = 0
)

internal data class UndoBasisPayload(val before: String = "", val after: String = "")

/**
 * 展示用的操作记录仍按 40KB 截断；执行撤回用的 before/after 放在独立分片里。
 * 分片放不下时调用方不得先改学习记录。
 */
internal object AiUndoBasis {
    const val PREFIX = "ai-undo-basis:"
    const val SHARD_CHARS = 80_000
    var hardCapBytes: Int = 8 * 1024 * 1024

    fun fits(before: String, after: String): Boolean {
        val raw = before.toByteArray(Charsets.UTF_8).size + after.toByteArray(Charsets.UTF_8).size
        if (raw > hardCapBytes) return false
        return encode(before, after).toByteArray(Charsets.UTF_8).size <= hardCapBytes
    }

    fun encode(before: String, after: String): String = Gson().toJson(UndoBasisPayload(before, after))

    fun decode(payload: String): UndoBasisPayload = Gson().fromJson(payload, UndoBasisPayload::class.java)

    fun split(payload: String): List<String> {
        if (payload.isEmpty()) return listOf("")
        val parts = mutableListOf<String>()
        var i = 0
        while (i < payload.length) {
            var end = minOf(i + SHARD_CHARS, payload.length)
            if (end < payload.length && payload[end - 1].isHighSurrogate()) end--
            parts += payload.substring(i, end)
            i = end
        }
        return parts
    }

    fun join(parts: List<String>): String = parts.joinToString("")

    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

internal suspend fun Repository.persistUndoBasis(recordId: String, before: String, after: String) {
    val payload = AiUndoBasis.encode(before, after)
    val bytes = payload.toByteArray(Charsets.UTF_8)
    if (bytes.size > AiUndoBasis.hardCapBytes) {
        throw BasisTooLarge("撤回依据太大，无法安全保存，这次没有改动任何数据")
    }
    val parts = AiUndoBasis.split(payload)
    parts.forEachIndexed { index, part ->
        putRecord("${AiUndoBasis.PREFIX}$recordId:$index", part)
    }
    putRecord(
        "${AiUndoBasis.PREFIX}$recordId",
        UndoBasisHeader(
            shards = parts.size,
            sha256 = AiUndoBasis.sha256(payload),
            beforeBytes = before.toByteArray(Charsets.UTF_8).size,
            afterBytes = after.toByteArray(Charsets.UTF_8).size
        )
    )
}

/** 分片齐全且摘要对得上，才算有一份可执行的撤回依据。 */
fun StudySnapshot.undoBasisReady(recordId: String): Boolean = loadUndoBasis(recordId) != null

fun StudySnapshot.loadUndoBasis(recordId: String): Pair<String, String>? {
    val header = record<UndoBasisHeader>("${AiUndoBasis.PREFIX}$recordId") ?: return null
    if (header.shards <= 0 || header.sha256.isBlank()) return null
    val parts = (0 until header.shards).map { index ->
        record<String>("${AiUndoBasis.PREFIX}$recordId:$index") ?: return null
    }
    val payload = AiUndoBasis.join(parts)
    if (AiUndoBasis.sha256(payload) != header.sha256) return null
    val decoded = runCatching { AiUndoBasis.decode(payload) }.getOrNull() ?: return null
    return decoded.before to decoded.after
}

fun StudySnapshot.canUndoAiAction(record: AiActionRecord): Boolean {
    if (record.status != AiActionRecord.DONE || record.undoneAt != 0L || !record.undoable) return false
    if (undoBasisReady(record.id)) return true
    // 2026-11-02（A30 复核）：旧记录没有可比对的 after 快照，保守处理 —— 不给撤回入口。
    return !record.truncated && record.before.isNotBlank() && record.after.isNotBlank()
}
