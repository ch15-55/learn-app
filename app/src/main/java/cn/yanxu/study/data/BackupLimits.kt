package cn.yanxu.study.data

import java.io.File
import java.security.MessageDigest

/**
 * 导入、导出、恢复共用的未压缩容量；ZIP 压缩率不改变这些边界。
 *
 * 外部 ZIP 与应用内部恢复前安全副本是两套策略，依据见
 * requirements/parallel-core-20261031/backup-protocol.md：
 * 外部 ZIP 保持 512MiB 总量合同；内部安全副本按导入侧可达的合法本地档案规模推导有限上限，
 * 并在写副本之前先做可用空间预检。
 */
object BackupLimits {
    const val MAX_METADATA_BYTES = 32L * 1024 * 1024
    const val MAX_ATTACHMENT_BYTES = 200L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
    const val MAX_ATTACHMENTS = 19999
    const val MAX_ENTRIES = 20002

    /**
     * 内部安全副本的硬上限：导入侧合法可达的 PDF 份数上限 × 单项上限，再加四项元数据余量。
     * 可由公开常量直接复算，不含隐含常量；外部 ZIP 的 512MiB 合同不因此改变。
     */
    const val MAX_SAFETY_TOTAL_BYTES = PdfLimits.MAX_MATERIALS * MAX_ATTACHMENT_BYTES + 4 * MAX_METADATA_BYTES

    /** 安全副本留存约定：最多保留本轮加更早的两份。 */
    const val MAX_SAFETY_COPIES = 3

    fun entryBytes(name: String): Long = if (
        name.startsWith("evidence/") || name.startsWith(BackupPaths.PDF_PREFIX) || name.startsWith(BackupPaths.CHAT_PREFIX)
    ) MAX_ATTACHMENT_BYTES else MAX_METADATA_BYTES

    fun checkEntry(name: String, bytes: Long) {
        require(bytes in 0..entryBytes(name)) {
            "$name 超过 ${entryBytes(name) / 1024 / 1024}MiB 单项上限"
        }
    }

    /** 外部 ZIP 与内部安全副本分别按各自上限判定；错误信息说明是哪一侧超限。 */
    fun checkTotal(bytes: Long, privateSafety: Boolean = false) {
        val limit = if (privateSafety) MAX_SAFETY_TOTAL_BYTES else MAX_TOTAL_BYTES
        require(bytes in 0..limit) {
            if (privateSafety) "恢复前安全副本总量超过 ${MAX_SAFETY_TOTAL_BYTES / 1024 / 1024}MiB 内部上限" else "备份解压总量超过 512MiB 上限"
        }
    }

    /**
     * 写副本前先看可用空间：只检查字节上限时，空间不足会变成底层 IO 异常，
     * 用户无法判断是哪一侧不够。这里在替换当前档案之前就明确失败。
     */
    fun checkFreeSpace(requiredBytes: Long, availableBytes: Long) {
        require(availableBytes >= requiredBytes) {
            "空间不足：需要 ${requiredBytes / 1024 / 1024}MiB，可用 ${availableBytes / 1024 / 1024}MiB。原档案没有改动"
        }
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
