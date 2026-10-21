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
import java.time.LocalDate

class SecondRemediationDeviceTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private val today=LocalDate.now()
    @Before fun setup()=runBlocking{
        db=Room.inMemoryDatabaseBuilder(context,StudyDatabase::class.java).build()
        repo=Repository(context,db);repo.initialize(false)
        repo.saveProfile(UserProfile(startDate=today.minusDays(10).toString(),onboarded=true),ExamGoal())
        repo.dao.clearAvailability();repo.dao.putAvailability((1..7).map{StudyAvailability("$it",it,0,1440)})
        repo.saveProgram(StudyProgram(startDate=today.minusDays(10).toString()),false)
        repo.dao.putNodes(repo.dao.nodes().filter{it.id in setOf("math-008","english-134")}.map{it.copy(prerequisites="")})
    }
    @After fun cleanup(){db.close()}
    private suspend fun task(id:String,date:LocalDate=today,minutes:Int=25,node:String="math-008"):LearningTask{
        val t=LearningTask(id,node,date.toString(),"test",minutes,kind="test-$id");repo.dao.putTasks(listOf(t));return t
    }
    private suspend fun reject(block:suspend()->Unit){var rejected=false;try{block()}catch(e:IllegalArgumentException){rejected=true};assertTrue(rejected)}
    @Test fun completedConfirmedDayNeverTurnsForecastsIntoDebt()=runBlocking{
        val start=today.minusDays(8);repo.plan(start,7,now=start.atTime(12,0))
        val first=repo.dao.tasks().filter{it.date==start.toString()};assertTrue(first.isNotEmpty())
        repo.dao.putTasks(first.map{it.copy(status="等待复习")})
        assertNull(repo.rollOverdue(today.atTime(12,0)))
        assertTrue(repo.snapshot().pendingWork().isEmpty())
    }
    @Test fun legacyCompletedFirstDayAlsoDoesNotCreateForecastDebt()=runBlocking{
        val start=today.minusDays(8);val first=task("done",start)
        repo.dao.putTasks(listOf(first.copy(status="等待复习")))
        val future=task("forecast",start.plusDays(1));repo.putRecord("task-identity:${future.id}",TaskIdentity("generated"))
        assertNull(repo.rollOverdue(today.atTime(12,0)))
    }
    @Test fun attachingToDeferredOriginalDoesNotResurrectIt()=runBlocking{
        val t=task("attach");repo.defer(t)
        val f=File(context.cacheDir,"second-remediation.cpp");f.writeText("int main(){}")
        try{repo.attach(t.id,Uri.fromFile(f),"补传",false,true)
            assertEquals("已延期",repo.snapshot().tasks.first{it.id==t.id}.status)
            repo.snapshot().images.forEach{repo.removeImage(it)}
        }finally{f.delete()}
    }
    @Test fun sevenMinuteDebtWaitsForACompleteQuizBlockWithoutInflation()=runBlocking{
        task("busy",minutes=20);val t=task("seven",today.minusDays(1),7)
        repo.enqueueContinuation(t,today);repo.allocateContinuations(today)
        assertEquals(7,repo.snapshot().pendingWork().single().remainingMinutes)
        repo.allocateContinuations(today.plusDays(1))
        val s=repo.snapshot();val child=s.tasks.first{s.identity(it).parentId==t.id}
        assertEquals(15,child.minutes);assertEquals(7,s.record<Int>("continuation-work:${child.id}"))
        assertTrue(s.pendingWork().isEmpty())
        assertTrue(TaskGuide.forTask(child,s.nodes.first{it.id==child.nodeId}).steps.last().minutes>=7)
    }
    @Test fun failedNotificationRetriesAfterPermissionAndDoesNotRepeatSuccess()=runBlocking{
        task("notify",today.minusDays(1));var calls=0
        repo.rollOverdue(today.atTime(12,0),notify={_,_->calls++;false})
        assertTrue(repo.rollOverdue(today.atTime(13,0),notify={_,_->calls++;true})!!.notified)
        repo.rollOverdue(today.atTime(14,0),notify={_,_->calls++;true})
        assertEquals(2,calls)
    }
    @Test fun changingRolloverModeDoesNotSendSameDebtTwice()=runBlocking{
        task("mode",today.minusDays(1));var calls=0
        repo.rollOverdue(today.atTime(12,0),false){_,_->calls++;true}
        repo.rollOverdue(today.atTime(13,0),true){_,_->calls++;true}
        assertEquals(1,calls)
    }
    @Test fun realBookCompletionRequiresAndUsesActualLastExercise()=runBlocking{
        val t=task("book").copy(customSource="书籍：张宇");repo.dao.putTasks(listOf(t))
        reject{repo.complete(t,80,0,"已做","基础","")}
        repo.complete(t,80,0,"已做","基础","",BookProgress(t.nodeId,locator="第2讲第2段",nextExercise="4"))
        val s=repo.snapshot();val next=StudyMaterials.assignment(s.nodes.first{it.id==t.nodeId},25,2,s.progress(t.nodeId))
        assertTrue(next.practice.contains("从第4题"));assertTrue(next.read.contains("第2讲第2段"))
    }
    @Test fun blockedDueReviewSchedulesItsExecutablePrerequisite()=runBlocking{
        repo.dao.putReviews(listOf(ReviewSchedule("cs-126",today.toString())))
        repo.plan(today,1,now=today.atTime(12,0))
        val s=repo.snapshot();assertFalse(s.tasks.any{it.nodeId=="cs-126"})
        assertTrue(s.tasks.isNotEmpty());assertTrue(s.tasks.all{t->Planner.prerequisitesMet(s.nodes.first{it.id==t.nodeId},s.mastery)})
    }
    @Test fun newestReadingCursorFeedsExistingVocabularyNode()=runBlocking{
        repo.putRecord("book-progress:english-129",BookProgress("english-129",locator="旧文章"))
        repo.putRecord("book-cursor:english",BookProgress("english-134",locator="新文章"))
        // 不同分册的书签不能互相覆盖：词汇节点保留自己的位置。
        assertEquals("旧文章",repo.snapshot().progress("english-129").locator)
    }
    @Test fun partialChecklistAndFirstOptionDraftContinueTogether()=runBlocking{
        val t=task("draft").copy(steps=15);repo.dao.putTasks(listOf(t))
        val questions=repo.bindSampleQuiz(t)
        repo.putRecord("quiz-draft:${t.id}",QuizDraft(listOf(1,0,0,0,0),0,1,true,questions))
        assertTrue(repo.snapshot().hasWork(t))
        repo.defer(t);val s=repo.snapshot();val child=s.tasks.first{s.identity(it).parentId==t.id}
        assertEquals(15,child.steps);val draft=s.record<QuizDraft>("quiz-draft:${child.id}")!!
        assertEquals(listOf(1,0,0,0,0),draft.selections);assertEquals(questions,draft.questions)
        assertTrue(child.minutes>=15)
    }
    @Test fun deferringNextWeekDoesNotBringItForward()=runBlocking{
        val t=task("future",today.plusDays(7));repo.defer(t)
        val s=repo.snapshot();assertTrue(s.tasks.filter{s.identity(it).parentId==t.id}.all{it.date>=today.plusDays(8).toString()})
        assertEquals(today.plusDays(8).toString(),s.record<PendingWork>("pending-work:${t.id}")!!.dueDate)
    }
    @Test fun preferencesRejectWrongTypesBeforeMutatingAnything()=runBlocking{
        val before=repo.exportPreferences()
        reject{repo.restorePreferences("""{"settings":{"rolloverMinute":"oops"},"motivation":{}}""")}
        reject{repo.restorePreferences("""{"settings":{"roastNotifications":5},"motivation":{}}""")}
        assertEquals(before,repo.exportPreferences());repo.validatePreferences(before)
    }
    @Test fun remainingBacklogCanBeReadForHomeDisclosure()=runBlocking{
        task("sixty",today.minusDays(1),60);repo.rollOverdue(today.atTime(12,0))
        val s=repo.snapshot()
        // 2026-10-21 起当天额度由真实可排容量的 90% 决定，不再是 25 分钟起步。
        val placed=s.tasks.filter{it.date==today.toString() && it.status!="已延期"}.sumOf{it.minutes}
        assertTrue("当天排入不应超过容量目标",placed<=Planner.suggestedMinutes(s,today))
        assertEquals(60-placed,s.pendingWork().sumOf{it.remainingMinutes})
    }
    @Test fun theDayFitsMathAndEnglishWithoutFiveMinuteFragments()=runBlocking{
        repo.plan(today,1,now=today.atTime(0,0));val s=repo.snapshot()
        val target=Planner.suggestedMinutes(s,today)
        assertTrue("当天排入不应超过容量目标",s.tasks.sumOf{it.minutes}<=target)
        assertTrue("不允许出现 15 分钟以下的碎片",s.tasks.all{it.minutes>=15})
        assertTrue("数学日要排数学支",s.tasks.any{it.nodeId.startsWith("math-")})
        // 英语每天实际学习 ≥ 30 分钟，是硬要求。
        val english=s.tasks.filter{it.nodeId.startsWith("english-")}.sumOf{it.minutes}
        assertTrue("英语每天至少 ${IntensiveSchedule.ENGLISH_MIN_MINUTES} 分钟",english>=IntensiveSchedule.ENGLISH_MIN_MINUTES)
    }
    @Test fun subjectAnchorsAreAppliedInGentleMode()=runBlocking{
        repo.saveProgram(StudyProgram(startDate=today.toString()),false)
        repo.plan(today,1,now=today.atTime(0,0));val s=repo.snapshot()
        s.tasks.forEach{t->val a=s.assignments.first{it.taskId==t.id}
            val subject=s.nodes.first{it.id==t.nodeId}.subjectId
            // 数学排在上午到下午的窗口（从当天可用窗口的开头算起），英语排在晚间窗口。
            if(subject=="math")assertTrue(a.startMinute in 480..1139)
            if(subject=="english")assertTrue(a.startMinute>=1140)
        }
    }
    @Test fun allFirstOptionSelectionsAreWorkRatherThanEmptyIndices()=runBlocking{
        val t=task("all-a");repo.putRecord("quiz-draft:${t.id}",QuizDraft(List(5){1},0,4,true,repo.bindSampleQuiz(t)))
        assertTrue(repo.snapshot().hasWork(t));reject{repo.deleteUnstarted(t)}
    }
    @Test fun bundledPdfOpensAtARealReferencedPage()=runBlocking{
        val f=File(context.cacheDir,"pdf-verification.pdf")
        try{context.assets.open("network-original.pdf").use{input->f.outputStream().use{input.copyTo(it)}}
            android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(f,android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use{pdf->
                val points=repo.localStudyLibrary.points
                assertTrue(points.all{it.firstPage>=1 && it.lastPage<=pdf.pageCount})
                pdf.openPage(points.last().firstPage-1).use{assertTrue(it.width>0 && it.height>0)}
            }
        }finally{f.delete()}
    }
    @Test fun fragmentedAvailabilityDoesNotCloneAnUnfinishedContinuation()=runBlocking{
        repo.saveProgram(StudyProgram(startDate=today.toString(),initialMinutes=60),false)
        repo.dao.clearAvailability();repo.dao.putAvailability(listOf(StudyAvailability("a",today.dayOfWeek.value,600,615),StudyAvailability("b",today.dayOfWeek.value,660,675)))
        val t=task("fragment",today.minusDays(1),60);repo.enqueueContinuation(t,today)
        repo.allocateContinuations(today);repo.allocateContinuations(today)
        val s=repo.snapshot();assertEquals(1,s.tasks.count{s.identity(it).parentId==t.id})
        assertEquals(45,s.pendingWork().single().remainingMinutes)
    }
    @Test fun laterPartsWaitForTheCurrentContinuationToFinish()=runBlocking{
        val t=task("chain",today.minusDays(1),60);repo.enqueueContinuation(t,today);repo.allocateContinuations(today)
        repo.allocateContinuations(today.plusDays(1))
        val s=repo.snapshot();assertEquals(1,s.tasks.count{s.identity(it).parentId==t.id})
        assertEquals(35,s.pendingWork().single().remainingMinutes)
    }
}
