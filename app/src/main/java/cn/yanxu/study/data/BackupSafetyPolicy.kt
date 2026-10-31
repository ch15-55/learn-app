package cn.yanxu.study.data

import android.content.Context
import java.io.File

/**
 * 恢复前安全副本的命名、序号与留存策略。
 *
 * 协议见 requirements/parallel-core-20261031/backup-protocol.md §3：
 * 文件名唯一、序号单调、留存上限明确；时钟回拨或文件时间异常不得覆盖或误删本轮有效副本。
 * 命名与挑选是纯逻辑，不依赖 Android，便于在 JVM 上直接复算。
 */
object BackupSafetyPolicy {
    /** 留存上限：本轮加更早的两份，共三份。 */
    const val MAX_COPIES = 3

    /** 本应用写出的安全副本命名：序号 + 毫秒时间戳 + UUID。序号单调，时间戳只用于人读。 */
    private val OWNED_NAME = Regex("^before-restore-s(\\d+)-(\\d+)-([0-9a-fA-F-]{36})\\.zip$")

    fun fileName(sequence: Long, stamp: Long, nonce: String): String = "before-restore-s$sequence-$stamp-$nonce.zip"

    /** 本应用写出的安全副本序号；旧格式副本没有序号，返回 null。 */
    fun sequenceOf(name: String): Long? = OWNED_NAME.matchEntire(name)?.groupValues?.get(1)?.toLongOrNull()

    data class Copy(val file: File, val sequence: Long)

    /**
     * 只有本应用**当前命名规则**写出的副本参与数量收敛。
     *
     * 升级前旧格式的 before-restore-*.zip 没有序号，往往是升级前数据的唯一恢复依据，
     * 自动删除不可逆，因此不纳入收敛范围，也绝不被本应用删除（协议 §3.4）。
     */
    fun ownedCopies(files: List<File>): List<Copy> = files.mapNotNull { file ->
        sequenceOf(file.name)?.let { Copy(file, it) }
    }

    /**
     * 选出应保留的副本：本轮副本永远保留，其余按序号降序补到上限。
     * 序号来自副本自己的名字，不看文件时间，因此时钟回拨不会把本轮有效副本挤掉。
     */
    fun selectRetained(copies: List<Copy>, current: File?, limit: Int = MAX_COPIES): List<Copy> {
        val kept = LinkedHashSet<Copy>()
        if (current != null) copies.firstOrNull { it.file == current }?.let { kept += it }
        for (copy in copies.sortedByDescending { it.sequence }) {
            if (kept.size >= limit) break
            kept += copy
        }
        return kept.toList()
    }
}

/**
 * 安全副本序号来源。放在独立偏好文件里：既不进学习备份，也不随恢复被清空，
 * 因此序号在恢复、清库、重启后仍然单调。
 */
internal class SafetySequence(context: Context) {
    private val prefs = context.getSharedPreferences("yanxu-safety-sequence", Context.MODE_PRIVATE)

    fun next(): Long = synchronized(this) {
        val value = prefs.getLong("sequence", 0L) + 1L
        prefs.edit().putLong("sequence", value).commit()
        value
    }
}
