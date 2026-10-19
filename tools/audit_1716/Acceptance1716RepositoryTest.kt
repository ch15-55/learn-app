package cn.yanxu.study

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate
import java.util.UUID

class Acceptance1716RepositoryTest {
 private val context=ApplicationProvider.getApplicationContext<Context>()
 private lateinit var db:StudyDatabase
 private lateinit var r:Repository
 private lateinit var databaseName:String
 private val day=LocalDate.now()
 private val files=mutableListOf<File>()
 @Before fun setup()=runBlocking {
  Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
  databaseName="independent1716-${UUID.randomUUID()}.db"
  db=Room.databaseBuilder(context,StudyDatabase::class.java,databaseName).build()
  r=Repository(context,db);r.initialize(false)
  val s=r.snapshot();r.saveProfile(s.profile.copy(onboarded=true,startDate=day.toString()),s.goal)
  r.dao.putNodes(listOf(r.dao.nodes().first{it.id=="cs-118"}.copy(prerequisites="")));Unit
 }
 @After fun finish(){if(::db.isInitialized){db.close();context.deleteDatabase(databaseName)};files.forEach{it.delete()}}
 private fun receipt(name:String,value:Any){File(context.getExternalFilesDir(null),"accept1716-$name.json").writeText(r.gson.toJson(value))}
 private fun task(id:String,kind:String="基础")=LearningTask(id,"cs-118",day.toString(),id,25,kind)
 private fun paper(tag:String,applied:Boolean=false)=(0..4).map{QuizQuestion("$tag-$it","当前知识$tag-$it",listOf("正确","错误甲","错误乙","错误丙"),listOf(0),"本题解析",applied=applied,coversCurrent=true)}
 @Test fun latestCompletionCanBeUndoneDespiteEarlierSameDayLearning()=runBlocking {
  val a=task("earlier1716");val b=task("latest1716","复习")
  r.dao.putTasks(listOf(a,b));r.complete(a,80,0,"先做过第一步","基础","第一步")
  val before=r.snapshot();r.complete(b,60,0,"后来做的第二步","基础","第二步")
  val outcome=runCatching{r.undoCompletion(b.id,"撤销最近误记")};val s=r.snapshot()
  receipt("latest-undo",mapOf("accepted" to outcome.isSuccess,"error" to outcome.exceptionOrNull()?.message,"beforeAttempts" to before.attempts,"afterAttempts" to s.attempts,"tasks" to s.tasks))
  assertTrue("已有更早的同日学习，不应阻止撤销最近一次完成",outcome.isSuccess)
  assertTrue(s.tasks.first{it.id==a.id}.finished());assertFalse(s.tasks.first{it.id==b.id}.finished());Unit
 }
 @Test fun latestCompletionCanBeCorrectedDespiteEarlierSameDayLearning()=runBlocking {
  val a=task("earlier-correct1716");val b=task("latest-correct1716","复习")
  r.dao.putTasks(listOf(a,b));r.complete(a,80,0,"第一步","基础","");r.complete(b,40,1,"第二步","基础","")
  val outcome=runCatching{r.correctCompletion(b.id,80,0,"基础","更正最近一次")}
  receipt("latest-correction",mapOf("accepted" to outcome.isSuccess,"error" to outcome.exceptionOrNull()?.message,"attempts" to r.dao.attempts()))
  assertTrue("更早的记录应当作为重算起点，而非被误判为后续记录",outcome.isSuccess);Unit
 }
 @Test fun laterActualCompletionStillBlocksUndoOfEarlierOne()=runBlocking {
  val a=task("protected-earlier1716");val b=task("protected-later1716","复习")
  r.dao.putTasks(listOf(a,b));r.complete(a,80,0,"第一步","基础","");r.complete(b,80,0,"第二步","基础","")
  val before=r.gson.toJson(r.snapshot());val outcome=runCatching{r.undoCompletion(a.id,"不能抹去后面的学习")}
  assertTrue(outcome.isFailure);assertEquals(before,r.gson.toJson(r.snapshot()));Unit
 }
 @Test fun lowApplicationScoreAndHighSelfScoreStaySeparate()=runBlocking {
  val t=task("app-score1716");r.dao.putTasks(listOf(t));val q=paper("application",true)
  r.bindTaskQuiz(t.id,q,objective="当前应用题")
  val result=r.saveQuiz(t.id,List(5){listOf(if(it==0)0 else 1)},0);assertEquals(20,result.accuracy)
  r.complete(t,100,0,"","基础","手填高分")
  val mastery=r.snapshot().mastery.first{it.nodeId==t.nodeId}
  receipt("application-evidence",mapOf("quiz" to result,"mastery" to mastery))
  assertFalse(mastery.state in 3..4);assertFalse(mastery.basis.contains("客观应用题"));Unit
 }
 @Test fun replacementPaperWithSameIdsRejectsOriginalIdentity()=runBlocking {
  val t=task("paper-swap1716");r.dao.putTasks(listOf(t));val q=paper("same-id")
  r.bindTaskQuiz(t.id,q,objective="原卷",assessmentId="A")
  val fp=quizScopeFingerprint(t,r.snapshot().progress(t.nodeId));val seal=quizPaperSeal("A",q)
  val changed=q.map{it.copy(prompt="另一道题"+it.prompt,answers=listOf(1))}
  r.bindTaskQuiz(t.id,changed,objective="新卷",assessmentId="B")
  val outcome=runCatching{r.saveQuiz(t.id,q.map{it.answers},0,q.map{it.id},fp,"A",seal)}
  assertTrue(outcome.isFailure);assertTrue(r.dao.attempts().isEmpty());Unit
 }
  @Test fun heldBackupCanActuallyBeRepublishedAndThenRestored()=runBlocking {
  val t=task("held-backup1716");r.dao.putTasks(listOf(t));r.complete(t,80,0,"纸上记录","基础","原笔记")
  val dest=File(context.filesDir,"exports/held-probe1716-${UUID.randomUUID()}.zip").also{it.parentFile!!.mkdirs();it.writeText("previous")};files+=dest
  val before=File(context.filesDir,"exports").listFiles().orEmpty().map{it.name}.toSet()
  val uri=FileProvider.getUriForFile(context,"${context.packageName}.files",dest)
  assertTrue(runCatching{BackupManager(r).export(uri)}.isFailure);assertEquals("previous",dest.readText())
  val held=File(context.filesDir,"exports").listFiles().orEmpty().first{isHeldExport(it) && it.name !in before};files+=held
  assertNull(r.snapshot().record<Long>("last-external-backup"))
  val empty=File(context.filesDir,"exports/republish1716-${UUID.randomUUID()}.zip").also{it.writeBytes(byteArrayOf())};files+=empty
  val manager=BackupManager(r);manager.republishHeld(FileProvider.getUriForFile(context,"${context.packageName}.files",empty),held)
  assertFalse(held.exists());assertNotNull(r.snapshot().record<Long>("last-external-backup"))
  val preview=manager.preview(Uri.fromFile(empty))
  try{
    assertTrue(preview.bundle.data.tasks.first{it.id==t.id}.finished())
    r.dao.putTasks(listOf(r.dao.tasks().first{it.id==t.id}.copy(status="未开始",note="导出后的变更")))
    manager.restore(preview)
    val restored=r.snapshot().tasks.first{it.id==t.id}
    assertTrue(restored.finished());assertEquals("原笔记",restored.note)
  }finally{manager.discard(preview)}
  receipt("held-republish",mapOf("externalBytes" to empty.length(),"heldRemoved" to !held.exists(),"externalTimestamp" to r.snapshot().record<Long>("last-external-backup")));Unit
 }
 @Test fun sameDayThreeCompletionsUndoChain()=runBlocking {
   val a=task("three-earlier");val b=task("three-middle","复习");val c=task("three-latest","复习")
   r.dao.putTasks(listOf(a,b,c));r.complete(a,80,0,"第一步","基础","");r.complete(b,70,0,"第二步","基础","");r.complete(c,60,0,"第三步","基础","")
   assertTrue(runCatching{r.undoCompletion(c.id,"撤销最近一次")}.isSuccess)
   val s1=r.snapshot()
   assertTrue(s1.tasks.first{it.id==a.id}.finished());assertTrue(s1.tasks.first{it.id==b.id}.finished());assertFalse(s1.tasks.first{it.id==c.id}.finished())
   assertEquals(2,s1.attempts.count{it.taskId==a.id || it.taskId==b.id});assertEquals(0,s1.attempts.count{it.taskId==c.id})
   assertTrue(runCatching{r.undoCompletion(b.id,"再撤销回到第一步完成后的状态")}.isSuccess)
   val s2=r.snapshot()
   assertTrue(s2.tasks.first{it.id==a.id}.finished());assertFalse(s2.tasks.first{it.id==b.id}.finished());assertFalse(s2.tasks.first{it.id==c.id}.finished())
   assertEquals(1,s2.attempts.count{it.taskId==a.id});assertEquals(0,s2.attempts.count{it.taskId==b.id || it.taskId==c.id})
   assertTrue(runCatching{r.undoCompletion(c.id,"已经撤销过的完成不能再撤")}.isFailure)
 }
 @Test fun crossDaySameDayOrdering()=runBlocking {
   val today=day.toString();val yesterday=day.minusDays(1).toString();val tomorrow=day.plusDays(1).toString()
   val a=task("xd-a");val b=task("xd-b");val d=task("xd-d");val e=LearningTask("xd-e","cs-118",day.toString(),"xd-e",25)
   r.dao.putTasks(listOf(a,b,d,e))
   val intervals=r.snapshot().profile.reviewIntervals.split(',').map{it.trim().toInt()}
   fun attempt(id:String,taskId:String,date:String)=PracticeAttempt(id,taskId,"cs-118",date,60,0,"基础","")
   fun seal(taskId:String,attemptId:String,date:String,prior:List<String>){
     r.putRecord("completion-undo:$taskId",CompletionUndo(taskId,"cs-118",attemptId,date,"未开始","","",null,null,null,null,null,null,null,false,false,prior))
     val s=r.snapshot();val expected=Planner.review(null,"cs-118",LocalDate.parse(date),60,0,intervals,"基础",s.attempts)
     r.dao.putMastery(listOf(expected.mastery));r.dao.putReviews(listOf(expected.review))
   }
   r.dao.putAttempts(listOf(attempt("p-a",a.id,yesterday),attempt("p-b",b.id,today)))
   seal(b.id,"p-b",today,listOf("p-a"))
   assertTrue(runCatching{r.undoCompletion(b.id,"昨日同节点记录是原态，不阻挡撤销今天的完成"}).isSuccess)
   assertFalse(r.snapshot().tasks.first{it.id==b.id}.finished())
   r.dao.putAttempts(listOf(attempt("p-d",d.id,today),attempt("p-e",e.id,tomorrow)))
   seal(d.id,"p-d",today,emptyList())
   assertTrue(runCatching{r.undoCompletion(d.id,"更晚日期的同节点记录应当挡住撤销"}).isFailure)
   assertTrue(r.snapshot().tasks.first{it.id==d.id}.finished())
 }
 @Test fun sameDayQuizAttemptDoesNotBlockUndo()=runBlocking {
   val a=task("qz-a");val b=task("qz-b","复习")
   r.dao.putTasks(listOf(a,b));r.complete(a,80,0,"","基础","");r.complete(b,60,0,"","基础","")
   r.dao.putAttempts(listOf(PracticeAttempt("qz-later","qz-b","cs-118",day.toString(),90,1,"知识点小测","")))
   assertTrue(runCatching{r.undoCompletion(b.id,"同日的小测不是完成记录"}).isSuccess)
   assertFalse(r.snapshot().tasks.first{it.id==b.id}.finished());assertTrue(r.snapshot().tasks.first{it.id==a.id}.finished())
 }
 @Test fun correctTwiceThenUndoRestoresBaseline()=runBlocking {
   val b=task("ct-b","复习");r.dao.putTasks(listOf(b));r.complete(b,40,0,"","基础","")
   val before=r.snapshot()
   assertTrue(runCatching{r.correctCompletion(b.id,80,0,"基础","第一次更正")}.isSuccess)
   assertTrue(runCatching{r.correctCompletion(b.id,60,1,"计算题","第二次更正")}.isSuccess)
   assertTrue(runCatching{r.undoCompletion(b.id,"撤销回到首次完成前的基线"}).isSuccess)
   val after=r.snapshot()
   assertFalse(after.tasks.first{it.id==b.id}.finished())
   assertEquals(0,after.attempts.count{it.taskId==b.id})
   assertEquals(before.mastery.find{it.nodeId=="cs-118"},after.mastery.find{it.nodeId=="cs-118"})
   assertEquals(before.reviews.find{it.nodeId=="cs-118"},after.reviews.find{it.nodeId=="cs-118"})
 }
 @Test fun laterBookmarkChangeBlocksUndo()=runBlocking {
   val b=task("bm-b");r.dao.putTasks(listOf(b))
   r.complete(b,80,0,"","基础","",BookProgress("cs-118",locator="新书签",nextExercise="3"))
   val before=r.gson.toJson(r.snapshot())
   r.putRecord("book-progress:cs-118",r.snapshot().progress("cs-118").copy(locator="后来改过的位置"))
   assertTrue(runCatching{r.undoCompletion(b.id,"书签在完成之后又变过"}).isFailure)
   assertEquals(before,r.gson.toJson(r.snapshot()))
 }
 @Test fun oldSnapshotWithoutPriorAttemptIdsStaysConservative()=runBlocking {
   val a=task("old-a");val b=task("old-b")
   r.dao.putTasks(listOf(a,b));r.complete(a,80,0,"","基础","");r.complete(b,60,0,"","基础","")
   val legacy=r.snapshot().record<CompletionUndo>("completion-undo:${b.id}")
   assertNotNull(legacy)
   // 旧快照没有 priorAttemptIds：同日较早的 a 不能被伪造为原态，保守阻挡，不丢数据、不放行
   r.putRecord("completion-undo:${b.id}",CompletionUndo(b.id,"cs-118",legacy!!.attemptId,legacy.completedOn,legacy.previousStatus,legacy.previousWaiver,legacy.previousNote,legacy.previousMastery,legacy.previousReview,legacy.previousProgress,legacy.writtenProgress,legacy.previousCursor,legacy.writtenCursor,legacy.previousVocabulary,legacy.writtenVocabulary,legacy.touchedCursor,legacy.touchedVocabulary))
   assertTrue(runCatching{r.undoCompletion(b.id,"旧快照按原规则保守处理"}).isFailure)
   assertTrue(r.snapshot().tasks.first{it.id==b.id}.finished())
 }
}
