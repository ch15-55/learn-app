package cn.yanxu.study

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.*

class RemediationDeviceTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private val today=LocalDate.now()
    @Before fun setup()=runBlocking {
        db=Room.inMemoryDatabaseBuilder(context,StudyDatabase::class.java).build()
        repo=Repository(context,db);repo.initialize(false)
        repo.saveProfile(UserProfile(startDate=today.minusDays(10).toString(),onboarded=true),ExamGoal())
        repo.dao.clearAvailability();repo.dao.putAvailability((1..7).map{StudyAvailability("$it",it,0,1440)})
        repo.saveProgram(StudyProgram(startDate=today.minusDays(10).toString()),false)
    }
    @After fun cleanup(){db.close()}
    private suspend fun task(id:String="test",date:LocalDate=today,minutes:Int=25,node:String="math-008"):LearningTask {
        val t=LearningTask(id,node,date.toString(),"测试",minutes,kind="测试$id")
        repo.dao.putTasks(listOf(t));return t
    }
    private suspend fun bound(t:LearningTask)=repo.questions(repo.snapshot(),t).ifEmpty{repo.bindSampleQuiz(t)}
    private suspend fun perfect(t:LearningTask)=repo.saveQuiz(t.id,bound(t).map{it.answers},0)
    private suspend fun rejected(block:suspend()->Unit){var rejected=false;try{block()}catch(e:IllegalArgumentException){rejected=true};assertTrue("应拒绝无效操作",rejected)}

    @Test fun lowScoreSubmissionIsFinishedAndCannotBeDeferred()=runBlocking {
        val t=task();repo.complete(t,40,1,"已完成纸质练习","基础","")
        assertTrue(repo.snapshot().tasks.single().finished());assertEquals(5,repo.snapshot().mastery.single().state)
        rejected{repo.defer(t)}
        assertNull(repo.rollOverdue(today.plusDays(1).atTime(12,0)))
    }
    @Test fun deferCreatesTomorrowContinuationWithoutChangingHistory()=runBlocking {
        val t=task();repo.defer(t)
        val s=repo.snapshot();val old=s.tasks.first{it.id==t.id}
        assertEquals(t.date,old.date);assertEquals(t.minutes,old.minutes);assertEquals("已延期",old.status)
        assertTrue(s.tasks.any{it.date==today.plusDays(1).toString() && s.identity(it).parentId==t.id})
    }
    @Test fun sixtyMinuteDebtIsSplitWithinTheCapacityDrivenBudget()=runBlocking {
        val t=task(date=today.minusDays(1),minutes=60)
        repo.rollOverdue(today.atTime(12,0))
        val s=repo.snapshot();val current=s.tasks.filter{it.date==today.toString() && it.status!="已延期"}
        // 2026-10-21 起当天额度按真实可排容量的 90% 给，不再是 25 分钟起步。
        val placed=current.sumOf{it.minutes}
        assertTrue("当天排入不应超过容量目标",placed<=Planner.suggestedMinutes(s,today))
        assertTrue("欠账要能排进当天",placed>=15)
        assertTrue(s.assignments.any{a->current.any{it.id==a.taskId}})
        assertEquals((60-placed).coerceAtLeast(0),s.record<PendingWork>("pending-work:${t.id}")?.remainingMinutes?:0)
        assertEquals(t.date,s.tasks.first{it.id==t.id}.date)
    }
    @Test fun sevenDaysOfForecastDoNotBecomeThirtyFiveMissedTasks()=runBlocking {
        val old=today.minusDays(8)
        repo.plan(old,7,now=old.atTime(12,0))
        val s=repo.snapshot();assertTrue(s.tasks.size>=7)
        val first=s.tasks.filter{it.date==old.toString()}.size
        val record=repo.rollOverdue(today.atTime(12,0))!!
        assertEquals(first,record.moved.size)
    }
    @Test fun manualDeferralsCannotEarnGrowth()=runBlocking {
        val yesterday=today.minusDays(1)
        val tasks=(1..5).map{task("t$it",yesterday,5)}
        repo.dao.putTasks(tasks.mapIndexed{i,t->t.copy(status=if(i==0)"等待复习" else "已延期")})
        // 手动延期不改变当天的额度：额度只由当天真实可排容量决定。
        val s=repo.snapshot()
        assertEquals(Planner.suggestedMinutes(s,today),StudyProgram.from(s)!!.minutes(s,today,today))
    }
    @Test fun retriesPreserveBothScoresAndTheFirstDaysGrowthGate()=runBlocking {
        val t=task();val q=bound(t)
        repo.saveQuiz(t.id,q.map{listOf(it.options.indices.first{a->a !in it.answers})},0)
        perfect(t);val s=repo.snapshot()
        assertEquals(2,s.attempts.size);assertEquals(setOf(0,100),s.attempts.map{it.accuracy}.toSet())
        assertTrue(s.attempts.map{it.id}.distinct().size==2)
    }
    @Test fun futureExtraQuizDoesNotChangeTodaysGrowth()=runBlocking {
        val old=task("old",today.minusDays(1));repo.dao.putTasks(listOf(old.copy(status="等待复习")))
        val future=task("future",today.plusDays(10));repo.putRecord("confirmed-day:${today.minusDays(1)}",ConfirmedDay(today.minusDays(1).toString(),listOf(old.id)))
        val before=StudyProgram.from(repo.snapshot())!!.minutes(repo.snapshot(),today,today)
        repo.dao.putAttempts(listOf(PracticeAttempt("future-quiz",future.id,future.nodeId,today.minusDays(1).toString(),0,0,"知识点小测")))
        assertEquals(before,StudyProgram.from(repo.snapshot())!!.minutes(repo.snapshot(),today,today))
    }
    @Test fun quizWorkProtectsCourseBodyAndBuffer()=runBlocking {
        val t=task(date=today.plusDays(1));perfect(t)
        repo.dao.putAssignments(listOf(TaskAssignment(t.id,t.id,t.date,600,625)))
        rejected{repo.saveCourse(CourseSchedule("c","课",1,620,700,exactDate=t.date))}
        rejected{repo.saveCourse(CourseSchedule("c","课",1,635,700,exactDate=t.date))}
        assertTrue(repo.snapshot().courses.isEmpty())
    }
    private fun planFile(id:String,date:LocalDate,start:Int):Uri {
        val f=File(context.cacheDir,"repair-plan.json")
        f.writeText("""{"format":"yanxu-plan","version":1,"tasks":[{"id":"$id","nodeId":"math-008","date":"$date","title":"导入任务","minutes":25,"startMinute":$start,"difficulty":1,"source":"自备材料"}]}""")
        return Uri.fromFile(f)
    }
    @Test fun importDeletesExactlyThePreviewedCustomRows()=runBlocking {
        val date=today.plusDays(1);val t=task("custom",date).copy(customSource="纸书来源")
        repo.dao.putTasks(listOf(t));repo.dao.putAssignments(listOf(TaskAssignment(t.id,t.id,t.date,600,625)))
        val manager=BackupManager(repo);val p=manager.previewPlan(planFile("new",date,600))
        assertEquals(listOf(t.id),p.replacedIds);manager.applyPlan(p)
        assertFalse(repo.snapshot().tasks.any{it.id==t.id});assertTrue(repo.snapshot().tasks.any{it.id=="new"})
    }
    @Test fun staleImportPreviewIsRejectedAfterAddingCourse()=runBlocking {
        val date=today.plusDays(1);val manager=BackupManager(repo)
        val p=manager.previewPlan(planFile("new",date,600))
        repo.saveCourse(CourseSchedule("c","新课",1,600,700,exactDate=date.toString()))
        rejected{manager.applyPlan(p)}
        assertFalse(repo.snapshot().tasks.any{it.id=="new"})
    }
    @Test fun explicitReviewActuallyCreatesAnAssignedReview()=runBlocking {
        repo.scheduleReview("math-008")
        val s=repo.snapshot();val t=s.tasks.first{it.date==today.toString() && it.kind=="复习"}
        assertEquals("math-008",t.nodeId);assertTrue(s.assignments.any{it.taskId==t.id})
    }
    @Test fun restDayRejectsProtectedAssignments()=runBlocking {
        val t=task(date=today.plusDays(1));perfect(t)
        repo.dao.putAssignments(listOf(TaskAssignment(t.id,t.id,t.date,600,625)))
        val day=today.plusDays(1).dayOfWeek.value
        rejected{repo.saveAvailability(day,listOf(StudyAvailability("rest",day,0,1440,true)))}
    }
    @Test fun semesterMustStartOnMonday()=runBlocking {
        val s=repo.snapshot()
        rejected{repo.saveProfile(s.profile.copy(semesterStart="2026-09-08"),s.goal)}
    }
    @Test fun typedBookAndQuizDraftRecordsSurviveSnapshot()=runBlocking {
        val task=task()
        repo.putRecord("book-progress:math-008",BookProgress("math-008",locator="第1章 p12",nextExercise="3"))
        repo.putRecord("quiz-draft:test",QuizDraft(listOf(1,2,4,0,0),1,2))
        repo.putRecord("local-exercise:test",listOf(1,2,3))
        assertEquals("3",repo.snapshot().progress("math-008").nextExercise)
        assertEquals(2,repo.snapshot().record<QuizDraft>("quiz-draft:test")!!.page)
        assertFalse(repo.snapshot().replaceable(task,today))
        assertEquals(listOf(1,2,3),repo.snapshot().record<List<Int>>("local-exercise:test"))
    }
    @Test fun englishQuizUsesTheActualBookWords()=runBlocking {
        val t=task(node="english-129")
        assertTrue(taskQuiz(repo.snapshot(),t).message.contains("还没有定制小测"))
        assertTrue(repo.questions(repo.snapshot(),t).isEmpty())
        val progress=BookProgress("english-129",edition="2020阅读1",locator="第2段",vocabulary="apple=苹果\nbook=书\nwork=工作\nread=阅读\nlearn=学习",passage="We learn by reading.")
        val vocab=vocabularyQuestions(t.id,0,progress,kotlin.random.Random(1)).map{it.copy(coversCurrent=true)}
        assertEquals(5,vocab.size)
        assertTrue(vocab.any{it.prompt.contains("2020阅读1")})
        repo.putRecord("book-progress:english-129",progress)
        repo.bindTaskQuiz(t.id,vocab,objective="2020阅读1 的语境义")
        val q=repo.questions(repo.snapshot(),t)
        assertEquals(vocab.map{it.id},q.map{it.id})
        perfect(t);assertEquals(100,repo.snapshot().attempts.single().accuracy)
    }
    @Test fun collaborationExportKeepsProgramBookmarksAndRollover()=runBlocking {
        repo.putRecord("book-progress:math-008",BookProgress("math-008",locator="p12"))
        val file=File(context.cacheDir,"repair-progress.json")
        BackupManager(repo).exportProgress(Uri.fromFile(file))
        val text=file.readText();assertTrue(text.contains(StudyProgram.ID));assertTrue(text.contains("book-progress:math-008"))
    }
    @Test fun unchangedConfirmationDoesNotInvalidateImportPreview()=runBlocking {
        val t=task();repo.confirmDay(today)
        val before=repo.snapshot();repo.confirmDay(today)
        assertEquals(before,repo.snapshot())
    }
    @Test fun fullBackupRestoresPreferencesAndSeenQuotesAndBoundsSafetyCopies()=runBlocking {
        val original=repo.exportPreferences()
        try {
            val line=repo.motivation.next(Voice.ENCOURAGEMENT)!!.text
            val before=repo.exportPreferences()
            val backup=BackupManager(repo);val uri=Uri.fromFile(File(context.cacheDir,"repair-full.zip"))
            backup.export(uri)
            repeat(4){
                repo.motivation.next(Voice.ENCOURAGEMENT)
                backup.restore(backup.preview(uri))
                assertTrue(context.getSharedPreferences("motivation-history",0).getStringSet("ENCOURAGEMENT",emptySet())!!.contains(line))
                val left=context.filesDir.listFiles()!!.count{it.name.startsWith("before-restore-") && it.extension=="zip"}
                assertTrue(left<=3)
            }
            assertEquals(com.google.gson.JsonParser.parseString(before),com.google.gson.JsonParser.parseString(repo.exportPreferences()))
        } finally {repo.restorePreferences(original)}
    }
    @Test fun exportRejectsFilesThatTheRestoreLimitWouldReject()=runBlocking {
        val file=File(repo.evidenceDir,"oversize-test.img")
        try {
            java.io.RandomAccessFile(file,"rw").use{it.setLength(32L*1024*1024+1)}
            repo.dao.putCourses(listOf(CourseSchedule("screenshot","课表",1,600,660,attachment=file.name)))
            rejected{BackupManager(repo).export(Uri.fromFile(File(context.cacheDir,"oversize-test.zip")))}
        } finally {file.delete()}
    }
    @Test fun automaticContinuationDoesNotBlockANewCourse()=runBlocking {
        val t=task(date=today.minusDays(1))
        repo.rollOverdue(today.atTime(12,0))
        val before=repo.snapshot();val child=before.tasks.first{before.identity(it).parentId==t.id}
        val slot=before.assignments.first{it.taskId==child.id}
        repo.saveCourse(CourseSchedule("new-course","临时加课",today.dayOfWeek.value,slot.startMinute,slot.endMinute,exactDate=today.toString()))
        repo.saveCourse(CourseSchedule("second-course","临时加课2",today.dayOfWeek.value,slot.startMinute,slot.endMinute,exactDate=today.toString()))
        val after=repo.snapshot()
        assertTrue(after.courses.any{it.id=="new-course"})
        assertTrue(after.assignments.filter{it.date==today.toString() && after.tasks.any{t->t.id==it.taskId && t.status!="已延期"}}.none{it.startMinute<slot.endMinute+15 && it.endMinute>slot.startMinute-15})
    }
    @Test fun notificationsCanRunWithoutRescheduling()=runBlocking {
        val t=task(date=today.minusDays(1));var calls=0
        repo.rollOverdue(today.atTime(12,0),reschedule=false){_,_->calls++;true}
        val s=repo.snapshot();assertEquals(t,s.tasks.single());assertTrue(s.assignments.isEmpty())
        assertTrue(s.record<RolloverRecord>("task-notice:$today")!!.notified)
        assertNull(repo.rollOverdue(today.atTime(13,0),reschedule=false){_,_->calls++;true})
        assertEquals(1,calls)
    }
}
