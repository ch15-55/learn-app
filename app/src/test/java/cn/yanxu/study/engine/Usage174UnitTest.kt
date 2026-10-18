package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** 1.7.5：已有学习证据、题目身份与同义词词表的回归。 */
class Usage174UnitTest {
    private val day=LocalDate.of(2026,10,20)
    private fun task(id:String="t1")=LearningTask(id,"math-008",day.toString(),"数学",25)

    @Test fun manualWrongQuestionCountsAsLearningWork() {
        val t=task()
        val wrong=WrongQuestion("w1",t.id,t.nodeId,null,"运算错误","符号写反","订正",day.toString())
        val s=StudySnapshot(tasks=listOf(t),wrong=listOf(wrong))
        assertTrue("手记错题必须算学习记录",s.hasWork(t))
        assertFalse("有错题的任务不能被整体改材料或删除",s.canMove(t))
        assertFalse(s.replaceable(t,day))
    }

    @Test fun noteDraftCountsAsLearningWork() {
        val t=task()
        val s=StudySnapshot(tasks=listOf(t),versions=listOf(StudyPlanVersion("task-note-draft:${t.id}",1,Planner.RULE_VERSION,"写了一半的推导")))
        assertTrue(s.hasWork(t))
        assertFalse(s.canMove(t))
    }

    @Test fun wrongIdentityIgnoresOptionOrderButKeepsVariants() {
        val a=QuizQuestion("x:1","题干",listOf("甲","乙","丙","丁"),listOf(1),"解释")
        val reordered=QuizQuestion("y:2","题干",listOf("丁","丙","乙","甲"),listOf(2),"解释")
        assertEquals("仅选项顺序不同应视为同一题",a.stableKey(),reordered.stableKey())
        val variant=QuizQuestion("x:3","题干",listOf("甲","乙","丙","戊"),listOf(1),"解释")
        assertNotEquals("真实变式不能合并",a.stableKey(),variant.stableKey())
    }

    @Test fun synonymsAreKeptInTheWordList() {
        val progress=BookProgress("english-129",vocabulary="big=大的\nlarge=大的\nhuge=巨大的\nenormous=巨大的\nsmall=小的")
        val pairs=progress.wordPairs()
        assertEquals("5 个不同英文词都要保留",5,pairs.size)
        assertEquals(listOf("big","large","huge","enormous","small"),pairs.map{it.first})
    }

    @Test fun retakeKeepsEachAttemptsOwnOptionOrder() {
        val q1=QuizQuestion("a:1","题干",listOf("甲","乙","丙","丁"),listOf(1),"解释")
        val q2=QuizQuestion("b:2","题干",listOf("丁","丙","乙","甲"),listOf(2),"解释")
        val snap=QuizWrongSnapshot(q2,listOf(
            QuizWrongAttempt(day.toString(),listOf(1),q1.options),
            QuizWrongAttempt(day.plusDays(1).toString(),listOf(2),q2.options)))
        assertEquals(2,snap.allAttempts.size)
        assertEquals("乙",snap.allAttempts[0].options!![1])
        assertEquals("乙",snap.allAttempts[1].options!![2])
    }
}
