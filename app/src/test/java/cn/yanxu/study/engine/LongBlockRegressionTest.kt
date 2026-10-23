package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * 1.7.2 正式回归：把审查探针里"确认缺陷存在"的断言，改成验证正确行为。
 * 覆盖长任务恢复、到期复习优先、完整时段、既有任务计数、纸书游标、长块工作量、掌握证据、重做快照。
 */
class LongBlockRegressionTest {
    private val day=LocalDate.of(2026,10,19)
    private val gson=Gson()

    private fun node(id:String,subject:String,order:Int=0,prerequisite:String="")=SyllabusNode(
        id,subject,"chapter",id,"chapter",prerequisite,"概念、计算","练习",5,
        if(subject=="math")"张宇考研数学：按所购版本" else "王道考研：按所购版本","边界",order)

    private fun sample(budget:Int)=StudySnapshot(
        profiles=listOf(UserProfile(startDate=day.toString(),onboarded=true)),
        goals=listOf(ExamGoal()),
        subjects=listOf(Subject("math","数学",135),Subject("cs","408",130),Subject("english","英语",75)),
        nodes=listOf(node("math-008","math"),node("math-009","math",1),node("cs-097","cs"),node("cs-118","cs"),node("english-134","english")),
        availability=(1..7).map{d->listOf(StudyAvailability("am",d,540,720),StudyAvailability("pm",d,840,1080),StudyAvailability("night",d,1140,1260))}.flatten(),
        versions=listOf(StudyPlanVersion(StudyProgram.ID,0,Planner.RULE_VERSION,
            gson.toJson(StudyProgram(startDate=day.toString(),initialMinutes=budget,ceilingMinutes=600)))))

    @Test fun longTasksSurviveBackupValidation() {
        val s=sample(180)
        val p=Planner.generate(s,day,1)
        assertTrue("应生成超过 60 分钟的任务",p.tasks.any{it.minutes>60})
        val bundle=s.copy(tasks=p.tasks,assignments=p.assignments)
        BackupRules.validate(bundle) // 不抛异常即通过
        val tooShort=s.copy(tasks=p.tasks.map{it.copy(minutes=1)})
        val failed=runCatching{BackupRules.validate(tooShort)}.isFailure
        assertTrue("1 分钟的任务仍应被拒绝",failed)
    }

    @Test fun taskLimitsAreSharedByEveryEntryPoint() {
        assertTrue(TaskLimits.valid(5));assertTrue(TaskLimits.valid(90));assertTrue(TaskLimits.valid(120))
        assertFalse(TaskLimits.valid(4));assertFalse(TaskLimits.valid(121))
    }

    @Test fun dueReviewsGetBudgetBeforeNewLearning() {
        val s=sample(90).copy(mastery=listOf(MasteryRecord("math-008",state=2)),
            reviews=listOf(ReviewSchedule("math-009",day.toString()),ReviewSchedule("cs-097",day.toString())))
        val p=Planner.generate(s,day,2)
        // 数学日：到期的数学复习要排进当天。
        assertTrue("到期数学复习也要排入",p.tasks.any{it.nodeId=="math-009" && it.kind=="复习"})
        // 408 日：到期的计组复习不能被新学挤掉（新日结构下 408 的内容排在 408 日）。
        val csDay=p.tasks.filter{it.date==day.plusDays(1).toString()}
        assertTrue("到期的计组复习不能被新学挤掉",csDay.any{it.nodeId=="cs-097" && it.kind=="复习"})
        // 新规则：当天目标按真实容量的 90% 算，不再是 profile 里的旧预算。
        p.tasks.groupBy{it.date}.forEach{(d,ts)->
            assertTrue("$d 不能超预算",ts.sumOf{it.minutes}<=Planner.suggestedMinutes(s,LocalDate.parse(d)))
        }
    }

    @Test fun longBlockPrefersSlotThatFits() {
        // 可用窗口必须落在生成的那一天（[day] 是周一）：窗口挂在别的星期几等于当天没有容量。
        val s=sample(180).copy(availability=listOf(StudyAvailability("short",day.dayOfWeek.value,540,560),StudyAvailability("long",day.dayOfWeek.value,840,1080)))
        val p=Planner.generate(s,day,1)
        val math=p.tasks.firstOrNull{it.nodeId=="math-008"}
        assertNotNull("当天有 840–1080 的整块空档，高数应当排得进去：${p.tasks.map{it.nodeId}}",math)
        assertTrue("下午能放下整块时不应切到 20 分钟",(math!!.minutes)>=60)
    }

    @Test fun existingBlocksCountTowardTheDailyBudget() {
        val s=sample(180)
        val existing=listOf(
            LearningTask("manual-1","math-008",day.toString(),"数学",15),
            LearningTask("manual-2","math-008",day.toString(),"数学",15))
        val p=Planner.generate(s.copy(tasks=existing),day,1)
        // 新规则：当天目标按真实容量的 90% 算；已经排进去的块要占当天的额度。
        assertTrue("当天实排分钟不能超过目标",p.tasks.sumOf{it.minutes}+existing.sumOf{it.minutes}<=Planner.suggestedMinutes(s,day))
        // 已有块不能被重排成新的一份。
        assertTrue(p.tasks.none{it.id=="manual-1"||it.id=="manual-2"})
        // 其他学习线仍应得到安排。
        assertTrue("其他科目仍应得到安排",p.tasks.isNotEmpty())
    }

    @Test fun unplaceableWorkOnlyGoesToTheInternalChannel() {
        val existing=LearningTask("manual","math-008",day.toString(),"数学",15)
        // 当天只剩 60 分钟：放不下完整的一组内容块。
        val s=sample(25).copy(tasks=listOf(existing),reviews=listOf(ReviewSchedule("math-009",day.toString())),
            availability=listOf(StudyAvailability("tiny",day.dayOfWeek.value,540,600)))
        val p=Planner.generate(s,day,1)
        // 放不下的内容要有精确原因，但只进内部通道（unplaced / infeasible）。
        val reasons=p.unplaced+p.infeasible
        assertTrue("放不下的内容要说明原因",reasons.isNotEmpty())
        assertTrue("原因要写清楚是容量不足还是块长约束",reasons.any{it.contains("容量不足")||it.contains("块长约束")||it.contains("内容已排完")})
        assertFalse("放不下的内容不能混进可展示的说明里（PLAN06）",p.notes.any{it.contains("待安排")})
    }

    @Test fun unfinishedBookSectionKeepsItsLocation() {
        val n=node("cs-118","cs")
        val progress=BookProgress(n.id,locator="1.1 p4",nextExercise="4",completedUnits=1,sectionFinished=false)
        val material=StudyMaterials.assignment(n,60,2,progress)
        assertTrue("未完成小节应沿用书签",material.read.contains("1.1 p4"))
        assertFalse("未完成小节不能跳到 1.2",material.read.contains("1.2 体系结构"))
        val advanced=progress.copy(sectionFinished=true,sectionIndex=1)
        val next=StudyMaterials.assignment(n,60,2,advanced)
        assertTrue("确认完成后才推进到 1.2",next.read.contains("1.2"))
    }

    @Test fun longBookBlockSpendsTimeOnPracticeNotQuiz() {
        val n=node("math-008","math")
        val material=StudyMaterials.assignment(n,90,1)
        val task=LearningTask("audit",n.id,day.toString(),material.title,90,customSource=material.text)
        val steps=TaskGuide.forTask(task,n).steps
        assertEquals(90,steps.sumOf{it.minutes})
        assertTrue("五题小测应固定 5–7 分钟",steps.last().minutes in 5..7)
        assertTrue("独立练习不能被小测压到 17 分钟",steps[2].minutes>=30)
    }

    @Test fun masteryNeedsApplicationEvidence() {
        var basic:MasteryRecord?=null
        repeat(3){basic=Planner.review(basic,"math-008",day.plusDays(it.toLong()),100,0,listOf(1,3,7,14),"基础").mastery}
        assertEquals("只做基础小测最多到记住",2,basic!!.state)
        val app=Planner.review(null,"math-008",day,85,0,listOf(1,3,7,14),"计算题").mastery
        assertEquals(3,app.state)
        var spaced:MasteryRecord?=null
        val appAttempts=mutableListOf<PracticeAttempt>()
        repeat(2){i->
            val d=day.plusDays(i.toLong())
            spaced=Planner.review(spaced,"math-008",d,85,0,listOf(1,3,7,14),"计算题",appAttempts).mastery
            appAttempts+=PracticeAttempt("app$i","t","math-008",d.toString(),85,0,"计算题")
        }
        assertEquals(4,spaced!!.state)
        val legacy=MasteryRecord("math-009",state=4,accuracy=100,independence=0,lastDate=day.toString(),successfulReviews=3)
        assertEquals("没有应用证据的记录不显示会用",2,Planner.displayState(legacy))
        val withEvidence=MasteryRecord("math-009",state=4,accuracy=100,independence=0,lastDate=day.toString(),successfulReviews=3,calculation=80)
        assertTrue("有应用证据但长期未复测要标为待验证",Planner.needsVerification(sample(90),withEvidence,day.plusDays(40)))
    }

    @Test fun englishContextQuizVariesBySeed() {
        val a=ReadingQuiz.questions("english-135",1)
        val b=ReadingQuiz.questions("english-135",2)
        assertNotEquals("不同种子应给出不同语篇或题目",a.map{it.prompt},b.map{it.prompt})
        a.forEach{it.validate()};b.forEach{it.validate()}
    }

    @Test fun quizWrongSnapshotRoundTrips() {
        val q=QuizQuestion("math-008:applied:1:1","题干",listOf("A","B","C","D"),listOf(2),"解析")
        val payload=WRONG_SNAPSHOT_PREFIX+gson.toJson(QuizWrongSnapshot(q,listOf(QuizWrongAttempt(day.toString(),listOf(1)))))
        val parsed=parseWrongSnapshot(payload)
        assertNotNull(parsed)
        assertEquals(q.prompt,parsed!!.question.prompt)
        assertEquals(listOf(2),parsed.question.answers)
        assertEquals(listOf(1),parsed.allAttempts.single().selected)
        assertNull(parseWrongSnapshot("普通错题"))
    }

    @Test fun appliedQuizCoversMainSubjectsWithCalculations() {
        val mathNodes=listOf("math-008","math-009","math-010","math-011","math-013")
        val csNodes=listOf("cs-098","cs-101","cs-105","cs-119","cs-122","cs-125","cs-126")
        (mathNodes+csNodes).forEach{id->
            val questions=runCatching{AppliedQuiz.questions(id,7)}.getOrElse{throw AssertionError("$id 生成失败",it)}
            assertEquals(3,questions.size)
            questions.forEach{q->runCatching{q.validate()}.onFailure{throw AssertionError("$id/${q.id} 校验失败: ${q.prompt}",it)}}
            assertTrue("应用题必须带参数化题干",questions.any{it.prompt.contains(Regex("\\d"))})
        }
    }
}
