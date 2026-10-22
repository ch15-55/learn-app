package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * 1.7.3 验收回归：把 1.7.2 审查的 8 类缺陷改写为“验证正确行为”。
 * 覆盖：知识题回退、数学正确性、参数合法性、掌握状态/证据、纸书推进、完整时段、错题身份。
 */
class Acceptance172RegressionTest {
    private val day=LocalDate.of(2026,10,18)
    private val gson=Gson()
    private val assets=File(requireNotNull(System.getProperty("yanxu.assets")))
    private val bank by lazy { QuizBank.parse(File(assets,"task_quizzes.json").readText()) }

    private fun node(id:String,subject:String)=SyllabusNode(id,subject,"chapter",id,"chapter","","概念、计算","练习",5,"王道考研：按所购版本","边界",1)
    private fun snapshot(nodes:List<SyllabusNode>,budget:Int,availability:List<StudyAvailability>)=StudySnapshot(
        profiles=listOf(UserProfile(startDate=day.toString(),onboarded=true)),nodes=nodes,availability=availability,
        versions=listOf(StudyPlanVersion(StudyProgram.ID,0,Planner.RULE_VERSION,Gson().toJson(StudyProgram(startDate=day.toString(),initialMinutes=budget,ceilingMinutes=600)))))

    // 1. 未实现专用变式的节点必须回退到自己的题库，不能拿通用建议题顶替。
    @Test fun unimplementedNodesFallBackToTheirOwnQuestionBank() {
        assertTrue("未实现变式时应返回空，由调用方回退",AppliedQuiz.questions("math-014",7).isEmpty())
        val appliedCo=AppliedQuiz.questions("cs-097",7)
        val appliedNet=AppliedQuiz.questions("cs-118",7)
        assertTrue("计组性能题应检测 CPI/指令",appliedCo.any{it.prompt.contains("CPI")||it.prompt.contains("指令")})
        assertTrue("计网性能题应检测时延",appliedNet.any{it.prompt.contains("时延")})
        assertNotEquals("两个知识点不能拿到同一组题",appliedCo.map{it.prompt},appliedNet.map{it.prompt})

        // 模拟 Repository.questions 的组合：applied 为空 → 原题库五题；非空 → 3 应用 + 2 多选。
        fun combine(nodeId:String,seed:Int):List<QuizQuestion> {
            val stored=bank.questions(nodeId,seed)
            val applied=AppliedQuiz.questions(nodeId,seed)
            return if(applied.isEmpty())stored else applied+stored.filter{it.multiple}.take(2)
        }
        val math014=combine("math-014",7)
        assertEquals(5,math014.size)
        assertTrue(math014.all{it.id.startsWith("math-014")})
        assertTrue("回退后应考本知识点的导数",bank.nodes.getValue("math-014").any{it.prompt.contains("导数") || it.prompt.contains("切线")})
        assertFalse(math014.any{it.prompt.contains("以下哪种做法")})
        val cs101=combine("cs-101",1)
        assertEquals(5,cs101.size)
        cs101.forEach{it.validate()}
    }

    // 2. 连续性题数学正确：f(1)=2 时右极限 1+k 才能等于 2。
    @Test fun continuityQuestionIsMathematicallyCorrect() {
        val q=AppliedQuiz.questions("math-009",7)[2]
        assertTrue(q.prompt.contains("f(1)=2"))
        assertEquals("1",q.options[q.answers.single()])
        assertTrue("解析必须提到函数值",q.explanation.contains("f(1)"))
    }

    // 3. 参数化题在大量种子下选项唯一、答案合法、可提交。
    @Test fun everyParameterizedQuestionIsSubmittableAcrossSeeds() {
        val ids=listOf("math-008","math-009","math-010","math-011","math-013","cs-097","cs-098","cs-101","cs-105","cs-118","cs-119","cs-122","cs-125","cs-126","cpp-067")
        ids.forEach{id->(0..300).forEach{seed->
            AppliedQuiz.questions(id,seed).forEach{q->
                runCatching{q.validate()}.onFailure{throw AssertionError("$id seed=$seed ${q.prompt}",it)}
                assertEquals("$id seed=$seed 选项必须互不相同",4,q.options.distinct().size)
                assertTrue(q.answers.single() in 0..3)
            }
        }}
    }

    // 4a. “需要重新巩固”不能被显示成“基础掌握”。
    @Test fun failedMasteryKeepsItsFailedLabel() {
        val failed=MasteryRecord("math-008",state=5,accuracy=20,independence=3)
        assertEquals(5,Planner.displayState(failed))
        assertTrue(Planner.stateLabel(StudySnapshot(),failed,day).contains("需要重新巩固"))
    }

    // 4b. 基础达标次数不能算作应用达标次数。
    @Test fun applicationEvidenceDoesNotBorrowBasicCounts() {
        val basicAttempts=(0..1).map{PracticeAttempt("b$it","t","math-008",day.plusDays(it.toLong()).toString(),100,0,"基础")}
        var m:MasteryRecord?=null
        repeat(2){m=Planner.review(m,"math-008",day.plusDays(it.toLong()),100,0,listOf(1,3,7),"基础",basicAttempts).mastery}
        val first=Planner.review(m,"math-008",day.plusDays(2),85,0,listOf(1,3,7),"计算题",basicAttempts).mastery
        assertEquals("只有一次应用达标不能算熟练",3,first.state)
        val withFirst=basicAttempts+PracticeAttempt("a1","t","math-008",day.plusDays(2).toString(),85,0,"计算题")
        val second=Planner.review(first,"math-008",day.plusDays(3),85,0,listOf(1,3,7),"计算题",withFirst).mastery
        assertEquals("两次不同日期的应用达标才是熟练",4,second.state)
    }

    // 4c. 独立应用 70% 应到“会用”，不是“需要重新巩固”。
    @Test fun applicationSeventyIsUsableNotFailed() {
        val m=Planner.review(null,"math-008",day,70,0,listOf(1,3,7),"计算题").mastery
        assertEquals(3,m.state)
    }

    // 4d. 只有自报应用时明确标注；有客观应用记录后不再标“自评”。
    @Test fun selfReportedAndObjectiveEvidenceAreDistinguished() {
        val self=Planner.review(null,"math-008",day,85,0,listOf(1,3,7),"计算题").mastery
        assertTrue(Planner.stateLabel(StudySnapshot(),self,day).contains("自评"))
        val objectiveAttempt=PracticeAttempt("q1","t","math-008",day.toString(),85,0,"应用小测")
        val withObjective=StudySnapshot(attempts=listOf(objectiveAttempt))
        assertFalse(Planner.stateLabel(withObjective,self,day).contains("自评"))
        assertTrue(Planner.objectiveReviewCount(withObjective,"math-008")>=1)
    }

    // 5. 纸书推进：完成 1.1 后仍安排本节点的 1.2；两节都完成才进入下一节点。
    @Test fun completingFirstSectionStillSchedulesTheNextSection() {
        val n=node("cs-118","cs")
        val next=node("cs-119","cs")
        assertEquals(2,OwnedBooks.sectionCount(n.id))
        val afterFirst=BookProgress(n.id,sectionFinished=false,sectionIndex=0).afterSectionCompleted(2)
        assertEquals(1,afterFirst.sectionIndex)
        assertFalse("1.1 完成后不能标记整个节点完成",afterFirst.sectionFinished)
        val base=snapshot(listOf(n,next),180,(1..7).map{StudyAvailability("pm",it,840,1200)})
        val planning=base.copy(versions=base.versions+StudyPlanVersion("book-progress:${n.id}",1,Planner.RULE_VERSION,gson.toJson(afterFirst)))
        val plan=Planner.generate(planning,day,3)
        // 新日结构下 408 的内容排在 408 日：2026-10-18 是数学日，2026-10-19 是 408 日。
        assertTrue("应继续安排 cs-118 的 1.2",plan.tasks.any{it.nodeId==n.id})
        assertFalse("不应跳过 1.2 直接到 cs-119",plan.tasks.any{it.nodeId==next.id})

        val afterSecond=afterFirst.afterSectionCompleted(2)
        assertEquals(2,afterSecond.sectionIndex)
        assertTrue("最后一节完成后才算整个节点完成",afterSecond.sectionFinished)
        val done=base.copy(versions=base.versions+StudyPlanVersion("book-progress:${n.id}",1,Planner.RULE_VERSION,gson.toJson(afterSecond)))
        val later=Planner.generate(done,day,3)
        assertFalse("完成后不再安排 cs-118",later.tasks.any{it.nodeId==n.id})
        assertTrue("应进入下一节点 cs-119",later.tasks.any{it.nodeId==next.id})
    }

    // 6. 完整时段优先于锚点：上午 90 分钟、晚间只有 20 分钟时，英语应排上午。
    @Test fun fullBlockBeatsAnchorWhenEveningIsTooShort() {
        // 夹具补上词汇节点：新规则下英语每天 ≥30 分钟，词汇与阅读都在同一个预算里。
        val s=snapshot(listOf(node("english-129","english"),node("english-134","english")),45,listOf(StudyAvailability("am",7,540,630),StudyAvailability("night",7,1140,1160)))
        val p=Planner.generate(s,day,1)
        assertEquals(1,p.tasks.size)
        assertTrue("英语每天实际学习时间应 ≥ ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟",p.tasks.single().minutes>=IntensiveSchedule.ENGLISH_MIN_MINUTES)
        assertTrue("完整块应放在上午而不是只有 20 分钟的晚间",p.assignments.single().startMinute in 540..630)
    }

    // 7. 错题身份基于题目内容：同样题目换种子仍同一条；参数不同的变式可区分。
    @Test fun wrongIdentityIsStableAndVariantAware() {
        val same=QuizQuestion("a:1","题干 X",listOf("甲","乙","丙","丁"),listOf(2),"解析")
        val sameOtherId=QuizQuestion("b:99","题干 X",listOf("甲","乙","丙","丁"),listOf(2),"解析")
        assertEquals("内容相同应视为同一题",same.stableKey(),sameOtherId.stableKey())
        val variants=(0..40).map{AppliedQuiz.questions("cs-101",it).first()}
        assertTrue("参数不同的变式不能被合并",variants.map{it.stableKey()}.distinct().size>1)
    }
}
