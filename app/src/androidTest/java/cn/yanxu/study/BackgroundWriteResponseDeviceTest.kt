package cn.yanxu.study

import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizQuestion
import cn.yanxu.study.engine.StudyMaterials
import cn.yanxu.study.ui.StudyTimerService
import cn.yanxu.study.ui.StudyViewModel
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

/** Only one onActivity capture; sampling reads flows/real rows and never polls the UI tree. */
class BackgroundWriteResponseDeviceTest {
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get()=app.repository
    private val optimized get()=InstrumentationRegistry.getArguments().getString("optimized")=="true"
    private fun main(block:()->Unit)=InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    private suspend fun waitFor(timeout:Long=3000, condition:suspend ()->Boolean) {
        withTimeout(timeout){while(!condition())delay(20)}
    }
    @Test fun fullArchiveWritesAreReadBackDuringAnActualReplan()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app.stopService(Intent(app,StudyTimerService::class.java))
        app.getSharedPreferences("study-timer",0).edit().clear().commit()
        val frozen=repo.gson.fromJson(File(app.filesDir,"startup-write-fixed-225.json").readText(),StudySnapshot::class.java)
        app.database.clearAllTables()
        repo.db.withTransaction {
            frozen.profiles.forEach { repo.dao.put(it) }; frozen.goals.forEach { repo.dao.put(it) }
            repo.dao.putSubjects(frozen.subjects);repo.dao.putNodes(frozen.nodes);repo.dao.putTasks(frozen.tasks);repo.dao.putAssignments(frozen.assignments)
            repo.dao.putSessions(frozen.sessions);repo.dao.putImages(frozen.images);repo.dao.putAttempts(frozen.attempts);repo.dao.putWrong(frozen.wrong)
            repo.dao.putReviews(frozen.reviews);repo.dao.putMastery(frozen.mastery);repo.dao.putCourses(frozen.courses);repo.dao.putAvailability(frozen.availability)
            repo.dao.putReflections(frozen.reflections);repo.dao.putExams(frozen.exams);repo.dao.putVersions(frozen.versions)
        }
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm:StudyViewModel
            scenario.onActivity { vm=ViewModelProvider(it)[StudyViewModel::class.java] }
            withTimeout(60000){vm.state.first { it?.profile?.onboarded==true };vm.busy.first { !it }}
            if(optimized)withTimeout(90000){vm.scheduleUpdating.first { !it }}
            val today=LocalDate.now().toString()
            val minute=java.time.LocalTime.now().let { it.hour*60+it.minute }.coerceAtMost(1436)
            val minutes=minOf(25,(1440-minute-2)/2).coerceAtLeast(1)
            val node=repo.dao.nodes().first { it.id=="cpp-067" }
            val material=StudyMaterials.assignment(node,minutes,1)
            val task=LearningTask("response-a",node.id,today,material.title,minutes,kind="响应验证1",customSource=material.text)
            val second=task.copy(id="response-b",kind="响应验证2")
            repo.dao.putTasks(listOf(task,second))
            repo.dao.putAvailability(listOf(StudyAvailability("response-window",LocalDate.now().dayOfWeek.value,minute,1440)))
            repo.dao.putAssignments(listOf(TaskAssignment(task.id,task.id,today,minute+1,minute+1+minutes,true),TaskAssignment(second.id,second.id,today,minute+2+minutes,minute+2+2*minutes,true)))
            val questions=(1..5).map { QuizQuestion("response-q$it","合成写入验证 $it",listOf("正确","错误一","错误二","错误三"),listOf(0),"合成验证",coversCurrent=true) }
            repo.bindTaskQuiz(task.id,questions,objective="合成写入响应",assessmentId="response-paper")
            val captured=CompletableDeferred<Unit>()
            val calculated=CompletableDeferred<Unit>()
            val release=CompletableDeferred<Unit>()
            var stale=false
            main {
                vm.schedulePlanOverride={
                    if(optimized) {
                        repo.scheduleRefresher.afterCapture={captured.complete(Unit);repo.scheduleRefresher.afterCapture=null}
                        stale=repo.refreshSchedule(rollover=false,from=LocalDate.now().plusDays(1),recalculate=true)==ScheduleRefreshResult.STALE
                    } else {
                        captured.complete(Unit)
                        repo.plan(LocalDate.now().plusDays(1),recalculate=true)
                    }
                    calculated.complete(Unit)
                    release.await()
                }
                vm.refreshScheduleAfterSave()
            }
            try {
                withTimeout(90000){captured.await()}
                val key="task-note-draft:${task.id}"
                val noteStart=SystemClock.elapsedRealtime()
                main {vm.flushText(key,vm.currentDraftEpoch(key),"重排期间保存的笔记")}
                if(!optimized) {
                    delay(3000)
                    assertNull("baseline counterexample must really be blocked",repo.dao.versionById(key))
                    println("RESPONSE_BASELINE draftBlockedAtLeastMs=3000 tasks=${repo.dao.tasks().size}")
                    release.complete(Unit)
                    withTimeout(90000){calculated.await()}
                    waitFor(30000){repo.dao.versionById(key)!=null}
                    println("RESPONSE_BASELINE draftPersistedMs=${SystemClock.elapsedRealtime()-noteStart}")
                } else {
                    waitFor {repo.snapshot().record<String>(key)=="重排期间保存的笔记"}
                    val noteMs=SystemClock.elapsedRealtime()-noteStart
                    val draftStart=SystemClock.elapsedRealtime()
                    main {vm.saveQuizDraft(task.id,QuizDraft(List(5){1},0,active=true,questions=questions),vm.currentDraftEpoch("quiz-draft:${task.id}"))}
                    waitFor {repo.dao.versionById("quiz-draft:${task.id}")!=null}
                    val draftMs=SystemClock.elapsedRealtime()-draftStart
                    val saved1=CompletableDeferred<String?>();val saved2=CompletableDeferred<String?>()
                    val quizStart=SystemClock.elapsedRealtime()
                    main {
                        vm.bumpDraftEpoch("quiz-draft:${task.id}")
                        vm.actResult({repo.saveQuiz(task.id,questions.map { it.answers },0)}){saved1.complete(it)}
                        vm.actResult({repo.saveQuiz(task.id,questions.map { it.answers },0)}){saved2.complete(it)}
                    }
                    withTimeout(3000){assertNull(saved1.await());assertNull(saved2.await())}
                    val quizMs=SystemClock.elapsedRealtime()-quizStart
                    assertEquals(1,repo.dao.attempts().count { it.taskId==task.id })
                    main {vm.flushText(key,vm.currentDraftEpoch(key),"");vm.startTimer(task)}
                    waitFor {repo.snapshot().record<String>(key)==""}
                    waitFor(8000){repo.dao.sessions().any { it.taskId==task.id && it.seconds>=5 }}
                    val first=repo.dao.sessions().first { it.taskId==task.id }
                    val beat=app.getSharedPreferences("study-timer",0).getLong("lastBeat",0)
                    delay(1200)
                    val beat2=app.getSharedPreferences("study-timer",0).getLong("lastBeat",0)
                    assertTrue("heartbeat must advance during projection",beat2>beat)
                    main {vm.pauseTimer()}
                    waitFor {StudyTimerService.task.value==null}
                    val stopped=repo.dao.sessions().first { it.id==first.id }
                    assertTrue(stopped.seconds>=first.seconds)
                    main {vm.startTimer(second)}
                    waitFor {StudyTimerService.task.value==second.id}
                    delay(1200)
                    main {vm.pauseTimer()}
                    waitFor {StudyTimerService.task.value==null}
                    assertTrue(repo.dao.sessions().any { it.taskId==second.id && it.seconds>=1 })
                    println("RESPONSE_OPTIMIZED noteMs=$noteMs draftMs=$draftMs quizDuplicateReadbackMs=$quizMs timerFirstSeconds=${first.seconds} timerFinalSeconds=${stopped.seconds} heartbeatAdvanceMs=${beat2-beat} tasks=${repo.dao.tasks().size}")
                    release.complete(Unit)
                    withTimeout(90000){calculated.await()}
                    assertTrue("writes must invalidate the captured projection",stale)
                    assertEquals("",repo.snapshot().record<String>(key))
                    assertEquals(1,repo.dao.attempts().count { it.taskId==task.id })
                    val actual=repo.snapshot()
                    val expected=StudySnapshot(tasks=actual.tasks.filter { it.id in setOf(task.id,second.id) },
                        sessions=actual.sessions.filter { it.taskId in setOf(task.id,second.id) },
                        attempts=actual.attempts.filter { it.taskId==task.id },
                        versions=actual.versions.filter { it.id==key })
                    File(app.filesDir,"background-response-readback.json").writeText(repo.gson.toJson(expected))
                }
            } finally {
                release.complete(Unit)
                main {vm.schedulePlanOverride=null;vm.pauseTimer()}
                if(optimized)repo.scheduleRefresher.afterCapture=null
            }
        }
    }
    @Test fun forceStopReadsTheSameSavedIdentities()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val expected=repo.gson.fromJson(File(app.filesDir,"background-response-readback.json").readText(),StudySnapshot::class.java)
        val actual=repo.snapshot()
        assertEquals(2,expected.tasks.size)
        assertEquals(setOf("response-a","response-b"),expected.sessions.map { it.taskId }.toSet())
        assertEquals(1,expected.attempts.size)
        assertEquals(1,expected.versions.size)
        expected.tasks.forEach { t -> assertEquals(t.nodeId,actual.tasks.single { it.id==t.id }.nodeId) }
        expected.sessions.forEach { row -> assertEquals(row,actual.sessions.single { it.id==row.id }) }
        expected.attempts.forEach { row -> assertEquals(row,actual.attempts.single { it.id==row.id }) }
        expected.versions.forEach { row -> assertEquals(row,actual.versions.single { it.id==row.id }) }
        println("FORCE_STOP_READBACK tasks=${expected.tasks.size}/${expected.tasks.size} sessions=${expected.sessions.size}/${expected.sessions.size} attempts=${expected.attempts.size}/${expected.attempts.size} notes=${expected.versions.size}/${expected.versions.size}")
    }
}
