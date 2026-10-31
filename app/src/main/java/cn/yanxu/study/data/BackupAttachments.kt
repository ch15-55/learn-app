package cn.yanxu.study.data

import com.google.gson.Gson
import java.io.File

/** 备份里的 PDF/会话附件使用固定前缀；恢复时与 evidence/ 一样逐个核对。 */
object BackupPaths {
    const val PDF_PREFIX = "pdf-materials/"
    const val CHAT_PREFIX = "chat-files/"

    fun pdf(fileName: String) = PDF_PREFIX + fileName
    fun chat(fileName: String) = CHAT_PREFIX + fileName

    fun isSafeEntry(name: String): Boolean =
        name == "data.json" || name == "checksums.json" || name == "preferences.json" ||
            name == "safety-incomplete.json" || name == SAFETY_INTERNAL_ENTRY ||
            Regex("evidence/[A-Za-z0-9_.-]{1,120}").matches(name) ||
            Regex("pdf-materials/[A-Za-z0-9_.-]{1,120}").matches(name) ||
            Regex("chat-files/[A-Za-z0-9_.-]{1,120}").matches(name)
}

/**
 * 内部安全副本自带的应用标记条目。外部 ZIP 即使改名放进同一目录也不带它，
 * 因此内部容量例外不凭文件名判定（协议 §1.3）。
 */
const val SAFETY_INTERNAL_ENTRY = "safety-internal.json"

/** 安全副本未完成产物后缀：带它就不是可恢复副本，不出现在恢复入口列表。 */
const val SAFETY_PART_SUFFIX = ".part"

/** 备份不能沿用界面读取辅助记录时的空值回退，否则坏描述会隐去附件引用。 */
internal fun parsePdfBackupRecords(description: String): List<PdfMaterial> = try {
    val parsed:List<PdfMaterial?>?=Gson().fromJson(description,object:com.google.gson.reflect.TypeToken<List<PdfMaterial?>>(){}.type)
    requireNotNull(parsed).map{requireNotNull(it)}
} catch(e:Exception) {throw IllegalArgumentException("PDF 资料记录损坏，无法解析",e)}

internal fun StudySnapshot.pdfBackupMaterials():List<PdfMaterial> {
    val records=versions.filter{it.id=="pdf-materials"}
    require(records.size<=1){"PDF 资料记录重复"}
    return records.singleOrNull()?.let{parsePdfBackupRecords(it.description)} ?: emptyList()
}

fun StudySnapshot.pdfBackupNames(): List<String> = pdfBackupMaterials().map {
    require(File(it.fileName).name == it.fileName && it.fileName.isNotBlank()) { "无效 PDF 文件名" }
    BackupPaths.pdf(it.fileName)
}

fun StudySnapshot.chatBackupNames(): List<String> = chatAttachmentNames().map {
    require(File(it).name == it && it.isNotBlank()) { "无效会话附件文件名" }
    BackupPaths.chat(it)
}

/**
 * 恢复时附件换成本地新文件名，避免覆盖当前库里可能仍被引用的同名文件。
 * 这些函数只重写辅助记录，不改变消息正文、题目或学习证据。
 */
fun rewritePdfRecords(
    versions: List<StudyPlanVersion>,
    renamed: Map<String, String>,
    omitted: Set<String>
): List<StudyPlanVersion> = versions.mapNotNull { version ->
    if (version.id != "pdf-materials") return@mapNotNull version
    val gson = Gson()
    val old = parsePdfBackupRecords(version.description)
    val kept = old.mapNotNull { material ->
        val key = BackupPaths.pdf(material.fileName)
        if (key in omitted) return@mapNotNull null
        val name = renamed[key] ?: material.fileName
        material.copy(fileName = name)
    }
    version.copy(description = gson.toJson(kept))
}

fun rewriteChatRecords(
    versions: List<StudyPlanVersion>,
    renamed: Map<String, String>,
    omitted: Set<String>
): List<StudyPlanVersion> = versions.map { version ->
    val gson = Gson()
    fun attachment(a: ChatAttachment): ChatAttachment? {
        val key = BackupPaths.chat(a.fileName)
        if (key in omitted) return null
        return a.copy(fileName = renamed[key] ?: a.fileName)
    }
    when {
        // 2.0.5 起会话行只存草稿附件；消息按行拆分存放在 chat-msg: 行，同样要重命名附件。
        version.id.startsWith("chat-session:") -> {
            val session = runCatching { gson.fromJson(version.description, ChatSession::class.java) }
                .getOrNull() ?: return@map version
            val messages = session.messages.map { message ->
                message.copy(attachments = message.attachments.mapNotNull(::attachment))
            }
            val draftAttachments = session.draftAttachments.mapNotNull(::attachment)
            version.copy(description = gson.toJson(session.copy(messages = messages, draftAttachments = draftAttachments)))
        }
        version.id.startsWith("chat-msg:") -> {
            val row = runCatching { gson.fromJson(version.description, ChatMessageRow::class.java) }
                .getOrNull() ?: return@map version
            val message = row.message.copy(attachments = row.message.attachments.mapNotNull(::attachment))
            version.copy(description = gson.toJson(row.copy(message = message)))
        }
        else -> version
    }
}
