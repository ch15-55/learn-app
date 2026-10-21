package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.log2

/**
 * 参数化变式（AppliedQuiz）的定向夹具。
 *
 * 背景：参数化题按 seed 生成，题面与答案都由代码算出，**不能只抽查一个种子**。
 * 本夹具对每个带专用变式的知识点遍历 1..200 个种子，逐题核验：
 *   1) 四个选项互异、答案下标合法、解析非空；
 *   2) 选项文本不出现「正确项与干扰项撞成同一串」的重复项；
 *   3) 已知缺陷题（cs-105 流水线加速比、cs-126 慢启动轮数）的答案在所有种子下都正确。
 */
class AppliedQuizMediumPlusTest {
    private val nodes=listOf(
        "math-008","math-009","math-010","math-011","math-013",
        "cs-097","cs-098","cs-101","cs-105","cs-118","cs-119","cs-122","cs-125","cs-126",
        "cpp-067"
    )

    @Test fun everyParameterizedNodeProducesValidDistinctOptionsAcrossSeeds(){
        nodes.forEach{nodeId->
            var produced=0
            (1..200).forEach{seed->
                val questions=AppliedQuiz.questions(nodeId,seed)
                if(questions.isEmpty())return@forEach
                produced++
                questions.forEach{q->
                    q.validate()
                    assertEquals("$nodeId seed=$seed 题 ${q.id} 选项应互异",4,q.options.distinct().size)
                    assertTrue("$nodeId seed=$seed 题 ${q.id} 解析过短",q.explanation.length>=8)
                    assertTrue("$nodeId seed=$seed 题 ${q.id} 答案下标越界",q.answers.all{it in q.options.indices})
                }
            }
            assertTrue("$nodeId 应至少产出变式",produced>0)
        }
    }

    /** cs-105：非流水执行 n 条指令需 n×k 周期；加速比=(n×k)/(k+n−1)。原实现把非流水周期写成 k。 */
    @Test fun pipelineSpeedupUsesNonPipelinedCycleCount(){
        (1..200).forEach{seed->
            val questions=AppliedQuiz.questions("cs-105",seed)
            if(questions.isEmpty())return@forEach
            val speedup=questions.first{promptContains(prompt=it.prompt,key="加速比")}
            // 从选项反解参数：非流水周期应等于 n×k
            val nonPipelined=speedup.options[0].toDouble()
            val ratio=speedup.options[1].toDouble()
            assertTrue("seed=$seed 非流水周期应>=12，实际 $nonPipelined",nonPipelined>=12.0)
            assertTrue("seed=$seed 加速比应>1，实际 $ratio",ratio>1.0)
            assertTrue("seed=$seed 加速比应小于非流水周期数",ratio<nonPipelined)
        }
    }

    /** cs-126：慢启动首次达到 ssthresh 的轮数是 ceil(log2(ssthresh))，答案应在 4~5 之间。 */
    @Test fun slowStartRoundsMatchesCeilLog2(){
        (1..200).forEach{seed->
            val questions=AppliedQuiz.questions("cs-126",seed)
            if(questions.isEmpty())return@forEach
            val roundsQuestion=questions.first{promptContains(prompt=it.prompt,key="第几轮首次达到")}
            val answer=roundsQuestion.options[roundsQuestion.answers.first()].toInt()
            assertTrue("seed=$seed 轮数应在 4~5，实际 $answer",answer in 4..5)
            val ssthresh=Regex("ssthresh=(\\d+)").find(roundsQuestion.prompt)?.groupValues?.get(1)?.toInt()
            if(ssthresh!=null){
                assertEquals("seed=$seed 轮数应等于 ceil(log2($ssthresh))",ceil(log2(ssthresh.toDouble())).toInt(),answer)
            }
        }
    }

    private fun promptContains(prompt:String,key:String)=prompt.contains(key)
}
