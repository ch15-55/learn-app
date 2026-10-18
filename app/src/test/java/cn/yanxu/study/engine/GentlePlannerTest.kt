package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class GentlePlannerTest {
    private val day=LocalDate.of(2026,10,17)
    private val assets=File(requireNotNull(System.getProperty("yanxu.assets")))
    private val gson=Gson()
    private fun sample():StudySnapshot {
        val nodes=JsonParser.parseString(File(assets,"curriculum.json").readText()).asJsonObject.getAsJsonArray("nodes").map{gson.fromJson(it,SyllabusNode::class.java)}
        return StudySnapshot(profiles=listOf(UserProfile(startDate=day.toString(),onboarded=true)),nodes=nodes,
            availability=(1..7).flatMap{d->listOf(StudyAvailability("$d-a",d,540,720),StudyAvailability("$d-b",d,840,1020),StudyAvailability("$d-c",d,1140,1260))},
            versions=listOf(StudyPlanVersion(StudyProgram.ID,0,Planner.RULE_VERSION,gson.toJson(StudyProgram(startDate=day.toString())))))
    }
    @Test fun startsWithOneCompleteBookBlockAndRotatesFocus() {
        val s=sample();val p=Planner.generate(s,day,1)
        assertEquals(25,p.tasks.sumOf{it.minutes});assertEquals(1,p.tasks.size)
        assertEquals("math-008",p.tasks.single().nodeId)
        assertTrue(p.tasks.single().customSource.startsWith("书籍：张宇"))
        val week=Planner.generate(s,day,7)
        assertTrue(week.tasks.any{it.nodeId=="cs-097"});assertTrue(week.tasks.any{it.nodeId=="cs-118"})
        assertTrue(week.tasks.any{it.nodeId=="cpp-067"});assertTrue(week.tasks.any{it.nodeId=="english-129"})
    }
    @Test fun forecastsGrowByTwoMinutesButAnUnfinishedRealDayDoesNotIncrease() {
        val s=sample();val program=StudyProgram.from(s)!!
        val first=Planner.generate(s,day,1)
        assertEquals(27,program.minutes(s,day.plusDays(1),day))
        assertEquals(25,program.minutes(s.copy(tasks=first.tasks),day.plusDays(1),day.plusDays(1)))
        val finished=s.copy(tasks=first.tasks.map{it.copy(status="等待复习")})
        assertEquals(27,program.minutes(finished,day.plusDays(1),day.plusDays(1)))
        val forecast=Planner.generate(s,day,30)
        (0..29).forEach { i->val planned=forecast.tasks.filter{it.date==day.plusDays(i.toLong()).toString()};assertTrue(planned.sumOf{it.minutes}<=25+2*i);assertTrue(planned.all{it.minutes>=15}) }
    }
    @Test fun lowQuizScoreHoldsGrowthAndTheCeilingIsRespected() {
        val s=sample();val first=Planner.generate(s,day,1);val program=StudyProgram.from(s)!!
        val finished=first.tasks.map{it.copy(status="等待复习")}
        val attempt=PracticeAttempt("quiz",finished.first().id,finished.first().nodeId,day.toString(),40,0,"知识点小测")
        assertEquals(25,program.minutes(s.copy(tasks=finished,attempts=listOf(attempt)),day.plusDays(1),day.plusDays(1)))
        val history=(0L..99L).flatMap { d->finished.map{it.copy(id="${it.id}:$d",date=day.plusDays(d).toString())} }
        assertEquals(180,program.minutes(s.copy(tasks=history),day.plusDays(100),day.plusDays(100)))
    }
    @Test fun allDayUniversityCourseMovesEveryTinyTaskToTheEveningWithRealBreaks() {
        val s=sample().copy(courses=listOf(CourseSchedule("course","程序设计综合实训",7,510,1050,exactDate=day.plusDays(1).toString())))
        val p=Planner.generate(s,day.plusDays(1),1,asOfDate=day.plusDays(1))
        assertEquals(25,p.tasks.sumOf{it.minutes});assertTrue(p.assignments.all{it.startMinute>=1140})
        p.assignments.sortedBy{it.startMinute}.zipWithNext().forEach{assertTrue(it.second.startMinute-it.first.endMinute>=5)}
    }
    @Test fun coursesAndPastTimeCannotBeUsedAndRestDaysRemainEmpty() {
        val s=sample().copy(courses=listOf(CourseSchedule("c","实验",6,840,1020,exactDate=day.toString())))
        val p=Planner.generate(s,day,1,notBeforeMinute=900)
        assertTrue(p.assignments.all{it.startMinute>=1035})
        assertTrue(p.assignments.all{it.startMinute>=900})
        val rest=s.copy(availability=listOf(StudyAvailability("rest",6,0,1440,true)))
        assertTrue(Planner.generate(rest,day,1).tasks.isEmpty())
    }
    @Test fun fullBudgetGivesOneLongBlockPerSubject() {
        val base=sample()
        val program=gson.toJson(StudyProgram(startDate=day.toString(),initialMinutes=180,ceilingMinutes=600))
        val s=base.copy(versions=listOf(StudyPlanVersion(StudyProgram.ID,0,Planner.RULE_VERSION,program)))
        val p=Planner.generate(s,day,1)
        val subjectOf={t:LearningTask->s.nodes.first{n->n.id==t.nodeId}.subjectId}
        val math=p.tasks.filter{t->subjectOf(t)=="math"}
        assertTrue("180 分钟时数学应至少排出一小时",math.isNotEmpty() && math.maxOf{it.minutes}>=60)
        assertTrue("不应超出当天预算",p.tasks.sumOf{it.minutes}<=180)
        assertTrue("每块至少 15 分钟",p.tasks.all{it.minutes>=BlockPolicy.MIN_ANY})
        val perSubject=p.tasks.groupBy{t->subjectOf(t)}.mapValues{it.value.size}
        assertTrue("同一科目一天最多两块",perSubject.values.all{it<=BlockPolicy.MAX_BLOCKS_PER_SUBJECT})
        assertTrue("一天至少两科",perSubject.size>=2)
    }
    @Test fun tinyTaskStepsStayPositiveAndTheFiveQuestionsFitInsideItsBudget() {
        val s=sample();val p=Planner.generate(s,day,1)
        p.tasks.forEach { t->val guide=TaskGuide.forTask(t,s.nodes.first{it.id==t.nodeId});assertEquals(t.minutes,guide.steps.sumOf{it.minutes});assertTrue(guide.steps.all{it.minutes>=1});assertTrue(guide.steps.last().text.contains("5道小测"));assertTrue("五题小测不应超过7分钟",guide.steps.last().minutes in 5..7) }
    }
    @Test fun localMaterialLibraryIncludesVerifiedPageReferencesAndRealExercises() {
        val library=gson.fromJson(File(assets,"local_study_materials.json").readText(),LocalStudyLibrary::class.java)
        assertEquals(59,library.points.size);assertEquals(354,library.points.sumOf{it.examples.size})
        val first=library.points.first{it.code=="1.1"}
        assertEquals(5,first.firstPage);assertEquals(10,first.lastPage);assertEquals(8,first.examples.first().page)
        assertTrue(first.examples.first().stem.contains("以太网"))
        (118..128).forEach{assertTrue(library.forNode("cs-$it").isNotEmpty())}
    }
}
