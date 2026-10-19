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
import java.time.temporal.ChronoUnit

class Acceptance179RepositoryTest {
 private val context=ApplicationProvider.getApplicationContext<Context>()
 private lateinit var db:StudyDatabase
 private lateinit var r:Repository
 private lateinit var oldPrefs:String
 private val day=LocalDate.now()
 @Before fun seed()=runBlocking{
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  context.deleteDatabase("accept179.db");db=Room.databaseBuilder(context,StudyDatabase::class.java,"accept179.db").build();r=Repository(context,db);r.initialize(true);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal);r.dao.clearTasks();r.saveProgram(StudyProgram(startDate=day.toString(),initialMinutes=25,ceilingMinutes=180),false);Unit
 }
 @After fun finish()=runBlocking{r.restorePreferences(oldPrefs);db.close();context.deleteDatabase("accept179.db");Unit}
 private fun receipt(name:String,value:Any){File(context.getExternalFilesDir(null),"feasible179-extra-$name.json").writeText(r.gson.toJson(value))}
 @Test fun threePartialDaysContinueWithoutRepeatingHistory()=runBlocking{
  val node=r.dao.nodes().first{it.id=="math-008"}.copy(prerequisites="");r.dao.clearNodes();r.dao.putNodes(listOf(node));r.dao.clearCourses()
  r.planFoundation(day,day.atStartOfDay());val history=mutableListOf<LearningTask>();val steps=mutableListOf<LearningTask>()
  repeat(3){i->
   val current=r.snapshot().tasks.filter{it.nodeId==node.id && it.kind=="基础" && !it.finished()}.minBy{it.date}
   steps+=current;r.dao.putTasks(listOf(current.copy(status="已完成",steps=7,note="第${i+1}次部分完成")))
   r.putRecord("book-progress:${node.id}",BookProgress(node.id,locator="仍在同一节",nextExercise=((i+1)*3).toString(),sectionIndex=0,sectionFinished=false))
   history+=r.dao.tasks().first{it.id==current.id};val next=LocalDate.parse(current.date).plusDays(1)
   val result=runCatching{r.replanForward(next,next.atStartOfDay())}
   receipt("partial-day-$i",mapOf("current" to current,"error" to result.exceptionOrNull()?.message,"tasks" to r.dao.tasks(),"progress" to r.snapshot().progress(node.id)))
   assertTrue(result.exceptionOrNull()?.message,result.isSuccess)
   assertTrue(history.all{old->r.dao.tasks().any{it==old}})
   val continuation=r.dao.tasks().filter{it.nodeId==node.id && !it.finished()}.minBy{it.date}
   assertTrue(continuation.customSource.contains("第${(i+1)*3}题"));assertEquals(0,r.snapshot().progress(node.id).sectionIndex)
  }
  assertEquals(3,steps.map{it.id}.toSet().size);assertTrue(history.all{it.finished()});Unit
 }
 @Test fun vocabularyStillGetsPracticeWhenFullWordListIsUnknown()=runBlocking{
  val p=FoundationHorizon.project(r.snapshot(),day)
  val vocab=p.tasks.filter{FoundationHorizon.sourceField(it.customSource,"学习线")=="english-vocabulary"}
  val lastPlan=p.tasks.maxOf{it.date};val lastVocab=vocab.maxOfOrNull{it.date}
  receipt("vocabulary-maintenance",mapOf("tasks" to vocab,"lastPlanDate" to lastPlan,"lastVocabularyDate" to lastVocab,"gapDays" to (lastVocab?.let{ChronoUnit.DAYS.between(LocalDate.parse(it),LocalDate.parse(lastPlan))} ?: -1)))
  assertTrue("词表未核实也应继续复习已选词，不应只排一次样本后消失",vocab.size>1)
  assertTrue(ChronoUnit.DAYS.between(LocalDate.parse(lastVocab),LocalDate.parse(lastPlan))<=30);Unit
 }
 @Test fun exportedPlanCanApplyWithoutLosingRoundMetadata()=runBlocking{
  r.planFoundation(day,day.atStartOfDay());val before=r.snapshot();val file=File(context.cacheDir,"roundtrip179.json");val manager=BackupManager(r)
  manager.exportProgress(Uri.fromFile(file));val template=com.google.gson.JsonParser.parseString(file.readText()).asJsonObject.getAsJsonObject("planTemplate")
  val plan=File(context.cacheDir,"roundtrip179-plan.json");plan.writeText(template.toString());r.dao.clearTasks()
  val result=runCatching{manager.previewPlan(Uri.fromFile(plan))}
  receipt("export-preview",mapOf("count" to before.tasks.size,"success" to result.isSuccess,"error" to result.exceptionOrNull()?.message))
  assertTrue("全程模板应能在干净任务表预览：${result.exceptionOrNull()?.message}",result.isSuccess)
  manager.applyPlan(result.getOrThrow());val after=r.snapshot()
  val mismatches=before.tasks.filter{old->after.tasks.firstOrNull{it.id==old.id}?.kind!=old.kind}
  receipt("export-apply-metadata",mapOf("beforeTasks" to before.tasks,"afterTasks" to after.tasks,"mismatchIds" to mismatches.map{it.id}))
  assertTrue("导入不能把基础/二轮都改为自定义",mismatches.isEmpty());Unit
 }
 @Test fun noCapacityRefreshRemovesReplaceableOldForecasts()=runBlocking{
  r.planFoundation(day,day.atStartOfDay());val prior=r.snapshot();r.dao.clearAvailability();r.dao.putAvailability((1..7).map{StudyAvailability("rest-$it",it,0,1440,true)})
  val result=runCatching{r.planFoundation(day,day.atStartOfDay())};val after=r.snapshot()
  val stale=after.tasks.filter{after.identity(it).origin==FoundationHorizon.ORIGIN && !it.finished()}
  receipt("zero-capacity-refresh",mapOf("success" to result.isSuccess,"error" to result.exceptionOrNull()?.message,"oldCount" to prior.tasks.size,"retainedForecasts" to stale,"audit" to after.record<List<ScopeRow>>(FoundationHorizon.AUDIT)))
  assertTrue(result.isSuccess);assertTrue("已设全休仍保留原来的未开始预排，当前计划不能继续展示不再可执行的任务",stale.isEmpty());Unit
 }
 @Test fun beforeDeadlineScopesDoNotGetMarkedCompletedBySimulation()=runBlocking{
  val before=r.snapshot();val p=FoundationHorizon.project(before,day);receipt("cutoff-and-scope",mapOf("tasks" to p.tasks,"summary" to p.summary,"audit" to p.audit))
  assertTrue(p.tasks.isNotEmpty());assertTrue(p.tasks.all{it.date<=FoundationHorizon.ROUND_ONE_END});assertFalse(p.summary.complete)
  assertTrue(p.audit.any{it.state=="暂未安排" || it.state=="范围待核实"});assertEquals(r.gson.toJson(before),r.gson.toJson(r.snapshot()));Unit
 }
 @Test fun changeRestDayMustNotTreatFreshHorizonAsManualWork()=runBlocking{
  r.planFoundation(day,day.atStartOfDay());val before=r.snapshot()
  val target=before.tasks.map{LocalDate.parse(it.date).dayOfWeek.value}.first()
  val result=runCatching{r.saveAvailability(target,listOf(StudyAvailability("new-rest",target,0,1440,true)))}
  val after=r.snapshot()
  receipt("public-rest-day-change",mapOf("dayOfWeek" to target,"success" to result.isSuccess,"error" to result.exceptionOrNull()?.message,"unchangedOnFailure" to (r.gson.toJson(before)==r.gson.toJson(after)),"tasks" to after.tasks))
  assertTrue("从未开始的全程预排应可调整，不能当成已有学习或手动任务拒绝休息日修改：${result.exceptionOrNull()?.message}",result.isSuccess)
  assertTrue(after.tasks.none{!it.finished() && LocalDate.parse(it.date).dayOfWeek.value==target});Unit
 }
 @Test fun legacyDailyRefreshMustRespectRoundOneCutoff()=runBlocking{
  r.planFoundation(day,day.atStartOfDay());val before=r.snapshot();val afterTarget=LocalDate.parse(FoundationHorizon.ROUND_ONE_END).plusDays(1)
  r.plan(afterTarget,now=afterTarget.atStartOfDay());val after=r.snapshot()
  val added=after.tasks.filter{row->before.tasks.none{it.id==row.id}}
  receipt("legacy-cutoff-refresh",mapOf("refreshDate" to afterTarget.toString(),"added" to added))
  assertTrue("已有全程目标后，旧日常刷新不能在截止后重新生成另一套可见基础任务",added.none{it.date>FoundationHorizon.ROUND_ONE_END});Unit
 }
}
