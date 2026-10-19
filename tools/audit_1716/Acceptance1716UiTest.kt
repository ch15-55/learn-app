package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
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

class Acceptance1716UiTest {
 @get:Rule val rule=createEmptyComposeRule()
 private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
 private val day=LocalDate.now()
 private val id="accept1716-ui"
 private val title="独立验收当前小步"
 private lateinit var oldPrefs:String
 private val files=mutableListOf<File>()
 private fun shell(command:String):String {val fd=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command);return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use{it.readBytes().toString(Charsets.UTF_8)}}
 private fun snapshot()=runBlocking(Dispatchers.IO){app.repository.snapshot()}
 private fun waitText(text:String)=rule.waitUntil(20000){rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}
 private fun scroll(text:String){val lists=rule.onAllNodes(hasScrollToIndexAction());lists[lists.fetchSemanticsNodes().size-1].performScrollToNode(hasText(text))}
 private fun openTask(){
  try {waitText("今日");scroll(title);rule.onAllNodesWithText(title,useUnmergedTree=true).onFirst().performClick();waitText("学习任务")}
  catch(e:Throwable){runCatching{capture("open-task-failure",mapOf("tasks" to snapshot().tasks))};throw e}
 }
 private fun capture(name:String,value:Any){
  val roots=rule.onAllNodes(isRoot());File(app.getExternalFilesDir(null),"accept1716-ui-$name.txt").writeText((0 until roots.fetchSemanticsNodes().size).joinToString("\n"){roots[it].printToString()})
  File(app.getExternalFilesDir(null),"accept1716-ui-$name.json").writeText(app.repository.gson.toJson(value))
  val bmp=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
  File(app.getExternalFilesDir(null),"accept1716-ui-$name.png").outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)};bmp.recycle()
 }
 @Before fun setup()=runBlocking(Dispatchers.IO){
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
  r.dao.clearTasks();r.dao.clearCourses();r.dao.clearAvailability();r.dao.putAvailability((1..7).map{StudyAvailability("accept1716-$it",it,480,1320)})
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
  val r=app.repository;val q=(0..4).map{QuizQuestion("ui1716-$it","本步知识判断$it",listOf("正确项","错误甲","错误乙","错误丙"),listOf(0),"当前知识解释",coversCurrent=true)}
  r.bindTaskQuiz(id,q,objective="合成当前知识");r.saveQuiz(id,q.map{it.answers},0)
 }
 @Test fun completeThenUndoThroughActualButtons(){
  bindPerfect()
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   lateinit var vm:StudyViewModel;scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java]}
   openTask();scroll("完成这一小步 · 小测100%");rule.onNodeWithText("完成这一小步 · 小测100%").performClick()
   rule.onNode(hasSetTextAction() and hasText("本次最后完成的题号（未做填0）")).performTextReplacement("0")
   rule.onNode(hasSetTextAction() and hasText("下次接着读的章节 / 页码 / 段句")).performTextReplacement("本次读完定义，未做题")
   rule.onNodeWithText("确认并完成").performClick();rule.waitUntil(45000){!vm.busy.value && vm.state.value?.tasks?.firstOrNull{it.id==id}?.finished()==true}
   scroll("撤销或更正这次完成");rule.onNodeWithText("撤销或更正这次完成").performClick()
   rule.onNode(hasSetTextAction() and hasText("原因")).performTextReplacement("误记，撤销刚刚这一小步")
   rule.onNodeWithText("撤销完成").performClick()
   rule.waitUntil(10000){!snapshot().tasks.first{it.id==id}.finished()}
   val s=snapshot();capture("complete-undo",mapOf("task" to s.tasks.first{it.id==id},"progress" to s.progress("cs-118"),"attempts" to s.attempts))
   assertEquals("原书签",s.progress("cs-118").locator);assertEquals(1,s.attempts.count{it.taskId==id})
  }
 }
 @Test fun clearingNoteThenLeavingAndRecreatingDoesNotReviveText(){
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   openTask();scroll("错因 / 学习笔记")
   rule.onNode(hasSetTextAction() and hasText("错因 / 学习笔记")).performTextReplacement("马上返回的笔记")
   val backBounds=rule.onNodeWithContentDescription("返回").fetchSemanticsNode().boundsInRoot.toString()
   rule.onNodeWithContentDescription("返回").performClick();rule.waitForIdle();Thread.sleep(500)
   val returned=rule.onAllNodesWithText("今日").fetchSemanticsNodes().isNotEmpty()
   capture("note-after-back",mapOf("draft" to snapshot().record<String>("task-note-draft:$id"),"returnedToToday" to returned,"backBounds" to backBounds))
   assertTrue("输入笔记后点顶部返回应实际回到今日",returned)
   openTask();scroll("错因 / 学习笔记")
   rule.onNode(hasSetTextAction() and hasText("错因 / 学习笔记")).assertTextContains("马上返回的笔记")
   rule.onNode(hasSetTextAction() and hasText("错因 / 学习笔记")).performTextReplacement("")
   rule.onNodeWithContentDescription("返回").performClick();waitText("今日");scenario.recreate();openTask();scroll("错因 / 学习笔记")
   val field=rule.onNode(hasSetTextAction() and hasText("错因 / 学习笔记"));field.assertTextContains("错因 / 学习笔记")
   val s=snapshot();capture("clear-note",mapOf("draft" to s.record<String>("task-note-draft:$id"),"note" to s.tasks.first{it.id==id}.note))
   assertTrue(s.record<String>("task-note-draft:$id").isNullOrEmpty())
   assertEquals(0,rule.onAllNodesWithText("马上返回的笔记").fetchSemanticsNodes().size)
  }
 }
  @Test fun completionFormKeepsTypedPositionAcrossRecreation(){
  bindPerfect()
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   openTask();scroll("完成这一小步 · 小测100%");rule.onNodeWithText("完成这一小步 · 小测100%").performClick()
   rule.onNode(hasSetTextAction() and hasText("下次接着读的章节 / 页码 / 段句")).performTextReplacement("旋转前还没保存的实际位置")
   scenario.recreate();waitText("确认并完成")
   rule.onNode(hasSetTextAction() and hasText("下次接着读的章节 / 页码 / 段句")).assertTextContains("旋转前还没保存的实际位置")
   assertFalse(snapshot().tasks.first{it.id==id}.finished());capture("finish-recreate",mapOf("finished" to false))
  }
 }
 @Test fun sameDayTwoTasksUndoLatestThroughActualButtons()=runBlocking {
   val earlier="dual-earlier1716"; val later="dual-latest1716"
   app.repository.dao.putTasks(listOf(
     LearningTask(earlier,"cs-118",day.toString(),"同日先完成",30,customSource="书籍：${OwnedBooks.book("cs-118")}\n章节：同日先完成\n今天只读：先做"),
     LearningTask(later,"cs-118",day.toString(),"同日后完成",30,"复习",customSource="书籍：${OwnedBooks.book("cs-118")}\n章节：同日后完成\n今天只读：后做")
   ))
   listOf(earlier,later).forEach{id->
     val q=(0..4).map{QuizQuestion("dual-$id-$it","本步知识判断$it",listOf("正确项","错误甲","错误乙","错误丙"),listOf(0),"当前知识解释",coversCurrent=true)}
     app.repository.bindTaskQuiz(id,q,objective="合成当前知识");app.repository.saveQuiz(id,q.map{it.answers},0)
   }
   ActivityScenario.launch(MainActivity::class.java).use{scenario->
    lateinit var vm:StudyViewModel;scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java]}
    fun openBy(title:String){waitText("今日");scroll(title);rule.onAllNodesWithText(title,useUnmergedTree=true).onFirst().performClick();waitText("学习任务")}
    fun waitFinished(title:String,done:Boolean){
     val deadline=System.currentTimeMillis()+30000
     while(System.currentTimeMillis()<deadline){val s=snapshot();val t=s.tasks.firstOrNull{it.title==title};if(t!=null && t.finished()==done)return;delay(500)}
     assertTrue(snapshot().tasks.first{it.title==title}.finished()==done)
    }
    fun completeOne(title:String){
     openBy(title);scroll("完成这一小步 · 小测100%")
     rule.onNodeWithText("完成这一小步 · 小测100%").performClick()
     rule.onNode(hasSetTextAction() and hasText("本次最后完成的题号（未做填0）")).performTextReplacement("0")
     rule.onNode(hasSetTextAction() and hasText("下次接着读的章节 / 页码 / 段句")).performTextReplacement("实际读到 $title")
     rule.onNodeWithText("确认并完成").performClick();waitFinished(title,true)
     rule.onNodeWithContentDescription("返回").performClick();waitText("今日")
    }
    completeOne("同日先完成");completeOne("同日后完成")
    assertTrue(snapshot().tasks.filter{it.title in setOf("同日先完成","同日后完成")}.all{it.finished()})
    openBy("同日后完成");scroll("撤销或更正这次完成")
    rule.onNodeWithText("撤销或更正这次完成").performClick()
    rule.onNode(hasSetTextAction() and hasText("原因")).performTextReplacement("撤销同一天较晚的任务")
    rule.onNodeWithText("撤销完成").performClick();waitFinished("同日后完成",false)
    assertTrue(snapshot().tasks.first{it.title=="同日先完成"}.finished())
    val before=app.repository.gson.toJson(snapshot())
    openBy("同日先完成");scroll("撤销或更正这次完成")
    rule.onNodeWithText("撤销或更正这次完成").performClick()
    rule.onNode(hasSetTextAction() and hasText("原因")).performTextReplacement("不应撤销有同日后续完成的任务")
    rule.onNodeWithText("撤销完成").performClick()
    val msgDeadline=System.currentTimeMillis()+15000
    while(System.currentTimeMillis()<msgDeadline && vm.message.value?.contains("新的学习记录")!=true)delay(300)
    assertTrue("撤销较早任务应被拒绝并给出说明",vm.message.value?.contains("新的学习记录")==true)
    val after=snapshot()
    assertEquals(before,app.repository.gson.toJson(after))
    assertTrue(after.tasks.first{it.title=="同日先完成"}.finished());assertFalse(after.tasks.first{it.title=="同日后完成"}.finished())
   }
 }
 private fun node(root:AccessibilityNodeInfo?,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
  if(root==null)return null;if(predicate(root))return root
  for(i in 0 until root.childCount){val found=node(root.getChild(i),predicate);if(found!=null)return found};return null
 }
 private fun pickerReexport(rotate:Boolean){
  val held=runBlocking(Dispatchers.IO){
   val r=app.repository;val dir=File(app.filesDir,"exports").apply{mkdirs()};val before=dir.listFiles().orEmpty().map{it.name}.toSet()
   val occupied=File(dir,"accept1716-occupied-${UUID.randomUUID()}.zip").also{it.writeText("previous bytes")};files+=occupied
   runCatching{BackupManager(r).export(FileProvider.getUriForFile(app,"${app.packageName}.files",occupied))}
   dir.listFiles().orEmpty().first{isHeldExport(it) && it.name !in before}
  };files+=held
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   var originalActivity:MainActivity?=null;scenario.onActivity{originalActivity=it}
   waitText("我的");rule.onNodeWithText("我的").performClick();scroll("写入新的空文件")
   rule.onNodeWithText("写入新的空文件").performScrollTo().performClick()
   val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
   val deadline=System.currentTimeMillis()+10000
   while(automation.rootInActiveWindow?.packageName?.toString()==app.packageName && System.currentTimeMillis()<deadline)Thread.sleep(100)
   if(rotate){assertTrue(automation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90));Thread.sleep(800)}
   fun documentRoot()=automation.windows.mapNotNull{it.root}.firstOrNull{it.packageName?.toString()?.contains("documentsui")==true} ?: automation.rootInActiveWindow
   fun saveNode()=node(documentRoot()){n->n.viewIdResourceName?.endsWith("/action_menu_save")==true || n.text?.toString()?.lowercase() in listOf("save","保存") || n.contentDescription?.toString()?.lowercase() in listOf("save","保存")}
   var save=saveNode();val saveDeadline=System.currentTimeMillis()+8000
   while(save==null && System.currentTimeMillis()<saveDeadline){Thread.sleep(100);save=saveNode()}
   if(save==null){
    val bmp=automation.takeScreenshot()!!;File(app.getExternalFilesDir(null),"accept1716-ui-picker-missing-save.png").outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)};bmp.recycle()
    val tree=StringBuilder();fun dump(n:AccessibilityNodeInfo?){if(n==null)return;tree.append("${n.packageName} ${n.viewIdResourceName} ${n.text} ${n.contentDescription}\n");for(i in 0 until n.childCount)dump(n.getChild(i))};dump(documentRoot())
    File(app.getExternalFilesDir(null),"accept1716-ui-picker-missing-save.txt").writeText(tree.toString())
   }
   assertNotNull("必须找到系统创建文档的保存按钮",save)
   assertTrue(save!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
   val until=System.currentTimeMillis()+10000
   while((automation.rootInActiveWindow?.packageName?.toString()!=app.packageName || held.exists()) && System.currentTimeMillis()<until)Thread.sleep(150)
   val returned=automation.rootInActiveWindow?.packageName?.toString()==app.packageName
   val size=shell("stat -c %s /sdcard/Download/${held.name}").trim()
   var recreated=false;if(returned)scenario.onActivity{recreated=it!==originalActivity}
   capture(if(rotate)"picker-recreate" else "picker-normal",mapOf("heldName" to held.name,"heldStillExists" to held.exists(),"externalSize" to size,"returned" to returned,"activityRecreated" to recreated,"lastExternal" to snapshot().record<Long>("last-external-backup")))
   assertTrue("系统选择器应返回App，避免把选择器操作失败算产品问题",returned)
   if(rotate)assertTrue("需要证明确实发生宿主重建",recreated)
   assertFalse("返回所选新文件后，应真正写入并移除内部待导出副本",held.exists())
  }
 }
 @Test fun heldBackupThroughRealSystemPickerWorks()=pickerReexport(false)
 @Test fun heldBackupSurvivesHostActivityRecreationDuringSystemPicker()=pickerReexport(true)
 @Test fun liveTimerKeepsScreenOffMinuteAndCanPause(){
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("开始专注");rule.onNodeWithText("开始专注").performClick();waitText("学习任务")
   rule.waitUntil(10000){StudyTimerService.task.value==id}
   val start=android.os.SystemClock.elapsedRealtime()
   shell("input keyevent 223");Thread.sleep(65_000)
   shell("input keyevent 224");shell("wm dismiss-keyguard")
   rule.onNodeWithText("暂停专注").performClick()
   rule.waitUntil(10000){StudyTimerService.task.value==null}
   val seconds=snapshot().sessions.filter{it.taskId==id}.sumOf{it.seconds}
   val elapsed=(android.os.SystemClock.elapsedRealtime()-start)/1000
   capture("timer-screen-off",mapOf("recordedSeconds" to seconds,"elapsedSeconds" to elapsed,"activeTask" to StudyTimerService.task.value))
   assertTrue("屏幕熄灭的一分钟应该保留",seconds>=60)
   assertTrue("不能重复累计",seconds<=elapsed+5)
  }
 }
}
