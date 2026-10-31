package cn.yanxu.study

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.QuizQuestion
import com.google.gson.JsonObject
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 全部合成。大夹具逐份生成和删除；PdfRenderer 实开、渲染，不拿纯填充文件充当 PDF。 */
class LargePdfBackupDeviceTest {
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private lateinit var backups:BackupManager
    private lateinit var dir:File
    private val created=mutableSetOf<File>()
    private var originalSafety=setOf<String>()
    private var originalStages=setOf<String>()
    private val report=mutableListOf<Map<String,Any>>()

    @Before fun setup()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        db=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build()
        repo=Repository(app,db);backups=BackupManager(repo);repo.initialize(false)
        val s=repo.snapshot();repo.dao.put(s.profile.copy(onboarded=true,startDate="2026-10-31"))
        repo.dao.putTasks(listOf(LearningTask("large-pdf-task",s.nodes.first().id,"2026-10-31","合成学习数据身份",25,kind="自定义",note="已保存笔记")))
        repo.putRecord("task-note-draft:large-pdf-task","未提交草稿")
        repo.putRecord("book-progress:${s.nodes.first().id}",s.progress(s.nodes.first().id).copy(locator="合成书签"))
        repo.bindTaskQuiz("large-pdf-task",(0..4).map{QuizQuestion("large-q$it","合成题$it",listOf("0","1","2","3"),listOf(0),"合成测试",coversCurrent=true)},objective="合成五题")
        val binding=repo.snapshot().record<TaskQuizBinding>("task-quiz:large-pdf-task")!!
        repo.putRecord("quiz-draft:large-pdf-task",QuizDraft(listOf(0,0,0,0,0),0,0,true,binding.questions))
        repo.saveQuiz("large-pdf-task",binding.questions.map{it.answers},0)
        dir=File(app.cacheDir,"large-pdf-${UUID.randomUUID()}").apply{mkdirs()}
        val control=File(dir,"fixture-control.pdf")
        pdf(control,1024);assertEquals(1,render(control))
        control.writeText("%PDF-1.4\nsynthetic corrupt negative control")
        assertTrue("Fixture reader must reject the corrupt control",runCatching{render(control)}.isFailure)
        control.delete()
        println("PDF_FIXTURE_SELFTEST positive=1/1 negativeRejected=1/1 omitted=0")
        originalSafety=app.filesDir.list().orEmpty().filter{it.startsWith("before-restore-")}.toSet()
        originalStages=app.cacheDir.list().orEmpty().filter{it.startsWith("restore-") || it.startsWith("export-")}.toSet()
    }

    @After fun teardown() {
        if(::db.isInitialized)db.close()
        if(::dir.isInitialized)dir.deleteRecursively()
        created.forEach{it.delete()}
        if(::dir.isInitialized)app.filesDir.listFiles().orEmpty().filter{it.name.startsWith("before-restore-") && it.name !in originalSafety}.forEach{it.delete()}
    }

    private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    private suspend fun identity()=digest(repo.gson.toJson(repo.snapshot()).toByteArray())
    private fun assertNoStages()=assertEquals(originalStages,app.cacheDir.list().orEmpty().filter{it.startsWith("restore-") || it.startsWith("export-")}.toSet())

    private fun pad(out:java.io.OutputStream,bytes:Long) {
        val buffer=ByteArray(64*1024){120}
        var remaining=bytes
        while(remaining>0){val n=minOf(buffer.size.toLong(),remaining).toInt();out.write(buffer,0,n);remaining-=n}
    }

    internal fun pdf(file:File,bytes:Long) {
        val content="q 1 0 0 rg 10 10 30 30 re f Q\n"
        val pieces=listOf("%PDF-1.4\n","1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n","2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n","3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 200] /Contents 4 0 R >>\nendobj\n","4 0 obj\n<< /Length ${content.length} >>\nstream\n${content}\nendstream\nendobj\n")
        val offsets=mutableListOf<Long>();var pos=pieces[0].length.toLong()
        pieces.drop(1).forEach{offsets+=pos;pos+=it.length};offsets+=pos
        var padding=bytes-pos-300
        fun tail(xref:Long)="\nendstream\nendobj\nxref\n0 6\n0000000000 65535 f \n"+offsets.joinToString(""){"%010d 00000 n \n".format(it)}+"trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n"
        repeat(5){val prefix="5 0 obj\n<< /Length $padding >>\nstream\n";val xref=pos+prefix.length+padding+"\nendstream\nendobj\n".length;padding=bytes-pos-prefix.length-tail(xref).length}
        val prefix="5 0 obj\n<< /Length $padding >>\nstream\n"
        val suffix=tail(pos+prefix.length+padding+"\nendstream\nendobj\n".length)
        file.outputStream().buffered(64*1024).use{out->pieces.forEach{out.write(it.toByteArray())};out.write(prefix.toByteArray());pad(out,padding);out.write(suffix.toByteArray())}
        assertEquals(bytes,file.length())
    }

    private fun render(file:File):Int=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use{fd->PdfRenderer(fd).use{renderer->
        renderer.openPage(0).use{page->val bitmap=Bitmap.createBitmap(300,200,Bitmap.Config.ARGB_8888);page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);bitmap.recycle()};renderer.pageCount
    }}

    @Test fun validPdfRoundTripsAcross32MiBAnd200MiBBoundaries()=runBlocking(Dispatchers.IO) {
        val mib=1024L*1024
        for(size in listOf(32*mib-1,32*mib,32*mib+1,200*mib-1,200*mib)) {
            val source=File(dir,"source.pdf");pdf(source,size)
            assertEquals(1,render(source));val sha=BackupLimits.sha256(source)
            val material=repo.importPdf(Uri.fromFile(source),"合成 $size")
            val original=File(app.filesDir,"pdf-materials/${material.fileName}");created+=original
            source.delete() // 只保留导入后的这一份原件。
            val before=repo.snapshot();val beforeHash=identity()
            val zip=File(dir,"backup.zip");backups.export(Uri.fromFile(zip),recordExport=false)
            val preview=backups.preview(Uri.fromFile(zip))
            assertEquals(beforeHash,identity())
            val staged=File(preview.staging,BackupPaths.pdf(material.fileName))
            assertEquals(sha,BackupLimits.sha256(staged));assertEquals(1,render(staged))
            assertEquals(material.id,preview.bundle.data.pdfMaterials().single().id)
            repo.putRecord("task-note-draft:large-pdf-task","准备恢复时的新草稿")
            backups.restore(preview)
            val after=repo.snapshot();val restored=after.pdfMaterials().single()
            val restoredFile=File(app.filesDir,"pdf-materials/${restored.fileName}");created+=restoredFile
            assertEquals(material.copy(fileName=restored.fileName),restored)
            assertEquals(sha,BackupLimits.sha256(restoredFile));assertEquals(1,render(restoredFile))
            assertEquals(before.tasks,after.tasks);assertEquals(before.attempts,after.attempts)
            for(id in listOf("task-note-draft:large-pdf-task","task-quiz:large-pdf-task","quiz-draft:large-pdf-task","book-progress:${before.nodes.first().id}"))assertEquals(before.versions.single{it.id==id},after.versions.single{it.id==id})
            val safety=app.filesDir.listFiles()!!.filter{it.name.startsWith("before-restore-") && it.name !in originalSafety}.maxBy{it.lastModified()}
            val safetyPreview=backups.preview(Uri.fromFile(safety));assertEquals(sha,BackupLimits.sha256(File(safetyPreview.staging,BackupPaths.pdf(material.fileName))));backups.discard(safetyPreview)
            assertNoStages()
            report+=mapOf("bytes" to size,"sha256" to sha,"pages" to 1,"materialId" to material.id,"read" to 9,"expected" to 9,"omitted" to 0,"roundTrip" to true)
            println("LARGE_PDF bytes=$size sha256=$sha pages=1 identity=9/9 omitted=0")
            repo.deletePdfMaterial(restored.id);zip.delete();safety.delete()
        }
        val tooLarge=File(dir,"source.pdf");pdf(tooLarge,200*mib+1)
        val before=identity();val error=runCatching{repo.importPdf(Uri.fromFile(tooLarge),"超限")}.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("200MiB"));assertEquals(before,identity())
        assertTrue(File(app.filesDir,"pdf-materials").listFiles().orEmpty().none{it.extension=="part"})
        File(app.getExternalFilesDir(null),"reliability-20261031/large-pdf-results.json").apply{parentFile!!.mkdirs();writeText(repo.gson.toJson(report))}
        Unit
    }

    @Test fun restoreSmallArchiveFromOver512MiBStateKeepsCompletePrivateSafety()=runBlocking(Dispatchers.IO) {
        val archive=File(dir,"small-target.zip");backups.export(Uri.fromFile(archive),false)
        val target=repo.snapshot()
        val expected=mutableMapOf<String,String>()
        repeat(3) { i ->
            val source=File(dir,"large-current.pdf");pdf(source,180L*1024*1024+i+1)
            assertEquals(1,render(source))
            val material=repo.importPdf(Uri.fromFile(source),"D1 synthetic $i")
            created+=File(app.filesDir,"pdf-materials/${material.fileName}")
            val sourceHash=BackupLimits.sha256(source)
            expected[material.fileName]=sourceHash
            println("D1_SOURCE id=${material.id} bytes=${source.length()} sha256=$sourceHash pages=1")
            source.delete()
        }
        repo.putRecord("task-note-draft:large-pdf-task","D1 current draft before replacing")
        val current=repo.snapshot();val before=identity()
        val total=current.pdfMaterials().sumOf{File(app.filesDir,"pdf-materials/${it.fileName}").length()}
        assertTrue(total>BackupLimits.MAX_TOTAL_BYTES)
        val external=File(dir,"over-limit.zip").apply{writeText("preserve external destination")}
        val rejected=runCatching{backups.export(Uri.fromFile(external),false)}.exceptionOrNull()
        assertTrue(rejected?.message.orEmpty().contains("512MiB"));assertEquals(before,identity())
        assertEquals("preserve external destination",external.readText())
        val safeties=app.filesDir.list().orEmpty().filter{it.startsWith("before-restore-")}.toSet()
        val preview=backups.preview(Uri.fromFile(archive));assertEquals(before,identity())
        println("D1_BEFORE currentPdfBytes=$total expectedPdfFiles=3 external512LimitRejected=1/1")
        backups.restore(preview)
        assertEquals(target.tasks,repo.snapshot().tasks);assertEquals(target.attempts,repo.snapshot().attempts)
        assertTrue(repo.snapshot().pdfMaterials().isEmpty())
        val safety=app.filesDir.listFiles().orEmpty().single{it.name.startsWith("before-restore-") && it.name !in safeties}
        // Check the copied external archive before a later successful undo may legitimately prune old safety files.
        val copied=File(dir,"external-safety.zip");safety.copyTo(copied)
        val externalFailure=runCatching{backups.preview(Uri.fromFile(copied))}.exceptionOrNull()
        assertTrue(externalFailure?.message.orEmpty().contains("512MiB"));assertNoStages()
        val internal=backups.preview(Uri.fromFile(safety))
        try {
            assertEquals(current.pdfMaterials(),internal.bundle.data.pdfMaterials())
            assertEquals(current.versions,internal.bundle.data.versions)
            for(material in current.pdfMaterials()) {
                val staged=File(internal.staging,BackupPaths.pdf(material.fileName))
                val stagedHash=BackupLimits.sha256(staged)
                assertEquals(expected.getValue(material.fileName),stagedHash);assertEquals(1,render(staged))
                println("D1_SAFETY_SHA id=${material.id} bytes=${staged.length()} sha256=$stagedHash pages=1")
            }
            backups.restore(internal)
            val recovered=repo.snapshot()
            assertEquals(current.tasks,recovered.tasks);assertEquals(current.attempts,recovered.attempts)
            assertEquals(current.versions.filterNot{it.id=="pdf-materials"},recovered.versions.filterNot{it.id=="pdf-materials"})
            assertEquals(3,recovered.pdfMaterials().size)
            for(material in recovered.pdfMaterials()) {
                val original=current.pdfMaterials().single{it.id==material.id}
                assertEquals(original.copy(fileName=material.fileName),material)
                val file=File(app.filesDir,"pdf-materials/${material.fileName}");created+=file
                val recoveredHash=BackupLimits.sha256(file)
                assertEquals(expected.getValue(original.fileName),recoveredHash);assertEquals(1,render(file))
                println("D1_RESTORED_SHA id=${material.id} bytes=${file.length()} sha256=$recoveredHash pages=1")
            }
        } finally {backups.discard(internal)}
        assertNoStages()
        println("D1_AFTER currentPdfBytes=$total restoredTarget=1/1 fullSafetyPdfHashes=3/3 renderedPages=3/3 safetyRestoredPdfHashes=3/3 safetyRestoredLearningIdentity=1/1 externalCopiedSafetyRejected=1/1")
    }

    @Test fun malformedPdfMetadataWithValidChecksumsCannotChangeTheDatabase()=runBlocking(Dispatchers.IO) {
        for(raw in listOf("{broken","null","{}","[null]")) {
            val archive=File(dir,"malformed-pdf.zip")
            val snapshot=repo.snapshot().copy(versions=repo.snapshot().versions.filterNot{it.id=="pdf-materials"}+StudyPlanVersion("pdf-materials",1,1,raw))
            val data=repo.gson.toJson(BackupBundle(exportedAt=1,data=snapshot)).toByteArray()
            val hashes=JsonObject().apply{addProperty("data.json",digest(data))}
            ZipOutputStream(archive.outputStream()).use{zip->
                zip.putNextEntry(ZipEntry("data.json"));zip.write(data);zip.closeEntry()
                zip.putNextEntry(ZipEntry("checksums.json"));zip.write(hashes.toString().toByteArray());zip.closeEntry()
            }
            val before=identity()
            val result=runCatching{backups.preview(Uri.fromFile(archive))}
            result.getOrNull()?.let{backups.discard(it)}
            assertNotNull("D3 valid checksum cannot authorize corrupt PDF metadata: $raw",result.exceptionOrNull())
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("PDF"))
            assertEquals(before,identity());assertNoStages()
            println("D3_REJECT raw=$raw checksumValid=1/1 unchanged=1/1 staging=0")
        }
    }

    private suspend fun zip(file:File,entries:List<Pair<String,Long>>,includeValidData:Boolean=false,badDigest:Boolean=false) {
        val hashes=JsonObject()
        ZipOutputStream(file.outputStream()).use{out->
            if(includeValidData){
                val data=repo.gson.toJson(BackupBundle(exportedAt=1,data=repo.snapshot())).toByteArray()
                out.putNextEntry(ZipEntry("data.json"));out.write(data);out.closeEntry();hashes.addProperty("data.json",if(badDigest)"0".repeat(64) else digest(data))
            }
            entries.forEach{(name,bytes)->out.putNextEntry(ZipEntry(name));pad(out,bytes);out.closeEntry()}
            if(entries.isEmpty()) {out.putNextEntry(ZipEntry("checksums.json"));out.write(hashes.toString().toByteArray());out.closeEntry()}
        }
    }

    @Test fun corruptHashMissingPathEntryAndTotalLimitsPreserveOriginalDatabase()=runBlocking(Dispatchers.IO) {
        val cases=listOf("corrupt","digest","missing","path","metadata-limit","attachment-limit","total-limit")
        for(case in cases){
            val file=File(dir,"bad.zip");val before=identity()
            when(case){
                "corrupt"->file.writeBytes(byteArrayOf(80,75,3,4,0,1,2))
                "digest"->zip(file,emptyList(),true,true)
                "missing"->{repo.putRecord("pdf-materials",listOf(PdfMaterial("missing","缺原件","missing.pdf",1)));zip(file,emptyList(),true)}
                "path"->zip(file,listOf("../outside" to 1L))
                "metadata-limit"->zip(file,listOf("data.json" to BackupLimits.MAX_METADATA_BYTES+1))
                "attachment-limit"->zip(file,listOf("pdf-materials/large.pdf" to BackupLimits.MAX_ATTACHMENT_BYTES+1))
                "total-limit"->zip(file,listOf("evidence/a.jpg" to BackupLimits.MAX_ATTACHMENT_BYTES,"evidence/b.jpg" to BackupLimits.MAX_ATTACHMENT_BYTES,"evidence/c.jpg" to (112L*1024*1024+1)))
            }
            val expected=if(case=="missing")identity() else before
            val error=runCatching{backups.preview(Uri.fromFile(file))}.exceptionOrNull()
            assertNotNull(case,error);assertEquals(case,expected,identity());assertNoStages()
            val keyword=when(case){"digest"->"备份损坏";"missing"->"备份缺少附件";"path"->"不安全路径";"metadata-limit"->"32MiB";"attachment-limit"->"200MiB";"total-limit"->"512MiB";else->"无法恢复"}
            val platformPathRejection=case=="path" && generateSequence(error){it.cause}.any{
                it is java.util.zip.ZipException && it.message=="Invalid zip entry path: ../outside"
            }
            assertTrue("$case must fail for $keyword, actual=${error?.message}",error?.message.orEmpty().contains(keyword) || platformPathRejection)
            println("BACKUP_REJECT case=$case reason=${error!!.message} unchanged=1/1")
            if(case=="missing")repo.putRecord("pdf-materials",emptyList<PdfMaterial>())
            file.delete()
        }
    }

    @Test fun transactionFailureRollsBackRecordsPreferencesAndNewFiles()=runBlocking(Dispatchers.IO) {
        val out=File(dir,"transaction.zip");backups.export(Uri.fromFile(out),false)
        val prior=File(app.filesDir,"before-restore-prior-${UUID.randomUUID()}.zip");out.copyTo(prior);created+=prior
        val priorHash=BackupLimits.sha256(prior)
        repeat(3) { attempt ->
            val preview=backups.preview(Uri.fromFile(out));val before=identity();val prefs=repo.exportPreferences()
            val invalid=preview.copy(bundle=preview.bundle.copy(data=preview.bundle.data.copy(tasks=preview.bundle.data.tasks.map{it.copy(nodeId="no-such-node")})))
            assertNotNull(runCatching{backups.restore(invalid)}.exceptionOrNull())
            assertEquals(before,identity());assertEquals(prefs,repo.exportPreferences());assertNoStages()
            // D2：提交前失败仍保留本轮已校验完整的副本（它是原档案的完整快照），
            // 并且数量当场收敛到约定上限，不依赖下一次成功恢复（协议 §3.4）。
            val now=app.filesDir.list().orEmpty().filter{it.startsWith("before-restore-")&&it.endsWith(".zip")}
            val owned=now.filter{BackupSafetyPolicy.sequenceOf(it)!=null}
            assertTrue("D2 failed restore must keep this operation's safety, attempt=$attempt",owned.isNotEmpty())
            assertTrue("D2 safety copies must converge, attempt=$attempt, got ${owned.size}",owned.size<=BackupSafetyPolicy.MAX_COPIES)
            assertTrue("D2 legacy copy must never be deleted",prior.name in now)
            assertEquals(priorHash,BackupLimits.sha256(prior))
            println("BACKUP_ROLLBACK attempt=$attempt records=1/1 preferences=1/1 staging=0 safetyKept=${owned.size} limit=${BackupSafetyPolicy.MAX_COPIES} priorPreserved=1/1")
        }
    }

    @Test fun firstRestorePreservesPristineSafetyWithoutTrustingExternalEmptyArchives()=runBlocking(Dispatchers.IO) {
        val archive=File(dir,"first-restore.zip");backups.export(Uri.fromFile(archive),false)
        val targetDb=Room.inMemoryDatabaseBuilder(app,StudyDatabase::class.java).build()
        val targetRepo=Repository(app,targetDb);val target=BackupManager(targetRepo)
        try {
            target.restore(target.preview(Uri.fromFile(archive)))
            assertEquals(repo.snapshot().tasks,targetRepo.snapshot().tasks)
            val safety=app.filesDir.listFiles()!!.filter{it.name.startsWith("before-restore-") && it.name !in originalSafety}.maxBy{it.lastModified()}
            val internal=target.preview(Uri.fromFile(safety))
            assertEquals(StudySnapshot(),internal.bundle.data)
            val external=File(dir,"external-empty.zip");safety.copyTo(external)
            assertNotNull("External empty archives must still be rejected",runCatching{target.preview(Uri.fromFile(external))}.exceptionOrNull())
            target.restore(internal)
            assertTrue(targetRepo.snapshot().tasks.isEmpty());assertFalse(targetRepo.snapshot().profile.onboarded)
            println("FIRST_RESTORE emptyTarget=1/1 privateSafety=1/1 externalEmptyRejected=1/1 safetyRestored=1/1")
        } finally {targetDb.close()}
    }

    @Test fun cancellationDuringImportExportPreviewAndRestoreCleansOnlyStaging()=runBlocking(Dispatchers.IO) {
        val source=File(dir,"cancel.pdf");pdf(source,200L*1024*1024)
        suspend fun cancelWhen(label:String,ready:()->Boolean,action:suspend ()->Unit) {
            val before=identity()
            val job=launch(Dispatchers.IO){action()}
            withTimeout(30_000){while(!ready() && job.isActive)delay(2)}
            assertTrue("$label must still be running when canceled",job.isActive)
            job.cancelAndJoin();assertTrue(job.isCancelled)
            assertEquals(label,before,identity());assertNoStages()
            println("BACKUP_CANCEL phase=$label unchanged=1/1 staging=0")
        }
        cancelWhen("import",{File(app.filesDir,"pdf-materials").listFiles().orEmpty().any{it.extension=="part" && it.length()>65536}}){repo.importPdf(Uri.fromFile(source),"取消")}
        val material=repo.importPdf(Uri.fromFile(source),"取消夹具");created+=File(app.filesDir,"pdf-materials/${material.fileName}");source.delete()
        val out=File(dir,"cancel.zip").apply{writeText("preserved destination")}
        cancelWhen("export",{app.cacheDir.listFiles().orEmpty().any{it.name.startsWith("export-") && it.length()>0}}){backups.export(Uri.fromFile(out),false)}
        assertEquals("preserved destination",out.readText())
        backups.export(Uri.fromFile(out),false)
        cancelWhen("preview",{app.cacheDir.listFiles().orEmpty().any{it.name.startsWith("restore-") && it.name !in originalStages && File(it,BackupPaths.pdf(material.fileName)).length()>65536}}){backups.preview(Uri.fromFile(out))}
        val preview=backups.preview(Uri.fromFile(out));val stageName=preview.staging.name
        val before=identity()
        val safetyBefore=app.filesDir.list().orEmpty().filter{it.startsWith("before-restore-")}.toSet()
        val pdfBefore=File(app.filesDir,"pdf-materials").list().orEmpty().toSet()
        val job=launch(Dispatchers.IO){backups.restore(preview)}
        // Wait for the new PDF copy: safety export and its self-check have already completed.
        withTimeout(30_000){while(File(app.filesDir,"pdf-materials").listFiles().orEmpty().none{it.name !in pdfBefore && it.length()>65536} && job.isActive)delay(2)}
        assertTrue(job.isActive);job.cancelAndJoin()
        assertEquals(before,identity());assertFalse(preview.staging.exists());assertNoStages()
        // D2：取消发生在安全副本写完之后 → 已校验完整的副本必须保留，且数量当场收敛（协议 §3.4）。
        val nowSafety=app.filesDir.list().orEmpty().filter{it.startsWith("before-restore-")&&it.endsWith(".zip")}
        val owned=nowSafety.filter{BackupSafetyPolicy.sequenceOf(it)!=null}
        assertTrue("D2 cancel after completed safety must keep that copy",owned.isNotEmpty())
        assertTrue("D2 cancel must keep the copy written by this attempt",owned.any{it !in safetyBefore})
        assertTrue("D2 cancel must converge safety copies, got ${owned.size}",owned.size<=BackupSafetyPolicy.MAX_COPIES)
        assertEquals(pdfBefore,File(app.filesDir,"pdf-materials").list().orEmpty().toSet())
        println("BACKUP_CANCEL phase=restore unchanged=1/1 staging=$stageName removed=true safetyKept=${owned.size}")
    }
}
