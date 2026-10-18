package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DailyScheduleTest {
    private val day=LocalDate.of(2026,10,17)
    private fun node(id:String,subject:String)=SyllabusNode(id,subject,"","$subject 基础","基础","","目标","基础练习",5,"已有教材","边界条件",1)
    private fun sample()=StudySnapshot(profiles=listOf(UserProfile(onboarded=true)),nodes=listOf(node("m","math"),node("c","cpp"),node("e","english")),
        availability=(1..7).flatMap{d->listOf(StudyAvailability("$d-a",d,540,720),StudyAvailability("$d-b",d,840,1020),StudyAvailability("$d-c",d,1140,1260))})
    private fun totals(s:StudySnapshot,p:GeneratedPlan)=p.tasks.groupBy{t->s.nodes.first{it.id==t.nodeId}.subjectId}.mapValues{it.value.sumOf{t->t.minutes}}

    @Test fun screenshotWeakCppDiagnosticStillGetsFull120Minutes() {
        val s=sample().copy(mastery=listOf(MasteryRecord("c",state=5,basis="摸底自评")))
        val p=Planner.generate(s,day,1)
        assertEquals(mapOf("math" to 60,"cpp" to 40,"english" to 20),totals(s,p))
        assertFalse(p.tasks.any{it.nodeId=="c" && it.kind=="复习"})
    }
    @Test fun clearDayUsesMorningMathAfternoonCodingAndEveningEnglish() {
        val s=sample();val p=Planner.generate(s,day,1)
        p.assignments.forEach{a->
            val subject=s.nodes.first{it.id==p.tasks.first{t->t.id==a.taskId}.nodeId}.subjectId
            assertTrue("$subject was crowded into the wrong part of the day",when(subject){"math"->a.endMinute<=720;"cpp"->a.startMinute>=840 && a.endMinute<=1020;else->a.startMinute>=1140})
        }
    }
    @Test fun reviewUsesItsOwnSubjectBudgetInsteadOfRemovingAnotherSubject() {
        val s=sample().copy(mastery=listOf(MasteryRecord("m",state=2)),reviews=listOf(ReviewSchedule("m",day.toString())))
        val p=Planner.generate(s,day,1)
        assertEquals(mapOf("math" to 60,"cpp" to 40,"english" to 20),totals(s,p))
        assertTrue(p.tasks.any{it.kind=="复习"})
    }
    @Test fun courseBuffersAndTaskBreaksAreRespected() {
        val s=sample().copy(courses=listOf(CourseSchedule("class","课程",6,600,660)))
        val p=Planner.generate(s,day,1)
        assertEquals(120,p.tasks.sumOf{it.minutes})
        assertTrue(p.assignments.all{it.endMinute<=585 || it.startMinute>=675})
        p.assignments.sortedBy{it.startMinute}.zipWithNext().forEach{assertTrue(it.second.startMinute-it.first.endMinute>=5)}
    }
    @Test fun usesAnotherWindowWhenPreferredMorningIsOccupied() {
        val s=sample().copy(courses=listOf(CourseSchedule("class","整上午课程",6,510,720)))
        val p=Planner.generate(s,day,1)
        assertEquals(120,p.tasks.sumOf{it.minutes})
        assertTrue(p.assignments.all{it.startMinute>=735})
    }
    @Test fun todayNeverSchedulesInThePast() {
        val p=Planner.generate(sample(),day,2,notBeforeMinute=1003)
        assertTrue(p.assignments.filter{it.date==day.toString()}.all{it.startMinute>=1003})
        assertTrue("Tomorrow must retain its morning window",p.assignments.any{it.date==day.plusDays(1).toString() && it.startMinute<720})
    }
    @Test fun shortBusyDayReducesLoadWithoutSkippingAllSubjectsNeedlessly() {
        val s=sample().copy(availability=listOf(StudyAvailability("only",6,1140,1200)))
        val p=Planner.generate(s,day,1)
        assertEquals(50,p.tasks.sumOf{it.minutes})
        assertEquals(setOf("math","cpp","english"),totals(s,p).keys)
        assertTrue(p.assignments.all{it.startMinute>=1140 && it.endMinute<=1200})
    }
    @Test fun consolidationStillProducesUsefulWorkAfterTheFirstForecastDay() {
        val p=Planner.generate(sample(),day,7)
        assertEquals(7,p.tasks.groupBy{it.date}.size)
        assertTrue(p.tasks.groupBy{it.date}.values.all{ts->ts.sumOf{it.minutes}==120})
    }
    @Test fun shortEveningWindowDoesNotWasteTheRemainderOfTheDay() {
        val s=sample().copy(availability=listOf(StudyAvailability("day",6,540,640),StudyAvailability("night",6,1140,1155)))
        val p=Planner.generate(s,day,1)
        assertEquals(105,p.tasks.sumOf{it.minutes})
        assertEquals(15,totals(s,p)["english"])
        assertTrue(p.tasks.all{it.minutes in 15..60})
    }
    @Test fun missedPastWorkDoesNotUnlockTodaysPrerequisites() {
        val s=sample().copy(nodes=sample().nodes+node("m2","math").copy(prerequisites="m",order=2),
            tasks=listOf(LearningTask("old","m",day.minusDays(1).toString(),"未完成",30)))
        val p=Planner.generate(s,day,1,asOfDate=day)
        assertFalse(p.tasks.any{it.nodeId=="m2"});assertTrue(p.tasks.any{it.nodeId=="m"})
    }
    @Test fun taskGuideMatchesDurationAndDoesNotRepeatWholeLessonsForExercises() {
        val n=node("m","math")
        for(minutes in 15..60)for(kind in listOf("理解","练习","复习","订正")) {
            val guide=TaskGuide.forTask(LearningTask("x","m",day.toString(),"标题",minutes,kind),n)
            assertEquals(minutes,guide.steps.sumOf{it.minutes});assertEquals(5,guide.steps.size)
            assertTrue(guide.steps.all{it.minutes>0})
        }
        val base=LearningTask("x","m",day.toString(),"标题",30,"理解")
        assertNotEquals(TaskGuide.forTask(base,n).steps,TaskGuide.forTask(base.copy(kind="练习"),n).steps)
    }
}
