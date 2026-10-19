package cn.yanxu.study

import android.content.Context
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

class Acceptance1711RepositoryTest {
 private val context=ApplicationProvider.getApplicationContext<Context>()
 private lateinit var db:StudyDatabase
 private lateinit var r:Repository
 private lateinit var oldPrefs:String
 private val day=LocalDate.now()
 @Before fun seed()=runBlocking {
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  context.deleteDatabase("accept1711.db");db=Room.databaseBuilder(context,StudyDatabase::class.java,"accept1711.db").build()
  r=Repository(context,db);r.initialize(true);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal)
  r.dao.clearTasks();r.saveProgram(StudyProgram(startDate=day.toString(),initialMinutes=25,ceilingMinutes=180),false);Unit
 }
 @After fun finish()=runBlocking{r.restorePreferences(oldPrefs);db.close();context.deleteDatabase("accept1711.db");Unit}
 private fun receipt(name:String,value:Any){File(context.getExternalFilesDir(null),"accept1711-$name.json").writeText(r.gson.toJson(value))}
 private fun paper(tag:String)=(0..4).map{i->QuizQuestion("$tag-$i","当前任务问题$tag-$i",listOf("正确项","干扰甲","干扰乙","干扰丙"),listOf(0),"本任务解析",coversCurrent=true)}
 @Test fun actualReadingObjectiveChangeMustChangeScope()=runBlocking {
  val t=LearningTask("range-probe","math-016",day.toString(),"中值定理小步",30,customSource="书籍：张宇\n章节：中值定理\n单元：math-016#0\n目标：中值定理的条件与辅助函数\n今天只读：只辨别罗尔定理的三个条件\n今天只做：罗尔定理的条件判断")
  val changed=t.copy(customSource=t.customSource.replace("只辨别罗尔定理的三个条件","只辨别拉格朗日中值定理的端点差商").replace("罗尔定理的条件判断","拉格朗日中值定理的条件判断"))
  val before=quizScopeFingerprint(t,BookProgress(t.nodeId));val after=quizScopeFingerprint(changed,BookProgress(t.nodeId))
  receipt("reading-scope",mapOf("beforeTask" to t,"afterTask" to changed,"beforeFingerprint" to before,"afterFingerprint" to after))
  assertNotEquals("改变当天实际学习目标应当与普通翻页区分",before,after);Unit
 }
 @Test fun catalogMustRejectChangedScopeInsteadOfOnlyMatchingUnit()=runBlocking {
  val task=LearningTask("h6:math-016#0","math-016",day.toString(),"自改学习范围",30,"基础",customSource="书籍：另一份自备材料\n单元：math-016#0\n章节：同一知识点的另一学习范围\n目标：本次只读拉格朗日定理的端点差商，不学罗尔和辅助函数\n今天只读：仅本材料指定的一段")
  r.dao.putTasks(listOf(task));r.bindScheduledQuizzes(listOf(task))
  val view=taskQuiz(r.snapshot(),task)
  receipt("catalog-scope",mapOf("task" to task,"binding" to r.snapshot().record<TaskQuizBinding>("task-quiz:${task.id}"),"questions" to view.questions))
  assertTrue("不能因为单元、知识点、类型相同就给不同材料目标重新盖章",view.questions.isEmpty());Unit
 }
 @Test fun mismatchedActiveDraftMustNotBeGradedAgainstAnotherPaper()=runBlocking {
  val t=LearningTask("draft-mismatch1711","cs-118",day.toString(),"错卷提交边界",30)
  r.dao.putTasks(listOf(t));val q=paper("bound");r.bindTaskQuiz(t.id,q,objective="绑定的当前任务")
  val other=paper("other").map{it.copy(prompt="另一份卷的实际题干")}
  r.putRecord("quiz-draft:${t.id}",QuizDraft(List(5){2},0,4,true,other))
  val result=runCatching{r.saveQuiz(t.id,List(5){listOf(1)},0)}
  receipt("draft-submission",mapOf("boundIds" to q.map{it.id},"draftIds" to other.map{it.id},"accepted" to result.isSuccess,"storedAttempts" to r.dao.attempts()))
  assertTrue("提交缺少卷身份时，不能把另一卷的选择下标直接按当前卷计分",result.isFailure);Unit
 }
 @Test fun allVisibleTasksShouldHaveTheirOwnReadyPaper()=runBlocking {
  r.planFoundation(day,day.atStartOfDay());val s=r.snapshot();val tasks=s.tasks.filter{s.shownInCurrentPlan(it) && !it.finished() && it.status!="已延期"}
  val missing=tasks.filter{taskQuiz(s,it).questions.size!=5}
  val coverage=tasks.groupBy{it.kind}.mapValues{(_,items)->mapOf("tasks" to items.size,"ready" to items.count{taskQuiz(s,it).questions.size==5})}
  receipt("real-coverage",mapOf("tasks" to tasks.size,"ready" to tasks.size-missing.size,"missing" to missing.size,"byKind" to coverage,"allTasks" to tasks,"courses" to s.courses,"availability" to s.availability))
  assertTrue("逐任务五题的交付目标尚未完成：${missing.size}/${tasks.size}没有可用卷",missing.isEmpty());Unit
 }
 @Test fun weeklyVocabularyFitsTheSameTimetableAndBudgetPositiveControl()=runBlocking {
  val s=r.snapshot();val p=FoundationHorizon.project(s,day)
  val vocab=p.tasks.filter{FoundationHorizon.sourceField(it.customSource,"学习线")=="english-vocabulary"}
  val dates=vocab.map{LocalDate.parse(it.date)}.distinct().sorted();val maxGap=dates.zipWithNext().maxOfOrNull{ChronoUnit.DAYS.between(it.first,it.second)} ?: 0
  receipt("weekly-vocabulary",mapOf("tasks" to vocab,"maxGapDays" to maxGap,"totalMinutes" to vocab.sumOf{it.minutes},"allTasks" to p.tasks.size))
  assertTrue(vocab.size>8);assertTrue(maxGap<=7)
  assertTrue(p.tasks.groupBy{it.date}.all{(date,items)->items.sumOf{it.minutes}<=Planner.suggestedMinutes(s,LocalDate.parse(date))});Unit
 }
 @Test fun protectedLegacyDraftMustBecomeUsableAfterReplanning()=runBlocking {
  val t=LearningTask("h6:cs-118#0","cs-118",day.toString(),"旧版做到一半的小测",25,customSource="书籍：王道\n单元：cs-118#0\n章节：1.1\n目标：当前计网定义")
  val p=BookProgress(t.nodeId,locator="1.1实际原书签")
  val q=paper("legacy");r.dao.putTasks(listOf(t));r.putRecord("book-progress:${t.nodeId}",p)
  val raw=listOf(t.nodeId,t.customSource,p.book,p.edition,p.sectionIndex.toString(),p.locator,p.vocabulary,p.passage).joinToString("\u0001")
  val oldFingerprint=java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8)).take(8).joinToString(""){"%02x".format(it)}
  r.putRecord("task-quiz:${t.id}",TaskQuizBinding("legacy-assessment",oldFingerprint,"旧版合法的当前任务",q))
  r.putRecord("quiz-draft:${t.id}",QuizDraft(listOf(1,0,0,0,0),-1,1,true,q));r.putRecord("task-identity:${t.id}",TaskIdentity("horizon"))
  r.planFoundation(day,day.atStartOfDay());val s=r.snapshot();val view=taskQuiz(s,t)
  receipt("legacy-draft",mapOf("storedTask" to s.tasks.firstOrNull{it.id==t.id},"oldFingerprint" to oldFingerprint,"newFingerprint" to quizScopeFingerprint(t,p),"view" to view,"draft" to s.record<QuizDraft>("quiz-draft:${t.id}")))
  assertEquals("真实范围未变的旧草稿不能被保护到永久无法重新配卷",5,view.questions.size);Unit
 }
}
