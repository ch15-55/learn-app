package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.VocabEntry
import cn.yanxu.study.engine.validateVocab
import cn.yanxu.study.engine.vocabEntries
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
    val entry = VocabEntry(
        id = UUID.randomUUID().toString(), word = word.trim(), sentence = sentence.trim(), meaning = meaning.trim(),
        sourceBook = sourceBook, sourceLocator = sourceLocator, taskId = taskId, nodeId = nodeId
    )
    putRecord("vocab-book", (s.vocabEntries() + entry).takeLast(1000))
    appendOperation("vocab", entry.id, "收藏生词 ${entry.word.take(30)}")
    Unit
}

suspend fun Repository.deleteVocab(id: String) = db.withTransaction {
    val s = snapshot()
    putRecord("vocab-book", s.vocabEntries().filterNot { it.id == id })
    appendOperation("vocab-delete", id, "删除生词；不影响阅读材料")
    Unit
}
