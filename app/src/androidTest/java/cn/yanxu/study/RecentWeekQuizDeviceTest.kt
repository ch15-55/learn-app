package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.TaskScopes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** 与 JVM 投影相互核对：实际落库、正常绑卷、五题作答和历史身份保护。 */
class RecentWeekQuizDeviceTest {
    @Test fun frozenDenominatorMatchesPersistentBindingsAndScores()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val app=ApplicationProvider.getApplicationContext<YanXuApp>()
        val db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build()
        val repo=Repository(app,db)
        val from=LocalDate.of(2026,10,31)
        try {
            repo.initialize(false);val s=repo.snapshot()
            repo.dao.put(s.profile.copy(onboarded=true,startDate=from.toString(),politicsStart="2099-01-01",semesterStart="2026-09-07"))
            repo.dao.clearAvailability();repo.dao.putAvailability(AvailabilityTemplate.defaults())
            repo.planFoundation(from,from.minusDays(1).atTime(8,0))
            val before=repo.snapshot()
            val tasks=before.tasks.filter{it.date>=from.toString() && it.date<=from.plusDays(6).toString()}.sortedBy{it.id}
            val input=File(app.getExternalFilesDir(null),"reliability-20261031/quiz-scope.json")
            val projected=com.google.gson.JsonParser.parseString(input.readText()).asJsonObject.getAsJsonArray("tasks").map{it.asJsonObject}
            val frozen=projected.map{it.get("taskId").asString}.toSet()
            val expectedBound=projected.filter{it.get("valid").asBoolean}.map{it.get("taskId").asString}.toSet()
            assertEquals("JVM/Room task set; do not silently change the denominator",frozen,tasks.map{it.id}.toSet())
            val rows=tasks.map{task->
                val scope=TaskScopes.of(before,task)
                val binding=before.record<TaskQuizBinding>("task-quiz:${task.id}")
                val view=taskQuiz(before,task)
                val valid=binding!=null && binding.unitId==scope?.unitId && !view.stale && view.questions.legalPaper()
                if(valid){
                    assertEquals(repo.horizonQuizzes.match(scope!!,task)!!.questions.map{it.id},binding!!.questions.map{it.id})
                    repo.saveQuiz(task.id,view.questions.map{it.answers},0,guessFlags=List(5){false})
                    val attempt=repo.snapshot().attempts.last{it.taskId==task.id}
                    assertNotNull(repo.quizResult(attempt));assertEquals(100,attempt.accuracy)
                }
                mapOf("taskId" to task.id,"unitId" to scope?.unitId,"date" to task.date,"minutes" to task.minutes,"valid" to valid,"questionIds" to view.questions.map{it.id},"reason" to if(valid)"bound_five" else before.record<QuizMiss>("quiz-miss:${task.id}")?.reason.orEmpty(),"sourceUnconfirmed" to (!valid && task.nodeId=="english-129"))
            }
            val scores=repo.snapshot().attempts
            assertEquals("Host catalog and installed APK effective bindings must agree",expectedBound,rows.filter{it["valid"]==true}.map{it["taskId"] as String}.toSet())
            repo.bindScheduledQuizzes(tasks)
            assertEquals("Rebinding must not rewrite historical grades",scores,repo.snapshot().attempts)
            assertEquals(tasks.size,rows.count{it["valid"]==true}+rows.count{it["valid"]==false})
            val out=File(app.getExternalFilesDir(null),"reliability-20261031/quiz-binding-results.json")
            out.writeText(repo.gson.toJson(mapOf("synthetic" to true,"expected" to frozen.size,"read" to rows.size,"omitted" to 0,"valid" to rows.count{it["valid"]==true},"missing" to rows.count{it["valid"]==false},"tasks" to rows)))
            println("RECENT_BINDING read=${rows.size} expected=${frozen.size} omitted=0 valid=${rows.count{it["valid"]==true}} missing=${rows.count{it["valid"]==false}}")
        } finally {db.close()}
    }
}
