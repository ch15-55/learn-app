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
}
