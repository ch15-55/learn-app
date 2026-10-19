package cn.yanxu.study.engine

import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.record

/**
 * C34：教材目录索引。一本书一个版本只保留一份目录；页码只记录用户核实过的实物页码，
 * 未核实的页码显示“待核实”，不推算习题页，也不混用不同版本。
 */
data class TocEntry(
    val chapter: String,
    val title: String,
    val page: Int? = null,
    val pageVerified: Boolean = false
)

data class BookToc(
    val book: String,
    val edition: String,
    val entries: List<TocEntry>,
    val sourcePhotoCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun valid() = book.isNotBlank() && edition.isNotBlank() && entries.isNotEmpty()
}

fun tocKey(book: String, edition: String): String = "book-toc:${book.trim()}|${edition.trim()}"

fun StudySnapshot.bookToc(book: String, edition: String): BookToc? = record(tocKey(book, edition))

fun StudySnapshot.bookTocs(): List<BookToc> = versions.filter { it.id.startsWith("book-toc:") }
    .mapNotNull { record<BookToc>(it.id) }

/** 解析粘贴的目录：只接受行尾带页码的行；没有页码的行不猜页。 */
fun parseTocText(text: String): List<TocEntry> {
    val entries = mutableListOf<TocEntry>()
    text.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.isBlank()) return@forEach
        val match = Regex("""^(.*?)[\s\.·…\-—]{0,12}(\d{1,4})$""").find(line) ?: return@forEach
        val titlePart = match.groupValues[1].trim().trimEnd('.', '·', '…', '-', '—')
        val page = match.groupValues[2].toIntOrNull() ?: return@forEach
        if (titlePart.isBlank() || page !in 1..2000) return@forEach
        val chapterMatch = Regex("""^(第[一二三四五六七八九十百零0-9]+[章节篇部分]|[0-9]+(\.[0-9]+)*)\s*(.*)$""").find(titlePart)
        val chapter = chapterMatch?.groupValues?.get(1).orEmpty()
        val title = chapterMatch?.groupValues?.get(3)?.ifBlank { titlePart } ?: titlePart
        entries += TocEntry(chapter, title, page, pageVerified = false)
    }
    return entries.distinctBy { "${it.chapter}|${it.title}|${it.page}" }
}

fun tocPageLabel(entry: TocEntry): String = when {
    entry.page == null -> "页码待核实"
    entry.pageVerified -> "P${entry.page}（已核实）"
    else -> "P${entry.page}（待核实）"
}

/** 按书名和知识点标题在已建目录里定位；没有目录或标题对不上就返回 null，不猜页码。 */
fun StudySnapshot.tocLocate(book: String, title: String): TocEntry? {
    if (title.isBlank()) return null
    return bookTocs()
        .filter { book.isBlank() || it.book.contains(book) || book.contains(it.book) }
        .flatMap { it.entries }
        .firstOrNull { it.title.contains(title) || title.contains(it.title) }
}
