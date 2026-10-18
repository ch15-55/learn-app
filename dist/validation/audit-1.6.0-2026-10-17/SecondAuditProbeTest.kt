package cn.yanxu.study

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.datastore.preferences.core.*
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

/** Audit probes assert observed defects, NOT desired regression behavior. */
class SecondAuditProbeTest {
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
        repo.dao.putNodes(repo.dao.nodes().filter{it.id in setOf("math-008","english-134")}.map{it.copy(prerequisites="")})
    }
    @After fun cleanup(){db.close()}
    private suspend fun task(id:String,date:LocalDate=today,minutes:Int=25,node:String="math-008"):LearningTask {
        val t=LearningTask(id,node,date.toString(),"audit",minutes,kind="audit-$id")
        repo.dao.putTasks(listOf(t));return t
    }
    private fun observed(id:String,details:Any) {
        val line=repo.gson.toJson(mapOf("id" to id,"observed" to details)).replace("\n", " ")
        File(context.getExternalFilesDir(null),"second-audit.ndjson").appendText(line+"\n")
    }
    @Test fun A01_completedConfirmedDayStillCreatesForecastDebt()=runBlocking {
        val start=today.minusDays(8)
        repo.plan(start,7,now=start.atTime(12,0))
        val first=repo.dao.tasks().filter{it.date==start.toString()}
        assertTrue(first.isNotEmpty())
        repo.dao.putTasks(first.map{it.copy(status="等待复习")})
        val before=repo.snapshot()
        val record=repo.rollOverdue(today.atTime(12,0),notify={_,_->true})!!
        assertTrue(record.moved.isNotEmpty())
        assertTrue(record.moved.all{m->val t=before.tasks.first{it.id==m.taskId}; t.date!=start.toString() && before.record<ConfirmedDay>("confirmed-day:${t.date}")==null})
        observed("A01",mapOf("completedConfirmedTasks" to first.size,"unexpectedDebt" to record.moved))
    }
    @Test fun A02_attachmentResurrectsDeferredOriginal()=runBlocking {
        val t=task("attachment");repo.defer(t)
        val file=File(context.cacheDir,"second-audit.cpp");file.writeText("int main(){}")
        try {
            repo.attach(t.id,Uri.fromFile(file),"补传代码",false,true)
            val s=repo.snapshot();val old=s.tasks.first{it.id==t.id}
            assertEquals("已提交证据",old.status)
            assertTrue(s.tasks.any{s.identity(it).parentId==t.id})
            observed("A02",mapOf("originalStatus" to old.status,"continuations" to s.tasks.count{s.identity(it).parentId==t.id}))
            s.images.filter{it.taskId==t.id}.forEach{repo.removeImage(it)}
        } finally {file.delete()}
    }
    @Test fun A03_splittingSevenMinuteDebtCreatesTenMinutes()=runBlocking {
        task("occupied",minutes=20)
        val t=task("seven",today.minusDays(1),7)
        repo.enqueueContinuation(t,today);repo.allocateContinuations(today)
        val s=repo.snapshot()
        val assigned=s.tasks.filter{s.identity(it).parentId==t.id}.sumOf{it.minutes}
        val left=s.record<PendingWork>("pending-work:${t.id}")!!.remainingMinutes
        assertEquals(5,assigned);assertEquals(5,left)
        observed("A03",mapOf("original" to 7,"assigned" to assigned,"pending" to left))
    }
    @Test fun A04_failedNoticeNeverRetriesEvenForNewOverdueWork()=runBlocking {
        task("notice-one",today.minusDays(1))
        var calls=0
        repo.rollOverdue(today.atTime(12,0),notify={_,_->calls++;false})
        task("notice-two",today.minusDays(1))
        val record=repo.rollOverdue(today.atTime(13,0),notify={_,_->calls++;true})!!
        assertEquals(1,calls);assertFalse(record.notified)
        observed("A04",mapOf("notificationCalls" to calls,"receiptNotified" to record.notified,"debtCount" to record.moved.size))
    }
    @Test fun A05_switchingRolloverModeNotifiesSameDebtTwice()=runBlocking {
        task("notice-mode",today.minusDays(1))
        var calls=0
        repo.rollOverdue(today.atTime(12,0),reschedule=false,notify={_,_->calls++;true})
        repo.rollOverdue(today.atTime(13,0),reschedule=true,notify={_,_->calls++;true})
        assertEquals(2,calls);observed("A05",mapOf("notificationCallsForSameTask" to calls))
    }
    @Test fun A06_completingBookTaskKeepsNextTaskAtExerciseOne()=runBlocking {
        val t=task("book");val node=repo.dao.nodes().first{it.id==t.nodeId}
        val first=StudyMaterials.assignment(node,25,1)
        repo.complete(t,80,0,"纸书练习已做完","基础","")
        val progress=repo.snapshot().progress(node.id)
        val next=StudyMaterials.assignment(node,27,progress.completedUnits+1,progress)
        assertEquals("1",progress.nextExercise)
        assertTrue(first.practice.contains("从第1题"));assertTrue(next.practice.contains("从第1题"))
        observed("A06",mapOf("firstPractice" to first.practice,"nextPractice" to next.practice,"completedUnits" to progress.completedUnits))
    }
    @Test fun A07_dueReviewConsumesBudgetButCannotBeCompleted()=runBlocking {
        val n=repo.dao.nodes().first{it.id=="cs-126"};assertTrue(n.prerequisites.isNotBlank())
        repo.dao.putReviews(listOf(ReviewSchedule(n.id,today.toString())))
        repo.plan(today,1,now=today.atTime(12,0))
        val s=repo.snapshot();val t=s.tasks.first{it.date==today.toString()}
        assertEquals(n.id,t.nodeId);assertEquals(25,t.minutes)
        var reason=""
        try{repo.complete(t,80,0,"已做","基础","")}catch(e:IllegalArgumentException){reason=e.message.orEmpty()}
        assertTrue(reason.contains("前置"));observed("A07",mapOf("node" to n.id,"prerequisites" to n.prerequisites,"budgetTaken" to t.minutes,"completeError" to reason))
    }
    @Test fun A08_existingVocabularyBookmarkIgnoresNewReadingCursor()=runBlocking {
        repo.putRecord("book-progress:english-129",BookProgress("english-129",locator="第1篇第1段"))
        repo.putRecord("book-cursor:english",BookProgress("english-134",locator="第2篇第3段"))
        val actual=repo.snapshot().progress("english-129").locator
        assertEquals("第1篇第1段",actual);observed("A08",mapOf("latestReading" to "第2篇第3段","nextVocabulary" to actual))
    }
    @Test fun A09_continuationLosesChecklistAndQuizDraft()=runBlocking {
        val t=task("draft").copy(steps=15);repo.dao.putTasks(listOf(t))
        repo.putRecord("quiz-draft:${t.id}",QuizDraft(selections=listOf(1,0,0,0,0),active=true))
        repo.defer(t)
        val s=repo.snapshot();val child=s.tasks.first{s.identity(it).parentId==t.id}
        assertEquals(0,child.steps);assertNull(s.record<QuizDraft>("quiz-draft:${child.id}"))
        observed("A09",mapOf("oldSteps" to t.steps,"childSteps" to child.steps,"childMinutes" to child.minutes,"oldMinutes" to t.minutes,"childHasQuizDraft" to false))
    }
    @Test fun A10_deferFutureTaskBringsItForward()=runBlocking {
        val t=task("future",today.plusDays(7));repo.defer(t)
        val s=repo.snapshot();val child=s.tasks.first{s.identity(it).parentId==t.id}
        assertEquals(today.plusDays(1).toString(),child.date)
        observed("A10",mapOf("originalDate" to t.date,"deferredTo" to child.date))
    }
    @Test fun A11_preferenceValidatorAcceptsWrongKnownType()=runBlocking {
        repo.validatePreferences("""{"settings":{"rolloverMinute":"oops","roastNotifications":5},"motivation":{}}""")
        val restored=mutablePreferencesOf(stringPreferencesKey("rolloverMinute") to "oops")
        var error=""
        try{val value:Int?=restored[intPreferencesKey("rolloverMinute")];error="unexpected: $value"}catch(e:ClassCastException){error=e.javaClass.simpleName}
        assertEquals("ClassCastException",error)
        observed("A11",mapOf("acceptedStringForIntegerRolloverMinute" to true,"acceptedNumberForBooleanRoastNotifications" to true,"typedReadError" to error))
    }
    @Test fun A12_remainingBacklogIsAbsentFromHomeQueuedCount()=runBlocking {
        val t=task("sixty-hidden",today.minusDays(1),60)
        repo.rollOverdue(today.atTime(12,0),notify={_,_->true})
        val s=repo.snapshot()
        val active=s.tasks.filter{it.date==today.toString() && it.status!="已延期"}
        val queued=active.filter{s.isCarried(it) && s.assignments.none{a->a.taskId==it.id}}
        val pending=s.record<PendingWork>("pending-work:${t.id}")!!.remainingMinutes
        assertEquals(35,pending);assertEquals(0,queued.size)
        observed("A12",mapOf("remainingMinutes" to pending,"homeQueuedCount" to queued.size,"todayAllocated" to active.sumOf{it.minutes}))
    }
}
