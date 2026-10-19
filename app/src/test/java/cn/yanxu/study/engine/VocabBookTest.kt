package cn.yanxu.study.engine

import cn.yanxu.study.data.StudyPlanVersion
import cn.yanxu.study.data.StudySnapshot
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class VocabBookTest {
    @Test fun `vocabulary requires an actual sentence and contextual meaning`() {
        assertNotNull(validateVocab("", "sentence", "意思"))
        assertNotNull(validateVocab("word", "", "意思"))
        assertNotNull(validateVocab("word", "sentence", ""))
        assertNull(validateVocab("word", "This is the sentence.", "此处意思"))
        assertNotNull(validateVocab("w".repeat(61), "sentence", "意思"))
        assertNotNull(validateVocab("word", "s".repeat(501), "意思"))
    }

    @Test fun `vocabulary is stored with source and newest first`() {
        val gson = Gson()
        val older = VocabEntry("a", "word", "sentence", "意思", sourceBook = "真题", createdAt = 100)
        val newer = VocabEntry("b", "word2", "sentence2", "意思2", sourceBook = "阅读", createdAt = 200)
        val s = StudySnapshot(versions = listOf(StudyPlanVersion("vocab-book", 1, 1, gson.toJson(listOf(older, newer)))))
        assertEquals(listOf("b", "a"), s.vocabEntries().map { it.id })
        assertEquals("真题", s.vocabEntries().first { it.id == "a" }.sourceBook)
    }

    @Test fun `empty vocabulary book is empty not invented`() {
        assertTrue(StudySnapshot().vocabEntries().isEmpty())
    }
}
