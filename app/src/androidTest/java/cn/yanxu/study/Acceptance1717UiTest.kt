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

class Acceptance1717UiTest {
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
        DeviceGuard.requireOwnedEmulator()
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

 @Test fun F06_threeDifficultyChoicesPersistWithoutChangingLearningEvidence(){
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   openTask();val original=snapshot()
   listOf("轻松","刚好","吃力").forEach{level->taskTap(level);awaitSaved{snapshot().difficultyFeedback(id)?.level==level}}
   scenario.recreate();waitText("学习任务");scroll("这次做起来怎样？")
   rule.onNodeWithText("已记录：吃力 · 有效 0 分钟").assertExists()
   val now=snapshot();assertEquals(original.attempts,now.attempts);assertEquals(original.mastery,now.mastery)
   assertEquals(original.tasks.first{it.id==id},now.tasks.first{it.id==id});capture("difficulty",now.difficultyFeedback(id)!!)
  }
 }
 @Test fun C13_paperResultsCreateEditUndoPersistsAndKeepsProgress(){
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   openTask();val original=snapshot().progress("cs-118")
   taskTap("记一组纸书结果");input("做错的题号（逗号分隔）","2");input("蒙对的题号","3");input("不会 / 空着的题号","4")
   tap("其余题号按做对记录（自评）");tap("保存这组结果");awaitSaved{snapshot().paperBatches(id).size==1}
   val batch=snapshot().paperBatches(id).single();assertEquals(10,batch.entries.size);assertTrue(batch.entries.all{it.selfReport})
   assertEquals("蒙对",batch.entries.first{it.number==3}.outcome)
   taskTap("修改");input("做错的题号（逗号分隔）","2,5");tap("保存这组结果")
   awaitSaved{snapshot().paperBatches(id).single().entries.first{it.number==5}.outcome=="错"}
   assertEquals(batch.id,snapshot().paperBatches(id).single().id)
   scenario.recreate();waitText("学习任务");taskTap("撤回");awaitSaved{snapshot().paperBatches(id).isEmpty()}
   assertEquals(original,snapshot().progress("cs-118"));assertTrue(snapshot().attempts.isEmpty());assertFalse(snapshot().tasks.first{it.id==id}.finished())
   capture("paper-create-edit-undo",mapOf("batches" to snapshot().paperBatches(id),"progress" to snapshot().progress("cs-118")))
  }
 }
 @Test fun C17_conceptCardCreateEditDeleteAndRecreation(){
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   hub();tap("概念卡");tap("新建卡片");input("标题（必填）","网络时延卡");input("我的解释","发送与传播分开计算");input("我的例子","1000bit除以速率");input("易混点 / 与什么区分","传播时延与包长度无关")
   tap("保存");awaitSaved{snapshot().conceptCards().any{it.title=="网络时延卡"}}
   scenario.recreate();waitText("学习工具");tap("概念卡");tap("编辑");input("我的解释","");tap("保存")
   awaitSaved{snapshot().conceptCards().single().explanation.isEmpty()}
   tap("删除");tap("确认");awaitSaved{snapshot().conceptCards().isEmpty()}
   capture("concept-crud",snapshot().conceptCards())
  }
 }
 @Test fun C47_shortcutConfigurationRoundTrip(){
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   waitText("今日");scroll("调整");tap("调整");waitText("挑两三个常用入口")
   rule.onAllNodesWithText("只有15分钟").onLast().performClick();tap("概念卡");tap("保存")
   awaitSaved{snapshot().homeShortcuts().ids.contains("cards")}
   val expected=snapshot().homeShortcuts().ids;assertEquals(3,expected.size)
   scenario.recreate();waitText("今日");scroll("概念卡");rule.onNodeWithText("概念卡").assertExists()
   assertEquals(expected,snapshot().homeShortcuts().ids);capture("shortcut-roundtrip",expected)
  }
 }
 @Test fun C03_allStuckChoicesSaveWithoutChangingObjectiveScore(){
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask()
   listOf("概念不清","题不会","材料找不到","精力不足").forEach{kind->
    taskTap("卡住了？先分清概念、题、材料还是精力");tap(kind);tap("按这个下一步做")
    awaitSaved{snapshot().stuckHelp(id)?.kind==kind}
   }
   assertTrue(snapshot().attempts.isEmpty());assertFalse(snapshot().tasks.first{it.id==id}.finished())
   capture("stuck-four-paths",snapshot().stuckHelp(id)!!)
  }
 }
 @Test fun C59_breakReminderSnoozeKeepsTimerRunning(){
  runBlocking{app.repository.putRecord("break-settings",BreakSettings(true,25))}
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   openTask();StudyTimerService.task.value=id;StudyTimerService.seconds.value=1500
   rule.waitForIdle();scroll("做完这一步再提醒");tap("做完这一步再提醒")
   awaitSaved{snapshot().breakSnooze(id)!=null}
   assertEquals(2100L,snapshot().breakSnooze(id)!!.remindAtSeconds);assertEquals(id,StudyTimerService.task.value);assertEquals(1500L,StudyTimerService.seconds.value)
   scenario.recreate();waitText("学习任务");assertEquals(2100L,snapshot().breakSnooze(id)!!.remindAtSeconds)
   capture("break-snooze",snapshot().breakSnooze(id)!!)
  }
 }
 @Test fun F03_C07_finishedLineAndActualSummaryThroughHome(){
  runBlocking{val r=app.repository;r.dao.putTasks(listOf(r.snapshot().tasks.first{it.id==id}.copy(status="已完成")));r.dao.putSessions(listOf(LearningSession("ui1717-session",id,day.toString(),1200,0)))}
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("今日");scroll("看看今天的收工反馈");tap("看看今天的收工反馈");waitText("今天可以到这里")
   rule.onNodeWithText("实际做过：1 项任务，有效学习 20 分钟，保存练习 0 次。").assertExists()
   // R20: 固定两句切换已移除，收工使用文案库。
   tap("今天到这里");assertEquals(1,snapshot().dailyLine(day.toString()).total)
   capture("finish-line",snapshot().dayDoneSummary(day.toString()))
  }
 }
 @Test fun F07_searchDraftAndNavigateToItsOriginalTask(){
  runBlocking{app.repository.putRecord("task-note-draft:$id","独特草稿检索词")}
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   hub();input("搜索任务、笔记、书签、照片说明、错题、复盘、概念卡","独特草稿检索词")
   waitText("笔记草稿");tap("打开原记录");waitText("学习任务")
   scenario.recreate();waitText("学习任务");assertEquals("独特草稿检索词",snapshot().record<String>("task-note-draft:$id"))
   capture("search-draft-route",snapshot().record<String>("task-note-draft:$id")!!)
  }
 }
 private fun seedWrong()=runBlocking(Dispatchers.IO){
  val r=app.repository
  val file=File(r.evidenceDir,"independent1717-${UUID.randomUUID()}.jpg");files+=file
  val bmp=Bitmap.createBitmap(320,160,Bitmap.Config.ARGB_8888);bmp.eraseColor(android.graphics.Color.WHITE)
  file.outputStream().use{bmp.compress(Bitmap.CompressFormat.JPEG,90,it)};bmp.recycle()
  r.dao.putImages(listOf(EvidenceImage("image1717",id,file.name,System.currentTimeMillis(),"合成题图")))
  r.dao.putWrong((0..1).map{i->
   val q=QuizQuestion("wrong1717-$i","合成网络时延题$i",listOf("发送时延","传播时延","排队时延","处理时延"),listOf(i),"解析标记应该隐藏$i",coversCurrent=true)
   val snap=QuizWrongSnapshot(q,listOf(QuizWrongAttempt(day.toString(),listOf(3),q.options)))
   WrongQuestion("wrong1717-$i",id,"cs-118","image1717","错误类型$i","需要区分发送与传播",WRONG_SNAPSHOT_PREFIX+r.gson.toJson(snap),day.toString())
  })
  r.dao.putAttempts(listOf(PracticeAttempt("evidence1717",id,"cs-118",day.toString(),80,0,"知识点小测","")))
 }
 private fun wrongPage(){waitText("今日");tap("复盘");tap("错题与复习");waitText("保存当前筛选")}
 @Test fun C19_C49_wrongCompareAndDetailKeepAnswersHidden(){
  seedWrong()
  ActivityScenario.launch(MainActivity::class.java).use{
   wrongPage();scroll("原题/作答/订正");tap("原题/作答/订正");waitText("原题 / 我的作答 / 订正")
   rule.onAllNodesWithText("解析标记应该隐藏0").assertCountEquals(0)
   tap("展开订正与答案");rule.onNodeWithText("解析标记应该隐藏0").assertExists();capture("wrong-detail",snapshot().wrong)
   tap("关闭");scroll("对照易混错题")
    // 该入口在横向滚动行里；直接调用可点击语义，避免坐标落在屏幕外。
    rule.onNodeWithText("对照易混错题").assertIsEnabled().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}
    waitText("选 2–3 道易混错题")
   rule.onNodeWithText("错误类型0 · ${day}").performClick();rule.onNodeWithText("错误类型1 · ${day}").performClick();tap("开始对照")
   waitText("易混错题对照");rule.onAllNodesWithText("解析标记应该隐藏0").assertCountEquals(0)
   tap("展开答案与分析");rule.onNodeWithText("解析标记应该隐藏0").assertExists();capture("wrong-compare",snapshot().wrong)
  }
 }
 @Test fun C20_C45_materialAndEvidenceLeadToOriginalTask(){
  seedWrong()
  ActivityScenario.launch(MainActivity::class.java).use{
   wrongPage();scroll("回到基础材料");tap("回到基础材料");waitText("回到这道错题的基础材料")
   tap("打开原记录");waitText("学习任务");rule.onNodeWithContentDescription("返回").performClick();waitText("错题与复习")
   scroll("掌握依据");tap("掌握依据");rule.onNodeWithText("${day} · 知识点小测 · 80% · 独立").assertExists()
   tap("查看原记录");waitText("学习任务");capture("material-evidence-route",snapshot().objectiveEvidence("cs-118"))
  }
 }
 @Test fun C40_shareChooserIsExplicitAndCancelKeepsRecords(){
  seedWrong()
  ActivityScenario.launch(MainActivity::class.java).use{
   wrongPage();scroll("提问卡片");tap("提问卡片");waitText("提问卡片 · 先预览再决定")
   val before=snapshot().wrong;tap("复制文字")
   val clipboard=app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
   assertTrue(clipboard.primaryClip!!.getItemAt(0).text.contains("合成网络时延题0"))
   tap("主动分享题图与文字")
   val ui=InstrumentationRegistry.getInstrumentation().uiAutomation
   val deadline=System.currentTimeMillis()+10000
   while(System.currentTimeMillis()<deadline && !shell("dumpsys activity activities").contains("ChooserActivity"))Thread.sleep(200)
   capture("share-after-click",mapOf("activities" to shell("dumpsys activity activities"),"wrong" to snapshot().wrong))
   assertTrue("应真正打开系统分享选择器",shell("dumpsys activity activities").contains("ChooserActivity"))
   shell("input keyevent 4");waitText("提问卡片 · 先预览再决定");assertEquals(before,snapshot().wrong)
   capture("question-share-cancel",mapOf("recordsUnchanged" to true))
  }
 }
 @Test fun C57_savedFilterReopensAndDoesNotFreezeQuestionList(){
  seedWrong()
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   wrongPage();tap("未解决");tap("保存当前筛选");input("名称","我的未解决题");tap("保存")
   awaitSaved{snapshot().savedReviewFilters().any{it.name=="我的未解决题"}}
   scenario.recreate();waitText("错题与复习");tap("我的未解决题")
   runBlocking{app.repository.dao.putWrong(snapshot().wrong.map{it.copy(resolved=true)})}
   awaitSaved{snapshot().wrong.all{it.resolved}};waitText("这组筛选下没有错题")
   capture("saved-filter-roundtrip",snapshot().savedReviewFilters())
  }
 }
 @Test fun C05_oldMistakeReminderIsSingleDismissibleAndCanOpenOriginal(){
  runBlocking{
   val r=app.repository;val old="reminder1717-old"
   r.dao.putTasks(listOf(LearningTask(old,"cs-118",day.minusDays(1).toString(),"旧错题的原任务",15,status="已完成")))
   r.dao.putWrong(listOf(WrongQuestion("reminder1717",old,"cs-118",null,"发送传播混淆","先看单位再列式","秘密旧解析",day.toString())))
  }
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   openTask();scroll("开始前看一眼 · 同类题的一个旧错因");rule.onNodeWithText("先看单位再列式").assertExists()
   rule.onAllNodesWithText("秘密旧解析").assertCountEquals(0)
   tap("先开始");rule.onAllNodesWithText("开始前看一眼 · 同类题的一个旧错因").assertCountEquals(0)
   scenario.recreate();waitText("学习任务");rule.onAllNodesWithText("开始前看一眼 · 同类题的一个旧错因").assertCountEquals(0)
   capture("mistake-reminder",snapshot().wrong)
  }
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();scroll("查看原记录");tap("查看原记录");waitText("学习任务")
   rule.onAllNodesWithText("旧错题的原任务",useUnmergedTree=true).onFirst().assertExists()
   capture("reminder-original-route",snapshot().wrong)
  }
 }
 @Test fun C09_finishVoicePreferenceActuallyUsesSelectedLibrary(){
  runBlocking{val r=app.repository;r.putRecord("motivation-preferences",MotivationPreferences(finish="ROAST"));r.dao.putTasks(listOf(r.snapshot().tasks.first{it.id==id}.copy(status="已完成")))}
  val lines=app.assets.open("roasts.txt").bufferedReader().useLines{it.filter{v->v.isNotBlank()}.toList()}
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("今日");scroll("看看今天的收工反馈");tap("看看今天的收工反馈");waitText("今天可以到这里")
   capture("finish-voice-preference",snapshot().motivationPreferences())
   assertTrue("收尾已选狠话，实际收工反馈应使用对应文案库，而非固定两句",lines.any{rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()})
  }
 }
 @Test fun C61_toolUseCannotRemainIndependentQuizEvidence(){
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
   chooseFirstOption()
   rule.onNodeWithContentDescription("关闭测验").performClick();hub();tap("工具")
   input("算式（支持 + − × ÷、括号、小数和负数）","1+2*3");tap("计算");rule.onNodeWithText("= 7").assertExists()
   capture("quiz-tool-use",mapOf("draft" to snapshot().record<QuizDraft>("quiz-draft:$id"),"records" to snapshot().versions.filter{it.id.contains("$id")}))
   rule.onNodeWithContentDescription("返回").performClick();openTask()
   rule.onNodeWithText("继续答题").assertIsEnabled().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}
   try { rule.waitUntil(10000){rule.onAllNodesWithContentDescription("关闭测验").fetchSemanticsNodes().isNotEmpty()} }
   catch(e:Throwable) { capture("c61-after-resume",mapOf("draft" to snapshot().record<QuizDraft>("quiz-draft:$id"))); throw e }
   try { for(i in 1..4){tap("下一题");chooseFirstOption()} }
    catch(e:Throwable) { capture("c61-resume-failure",mapOf("draft" to snapshot().record<QuizDraft>("quiz-draft:$id"),"attempts" to snapshot().attempts)); throw e }
   tap("独立完成，未参考答案");tap("提交测验")
   awaitSaved{snapshot().attempts.any{it.taskId==id && it.mode=="知识点小测"}}
   val attempt=snapshot().attempts.first{it.taskId==id && it.mode=="知识点小测"}
   capture("quiz-tool-evidence",attempt)
   assertTrue("本次确实使用内部工具，不能仍记为独立作答",attempt.independence!=0)
  }
 }
 @Test fun largeFontConceptCardControlsRemainUsable(){
  shell("settings put system font_scale 2.0")
  ActivityScenario.launch(MainActivity::class.java).use{
   hub();tap("概念卡");tap("新建卡片");input("标题（必填）","大字号卡片");input("我的解释","仍能填写保存")
   tap("保存");awaitSaved{snapshot().conceptCards().any{it.title=="大字号卡片"}}
   capture("large-font-card",mapOf("fontScale" to app.resources.configuration.fontScale,"cards" to snapshot().conceptCards()))
  }
 }
 @Test fun C58_todayBooksOpensActualTaskWithoutCompletingIt(){
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("今日");scroll("打开对应任务");tap("打开对应任务");waitText("学习任务")
   assertFalse(snapshot().tasks.first{it.id==id}.finished());assertEquals(1,snapshot().todayBooks(day.toString()).size)
   capture("today-book-route",snapshot().todayBooks(day.toString()))
  }
 }
 @Test fun C39_realSystemPickerReadOnlyHealthCheck(){
  val resolver=app.contentResolver
  val name="health-audit1717-${UUID.randomUUID().toString().take(8)}.zip"
  val uri=resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,android.content.ContentValues().apply{
   put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,name);put(android.provider.MediaStore.MediaColumns.MIME_TYPE,"application/zip");put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,android.os.Environment.DIRECTORY_DOWNLOADS)
  })!!
  try{
   resolver.openOutputStream(uri,"w")!!.use{it.flush()}
   runBlocking{BackupManager(app.repository).export(uri)}
   val before=snapshot()
   ActivityScenario.launch(MainActivity::class.java).use{
    waitText("今日");tap("我的");scroll("选择备份文件做只读检查");tap("选择备份文件做只读检查")
    fun find(n:AccessibilityNodeInfo?):AccessibilityNodeInfo?{
     if(n==null)return null
     if(n.text?.toString()==name)return n
     for(i in 0 until n.childCount){val result=find(n.getChild(i));if(result!=null)return result};return null
    }
    val ui=InstrumentationRegistry.getInstrumentation().uiAutomation
    var target:AccessibilityNodeInfo?=null;val deadline=System.currentTimeMillis()+15000
    while(target==null && System.currentTimeMillis()<deadline){target=ui.windows.mapNotNull{find(it.root)}.firstOrNull();Thread.sleep(150)}
    assertNotNull("系统文件选择器应能选择本次实际导出的ZIP",target)
    var clicked=false;var n=target
    while(n!=null && !clicked){clicked=n.performAction(AccessibilityNodeInfo.ACTION_CLICK);n=n.parent}
    assertTrue(clicked);waitText("备份健康检查结果");rule.onNodeWithText("仍可访问：是").assertExists()
    rule.onNodeWithText("校验：checksums.json 与 data.json 通过").assertExists()
    assertEquals(before.tasks,snapshot().tasks);assertEquals(before.attempts,snapshot().attempts)
    capture("health-real-picker",mapOf("tasksUnchanged" to true,"attemptsUnchanged" to true,"name" to name))
   }
  }finally{resolver.delete(uri,null,null)}
 }
}
