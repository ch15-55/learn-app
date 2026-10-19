package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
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

class Acceptance1712UiTest {
 @get:Rule val rule=createEmptyComposeRule()
 private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
 private val day=LocalDate.now()
 private lateinit var oldPrefs:String
 private fun shell(command:String){val fd=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command);android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use{it.readBytes()}}
 private fun snapshot()=runBlocking(Dispatchers.IO){app.repository.snapshot()}
 private fun waitText(text:String)=rule.waitUntil(20000){rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}
 private fun scrollListTo(text:String){val lists=rule.onAllNodes(hasScrollToIndexAction());lists[lists.fetchSemanticsNodes().size-1].performScrollToNode(hasText(text))}
 private fun capture(name:String,value:Any){
  rule.waitForIdle();File(app.getExternalFilesDir(null),"accept1712-ui-$name.json").writeText(app.repository.gson.toJson(value))
  val roots=rule.onAllNodes(isRoot())
  File(app.getExternalFilesDir(null),"accept1712-ui-$name.txt").writeText((0 until roots.fetchSemanticsNodes().size).joinToString("\n"){roots[it].printToString()})
  val bmp=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
  File(app.getExternalFilesDir(null),"accept1712-ui-$name.png").outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)};bmp.recycle()
 }
 @Before fun cleanSyntheticData()=runBlocking(Dispatchers.IO){
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  app.stopService(Intent(app,StudyTimerService::class.java));delay(300)
  StudyTimerService.task.value=null;app.getSharedPreferences("study-timer",0).edit().clear().commit()
  shell("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS")
  shell("settings put system font_scale 1.0")
  app.database.clearAllTables();val r=app.repository;r.initialize(true);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""");Unit
 }
 @After fun finish()=runBlocking{app.repository.restorePreferences(oldPrefs);Unit}
 private fun onboarding(skip:Boolean){
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   lateinit var vm:StudyViewModel;scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java]}
   waitText("继续")
   repeat(4){rule.onNodeWithText("继续").performScrollTo().performClick()}
   val action=if(skip)"稍后摸底" else "建立我的学习计划"
   rule.onNodeWithText(action).performScrollTo().performClick()
   rule.waitUntil(45000){snapshot().profile.onboarded && !vm.busy.value}
   waitText("今日")
   val s=snapshot();val tasks=s.tasks.filter{s.shownInCurrentPlan(it) && !it.finished()}
   val ready=tasks.count{taskQuiz(s,it).questions.size==5}
   val first=tasks.filter{it.date==day.toString()}.minByOrNull{it.id}
   capture(if(skip)"onboarding-skip" else "onboarding-finish",mapOf("tasks" to tasks.size,"ready" to ready,"courses" to s.courses.size,"program" to StudyProgram.from(s),"message" to vm.message.value,"firstTask" to first,"firstTaskQuestions" to first?.let{taskQuiz(s,it).questions.size}))
   assertEquals(25,StudyProgram.from(s)!!.initialMinutes)
   assertTrue("完成引导后应有真实排程",tasks.isNotEmpty())
   assertTrue("首装不应依赖手点全程更新才能有题",ready>0)
   assertNotNull("本场景默认课表当天应能排下25分钟",first)
   assertEquals("今天第一步本身就该有五题，不只未来某一天有",5,taskQuiz(s,first!!).questions.size)
   rule.onNodeWithText(first.title).performScrollTo().performClick();waitText("学习任务")
   scrollListTo("开始 5 题小测");rule.onNodeWithText("开始 5 题小测").performClick()
   rule.onNodeWithText(" · 1 / 5",substring=true).assertExists()
  }
 }
 @Test fun onboardingSkipBindsRealCatalogAndUsesTinyStart()=onboarding(true)
 @Test fun onboardingFinishBindsRealCatalogAndUsesTinyStart()=onboarding(false)
 @Test fun todayVocabularyReviewCanSaveAndOpenQuizByTouch(){
  val taskId="touch-vocab1712"
  runBlocking(Dispatchers.IO){
   val r=app.repository;val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal)
   r.dao.clearTasks();r.dao.putTasks(listOf(LearningTask(taskId,"english-129",day.toString(),"今天选出的五个词",20,"复习",customSource="学习线：english-vocabulary\n单元：english-129#practice#1")))
   r.putRecord(FoundationHorizon.RECORD,FoundationSummary(day.toString(),false,emptyList(),"","","",0,emptyList(),emptyList()))
  }
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   lateinit var vm:StudyViewModel;scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java]}
   waitText("今日")
   rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("今天选出的五个词"))
   rule.onNodeWithText("今天选出的五个词").performClick();waitText("学习任务")
   rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("我的书签 · 接着读的位置"))
   rule.onNodeWithText("我的书签 · 接着读的位置").performClick()
   rule.onNodeWithText("书名、版本和英语材料").performScrollTo().performClick()
   rule.onNode(hasSetTextAction() and hasText("本次实际词汇，至少5行，格式 word=语境义")).performScrollTo().performTextReplacement("abandon=放弃\nbenefit=益处\ncontext=语境\nderive=推导\nevidence=证据")
   rule.onNode(hasSetTextAction() and hasText("接着读的位置：章节 / 页码 / 段句")).performScrollTo().performTextReplacement("今天所选五词")
   scenario.onActivity{activity->
    (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(activity.window.decorView.windowToken,0)
   }
   rule.waitForIdle()
   rule.onNodeWithText("保存书签").performScrollTo().performClick()
   rule.waitUntil(30000){snapshot().progress("english-129").wordPairs().size==5 && !vm.busy.value}
   val s=snapshot();val t=s.tasks.first{it.id==taskId};val quiz=taskQuiz(s,t)
   capture("touch-today-vocabulary",mapOf("quiz" to quiz,"progress" to s.progress(t.nodeId),"message" to vm.message.value,"action" to "performScrollTo and touch click"))
   assertEquals(5,quiz.questions.size)
   scrollListTo("开始 5 题小测");rule.onNodeWithText("开始 5 题小测").performClick()
   rule.onNodeWithText(" · 1 / 5",substring=true).assertExists()
   quiz.questions.forEachIndexed{index,q->
    q.answers.forEach{answer->rule.onNodeWithText("${'A'+answer}. ${q.options[answer]}").performScrollTo().performClick()}
    if(index<4)rule.onNodeWithText("下一题").performClick()
   }
   scrollListTo("独立完成，未参考答案");rule.onNodeWithText("独立完成，未参考答案").performClick()
   rule.onNodeWithText("提交测验").performClick()
   rule.waitUntil(15000){snapshot().attempts.any{it.taskId==taskId && it.mode=="知识点小测"}}
   val submitted=snapshot().attempts.last{it.taskId==taskId && it.mode=="知识点小测"}
   assertEquals(100,submitted.accuracy)
   capture("touch-today-vocabulary",mapOf("quiz" to quiz,"progress" to snapshot().progress(t.nodeId),"submitted" to submitted,"action" to "touch save, open and submit all five"))
  }
 }
 @Test fun changingGrowthStepPreservesOriginalStartDate(){
  val original=day.minusDays(14).toString()
  runBlocking(Dispatchers.IO){val r=app.repository;val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=original),s.goal);r.saveProgram(StudyProgram(startDate=original,initialMinutes=25,ceilingMinutes=180),false)}
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   lateinit var vm:StudyViewModel;scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java]}
   waitText("我的");rule.onNodeWithText("我的").performClick();waitText("调整每日时长与增长节奏")
   rule.onNodeWithText("调整每日时长与增长节奏").performScrollTo().performClick()
   rule.onNode(hasSetTextAction() and hasText("稳定完成后每天加（1–10分钟）")).performTextReplacement("1")
   rule.onNodeWithText("保存并重排").performClick()
   rule.waitUntil(30000){!vm.busy.value && StudyProgram.from(snapshot())?.dailyStep==1}
   val program=StudyProgram.from(snapshot())!!;capture("growth-start",program)
   assertEquals("只改增幅不能清掉两周起算日",original,program.startDate)
  }
 }
}
