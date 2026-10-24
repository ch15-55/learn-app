package cn.yanxu.study

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizQuestion
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

private data class Upgrade226Expected(val caseId:String,val data:StudySnapshot,val files:Map<String,String>,val format:Int=2)

/** Seed uses only 2.0.25 APIs, with no inline snapshot.record(), no table clears, and unique case identities. */
class Upgrade226ArchiveDeviceTest {
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private val caseId get()=InstrumentationRegistry.getArguments().getString("upgradeCase").orEmpty().also {
        require(it.matches(Regex("[A-Za-z0-9-]{2,60}"))){"explicit unique upgradeCase required"}
    }
    private val prefix get()="upgrade226:$caseId"
    private fun file()=File(app.filesDir,"upgrade226/$caseId.json")
    private fun hash(f:File)=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
    private fun keepVersion(id:String)=id=="upgrade226:large-undo" || id=="pdf-materials" || id.contains("upgrade226:") ||
        listOf("book-progress:","completion-undo:","task-note-draft:","quiz-draft:","quiz-retry:","task-quiz:").any { id.startsWith(it) }

    @Test fun seedWithoutClearingExistingArchive()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        require(!file().exists()){ "case already seeded; retain it and use a new case id" }
        val db=Room.databaseBuilder(app,StudyDatabase::class.java,"yanxu.db").build()
        val repo=Repository(app,db)
        try {
            val timer=app.getSharedPreferences("study-timer",0)
            if(timer.getString("task",null)!=null) {
                app.startService(Intent(app,cn.yanxu.study.ui.StudyTimerService::class.java).setAction("stop"))
                withTimeout(10000){while(timer.getString("task",null)!=null)delay(50)}
            }
            repo.initialize()
            val before=repo.snapshot()
            require(before.tasks.none {it.id.startsWith(prefix)}){"partial case exists; retain it and use a new case id"}
            if(!before.profile.onboarded)repo.saveProfile(before.profile.copy(onboarded=true),before.goal)
            val node=before.nodes.first { it.prerequisites.isBlank() }.id
            val day=LocalDate.now()
            val done=LearningTask("$prefix:done",node,day.toString(),"升级完成验证 $caseId",25,kind="$caseId-完成")
            val future=done.copy(id="$prefix:manual",date=day.plusDays(200).toString(),title="升级手动验证 $caseId",kind="$caseId-手动",status="学习中",note="保留已有手动记录")
            val quiz=future.copy(id="$prefix:quiz",kind="$caseId-测验")
            val draft=future.copy(id="$prefix:draft",kind="$caseId-草稿")
            repo.dao.putTasks(listOf(done,future,quiz,draft))
            listOf(done,future,quiz,draft).forEach {repo.putRecord("task-identity:${it.id}",TaskIdentity("manual"))}
            repo.complete(done,88,2,"设备合成验证","理解","升级前完成笔记",repo.snapshot().progress(node).copy(locator="升级合成定位 $caseId",nextExercise="2"))
            val questions=(1..5).map { i ->QuizQuestion("$prefix:q$i","升级合成题$i",listOf("一","二","三","四"),if(i==4)listOf(0,2)else listOf(1),"设备合成判分依据",coversCurrent=true) }
            repo.bindTaskQuiz(quiz.id,questions,objective="升级合成测验",assessmentId="$prefix:paper")
            repo.saveQuiz(quiz.id,questions.mapIndexed { i,q ->if(i==0)listOf(0)else q.answers },0)
            repo.saveQuizRetry(quiz.id,questions.first().id,questions.first().answers,false)
            repo.bindTaskQuiz(draft.id,questions,objective="升级草稿",assessmentId="$prefix:draft-paper")
            repo.putRecord("quiz-draft:${draft.id}",QuizDraft(listOf(1,0,0,0,0),1,2,true,questions))
            repo.putRecord("task-note-draft:${draft.id}","升级前未提交笔记")
            val photo=File(repo.evidenceDir,"upgrade226-$caseId.jpg")
            val bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888)
            photo.outputStream().use {bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)};bitmap.recycle()
            repo.dao.putImages(listOf(EvidenceImage("$prefix:image",done.id,photo.name,System.currentTimeMillis(),"合成验证照片")))
            val sourcePdf=File(app.cacheDir,"upgrade226-$caseId.pdf")
            val document=PdfDocument()
            val page=document.startPage(PdfDocument.PageInfo.Builder(160,200,1).create())
            page.canvas.drawText("Upgrade $caseId",10f,30f,Paint())
            document.finishPage(page)
            sourcePdf.outputStream().use {document.writeTo(it)};document.close()
            val pdf=repo.importPdf(Uri.fromFile(sourcePdf),"升级验证 $caseId")
            repo.putRecord("task-pdfs:${future.id}",listOf(pdf.id))
            if(before.versions.none { it.id=="upgrade226:large-undo" })repo.dao.putVersions(listOf(
                StudyPlanVersion("upgrade226:large-undo",7,3,"{\"fixture\":\"retained\"}",repo.gson.toJson(mapOf("undo" to "u".repeat(950000))))
            ))
            val s=repo.snapshot()
            // Existing learning and attachments are retained, not just this case's row totals.
            val protected=s.tasks.filter { it.finished() || it.note.isNotBlank() || s.hasWork(it) || s.identity(it).origin=="manual" }
            val expected=s.copy(tasks=protected,versions=s.versions.filter {keepVersion(it.id) || it.undoJson.isNotBlank()})
            val imageFiles=(s.images.map {it.fileName}+s.courses.map {it.attachment}.filter {it.isNotBlank()}).map {File(repo.evidenceDir,it)}
            val pdfFiles=s.pdfMaterials().map {File(File(app.filesDir,"pdf-materials"),it.fileName)}
            val files=(imageFiles+pdfFiles).distinct().filter {it.isFile}.associate {it.relativeTo(app.filesDir).path to hash(it)}
            file().parentFile!!.mkdirs()
            file().writeText(repo.gson.toJson(Upgrade226Expected(caseId,expected,files)))
            assertTrue(photo.isFile)
            assertTrue(File(File(app.filesDir,"pdf-materials"),pdf.fileName).isFile)
            println("UPGRADE226_SEED case=$caseId priorTasks=${before.tasks.size} protectedTasks=${protected.size} attempts=${s.attempts.size} sessions=${s.sessions.size} versions=${s.versions.size} files=${files.size} clears=0 pid=${android.os.Process.myPid()}")
        } finally {db.close()}
    }

    @Test fun captureUpgradeWindow()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val db=Room.databaseBuilder(app,StudyDatabase::class.java,"yanxu.db").build()
        try {
            val repo=Repository(app,db)
            val s=repo.snapshot()
            println("UPGRADE226_CAPTURE case=$caseId phase=${InstrumentationRegistry.getArguments().getString("phase")} tasks=${s.tasks.size} attempts=${s.attempts.size} sessions=${s.sessions.size} versions=${s.versions.size} caseTasks=${s.tasks.filter {it.id.startsWith(prefix)}.map {it.id}} caseBindings=${s.versions.filter {it.id.startsWith("task-quiz:$prefix")}.map {it.id}} pid=${android.os.Process.myPid()}")
        } finally {db.close()}
    }

    @Test fun verifyRetainedArchiveAfterUpgrade()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val db=Room.databaseBuilder(app,StudyDatabase::class.java,"yanxu.db").build()
        val repo=Repository(app,db)
        try {
            val expected=repo.gson.fromJson(file().readText(),Upgrade226Expected::class.java)
            assertEquals(caseId,expected.caseId)
            require(expected.format==2 || caseId.startsWith("pilot")){"formal upgrade requires a complete versioned seed"}
            val actual=repo.snapshot()
            assertRetained(repo,expected,actual)
            // A deliberately missing score must fail the checker; never mutate the real archive.
            val first=expected.data.attempts.first()
            var rejected=false
            try {assertRetained(repo,expected,actual.copy(attempts=actual.attempts.filterNot {it.id==first.id}))}
            catch(_:AssertionError){rejected=true}
            assertTrue("negative control must reject a missing score",rejected)
            expected.files.forEach { (name,sha) ->
                val stored=if(expected.format==2)File(app.filesDir,name) else File(repo.evidenceDir,name)
                assertEquals(name,sha,hash(stored))
            }
            val photo=actual.images.single { it.id=="$prefix:image" }
            val bitmap=BitmapFactory.decodeFile(File(repo.evidenceDir,photo.fileName).path)
            assertNotNull(bitmap);assertEquals(32,bitmap.width);bitmap.recycle()
            val pdf=actual.pdfMaterials().single { it.name=="升级验证 $caseId" }
            ParcelFileDescriptor.open(File(File(app.filesDir,"pdf-materials"),pdf.fileName),ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use {assertEquals(1,it.pageCount)}
            }
            println("UPGRADE226_VERIFY case=$caseId protectedTasks=${expected.data.tasks.size}/${expected.data.tasks.size} attempts=${expected.data.attempts.size}/${expected.data.attempts.size} sessions=${expected.data.sessions.size}/${expected.data.sessions.size} versions=${expected.data.versions.size}/${expected.data.versions.size} files=${expected.files.size}/${expected.files.size} negative=1/1")
        } finally {db.close()}
    }

    private fun assertRetained(repo:Repository,e:Upgrade226Expected,s:StudySnapshot) {
        e.data.tasks.forEach { t ->
            val row=s.tasks.single {it.id==t.id}
            if(t.id.startsWith("upgrade226:"))assertEquals(t,row)
            else {assertEquals(t.nodeId,row.nodeId);assertEquals(t.kind,row.kind);assertEquals(t.minutes,row.minutes);assertEquals(t.steps,row.steps);assertEquals(t.note,row.note);assertEquals(t.finished(),row.finished())}
        }
        e.data.attempts.forEach {assertEquals(it,s.attempts.find { row ->row.id==it.id })}
        e.data.sessions.forEach {assertEquals(it,s.sessions.find { row ->row.id==it.id })}
        e.data.images.forEach {assertEquals(it,s.images.find { row ->row.id==it.id })}
        e.data.wrong.forEach {assertEquals(it,s.wrong.find { row ->row.id==it.id })}
        e.data.courses.forEach {assertEquals(it,s.courses.find { row ->row.id==it.id })}
        e.data.availability.forEach {assertEquals(it,s.availability.find { row ->row.id==it.id })}
        e.data.versions.forEach { before ->
            val after=s.versions.single {it.id==before.id}
            if(before.id.startsWith("task-quiz:")) {
                val a=repo.gson.fromJson(before.description,TaskQuizBinding::class.java)
                val b=repo.gson.fromJson(after.description,TaskQuizBinding::class.java)
                assertEquals(a.assessmentId,b.assessmentId);assertEquals(a.unitId,b.unitId);assertEquals(a.questions,b.questions);assertEquals(before.undoJson,after.undoJson)
            } else if(before.id=="replan-undo") {
                assertEquals(before.undoJson,after.undoJson)
                assertTrue(after.description.isNotBlank())
            } else assertEquals(before,after)
        }
    }
}
