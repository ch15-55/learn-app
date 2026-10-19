package cn.yanxu.study

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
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

class Remediation179UiTest {
 @get:Rule val rule=createEmptyComposeRule()
 private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
 private val today=LocalDate.now()
 private val id="deep-ui-task"
 private val title="细查计网任务"
 private lateinit var oldPrefs:String
 @Before fun seed()=runBlocking(Dispatchers.IO){
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  app.stopService(Intent(app,StudyTimerService::class.java));StudyTimerService.task.value=null;StudyTimerService.seconds.value=0;app.getSharedPreferences("study-timer",0).edit().clear().commit()
  shell("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS");shell("settings put system font_scale 1.0");shell("settings put system accelerometer_rotation 0");shell("settings put system user_rotation 0")
  app.database.clearAllTables();val r=app.repository;r.initialize(false);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=today.toString()),s.goal);r.saveProgram(StudyProgram(startDate=today.toString(),initialMinutes=25,ceilingMinutes=25),false)
  r.dao.clearTasks();r.dao.clearCourses();r.dao.clearAvailability();r.dao.putAvailability((1..7).map{StudyAvailability("deep-ui-$it",it,540,1260)})
  r.dao.putVersions(listOf(StudyPlanVersion(PERSONAL_TIMETABLE_VERSION,System.currentTimeMillis(),Planner.RULE_VERSION,"细查课表已确认")))
  r.dao.putTasks(listOf(LearningTask(id,"cs-118",today.toString(),title,25)));Unit
 }
 @After fun finish()=runBlocking{shell("settings put system font_scale 1.0");shell("settings put system user_rotation 0");app.stopService(Intent(app,StudyTimerService::class.java));StudyTimerService.task.value=null;app.getSharedPreferences("study-timer",0).edit().clear().commit();app.repository.restorePreferences(oldPrefs);Unit}
 private fun shell(command:String){val fd=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command);android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use{it.readBytes()}}
 private fun field(label:String)=rule.onNode(hasSetTextAction() and hasText(label))
 private fun text(label:String)=field(label).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
 private fun snapshot()=runBlocking(Dispatchers.IO){app.repository.snapshot()}
 private fun waitText(s:String)=rule.waitUntil(15000){rule.onAllNodesWithText(s).fetchSemanticsNodes().isNotEmpty()}
 private fun scroll(s:String)=rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(s))
 private fun localScroll(s:String){val lists=rule.onAllNodes(hasScrollToIndexAction());lists[lists.fetchSemanticsNodes().size-1].performScrollToNode(hasText(s))}
 private fun openTask(){waitText("今日");if(rule.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty())scroll(title);rule.onNodeWithText(title).performClick();waitText("学习任务")}
 private fun openReflection(){waitText("复盘");rule.onNodeWithText("复盘").performClick();rule.onNodeWithText("每日复盘").performClick();waitText("用两分钟，把今天留住。")}
 private fun openExample(){openTask();scroll("打开你提供的讲解与例题");rule.onNodeWithText("打开你提供的讲解与例题").performClick();localScroll("先写下你的答案 / 推导")}
 private fun capture(name:String,value:Any=emptyMap<String,String>()){
  rule.waitForIdle();val roots=rule.onAllNodes(isRoot());File(app.getExternalFilesDir(null),"rem179-$name.txt").writeText((0 until roots.fetchSemanticsNodes().size).joinToString("\n"){roots[it].printToString()})
  val bmp=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!;File(app.getExternalFilesDir(null),"rem179-$name.png").outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)};bmp.recycle()
  File(app.getExternalFilesDir(null),"rem179-$name.json").writeText(app.repository.gson.toJson(value))
 }
 @Test fun secondNoteDraftAfterSavingAndReopeningMustPersist(){
  runBlocking(Dispatchers.IO){val t=app.repository.dao.tasks().single();app.repository.dao.putTasks(listOf(t.copy(status="已完成",note="原笔记")))}
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();scroll("错因 / 学习笔记");field("错因 / 学习笔记").performTextReplacement("第一次补充正式保存")
   rule.onNodeWithText("保存补充笔记").performClick();rule.waitUntil(10000){snapshot().tasks.single{it.id==id}.note=="第一次补充正式保存"}
   rule.onNodeWithContentDescription("返回").performClick();openTask();scroll("错因 / 学习笔记")
   field("错因 / 学习笔记").performTextReplacement("重新进入后的第二份草稿");Thread.sleep(1000)
   val stored=snapshot().record<String>("task-note-draft:$id");rule.onNodeWithContentDescription("返回").performClick();openTask();scroll("错因 / 学习笔记")
   val actual=text("错因 / 学习笔记");capture("note-second-round",mapOf("storedDraft" to stored,"reopened" to actual,"official" to snapshot().tasks.single{it.id==id}.note))
   assertEquals("同一个ViewModel中保存后再进任务，不能停止保存新草稿","重新进入后的第二份草稿",actual)
  }
 }
 @Test fun unsubmittedLocalDraftMustProtectCurrentTask(){
  ActivityScenario.launch(MainActivity::class.java).use{
   openExample();field("先写下你的答案 / 推导").performTextReplacement("还在推导中的重要草稿")
   rule.waitUntil(10000){snapshot().versions.any{it.id.startsWith("local-draft:") && it.description.contains("还在推导中的重要草稿")}}
   val s=snapshot();val t=s.tasks.single{it.id==id};val result=runBlocking(Dispatchers.IO){runCatching{app.repository.deleteUnstarted(t)}}
   capture("local-draft-protection",mapOf("hasWorkBefore" to s.hasWork(t),"deleteSucceeded" to result.isSuccess,"draftRetained" to snapshot().versions.filter{it.id.startsWith("local-draft:")}))
   assertTrue("本地例题未提交草稿也是正在学习，不能把当前任务当作从没学过删除",result.isFailure)
  }
 }
 @Test fun historyEditShouldBringFormBackIntoView(){
  runBlocking(Dispatchers.IO){app.repository.dao.putReflections((1..18).map{DailyReflection(today.minusDays(it.toLong()).toString(),"第${it}天理解","困难","调整")})}
  ActivityScenario.launch(MainActivity::class.java).use{
   openReflection();val labels=rule.onAllNodesWithText("编辑这一天");scroll("第18天理解")
   val all=rule.onAllNodesWithText("编辑这一天");all[all.fetchSemanticsNodes().size-1].performClick()
   capture("reflection-history-edit-position",mapOf("selectedDate" to today.minusDays(18).toString()))
   field("今天真正理解了什么？").assertIsDisplayed()
  }
 }
 @Test fun examDraftShouldSurviveActivityRecreation(){
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   waitText("复盘");rule.onNodeWithText("复盘").performClick();rule.onNodeWithText("考试记录").performClick();rule.onNodeWithText("记录测试成绩").performClick()
   val fields=rule.onAllNodes(hasSetTextAction());capture("exam-editor-fields")
   field("试卷来源").performScrollTo().performTextReplacement("黄皮书2024阅读专项")
   scenario.recreate();Thread.sleep(1000);capture("exam-recreation-draft")
   field("试卷来源").assertTextContains("黄皮书2024阅读专项")
  }
 }
 @Test fun midnightAvailabilityShouldBeSavable(){
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("计划");rule.onNodeWithText("计划").performClick();rule.onNodeWithText("课表与时间").performClick();scroll("编辑学习窗口 / 休息日");rule.onNodeWithText("编辑学习窗口 / 休息日").performClick()
   field("开始").performTextReplacement("22:00");field("结束").performTextReplacement("24:00");rule.onNodeWithText("保存改过的星期").performClick();Thread.sleep(800)
   val monday=snapshot().availability.filter{it.dayOfWeek==1};capture("midnight-window",mapOf("savedMonday" to monday))
   assertTrue("数据模型支持1440，应允许把学习窗口结束时间设为24:00",monday.any{it.startMinute==1320 && it.endMinute==1440})
  }
 }
 @Test fun turningOffRestDayShouldOfferInitialTimeRange(){
  runBlocking(Dispatchers.IO){val r=app.repository;r.dao.availability().filter{it.dayOfWeek==1}.forEach{r.dao.deleteAvailability(it.id)};r.dao.putAvailability(listOf(StudyAvailability("deep-rest",1,0,1440,true)))}
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("计划");rule.onNodeWithText("计划").performClick();rule.onNodeWithText("课表与时间").performClick();scroll("编辑学习窗口 / 休息日");rule.onNodeWithText("编辑学习窗口 / 休息日").performClick()
   rule.onNodeWithText("这一天休息").performClick();capture("rest-off-window")
   field("开始").assertExists()
  }
 }
 @Test fun futureTaskEditorShouldShowSelectedDateBudget(){
  val later=today.plusDays(10)
  runBlocking(Dispatchers.IO){app.repository.saveProgram(StudyProgram(startDate=today.toString(),initialMinutes=25,dailyStep=2,ceilingMinutes=180),false)}
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();scroll("编辑内容 / 调整日期与时间");rule.onNodeWithText("编辑内容 / 调整日期与时间").performClick();field("日期 YYYY-MM-DD").performTextReplacement(later.toString())
   val expected=Planner.suggestedMinutes(snapshot(),later);capture("task-editor-date-budget",mapOf("selectedDate" to later.toString(),"expectedBudget" to expected))
   rule.onNodeWithText("当天目标 $expected 分钟",substring=true).assertExists()
  }
 }
 @Test fun redoRadioSelectsOnlyOnePositiveControl(){
  runBlocking(Dispatchers.IO){val q=QuizQuestion("deep-wrong-q","只选一个",listOf("选项甲","选项乙","选项丙","选项丁"),listOf(0),"解析");app.repository.dao.putWrong(listOf(WrongQuestion("deep-w",id,"cs-118",null,"小测错题",q.prompt,WRONG_SNAPSHOT_PREFIX+app.repository.gson.toJson(QuizWrongSnapshot(q)),today.toString())))}
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("复盘");rule.onNodeWithText("复盘").performClick();rule.onNodeWithText("错题与复习").performClick();rule.onNodeWithText("记录重新练习").performClick()
   rule.onNodeWithText("选项甲",substring=true).performClick();rule.onNodeWithText("选项乙",substring=true).performClick()
   val selected=rule.onAllNodes(isSelectable() and isSelected() and hasAnyAncestor(isDialog())).fetchSemanticsNodes().size;capture("redo-radio-control",mapOf("selected" to selected));assertEquals(1,selected)
  }
 }
 @Test fun correctedTimetableReopenPositiveControl(){
  runBlocking(Dispatchers.IO){val r=app.repository;val periods=r.personalTimetable().getAsJsonArray("periodPairs").mapIndexed{i,p->PeriodTime(p.asJsonArray[0].asInt+if(i==0)5 else 0,p.asJsonArray[1].asInt)};r.applyPersonalTimetable(periods,"2026-09-14")}
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("计划");rule.onNodeWithText("计划").performClick();rule.onNodeWithText("课表与时间").performClick();scroll("查看 / 应用我的课表");rule.onNodeWithText("查看 / 应用我的课表").performClick()
   field("第1周周一 YYYY-MM-DD").assertTextContains("2026-09-14")
   val ends=rule.onAllNodes(hasSetTextAction() and hasText("结束"));val firstEnd=ends[0].fetchSemanticsNode().config[SemanticsProperties.EditableText].text
   rule.onNodeWithText("查看差异并应用").performClick();Thread.sleep(700)
   capture("timetable-reopen-full",mapOf("semester" to snapshot().profile.semesterStart,"shownFirstEnd" to firstEnd,"expectedFirstEnd" to "10:05"));assertEquals("第1到2节应结束于10:05","10:05",firstEnd)
  }
 }
 @Test fun landscapeLargeFontPrimaryActionShouldBeVisible(){
  shell("settings put system font_scale 1.3")
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   scenario.onActivity{it.requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE}
   rule.waitUntil(15000){app.resources.configuration.orientation==2};waitText("开始专注");Thread.sleep(1000)
   val primary=rule.onNodeWithText("开始专注");val clipped=primary.fetchSemanticsNode().boundsInRoot;val full=primary.getUnclippedBoundsInRoot();val density=app.resources.displayMetrics.density
   capture("landscape-large-home",mapOf("orientation" to app.resources.configuration.orientation,"fontScale" to app.resources.configuration.fontScale,"clippedPx" to clipped.toString(),"fullDp" to full.toString(),"density" to density))
   assertTrue("主按钮应完整可见，不能只露被底部导航遮住的一条边",clipped.height >= (full.bottom.value-full.top.value)*density*.98f)
  }
 }
 @Test fun ordinaryQuizRetakeMustNotBeCountedAsAnotherFirstTest(){
  runBlocking(Dispatchers.IO){
   val r=app.repository;val questions=(0..4).map{i->QuizQuestion("deep-first-$i","计网首测题干$i",listOf("正确","错误一","错误二","错误三"),listOf(0),"解析")}
   r.putRecord("quiz-draft:$id",QuizDraft(active=true,questions=questions));r.saveQuiz(id,listOf(listOf(0))+List(4){listOf(1)},0)
   r.putRecord("quiz-draft:$id",QuizDraft(active=true,questions=questions));r.saveQuiz(id,List(5){listOf(0)},0)
  }
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("复盘");rule.onNodeWithText("复盘").performClick();scroll("基础首测",substring=true)
   capture("retake-counted-first",mapOf("attempts" to snapshot().attempts))
   rule.onNodeWithText("基础首测 20%（1次）",substring=true).assertExists()
  }
 }
 private fun scroll(s:String,substring:Boolean){rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(s,substring=substring))}
 @Test fun futureFinishFailureRestoresDialogPositiveControl(){
  runBlocking(Dispatchers.IO){val r=app.repository;val t=r.dao.tasks().single().copy(date=today.plusDays(1).toString());r.dao.putTasks(listOf(t));run { val q=(0..4).map { i->QuizQuestion("seed-$i","测试题$i",listOf("对","错甲","错乙","错丙"),listOf(0),"解析",coversCurrent=true) };r.bindTaskQuiz(id,q,objective="测试当前任务");r.saveQuiz(id,q.map{it.answers},0) }}
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("今日");rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("后一天"));rule.onNodeWithContentDescription("后一天").performClick();rule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
   openTask();rule.onNodeWithText("完成这一小步 · 小测100%").performClick();rule.onNodeWithText("确认并完成").performClick()
   rule.waitUntil(10000){rule.onAllNodesWithText("未来任务可预览",substring=true).fetchSemanticsNodes().isNotEmpty()}
   rule.onNodeWithText("确认并完成").assertIsEnabled();rule.onNodeWithText("继续学习").assertIsEnabled();capture("failed-finish-control")
   rule.onNodeWithText("继续学习").performClick();rule.onNode(isDialog()).assertDoesNotExist()
  }
 }
 @Test fun weekdaysDraftAndSingleSavePositiveControl(){
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("计划");rule.onNodeWithText("计划").performClick();rule.onNodeWithText("课表与时间").performClick();scroll("编辑学习窗口 / 休息日");rule.onNodeWithText("编辑学习窗口 / 休息日").performClick()
   field("开始").performTextReplacement("10:00");field("结束").performTextReplacement("11:00");rule.onNodeWithText("周2").performClick();rule.onNodeWithText("周1").performClick();field("开始").assertTextContains("10:00");field("结束").assertTextContains("11:00")
   rule.onNodeWithText("保存改过的星期").performClick();rule.waitUntil(10000){snapshot().availability.any{it.dayOfWeek==1 && it.startMinute==600 && it.endMinute==660}}
   capture("weekday-draft-control",mapOf("monday" to snapshot().availability.filter{it.dayOfWeek==1}))
  }
 }
 @Test fun editingCustomNetworkNodeMustKeepItsTrack(){
  val customId="custom-deep-network"
  runBlocking(Dispatchers.IO){val r=app.repository;val template=r.dao.nodes().first{it.id=="cs-118"};r.saveNode(template.copy(id=customId,parentId="custom:net",title="自定义计网待编辑",chapter="自定义目录",prerequisites="",order=999))}
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("计划");rule.onNodeWithText("计划").performClick();rule.onNodeWithText("知识树").performClick();rule.onNodeWithText("408").performClick();field("搜索知识点").performTextReplacement("自定义计网待编辑")
   rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("自定义计网待编辑") and !hasSetTextAction());rule.onNode(hasText("自定义计网待编辑") and !hasSetTextAction()).performClick();rule.onNodeWithText("编辑知识内容 / 前置关系").performScrollTo().performClick()
   field("名称").performTextReplacement("自定义计网仅改标题");capture("custom-track-before-save")
   rule.onNodeWithText("保存").performClick();rule.waitUntil(10000){snapshot().nodes.any{it.id==customId && it.title=="自定义计网仅改标题"}}
   val after=snapshot().nodes.single{it.id==customId};capture("custom-track-after-save",mapOf("beforeParent" to "custom:net","after" to after))
   assertEquals("只改标题不能把原计网归属重置成只记录","custom:net",after.parentId)
  }
 }
 @Test fun sameBookSectionRepeatedSavePositiveControl(){
  runBlocking(Dispatchers.IO){app.repository.putRecord("book-progress:cs-118",BookProgress("cs-118",locator="1.1末尾"))}
  ActivityScenario.launch(MainActivity::class.java).use{
   openTask();scroll("我的书签 · 接着读的位置");rule.onNodeWithText("我的书签 · 接着读的位置").performClick();scroll("本小节内容和对应练习已完成");rule.onNodeWithText("本小节内容和对应练习已完成").performClick()
   rule.onNodeWithText("保存书签").performClick();rule.waitUntil(10000){snapshot().progress("cs-118").sectionIndex==1};Thread.sleep(400)
   rule.onNodeWithText("保存书签").performClick();Thread.sleep(600);val progress=snapshot().progress("cs-118");capture("book-repeat-button-control",progress);assertEquals(1,progress.sectionIndex);assertFalse(progress.sectionFinished)
  }
 }
 @Test fun failedTomorrowReviewKeepsDetailPositiveControl(){
  runBlocking(Dispatchers.IO){val r=app.repository;val day=today.plusDays(1).dayOfWeek.value;r.dao.availability().filter{it.dayOfWeek==day}.forEach{r.dao.deleteAvailability(it.id)};r.dao.putAvailability(listOf(StudyAvailability("deep-review-rest",day,0,1440,true)))}
  ActivityScenario.launch(MainActivity::class.java).use{
   waitText("计划");rule.onNodeWithText("计划").performClick();rule.onNodeWithText("知识树").performClick();rule.onNodeWithText("408").performClick();val n=snapshot().nodes.first{it.id=="cs-118"};field("搜索知识点").performTextReplacement(n.title);rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(n.title) and !hasSetTextAction());rule.onNode(hasText(n.title) and !hasSetTextAction()).performClick()
   rule.onNodeWithText("加入明日复习").performScrollTo().performClick();rule.waitUntil(10000){rule.onAllNodesWithText("当天额度或可用时间不足",substring=true).fetchSemanticsNodes().isNotEmpty()};rule.onNode(isDialog()).assertExists();capture("failed-review-detail-control")
  }
 }
}
