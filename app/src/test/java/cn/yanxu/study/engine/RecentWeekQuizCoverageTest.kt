package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** 固定合成档案；分母只含 2026-10-31 至 11-06 实际排入的任务，不含内部待排台账。 */
class RecentWeekQuizCoverageTest {
    @Test fun frozenSevenDaysAreCountedFromActualTasks() {
        val assets=File(requireNotNull(System.getProperty("yanxu.assets")))
        val gson=Gson()
        val from=LocalDate.of(2026,10,31)
        val nodes=JsonParser.parseString(File(assets,"curriculum.json").readText()).asJsonObject.getAsJsonArray("nodes").map{gson.fromJson(it,SyllabusNode::class.java)}
        val base=StudySnapshot(profiles=listOf(UserProfile(startDate=from.toString(),dailyMinutes=120,onboarded=true,semesterStart="2026-09-07",politicsStart="2099-01-01")),goals=listOf(ExamGoal(examDate="2027-12-25",provisional=true)),nodes=nodes,availability=AvailabilityTemplate.defaults())
        val projection=FoundationHorizon.project(base,from)
        val tasks=projection.tasks.filter{it.date>=from.toString() && it.date<=from.plusDays(6).toString()}.sortedWith(compareBy({it.date},{it.id}))
        val state=base.copy(tasks=projection.tasks,assignments=projection.assignments)
        val catalog=HorizonQuizCatalog.parse(File(assets,"horizon_task_quizzes.json").readText())
        val rows=tasks.map{task->
            val scope=TaskScopes.of(state,task)
            val paper=scope?.let{catalog.match(it,task)}
            mapOf("taskId" to task.id,"date" to task.date,"nodeId" to task.nodeId,"kind" to task.kind,"title" to task.title,"minutes" to task.minutes,"difficulty" to task.difficulty,"customSource" to task.customSource,"unitId" to scope?.unitId,"scope" to scope,"paper" to paper,"valid" to (paper?.questions?.size==5),"reason" to (if(scope==null)"no_scope" else if(paper==null)"no_paper_or_unconfirmed_source" else "matched"))
        }
        assertTrue(tasks.isNotEmpty())
        assertEquals(tasks.size,tasks.map{it.id}.distinct().size)
        val out=File(assets,"../../../../build/reliability-20261031/quiz-scope.json").canonicalFile
        out.parentFile.mkdirs()
        out.writeText(gson.toJson(mapOf("synthetic" to true,"from" to from.toString(),"through" to from.plusDays(6).toString(),"tasks" to rows)))
        val valid=rows.count{it["valid"]==true}
        println("RECENT_WEEK read=${rows.size} expected=${tasks.size} omitted=0 valid=$valid missing=${tasks.size-valid} file=$out")
    }
}
