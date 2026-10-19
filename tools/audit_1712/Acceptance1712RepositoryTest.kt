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

/** Controlled synthetic probes against the installed release, not implementation copies. */
class Acceptance1712RepositoryTest {
 private val context=ApplicationProvider.getApplicationContext<Context>()
 private lateinit var db:StudyDatabase
 private lateinit var r:Repository
 private lateinit var oldPrefs:String
 private val day=LocalDate.now()
 @Before fun seed()=runBlocking {
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  context.deleteDatabase("accept1712.db")
  db=Room.databaseBuilder(context,StudyDatabase::class.java,"accept1712.db").build()
  r=Repository(context,db);r.initialize(true);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal)
  r.dao.clearTasks();r.saveProgram(StudyProgram(startDate=day.toString(),initialMinutes=25,ceilingMinutes=180),false)
  r.dao.putNodes(listOf(r.dao.nodes().first{it.id=="cs-118"}.copy(prerequisites="")));Unit
 }
 @After fun finish()=runBlocking{r.restorePreferences(oldPrefs);db.close();context.deleteDatabase("accept1712.db");Unit}
 private fun receipt(name:String,value:Any){File(context.getExternalFilesDir(null),"accept1712-$name.json").writeText(r.gson.toJson(value))}
 private fun paper(tag:String,applied:Boolean=false)=(0..4).map{i->QuizQuestion("$tag-$i","当前任务实际问题$tag-$i",listOf("正确项","干扰甲","干扰乙","干扰丙"),listOf(0),"本任务解析",applied=applied,coversCurrent=true)}
 @Test fun sameCatalogUnitAndBroadGoalMustNotOverrideNarrowReadingScope()=runBlocking {
  val task=FoundationHorizon.project(r.snapshot(),day).tasks.first{it.nodeId=="math-016" && it.kind=="基础"}
  r.dao.putTasks(listOf(task));r.bindScheduledQuizzes(listOf(task))
  assertEquals("需要先证明原任务目录卷可用",5,taskQuiz(r.snapshot(),task).questions.size)
  val changed=task.copy(customSource=task.customSource.lineSequence().map{line->when {
   line.startsWith("今天只读：") -> "今天只读：只核对拉格朗日定理的端点差商，不学罗尔条件和辅助函数"
   line.startsWith("今天只做：") -> "今天只做：端点差商判断"
   else -> line
  }}.joinToString("\n"))
  r.dao.putTasks(listOf(changed));r.bindScheduledQuizzes(listOf(changed));val view=taskQuiz(r.snapshot(),changed)
  receipt("same-material-narrow-scope",mapOf("beforeTask" to task,"changedTask" to changed,"rebound" to view,"binding" to r.snapshot().record<TaskQuizBinding>("task-quiz:${task.id}")))
  assertTrue("书名与宽泛目标相同，也不能给改变后的实际小步重新盖章",view.questions.isEmpty());Unit
 }
 @Test fun realTodayVocabularyReviewCanBindRecordedWords()=runBlocking {
  val task=LearningTask("today-vocab-1712","english-129",day.toString(),"今日实际词汇复习",20,"复习",customSource="学习线：english-vocabulary\n单元：english-vocabulary#0")
  r.dao.putTasks(listOf(task));r.putRecord("book-progress:english-129",BookProgress("english-129",vocabulary="abandon=放弃\nbenefit=益处\ncontext=语境\nderive=推导\nevidence=证据",locator="今天所选5词"))
  r.bindScheduledQuizzes(listOf(task));val q=taskQuiz(r.snapshot(),task).questions
  receipt("today-review-vocab",mapOf("task" to task,"questions" to q))
  assertEquals(5,q.size);q.forEach{it.validate()};Unit
 }
 @Test fun freshBookmarkIsAcceptedAsCompletionEvidence()=runBlocking {
  val task=LearningTask("new-bookmark-1712","cs-118",day.toString(),"读完定义",25)
  r.dao.putTasks(listOf(task))
  r.complete(task,80,0,"","基础","",BookProgress(task.nodeId,locator="1.1本次已读定义",nextExercise=""))
  val s=r.snapshot();receipt("fresh-bookmark",mapOf("task" to s.tasks.first{it.id==task.id},"progress" to s.progress(task.nodeId)))
  assertTrue(s.tasks.first{it.id==task.id}.finished());assertEquals("",s.progress(task.nodeId).nextExercise);Unit
 }
 @Test fun lowActualApplicationScoreMustNotBecomeObjectiveMasteryFromSelfScore()=runBlocking {
  val task=LearningTask("objective-inflation1712","cs-118",day.toString(),"客观应用证据边界",25)
  r.dao.putTasks(listOf(task));val q=paper("applied",true);r.bindTaskQuiz(task.id,q,objective="真实应用检测")
  val quiz=r.saveQuiz(task.id,List(5){i->listOf(if(i==0)0 else 1)},0)
  assertEquals(20,quiz.accuracy)
  r.complete(task,100,0,"","基础","用户手动填100，不应改写客观20分",BookProgress(task.nodeId,locator="1.1",nextExercise="1"))
  val s=r.snapshot();val mastery=s.mastery.first{it.nodeId==task.nodeId}
  receipt("objective-self-score",mapOf("quiz" to quiz,"mastery" to mastery,"attempts" to s.attempts))
  assertFalse("不能因存在任意应用卷，就把手填100当成客观应用达标",mastery.state in 3..4);Unit
 }
 @Test fun actualIndependentApplicationScoreCanProvideObjectiveEvidence()=runBlocking {
  val task=LearningTask("valid-objective1712","cs-118",day.toString(),"合法应用正对照",25)
  r.dao.putTasks(listOf(task));val q=paper("valid-applied",true);r.bindTaskQuiz(task.id,q,objective="真实应用检测")
  val quiz=r.saveQuiz(task.id,q.map{it.answers},0)
  r.complete(task,quiz.accuracy,quiz.independence,"","基础","",BookProgress(task.nodeId,locator="1.1",nextExercise="1"))
  val mastery=r.snapshot().mastery.first{it.nodeId==task.nodeId}
  receipt("valid-objective",mapOf("quiz" to quiz,"mastery" to mastery))
  assertEquals(3,mastery.state);assertTrue(mastery.basis.contains("客观"));Unit
 }
 @Test fun staleRequestWithReusedQuestionIdsMustNotGradeAReplacementPaper()=runBlocking {
  val task=LearningTask("same-ids1712","cs-118",day.toString(),"打开期间换卷",25)
  r.dao.putTasks(listOf(task));val q=paper("same-id");r.bindTaskQuiz(task.id,q,objective="原卷",assessmentId="assessment-A")
  val fp=quizScopeFingerprint(task,r.snapshot().progress(task.nodeId))
  val changed=q.map{it.copy(prompt="已换成另一知识问题："+it.prompt,answers=listOf(1))}
  r.bindTaskQuiz(task.id,changed,objective="替换卷",assessmentId="assessment-B")
  val result=runCatching{r.saveQuiz(task.id,q.map{it.answers},0,q.map{it.id},fp)}
  receipt("reused-ids-request",mapOf("before" to q,"after" to changed,"accepted" to result.isSuccess,"attempts" to r.dao.attempts()))
  assertTrue("请求只有题号和不变范围，不能识别同题号新卷，必须核对卷/内容版本",result.isFailure);Unit
 }
}
