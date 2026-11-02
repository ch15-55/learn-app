package cn.yanxu.study.engine

import cn.yanxu.study.data.*

/** C23：英语语境生词本。只收藏实际阅读中的词/短语、原句、此处词义与来源；不编原文。 */
data class VocabEntry(
    val id: String,
    val word: String,
    val sentence: String,
    val meaning: String,
    val sourceBook: String = "",
    val sourceLocator: String = "",
    val taskId: String = "",
    val nodeId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

fun validateVocab(word: String, sentence: String, meaning: String): String? = when {
    word.isBlank() -> "先写下要收藏的词或短语"
    word.trim().length > 60 -> "词或短语太长，请只保留要记的部分"
    sentence.isBlank() -> "请从你实际读到的句子里摘一句；不编例句"
    sentence.trim().length > 500 -> "原句太长，请只保留包含这个词的句子"
    meaning.isBlank() -> "写下它在这个句子里的意思"
    meaning.trim().length > 200 -> "词义请精简到 200 字以内"
    else -> null
}

fun StudySnapshot.vocabEntries(): List<VocabEntry> =
    record<List<VocabEntry>>("vocab-book").orEmpty().sortedByDescending { it.createdAt }

/** 生词本容量上限。 */
const val VOCAB_BOOK_LIMIT = 1000

/**
 * 2026-11-02（A13）：新增一条生词后应保留的集合。
 * 旧实现把新词追加到"最新在前"列表的**末尾**再取最后 1000 条，
 * 被截掉的反而是**已有的最新词**；这里按时间倒序保留最新的 1000 条。
 */
fun List<VocabEntry>.withAdded(entry: VocabEntry, limit: Int = VOCAB_BOOK_LIMIT): List<VocabEntry> =
    (this + entry).sortedByDescending { it.createdAt }.take(limit)
