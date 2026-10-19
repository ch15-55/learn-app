package cn.yanxu.study

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/** Assertions express promised behavior; failing expectations are retained. */
class Acceptance1717ContractTest {
 private val context=ApplicationProvider.getApplicationContext<Context>()
 private val gson=Gson()
 private val day=LocalDate.of(2026,10,19)
 private val node=SyllabusNode("cs-118","cs","p","网络时延","计网", "","理解时延","例题1",1,"王道计网","区别发送和传播",1)
 private fun task(id:String="t",date:String=day.toString(),status:String="未开始")=LearningTask(id,node.id,date,"测试任务",15,status=status,customSource="书籍：王道计网\n章节：1.2 网络时延\n版本：测试版")
 private fun version(id:String,value:Any)=StudyPlanVersion(id,0,0,gson.toJson(value))
 private fun snap(tasks:List<LearningTask> = listOf(task()),attempts:List<PracticeAttempt> = emptyList(),versions:List<StudyPlanVersion> = emptyList(),wrong:List<WrongQuestion> = emptyList())=StudySnapshot(profiles=listOf(UserProfile(semesterStart="2026-09-07")),nodes=listOf(node),tasks=tasks,attempts=attempts,versions=versions,wrong=wrong)
 private fun attempt(id:String,date:String=day.toString(),mode:String="基础",accuracy:Int=100)=PracticeAttempt(id,"t",node.id,date,accuracy,0,mode)
 private fun wrong(id:String,taskId:String="t",reason:String="wrong-key")=WrongQuestion(id,taskId,node.id,null,"条件混淆",reason,"订正内容",day.toString())
 private fun receipt(name:String,value:Any){File(context.getExternalFilesDir(null),"accept1717-$name.json").writeText(gson.toJson(value))}
 @Before fun isolated(){Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))}

 @Test fun F03_dailyLineSeparatesPendingDeferredAndExtra(){
  val s=snap(listOf(task("a",status="已完成"),task("b"),task("old",status="已延期"))).copy(sessions=listOf(LearningSession("s","extra",day.toString(),1200,0)))
  val d=s.dailyLine(day.toString());receipt("daily-line",d)
  assertEquals(2,d.total);assertEquals(1,d.completed);assertEquals(1,d.pending);assertEquals(20L,d.extraMinutes);assertFalse(d.reached)
  assertFalse(s.dailyLine("2099-01-01").reached)
 }
 @Test fun C07_finishedDayCountsOnlyTodaysPractice(){
  val s=snap(listOf(task(status="已完成")),listOf(attempt("past",day.minusDays(1).toString()),attempt("today")))
  val d=s.dayDoneSummary(day.toString());receipt("day-summary",d)
  assertTrue(d.line.reached);assertEquals("收工不能把昨天作答算成今天练习",1,d.practiceCount)
 }
 @Test fun C01_quickStepNeverExceedsActualAvailabilityEnd(){
  val s=snap().copy(availability=listOf(StudyAvailability("a",1,480,490)),courses=listOf(CourseSchedule("c","下一节课",1,600,660)))
  val q=s.quick15(LocalDateTime.of(day,java.time.LocalTime.of(8,8)));receipt("quick-window-end",q)
  assertTrue("窗口只剩2分钟，不能因下一节课较远而提供任务",q.task==null)
 }
 @Test fun C01_quickStepPreservesBeforeClassBuffer(){
  val s=snap().copy(availability=listOf(StudyAvailability("a",1,480,720)),courses=listOf(CourseSchedule("c","课程",1,570,630)))
  val now=LocalDateTime.of(day,java.time.LocalTime.of(9,0));val q=s.quick15(now);receipt("quick-class-buffer",q)
  assertTrue(q.task==null || 540+q.minutes<=570-Planner.COURSE_BUFFER)
 }
 @Test fun F07_sameTaskMultipleWrongRecordsRemainSearchable(){
  val s=snap(wrong=listOf(wrong("one"),wrong("two")))
  val hits=s.searchAll("wrong-key").filter{it.kind=="错题"};receipt("search-identity",hits)
  assertEquals("同任务同错因的两道题不能被搜索去重吞掉",setOf("one","two"),hits.map{it.wrongId}.toSet())
 }
 @Test fun C05_reminderUsesOneRelevantOldRecord(){
  val s=snap(wrong=listOf(wrong("own"),wrong("old","old-task")))
  assertEquals("old",s.mistakeReminder(task())?.id)
  assertNull(s.copy(wrong=listOf(wrong("own"))).mistakeReminder(task()))
 }
 @Test fun C18_paperPracticeCountsAsPracticeButNotObjectiveMastery(){
  val batch=PaperResultBatch("b","t",node.id,day.toString(),"王道计网","1.2",listOf(PaperResultEntry(1,"错")))
  val s=snap(versions=listOf(version("paper-results:t",listOf(batch))))
  val rows=s.milestoneNodes();receipt("paper-milestone",rows)
  assertTrue("真实纸书练过记录应可在里程碑看到",rows.any{it.nodeId==node.id && it.practiced})
  assertFalse(rows.any{it.verified})
 }
 @Test fun C51_shelfNeverCountsSelfReportAsObjectiveVerification(){
  val s=snap(attempts=listOf(attempt("self",mode="基础")))
  val books=s.shelfBooks();receipt("shelf-self-report",books)
  assertEquals(1,books.sumOf{it.practiceCount})
  assertEquals("自评练习不能计入客观验证数",0,books.sumOf{it.verifiedCount})
 }
 @Test fun C45_evidenceKeepsActualModeAndIndependence(){
  val attempts=listOf(attempt("self"),attempt("obj",mode="知识点小测"),attempt("hint",mode="应用小测").copy(independence=1))
  val rows=snap(attempts=attempts).objectiveEvidence(node.id);receipt("objective-evidence",rows)
  assertEquals(3,rows.size);assertEquals(2,rows.count{it.objective});assertEquals(1,rows.count{it.independence==1})
 }
 @Test fun C20_oldWrongDoesNotBorrowAnotherBookEditionPage(){
  val s=snap(versions=listOf(version("book-progress:${node.id}",BookProgress(node.id,book="另一版本教材",edition="版本乙",locator="乙版99页"))))
  val link=s.materialForWrong(wrong("old"));receipt("material-edition",link)
  assertFalse("旧题来源不能混入另一书版的当前页码",link.locator.contains("乙版99页"))
 }
 @Test fun C58_todayBooksDeduplicatesWithoutAdvancingAnything(){
  val s=snap(listOf(task("a"),task("b"),task("old",status="已延期")))
  val books=s.todayBooks(day.toString());receipt("today-books",books)
  assertEquals(1,books.size);assertEquals(setOf("a","b"),books.single().taskIds.toSet());assertEquals(1,books.single().locations.size)
  assertTrue(s.tasks.none{it.finished()})
 }
 @Test fun C57_savedRuleReevaluatesStatusAndEmptyScope(){
  val s=snap(wrong=listOf(wrong("w")))
  assertEquals(1,s.filterWrongQuestions("cs","unresolved","条件混淆",day.toString()).size)
  assertTrue(s.copy(wrong=s.wrong.map{it.copy(resolved=true)}).filterWrongQuestions("cs","unresolved","条件混淆",day.toString()).isEmpty())
  assertTrue(s.filterWrongQuestions("math","unresolved","all",day.toString()).isEmpty())
 }
 @Test fun C40_questionCardExcludesUnrelatedNotesAndAnswers(){
  val w=wrong("w",reason="我的疑问")
  val text=snap(tasks=listOf(task().copy(note="私人笔记不能分享")),wrong=listOf(w)).questionCardText(w)
  receipt("question-card",text);assertTrue(text.contains("我的疑问"));assertFalse(text.contains("私人笔记不能分享"));assertFalse(text.contains("订正内容"))
 }
 @Test fun C41_cacheCleanupPreservesUnknownAndActiveRestoreFiles(){
  val root=File(context.cacheDir,"independent1717-${UUID.randomUUID()}").apply{mkdirs()}
  try {
   val active=File(root,"restore-current/data.json").apply{parentFile!!.mkdirs();writeText("synthetic in-progress restore")}
   val unknown=File(root,"unknown-owned-file").apply{writeText("not classified as rebuildable")}
   val count=StorageAudit.clearCache(root)
   receipt("cache-cleanup",mapOf("reportedBytes" to count,"activeRestoreSurvived" to active.exists(),"unknownSurvived" to unknown.exists()))
   assertTrue("不能删除活跃恢复暂存",active.exists());assertTrue("未知文件不能默认为可重建",unknown.exists())
  } finally {root.deleteRecursively()}
 }
 @Test fun C61_basicToolsCorrectAndInvalidInputRejected(){
  assertEquals("7",StudyCalculator.format(StudyCalculator.evaluate("1+2*3")))
  assertEquals("FF",StudyCalculator.convertBase("255",10,16).uppercase())
  assertTrue(runCatching{StudyCalculator.evaluate("1/0")}.isFailure)
  assertTrue(runCatching{StudyCalculator.convertBase("2",2,10)}.isFailure)
 }
 @Test fun C53_faultReportDoesNotExposePrivateTextFromFailureMessage(){
  val report=FaultReport.build("1.7.17",26,"emulator","synthetic",33,snap(),mapOf("theme" to "light"),FaultEntry("保存失败：私人笔记样例","保存失败","2026-10-19"),"保存失败","")
  receipt("fault-report",report)
  assertFalse("默认错误摘要也需要脱敏或明确筛除私人内容",report.contains("私人笔记样例"))
 }
 @Test fun newRecordsRoundTripViaRealBackupAndReadOnlyInspection()=runBlocking {
  val name="independent1717-${UUID.randomUUID()}.db"
  val db=Room.databaseBuilder(context,StudyDatabase::class.java,name).build()
  val r=Repository(context,db);val files=mutableListOf<File>()
  try {
   r.initialize(false)
   val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true),s.goal)
   r.putRecord("concept-card:a",ConceptCard("a","已备份卡片","解释"))
   r.putRecord("home-shortcuts",HomeShortcutConfig(listOf("search","books")))
   r.putRecord("saved-review-filters",listOf(SavedReviewFilter("f","我的筛选","cs","unresolved","all")))
   val taskId="backup1717";r.dao.putTasks(listOf(LearningTask(taskId,"cs-118",LocalDate.now().toString(),"备份合成任务",15)))
   r.putRecord("difficulty:$taskId",DifficultyFeedback(taskId,LocalDate.now().toString(),"刚好",12,80))
   r.putRecord("paper-results:$taskId",listOf(PaperResultBatch("b",taskId,"cs-118",LocalDate.now().toString(),"王道计网","1.2",listOf(PaperResultEntry(2,"错")))))
   r.putRecord("break-settings",BreakSettings(true,25));r.putRecord("break-snooze:$taskId",BreakSnooze(taskId,2100))
   r.putRecord("motivation-preferences",MotivationPreferences("ROAST","ENCOURAGEMENT","ROAST"))
   r.putRecord("mainline-bookmark",MainlineBookmark(taskId,"cs-118","备份合成任务","1.2","王道计网"))
   r.putRecord("stuck-help:$taskId",StuckHelp("概念不清"))
   val image=File(r.evidenceDir,"backup1717-${UUID.randomUUID()}.jpg").apply{writeBytes(byteArrayOf(1,2,3,4))};files+=image
   r.dao.putImages(listOf(EvidenceImage("backup-image1717",taskId,image.name,System.currentTimeMillis(),"合成附件")))
   val out=File(context.cacheDir,"audit1717-${UUID.randomUUID()}.zip");files+=out
   val b=BackupManager(r);b.export(Uri.fromFile(out))
   val before=r.gson.toJson(r.snapshot());val check=b.inspect(Uri.fromFile(out));assertEquals(before,r.gson.toJson(r.snapshot()))
   val missing=File(context.cacheDir,"audit1717-missing-${UUID.randomUUID()}.zip");files+=missing
   java.util.zip.ZipFile(out).use{input->java.util.zip.ZipOutputStream(missing.outputStream()).use{output->input.entries().asSequence().filter{!it.name.startsWith("evidence/")}.forEach{entry->output.putNextEntry(java.util.zip.ZipEntry(entry.name));input.getInputStream(entry).use{it.copyTo(output)};output.closeEntry()}}}
   val damaged=runCatching{b.inspect(Uri.fromFile(missing))}
   assertTrue("缺失附件不得宣称完整可恢复",damaged.isFailure || damaged.getOrNull()?.checksumVerified==false || damaged.getOrNull()?.missingAttachments?.isNotEmpty()==true)
   assertEquals(before,r.gson.toJson(r.snapshot()))
   r.dao.deleteVersion("concept-card:a");r.dao.deleteVersion("home-shortcuts");r.dao.deleteVersion("saved-review-filters")
   listOf("difficulty:$taskId","paper-results:$taskId","break-settings","break-snooze:$taskId","motivation-preferences","mainline-bookmark","stuck-help:$taskId").forEach{r.dao.deleteVersion(it)}
   val preview=b.preview(Uri.fromFile(out));try{b.restore(preview)}finally{b.discard(preview)}
   val restored=r.snapshot();assertEquals("已备份卡片",restored.conceptCards().single().title)
   assertEquals(listOf("search","books"),restored.homeShortcuts().ids);assertEquals("我的筛选",restored.savedReviewFilters().single().name)
   assertEquals("刚好",restored.difficultyFeedback(taskId)?.level);assertEquals("错",restored.paperBatches(taskId).single().entries.single().outcome)
   assertEquals(25,restored.breakSettings().intervalMinutes);assertEquals(2100L,restored.breakSnooze(taskId)?.remindAtSeconds)
   assertEquals("ROAST",restored.motivationPreferences().finish);assertEquals(taskId,restored.mainline()?.taskId);assertEquals("概念不清",restored.stuckHelp(taskId)?.kind)
   val bad=File(context.cacheDir,"audit1717-bad-${UUID.randomUUID()}.zip").apply{writeText("invalid backup")};files+=bad
   val stable=r.gson.toJson(r.snapshot());assertTrue(runCatching{b.inspect(Uri.fromFile(bad))}.isFailure);assertEquals(stable,r.gson.toJson(r.snapshot()))
   receipt("backup-roundtrip",mapOf("inspection" to check,"bytes" to out.length(),"cards" to restored.conceptCards(),"shortcuts" to restored.homeShortcuts()))
  } finally {db.close();context.deleteDatabase(name);files.forEach{it.delete()}}
 }
}
