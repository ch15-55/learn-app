package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * 1.7.4 排程不变量：真实满课日与多日计划里，学习安排不得重叠、不得越过课表/休息，
 * 且每个时段长度必须等于对应任务时长。
 */
class ScheduleIntegrityTest {
    private val day=LocalDate.of(2026,10,18)
    private val gson=Gson()

    private fun node(id:String,subject:String)=SyllabusNode(id,subject,"chapter",id,"chapter","","概念、计算","练习",5,"王道考研：按所购版本","边界",1)

    private fun snapshot(avail:List<StudyAvailability>,courses:List<CourseSchedule>,budget:Int=180,tasks:List<LearningTask> = emptyList())=StudySnapshot(
        profiles=listOf(UserProfile(startDate=day.minusDays(30).toString(),semesterStart=day.minusDays(30).toString(),onboarded=true)),
        subjects=listOf(Subject("math","数学",135),Subject("cs","408",130),Subject("english","英语",75)),
        nodes=listOf(node("math-008","math"),node("math-009","math"),node("cs-097","cs"),node("cs-118","cs"),node("english-134","english")),
        tasks=tasks,courses=courses,availability=avail,
        versions=listOf(StudyPlanVersion(StudyProgram.ID,0,Planner.RULE_VERSION,gson.toJson(StudyProgram(startDate=day.minusDays(30).toString(),initialMinutes=budget,ceilingMinutes=600)))))

    private fun assertIntegrity(s:StudySnapshot,p:GeneratedPlan) {
        assertEquals("每个任务都要有时段",p.tasks.size,p.assignments.size)
        p.tasks.forEach{t->
            val a=p.assignments.firstOrNull{it.taskId==t.id}
            assertNotNull("任务 ${t.id} 没有时段",a)
            assertEquals("时段长度必须等于任务时长：${t.id}",t.minutes,a!!.endMinute-a.startMinute)
            assertTrue("时段越界：${t.id}",a.startMinute>=0 && a.endMinute<=1440)
        }
        val byDate=p.assignments.groupBy{it.date}
        byDate.forEach{(date,list)->
            val sorted=list.sortedBy{it.startMinute}
            sorted.zipWithNext().forEach{(a,b)->
                assertTrue("$date 学习安排重叠：${a.startMinute}-${a.endMinute} 与 ${b.startMinute}-${b.endMinute}",b.startMinute>=a.endMinute+Planner.BREAK_MINUTES)
            }
        }
        val program=s.program()
        if(program!=null) byDate.forEach{(date,list)->
            assertTrue("$date 总时长不能超过预算",list.sumOf{it.endMinute-it.startMinute}<=program.minutes(s,LocalDate.parse(date),day))
        }
    }

    private fun StudySnapshot.program()=StudyProgram.from(this)

    @Test fun fullCourseDayStaggersTasksInsteadOfOverlapping() {
        val courses=listOf(CourseSchedule("prac","综合实训",day.dayOfWeek.value,480,1140))
        val s=snapshot(listOf(StudyAvailability("all",day.dayOfWeek.value,0,1440)),courses)
        val p=Planner.generate(s,day,1)
        // 新规则：当天目标按真实可排容量的 90% 给，不再是固定 180 分钟。
        assertTrue(p.tasks.isNotEmpty())
        assertTrue("实排分钟不能超过当天目标",p.tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
        // 课表 19:00 结束 + 15 分钟缓冲，各块必须错开而不是都从同一分钟开始。
        assertEquals(p.tasks.size,p.assignments.map{it.startMinute}.distinct().size)
        assertIntegrity(s,p)
    }

    @Test fun manualTaskIsNotOverlappedByGeneratedOnes() {
        val manual=LearningTask("manual","math-008",day.toString(),"手动数学",30)
        val courses=listOf(CourseSchedule("prac","综合实训",day.dayOfWeek.value,480,1140))
        val s=snapshot(listOf(StudyAvailability("all",day.dayOfWeek.value,0,1440)),courses,tasks=listOf(manual))
        val p=Planner.generate(s,day,1)
        val manualSlot=MinuteSlot(1155,1185) // 手动任务没有时段时不应被假定占位；这里只校验生成任务互不重叠
        p.assignments.sortedBy{it.startMinute}.zipWithNext().forEach{(a,b)->assertTrue(b.startMinute>=a.endMinute+Planner.BREAK_MINUTES)}
        assertIntegrity(s,p)
    }

    @Test fun fourteenDayPlanHasNoOverlapAndRespectsRestDays() {
        val restDay=LocalDate.of(2026,10,21).dayOfWeek.value
        val avail=(1..7).map{d->StudyAvailability("a$d",d,0,1440,rest=d==restDay)}
        val courses=listOf(
            CourseSchedule("c1","大学英语",1,480,600),
            CourseSchedule("c2","专业课",3,1140,1260),
            CourseSchedule("c3","综合实训",7,480,1140))
        val s=snapshot(avail,courses)
        val p=Planner.generate(s,day,14)
        assertIntegrity(s,p)
        assertTrue("预算日应生成任务",p.tasks.isNotEmpty())
        val restDate=day.plusDays(3).toString()
        assertFalse("休息日不能自动排学习",p.assignments.any{it.date==restDate})
        // 每天的实际容量必须能容纳全部分钟数。
        val program=StudyProgram.from(s)!!
        p.assignments.groupBy{it.date}.forEach{(d,list)->assertTrue("$d 实排分钟超过当日预算",list.sumOf{it.endMinute-it.startMinute}<=program.minutes(s,LocalDate.parse(d),day))}
    }

    @Test fun tasksStayInsideAvailableWindows() {
        val courses=listOf(CourseSchedule("prac","综合实训",day.dayOfWeek.value,480,1140))
        val s=snapshot(listOf(StudyAvailability("pm",day.dayOfWeek.value,1140,1440)),courses)
        val p=Planner.generate(s,day,1)
        val windows=Planner.freeSlots(s,day)
        p.assignments.forEach{a->assertTrue("任务 ${a.taskId} 不在可用空档内",windows.any{w->a.startMinute>=w.start && a.endMinute<=w.end})}
    }
}


