package cn.yanxu.study.engine

import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.SyllabusNode
import org.junit.Assert.*
import org.junit.Test

/**
 * 教材归属、材料文本与小步文案的独立回归。
 * 这三处决定"今天翻哪本书、做哪几题"，此前只被高层规划测试间接触及。
 */
class EngineHelpersTest {

    @Test fun ownedBooksMapEveryKnowledgeAreaToTheConfirmedEdition() {
        assertEquals("张宇《基础30讲·高等数学分册》配套《零基础通关讲义》",OwnedBooks.book("math-003"))
        assertEquals("张宇《基础30讲·高等数学分册》",OwnedBooks.book("math-008"))
        assertEquals("张宇《基础30讲·线性代数分册》",OwnedBooks.book("math-049"))
        assertEquals("张宇《基础30讲·概率论与数理统计分册》",OwnedBooks.book("math-057"))
        assertEquals("王道《2027年计算机组成原理考研复习指导》",OwnedBooks.book("cs-097"))
        assertEquals("王道《2027年计算机网络考研复习指导》",OwnedBooks.book("cs-118"))
        assertEquals("王道《2027年操作系统考研复习指导》",OwnedBooks.book("cs-108"))
        assertEquals("王道《2027年数据结构考研复习指导》",OwnedBooks.book("cs-050"))
        assertTrue(OwnedBooks.book("english-129").contains("黄皮书"))
        assertEquals("",OwnedBooks.book("cpp-067"))
    }

    @Test fun sectionListsDriveProgressAndAreClampedToRealSections() {
        assertEquals(1,OwnedBooks.sectionCount("math-008"))
        assertEquals(2,OwnedBooks.sectionCount("cs-118"))
        assertEquals(1,OwnedBooks.sectionCount("cpp-067"))
        assertNull(OwnedBooks.sections("cpp-067"))
        val sections=OwnedBooks.sections("cs-118")!!
        assertEquals(sections.first(),OwnedBooks.location("cs-118",1))
        assertEquals(sections.last(),OwnedBooks.location("cs-118",99))
        assertNull(OwnedBooks.location("cpp-067",1))
    }

    @Test fun materialFieldsRoundTripThroughTheStoredText() {
        val text="书籍：张宇《基础30讲·高等数学分册》\n小步序号：2\n章节：第一章 → 数列极限\n" +
            "今天只读：打开小节，只读例题。\n今天只做：从第3题起做4道。\n收尾：完成5题小测。\n第二行补充说明"
        val f=StudyMaterials.fields(text)
        assertEquals("张宇《基础30讲·高等数学分册》",f["书籍"])
        assertEquals("2",f["小步序号"])
        assertEquals("第一章 → 数列极限",f["章节"])
        assertEquals("完成5题小测。\n第二行补充说明",f["收尾"])
        // 非字段行不能新建字段。
        assertEquals(6,f.size)
    }

    @Test fun materialFieldsIgnoreUnknownHeadings() {
        val f=StudyMaterials.fields("最小示例：\nint main(){}\n书籍：A\n")
        assertEquals("A",f["书籍"])
        assertFalse(f.containsKey("最小示例"))
    }

    @Test fun assignmentProducesParseableStructuredTextWithASmallStepTitle() {
        val n=SyllabusNode("math-008","math","c","数列极限","高等数学 · 第一章","","数列极限、有界性","例题",5,"张宇考研数学：基础30讲","易错",8)
        val m=StudyMaterials.assignment(n,30,2,BookProgress("math-008"))
        assertTrue(m.title.endsWith("· 数列极限 · 小步2"))
        val f=StudyMaterials.fields(m.text)
        assertEquals("2",f["小步序号"])
        assertTrue(f["今天只读"]!!.isNotBlank())
        assertTrue(f["今天只做"]!!.isNotBlank())
        assertTrue(f["收尾"]!!.contains("5题小测"))
        assertEquals(2,m.step)
    }

    @Test fun encouragementNeverBlamesTheStudentAndCoversEveryBranch() {
        assertEquals("留出休息，也是在照顾长期的学习。",Encouragement.daily(0,0,0))
        assertEquals("今天的安排已完成。认真学过的这一小步，值得肯定。",Encouragement.daily(3,3,90))
        assertTrue(Encouragement.daily(1,3,30).contains("1 项"))
        assertTrue(Encouragement.daily(0,3,5).contains("已经开始"))
        assertEquals("不必一下子做到最好，先从今天的第一小步开始。",Encouragement.daily(0,3,0))
        assertEquals("这5道题都答对了，给自己的认真一点肯定。下次再试着独立讲清原理。",Encouragement.quiz(5))
        assertNotEquals(Encouragement.quiz(4),Encouragement.quiz(3))
        assertNotEquals(Encouragement.quiz(2),Encouragement.quiz(1))
        assertTrue(Encouragement.reflection.isNotBlank())
        assertTrue(Encouragement.completed.isNotBlank())
    }
}
