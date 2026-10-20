package cn.yanxu.study.engine

import cn.yanxu.study.data.PassageRef
import cn.yanxu.study.data.StudyPlanVersion
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.VocabularyScope
import cn.yanxu.study.data.ReadingScope
import cn.yanxu.study.data.passagesFromBookToc
import cn.yanxu.study.data.readingScope
import cn.yanxu.study.data.vocabularyScope
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0.11：英语范围记录的判据。
 *
 * 旧的判据是「记录字符串长度 > 2」——写一句 "ok" 就能让「英语基础已覆盖」翻成 true，
 * 进而对外宣称一轮基础已结束。这里锁定：只有结构完整、**用户显式确认过**的记录才算覆盖。
 */
class EnglishScopeRecordTest {
    private fun snapshotWith(id: String, description: String) =
        StudySnapshot(versions = listOf(StudyPlanVersion(id, 0L, 6, description)))

    @Test fun emptyJsonIsNotAScope() {
        val scope = snapshotWith("vocabulary-scope", "{}").vocabularyScope()
        assertFalse("空 JSON 不能算范围已覆盖", scope?.isUsable() == true)
    }

    @Test fun arbitraryTextIsNotAScope() {
        listOf("ok", "已确认", "[]", "null", "\"范围\"").forEach { text ->
            val scope = snapshotWith("vocabulary-scope", text).vocabularyScope()
            assertFalse("「$text」不能算范围已覆盖", scope?.isUsable() == true)
        }
    }

    @Test fun bookNameOnlyIsNotAScope() {
        val scope = VocabularyScope(book = "《词汇精选》", edition = "2026版", totalWords = 0, unitCount = 0, complete = true, confirmedAt = 1L)
        assertFalse("只有书名不能算范围已覆盖", scope.isUsable())
    }

    @Test fun unconfirmedDraftIsNotAScope() {
        val scope = VocabularyScope(
            book = "《词汇精选》", edition = "2026版", totalWords = 5500, unitCount = 30,
            sampleWords = listOf("abandon"), source = "AI 草稿", complete = false, confirmedAt = 0L
        )
        assertFalse("未经用户确认的草稿不能算范围已覆盖", scope.isUsable())
    }

    @Test fun confirmedScopeIsUsable() {
        val scope = VocabularyScope(
            book = "《词汇精选》", edition = "2026版", totalWords = 5500, unitCount = 30,
            sampleWords = listOf("abandon"), source = "用户手填", complete = true, confirmedAt = 1_700_000_000_000L
        )
        assertTrue(scope.isUsable())
        assertTrue(scope.summary().contains("已确认整本范围"))
    }

    @Test fun completeWithoutConfirmationTimeIsNotUsable() {
        val scope = VocabularyScope(book = "词书", totalWords = 100, unitCount = 5, complete = true, confirmedAt = 0L)
        assertFalse("没有确认时间的记录不算确认过", scope.isUsable())
    }

    @Test fun readingScopeNeedsPassages() {
        val empty = ReadingScope(book = "真题册", edition = "2026", passages = emptyList(), complete = true, confirmedAt = 1L)
        assertFalse("没有篇目就不能算范围已覆盖", empty.isUsable())
        val partial = ReadingScope(
            book = "真题册", edition = "2026",
            passages = listOf(PassageRef(title = "Text1", pageVerified = false)),
            complete = true, confirmedAt = 1L
        )
        assertTrue("有篇目且用户确认过就算范围已覆盖", partial.isUsable())
        assertTrue(partial.summary().contains("已确认范围"))
    }

    @Test fun recordRoundTripsThroughTheVersionTable() {
        val scope = VocabularyScope(
            book = "《词汇精选》", edition = "2026版", totalWords = 5500, unitCount = 30,
            sampleWords = listOf("abandon", "abstract"), source = "用户手填", complete = true,
            confirmedAt = 1_700_000_000_000L
        )
        val json = Gson().toJson(scope)
        val back = snapshotWith("vocabulary-scope", json).vocabularyScope()
        assertNotNull(back)
        assertEquals("《词汇精选》", back!!.book)
        assertEquals(5500, back.totalWords)
        assertEquals(30, back.unitCount)
        assertTrue(back.isUsable())
    }

    @Test fun oldRecordWithoutFieldsStaysConservative() {
        // 旧记录只有书名与版次，缺字段读成 null，保守按「未覆盖」处理，且不删除原内容。
        val old = """{"book":"旧词书","edition":"2024版"}"""
        val snap = snapshotWith("vocabulary-scope", old)
        val scope = snap.vocabularyScope()
        assertNotNull("旧记录仍能读出书名", scope)
        assertFalse("缺字段的旧记录不能算范围已覆盖", scope!!.isUsable())
        assertNotNull("原内容不删", snap.versions.firstOrNull { it.id == "vocabulary-scope" })
    }

    @Test fun passagesComeFromTheExistingBookToc() {
        val toc = Gson().toJson(
            BookToc(
                book = "张剑黄皮书", edition = "2026",
                entries = listOf(
                    TocEntry("2010", "Text 1", 12, true),
                    TocEntry("2010", "Text 2", 18, false)
                )
            )
        )
        val snap = StudySnapshot(
            versions = listOf(
                StudyPlanVersion("book-toc:张剑黄皮书|2026", 0L, 6, toc)
            )
        )
        val passages = snap.passagesFromBookToc("张剑黄皮书", "2026")
        assertEquals(2, passages.size)
        assertEquals("Text 1", passages[0].title)
        assertEquals("P12", passages[0].locator)
        assertEquals(true, passages[0].pageVerified)
        assertEquals(false, passages[1].pageVerified)
    }
}
