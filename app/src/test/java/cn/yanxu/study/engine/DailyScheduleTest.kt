package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * 近程日结构的规则回归。
 *
 * 2026-10-21 起的口径（见 requirements/design-intensive-20261021.md）：
 * - 每天英语实际学习时间 ≥ 30 分钟；
 * - 数学日排高数/线代/概率三支，408 日排数据结构/操作系统/计组/计网四支，两类学习日逐日交替；
 * - 当天目标专注分钟 = 当天真实可排容量的 90%（课程、换课缓冲、用户挡期、已过去时间都先扣掉）；
 * - 休息单独占时，块与块之间留 Planner.BREAK_MINUTES；
 * - C++ 不再是独立主科。
 *
 * 夹具按新口径补齐了英语词汇（english-129）、阅读（english-130）与 408 四支节点：
 * 旧夹具只有 math/cpp/english 三个科目，在新结构下表达不出"英语每天 ≥30 分钟"
 * 与"408 日四支都排"，因此夹具必须能表达新契约。
 */
class DailyScheduleTest {
    private val day=LocalDate.of(2026,10,19)
    private fun node(id:String,subject:String)=SyllabusNode(id,subject,"","$subject 基础","基础","","目标","基础练习",5,"已有教材","边界条件",1)
    // 2026-10-21 第零节：排程默认口径改为「每天没有课」，本文件是**旧的课程避让回归**，
    // 因此显式钉在「避开上课时间」模式下继续验证，断言一律不改。
    private fun sample()=StudySnapshot(profiles=listOf(UserProfile(startDate=day.toString(),onboarded=true)),
        nodes=listOf(node("math-1","math"),node("math-049","math"),node("math-057","math"),node("cpp-1","cpp"),
            node("english-129","english"),node("english-130","english"),
            node("cs-097","cs"),node("cs-118","cs"),node("cs-081","cs"),node("cs-108","cs")),
        availability=(1..7).flatMap{d->listOf(StudyAvailability("$d-a",d,540,720),StudyAvailability("$d-b",d,840,1020),StudyAvailability("$d-c",d,1140,1260))}).pinAvoidCourses()
    private fun totals(s:StudySnapshot,p:GeneratedPlan)=p.tasks.groupBy{t->s.nodes.first{it.id==t.nodeId}.subjectId}.mapValues{it.value.sumOf{t->t.minutes}}
    private fun trackOf(s:StudySnapshot,nodeId:String)=IntensiveSchedule.trackOf(s.nodes.first{it.id==nodeId})
    private fun englishMinutes(s:StudySnapshot,p:GeneratedPlan)=p.tasks.filter{it.nodeId.startsWith("english-")}.sumOf{it.minutes}

    @Test fun everyStudyDayMeetsTheIntensiveContract() {
        val s=sample();val p=Planner.generate(s,day,7)
        p.tasks.groupBy{it.date}.forEach{(d,ts)->
            val date=LocalDate.parse(d)
            // 1) 每天英语实际学习时间 ≥ 30 分钟。
            assertTrue("$d 英语只有 ${ts.filter{it.nodeId.startsWith("english-")}.sumOf{it.minutes}} 分钟，应 ≥ ${IntensiveSchedule.ENGLISH_MIN_MINUTES}",
                ts.filter{it.nodeId.startsWith("english-")}.sumOf{it.minutes}>=IntensiveSchedule.ENGLISH_MIN_MINUTES)
            // 2) 当天那一组分支每支至少一个 ≥15 分钟的整块。
            val kind=IntensiveSchedule.dayKind(s,date)
            if(kind==IntensiveSchedule.DayKind.EXTEND){
                // 2026-10-23：周末是拓展日。英语保底照旧，但"这一组分支"的合同换成
                // "当天该上的几门拓展课都排上了"；考研主线的合同只在工作日适用。
                val dayCourses=WeekendCourses.coursesOn(date.dayOfWeek).map{it.id}.toSet()
                val placedTracks=ts.map{FoundationHorizon.sourceField(it.customSource,"学习线")}.toSet()
                assertTrue("$d 拓展日没有排到拓展课程：$placedTracks",placedTracks.any{it in dayCourses})
                assertTrue("$d 拓展日没有满足英语保底",ts.filter{it.nodeId.startsWith("english-")}.sumOf{it.minutes}>=IntensiveSchedule.ENGLISH_MIN_MINUTES)
                assertTrue("$d 实排分钟超过当天目标",ts.sumOf{it.minutes}<=Planner.suggestedMinutes(s,date))
                return@forEach
            }
            val required=IntensiveSchedule.tracksOf(kind)
            val perTrack=ts.groupBy{t->IntensiveSchedule.trackOf(s.nodes.first{it.id==t.nodeId})}
            required.forEach{track->
                val minutes=perTrack[track]?.sumOf{it.minutes} ?: 0
                assertTrue("$d ${kind.name} 日缺少分支 $track（只排了 $minutes 分钟）",minutes>=IntensiveSchedule.MIN_BLOCK)
            }
            // 3) 当天实排分钟 ≤ 容量 × 0.9。
            assertTrue("$d 实排分钟超过当天目标",ts.sumOf{it.minutes}<=Planner.suggestedMinutes(s,date))
        }
        // 4) 块与块之间至少 5 分钟休息，不越窗、不侵占课程。
        p.assignments.groupBy{it.date}.forEach{(d,slots)->
            val date=LocalDate.parse(d)
            val windows=Planner.freeSlots(s,date)
            slots.sortedBy{it.startMinute}.zipWithNext().forEach{
                assertTrue("$d 块与块之间要留 ${Planner.BREAK_MINUTES} 分钟休息",it.second.startMinute-it.first.endMinute>=Planner.BREAK_MINUTES)
            }
            slots.forEach{a->assertTrue("$d 任务 ${a.taskId} 不在可用空档内",windows.any{w->a.startMinute>=w.start&&a.endMinute<=w.end})}
        }
        // 5) 放不下的内容只在内部通道里有精确原因，不进前台说明。
        assertFalse("待安排不能进前台说明",p.notes.any{it.contains("待安排")})
    }
    @Test fun weakCppDiagnosticIsNoLongerASeparateMainSubject() {
        val s=sample().copy(mastery=listOf(MasteryRecord("cpp-1",state=5,basis="摸底自评")))
        val p=Planner.generate(s,day,1)
        // C++ 融入 408，不再是独立主科，弱诊断也不单独占主线块。
        assertTrue("C++ 不再是独立主科",p.tasks.none{it.nodeId=="cpp-1"})
        // 但当天的英语与主线支照排，目标仍按真实容量的 90% 给。
        assertTrue("英语每天都要有实质安排",englishMinutes(s,p)>=IntensiveSchedule.ENGLISH_MIN_MINUTES)
        assertTrue(p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
    }
    @Test fun clearDayPutsMathInTheMorningAndEnglishInTheEvening() {
        val s=sample();val p=Planner.generate(s,day,1)
        p.assignments.forEach{a->
            val t=p.tasks.first{it.id==a.taskId}
            when(s.nodes.first{it.id==t.nodeId}.subjectId){
                "math"->assertTrue("数学应排在上午或下午，不进英语的晚间时段",a.startMinute<1140)
                "english"->assertTrue("英语应排在晚间",a.startMinute>=1140)
            }
        }
    }
    @Test fun reviewUsesItsOwnBranchBudgetInsteadOfRemovingAnotherBranch() {
        val s=sample().copy(mastery=listOf(MasteryRecord("math-1",state=2)),reviews=listOf(ReviewSchedule("math-1",day.toString())))
        val p=Planner.generate(s,day,1)
        assertTrue("到期复习要排进去",p.tasks.any{it.kind=="复习"})
        // 复习占用自己那一支的份额，不挤掉英语。
        assertTrue("复习不能挤掉英语",englishMinutes(s,p)>=IntensiveSchedule.ENGLISH_MIN_MINUTES)
        assertTrue(p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
    }
    @Test fun courseBuffersAndTaskBreaksAreRespected() {
        val s=sample().copy(courses=listOf(CourseSchedule("class","课程",1,600,660)))
        val p=Planner.generate(s,day,1)
        val target=Planner.suggestedMinutes(s,day)
        val actual=p.tasks.sumOf{it.minutes}
        assertTrue("实排分钟不能超过当天目标",actual<=target)
        assertTrue("没排满必须有内部原因",actual==target || p.infeasible.any{it.contains(day.toString())})
        assertTrue(p.assignments.all{it.endMinute<=585 || it.startMinute>=675})
        p.assignments.sortedBy{it.startMinute}.zipWithNext().forEach{assertTrue(it.second.startMinute-it.first.endMinute>=5)}
    }
    @Test fun usesAnotherWindowWhenPreferredMorningIsOccupied() {
        val s=sample().copy(courses=listOf(CourseSchedule("class","整上午课程",1,510,720)))
        val p=Planner.generate(s,day,1)
        assertTrue("上午被课程占满时只能用后面的窗口",p.assignments.all{it.startMinute>=735})
        assertTrue(p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
    }
    @Test fun todayNeverSchedulesInThePast() {
        val p=Planner.generate(sample(),day,2,notBeforeMinute=1003)
        assertTrue(p.assignments.filter{it.date==day.toString()}.all{it.startMinute>=1003})
        // 明天是 408 日：四支都要排；今天的 notBefore 不影响明天。
        val tomorrow=day.plusDays(1)
        val tomorrowTasks=p.tasks.filter{it.date==tomorrow.toString()}
        assertTrue("408 日必须排学习任务",tomorrowTasks.isNotEmpty())
        assertTrue("408 日四支都要排",tomorrowTasks.map{trackOf(sample(),it.nodeId)}.toSet().containsAll(IntensiveSchedule.CS_TRACKS))
    }
    @Test fun shortBusyDayReducesLoadWithoutSkippingAllSubjectsNeedlessly() {
        val s=sample().copy(availability=listOf(StudyAvailability("only",1,1140,1200)))
        val p=Planner.generate(s,day,1)
        assertTrue("当天目标按真实容量算",p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
        assertTrue("短窗口也要保住英语保底",englishMinutes(s,p)>=IntensiveSchedule.ENGLISH_MIN_MINUTES)
        assertTrue(p.assignments.all{it.startMinute>=1140 && it.endMinute<=1200})
    }
    @Test fun consolidationStillProducesUsefulWorkAfterTheFirstForecastDay() {
        val s=sample()
        val p=Planner.generate(s,day,7)
        assertEquals(7,p.tasks.groupBy{it.date}.size)
        p.tasks.groupBy{it.date}.forEach{(d,ts)->
            assertTrue("$d 实排分钟不能超过当天目标",ts.sumOf{it.minutes}<=Planner.suggestedMinutes(s,LocalDate.parse(d)))
        }
        // 学习日类型：工作日逐日交替（锚点当天是数学日），周末固定是拓展日。
        val kinds=(0..6).map{IntensiveSchedule.dayKind(s,day.plusDays(it.toLong()))}
        // 2026-10-23：起点 2026-10-19 是周一，周六周日因此落在第 6、7 天。
        assertEquals(listOf(IntensiveSchedule.DayKind.MATH,IntensiveSchedule.DayKind.CS,IntensiveSchedule.DayKind.MATH,
            IntensiveSchedule.DayKind.CS,IntensiveSchedule.DayKind.MATH,IntensiveSchedule.DayKind.EXTEND,
            IntensiveSchedule.DayKind.EXTEND),kinds)
    }
    @Test fun shortEveningWindowDoesNotWasteTheRemainderOfTheDay() {
        val s=sample().copy(availability=listOf(StudyAvailability("day",1,540,640),StudyAvailability("night",1,1140,1155)))
        val p=Planner.generate(s,day,1)
        assertTrue("实排分钟不能超过当天目标",p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
        // 英语保底 30 分钟必须排进去。
        assertTrue("英语每天至少 30 分钟",englishMinutes(s,p)>=IntensiveSchedule.ENGLISH_MIN_MINUTES)
        assertTrue(p.tasks.all{it.minutes in 15..90})
    }
    @Test fun missedPastWorkIsNotCountedAsLearned() {
        val s=sample().copy(nodes=sample().nodes+node("math-3","math").copy(prerequisites="math-2",order=3),
            tasks=listOf(LearningTask("old","math-1",day.minusDays(1).toString(),"未完成",30)))
        val p=Planner.generate(s,day,1,asOfDate=day)
        // 昨天没做完的任务不会混进今天的计划。
        assertTrue(p.tasks.none{it.id=="old"})
        // 没做完的旧任务仍然留在快照里，不能被当成"已经学过"清掉。
        assertTrue(s.tasks.any{it.id=="old" && it.status!="已完成"})
        assertTrue(p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
    }
    @Test fun taskGuideMatchesDurationAndDoesNotRepeatWholeLessonsForExercises() {
        val n=node("math-1","math")
        for(minutes in 15..60)for(kind in listOf("理解","练习","复习","订正")) {
            val guide=TaskGuide.forTask(LearningTask("x","math-1",day.toString(),"标题",minutes,kind),n)
            assertEquals(minutes,guide.steps.sumOf{it.minutes});assertEquals(5,guide.steps.size)
            assertTrue(guide.steps.all{it.minutes>0})
        }
        val base=LearningTask("x","math-1",day.toString(),"标题",30,"理解")
        assertNotEquals(TaskGuide.forTask(base,n).steps,TaskGuide.forTask(base.copy(kind="练习"),n).steps)
    }
}
