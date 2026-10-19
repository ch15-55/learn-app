package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.ui.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

class Deep1710UiTest {
 @get:Rule val rule=createEmptyComposeRule()
 private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
 private val day=LocalDate.now()
 private val id="deep1710-ui"
 private val title="审计计网当前小步"
 private lateinit var oldPrefs:String
 private fun shell(command:String){val fd=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command);android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use{it.readBytes()}}
 @Before fun seed()=runBlocking(Dispatchers.IO){
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  app.stopService(Intent(app,StudyTimerService::class.java));delay(300)
  StudyTimerService.task.value=null;StudyTimerService.seconds.value=0;app.getSharedPreferences("study-timer",0).edit().clear().commit()
  shell("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS");shell("settings put system font_scale 1.0");shell("settings put system accelerometer_rotation 0");shell("settings put system user_rotation 0")
  app.database.clearAllTables();val r=app.repository;r.initialize(false);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal)
  r.saveProgram(StudyProgram(startDate=day.toString(),initialMinutes=30,ceilingMinutes=180),false)
  r.dao.clearTasks();r.dao.clearCourses();r.dao.clearAvailability();r.dao.putAvailability((1..7).map{StudyAvailability("deep-ui-$it",it,480,1320)})
  r.saveNode(r.dao.nodes().first{it.id=="cs-118"}.copy(prerequisites=""))
  r.dao.putVersions(listOf(StudyPlanVersion(PERSONAL_TIMETABLE_VERSION,System.currentTimeMillis(),Planner.RULE_VERSION,"已确认课表")))
  r.putRecord(FoundationHorizon.RECORD,FoundationSummary(day.toString(),false,emptyList(),"","","",0,emptyList(),emptyList()))
  r.dao.putTasks(listOf(LearningTask(id,"cs-118",day.toString(),title,30)));Unit
 }
 @After fun finish()=runBlocking {
  shell("settings put system font_scale 1.0");shell("settings put system user_rotation 0")
  app.stopService(Intent(app,StudyTimerService::class.java));delay(300);StudyTimerService.task.value=null
  app.getSharedPreferences("study-timer",0).edit().clear().commit();app.repository.restorePreferences(oldPrefs);Unit
 }
 private fun snapshot()=runBlocking(Dispatchers.IO){app.repository.snapshot()}
 private fun waitText(s:String)=rule.waitUntil(15000){rule.onAllNodesWithText(s).fetchSemanticsNodes().isNotEmpty()}
 private fun openTask(){waitText("今日");if(rule.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty())rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title));rule.onNodeWithText(title).performClick();waitText("学习任务")}
 private fun paper(multi:Boolean=false)=(0..4).map{i->QuizQuestion("ui-q$i","审计当前知识题$i",listOf("当前正确项","当前另一正确项","干扰甲","干扰乙"),if(multi)listOf(0,1) else listOf(0),"本任务知识解析",coversCurrent=true)}
 private fun capture(name:String,value:Any=emptyMap<String,String>()){
  rule.waitForIdle();val roots=rule.onAllNodes(isRoot())
  File(app.getExternalFilesDir(null),"deep1710-ui-$name.txt").writeText((0 until roots.fetchSemanticsNodes().size).joinToString("\n"){roots[it].printToString()})
  val bmp=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
  File(app.getExternalFilesDir(null),"deep1710-ui-$name.png").outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)};bmp.recycle()
  File(app.getExternalFilesDir(null),"deep1710-ui-$name.json").writeText(app.repository.gson.toJson(value))
 }
 @Test fun clearingLastMultiChoiceMustPersistBeforeClosing(){
  runBlocking(Dispatchers.IO){app.repository.bindTaskQuiz(id,paper(true),objective="当前多选知识")}
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();rule.onNodeWithText("开始 5 题小测").performClick()
   rule.onNodeWithText("A. 当前正确项").performClick()
   rule.waitUntil(10000){snapshot().record<QuizDraft>("quiz-draft:$id")?.selections?.firstOrNull()==1}
   rule.onNodeWithText("A. 当前正确项").performClick();rule.onNodeWithContentDescription("关闭测验").performClick();Thread.sleep(800)
   val draft=snapshot().record<QuizDraft>("quiz-draft:$id")
   capture("clear-choice",mapOf("draft" to draft))
   assertEquals("全部取消勾选也必须保存，否则重开会复活误选",0,draft?.selections?.first())
  }
 }
 @Test fun completedPaperResultMustRemainOpenable(){
  runBlocking(Dispatchers.IO){val r=app.repository;val t=r.dao.tasks().single();val q=paper();r.bindTaskQuiz(id,q,objective="当前任务");r.saveQuiz(id,q.map{it.answers},0);r.complete(t,100,0,"完成五题","基础","笔记",BookProgress(t.nodeId,locator="实际做到第10页",nextExercise="4"))}
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();capture("completed-result",mapOf("attempts" to snapshot().attempts))
   rule.onNodeWithText("查看测验结果").assertExists()
  }
 }
 @Test fun taskWithoutPaperShouldNotAdvertiseAnEnabledQuizAction(){
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText(title);capture("missing-paper-home")
   rule.onNodeWithText("做5道题").assertIsNotEnabled()
  }
 }
 @Test fun ongoingTimerShouldBeTheHomePrimaryAction(){
  val second="deep1710-running"
  runBlocking(Dispatchers.IO){val r=app.repository;r.dao.putTasks(listOf(LearningTask(second,"cs-119",day.toString(),"正在专注的第二项",30)));r.dao.putAssignments(listOf(TaskAssignment(id,id,day.toString(),540,570),TaskAssignment(second,second,day.toString(),600,630)))}
  androidx.core.content.ContextCompat.startForegroundService(app,Intent(app,StudyTimerService::class.java).putExtra("task",second))
  rule.waitUntil(10000){StudyTimerService.task.value==second}
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("今日");capture("running-home",mapOf("timerTask" to StudyTimerService.task.value))
   rule.onNodeWithText("继续查看").assertIsDisplayed()
  }
 }
 @Test fun oneHundredThirtyPercentLandscapePrimaryRemainsVisiblePositiveControl(){
  shell("settings put system font_scale 1.3")
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   scenario.onActivity{it.requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE}
   rule.waitUntil(15000){app.resources.configuration.orientation==2};waitText("开始专注")
   val primary=rule.onNodeWithText("开始专注");val clipped=primary.fetchSemanticsNode().boundsInRoot;val full=primary.getUnclippedBoundsInRoot();val density=app.resources.displayMetrics.density
   capture("landscape-130",mapOf("clipped" to clipped.toString(),"full" to full.toString(),"density" to density))
   assertTrue(clipped.height >= (full.bottom.value-full.top.value)*density*.98f)
  }
 }
 @Test fun finishingASectionThroughButtonsMustNotRebindOldBookmark(){
  runBlocking(Dispatchers.IO){
   val r=app.repository;val old=r.dao.tasks().single();val node=r.dao.nodes().first{it.id==old.nodeId}
   r.dao.clearTasks();r.dao.clearNodes();r.dao.putNodes(listOf(node))
   val material=StudyMaterials.assignment(node,30,1,BookProgress(node.id))
   r.dao.putTasks(listOf(old.copy(customSource=material.text)))
   val q=paper();r.bindTaskQuiz(id,q,objective="当前1.1小节");r.saveQuiz(id,q.map{it.answers},0)
  }
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();rule.onNodeWithText("完成这一小步 · 小测100%").performClick()
   rule.onNode(hasSetTextAction() and hasText("本次最后完成的题号（未做填0）")).performTextReplacement("20")
   rule.onNode(hasSetTextAction() and hasText("下次接着读的章节 / 页码 / 段句")).performTextReplacement("刚读完1.1最后一页")
   rule.onNodeWithText("本小节讲解与配套练习全部完成").performClick();rule.onNodeWithText("确认并完成").performClick()
   rule.waitUntil(15000){snapshot().tasks.first{it.id==id}.finished()}
   val s=snapshot();val progress=s.progress("cs-118")
   capture("finish-section-buttons",mapOf("progress" to progress,"nextTasks" to s.tasks.filter{!it.finished()}))
   assertEquals(1,progress.sectionIndex)
   assertTrue("刚读完1.1最后一页不能直接成为1.2小节的已确认书签",progress.locator.isBlank() || progress.locatorSection!=progress.sectionIndex)
  }
 }
 @Test fun deferredQuizDraftMustBeOpenableFromTheContinuation(){
  runBlocking(Dispatchers.IO){
   val r=app.repository;val t=r.dao.tasks().single().copy(date=day.minusDays(1).toString());r.dao.putTasks(listOf(t));val q=paper()
   r.bindTaskQuiz(id,q,objective="原任务当前知识");r.putRecord("quiz-draft:$id",QuizDraft(listOf(1,0,0,0,0),-1,1,true,q))
   r.enqueueContinuation(t,day);r.allocateContinuations(day,maxItems=1)
  }
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();capture("carry-paper-buttons",mapOf("tasks" to snapshot().tasks))
   rule.onNodeWithText("继续答题").assertExists()
  }
 }
}
