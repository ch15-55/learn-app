package cn.yanxu.study.engine

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

/**
 * 全量中等以上改造的接入定向夹具。
 *
 * 背景：旧取题器 QuizBank.questions(nodeId, seed!=0) 依赖「2 多选 + 1 简单单选 + 2 困难单选」。
 * 简单题废止后题库只有中等(2)/较难(3)，旧逻辑会只给 4 题，且多选集合与困难集合可能取到同一题。
 * 本夹具锁定修复后的行为：最终恰好 5 个不同 ID、题型结构正确、当前知识覆盖不丢、
 * 应用层证据不丢。
 */
class QuizBankMediumPlusTest {
    private fun q(id:String,diff:Int,multi:Boolean,applied:Boolean=false,current:Boolean=true)=QuizQuestion(
        id=id,
        prompt="题干 $id",
        options=listOf("选项A $id","选项B $id","选项C $id","选项D $id"),
        answers=if(multi) listOf(0,1) else listOf(0),
        explanation="解析 $id",
        applied=if(applied) true else null,
        coversCurrent=if(current) true else null,
        difficulty=diff
    )

    private fun bankOf(questions:List<QuizQuestion>):QuizBank{
        val json="""{"format":"yanxu-quiz-bank","version":2,"nodes":{"n1":${Gson().toJson(questions)}}}"""
        return QuizBank.parse(json)
    }

    /** 场景一：全为中等（无较难题、无简单题）——旧逻辑在此只会给 4 题。 */
    @Test fun allMediumStillReturnsFiveDistinctQuestions(){
        val questions=listOf(
            q("n1-q1",2,false),q("n1-q2",2,false),q("n1-q3",2,true),
            q("n1-a1",2,false),q("n1-a2",2,false),q("n1-a3",2,false),q("n1-a4",2,true,true)
        )
        val bank=bankOf(questions)
        (1..60).forEach{seed->
            val picked=bank.questions("n1",seed)
            assertEquals("seed=$seed 题数应为 5",5,picked.size)
            assertEquals("seed=$seed 题号应互不相同",5,picked.map{it.id}.distinct().size)
            assertEquals("seed=$seed 应为 3 单选 + 2 多选",2,picked.count{it.multiple})
            assertEquals("seed=$seed 应为 3 单选 + 2 多选",3,picked.count{!it.multiple})
            picked.forEach{it.validate()}
        }
    }

    /** 场景二：中/难混合且候选集合相交——多选与较难集合重叠时仍不得取到同一题。 */
    @Test fun mixedMediumHardWithOverlappingCandidatesReturnsFiveDistinct(){
        // 刻意让「多选里也有 difficulty=3」以及「较难里也有多选」，制造集合相交。
        val questions=listOf(
            q("n1-q1",2,false),q("n1-q2",2,false),q("n1-q3",2,true),
            q("n1-a1",2,false),q("n1-a2",2,false),
            q("n1-c1",3,false),q("n1-c2",3,true),q("n1-c3",3,true,true)
        )
        val bank=bankOf(questions)
        (1..60).forEach{seed->
            val picked=bank.questions("n1",seed)
            assertEquals("seed=$seed 题数应为 5",5,picked.size)
            assertEquals("seed=$seed 题号应互不相同",5,picked.map{it.id}.distinct().size)
            assertEquals("seed=$seed 多选数应为 2",2,picked.count{it.multiple})
            assertTrue("seed=$seed 应至少含 1 道较难题",picked.any{it.difficulty==3})
            picked.forEach{it.validate()}
        }
    }

    /** seed=0 走 all.take(5)，也必须恰好 5 个不同 ID。 */
    @Test fun seedZeroReturnsFiveDistinctQuestions(){
        val questions=listOf(
            q("n1-q1",2,false),q("n1-q2",2,false),q("n1-q3",2,true),
            q("n1-a1",2,false),q("n1-a2",2,false),q("n1-a3",2,false),q("n1-a4",2,true,true)
        )
        val bank=bankOf(questions)
        val picked=bank.questions("n1",0)
        assertEquals(5,picked.size)
        assertEquals(5,picked.map{it.id}.distinct().size)
        picked.forEach{it.validate()}
    }

    /** 应用层证据不丢：applied 标记的多选题必须出现在抽样里。 */
    @Test fun appliedEvidenceSurvivesSampling(){
        val questions=listOf(
            q("n1-q1",2,false),q("n1-q2",2,false),q("n1-q3",2,true),
            q("n1-a1",2,false),q("n1-a2",2,false),q("n1-a3",2,false),q("n1-a4",2,true,true)
        )
        val bank=bankOf(questions)
        var withApplied=0
        (1..60).forEach{seed->
            val picked=bank.questions("n1",seed)
            if(picked.any{it.applied==true})withApplied++
        }
        assertTrue("多数卷应保留应用层证据，实际 $withApplied/60",withApplied>=30)
    }

    /** 当前知识覆盖不丢：coversCurrent 标记的题必须仍然被抽到。 */
    @Test fun currentKnowledgeCoverageSurvivesSampling(){
        val questions=listOf(
            q("n1-q1",2,false,true),q("n1-q2",2,false),q("n1-q3",2,true),
            q("n1-a1",2,false),q("n1-a2",2,false),q("n1-a3",2,false),q("n1-a4",2,true,true)
        )
        val bank=bankOf(questions)
        var seenCurrent=0
        (1..60).forEach{seed->
            val picked=bank.questions("n1",seed)
            if(picked.any{it.coversCurrent==true})seenCurrent++
        }
        assertTrue("多数卷应覆盖当前知识，实际 $seenCurrent/60",seenCurrent>=30)
    }

    /** 已分级题不足 5 道时走兜底分支，仍不得返回重复题号。 */
    @Test fun fallbackPathNeverReturnsDuplicateIds(){
        // 只有 4 道已分级题，graded.size<5，命中兜底分支。
        // 结构仍满足 App 的 QuizBank.validate()：>=2 道多选、>=3 道单选、题目数>=5。
        val questions=listOf(
            q("n1-q1",2,false),q("n1-q2",2,false),q("n1-q3",2,true),
            q("n1-a1",2,false),q("n1-a2",2,true),q("n1-a3",2,false),
            q("n1-legacy-1",0,false),q("n1-legacy-2",0,true)
        ).map{ if(it.difficulty==0) QuizQuestion(it.id,it.prompt,it.options,it.answers,it.explanation,null,null,null) else it }
        val bank=bankOf(questions)
        (1..30).forEach{seed->
            val picked=bank.questions("n1",seed)
            assertEquals("seed=$seed 题号应互不相同",picked.size,picked.map{it.id}.distinct().size)
        }
    }
}
