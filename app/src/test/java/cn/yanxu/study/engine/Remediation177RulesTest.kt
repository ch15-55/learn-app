package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import cn.yanxu.study.ui.parseClock
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** 1.7.7 可以离线重放的规则。按钮、恢复和数据库往返在设备测试里。 */
class Remediation177RulesTest {
    @Test fun sundaySpanDoesNotOverwriteTheFirstPeriod() {
        val preset=JsonParser.parseString(File(requireNotNull(System.getProperty("yanxu.assets")),"personal_timetable.json").readText()).asJsonObject
        val periods=preset.getAsJsonArray("periodPairs").map{val a=it.asJsonArray;PeriodTime(a[0].asInt,a[1].asInt)}
        val courses=personalCourseRows(preset,periods)
        val read=appliedPeriodTimes(courses,preset)
        assertEquals(periods,read)
        assertEquals(605,read!![0].end)
        val sunday=courses.first{it.id.startsWith("personal:sun-practice:")}
        assertEquals(510,sunday.startMinute)
        assertEquals(1050,sunday.endMinute)
    }

    @Test fun aHandEditedCourseIsNamedBeforeTheTemplateIsApplied() {
        val preset=JsonParser.parseString("""{"courses":[{"id":"c0","name":"计组","day":1,"from":1,"to":2,"room":"A","ranges":[[1,2,0]]}]}""").asJsonObject
        val periods=(0..4).map{PeriodTime(480+it*60,510+it*60)}
        val rows=personalCourseRows(preset,periods).toMutableList()
        while(rows.size<5)rows+=CourseSchedule("personal:pad:${rows.size}","占位",1,periods[rows.size].start,periods[rows.size].end)
        val edited=rows.first().copy(name="计组校正",endMinute=rows.first().endMinute+15)
        val lines=describeTimetableChanges("2026-09-07",periods,"2026-09-07",periods,listOf(edited),preset)
        assertTrue(lines.any{it.contains("计组校正") && it.contains("按模板重写")})
        assertFalse(lines.singleOrNull()=="与当前已应用的课表相同。")
    }

    @Test fun resolvedAndUnresolvedWrongsStayUnresolved() {
        val question=QuizQuestion("q","题干",listOf("正确","错误甲","错误乙","错误丙"),listOf(0),"解析")
        fun row(id:String,selected:Int,resolved:Boolean,options:List<String>)=WrongQuestion(id,"t","node",null,"概念","原因",
            WRONG_SNAPSHOT_PREFIX+Gson().toJson(QuizWrongSnapshot(question,listOf(QuizWrongAttempt("2026-10-18",listOf(selected),options)))),
            "2026-10-19",resolved)
        val merged=mergeWrongRows(listOf(row("legacy-a",1,true,question.options),row("legacy-b",2,false,question.options))).keep.single()
        assertFalse(merged.resolved)
        assertEquals("legacy-a",merged.id)
    }

    @Test fun sameIndexWithDifferentOptionTextStaysTwoAttempts() {
        val question=QuizQuestion("q","题干",listOf("正确","错误甲","错误乙","错误丙"),listOf(0),"解析")
        val reversed=question.copy(options=question.options.reversed(),answers=listOf(3))
        fun row(id:String,q:QuizQuestion)=WrongQuestion(id,"t","node",null,"概念","原因",
            WRONG_SNAPSHOT_PREFIX+Gson().toJson(QuizWrongSnapshot(q,listOf(QuizWrongAttempt("2026-10-18",listOf(1),q.options)))),
            "2026-10-19",false)
        val attempts=parseWrongSnapshot(mergeWrongRows(listOf(row("legacy-a",question),row("legacy-b",reversed))).keep.single().solution)!!.allAttempts
        assertEquals(2,attempts.size)
        assertEquals(listOf("错误甲"),attempts[0].selected.map{attempts[0].options!![it]})
        assertEquals(listOf("错误乙"),attempts[1].selected.map{attempts[1].options!![it]})
        val same=mergeWrongRows(listOf(row("legacy-a",question),row("legacy-b",question)))
        assertEquals(1,parseWrongSnapshot(same.keep.single().solution)!!.allAttempts.size)
    }

    @Test fun completedMinutesStillCountTowardTheDayTotal() {
        val day="2026-10-18"
        val done=LearningTask("done","n",day,"已完成",100,status="已完成")
        val waiting=LearningTask("wait","n",day,"等待",20,status="等待复习")
        val deferred=LearningTask("later","n",day,"延期",40,status="已延期")
        val open=LearningTask("open","n",day,"未做",30)
        val rows=listOf(done,waiting,deferred,open,open.copy(minutes=30))
        assertEquals(150,rows.dayTotalMinutes(day))
        assertEquals(30,rows.occupiedMinutes(day))
    }

    @Test fun aRetakeIsNotAnotherFirstTest() {
        val first=PracticeAttempt("a","t","n","2026-10-18",20,0,"知识点小测","yanxu-quiz-v1:{\"submittedAt\":10}")
        val again=PracticeAttempt("b","t","n","2026-10-18",100,0,"知识点小测","yanxu-quiz-v1:{\"submittedAt\":20}")
        val redo=PracticeAttempt("c","t","n","2026-10-18",100,0,"错题重做")
        val ids=listOf(again,redo,first).firstObjectiveIds()
        assertEquals(setOf("a"),ids)
        assertTrue(first.isBasicFirst() && first.isFirstObjective())
        val window=listOf(first,again)
        assertEquals(20,window.filter{it.id in ids}.map{it.accuracy}.average().toInt())
        assertEquals(100,window.filter{it.id !in ids && it.mode=="知识点小测"}.map{it.accuracy}.average().toInt())
    }

    @Test fun anUnsubmittedExampleDraftLocksOnlyItsTask() {
        val today=LearningTask("t1","node","2026-10-18","今天",30)
        val tomorrow=LearningTask("t2","node","2026-10-19","明天",30)
        val draft=StudyPlanVersion("local-draft:t1:1.1:1",1,1,"\"推导\"")
        val snap=StudySnapshot(tasks=listOf(today,tomorrow),versions=listOf(draft))
        assertTrue(snap.hasWork(today))
        assertFalse(snap.hasWork(tomorrow))
        val cleared=snap.copy(versions=listOf(StudyPlanVersion("local-draft:t1:1.1:1",1,1,"\"\"")))
        assertFalse(cleared.hasWork(today))
    }

    @Test fun endOfDayIsOnlyLegalAsAnEnd() {
        assertEquals(1440,parseClock("24:00",allowEndOfDay=true))
        assertEquals(0,parseClock("00:00"))
        assertEquals(60,parseClock("01:00"))
        assertThrows(IllegalArgumentException::class.java){parseClock("24:00")}
        assertThrows(IllegalArgumentException::class.java){parseClock("24:01",allowEndOfDay=true)}
    }

    @Test fun quizBindingFollowsMaterialNotTheClock() {
        val task=LearningTask("t","math-008","2026-10-18","今天",30,customSource="书籍：高数")
        val progress=BookProgress("math-008",book="张宇",edition="2026",sectionIndex=2,locator="1.2")
        val fingerprint=quizScopeFingerprint(task,progress)
        val questions=(0..4).map{i->QuizQuestion("q$i","考查极限",listOf("甲","乙","丙","丁"),listOf(0),"解析",coversCurrent=true)}
        val binding=TaskQuizBinding("paper",fingerprint,"极限",questions)
        val versions=listOf(StudyPlanVersion("task-quiz:t",1,1,Gson().toJson(binding)),StudyPlanVersion("book-progress:math-008",1,1,Gson().toJson(progress)))
        val ready=taskQuiz(StudySnapshot(tasks=listOf(task),versions=versions),task)
        assertEquals(5,ready.questions.size)
        assertEquals("",ready.message)
        val later=task.copy(date="2026-10-28")
        assertEquals(5,taskQuiz(StudySnapshot(tasks=listOf(later),versions=versions),later).questions.size)
        val moved=task.copy(customSource="书籍：线代")
        val stale=taskQuiz(StudySnapshot(tasks=listOf(moved),versions=versions),moved)
        assertTrue(stale.questions.isEmpty() && stale.stale && stale.message.contains("重新配题"))
        // 2.0.6：没有绑定且定位不到范围时，给出具体原因而不是笼统的“准备中/没有定制小测”。
        val missing=taskQuiz(StudySnapshot(tasks=listOf(task)),task)
        assertTrue(missing.questions.isEmpty())
        assertTrue(missing.message.contains("无法定位"))
        assertEquals(cn.yanxu.study.data.QuizMiss.NO_SCOPE,missing.reason)
    }

    @Test fun explicitAppliedFlagBeatsIdFragments() {
        assertFalse(QuizQuestion("bound:task:applied:0","题干",listOf("甲","乙","丙","丁"),listOf(0),"解析",applied=false).isApplied())
        assertTrue(QuizQuestion("old-a1","题干",listOf("甲","乙","丙","丁"),listOf(0),"解析").isApplied())
        assertFalse(QuizQuestion("bound:t:0","题干",listOf("甲","乙","丙","丁"),listOf(0),"解析").isApplied())
    }
}
