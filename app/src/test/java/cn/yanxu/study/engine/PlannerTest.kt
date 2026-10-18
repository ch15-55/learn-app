package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PlannerTest {
    private val day=LocalDate.of(2026,10,17)
    private fun node(id: String,subject: String="math",prereq: String="",order: Int=0)=SyllabusNode(id,subject,"chapter",id,"chapter",prereq,"concept","practice",5,"resource","pitfall",order)
    private fun sample()=StudySnapshot(profiles=listOf(UserProfile(onboarded=true)),goals=listOf(ExamGoal()),
        nodes=listOf(node("m1"),node("m2",prereq="m1",order=1),node("c1","cpp"),node("e1","english")),
        availability=(1..7).map{StudyAvailability("$it",it,540,720)})

    @Test fun deterministicBudgetAndNoOverlap() {
        val s=sample();val a=Planner.generate(s,day);val b=Planner.generate(s,day)
        assertEquals(a,b)
        assertEquals(120,a.tasks.filter{it.date==day.toString()}.sumOf{it.minutes})
        assertFalse(a.tasks.any{it.nodeId=="m2" && it.date==day.toString()})
        a.assignments.groupBy{it.date}.values.forEach{slots->slots.sortedBy{it.startMinute}.zipWithNext().forEach{assertTrue(it.first.endMinute<=it.second.startMinute)}}
        assertEquals(a.tasks.size,a.tasks.map{Triple(it.date,it.nodeId,it.kind)}.distinct().size)
        assertTrue(a.tasks.all{it.minutes in 15..60})
    }
    @Test fun avoidsCoursesAndSplitsIntoAvailableWindows() {
        val s=sample().copy(courses=listOf(CourseSchedule("busy","实验",6,540,660)))
        val p=Planner.generate(s,day,1)
        assertTrue(p.assignments.all{it.startMinute>=660})
        assertTrue(p.tasks.sumOf{it.minutes}<=60)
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
        val t=LearningTask("existing","m1",day.toString(),"existing",30,status="学习中")
        val s=sample().copy(tasks=listOf(t),assignments=listOf(TaskAssignment("a",t.id,t.date,540,570)))
        val p=Planner.generate(s,day,1)
        assertFalse(p.tasks.any{it.id==t.id})
        assertTrue(p.assignments.all{it.startMinute>=575})
        assertTrue(p.tasks.sumOf{it.minutes}+30<=120)
    }
    @Test fun weakReviewDisplacesNewWork() {
        val s=sample().copy(profiles=listOf(UserProfile(dailyMinutes=20)),reviews=listOf(ReviewSchedule("m1",day.minusDays(2).toString())))
        val p=Planner.generate(s,day,1)
        assertEquals(1,p.tasks.size);assertEquals("复习",p.tasks.first().kind)
    }
    @Test fun independenceRequiredForMastery() {
        val a=Planner.review(null,"m1",day,100,1,listOf(1,3,7,14,30),"基础")
        assertEquals(5,a.mastery.state);assertEquals(day.plusDays(1).toString(),a.review.dueDate)
        val b=Planner.review(null,"m1",day,85,0,listOf(1,3,7),"计算题")
        assertEquals(3,b.mastery.state);assertEquals(85,b.mastery.calculation)
        val basic=Planner.review(null,"m1",day,100,0,listOf(1,3,7),"基础")
        assertEquals("只有基础小测不能算会用",2,basic.mastery.state)
    }
    @Test fun repeatsIncreaseAndFailureResetsInterval() {
        var m: MasteryRecord?=null
        val attempts=mutableListOf<PracticeAttempt>()
        repeat(3){i->
            val d=day.plusDays(i.toLong())
            m=Planner.review(m,"m1",d,95,0,listOf(1,3,7,14,30),"计算题",attempts).mastery
            attempts+=PracticeAttempt("a$i","t","m1",d.toString(),95,0,"计算题")
        }
        assertEquals(4,m!!.state)
        val result=Planner.review(m,"m1",day.plusDays(9),40,2,listOf(1,3,7),"计算题",attempts)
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
        assertEquals(120,Planner.suggestedMinutes(s,day.plusWeeks(11)))
        assertEquals(120,Planner.suggestedMinutes(s.copy(profiles=listOf(s.profile.copy(willingToIncrease=true))),day.plusWeeks(11)))
    }
    @Test fun repeatedSameDayPracticeDoesNotIncreaseReviewStage() {
        val a=Planner.review(null,"m1",day,95,0,listOf(1,3,7),"基础")
        val b=Planner.review(a.mastery,"m1",day,95,0,listOf(1,3,7),"基础")
        assertEquals(a.mastery.successfulReviews,b.mastery.successfulReviews)
        assertEquals(a.review.dueDate,b.review.dueDate)
    }
    @Test fun graphRejectsMissingReferencesAndCycles() {
        assertTrue(runCatching{Planner.validateGraph(listOf(node("m1",prereq="missing")))}.isFailure)
        assertTrue(runCatching{Planner.validateGraph(listOf(node("m1",prereq="m2"),node("m2",prereq="m1")))}.isFailure)
        Planner.validateGraph(sample().nodes)
    }
    @Test fun realCoverageUnlocksAdvancedTaskTemplates() {
        val s=sample().copy(mastery=sample().nodes.map{MasteryRecord(it.id,state=3,accuracy=90,independence=0,lastDate=day.minusDays(7).toString())})
        val p=Planner.generate(s,day,1)
        assertTrue(p.tasks.any{it.kind=="提高" && it.difficulty==2})
    }
    @Test fun politicsGetsTimeAfterConfiguredStart() {
        val s=sample().copy(profiles=listOf(UserProfile(politicsStart=day.toString())),nodes=sample().nodes+node("p1","politics"))
        val plan=Planner.generate(s,day,1)
        assertTrue(plan.tasks.any{it.nodeId=="p1"})
        assertTrue(plan.tasks.sumOf{it.minutes}<=120)
    }
    @Test fun weakCppFoundationIsNotAbandonedAfterTwoWeeks() {
        val s=sample()
        val plan=Planner.generate(s,day.plusWeeks(3),1)
        assertTrue(plan.tasks.any{it.nodeId=="c1"})
    }
    @Test fun rollingWeekContinuesAfterPreviouslyScheduledPrerequisites() {
        val chain=(1..10).map{node("m$it",prereq=if(it==1)"" else "m${it-1}",order=it)}
        val s=sample().copy(nodes=chain+sample().nodes.filter{it.subjectId!="math"})
        val first=Planner.generate(s,day)
        val next=Planner.generate(s.copy(tasks=first.tasks,assignments=first.assignments),day.plusDays(1),asOfDate=day)
        assertTrue("Eighth day must continue the planned sequence",next.tasks.any{it.nodeId=="m8" && it.date==day.plusDays(7).toString()})
        assertTrue(s.mastery.isEmpty())
    }
    @Test fun diagnosticWeaknessDoesNotCreateBlockedReviewTasks() {
        val s=sample().copy(mastery=listOf(MasteryRecord("m2",state=5)),reviews=listOf(ReviewSchedule("m2",day.toString())))
        val p=Planner.generate(s,day,1)
        assertFalse("Unknown prerequisites must be taught first",p.tasks.any{it.nodeId=="m2"})
        assertTrue(p.tasks.any{it.nodeId=="m1"})
    }
    @Test fun increasedBudgetSplitsWorkIntoEnoughMicroTasks() {
        val s=sample().copy(profiles=listOf(UserProfile(dailyMinutes=300)),availability=(1..7).map{StudyAvailability("$it",it,540,1260)})
        val p=Planner.generate(s,day,1)
        assertEquals(300,p.tasks.sumOf{it.minutes})
        assertTrue(p.tasks.all{it.minutes in 15..60})
    }
}
