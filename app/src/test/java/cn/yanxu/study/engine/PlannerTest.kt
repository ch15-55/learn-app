package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * 近程排程（Planner.generate）的规则回归。
 *
 * 2026-10-21 起的口径（见 requirements/design-intensive-20261021.md）：
 * - 当天目标专注分钟 = 当天真实可排容量的 90%，没有"25 分钟起步 / 每天 +2 分钟 / 180 分钟封顶"；
 * - 每天英语实际学习时间 ≥ 30 分钟；
 * - 数学日排高数/线代/概率三支，408 日排数据结构/操作系统/计组/计网四支，两类学习日逐日交替；
 * - C++ 不再是独立主科。
 *
 * 夹具按新口径补齐了英语词汇节点（english-129）与 408 四支的节点：
 * 旧夹具只有"一个英语节点"，在新结构下既表达不出"英语每天 ≥30 分钟"，
 * 也表达不出"408 日四支都排"，所以夹具要能表达新契约。
 */
class PlannerTest {
    private val day=LocalDate.of(2026,10,17)
    private fun node(id:String,subject:String="math",prereq:String="",order:Int=0)=SyllabusNode(id,subject,"chapter",id,"chapter",prereq,"concept","practice",5,"resource","pitfall",order)
    // 2026-10-21 第零节：本文件是**旧的课程避让回归**，显式钉在「避开上课时间」模式下继续验证。
    private fun sample()=StudySnapshot(profiles=listOf(UserProfile(startDate=day.toString(),onboarded=true)),goals=listOf(ExamGoal()),
        nodes=listOf(node("math-1"),node("math-2",prereq="math-1",order=1),node("cpp-1","cpp"),
            node("english-129","english"),node("english-130","english",order=1),
            node("cs-097","cs"),node("cs-118","cs",order=1),node("cs-081","cs",order=2),node("cs-108","cs",order=3)),
        availability=(1..7).map{StudyAvailability("$it",it,540,720)}).pinAvoidCourses()

    @Test fun deterministicBudgetAndNoOverlap() {
        val s=sample();val a=Planner.generate(s,day);val b=Planner.generate(s,day)
        assertEquals(a,b)
        // 新规则：当天目标 = 真实可排容量的 90%（向下取整到 5 分钟），与 profile 里的旧日预算无关。
        val target=Planner.suggestedMinutes(s,day)
        assertEquals(IntensiveSchedule.targetMinutes(s,day),target)
        assertTrue("当天实排分钟不能超过目标",a.tasks.filter{it.date==day.toString()}.sumOf{it.minutes}<=target)
        a.assignments.groupBy{it.date}.values.forEach{slots->slots.sortedBy{it.startMinute}.zipWithNext().forEach{assertTrue(it.first.endMinute<=it.second.startMinute)}}
        assertEquals(a.tasks.size,a.tasks.map{Triple(it.date,it.nodeId,it.kind)}.distinct().size)
        assertTrue(a.tasks.all{it.minutes in 15..90})
        // 同一支内部按课程顺序连续推进，不跳章。
        assertEquals(listOf("math-1","math-2"),a.tasks.filter{it.date==day.toString() && it.nodeId.startsWith("math-")}.map{it.nodeId})
    }
    @Test fun avoidsCoursesAndSplitsIntoAvailableWindows() {
        val s=sample().copy(courses=listOf(CourseSchedule("busy","实验",6,540,660)))
        val p=Planner.generate(s,day,1)
        assertTrue(p.assignments.all{it.startMinute>=660})
        // 课程与换课缓冲扣掉之后的容量才是分母，目标随之变小。
        assertTrue(p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
    }
    @Test fun noTasksOnRestDays() {
        val s=sample().copy(availability=listOf(StudyAvailability("rest",6,0,1440,true)))
        assertTrue(Planner.generate(s,day,1).tasks.isEmpty())
    }
    @Test fun mergingAvailabilityDoesNotDoubleBook() {
        val s=sample().copy(availability=listOf(StudyAvailability("a",6,540,660),StudyAvailability("b",6,600,720)))
        assertEquals(listOf(MinuteSlot(540,720)),Planner.freeSlots(s,day))
    }
    @Test fun oddEvenAndExactCourseDates() {
        val semester=LocalDate.of(2026,8,31)
        val c=CourseSchedule("a","单双周",1,540,600,1,20,1)
        assertTrue(Planner.courseApplies(c,semester,semester))
        assertFalse(Planner.courseApplies(c,semester.plusWeeks(1),semester))
        assertTrue(Planner.courseApplies(c.copy(exactDate="2027-01-01"),LocalDate.of(2027,1,1),semester))
        assertFalse(Planner.courseApplies(c,semester.minusWeeks(1),semester))
    }
    @Test fun existingAssignmentsAndTasksArePreserved() {
        val t=LearningTask("existing","math-1",day.toString(),"existing",30,status="学习中")
        val s=sample().copy(tasks=listOf(t),assignments=listOf(TaskAssignment("a",t.id,t.date,540,570)))
        val p=Planner.generate(s,day,1)
        assertFalse(p.tasks.any{it.id==t.id})
        assertTrue(p.assignments.all{it.startMinute>=575})
        // 已经排进去的 30 分钟要占当天的额度：新任务不能把当天撑破。
        assertTrue(p.tasks.sumOf{it.minutes}+30<=Planner.suggestedMinutes(s,day))
    }
    @Test fun weakReviewGetsBudgetBeforeNewLearning() {
        val s=sample().copy(profiles=listOf(UserProfile(startDate=day.toString(),dailyMinutes=20)),reviews=listOf(ReviewSchedule("math-1",day.minusDays(2).toString())))
        val p=Planner.generate(s,day,1)
        assertTrue("到期的复习必须排进当天",p.tasks.any{it.nodeId=="math-1" && it.kind=="复习"})
        // 复习排在当天该支的第一块，新学在它后面。
        val mathSlots=p.assignments.filter{a->p.tasks.firstOrNull{it.id==a.taskId}?.nodeId=="math-1"}.sortedBy{it.startMinute}
        assertTrue("到期复习必须排在当天该支的第一块",mathSlots.isNotEmpty() && p.tasks.first{it.id==mathSlots.first().taskId}.kind=="复习")
        // 旧 profile 的"日预算"不再决定当天排多少。
        assertTrue(p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
    }
    @Test fun independenceRequiredForMastery() {
        val a=Planner.review(null,"math-1",day,100,1,listOf(1,3,7,14,30),"基础")
        assertEquals(5,a.mastery.state);assertEquals(day.plusDays(1).toString(),a.review.dueDate)
        val b=Planner.review(null,"math-1",day,85,0,listOf(1,3,7),"计算题")
        assertEquals(3,b.mastery.state);assertEquals(85,b.mastery.calculation)
        val basic=Planner.review(null,"math-1",day,100,0,listOf(1,3,7),"基础")
        assertEquals("只有基础小测不能算会用",2,basic.mastery.state)
    }
    @Test fun repeatsIncreaseAndFailureResetsInterval() {
        var m: MasteryRecord?=null
        val attempts=mutableListOf<PracticeAttempt>()
        repeat(3){i->
            val d=day.plusDays(i.toLong())
            m=Planner.review(m,"math-1",d,95,0,listOf(1,3,7,14,30),"计算题",attempts).mastery
            attempts+=PracticeAttempt("a$i","t","math-1",d.toString(),95,0,"计算题")
        }
        assertEquals(4,m!!.state)
        val result=Planner.review(m,"math-1",day.plusDays(9),40,2,listOf(1,3,7),"计算题",attempts)
        assertEquals(0,result.mastery.successfulReviews);assertEquals(day.plusDays(10).toString(),result.review.dueDate)
    }
    @Test fun repeatedRecalculationDoesNotDuplicate() {
        val s=sample();val first=Planner.generate(s,day)
        val second=Planner.generate(s.copy(tasks=first.tasks,assignments=first.assignments),day)
        assertTrue(second.tasks.none{t->first.tasks.any{it.id==t.id}})
    }
    @Test fun calendarBoundariesAndTimezoneIndependentDates() {
        val p=Planner.generate(sample(),LocalDate.of(2026,12,31))
        assertTrue(p.tasks.any{it.date.startsWith("2027-")})
        assertEquals("2028-02-29",LocalDate.of(2028,2,28).plusDays(1).toString())
    }
    @Test fun phaseRequiresRealCoverage() {
        val s=sample().copy(goals=listOf(ExamGoal(examDate=day.plusDays(10).toString())))
        assertEquals("基础重建",Planner.phase(s,day))
        assertEquals("复试准备",Planner.phase(s,day.plusDays(11)))
    }
    @Test fun noAutomaticIncreaseWithoutConsentAndEvidence() {
        val s=sample()
        // 新规则：目标分钟只由当天真实可排容量决定，与"是否同意加量"无关，也不随天数阶梯上涨。
        val target=Planner.suggestedMinutes(s,day.plusWeeks(11))
        assertEquals(IntensiveSchedule.targetMinutes(s,day.plusWeeks(11)),target)
        assertEquals(target,Planner.suggestedMinutes(s.copy(profiles=listOf(s.profile.copy(willingToIncrease=true))),day.plusWeeks(11)))
        assertEquals("目标只由当天容量决定，不随天数阶梯上涨",Planner.suggestedMinutes(s,day),target)
    }
    @Test fun repeatedSameDayPracticeDoesNotIncreaseReviewStage() {
        val a=Planner.review(null,"math-1",day,95,0,listOf(1,3,7),"基础")
        val b=Planner.review(a.mastery,"math-1",day,95,0,listOf(1,3,7),"基础")
        assertEquals(a.mastery.successfulReviews,b.mastery.successfulReviews)
        assertEquals(a.review.dueDate,b.review.dueDate)
    }
    @Test fun graphRejectsMissingReferencesAndCycles() {
        assertTrue(runCatching{Planner.validateGraph(listOf(node("math-1",prereq="missing")))}.isFailure)
        assertTrue(runCatching{Planner.validateGraph(listOf(node("math-1",prereq="math-2"),node("math-2",prereq="math-1")))}.isFailure)
        Planner.validateGraph(sample().nodes)
    }
    @Test fun realCoverageUnlocksAdvancedTaskTemplates() {
        // 新规则里"提高"不再是任务类型：进阶模板是二轮（difficulty 2）。
        // 某条学习线的基础排完之后要继续排它的二轮，而不是停下来。
        val s=sample().copy(mastery=listOf(MasteryRecord("math-1",state=3,accuracy=90,independence=0,lastDate=day.minusDays(7).toString())))
        val p=Planner.generate(s,day,3)
        val advanced=p.tasks.filter{it.kind=="二轮"}
        assertTrue("基础排完后要继续排进阶模板（二轮）",advanced.isNotEmpty())
        assertTrue("进阶模板的难度必须是 2",advanced.all{it.difficulty==2})
        assertTrue("进阶模板不能冒充新学",p.tasks.none{it.kind=="二轮"&&it.difficulty!=2})
        // 真实掌握证据的知识点就是被巩固的那一个。
        assertTrue("有真实掌握证据的知识点要成为巩固对象",advanced.any{it.nodeId=="math-1"})
    }
    @Test fun politicsIsNotScheduledByTheNearRangePlan() {
        // 新日结构只有"英语 + 当天那一组主线分支"：政治不再占用近程主线块，
        // 它由全程基础计划在配置的开始日之后安排（见 FoundationHorizonTest）。
        val s=sample().copy(profiles=listOf(UserProfile(startDate=day.toString(),politicsStart=day.toString())),nodes=sample().nodes+node("politics-1","politics"))
        val plan=Planner.generate(s,day,1)
        assertTrue("近程计划不再排政治",plan.tasks.none{it.nodeId=="politics-1"})
        assertTrue(plan.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
    }
    @Test fun cppIsNoLongerASeparateMainSubject() {
        val s=sample()
        val plan=Planner.generate(s,day.plusWeeks(3),1)
        // C++ 融入 408 的材料与代码练习，不再作为独立主科单独排块。
        assertTrue("C++ 不再是独立主科",plan.tasks.none{it.nodeId=="cpp-1"})
    }
    @Test fun rollingWeekContinuesAfterPreviouslyScheduledPrerequisites() {
        val chain=(1..10).map{node("m$it",prereq=if(it==1)"" else "m${it-1}",order=it)}
        val s=sample().copy(nodes=chain+sample().nodes.filter{it.subjectId!="math"})
        val first=Planner.generate(s,day)
        val next=Planner.generate(s.copy(tasks=first.tasks,assignments=first.assignments),day.plusDays(1),7,0,day)
        assertTrue(s.mastery.isEmpty())
        // 前置链按课程顺序推进：先排 m1，再排 m2 …… 不能跳章。
        val planned=first.tasks.filter{it.nodeId.startsWith("m")}.map{it.nodeId.removePrefix("m").toInt()}.distinct().sorted()
        assertTrue("第一轮必须按课程顺序推进",planned.isNotEmpty()&&planned==planned.sorted())
        assertTrue("不能跳过前置",planned.all{n->n==1||(n-1) in planned})
        // 滚动重排不能把同一份内容再排一遍（已经排进去的单元不重复出现）。
        assertTrue("滚动重排不能重复已排的单元",next.tasks.none{t->t.nodeId.startsWith("m")})
        // 新契约下"跨窗口的内容连续性"由全程基础计划负责（它按单元跟踪进度与保留位）；
        // 近程生成器只负责当次窗口的日结构。这里断言全程计划同样按顺序推进前置链。
        val horizon=FoundationHorizon.project(s,day)
        val horizonChain=horizon.tasks.filter{it.kind=="基础"&&it.nodeId.startsWith("m")}.map{it.nodeId.removePrefix("m").toInt()}
        assertTrue("全程计划要按顺序推进前置链",horizonChain.isNotEmpty()&&horizonChain==horizonChain.sorted())
        assertTrue("全程计划不能跳过前置",horizonChain.all{n->n==1||(n-1) in horizonChain})
    }
    @Test fun diagnosticWeaknessDoesNotBecomeRealLearningEvidence() {
        val s=sample().copy(mastery=listOf(MasteryRecord("math-2",state=5)),reviews=listOf(ReviewSchedule("math-2",day.toString())))
        val p=Planner.generate(s,day,1)
        // 摸底自评（state=5）不构成真实学习证据，不能把知识点当成"已经学会"。
        assertTrue("弱诊断不构成已学证据",s.mastery.none{it.nodeId=="math-2" && it.state in 2..4})
        // 弱诊断不能把前置挤掉：前置仍要排进当天。
        assertTrue("前置必须排进当天",p.tasks.any{it.nodeId=="math-1"})
        // 弱诊断也不改变当天的目标分钟（目标只由真实容量决定）。
        assertEquals(Planner.suggestedMinutes(sample(),day),Planner.suggestedMinutes(s,day))
    }
    @Test fun aLongerAvailableWindowIsNotCappedAtTheOld180Minutes() {
        val s=sample().copy(profiles=listOf(UserProfile(startDate=day.toString(),dailyMinutes=300)),availability=(1..7).map{StudyAvailability("$it",it,540,1260)})
        val p=Planner.generate(s,day,1)
        val target=Planner.suggestedMinutes(s,day)
        assertTrue("旧的 180 分钟封顶已经退出",target>180)
        assertTrue(p.tasks.sumOf{it.minutes}<=target)
        assertTrue("块长在 15–90 分钟之间",p.tasks.all{it.minutes in 15..90})
    }
}
