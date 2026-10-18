package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * 1.7.4 小测组合扫描：按 App 实际组合规则（专用变式 + 原题库多选）扫描全部知识点，
 * 验证 150×20 组题目数量、选项合法性，并确认通用学习建议题不再出现。
 */
class QuizCompositionScanTest {
    private val assets=File(requireNotNull(System.getProperty("yanxu.assets")))
    private val bank by lazy { QuizBank.parse(File(assets,"task_quizzes.json").readText()) }

    private fun compose(nodeId:String,seed:Int):List<QuizQuestion> {
        val stored=bank.questions(nodeId,seed)
        val applied=AppliedQuiz.questions(nodeId,seed)
        return if(applied.isEmpty())stored else applied+stored.filter{it.multiple}.take(2)
    }

    @Test fun everyKnowledgeNodeComposesFiveValidQuestionsAcrossSeeds() {
        val ids=bank.nodes.keys
        assertTrue("题库应覆盖至少 150 个知识点，实际 ${ids.size}",ids.size>=150)
        var composed=0
        var withApplied=0
        ids.forEach{id->
            if(AppliedQuiz.questions(id,1).isNotEmpty())withApplied++
            (1..20).forEach{seed->
                val questions=compose(id,seed)
                assertEquals("$id seed=$seed 题数",5,questions.size)
                questions.forEach{q->
                    q.validate()
                    assertEquals("$id seed=$seed 选项重复：${q.prompt}",4,q.options.distinct().size)
                }
                assertFalse("$id seed=$seed 出现通用学习建议题",questions.any{q->
                    q.prompt.contains("以下哪种做法")||q.prompt.contains("做完一道题后")||q.prompt.contains("遇到不会的题")
                })
                composed+=5
            }
        }
        assertEquals(ids.size*20*5,composed)
        assertTrue("专用变式应覆盖主要知识点，实际 $withApplied",withApplied>=15)
    }

    @Test fun appliedGeneratorsOnlyCoverVettedNodes() {
        val vetted=listOf("math-008","math-009","math-010","math-011","math-013","cs-097","cs-098","cs-101","cs-105","cs-118","cs-119","cs-122","cs-125","cs-126","cpp-067")
        vetted.forEach{assertTrue("$it 应有专用变式",AppliedQuiz.questions(it,3).isNotEmpty())}
        // 未单独核验的节点必须回退原题库，不能靠洗牌冒充变式。
        val unimplemented=bank.nodes.keys-vetted.toSet()
        assertTrue(unimplemented.isNotEmpty())
        unimplemented.forEach{id->assertTrue("$id 不应有专用变式",AppliedQuiz.questions(id,3).isEmpty())}
    }
}
