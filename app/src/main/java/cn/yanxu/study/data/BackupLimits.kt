package cn.yanxu.study.data

import java.io.File
import java.security.MessageDigest

/** 导入、导出、恢复共用的未压缩容量；ZIP 压缩率不改变这些边界。 */
object BackupLimits {
    const val MAX_METADATA_BYTES = 32L * 1024 * 1024
    const val MAX_ATTACHMENT_BYTES = 200L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
    const val MAX_ATTACHMENTS = 19999
    const val MAX_ENTRIES = 20002

    fun entryBytes(name: String): Long = if (
        name.startsWith("evidence/") || name.startsWith(BackupPaths.PDF_PREFIX) || name.startsWith(BackupPaths.CHAT_PREFIX)
    ) MAX_ATTACHMENT_BYTES else MAX_METADATA_BYTES

    fun checkEntry(name: String, bytes: Long) {
        require(bytes in 0..entryBytes(name)) {
            "$name 超过 ${entryBytes(name) / 1024 / 1024}MiB 单项上限"
        }
    }

    fun checkTotal(bytes: Long) {
        require(bytes in 0..MAX_TOTAL_BYTES) { "备份解压总量超过 512MiB 上限" }
    }

    fun sha256(file: File, checkActive: () -> Unit = {}): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkActive()
                val n = input.read(buffer)
                if (n < 0) break
                md.update(buffer, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
