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
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

class Feasibility179Test {
 private val context=ApplicationProvider.getApplicationContext<Context>()
 private lateinit var db:StudyDatabase
 private lateinit var r:Repository
 private lateinit var oldPrefs:String
 private val day=LocalDate.now()
 @Before fun seed()=runBlocking{
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  context.deleteDatabase("feasible179.db");db=Room.databaseBuilder(context,StudyDatabase::class.java,"feasible179.db").build();r=Repository(context,db);r.initialize(true);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal);r.dao.clearTasks();r.saveProgram(StudyProgram(startDate=day.toString(),initialMinutes=25,ceilingMinutes=180),false);Unit
 }
 @After fun finish()=runBlocking{r.restorePreferences(oldPrefs);db.close();context.deleteDatabase("feasible179.db");Unit}
 private fun receipt(name:String,value:Any){File(context.getExternalFilesDir(null),"feasible179-$name.json").writeText(r.gson.toJson(value))}
 private fun fullWindows()=(1..7).map{StudyAvailability("full-$it",it,480,1320)}
 private fun scope(s:StudySnapshot,ids:List<String>):StudySnapshot=s.copy(nodes=s.nodes.filter{it.id in ids}.map{it.copy(prerequisites=if(it.id=="math-009")"math-008" else "")},tasks=emptyList(),assignments=emptyList(),courses=emptyList(),availability=fullWindows())
 private fun metrics(s:StudySnapshot,p:FoundationProjection):Map<String,Any>{
  val byDate=p.tasks.groupBy{it.date};val start=day;val end=p.tasks.maxOfOrNull{LocalDate.parse(it.date)} ?: day
  val tracks=p.tasks.groupBy{FoundationHorizon.sourceField(it.customSource,"学习线")}.mapValues{(_,tasks)->
   val dates=tasks.map{it.date}.distinct().sorted();val gaps=dates.zipWithNext().map{ChronoUnit.DAYS.between(LocalDate.parse(it.first),LocalDate.parse(it.second))}
   mapOf("tasks" to tasks.size,"minutes" to tasks.sumOf{it.minutes},"foundationTasks" to tasks.filter{it.kind=="基础"},"round2Count" to tasks.count{it.kind=="二轮"},"keepCount" to tasks.count{it.kind=="二轮巩固"},"maxGapDays" to (gaps.maxOrNull() ?: 0),"dates" to dates)
  }
  val activeDays=byDate.keys.sorted();val streaks=mutableListOf<Int>();var streak=0;var current=start
  while(current<=end){if(current.toString() in byDate)streak++ else {streaks+=streak;streak=0};current=current.plusDays(1)};streaks+=streak
  return mapOf("summary" to p.summary,"taskCount" to p.tasks.size,"foundationCount" to p.tasks.count{it.kind=="基础"},"totalMinutes" to p.tasks.sumOf{it.minutes},"daysWithTasks" to byDate.size,"calendarDays" to (ChronoUnit.DAYS.between(start,end)+1),"maxConsecutiveStudyDays" to (streaks.maxOrNull() ?: 0),"daily" to byDate.mapValues{(date,tasks)->mapOf("minutes" to tasks.sumOf{it.minutes},"budget" to Planner.suggestedMinutes(s,LocalDate.parse(date)),"taskCount" to tasks.size)},"tracks" to tracks)
 }
 @Test fun realTimetableProjectionFitsDeclaredWindowsPositiveControl()=runBlocking{
  val s=r.snapshot();val before=r.gson.toJson(s);val started=System.currentTimeMillis();val p=FoundationHorizon.project(s,day);val elapsed=System.currentTimeMillis()-started
  receipt("real-timetable-plan",mapOf("elapsedMs" to elapsed,"courses" to s.courses,"availability" to s.availability,"metrics" to metrics(s,p),"tasks" to p.tasks,"assignments" to p.assignments))
  assertFalse(p.summary.complete);assertTrue(p.tasks.all{it.date<=FoundationHorizon.ROUND_ONE_END});assertEquals(before,r.gson.toJson(s));var memory=s.copy(tasks=emptyList(),assignments=emptyList())
  p.tasks.sortedWith(compareBy({it.date},{p.assignments.first{a->a.taskId==it.id}.startMinute})).forEach{t->val a=p.assignments.first{it.taskId==t.id};assertEquals(t.minutes,a.endMinute-a.startMinute);assertTrue(Planner.freeSlots(memory,LocalDate.parse(t.date)).any{a.startMinute>=it.start && a.endMinute<=it.end});memory=memory.copy(tasks=memory.tasks+t,assignments=memory.assignments+a)}
  assertTrue(p.tasks.groupBy{it.date}.all{(date,tasks)->tasks.sumOf{it.minutes}<=Planner.suggestedMinutes(s,LocalDate.parse(date))});Unit
 }
 @Test fun partialSectionCompletionMustAllowAnotherSmallTaskTomorrow()=runBlocking{
  r.planFoundation(day,day.atStartOfDay());val t=r.dao.tasks().filter{it.kind=="基础"}.minWithOrNull(compareBy({it.date},{it.id}))!!
  r.dao.putTasks(listOf(t.copy(status="已完成",steps=7)));r.putRecord("book-progress:${t.nodeId}",BookProgress(t.nodeId,locator="本小节只完成一小段，还没有结束",nextExercise="3",sectionFinished=false,sectionIndex=0))
  val before=r.gson.toJson(r.snapshot());val result=runCatching{r.replanForward(LocalDate.parse(t.date).plusDays(1),LocalDate.parse(t.date).plusDays(1).atStartOfDay())}
  receipt("partial-section-replan",mapOf("finishedTask" to t,"bookProgress" to r.snapshot().progress(t.nodeId),"replanSucceeded" to result.isSuccess,"error" to result.exceptionOrNull()?.message,"oldTaskKept" to r.dao.tasks().any{it.id==t.id && it.finished()},"failureRolledBack" to (before==r.gson.toJson(r.snapshot()))))
  assertTrue("一小步完成但本节没结束时，应能生成新的接续小步，不能与历史任务ID冲突",result.isSuccess);Unit
 }
 @Test fun protectedFuturePrerequisiteCannotUnlockEarlierDependent()=runBlocking{
  val s=scope(r.snapshot(),listOf("math-008","math-009"));val later=day.plusDays(30)
  val t=LearningTask("protected-future","math-008",later.toString(),"已有草稿的前置任务",25,note="已记录待继续")
  val input=s.copy(tasks=listOf(t),assignments=listOf(TaskAssignment(t.id,t.id,t.date,600,625)))
  val p=FoundationHorizon.project(input,day);val dependent=p.tasks.filter{it.nodeId=="math-009" && it.kind=="基础"}
  receipt("future-prerequisite",mapOf("preservedPrerequisite" to t,"dependents" to dependent,"summary" to p.summary))
  assertTrue("预留到30天后的前置任务不能当作今天已经完成，让后续内容提前出现",dependent.all{it.date>=t.date});Unit
 }
 @Test fun foundationEndCannotPrecedePreservedUnfinishedFoundation()=runBlocking{
  val s=scope(r.snapshot(),listOf("math-008"));val later=day.plusDays(30);val t=LearningTask("protected-late","math-008",later.toString(),"仍未完成的基础",25,note="待继续")
  val p=FoundationHorizon.project(s.copy(tasks=listOf(t),assignments=listOf(TaskAssignment(t.id,t.id,t.date,600,625))),day)
  receipt("premature-foundation-end",mapOf("existingFoundationDate" to later.toString(),"summary" to p.summary,"generatedTasks" to p.tasks))
  assertTrue("基础结束日不能早于保留任务的预计完成日",p.summary.foundationEnd>=later.toString());Unit
 }
 @Test fun vocabularyCannotBeDeclaredFinishedWithoutFiniteWordScope()=runBlocking{
  val s=r.snapshot();val p=FoundationHorizon.project(s,day);val track=p.summary.tracks.single{it.id=="english-vocabulary"};val tasks=p.tasks.filter{it.nodeId=="english-129" && it.kind=="基础"}
  receipt("vocabulary-scope",mapOf("track" to track,"foundationTasks" to tasks,"actualWordPairs" to s.progress("english-129").wordPairs().size,"declaredComplete" to p.summary.complete))
  assertFalse("没有完整词表/累计词量时，一次只选几个词不能推算整条词汇基础已过完",p.summary.complete && track.total==1 && tasks.size==1 && s.progress("english-129").wordPairs().isEmpty());Unit
 }
 @Test fun paperPracticeMustNotSkipUnfinishedSubsection()=runBlocking{
  val s=r.snapshot();val p=FoundationHorizon.project(s,day);val tasks=p.tasks.filter{it.kind=="基础" && it.nodeId=="cs-118"}.sortedBy{it.date}
  receipt("subsection-workload",mapOf("bookSections" to OwnedBooks.sections("cs-118"),"tasks" to tasks,"unitCount" to p.summary.tracks.single{it.id=="net"}.total))
  assertTrue("只读小段、只做少量练习的任务不能各一次就代表整个1.1/1.2已全部覆盖",tasks.size>OwnedBooks.sectionCount("cs-118"));Unit
 }
 @Test fun allSubjectsMissingMustNotLookLikeAllSubjectsComplete()=runBlocking{
  val original=r.snapshot();val input=original.copy(nodes=original.nodes.filter{it.subjectId!="politics"},courses=emptyList(),availability=fullWindows())
  val p=FoundationHorizon.project(input,day);receipt("missing-politics-scope",mapOf("summary" to p.summary,"subjectsInNodes" to input.nodes.map{it.subjectId}.distinct()))
  assertFalse("标准科目存在但政治基础范围缺失时，不能直接显示全科基础已安排完成",p.summary.complete)
  assertTrue("不能仅因其他科目范围不明而碰巧返回false，须有政治缺线的诊断",p.audit.any{it.trackId=="politics" && it.state=="范围缺失"});Unit
 }
 @Test fun taskDayTotalIncludesRestAndCourseConstraintsPositiveControl()=runBlocking{
  val base=r.snapshot();val sunday=base.availability.filter{it.dayOfWeek==7}.map{it.copy(rest=true)}
  val input=base.copy(availability=base.availability.filterNot{it.dayOfWeek==7}+sunday)
  val p=FoundationHorizon.project(input,day);receipt("weekly-rest-plan",metrics(input,p));assertTrue(p.tasks.isNotEmpty());assertTrue(p.tasks.none{LocalDate.parse(it.date).dayOfWeek.value==7});Unit
 }
 @Test fun noAvailableStudyTimeDoesNotClaimFeasiblePositiveControl()=runBlocking{
  val base=r.snapshot();val input=base.copy(availability=(1..7).map{StudyAvailability("rest-$it",it,0,1440,true)})
  val p=FoundationHorizon.project(input,day);receipt("no-capacity",p.summary);assertFalse(p.summary.complete);assertTrue(p.tasks.isEmpty());assertTrue(p.summary.unfinished.isNotEmpty());Unit
 }
 @Test fun completePlanExportShouldHaveUsableReadBack()=runBlocking{
  r.planFoundation(day,day.atStartOfDay());val f=File(context.cacheDir,"feasible-progress.json");val manager=BackupManager(r);manager.exportProgress(Uri.fromFile(f));val root=com.google.gson.JsonParser.parseString(f.readText()).asJsonObject
  val template=root.getAsJsonObject("planTemplate");val plan=File(context.cacheDir,"feasible-plan.json");plan.writeText(template.toString());val result=runCatching{manager.previewPlan(Uri.fromFile(plan))}
  receipt("plan-export-readback",mapOf("exportedCount" to template.getAsJsonArray("tasks").size(),"firstTaskId" to template.getAsJsonArray("tasks").first().asJsonObject["id"].asString,"previewSucceeded" to result.isSuccess,"error" to result.exceptionOrNull()?.message))
  assertTrue("全程导出的planTemplate任务ID应被本项目预览入口识别，不能因#直接失败",result.isSuccess);Unit
 }
 @Test fun futureTaskQuestionsRemainUnavailableUntilAuthoredPositiveControl()=runBlocking{
  r.planFoundation(day,day.atStartOfDay());val s=r.snapshot();val all=s.tasks;val available=all.count{r.questions(s,it).size==5}
  receipt("authored-question-coverage",mapOf("tasks" to all.size,"withFiveQuestions" to available,"missingQuestions" to all.size-available));assertEquals(0,available);Unit
 }
 @Test fun roundTwoIsNotAllowedToVanishWhileOtherFoundationContinuesPositiveControl()=runBlocking{
  val s=r.snapshot();val p=FoundationHorizon.project(s,day)
  val early=p.summary.tracks.filter{row->row.projectedFoundationEnd.isNotBlank() && row.projectedFoundationEnd<FoundationHorizon.ROUND_ONE_END && p.audit.filter{it.trackId==row.id}.all{it.state in listOf("已安排","已完成")}};assertTrue(early.isNotEmpty())
  receipt("round-two-presence",mapOf("end" to p.summary.foundationEnd,"tracks" to early))
  assertTrue(early.all{it.round2Placed>0});assertTrue(p.tasks.any{it.kind=="二轮"});assertTrue(p.summary.tracks.all{it.actualRound==1});Unit
 }
 @Test fun completedReadingTrackMustNotDisappearForAWholeMonth()=runBlocking{
  val p=FoundationHorizon.project(r.snapshot(),day);val end=p.summary.tracks.single{it.id=="english-reading"}.projectedFoundationEnd
  val dates=p.tasks.filter{FoundationHorizon.sourceField(it.customSource,"学习线")=="english-reading" && it.date>=end}.map{it.date}.distinct().sorted()
  val gaps=dates.zipWithNext().map{mapOf("from" to it.first,"to" to it.second,"days" to ChronoUnit.DAYS.between(LocalDate.parse(it.first),LocalDate.parse(it.second)))}
  receipt("reading-maintenance-gaps",mapOf("foundationEnd" to end,"gaps" to gaps,"dates" to dates))
  assertTrue("已过基础的英语阅读不应在二轮安排中无提示消失一个多月",dates.zipWithNext().all{ChronoUnit.DAYS.between(LocalDate.parse(it.first),LocalDate.parse(it.second))<=30});Unit
 }
 @Test fun oldWeeklyEntryShouldNotAppendAnotherFoundationStream()=runBlocking{
  r.planFoundation(day,day.atStartOfDay());val before=r.snapshot();val future=day.plusDays(150);r.plan(future,now=future.atStartOfDay())
  val after=r.snapshot();val added=after.tasks.filter{t->before.tasks.none{it.id==t.id}}
  receipt("legacy-weekly-mixed-plan",mapOf("requestedFuture" to future.toString(),"addedTasks" to added,"addedIdentities" to added.map{after.identity(it)},"priorFoundationEnd" to before.record<FoundationSummary>(FoundationHorizon.RECORD)?.foundationEnd))
  assertTrue("已有全程计划时，旧周生成入口不能根据今天的游标另补一套未来基础任务",added.none{after.identity(it).origin=="generated"});Unit
 }
}
