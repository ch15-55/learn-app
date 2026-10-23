package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/**
 * 近程生成器（Planner.generate → GentlePlanner）的规则回归。
 *
 * 2026-10-21 起的口径（见 requirements/design-intensive-20261021.md）：
 * - 没有"25 分钟起步 / 每天 +2 分钟 / 180 分钟封顶"：StudyProgram 的三个旧字段只保留兼容读取；
 * - 当天目标 = 真实可排容量的 90%；
 * - 英语每天 ≥30 分钟；数学日三支、408 日四支都排，两类学习日逐日交替；
 * - 块数上限按**子学习线**计数，不按 subjectId。
 */
class GentlePlannerTest {
    private val day=LocalDate.of(2026,10,19)
    private val assets=File(requireNotNull(System.getProperty("yanxu.assets")))
    private val gson=Gson()
    // 2026-10-21 第零节：本文件是**旧的课程避让回归**，显式钉在「避开上课时间」模式下继续验证。
    private fun sample():StudySnapshot {
        val nodes=JsonParser.parseString(File(assets,"curriculum.json").readText()).asJsonObject.getAsJsonArray("nodes").map{gson.fromJson(it,SyllabusNode::class.java)}
        return StudySnapshot(profiles=listOf(UserProfile(startDate=day.toString(),onboarded=true)),nodes=nodes,
            availability=(1..7).flatMap{d->listOf(StudyAvailability("$d-a",d,540,720),StudyAvailability("$d-b",d,840,1020),StudyAvailability("$d-c",d,1140,1260))},
            versions=listOf(StudyPlanVersion(StudyProgram.ID,0,Planner.RULE_VERSION,gson.toJson(StudyProgram(startDate=day.toString()))))).pinAvoidCourses()
    }
    private fun trackOf(s:StudySnapshot,nodeId:String)=IntensiveSchedule.trackOf(s.nodes.first{it.id==nodeId})
    @Test fun oneDayCoversEnglishAndAllThreeMathBranches() {
        val s=sample();val p=Planner.generate(s,day,1)
        // 英语先保底 30 分钟实质学习。
        assertTrue("英语每天实际学习时间应 ≥ ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟",p.tasks.filter{it.nodeId.startsWith("english-")}.sumOf{it.minutes}>=IntensiveSchedule.ENGLISH_MIN_MINUTES)
        // 数学日三支都排：不能"今天只学高数、明天才学线代"；每支至少一个 ≥15 分钟的整块。
        val perTrack=p.tasks.groupBy{trackOf(s,it.nodeId)}.mapValues{it.value.sumOf{t->t.minutes}}
        IntensiveSchedule.MATH_TRACKS.forEach{track->
            assertTrue("数学日缺少分支 $track：$perTrack",(perTrack[track]?:0)>=IntensiveSchedule.MIN_BLOCK)
        }
        // 块是能做完的整块，不是一堆碎片。
        assertTrue(p.tasks.all{it.minutes in 15..90})
        // 当天实排分钟 ≤ 容量 × 0.9。
        assertTrue(p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
    }
    @Test fun theWeekAlternatesMathAndCsDays() {
        val s=sample();val week=Planner.generate(s,day,7)
        assertTrue(week.tasks.any{it.nodeId=="cs-097"});assertTrue(week.tasks.any{it.nodeId=="cs-118"})
        assertTrue(week.tasks.any{it.nodeId=="english-129"})
        // 学习日类型逐日交替：锚点当天是数学日。
        val kinds=(0..6).map{IntensiveSchedule.dayKind(s,day.plusDays(it.toLong()))}
        assertEquals(IntensiveSchedule.DayKind.MATH,kinds[0])
        assertEquals(IntensiveSchedule.DayKind.CS,kinds[1])
        // 408 日四支都排。
        val csTracks=week.tasks.filter{it.date==day.plusDays(1).toString()}.map{trackOf(s,it.nodeId)}.toSet()
        assertTrue("408 日四支都要排：$csTracks",csTracks.containsAll(IntensiveSchedule.CS_TRACKS))
    }
    @Test fun theTargetFollowsRealCapacityAndNeverGrowsByTwoMinutes() {
        val s=sample();val program=StudyProgram.from(s)!!
        val first=Planner.generate(s,day,1)
        // 新规则：目标分钟 = 当天真实可排容量的 90%，不再"每天 +2 分钟"。
        assertEquals(IntensiveSchedule.targetMinutes(s,day.plusDays(1)),program.minutes(s,day.plusDays(1),day))
        assertEquals(program.minutes(s,day.plusDays(1),day),program.minutes(s,day.plusDays(30),day.plusDays(30)))
        // 做没做完、有没有到期复习，都不改变当天的目标。
        val finished=s.copy(tasks=first.tasks.map{it.copy(status="等待复习")})
        assertEquals(program.minutes(s,day.plusDays(1),day),program.minutes(finished,day.plusDays(1),day.plusDays(1)))
        val forecast=Planner.generate(s,day,30)
        (0..29).forEach { i->
            val d=day.plusDays(i.toLong())
            val planned=forecast.tasks.filter{it.date==d.toString()}
            assertTrue("$d 实排分钟不能超过当天目标",planned.sumOf{it.minutes}<=IntensiveSchedule.targetMinutes(s,d))
            assertTrue(planned.all{it.minutes>=15})
        }
    }
    @Test fun quizScoreAndHistoryDoNotChangeTheCapacityDrivenTarget() {
        val s=sample();val first=Planner.generate(s,day,1);val program=StudyProgram.from(s)!!
        val finished=first.tasks.map{it.copy(status="等待复习")}
        val attempt=PracticeAttempt("quiz",finished.first().id,finished.first().nodeId,day.toString(),40,0,"知识点小测")
        // 小测低分不再"按住加量"：目标只由当天真实容量决定。
        assertEquals(program.minutes(s,day.plusDays(1),day),program.minutes(s.copy(tasks=finished,attempts=listOf(attempt)),day.plusDays(1),day.plusDays(1)))
        // 旧的 180 分钟封顶已经退出：历史再长也不会被封顶。
        val history=(0L..99L).flatMap { d->finished.map{it.copy(id="${it.id}:$d",date=day.plusDays(d).toString())} }
        val target=program.minutes(s.copy(tasks=history),day.plusDays(100),day.plusDays(100))
        assertEquals(IntensiveSchedule.targetMinutes(s,day.plusDays(100)),target)
        assertTrue("旧的 180 分钟封顶已经退出",target>180)
    }
    @Test fun allDayUniversityCourseMovesEveryTaskToTheEveningWithRealBreaks() {
        val s=sample().copy(courses=listOf(CourseSchedule("course","程序设计综合实训",7,510,1050,exactDate=day.plusDays(1).toString())))
        val p=Planner.generate(s,day.plusDays(1),1,asOfDate=day.plusDays(1))
        // 上课时间不能变成学习时间：只剩晚间那一段窗口。
        assertTrue(p.assignments.all{it.startMinute>=1140})
        assertTrue(p.assignments.all{it.endMinute<=1260})
        p.assignments.sortedBy{it.startMinute}.zipWithNext().forEach{assertTrue(it.second.startMinute-it.first.endMinute>=5)}
        assertTrue(p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day.plusDays(1)))
    }
    @Test fun coursesAndPastTimeCannotBeUsedAndRestDaysRemainEmpty() {
        val s=sample().copy(courses=listOf(CourseSchedule("c","实验",6,840,1020,exactDate=day.toString())))
        val p=Planner.generate(s,day,1,notBeforeMinute=900)
        assertTrue(p.assignments.all{it.startMinute>=1035})
        assertTrue(p.assignments.all{it.startMinute>=900})
        val rest=s.copy(availability=listOf(StudyAvailability("rest",6,0,1440,true)))
        assertTrue(Planner.generate(rest,day,1).tasks.isEmpty())
    }
    @Test fun theBudgetComesFromRealCapacityNotFromTheOldProgramFields() {
        val base=sample()
        // 旧字段（initialMinutes / ceilingMinutes）只保留兼容读取，不再决定当天排多少。
        val legacy=gson.toJson(StudyProgram(startDate=day.toString(),initialMinutes=180,ceilingMinutes=600))
        val s=base.copy(versions=listOf(StudyPlanVersion(StudyProgram.ID,0,Planner.RULE_VERSION,legacy)))
        val p=Planner.generate(s,day,1)
        val target=Planner.suggestedMinutes(s,day)
        assertTrue("旧的 180 分钟封顶已经退出",target>180)
        assertTrue("实排分钟不能超过当天目标",p.tasks.sumOf{it.minutes}<=target)
        assertTrue("每块至少 15 分钟",p.tasks.all{it.minutes>=BlockPolicy.MIN_ANY})
        assertTrue("块长在 15–90 分钟之间",p.tasks.all{it.minutes in 15..90})
        // 数学日三支各至少一个 ≥15 分钟的整块：不能再按 subjectId 把三支当成一项。
        val tracks=p.tasks.map{trackOf(base,it.nodeId)}.toSet()
        assertTrue("数学日三支都要排：$tracks",tracks.containsAll(IntensiveSchedule.MATH_TRACKS))
        // 块与块之间至少留 Planner.BREAK_MINUTES 的休息，且不越出可用窗口。
        p.assignments.sortedBy{it.startMinute}.zipWithNext().forEach{assertTrue(it.second.startMinute-it.first.endMinute>=Planner.BREAK_MINUTES)}
        // 一天至少两类学习内容：英语 + 当天主线。
        assertTrue(p.tasks.map{t->base.nodes.first{it.id==t.nodeId}.subjectId}.toSet().size>=2)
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
