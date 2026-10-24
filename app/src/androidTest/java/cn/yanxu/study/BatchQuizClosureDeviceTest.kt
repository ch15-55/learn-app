package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.TaskScopes
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Caller supplies the accepted batch; never silently falls back to an older release's units. */
class BatchQuizClosureDeviceTest {
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private val name="batch-quiz-closure.db"
    private val saved get()=File(app.filesDir,"batch-quiz-readback.json")
    private fun open() {db=Room.databaseBuilder(app,StudyDatabase::class.java,name).build();repo=Repository(app,db)}

    @Test fun exercisesOrReadsBackRequestedBatch()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val args=InstrumentationRegistry.getArguments()
        val units=args.getString("batchUnits").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        assertEquals("pass the actual accepted batch explicitly",20,units.size)
        assertEquals(20,units.distinct().size)
        val stage=args.getString("batchStage") ?: "exercise"
        require(stage in setOf("exercise","verify"))
        if(stage=="exercise")app.deleteDatabase(name)
        open()
        try {
            if(stage=="exercise") {
                repo.initialize(false)
                val initial=repo.snapshot()
                val start=LocalDate.of(2026,10,22)
                repo.saveProfile(initial.profile.copy(startDate=start.toString(),dailyMinutes=120,onboarded=true,semesterStart="2026-09-07",politicsStart="2099-01-01"),initial.goal)
                repo.dao.clearAvailability();repo.dao.putAvailability(AvailabilityTemplate.defaults())
                repo.planFoundation(start,LocalDateTime.of(2026,10,21,8,0))
                val planned=repo.snapshot()
                val byUnit=planned.tasks.associateBy { it.id.removePrefix("h6:") }
                for(unit in units) {
                    val task=byUnit[unit] ?: error("not in the actual projection: $unit")
                    assertEquals("二轮",task.kind)
                    repo.bindScheduledQuizzes(listOf(task))
                    val s=repo.snapshot()
                    val scope=TaskScopes.of(s,task) ?: error("no scope $unit")
                    assertEquals(unit,scope.unitId)
                    val paper=repo.horizonQuizzes.match(scope,task) ?: error("no catalog match $unit")
                    val binding=s.record<TaskQuizBinding>("task-quiz:${task.id}") ?: error("no binding $unit")
                    assertEquals(unit,binding.unitId)
                    assertEquals(paper.questions,binding.questions)
                    val questions=repo.questions(s,task)
                    assertEquals(5,questions.size)
                    val selections=questions.mapIndexed { i,q -> if(i!=0)q.answers else
                        if(q.answers.size>1)q.answers.take(1) else listOf(q.options.indices.first { it !in q.answers }) }
                    val seal=quizPaperSeal(binding.assessmentId,questions)
                    suspend fun submit()=repo.saveQuiz(task.id,selections,0,questions.map { it.id },binding.fingerprint,binding.assessmentId,seal)
                    assertEquals(80,submit().accuracy)
                    submit()
                    assertEquals(1,repo.dao.attempts().count { it.taskId==task.id })
                    assertTrue(repo.dao.wrong().any { it.taskId==task.id })
                    val retry=repo.saveQuizRetry(task.id,questions.first().id,questions.first().answers,false)
                    assertEquals(1,retry.outcomes.size)
                    assertEquals(80,repo.dao.attempts().single { it.taskId==task.id && it.mode in setOf("知识点小测","应用小测") }.accuracy)
                    assertEquals(1,repo.dao.attempts().count { it.taskId==task.id && it.mode=="错题重做" })
                    val progress=repo.snapshot().progress(task.nodeId)
                    repo.putRecord("book-progress:${task.nodeId}",progress.copy(locator="设备合成定位：$unit"))
                    assertEquals(progress.completedUnits,repo.snapshot().progress(task.nodeId).completedUnits)
                    assertEquals(questions,repo.questions(repo.snapshot(),task))
                    println("BATCH_UNIT unit=$unit questions=5 score=80 attempts=1 retry=1 bookmark=saved")
                }
                val template=byUnit.getValue(units.first())
                val bad=listOf("cs-998#r2#0#1",units.first().substringBefore("#r2")+"#r2#999#0",
                    units.first().substringBefore("#r2")+"#r2#0#999",units.first().replace("#r2",""))
                bad.forEach { unit ->
                    val fake=template.copy(id="h6:$unit",nodeId=unit.substringBefore('#'),customSource=template.customSource.replace("单元：${units.first()}","单元：$unit"))
                    val scope=TaskScopes.of(repo.snapshot(),fake)
                    assertNull("forged identity/round/section/step must be rejected: $unit",scope?.let {repo.horizonQuizzes.match(it,fake)})
                }
                val all=repo.snapshot()
                val taskIds=units.map { "h6:$it" }.toSet()
                val nodeIds=units.map { it.substringBefore('#') }.toSet()
                val versionIds=taskIds.flatMap { id ->listOf("task-identity:$id","task-quiz:$id","quiz-draft:$id","quiz-retry:$id") }.toSet()+nodeIds.map { "book-progress:$it" }
                val expected=StudySnapshot(tasks=all.tasks.filter { it.id in taskIds },attempts=all.attempts.filter { it.taskId in taskIds },
                    wrong=all.wrong.filter { it.taskId in taskIds },versions=all.versions.filter { it.id in versionIds })
                saved.writeText(repo.gson.toJson(expected))
                db.close();open()
            }
            val expected=repo.gson.fromJson(saved.readText(),StudySnapshot::class.java)
            val actual=repo.snapshot()
            assertEquals(20,expected.tasks.size);assertEquals(40,expected.attempts.size);assertEquals(20,expected.wrong.size)
            assertEquals(20,expected.attempts.count { it.mode in setOf("知识点小测","应用小测") })
            assertEquals(20,expected.attempts.count { it.mode=="错题重做" })
            expected.tasks.forEach { assertEquals(it,actual.tasks.single { row ->row.id==it.id }) }
            expected.attempts.forEach { assertEquals(it,actual.attempts.single { row ->row.id==it.id }) }
            expected.wrong.forEach { assertEquals(it,actual.wrong.single { row ->row.id==it.id }) }
            expected.versions.forEach { assertEquals(it,actual.versions.single { row ->row.id==it.id }) }
            units.forEach { unit ->
                val task=actual.tasks.single { it.id=="h6:$unit" }
                assertEquals(5,repo.questions(actual,task).size)
                assertEquals(unit,TaskScopes.of(actual,task)?.unitId)
            }
            println("BATCH_CLOSURE stage=$stage units=20/20 questions=100/100 firstAttempts=20/20 retryAttempts=20/20 wrong=20/20 versions=${expected.versions.size}/${expected.versions.size}")
        } finally {db.close()}
    }
}
