package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ScheduleRefreshDeviceTest {
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private val now=LocalDateTime.of(2026,10,20,19,0)
    private val task=LearningTask("refresh-task","cpp-067","2026-10-20","合成任务",30,customSource="单元：cpp-067#0")
    @Before fun setup()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.getSharedPreferences("study-timer",0).edit().clear().commit()
        db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build()
        repo=Repository(app,db)
        repo.initialize(false)
        val s=repo.snapshot()
        repo.dao.put(s.profile.copy(startDate=task.date,onboarded=true))
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("refresh-$it",it,540,1320) })
        repo.dao.putTasks(listOf(task))
        repo.dao.putAssignments(listOf(TaskAssignment(task.id,task.id,task.date,630,660)))
        repo.putRecord(FoundationHorizon.RECORD,mapOf("fixture" to true))
    }
    @After fun close() {
        app.getSharedPreferences("study-timer",0).edit().clear().commit()
        if(::db.isInitialized)db.close()
    }
    private suspend fun refresh(at:LocalDateTime=now, clock:()->LocalDateTime={at})=
        repo.refreshSchedule(now=at,rollover=false,clock=clock)

    @Test fun unchangedInputSkipsAndANewTaskStillTriggers()=runBlocking(Dispatchers.IO) {
        assertEquals(ScheduleRefreshResult.APPLIED,refresh())
        val first=repo.snapshot()
        repo.scheduleRefresher.beforeApply={error("Same input must not calculate again")}
        repeat(4){assertEquals(ScheduleRefreshResult.UNCHANGED,refresh(now.plusSeconds(it+1L)))}
        assertEquals(first,repo.snapshot())
        repo.scheduleRefresher.beforeApply=null
        val newTask=task.copy(id="new-task",nodeId="cpp-068")
        repo.dao.putTasks(listOf(newTask))
        assertEquals(ScheduleRefreshResult.APPLIED,refresh(now.plusSeconds(10)))
        assertTrue(repo.snapshot().assignments.any { it.taskId==newTask.id })
    }

    @Test fun lateResultCannotOverwriteCompletionBookmarkOrClearedNote()=runBlocking(Dispatchers.IO) {
        repo.scheduleRefresher.beforeApply={
            repo.dao.putTasks(listOf(task.copy(status="已完成",note="用户完成后记录")))
            repo.putRecord("book-progress:${task.nodeId}",BookProgress(task.nodeId,completedUnits=1))
            repo.putRecord("task-note-draft:${task.id}","")
        }
        assertEquals(ScheduleRefreshResult.STALE,refresh())
        assertEquals("已完成",repo.dao.tasks().single().status)
        assertEquals("用户完成后记录",repo.dao.tasks().single().note)
        assertEquals(1,repo.snapshot().progress(task.nodeId).completedUnits)
        assertEquals("",repo.snapshot().record<String>("task-note-draft:${task.id}"))
        repo.scheduleRefresher.beforeApply=null
        assertEquals(ScheduleRefreshResult.APPLIED,refresh())
    }

    @Test fun changedCourseRejectsOldProjectionAndTheNextPlanHonorsItsBuffer()=runBlocking(Dispatchers.IO) {
        repo.setExamFocusMode(false,replan=false)
        val course=CourseSchedule("new-course","新挡期",2,1140,1200)
        repo.scheduleRefresher.beforeApply={repo.saveCourse(course,replan=false)}
        assertEquals(ScheduleRefreshResult.STALE,refresh())
        assertEquals(course,repo.dao.courses().single())
        repo.scheduleRefresher.beforeApply=null
        assertEquals(ScheduleRefreshResult.APPLIED,refresh())
        assertTrue(repo.dao.assignments().single().startMinute>=1215)
    }

    @Test fun aPendingUserWriteRollsBackAnAlreadyAppliedDiff()=runBlocking(Dispatchers.IO) {
        val original=repo.snapshot()
        repo.scheduleRefresher.beforeCommit={
            assertTrue(repo.dao.assignments().single().startMinute>=1140)
            repo.noteScheduleWriteStarted()
        }
        assertEquals(ScheduleRefreshResult.STALE,refresh())
        assertEquals(original,repo.snapshot())
        repo.scheduleRefresher.beforeCommit=null
        repo.dao.putTasks(listOf(task.copy(note="后续用户修改")))
        assertEquals(ScheduleRefreshResult.APPLIED,refresh())
        assertEquals("后续用户修改",repo.dao.tasks().single().note)
    }

    @Test fun cancellationNeverMarksTheInputAsSuccessful()=runBlocking(Dispatchers.IO) {
        val original=repo.snapshot()
        repo.scheduleRefresher.beforeApply={throw CancellationException("intentional")}
        try {refresh();fail("must propagate cancellation")}catch(_:CancellationException){}
        assertEquals(original,repo.snapshot())
        repo.scheduleRefresher.beforeApply=null
        assertEquals(ScheduleRefreshResult.APPLIED,refresh())
    }

    @Test fun clockCrossingOriginalSlotBoundaryRejectsTheLatePlan()=runBlocking(Dispatchers.IO) {
        repo.dao.putAssignments(listOf(TaskAssignment(task.id,task.id,task.date,1142,1172)))
        val original=repo.snapshot()
        assertEquals(ScheduleRefreshResult.STALE,refresh(clock={now.plusMinutes(4)}))
        assertEquals(original,repo.snapshot())
        assertEquals(ScheduleRefreshResult.APPLIED,refresh(now.plusMinutes(4)))
        assertTrue(repo.dao.assignments().single().startMinute>=1144)
    }

    @Test fun movingAcrossUniqueKeysPreservesAttemptsAndSessionIdentity()=runBlocking(Dispatchers.IO) {
        val second=task.copy(id="tomorrow",date="2026-10-21")
        repo.dao.putTasks(listOf(second))
        repo.dao.putAssignments(listOf(TaskAssignment(second.id,second.id,second.date,630,660)))
        repo.dao.putAvailability(listOf(StudyAvailability("refresh-2",2,0,1440,true)))
        val session=LearningSession("history",task.id,task.date,60,1)
        val attempt=PracticeAttempt("score",task.id,task.nodeId,task.date,80,0,"知识点小测")
        repo.dao.putSessions(listOf(session));repo.dao.putAttempts(listOf(attempt))
        assertEquals(ScheduleRefreshResult.APPLIED,refresh())
        assertEquals(session,repo.dao.sessions().single())
        assertEquals(attempt,repo.dao.attempts().single())
        assertEquals(setOf(task.id,second.id),repo.dao.tasks().map { it.id }.toSet())
    }

    @Test fun liveHeartbeatIsPreservedAndDoesNotInvalidateAnUnchangedProjection()=runBlocking(Dispatchers.IO) {
        repo.dao.putTasks(listOf(task.copy(status="学习中")))
        val session=LearningSession("live",task.id,task.date,10,1)
        repo.dao.putSessions(listOf(session))
        app.getSharedPreferences("study-timer",0).edit().putString("task",task.id).commit()
        repo.scheduleRefresher.beforeApply={repo.dao.putSessions(listOf(session.copy(seconds=15,recordedAt=2)))}
        assertEquals(ScheduleRefreshResult.APPLIED,refresh())
        assertEquals(15L,repo.dao.sessions().single().seconds)
        repo.dao.putSessions(listOf(session.copy(seconds=20,recordedAt=3)))
        repo.scheduleRefresher.beforeApply={error("a heartbeat must not queue a full projection")}
        assertEquals(ScheduleRefreshResult.UNCHANGED,refresh(now.plusSeconds(5)))
        assertEquals(20L,repo.dao.sessions().single().seconds)
    }
}
