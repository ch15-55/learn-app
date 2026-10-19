package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.BookToc
import cn.yanxu.study.engine.tocKey

/** C34：一本书 + 一个版本只保留一份目录；只存用户确认过的页码。 */
suspend fun Repository.saveBookToc(toc: BookToc) = db.withTransaction {
    require(toc.valid()) { "书名、版本不能为空，目录至少一行" }
    toc.entries.forEach {
        require(it.title.isNotBlank()) { "目录标题不能为空" }
        require(it.page == null || it.page in 1..2000) { "页码需在 1–2000；没有页码请留空" }
    }
    putRecord(tocKey(toc.book, toc.edition), toc.copy(updatedAt = System.currentTimeMillis()))
    appendOperation("book-toc", tocKey(toc.book, toc.edition), "保存目录 ${toc.entries.size} 行")
    Unit
}

suspend fun Repository.deleteBookToc(book: String, edition: String) = db.withTransaction {
    dao.deleteVersion(tocKey(book, edition))
    appendOperation("book-toc-delete", tocKey(book, edition), "删除目录索引")
    Unit
}
