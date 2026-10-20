package cn.yanxu.study.engine

import cn.yanxu.study.data.BookProgress
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.TaskQuizBinding
import cn.yanxu.study.data.authoredStepMatches
import cn.yanxu.study.data.quizScopeFingerprint
import cn.yanxu.study.data.quizScopeIdentity
import cn.yanxu.study.data.sameScopeIdentity
import cn.yanxu.study.data.stableQuizIdentityScope
import cn.yanxu.study.data.stableQuizScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0.9：计划时长变了，**学习内容没变**时，原来的合法卷不能被无故收回。
 *
 * 起因：全程计划重新排程后，题量（只做 N 道）、讲解段数、逐项解释分钟数会跟着新的
 * 时长变，而这些数字被写进了“今天只读/今天只做”，又被算进范围指纹。于是同一节、
 * 同一目标、同一单元的旧卷被判成“材料或小节已变”，任务卡在“待重配”里出不来。
 *
 * 这里锁定规则：范围身份只认学习内容，不认工作量数字。
 */
class QuizScopeStabilityTest {
    private val day = "2027-01-26"

    /** 同一节、同一目标、同一单元，只是计划时长不同导致工作量数字不同。 */
    private fun material(count: String, paragraphs: String, minutes: String) = """
        书籍：张宇《基础30讲·线性代数分册》
        小步序号：1
        章节：线性代数 → 矩阵与逆矩阵
        今天只读：打开「线性代数」中「矩阵与逆矩阵」小节，只读「矩阵运算」的第3页起的$paragraphs。
        今天只做：本小节基础例题/配套习题，从第4题起只做$count 道；先遮住解答，核对后结束。 最后用${minutes}分钟逐项解释已选答案；每增加一分钟，多检查一个判断依据。
        收尾：完成对应5题小测；时间到了可以停，不追加整章任务。
        轮次：基础
        单元：math-050#0
        学习线：linear
        小节：矩阵与逆矩阵
        范围：矩阵与逆矩阵 · 第1/1步
        依赖：math-049
        页码：页码待核实
        目标：矩阵运算、初等变换、逆矩阵
    """.trimIndent()

    private fun task(source: String, minutes: Int) =
        LearningTask("h6:math-050#0", "math-050", day, "矩阵与逆矩阵", minutes, "基础", customSource = source)

    private val progress = BookProgress("math-050")

    private val longTask = task(material("7", "本小节讲解与例题", "1"), 90)
    private val shortTask = task(material("2", "2个讲解段", "5"), 30)

    @Test fun workloadNumbersDoNotChangeScopeIdentity() {
        val longIdentity = quizScopeIdentity(longTask, progress)
        val shortIdentity = quizScopeIdentity(shortTask, progress)
        assertEquals("只改了题量和讲解段数，范围身份必须一致", longIdentity, shortIdentity)
        assertTrue("范围身份里不应再出现具体题量", !stableQuizIdentityScope(shortTask.customSource).contains("2 道"))
        assertTrue("范围身份里不应再出现具体讲解段数", !stableQuizIdentityScope(shortTask.customSource).contains("2个讲解段"))
    }

    @Test fun fingerprintStillTracksWorkloadSoStaleDetectionKeepsWorking() {
        // 指纹继续跟着材料走；变 stale 的判定改由范围身份兜底。
        assertNotEquals("指纹仍应随材料变化", quizScopeFingerprint(longTask, progress), quizScopeFingerprint(shortTask, progress))
    }

    @Test fun differentLearningContentHasDifferentIdentity() {
        val otherSection = task(
            longTask.customSource
                .replace("单元：math-050#0", "单元：math-051#0")
                .replace("小节：矩阵与逆矩阵", "小节：向量组与线性相关")
                .replace("目标：矩阵运算、初等变换、逆矩阵", "目标：线性组合、极大无关组与基"),
            90
        )
        assertNotEquals("换了小节和目标必须换范围身份", quizScopeIdentity(longTask, progress), quizScopeIdentity(otherSection, progress))
    }

    @Test fun differentObjectiveHasDifferentIdentity() {
        val otherGoal = task(longTask.customSource.replace("目标：矩阵运算、初等变换、逆矩阵", "目标：行列式与伴随矩阵"), 90)
        assertNotEquals("换了目标必须换范围身份", quizScopeIdentity(longTask, progress), quizScopeIdentity(otherGoal, progress))
    }

    @Test fun bindingWithSameIdentityKeepsItsPaper() {
        val identity = quizScopeIdentity(longTask, progress)
        val binding = TaskQuizBinding(
            assessmentId = "assess-math-050", fingerprint = quizScopeFingerprint(longTask, progress),
            objective = "矩阵运算、初等变换、逆矩阵", questions = emptyList(),
            applied = emptyList(), fusionNodeIds = emptyList(), unitId = "math-050#0",
            scopeIdentity = identity
        )
        assertTrue("范围身份一致时，原卷继续合法", sameScopeIdentity(binding, shortTask, progress))
    }

    @Test fun legacyBindingWithoutIdentityFallsBackToFingerprint() {
        val binding = TaskQuizBinding(
            assessmentId = "assess-math-050", fingerprint = "old-fp",
            objective = "矩阵运算、初等变换、逆矩阵", questions = emptyList(),
            applied = emptyList(), fusionNodeIds = emptyList(), unitId = "math-050#0"
        )
        assertFalse("旧绑定没有范围身份，按老规矩走指纹比较", sameScopeIdentity(binding, shortTask, progress))
    }

    @Test fun authoredStepStillMatchesWhenOnlyTheCountChanged() {
        val paper = HorizonQuizPaper(
            taskId = "h6:math-050#0", unitId = "math-050#0", nodeId = "math-050",
            assessmentId = "assess-math-050", kind = "基础", objective = "矩阵运算、初等变换、逆矩阵",
            questions = emptyList(),
            readStep = "打开「线性代数」中「矩阵与逆矩阵」小节，只读「矩阵运算」的第3页起的本小节讲解与例题。",
            workStep = "本小节基础例题/配套习题，从第4题起只做7 道；先遮住解答，核对后结束。 最后用1分钟逐项解释已选答案；每增加一分钟，多检查一个判断依据。"
        )
        assertTrue("题量变了不该让题稿声明的步骤对不上", authoredStepMatches(shortTask, paper))
    }

    @Test fun authoredStepStillRejectsDifferentContent() {
        val paper = HorizonQuizPaper(
            taskId = "h6:math-050#0", unitId = "math-050#0", nodeId = "math-050",
            assessmentId = "assess-math-050", kind = "基础", objective = "矩阵运算、初等变换、逆矩阵",
            questions = emptyList(),
            readStep = "只读「行列式」的内容。",
            workStep = "做行列式的基本计算。"
        )
        assertFalse("内容真的变了必须对不上", authoredStepMatches(shortTask, paper))
    }

    @Test fun pageAndExerciseNumbersKeepBeingNormalized() {
        // 材料里必须真的有页码和题号，否则这条用例什么也证明不了（曾经是空转）。
        assertTrue("材料里要有真实页码",longTask.customSource.contains("第3页"))
        assertTrue("材料里要有真实题号",longTask.customSource.contains("第4题"))
        val turned=longTask.copy(customSource=longTask.customSource.replace("第3页", "第9页").replace("第4题", "第12题"))
        assertTrue("换页码和题号后材料确实变了",turned.customSource!=longTask.customSource)
        assertEquals("页码和题号变化不算换内容", quizScopeFingerprint(longTask, progress), quizScopeFingerprint(turned, progress))
        assertEquals("页码和题号变化也不算换学习内容", quizScopeIdentity(longTask, progress), quizScopeIdentity(turned, progress))
        assertTrue(stableQuizScope(longTask.customSource).contains("单元：math-050#0"))
    }

    /** 页码题号不算换内容，但学习内容变了必须换范围身份，范围检查不能被削弱。 */
    @Test fun differentUnitEditionOrRoundHasDifferentIdentity() {
        val otherUnit=task(longTask.customSource.replace("单元：math-050#0", "单元：math-050#1"), 90)
        assertNotEquals("换了单元必须换范围身份", quizScopeIdentity(longTask, progress), quizScopeIdentity(otherUnit, progress))
        val otherRound=task(longTask.customSource.replace("轮次：基础", "轮次：二轮"), 90)
        assertNotEquals("换了轮次必须换范围身份", quizScopeIdentity(longTask, progress), quizScopeIdentity(otherRound, progress))
        val otherEdition=progress.copy(edition="2027版")
        assertNotEquals("换了教材版本必须换范围身份", quizScopeIdentity(longTask, progress), quizScopeIdentity(longTask, otherEdition))
    }
}
