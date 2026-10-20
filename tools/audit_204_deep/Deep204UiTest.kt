package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.core.content.FileProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import cn.yanxu.study.ui.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate
import java.util.UUID

class Deep204UiTest {
 @get:Rule val rule=createEmptyComposeRule()
 private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
 private val day=LocalDate.now()
 private val id="accept1717-ui"
 private val title="低复杂度独立验收任务"
 private lateinit var oldPrefs:String
 private val files=mutableListOf<File>()
 private fun shell(command:String):String {val fd=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command);return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use{it.readBytes().toString(Charsets.UTF_8)}}
 private fun snapshot()=runBlocking(Dispatchers.IO){app.repository.snapshot()}
 private fun waitText(text:String){try{rule.waitUntil(20000){rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}catch(e:Throwable){runCatching{capture("missing-${text.hashCode()}",mapOf("expectedText" to text))};throw e}}
 private fun scroll(text:String){
  rule.waitForIdle()
  val lists=rule.onAllNodes(hasScrollToIndexAction())
  for(i in lists.fetchSemanticsNodes().indices.reversed()){if(runCatching{lists[i].performScrollToNode(hasText(text))}.isSuccess)return}
  waitText(text);runCatching{rule.onAllNodesWithText(text).onFirst().performScrollTo()}
 }
 private fun openTask(){
  try {waitText("今日");scroll(title);rule.onAllNodesWithText(title,useUnmergedTree=true).onFirst().performClick();waitText("学习任务")}
  catch(e:Throwable){runCatching{capture("open-task-failure",mapOf("tasks" to snapshot().tasks))};throw e}
 }
 private fun capture(name:String,value:Any){
  val roots=rule.onAllNodes(isRoot())
  // 系统选择器在前台时应用没有 Compose root；仍保留截图/数据，不能因此掩盖真正的分享断言。
  val semantics=runCatching{(0 until roots.fetchSemanticsNodes().size).joinToString("\n"){roots[it].printToString()}}
   .getOrElse{"<no compose root: ${it.message}>"}
  File(app.getExternalFilesDir(null),"accept1717-ui-$name.txt").writeText(semantics)
  File(app.getExternalFilesDir(null),"accept1717-ui-$name.json").writeText(app.repository.gson.toJson(value))
  val bmp=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
  File(app.getExternalFilesDir(null),"accept1717-ui-$name.png").outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)};bmp.recycle()
 }
 @Before fun setup()=runBlocking(Dispatchers.IO){
  assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
  automation.serviceInfo=automation.serviceInfo.also{it.flags=it.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS}
  app.stopService(Intent(app,StudyTimerService::class.java));delay(250);StudyTimerService.task.value=null;StudyTimerService.seconds.value=0
  app.getSharedPreferences("study-timer",0).edit().clear().commit()
  shell("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS");shell("settings put system font_scale 1.0")
  shell("settings put system accelerometer_rotation 0");shell("settings put system user_rotation 0")
  val r=app.repository;app.database.clearAllTables();r.initialize(false);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false,"theme":"light"},"motivation":{"notification-asked":true}}""")
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal)
  r.saveProgram(StudyProgram(startDate=day.toString(),initialMinutes=30,ceilingMinutes=180),false)
  r.dao.clearTasks();r.dao.clearCourses();r.dao.clearAvailability();r.dao.putAvailability((1..7).map{StudyAvailability("accept1717-$it",it,480,1320)})
  r.dao.putNodes(listOf(r.dao.nodes().first{it.id=="cs-118"}.copy(prerequisites="")))
  r.dao.putVersions(listOf(StudyPlanVersion(PERSONAL_TIMETABLE_VERSION,System.currentTimeMillis(),Planner.RULE_VERSION,"合成课表已确认")))
  r.putRecord(FoundationHorizon.RECORD,FoundationSummary(day.toString(),false,emptyList(),"","","",0,emptyList(),emptyList()))
  r.dao.putTasks(listOf(LearningTask(id,"cs-118",day.toString(),title,30,customSource="书籍：${OwnedBooks.book("cs-118")}\n章节：$title\n今天只读：本步的计网定义")))
  r.putRecord("book-progress:cs-118",BookProgress("cs-118",locator="原书签",nextExercise=""));Unit
 }
 @After fun finish()=runBlocking {
  InstrumentationRegistry.getInstrumentation().uiAutomation.setRotation(android.app.UiAutomation.ROTATION_UNFREEZE)
  shell("settings put system font_scale 1.0");shell("settings put system user_rotation 0")
  app.stopService(Intent(app,StudyTimerService::class.java));delay(250);StudyTimerService.task.value=null
  app.getSharedPreferences("study-timer",0).edit().clear().commit();app.repository.restorePreferences(oldPrefs)
  files.forEach{it.delete()};Unit
 }
 private fun bindPerfect()=runBlocking(Dispatchers.IO){
  val r=app.repository;val q=(0..4).map{QuizQuestion("ui1717-$it","本步知识判断$it",listOf("正确项","错误甲","错误乙","错误丙"),listOf(0),"当前知识解释",coversCurrent=true)}
  r.bindTaskQuiz(id,q,objective="合成当前知识");r.saveQuiz(id,q.map{it.answers},0)
 }

 private fun tap(text:String){waitText(text);val n=rule.onAllNodesWithText(text).onFirst();runCatching{n.performScrollTo()};n.performClick();rule.waitForIdle()}
 private fun input(label:String,value:String){val n=rule.onNode(hasSetTextAction() and hasText(label));runCatching{n.performScrollTo()};n.performTextReplacement(value)}
 private fun awaitSaved(check:()->Boolean){try{rule.waitUntil(30000){check()}}catch(e:Throwable){runCatching{capture("save-timeout",snapshot().versions)};throw e}}
 private fun hub(){waitText("今日");scroll("搜索记录");tap("搜索记录");waitText("学习工具")}
 private fun taskTap(text:String){scroll(text);tap(text)}

 @Test fun toolBeforeFirstAnswerIsStillAssistedEvidence(){
  fun chooseFirstOption(){
   waitText("知识点小测")
   val matcher=hasText("A.",substring=true)
   val lists=rule.onAllNodes(hasScrollToIndexAction());lists[lists.fetchSemanticsNodes().size-1].performScrollToNode(matcher)
   rule.onAllNodes(matcher).onLast().performClick()
  }
  runBlocking{
   val q=(0..4).map{QuizQuestion("tool1717-$it","合成计算题$it",listOf("7","8","9","10"),listOf(0),"先乘后加",coversCurrent=true)}
   app.repository.bindTaskQuiz(id,q,objective="合成计算知识")
  }
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("今日")
   // 首页主任务卡的稳定入口就是“做5道题”；不再依赖完整标题。
   rule.onNodeWithText("做5道题").performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}
   rule.waitUntil(10000){rule.onAllNodesWithContentDescription("关闭测验").fetchSemanticsNodes().isNotEmpty()}
   rule.onNodeWithContentDescription("关闭测验").performClick();hub();tap("工具")
   input("算式（支持 + − × ÷、括号、小数和负数）","1+2*3");tap("计算");rule.onNodeWithText("= 7").assertExists()
   capture("quiz-tool-use",mapOf("draft" to snapshot().record<QuizDraft>("quiz-draft:$id"),"records" to snapshot().versions.filter{it.id.contains("$id")}))
   rule.onNodeWithContentDescription("返回").performClick();openTask()
   rule.onNodeWithText("开始 5 题小测").assertIsEnabled().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}
   try { rule.waitUntil(10000){rule.onAllNodesWithContentDescription("关闭测验").fetchSemanticsNodes().isNotEmpty()} }
   catch(e:Throwable) { capture("c61-after-resume",mapOf("draft" to snapshot().record<QuizDraft>("quiz-draft:$id"))); throw e }
   chooseFirstOption()
   try { for(i in 1..4){tap("下一题");chooseFirstOption()} }
    catch(e:Throwable) { capture("c61-resume-failure",mapOf("draft" to snapshot().record<QuizDraft>("quiz-draft:$id"),"attempts" to snapshot().attempts)); throw e }
   tap("独立完成，未参考答案");tap("提交测验")
   awaitSaved{snapshot().attempts.any{it.taskId==id && it.mode=="知识点小测"}}
   val attempt=snapshot().attempts.first{it.taskId==id && it.mode=="知识点小测"}
   capture("deep204-before-first-answer",attempt)
   assertTrue("本次确实使用内部工具，不能仍记为独立作答",attempt.independence!=0)
  }
 }

 @Test fun copiedCppCodeExcludesLanguageLabel(){
  val code="int main() { return 0; }"
  val session=runBlocking(Dispatchers.IO){
   app.repository.newChatSession().let{session->
    session.copy(messages=listOf(ChatMessage("cpp-answer",ChatMessage.ASSISTANT,"```cpp\n$code\n```"))).also{app.repository.saveChatSession(it)}
   }
  }
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   scenario.onActivity{activity->
    val vm=StudyViewModel(app)
    activity.setContent { androidx.compose.material3.MaterialTheme(colorScheme=yanxuColorScheme(false)) {
     AiChatScreen(vm,initialSessionId=session.id,onBack={},onOpenSettings={})
    } }
   }
   waitText("复制")
   rule.onNodeWithText("复制").performClick()
   var copied=""
   InstrumentationRegistry.getInstrumentation().runOnMainSync{
    val clipboard=app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    copied=clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
   }
   capture("deep204-copied-cpp",mapOf("expectedCode" to code,"clipboard" to copied))
   assertEquals("Copied C++ must not start with the language label cpp",code,copied.trim())
  }
 }


 private fun withEnabledGuard(action:()->Unit){
  val automation=InstrumentationRegistry.getInstrumentation().getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
  fun command(text:String):String {
   val fd=automation.executeShellCommand(text)
   return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use{it.bufferedReader().readText().trim()}
  }
  val old=command("settings get secure enabled_accessibility_services")
  val oldEnabled=command("settings get secure accessibility_enabled")
  val service="cn.yanxu.study/.guard.FocusAccessibilityService"
  try {
   app.phoneGuard.stop()
   command("settings put secure enabled_accessibility_services ${if(old in listOf("null","")) service else "$old:$service"}")
   command("settings put secure accessibility_enabled 1")
   rule.waitUntil(10000){app.phoneGuard.enabled()}
   action()
  } finally {
   app.phoneGuard.stop()
   command(if(old=="null")"settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $old")
   command(if(oldEnabled=="null")"settings delete secure accessibility_enabled" else "settings put secure accessibility_enabled $oldEnabled")
  }
 }
 @Test fun normalTaskTitleEntryStartsTimer()=withEnabledGuard{
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();rule.waitForIdle();Thread.sleep(500)
   capture("deep204-title-entry",mapOf("taskId" to id,"timerTask" to StudyTimerService.task.value,"guardEnabled" to app.phoneGuard.enabled(),"guardRemaining" to app.phoneGuard.remaining()))
   assertEquals("F09: clicking into today's task should automatically start its timer",id,StudyTimerService.task.value)
  }
 }
 @Test fun startFocusButtonAlsoStartsEnabledGuard()=withEnabledGuard{
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("今日")
   rule.onAllNodesWithText("开始专注").onFirst().performScrollTo().performClick()
   rule.waitUntil(10000){StudyTimerService.task.value==id}
   capture("deep204-start-focus",mapOf("taskId" to id,"timerTask" to StudyTimerService.task.value,"guardEnabled" to app.phoneGuard.enabled(),"guardRemaining" to app.phoneGuard.remaining()))
   assertTrue("F09: focus starts timer but does not activate the already enabled phone guard",app.phoneGuard.remaining()>0)
  }
 }
}
