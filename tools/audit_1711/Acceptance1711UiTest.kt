package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.ui.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

class Acceptance1711UiTest {
 @get:Rule val rule=createEmptyComposeRule()
 private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
 private val day=LocalDate.now()
 private val id="accept1711-ui"
 private val title="验收当前学习小步"
 private lateinit var oldPrefs:String
 private fun shell(command:String){val fd=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command);android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use{it.readBytes()}}
 @Before fun seed()=runBlocking(Dispatchers.IO){
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  app.stopService(Intent(app,StudyTimerService::class.java));delay(300);StudyTimerService.task.value=null;StudyTimerService.seconds.value=0
  app.getSharedPreferences("study-timer",0).edit().clear().commit()
  shell("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS");shell("settings put system font_scale 1.0");shell("settings put system accelerometer_rotation 0");shell("settings put system user_rotation 0")
  app.database.clearAllTables();val r=app.repository;r.initialize(false);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal)
  r.saveProgram(StudyProgram(startDate=day.toString(),initialMinutes=30,ceilingMinutes=180),false)
  r.dao.clearTasks();r.dao.clearCourses();r.dao.clearAvailability();r.dao.putAvailability((1..7).map{StudyAvailability("accept-ui-$it",it,480,1320)})
  r.saveNode(r.dao.nodes().first{it.id=="cs-118"}.copy(prerequisites=""))
  r.dao.putVersions(listOf(StudyPlanVersion(PERSONAL_TIMETABLE_VERSION,System.currentTimeMillis(),Planner.RULE_VERSION,"验收已确认课表")))
  r.putRecord(FoundationHorizon.RECORD,FoundationSummary(day.toString(),false,emptyList(),"","","",0,emptyList(),emptyList()))
  r.dao.putTasks(listOf(LearningTask(id,"cs-118",day.toString(),title,30)));Unit
 }
 @After fun finish()=runBlocking{
  shell("settings put system font_scale 1.0");app.stopService(Intent(app,StudyTimerService::class.java));delay(300)
  StudyTimerService.task.value=null;app.getSharedPreferences("study-timer",0).edit().clear().commit();app.repository.restorePreferences(oldPrefs);Unit
 }
 private fun snapshot()=runBlocking(Dispatchers.IO){app.repository.snapshot()}
 private fun waitText(text:String)=rule.waitUntil(15000){rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}
 private fun scroll(text:String)=rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
 private fun openTask(){waitText("今日");if(rule.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty())scroll(title);rule.onNodeWithText(title).performClick();waitText("学习任务")}
 private fun paper()=(0..4).map{i->QuizQuestion("accept-q$i","验收当前知识$i",listOf("正确选项","干扰甲","干扰乙","干扰丙"),listOf(0),"当前题解释",coversCurrent=true)}
 private fun capture(name:String,value:Any=emptyMap<String,String>()){
  rule.waitForIdle();val roots=rule.onAllNodes(isRoot())
  File(app.getExternalFilesDir(null),"accept1711-ui-$name.txt").writeText((0 until roots.fetchSemanticsNodes().size).joinToString("\n"){roots[it].printToString()})
  val bmp=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
  File(app.getExternalFilesDir(null),"accept1711-ui-$name.png").outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)};bmp.recycle()
  File(app.getExternalFilesDir(null),"accept1711-ui-$name.json").writeText(app.repository.gson.toJson(value))
 }
 @Test fun allCorrectHistoryMustShowTheRecordedSelections(){
  runBlocking(Dispatchers.IO){val r=app.repository;val q=paper();r.bindTaskQuiz(id,q,objective="当前知识");r.saveQuiz(id,q.map{it.answers},0)}
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();rule.onNodeWithText("查看测验结果").performClick()
   val lists=rule.onAllNodes(hasScrollToIndexAction());lists[lists.fetchSemanticsNodes().size-1].performScrollToNode(hasText("正确答案：A"))
   capture("history-selections",mapOf("savedAttempts" to snapshot().attempts))
   rule.onNodeWithText("本题答对了").assertExists()
  }
 }
 @Test fun zeroExercisesAfterSectionAdvanceMustStillAllowAReadingStepToFinish(){
  runBlocking(Dispatchers.IO){
   val r=app.repository;val t=r.dao.tasks().single();val node=r.dao.nodes().first{it.id==t.nodeId}
   r.dao.clearTasks();r.dao.putNodes(listOf(node))
   val p=BookProgress(node.id,locator="",nextExercise="",sectionIndex=1,locatorSection=1,sectionArchive="0\u001f1.1最后一页\u001f21")
   r.putRecord("book-progress:${node.id}",p)
   r.dao.putTasks(listOf(t.copy(customSource=StudyMaterials.assignment(node,30,2,p).text)))
   val q=paper();r.bindTaskQuiz(id,q,objective="1.2讲解小步");r.saveQuiz(id,q.map{it.answers},0)
  }
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();rule.onNodeWithText("完成这一小步 · 小测100%").performClick()
   rule.onNode(hasSetTextAction() and hasText("本次最后完成的题号（未做填0）")).performTextReplacement("0")
   rule.onNode(hasSetTextAction() and hasText("下次接着读的章节 / 页码 / 段句")).performTextReplacement("1.2讲解已读，尚未开始习题")
   rule.onNodeWithText("确认并完成").performClick()
   rule.waitUntil(15000){snapshot().tasks.first{it.id==id}.finished() || rule.onAllNodesWithText("请确认实际书签与下一题").fetchSemanticsNodes().isNotEmpty()}
   capture("zero-exercises",mapOf("task" to snapshot().tasks.first{it.id==id},"progress" to snapshot().progress("cs-118")))
   assertTrue("界面允许未做填0，下一题未知不能让讲解小步永远无法完成",snapshot().tasks.first{it.id==id}.finished())
  }
 }
 @Test fun savingTodayWordListMustMakeTodayQuizAvailable(){
  runBlocking(Dispatchers.IO){
   val r=app.repository;val node=r.dao.nodes().first{it.id=="english-129"}.copy(prerequisites="")
   r.dao.clearTasks();r.dao.putNodes(listOf(node))
   r.dao.putTasks(listOf(LearningTask(id,node.id,day.toString(),title,30,customSource="书籍：黄皮书\n单元：english-129#0\n目标：本次实际选择的词汇")))
  }
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   lateinit var vm:StudyViewModel
   scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java]}
   openTask();scroll("我的书签 · 接着读的位置");rule.onNodeWithText("我的书签 · 接着读的位置").performClick()
   scroll("书名、版本和英语材料");rule.onNodeWithText("书名、版本和英语材料").performClick()
   scroll("本次实际词汇，至少5行，格式 word=语境义")
   rule.onNode(hasSetTextAction() and hasText("本次实际词汇，至少5行，格式 word=语境义")).performTextReplacement("abandon=放弃\nbenefit=益处\ncontext=语境\nderive=推导\nevidence=证据")
   scroll("接着读的位置：章节 / 页码 / 段句")
   rule.onNode(hasSetTextAction() and hasText("接着读的位置：章节 / 页码 / 段句")).performTextReplacement("今天实际选出的五个词")
   // Exercise the real UI Save handler through its accessibility action. Coordinate
   // clicks on this tall item can hit the overlapping keyboard/sticky timer footer.
   // This case checks the data flow, not the touch geometry of the Save button.
   rule.onNodeWithText("保存书签").performSemanticsAction(SemanticsActions.OnClick){it()}
   try {
    rule.waitUntil(30000){snapshot().progress("english-129").wordPairs().size==5 && !vm.busy.value}
   } finally {
    val s=snapshot();val task=s.tasks.first{it.id==id}
    capture("today-vocabulary",mapOf("progress" to s.progress(task.nodeId),"quiz" to taskQuiz(s,task),"message" to vm.message.value,"saveAction" to "UI OnClick semantics, not a coordinate tap","futureReady" to s.tasks.filter{it.date>day.toString() && it.nodeId=="english-129"}.count{taskQuiz(s,it).questions.size==5}))
   }
   val s=snapshot();val task=s.tasks.first{it.id==id};val quiz=taskQuiz(s,task)
   assertEquals("先保存再测验不能只给明天配卷而漏掉正在做的今天",5,quiz.questions.size)
  }
 }
}
