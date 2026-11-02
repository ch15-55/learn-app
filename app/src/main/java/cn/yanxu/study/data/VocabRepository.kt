package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.VOCAB_BOOK_LIMIT
import cn.yanxu.study.engine.VocabEntry
import cn.yanxu.study.engine.validateVocab
import cn.yanxu.study.engine.vocabEntries
import cn.yanxu.study.engine.withAdded
import java.util.UUID

suspend fun Repository.addVocab(
    word: String,
    sentence: String,
    meaning: String,
    sourceBook: String,
    sourceLocator: String,
    taskId: String,
    nodeId: String
) = db.withTransaction {
    validateVocab(word, sentence, meaning)?.let { error(it) }
    val s = snapshot()
    val current = s.vocabEntries()
    // 2026-11-02（A13）：满额时不再静默删掉已有生词（旧实现截掉的恰恰是最新词）。
    // 直接告诉用户，请先删掉不再需要的词。
    require(current.size < VOCAB_BOOK_LIMIT) { "生词本已满 $VOCAB_BOOK_LIMIT 条；请先删除不再需要的词再收藏" }
    val entry = VocabEntry(
        id = UUID.randomUUID().toString(), word = word.trim(), sentence = sentence.trim(), meaning = meaning.trim(),
        sourceBook = sourceBook, sourceLocator = sourceLocator, taskId = taskId, nodeId = nodeId
    )
    putRecord("vocab-book", current.withAdded(entry))
    appendOperation("vocab", entry.id, "收藏生词 ${entry.word.take(30)}")
    Unit
}

suspend fun Repository.deleteVocab(id: String) = db.withTransaction {
    val s = snapshot()
    putRecord("vocab-book", s.vocabEntries().filterNot { it.id == id })
    appendOperation("vocab-delete", id, "删除生词；不影响阅读材料")
    Unit
}
