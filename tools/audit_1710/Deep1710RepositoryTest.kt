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

/** Expected product behavior assertions; failures are retained as audit evidence. */
class Deep1710RepositoryTest {
 private val context=ApplicationProvider.getApplicationContext<Context>()
 private lateinit var db:StudyDatabase
 private lateinit var r:Repository
 private lateinit var oldPrefs:String
 private val day=LocalDate.now()
 @Before fun seed()=runBlocking {
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  context.deleteDatabase("deep1710.db")
  db=Room.databaseBuilder(context,StudyDatabase::class.java,"deep1710.db").build()
  r=Repository(context,db);r.initialize(true);oldPrefs=r.exportPreferences()
  r.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal)
  r.dao.clearTasks();r.dao.clearCourses();r.dao.clearAvailability()
  r.dao.putAvailability((1..7).map{StudyAvailability("deep-$it",it,480,1320)})
  r.saveProgram(StudyProgram(startDate=day.toString(),initialMinutes=30,ceilingMinutes=180),false)
  r.saveNode(r.dao.nodes().first{it.id=="cs-118"}.copy(prerequisites=""));Unit
 }
 @After fun finish()=runBlocking {r.restorePreferences(oldPrefs);db.close();context.deleteDatabase("deep1710.db");Unit}
 private fun receipt(name:String,value:Any){File(context.getExternalFilesDir(null),"deep1710-$name.json").writeText(r.gson.toJson(value))}
 private fun paper(tag:String="one",multi:Boolean=false)=(0..4).map{i->QuizQuestion("$tag-$i","当前计网概念$i",listOf("正确概念","干扰概念甲","干扰概念乙","干扰概念丙"),if(multi)listOf(0,1) else listOf(0),"以当前计网定义核对。",coversCurrent=true)}
 private suspend fun task(id:String="probe",date:LocalDate=day):LearningTask {
  val t=LearningTask(id,"cs-118",date.toString(),"审计小步",30)
  r.dao.putTasks(listOf(t));return t
 }
 @Test fun staleDraftMustNotBypassChangedMaterial()=runBlocking {
  val t=task();val q=paper();r.bindTaskQuiz(t.id,q,objective="计网当前定义")
  r.putRecord("quiz-draft:${t.id}",QuizDraft(List(5){1},0,4,true,q))
  // 原前提：只改 locator 就当作材料失效。D08 起普通页码不进入范围指纹，那条夹具不再代表范围变化。
  // 保留的行为：小节序号变化时查看为过期，提交不得新增成绩。同节只翻页仍可作答。
  val samePage=r.snapshot().progress(t.nodeId).copy(locator="同节只翻了一页")
  r.putRecord("book-progress:${t.nodeId}",samePage)
  assertEquals(5,taskQuiz(r.snapshot(),t).questions.size)
  r.putRecord("book-progress:${t.nodeId}",samePage.copy(sectionIndex=1,locatorSection=1))
  val view=taskQuiz(r.snapshot(),t);val result=runCatching{r.saveQuiz(t.id,List(5){listOf(0)},0)}
  receipt("stale-submit",mapOf("view" to view,"accepted" to result.isSuccess,"attempts" to r.dao.attempts()))
  assertTrue(view.stale);assertTrue("材料不匹配时，提交层也必须拒绝旧草稿",result.isFailure);assertTrue(r.dao.attempts().isEmpty());Unit
 }
 @Test fun continuationMustRetainTheSamePaperAndDraft()=runBlocking {
  val t=task();val q=paper();r.bindTaskQuiz(t.id,q,objective="原任务计网定义")
  r.putRecord("quiz-draft:${t.id}",QuizDraft(listOf(1,0,0,0,0),-1,1,true,q))
  r.enqueueContinuation(t,day.plusDays(1));r.allocateContinuations(day.plusDays(1),maxItems=1)
  val s=r.snapshot();val child=s.tasks.single{s.identity(it).parentId==t.id}
  val view=taskQuiz(s,child)
  receipt("carry-paper",mapOf("originalPaper" to taskQuiz(s,t),"child" to child,"childDraft" to s.record<QuizDraft>("quiz-draft:${child.id}"),"childPaper" to view))
  assertEquals("顺延应接着原来的五题，不只复制一份打不开的草稿",q,view.questions);Unit
 }
 @Test fun nextSectionMustNotSilentlyRebindOldExerciseCursor()=runBlocking {
  val node=r.dao.nodes().first{it.id=="cs-118"}
  val old=BookProgress(node.id,locator="1.1末尾",nextExercise="21",sectionIndex=0,locatorSection=0)
  val advanced=old.commitSection(0,true,OwnedBooks.sectionCount(node.id))
  r.putRecord("book-progress:${node.id}",advanced)
  val material=StudyMaterials.assignment(node,30,2,advanced)
  receipt("section-cursor",mapOf("old" to old,"advanced" to advanced,"nextMaterial" to material,"sections" to OwnedBooks.sections(node.id)))
  assertEquals(1,advanced.sectionIndex)
  assertTrue("旧小节的题号、定位不能原封不动被标记成新小节进度；新题号须按实际练习集合核准",advanced.nextExercise!=old.nextExercise || advanced.locatorSection!=advanced.sectionIndex || advanced.locator!=old.locator);Unit
 }
 @Test fun nextSectionMustNotPretendOldLocatorBelongsToIt()=runBlocking {
  val old=BookProgress("cs-118",locator="1.1最后一页",nextExercise="21",sectionIndex=0,locatorSection=0)
  val advanced=old.commitSection(0,true,OwnedBooks.sectionCount(old.nodeId))
  receipt("section-locator",mapOf("old" to old,"advanced" to advanced))
  assertTrue("旧小节书签应归档或清空，不能直接标成新小节书签",advanced.locator.isBlank() || advanced.locatorSection!=advanced.sectionIndex);Unit
 }
 @Test fun completionKeepsPreviousResultsAvailablePositiveControl()=runBlocking {
  val t=task();val q=paper();r.bindTaskQuiz(t.id,q,objective="计网定义");r.saveQuiz(t.id,q.map{it.answers},0)
  r.complete(t,100,0,"已做小测","基础","记录")
  val s=r.snapshot();receipt("complete-no-material-change",mapOf("paper" to taskQuiz(s,t),"attempts" to s.attempts,"task" to s.tasks.single()))
  assertEquals(5,taskQuiz(s,t).questions.size);assertEquals(2,s.attempts.size);Unit
 }
 @Test fun paperCompletionMustKeepResultsReachableAfterUpdatingBookmark()=runBlocking {
  val t=task();val q=paper();r.bindTaskQuiz(t.id,q,objective="当前小节");r.saveQuiz(t.id,q.map{it.answers},0)
  r.complete(t,100,0,"完成小测","基础","笔记",BookProgress(t.nodeId,locator="本次实际做到第10页",nextExercise="4"))
  val s=r.snapshot();val view=taskQuiz(s,t)
  receipt("complete-changed-bookmark",mapOf("paper" to view,"savedResultCount" to s.attempts.count{r.quizResult(it)!=null},"progress" to s.progress(t.nodeId)))
  assertEquals("完成时更新实际书签后，仍应能从任务入口查看已提交试卷",5,view.questions.size);Unit
 }
 @Test fun editingBookmarkMustNotLoseAnUntouchedFutureTaskPaper()=runBlocking {
  val t=task(date=day.plusDays(1));val q=paper();r.bindTaskQuiz(t.id,q,objective="次日同一小节")
  val before=r.snapshot().progress(t.nodeId);r.putRecord("book-progress:${t.nodeId}",before.copy(locator="同节翻到下一页"))
  receipt("future-bookmark-paper",mapOf("task" to t,"view" to taskQuiz(r.snapshot(),t)))
  assertEquals("仅更新同节页码不能让已经配好的未来任务试卷失效",5,taskQuiz(r.snapshot(),t).questions.size);Unit
 }
 @Test fun duplicateQuizIdsShouldBeRejectedAtBinding()=runBlocking {
  val t=task();val q=paper().map{it.copy(id="duplicated-id")}
  val bind=runCatching{r.bindTaskQuiz(t.id,q,objective="当前任务")}
  val submit=runCatching{r.saveQuiz(t.id,List(5){listOf(0)},0)}
  receipt("duplicate-question-id",mapOf("bindingAccepted" to bind.isSuccess,"submitAccepted" to submit.isSuccess,"submitError" to submit.exceptionOrNull()?.message))
  assertTrue("不能接收一份直到提交时才发现无法保存的试卷",bind.isFailure);Unit
 }
 @Test fun freshPlanQuizCoverageIsMeasuredWithoutFallback()=runBlocking {
  r.planFoundation(day,day.atStartOfDay());val s=r.snapshot()
  val ready=s.tasks.filter{taskQuiz(s,it).questions.size==5}
  val uncovered=s.tasks.filter{taskQuiz(s,it).questions.isEmpty()}
  receipt("quiz-coverage",mapOf("taskCount" to s.tasks.size,"availablePapers" to ready.size,"uncovered" to uncovered.size,"bindingRecords" to s.versions.count{it.id.startsWith("task-quiz:")},"firstTasks" to s.tasks.take(4)))
  assertTrue(s.tasks.isNotEmpty())
  ready.forEach { task ->
    val paper=taskQuiz(s,task)
    assertEquals(5,paper.questions.map{it.id}.distinct().size)
    assertTrue(paper.questions.all{it.coversCurrent==true})
  }
  uncovered.forEach { assertTrue(taskQuiz(s,it).message.contains("还没有定制小测") || taskQuiz(s,it).stale) }
  // 原前提：空计划可用卷必须为 0。真实接入后不能再靠全程 0 卷维持这条断言。
  // 保留的负对照：确实没有合格卷的任务不得回退通用题。
  val alien=LearningTask("no-paper-probe","cs-118",day.toString(),"无卷对照",30,customSource="单元：not-in-catalog\n轮次：基础")
  r.dao.putTasks(listOf(alien))
  val alienView=taskQuiz(r.snapshot(),alien)
  assertTrue(alienView.questions.isEmpty());assertTrue(alienView.message.contains("还没有定制小测"));Unit
 }
 @Test fun fullBackupAndInternalSafetyAreReadablePositiveControl()=runBlocking {
  val t=task();val q=paper();r.bindTaskQuiz(t.id,q,objective="备份当前任务");r.saveQuiz(t.id,q.map{it.answers},0)
  val manager=BackupManager(r);val file=File(context.cacheDir,"deep1710-backup.zip")
  manager.export(Uri.fromFile(file),false)
  val first=manager.preview(Uri.fromFile(file));manager.restore(first)
  val safety=context.filesDir.listFiles()!!.filter{it.name.startsWith("before-restore-") && it.extension=="zip"}.maxBy{it.lastModified()}
  val preview=manager.preview(Uri.fromFile(safety))
  receipt("safety-roundtrip",mapOf("tasks" to r.dao.tasks().size,"attempts" to r.dao.attempts().size,"safetyReadable" to true,"safetyTasks" to preview.bundle.data.tasks.size))
  assertEquals(1,preview.bundle.data.tasks.size);assertEquals(1,r.dao.attempts().size);manager.discard(preview);Unit
 }
 @Test fun notedForecastAfterCutoffStaysStoredWithoutEnteringCurrentPlanPositiveControl()=runBlocking {
  val t=task(date=LocalDate.parse("2027-04-02")).copy(note="应保留的实际笔记")
  r.dao.putTasks(listOf(t));r.putRecord("task-identity:${t.id}",TaskIdentity("horizon"))
  val hidden=!r.snapshot().shownInCurrentPlan(t)
  r.rollOverdue(LocalDate.parse("2027-04-03").atTime(9,0))
  val s=r.snapshot();receipt("hidden-cutoff",mapOf("hidden" to hidden,"storedTask" to s.tasks.single(),"pending" to s.pendingWork()))
  assertTrue(hidden);assertEquals(t,s.tasks.single());assertTrue(s.pendingWork().isEmpty())
  r.putRecord("task-identity:${t.id}",TaskIdentity("manual"));assertTrue(r.snapshot().shownInCurrentPlan(t));Unit
 }
}
