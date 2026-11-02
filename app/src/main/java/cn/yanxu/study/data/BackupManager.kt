package cn.yanxu.study.data

import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room.withTransaction
import cn.yanxu.study.ui.settings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import cn.yanxu.study.engine.*
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import java.util.zip.*

/** 能原子替换的文件才覆盖原件。已有内容的地址改写新版本，不先截断唯一旧文件。空的新建文档在校验后写入。 */
fun backupPublishAction(fileScheme:Boolean, existingBytes:Long, atomicSupported:Boolean):String = when {
    fileScheme && atomicSupported -> "replace-atomic"
    !fileScheme && existingBytes==0L -> "write-verified"
    else -> "new-version"
}

/** 读不到或已有内容时留下应用内副本。未知大小仍然拒绝覆盖，不把 -1 当成空文件。 */
fun backupHoldMessage(existingBytes:Long, heldName:String):String {
    val reason=if(existingBytes<0)"这个位置读不到，不能确认是空文件，所以没有写入" else "这个位置已有内容，没有覆盖"
    return "$reason。原文件还在。新备份留在应用内「$heldName」，可在备份页取出，或写入另一个新的空文件。"
}

fun backupWriteFailedMessage(heldName:String)="新文件没有写完。应用内保留了「$heldName」，可在备份页取出。原来的非空备份没有被截断。"

fun isHeldExport(file:File)=file.isFile && file.name.startsWith("yanxu-") && (file.name.endsWith(".zip") || file.name.endsWith(".json"))

/** 时钟回拨或旧文件时间在未来时，刚校验完成的本次副本也必须保留。 */
fun backupRetentionRemovals(files:List<File>,current:File):List<File> =
    files.filter{it!=current}.sortedByDescending{it.lastModified()}.drop(2)

internal fun heldExportFileName(kind:String,extension:String,stamp:Long=System.currentTimeMillis(),nonce:String=UUID.randomUUID().toString()) =
    "yanxu-$kind-$stamp-$nonce.$extension"

/** 只读一字节确认是否为空；未知大小或不可读绝不能当作空文件。 */
fun backupDestinationBytes(open:()->java.io.InputStream?):Long = try {
    open()?.use { if(it.read()<0)0L else 1L } ?: -1L
} catch(e: Exception) {
    if(e is kotlinx.coroutines.CancellationException)throw e
    -1L
}

data class RestorePreview(val staging: File, val bundle: BackupBundle, val safetyNote: String = "", val omittedAttachments: List<String> = emptyList())
data class ImportedPlan(val tasks: List<LearningTask>, val assignments: List<TaskAssignment>, val replacedIds:List<String> = emptyList(), val fingerprint:String="")
data class StoredIdentity(val taskId: String, val identity: TaskIdentity)
data class PlanUndo(val importedIds: List<String>, val tasks: List<LearningTask>, val assignments: List<TaskAssignment>, val identities: List<StoredIdentity>? = null, val confirmed: List<ConfirmedDay>? = null, val schema: Int = 0)
class UndoBudgetException(val date: String, val minutes: Int, val budget: Int): IllegalArgumentException("$date 撤销后是 $minutes 分钟，当前每日额度是 $budget 分钟。确认后才会恢复，不会悄悄加量或截断。")

fun backupEntryAllowed(name: String)=BackupPaths.isSafeEntry(name)

/** 空表示可以接受。非法字符、重复 ID 和时间冲突分开说明。 */
fun planTaskIdError(id: String, taken: Boolean): String? = when {
    !Regex("[A-Za-z0-9:_#-]{1,120}").matches(id) -> "任务ID含有非法字符"
    taken -> "任务ID冲突"
    else -> null
}

// 2026-10-22：基础有首块与续块两种任务类型（同一小节的后续步排在同一天时用续块），
// 两者都是基础，导入时按字面轮次核对。
private val planKinds = setOf("基础", "基础续", "二轮", "二轮巩固", "巩固", "复习", "自定义")
private val planRounds = setOf("基础", "基础续", "二轮", "二轮巩固", "复习", "巩固")

/** 版本 1 没有类型字段，仍按当时的自定义语义导入。版本 2 使用 kind，并要求它和材料轮次一致。不从正文猜测完成状态。 */
fun planTaskKind(protocol: Int, kind: String?, source: String): String = when (protocol) {
    1 -> "自定义"
    2 -> {
        require(!kind.isNullOrBlank() && kind in planKinds) { "任务类型无法识别" }
        val round = cn.yanxu.study.engine.FoundationHorizon.sourceField(source, "轮次")
        require(round !in planRounds || round == kind) { "任务类型与材料轮次不一致" }
        kind
    }
    else -> throw IllegalArgumentException("计划格式或版本错误")
}

class BackupManager(private val repo: Repository) {
    private fun fingerprint(s:StudySnapshot)=digest(repo.gson.toJson(s).toByteArray())
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    suspend fun export(uri: Uri,recordExport:Boolean=true) {
        val temp=File(repo.context.cacheDir,"export-${UUID.randomUUID()}.zip")
        try {
            writeExportZip(temp)
            discard(preview(Uri.fromFile(temp)))
            publishVerified(uri,temp)
            if(recordExport)repo.putRecord("last-external-backup",System.currentTimeMillis())
        } finally { temp.delete() }
    }

    /** evidence/、pdf-materials/、chat-files/ 都必须存在且大小受限，不能只备份元数据。 */
    private fun attachmentFiles(s: StudySnapshot): List<Pair<String, File>> {
        val evidence = (s.images.map{it.fileName}+s.courses.map{it.attachment}.filter{it.isNotBlank()}).distinct().map { name ->
            require(File(name).name==name){"无效附件路径"}
            "evidence/$name" to File(repo.evidenceDir,name).also{require(it.isFile){"附件丢失：$name"}}
        }
        val pdf = s.pdfBackupMaterials().map { material ->
            require(File(material.fileName).name==material.fileName){"无效 PDF 路径"}
            BackupPaths.pdf(material.fileName) to File(File(repo.context.filesDir,"pdf-materials"),material.fileName)
                .also{require(it.isFile){"PDF 原件丢失：${material.name}"}}
        }
        val chat = s.chatAttachmentNames().map { name ->
            require(File(name).name==name){"无效会话附件路径"}
            BackupPaths.chat(name) to File(File(repo.context.filesDir,"chat-files"),name)
                .also{require(it.isFile){"会话附件丢失：$name"}}
        }
        val all = evidence + pdf + chat
        all.forEach { (name, file) -> BackupLimits.checkEntry(name,file.length()) }
        return all
    }

    /** 先在临时文件里写完并留给 preview 校验。这里不打开目标地址。 */
    private suspend fun writeExportZip(file: File) {
        val s=repo.snapshot()
        writeArchive(file,s,attachmentFiles(s))
    }

    /** 安全副本与外部备份共用流式写入、单项和数量校验；私有安全档总量另按现有单项上界约束，绝不把大附件读进一个 ByteArray。 */
    private suspend fun writeArchive(file: File, s: StudySnapshot, files: List<Pair<String,File>>, missing: List<String> = emptyList(), privateSafety: Boolean = false, sequence: Long = 0L) {
        val active=currentCoroutineContext()
        val bundle=BackupBundle(exportedAt=System.currentTimeMillis(),data=s)
        val hashes=JsonObject()
        val data=repo.gson.toJson(bundle).toByteArray(Charsets.UTF_8)
        val preferences=repo.exportPreferences().toByteArray(Charsets.UTF_8)
        require(files.size<=BackupLimits.MAX_ATTACHMENTS && files.map{it.first}.distinct().size==files.size){"备份附件重复或数量超限"}
        files.forEach{(name,source)->require(backupEntryAllowed(name)){"无效附件路径：$name"};BackupLimits.checkEntry(name,source.length())}
        BackupLimits.checkEntry("data.json",data.size.toLong())
        BackupLimits.checkEntry("preferences.json",preferences.size.toLong())
        val totalBytes=data.size.toLong()+preferences.size+files.sumOf{it.second.length()}
        BackupLimits.checkTotal(totalBytes,privateSafety)
        require(files.size+3+(if(missing.isEmpty())0 else 1)<=BackupLimits.MAX_ENTRIES){"备份文件数量超限"}
        file.outputStream().use { stream -> ZipOutputStream(stream).use { zip ->
            var written=0L
            fun put(name: String, bytes: ByteArray) { active.ensureActive();written+=bytes.size;BackupLimits.checkEntry(name,bytes.size.toLong());BackupLimits.checkTotal(written,privateSafety);hashes.addProperty(name,digest(bytes)); zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            fun putFile(name: String, source: File) {
                val md=MessageDigest.getInstance("SHA-256")
                var entryBytes=0L
                zip.putNextEntry(ZipEntry(name))
                source.inputStream().use { input ->
                    val buffer=ByteArray(64*1024)
                    while(true){ active.ensureActive();val n=input.read(buffer); if(n<0)break; written+=n;entryBytes+=n;BackupLimits.checkEntry(name,entryBytes);BackupLimits.checkTotal(written,privateSafety);md.update(buffer,0,n);zip.write(buffer,0,n) }
                }
                zip.closeEntry()
                hashes.addProperty(name,md.digest().joinToString(""){"%02x".format(it)})
            }
            put("data.json",data)
            put("preferences.json",preferences)
            // 内部安全副本写入自己的标记条目：内部容量例外按内容判定，不凭文件名（协议 §1.3）。
            if(privateSafety)put(SAFETY_INTERNAL_ENTRY,safetyInternalMarker(totalBytes,sequence).toByteArray(Charsets.UTF_8))
            files.forEach{(name,source)->putFile(name,source)}
            if(missing.isNotEmpty())put("safety-incomplete.json",JsonObject().apply{
                addProperty("format","yanxu-safety-incomplete");addProperty("complete",false)
                add("missing",com.google.gson.JsonArray().apply{missing.forEach{add(it)}})
            }.toString().toByteArray(Charsets.UTF_8))
            val manifest=hashes.toString().toByteArray(Charsets.UTF_8)
            BackupLimits.checkEntry("checksums.json",manifest.size.toLong());BackupLimits.checkTotal(written+manifest.size,privateSafety)
            active.ensureActive();zip.putNextEntry(ZipEntry("checksums.json"));zip.write(manifest);zip.closeEntry()
        } }
    }

    /** 应用自己写的内部标记：格式标记、本轮唯一 ID、单调序号与声明的未压缩总量。外部包无法凭改名伪造。 */
    private fun safetyInternalMarker(totalBytes: Long, sequence: Long): String = JsonObject().apply{
        addProperty("format","yanxu-safety-internal")
        addProperty("version",1)
        addProperty("id",UUID.randomUUID().toString())
        addProperty("sequence",sequence)
        addProperty("totalBytes",totalBytes)
    }.toString()

    private fun destinationBytes(uri: Uri): Long = backupDestinationBytes {
        repo.context.contentResolver.openInputStream(uri)
    }

    private fun heldDirectory()=File(repo.context.filesDir,"exports").apply{mkdirs()}

    private suspend fun copyFile(source:File, destination:File) {
        val active=currentCoroutineContext()
        source.inputStream().use { input -> destination.outputStream().use { out ->
            val buffer=ByteArray(64*1024)
            while(true){active.ensureActive();val n=input.read(buffer);if(n<0)break;out.write(buffer,0,n)}
        } }
    }

    private suspend fun holdVerified(verified:File):File {
        val ext=verified.extension.ifBlank{"zip"}
        val kind=if(ext=="json")"progress" else "backup"
        val copy=File(heldDirectory(),heldExportFileName(kind,ext))
        try {copyFile(verified,copy)} catch(e:Exception){copy.delete();throw e}
        backupRetentionRemovals(heldDirectory().listFiles().orEmpty().filter{isHeldExport(it)},copy).forEach{it.delete()}
        return copy
    }

    /** 校验已经通过。文件地址原子替换；不能原子替换或目标已有内容时另存，不截断旧文件。 */
    private suspend fun publishVerified(uri: Uri, verified: File) {
        if(uri.scheme=="file") {
            val dest=File(uri.path ?: error("备份位置无效"))
            dest.parentFile?.mkdirs()
            val partial=File(dest.parentFile, dest.name+".${UUID.randomUUID()}.partial")
            try {
                copyFile(verified,partial)
                currentCoroutineContext().ensureActive()
              try {
                java.nio.file.Files.move(partial.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                val versioned=File(dest.parentFile, "${dest.nameWithoutExtension}-${System.currentTimeMillis()}.${dest.extension.ifBlank{"zip"}}")
                val kept=runCatching{partial.copyTo(versioned, overwrite=false)}.getOrNull()?.isFile==true
                partial.delete()
                if(!kept)throw IllegalStateException("这个位置不能原子替换，新备份也没有写成独立文件。原来的文件没有被截断。")
                throw IllegalStateException("这个位置不能原子替换。新备份已写成 ${versioned.name}，原来的文件没有被截断。")
              }
            } finally {partial.delete()}
            return
        }
        val held=holdVerified(verified)
        val existing=destinationBytes(uri)
        if(existing!=0L) throw IllegalStateException(backupHoldMessage(existing, held.name))
        try {
            repo.context.contentResolver.openOutputStream(uri,"wt")!!.use { out -> held.inputStream().use{it.copyTo(out)} }
        } catch(e: Exception) {
            if(e is kotlinx.coroutines.CancellationException)throw e
            throw IllegalStateException(backupWriteFailedMessage(held.name))
        }
        held.delete()
    }

    /** 把已经留在应用内的备份写入用户新选的空位置。成功后才从应用内列表移除，并只在这时记下外部备份时间。 */
    suspend fun republishHeld(uri: Uri, source: File) {
        val dir=heldDirectory()
        require(source.canonicalFile.parentFile?.canonicalPath==dir.canonicalPath && isHeldExport(source)){"只能取出应用内保留的备份"}
        val zip=source.name.endsWith(".zip")
        if(uri.scheme=="file") publishVerified(uri, source)
        else {
            val existing=destinationBytes(uri)
            if(existing!=0L) throw IllegalStateException(backupHoldMessage(existing, source.name))
            try {
                repo.context.contentResolver.openOutputStream(uri,"wt")!!.use { out -> source.inputStream().use{it.copyTo(out)} }
            } catch(e: Exception) {
                if(e is kotlinx.coroutines.CancellationException)throw e
                throw IllegalStateException(backupWriteFailedMessage(source.name))
            }
        }
        if(zip) repo.putRecord("last-external-backup", System.currentTimeMillis())
        source.delete()
    }

    fun discard(preview: RestorePreview) { preview.staging.deleteRecursively() }

    /** 只认应用自己 files 目录里的 before-restore 压缩包。外部文件即使同名也不走旧格式。 */
    internal fun internalBeforeRestore(uri: Uri): Boolean {
        if(uri.scheme!="file")return false
        val file=uri.path?.let{File(it)} ?: return false
        val parent=file.parentFile ?: return false
        return parent.canonicalPath==repo.context.filesDir.canonicalPath && file.name.startsWith("before-restore-") && file.name.endsWith(".zip")
    }

    /**
     * 内部安全副本的容量例外按**包内应用自己写的标记**判定，不凭文件名（协议 §1.3）。
     * 外部 ZIP 即使改名放进同一目录、即使伪造同名，都拿不到内部上限。
     */
    private fun validInternalMarker(stage: File): Boolean {
        val marker=File(stage,SAFETY_INTERNAL_ENTRY)
        if(!marker.isFile)return false
        return runCatching {
            val obj=JsonParser.parseString(marker.readText()).asJsonObject
            obj.get("format")?.asString=="yanxu-safety-internal" && obj.get("version")?.asInt==1 && !obj.get("id")?.asString.isNullOrBlank()
        }.getOrDefault(false)
    }

    /**
     * 只读中央目录判断包内有没有应用自己写的内部标记，不解压任何内容。
     * 判定在解压之前完成，因此解压期的总量上限一开始就是对的。
     */
    private fun hasInternalMarker(file: File): Boolean = runCatching {
        java.util.zip.ZipFile(file).use { zip ->
            val entry=zip.getEntry(SAFETY_INTERNAL_ENTRY) ?: return@use false
            val text=zip.getInputStream(entry).use { input -> input.readBytes().toString(Charsets.UTF_8) }
            val obj=JsonParser.parseString(text).asJsonObject
            obj.get("format")?.asString=="yanxu-safety-internal" && obj.get("version")?.asInt==1 && !obj.get("id")?.asString.isNullOrBlank()
        }
    }.getOrDefault(false)

    suspend fun preview(uri: Uri, privateTrust: Boolean = false): RestorePreview {
        val active=currentCoroutineContext()
        // 位置信任：只有应用私有目录里的 before-restore 压缩包才是"内部来源"。
        // 容量例外还要再叠加包内标记，不能只凭文件名（协议 §1.3）。
        val inPrivateDir=privateTrust||internalBeforeRestore(uri)
        val sourceFile=if(uri.scheme=="file")uri.path?.let{File(it)} else null
        val internalMarked=inPrivateDir && sourceFile?.let{hasInternalMarker(it)}==true
        val stage=File(repo.context.cacheDir,"restore-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val seen=mutableSetOf<String>(); var total=0L;var attachments=0
            repo.context.contentResolver.openInputStream(uri)!!.use { input -> ZipInputStream(input).use { zip ->
                while(true) {
                    val entry=zip.nextEntry ?: break
                    active.ensureActive()
                    require(!entry.isDirectory && seen.add(entry.name) && seen.size<=BackupLimits.MAX_ENTRIES) { "备份包含重复条目或过多文件" }
                    if(entry.name=="incomplete.json")require(inPrivateDir){"备份包含不安全路径"}
                    else require(backupEntryAllowed(entry.name)) { "备份包含不安全路径" }
                    if(entry.name.startsWith("evidence/") || entry.name.startsWith(BackupPaths.PDF_PREFIX) || entry.name.startsWith(BackupPaths.CHAT_PREFIX)) {
                        attachments++
                        require(attachments<=BackupLimits.MAX_ATTACHMENTS){"备份附件数量超限"}
                    }
                    val dest=File(stage,entry.name)
                    require(dest.canonicalPath.startsWith(stage.canonicalPath+File.separator))
                    dest.parentFile!!.mkdirs()
                    dest.outputStream().use { out ->
                        val buffer=ByteArray(16384); var entryBytes=0L
                        while(true) { active.ensureActive();val n=zip.read(buffer); if(n<0)break; total+=n; entryBytes+=n
                            BackupLimits.checkTotal(total,privateSafety=internalMarked);BackupLimits.checkEntry(entry.name,entryBytes);out.write(buffer,0,n) }
                    }
                    zip.closeEntry()
                }
            } }
            val checksumFile=File(stage,"checksums.json")
            if(checksumFile.isFile){
                val sums=JsonParser.parseString(checksumFile.readText()).asJsonObject
                require(sums.keySet()==seen.minus("checksums.json")) { "备份校验清单不完整" }
                sums.entrySet().forEach { (name,hash) -> require(BackupLimits.sha256(File(stage,name)){active.ensureActive()}==hash.asString) { "备份损坏：$name" } }
            } else require(inPrivateDir){"备份校验清单不完整"}
            val bundle=repo.gson.fromJson(File(stage,"data.json").readText(),BackupBundle::class.java)
            require(bundle.format=="yanxu-backup" && bundle.version==1) { "不兼容的备份版本" }
            if(inPrivateDir)BackupRules.validateSafety(bundle.data) else validate(bundle.data)
            File(stage,"preferences.json").takeIf{it.exists()}?.let{repo.validatePreferences(it.readText())}
            val markerFile=File(stage,"safety-incomplete.json")
            val legacyMarker=File(stage,"incomplete.json")
            val listed=when{
                markerFile.isFile -> {
                    val marker=JsonParser.parseString(markerFile.readText()).asJsonObject
                    require(marker.get("format")?.asString=="yanxu-safety-incomplete"){"缺损副本标记无法读取"}
                    marker.getAsJsonArray("missing")?.map{it.asString}.orEmpty()
                }
                inPrivateDir && legacyMarker.isFile -> {
                    val marker=JsonParser.parseString(legacyMarker.readText()).asJsonObject
                    marker.getAsJsonArray("missing")?.map{it.asString}.orEmpty()
                }
                else -> emptyList()
            }.mapNotNull { raw ->
                val name=raw.trim()
                when {
                    name.startsWith("evidence/") || name.startsWith("pdf-materials/") || name.startsWith("chat-files/") ->
                        name.takeIf{BackupPaths.isSafeEntry(it)}
                    Regex("[A-Za-z0-9_.-]{1,120}").matches(name) -> "evidence/$name"
                    else -> null
                }
            }.toSet()
            val required=(bundle.data.images.map{it.fileName}.map{"evidence/$it"}+
                bundle.data.courses.map{it.attachment}.filter{it.isNotBlank()}.map{"evidence/$it"}+
                bundle.data.pdfBackupNames()+bundle.data.chatBackupNames()).distinct()
            val omitted=required.filter{name->name in listed && !File(stage,name).isFile}
            required.filter{it !in omitted}.forEach{require(File(stage,it).isFile){"备份缺少附件：${File(it).name}"}}
            val detached=bundle.data.wrong.count{w->bundle.data.images.any{it.id==w.evidenceId && "evidence/${it.fileName}" in omitted}}
            val note=buildString{
                if(!checksumFile.isFile)append("这是升级前保存在应用内部的安全副本，原文件会保留。它没有新版校验清单，只读取应用自己目录里的 before-restore 压缩包。")
                if(omitted.isNotEmpty()){
                    if(isNotEmpty())append(" ")
                    append("这是缺损的恢复前副本，缺少附件：${omitted.take(8).joinToString("、")}${if(omitted.size>8)" 等 ${omitted.size} 项" else ""}。可以恢复其余学习记录；缺少的附件不会被编造。")
                    if(detached>0)append("有 $detached 道错题指向缺失图片，恢复时保留错题正文和作答历史，并解除图片关联。")
                }
            }
            return RestorePreview(stage,bundle,note,omitted)
        } catch(e: Exception) { stage.deleteRecursively();if(e is CancellationException)throw e;throw IllegalArgumentException("无法恢复：${e.message}",e) }
    }

    internal fun validate(s: StudySnapshot) = BackupRules.validate(s)

    /**
     * 完整安全副本与外部备份同一格式，可被恢复入口直接读取。缺损副本单独标记，并写明缺哪些附件。
     *
     * 未完成产物先写 `.part`，写完并自检通过后才改名成正式 `.zip`（协议 §3.2）：
     * 半截 ZIP 不会被当成可恢复副本出现在恢复入口里。
     * 写之前先按实际附件长度预检可用空间，空间不足在替换当前档案之前明确失败（协议 §2）。
     */
    private suspend fun exportSafety(file: File, sequence: Long) {
        val s=repo.snapshot()
        val evidenceNames=(s.images.map{it.fileName}+s.courses.map{it.attachment}.filter{it.isNotBlank()}).distinct()
            .map{name->"evidence/$name" to File(repo.evidenceDir,name)}
        val pdfNames=s.pdfBackupMaterials().map{m->BackupPaths.pdf(m.fileName) to File(File(repo.context.filesDir,"pdf-materials"),m.fileName)}
        val chatNames=s.chatAttachmentNames().map{name->BackupPaths.chat(name) to File(File(repo.context.filesDir,"chat-files"),name)}
        val names=evidenceNames+pdfNames+chatNames
        val readable=names.mapNotNull{(archive,source)->source.takeIf{it.isFile && source.name==File(archive).name}?.let{archive to it}}
        val missing=names.map{it.first}.filter{archive->readable.none{it.first==archive}}
        val part=File(file.parentFile,file.name+SAFETY_PART_SUFFIX)
        try {
            val attachmentBytes=readable.sumOf{it.second.length()}
            val available=file.parentFile?.usableSpace?:0L
            BackupLimits.checkFreeSpace(attachmentBytes+4*BackupLimits.MAX_METADATA_BYTES,available)
            writeArchive(part,s,readable,missing,privateSafety=true,sequence=sequence)
            // 自检读的是还没改名的 .part，用私有信任读回；改名前它已经带上内部标记。
            discard(preview(Uri.fromFile(part),privateTrust=true))
            require(part.renameTo(file)){"恢复前安全副本改名失败：${file.name}"}
        } catch(e:Exception) {part.delete();throw e}
    }

    /** 只清理本应用自己命名的未完成安全副本残留；不做全目录清理。 */
    private fun cleanSafetyPartials() {
        repo.context.filesDir.listFiles()?.filter{it.isFile && it.name.startsWith("before-restore-") && it.name.endsWith(".zip$SAFETY_PART_SUFFIX")}?.forEach{it.delete()}
    }

    /** 恢复偏好后同步真实后台调度：提醒开关/小时与顺延任务都必须按最终偏好重建。 */
    private suspend fun resyncSchedules() {
        val prefs=repo.context.settings.data.first()
        val enabled=prefs[booleanPreferencesKey("reminders")] ?: false
        val hour=prefs[intPreferencesKey("reminderHour")] ?: 19
        cn.yanxu.study.ui.ReminderWorker.schedule(repo.context,enabled,hour)
        // 2026-11-02（A17）：恢复后课表提醒队列也必须按最终偏好重建。
        // 恢复前的队列已经被清掉，不重建就等于当天没有课表提醒。
        val scheduleEnabled=prefs[booleanPreferencesKey(cn.yanxu.study.ui.ScheduleAwareReminderWorker.KEY)] ?: false
        cn.yanxu.study.ui.ScheduleAwareReminderWorker.schedule(repo.context,scheduleEnabled,hour)
        cn.yanxu.study.ui.TaskRolloverWorker.schedule(repo.context,cn.yanxu.study.ui.TaskRolloverWorker.enabled(repo.context))
    }

    suspend fun restore(preview: RestorePreview) {
        // 预览暂存已被丢弃或失效时直接说清楚，不要等到复制附件时才报一串路径错误。
        require(preview.staging.isDirectory) { "这次恢复预览已经失效，请重新选择备份文件再恢复" }
        val created=mutableListOf<File>()
        var oldPreferences:String?=null
        var committed=false
        var operationSafety:File?=null
        var rollbackFailed=false
        try {
            // 上一次被中断留下的未完成产物不是可恢复副本，先清掉再开始（协议 §3.2）。
            cleanSafetyPartials()
            oldPreferences=repo.exportPreferences()
            // Keep a local safety backup before replacing any existing records.
            val sequence=SafetySequence(repo.context).next()
            val safety=File(repo.context.filesDir,BackupSafetyPolicy.fileName(sequence,System.currentTimeMillis(),UUID.randomUUID().toString()))
            operationSafety=safety
            exportSafety(safety,sequence)
            val omitted=preview.omittedAttachments.toSet()
            val raw=preview.bundle.data
            val evidence=(raw.images.map{it.fileName}+raw.courses.map{it.attachment}.filter{it.isNotBlank()}).distinct()
                .filter{"evidence/$it" !in omitted}
            val pdfs=raw.pdfBackupMaterials().map{
                require(File(it.fileName).name==it.fileName && it.fileName.isNotBlank()){"无效 PDF 文件名"}
                it.fileName
            }.filter{BackupPaths.pdf(it) !in omitted}
            val chats=raw.chatAttachmentNames().filter{
                require(File(it).name==it && it.isNotBlank()){"无效会话附件文件名"}
                BackupPaths.chat(it) !in omitted
            }
            val renamed=mutableMapOf<String,String>()
            evidence.forEach { old ->
                val new="${UUID.randomUUID()}.${old.substringAfterLast('.',"jpg")}"
                renamed["evidence/$old"]=new
                File(repo.evidenceDir,new).also{created+=it;copyFile(File(preview.staging,"evidence/$old"),it)}
            }
            val pdfDir=File(repo.context.filesDir,"pdf-materials").apply{mkdirs()}
            pdfs.forEach { old ->
                val new="${UUID.randomUUID()}.pdf"
                renamed[BackupPaths.pdf(old)]=new
                File(pdfDir,new).also{created+=it;copyFile(File(preview.staging,BackupPaths.pdf(old)),it)}
            }
            val chatDir=File(repo.context.filesDir,"chat-files").apply{mkdirs()}
            chats.forEach { old ->
                val new="${UUID.randomUUID()}.${old.substringAfterLast('.',"jpg")}"
                renamed[BackupPaths.chat(old)]=new
                File(chatDir,new).also{created+=it;copyFile(File(preview.staging,BackupPaths.chat(old)),it)}
            }
            val s=raw.let { source->
                val images=source.images.filter{img->"evidence/${img.fileName}" !in omitted}
                    .map { img->img.copy(fileName=renamed.getValue("evidence/${img.fileName}")) }
                val imageIds=images.map{it.id}.toSet()
                source.copy(
                    images=images,
                    courses=source.courses.map{c->when{
                        c.attachment.isBlank()->c
                        "evidence/${c.attachment}" in omitted->c.copy(attachment="")
                        else->c.copy(attachment=renamed.getValue("evidence/${c.attachment}"))
                    }},
                    wrong=source.wrong.map{w->if(w.evidenceId!=null && w.evidenceId !in imageIds)w.copy(evidenceId=null) else w},
                    versions=rewriteChatRecords(rewritePdfRecords(source.versions,renamed,omitted),renamed,omitted)
                )
            }
            File(preview.staging,"preferences.json").takeIf{it.exists()}?.let{repo.restorePreferences(it.readText())}
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
              repo.db.withTransaction {
                val d=repo.dao
                d.clearVersions(); d.clearTasks(); d.clearNodes(); d.clearSubjects(); d.clearCourses(); d.clearAvailability(); d.clearReflections(); d.clearExams(); d.clearProfiles(); d.clearGoals()
                d.put(s.profile); d.put(s.goal); d.putSubjects(s.subjects); d.putNodes(s.nodes); d.putTasks(s.tasks); d.putAssignments(s.assignments)
                d.putSessions(s.sessions); d.putImages(s.images); d.putAttempts(s.attempts); d.putWrong(s.wrong); d.putReviews(s.reviews); d.putMastery(s.mastery)
                d.putCourses(s.courses); d.putAvailability(s.availability); d.putReflections(s.reflections); d.putExams(s.exams); d.putVersions(s.versions)
                repo.initialize(includePersonalSchedule=false)
            }
              committed=true
            }
            resyncSchedules()
            val referenced=(s.images.map{it.fileName}+s.courses.map{it.attachment}).toSet()
            repo.evidenceDir.listFiles()?.filter{it.isFile && it.name !in referenced}?.forEach{it.delete()}
            val referencedPdf=s.pdfBackupMaterials().map{it.fileName}.toSet()
            pdfDir.listFiles()?.filter{it.isFile && it.extension=="pdf" && it.name !in referencedPdf}?.forEach{it.delete()}
            val referencedChat=s.chatAttachmentNames().toSet()
            chatDir.listFiles()?.filter{it.isFile && it.name !in referencedChat}?.forEach{it.delete()}
            // 已提交：保留本轮副本，更早的按约定收敛（协议 §3.4）。
            convergeSafetyCopies(safety)
            discard(preview)
        } catch(e: Exception) {
            if(!committed)try {
                withContext(NonCancellable){created.forEach{it.delete()};oldPreferences?.let{repo.restorePreferences(it);resyncSchedules()}}
            } catch(rollback:Exception) { rollbackFailed=true; e.addSuppressed(rollback) }
            // 本轮已校验完整的安全副本是"恢复前原档案"的完整快照：失败或取消都要保留，
            // 它的数量当场收敛到约定上限，不依赖下一次成功恢复（协议 §3.4）。
            runCatching { convergeSafetyCopies(operationSafety) }.onFailure { cleanup -> e.addSuppressed(cleanup) }
            // 恢复失败也要释放预览暂存：里面是全部附件的解压副本。
            // 应用的缓存清理只删可重建缓存、明确保留 restore-*，不释放就会一直堆在应用缓存里。
            runCatching { discard(preview) }
            // 回滚失败时本轮安全副本是唯一的恢复依据，必须保留，并说明它在哪里（协议 §3.4）。
            if(rollbackFailed)throw IllegalStateException(
                "恢复失败且回滚未完成：恢复前安全副本 ${operationSafety?.name} 已保留在应用私有目录，可用它恢复原档案。原错误：${e.message}",e)
            throw e
        }
    }

    /**
     * 有效安全副本按约定数量收敛：本轮副本永远保留，其余按序号降序补到上限。
     * 序号取自副本自己的名字，不看文件时间，因此时钟回拨或文件时间异常不会挤掉本轮有效副本。
     * 只处理应用私有目录里**本应用当前命名**（带序号）的副本：升级前旧格式副本是可能唯一的恢复依据，
     * 不由本应用自动删除。不做全目录清理（协议 §3.4、§3.5）。
     */
    private fun convergeSafetyCopies(current: File?) {
        val owned=BackupSafetyPolicy.ownedCopies(repo.context.filesDir.listFiles().orEmpty().toList())
        val kept=BackupSafetyPolicy.selectRetained(owned,current)
        owned.filterNot{candidate->kept.any{it.file==candidate.file}}.forEach{it.file.delete()}
    }

    suspend fun exportProgress(uri: Uri) {
        val s=repo.snapshot()
        val root=JsonObject().apply {
            addProperty("format","yanxu-progress"); addProperty("version",1)
            add("data",repo.gson.toJsonTree(s.copy(
                images=emptyList(),
                profiles=listOf(s.profile.copy(name="")),
                // 进度 JSON 不是完整备份；不把对话正文/附件元数据混进去，避免被误当作可恢复备份。
                versions=s.versions.filterNot{it.id.startsWith("chat-session:") || it.id.startsWith("chat-msg:")}.map{it.copy(undoJson="")}
            )))
            add("planTemplate",JsonObject().apply { addProperty("format","yanxu-plan"); addProperty("version",2); add("tasks",cn.yanxu.study.engine.FoundationHorizon.exportPlanTasks(s)) })
        }
        val temp=File(repo.context.cacheDir,"progress-${UUID.randomUUID()}.json")
        try {
            temp.writeText(repo.gson.toJson(root), Charsets.UTF_8)
            publishVerified(uri, temp)
        } finally { temp.delete() }
    }

    suspend fun previewPlan(uri: Uri, acceptOverBudget: Boolean=false): ImportedPlan {
        val text=repo.context.contentResolver.openInputStream(uri)!!.use { input -> val b=input.readBounded(2*1024*1024+1); require(b.size<=2*1024*1024); b.toString(Charsets.UTF_8) }
        val root=JsonParser.parseString(text).asJsonObject
        require(root.keySet()==setOf("format","version","tasks") && root["format"].isJsonPrimitive && root["format"].asJsonPrimitive.isString && root["format"].asString=="yanxu-plan" && root["version"].isJsonPrimitive && root["version"].asJsonPrimitive.isNumber) { "计划格式或版本错误" }
        val protocol=when(root["version"].asBigDecimal.stripTrailingZeros().compareTo(java.math.BigDecimal.ONE)){
            0->1
            else->if(root["version"].asBigDecimal.stripTrailingZeros().compareTo(java.math.BigDecimal.valueOf(2))==0)2 else 0
        }
        require(protocol==1 || protocol==2) { "计划格式或版本错误" }
        val s=repo.snapshot(); val tasks=mutableListOf<LearningTask>(); val slots=mutableListOf<TaskAssignment>()
        val from=LocalDate.now(); val last=LocalDate.parse(s.goal.examDate).plusDays(180)
        val newRecords=s.mastery.filter{it.state in 2..4}.map{it.nodeId}.toMutableSet()
        val existing=s.tasks.filterNot { canReplace(it,s,from) }
        val base=s.copy(tasks=existing,assignments=s.assignments.filter { a->existing.any{it.id==a.taskId} })
        val entries=root.getAsJsonArray("tasks").toList().sortedBy { it.asJsonObject["date"].asString }
        require(entries.size in 1..1000)
        entries.forEach { entry ->
            val o=entry.asJsonObject
            val required=if(protocol==1)setOf("id","nodeId","date","title","minutes","startMinute","difficulty","source") else setOf("id","nodeId","date","title","minutes","startMinute","difficulty","source","kind")
            require(o.keySet()==required) { "任务字段不符合 schema" }
            listOf("id","nodeId","date","title","source").forEach { key->require(o[key].isJsonPrimitive && o[key].asJsonPrimitive.isString) { "$key 必须为字符串" } }
            if(protocol==2)require(o["kind"].isJsonPrimitive && o["kind"].asJsonPrimitive.isString) { "kind 必须为字符串" }
            listOf("minutes","startMinute","difficulty").forEach { key -> require(o[key].asJsonPrimitive.isNumber && o[key].asBigDecimal.stripTrailingZeros().scale()<=0) }
            val id=o["id"].asString; val node=s.nodes.firstOrNull { it.id==o["nodeId"].asString } ?: error("知识点引用不存在")
            val date=LocalDate.parse(o["date"].asString); val length=o["minutes"].asInt; val start=o["startMinute"].asInt
            planTaskIdError(id, existing.any{it.id==id} || tasks.any{it.id==id})?.let { error(it) }
            require(!date.isBefore(from) && !date.isAfter(last) && TaskLimits.valid(length) && o["difficulty"].asInt in 1..3 && o["title"].asString.isNotBlank())
            require(node.prerequisites.split(',').filter{it.isNotBlank()}.all { p -> p in newRecords || tasks.any{it.nodeId==p && it.date<date.toString()} }) { "前置知识未安排" }
            val combined=base.copy(assignments=base.assignments+slots,tasks=base.tasks+tasks)
            require(Planner.freeSlots(combined,date).any { start>=it.start && start+length<=it.end }) { "时间冲突或超出可学习时段" }
            val prior=(base.tasks+tasks).filter{it.date==date.toString()}
            val dayTotal=prior.dayTotalMinutes(date.toString())+length
            val done=prior.filter{it.status in setOf("已完成","等待复习")}.distinctBy{it.id}.sumOf{it.minutes}
            val open=prior.occupiedMinutes(date.toString())
            val budget=Planner.suggestedMinutes(s,date)
            val remain=(budget-(dayTotal-length)).coerceAtLeast(0)
            if(!acceptOverBudget)require(dayTotal<=budget) { "$date 全天已有 ${dayTotal-length} 分钟（已完成 $done，未完成 $open），再加 $length 分钟是 $dayTotal，额度 $budget，剩余可加 $remain。不会静默加量。" }
            val kind=planTaskKind(protocol, if(protocol==2)o["kind"].asString else null, o["source"].asString)
            require((base.tasks+tasks).none{it.date==date.toString() && it.nodeId==node.id && it.kind=="自定义"})
            tasks+=LearningTask(id,node.id,date.toString(),o["title"].asString,length,kind,difficulty=o["difficulty"].asInt,customSource=o["source"].asString)
            slots+=TaskAssignment(id,id,date.toString(),start,start+length)
        }
        return ImportedPlan(tasks,slots,s.tasks.filter{canReplace(it,s,from)}.map{it.id},fingerprint(s))
    }

    private fun canReplace(t:LearningTask,s:StudySnapshot,from:LocalDate)=s.replaceable(t,from)

    suspend fun applyPlan(p: ImportedPlan) = repo.db.withTransaction {
        val s=repo.snapshot()
        require(p.fingerprint==fingerprint(s)){"课表或学习记录已变化，请重新预览计划"}
        val replace=s.tasks.filter{it.id in p.replacedIds}
        require(replace.all{canReplace(it,s,LocalDate.now())}){"记录已变化，请重新预览"}
        require(p.tasks.all { t->s.tasks.none { it.id==t.id && it !in replace } }) { "记录已变化，请重新预览" }
        val dates=(replace.map{it.date}+p.tasks.map{it.date}).distinct()
        val undo=PlanUndo(p.tasks.map{it.id},replace,s.assignments.filter{a->replace.any{it.id==a.taskId}},replace.map{StoredIdentity(it.id,s.identity(it))},dates.mapNotNull{s.record<ConfirmedDay>("confirmed-day:$it")},2)
        repo.removeCommitments(replace)
        replace.forEach{repo.dao.deleteTask(it.id)}
        repo.dao.putTasks(p.tasks); repo.dao.putAssignments(p.assignments)
        p.tasks.forEach{t->
            val unit=cn.yanxu.study.engine.FoundationHorizon.sourceField(t.customSource,"单元")
            val origin=if(t.id.startsWith("h6:") && unit.isNotBlank()) cn.yanxu.study.engine.FoundationHorizon.ORIGIN else "import"
            val parts=unit.split('#')
            val step=parts.getOrNull(2)?.toIntOrNull() ?: parts.getOrNull(1)?.toIntOrNull() ?: 1
            repo.putRecord("task-identity:${t.id}",TaskIdentity(origin, if(origin=="import") "" else unit, step))
        }
        repo.confirmDay(LocalDate.now())
        repo.dao.putVersions(listOf(StudyPlanVersion(UUID.randomUUID().toString(),System.currentTimeMillis(),1,"导入 ${p.tasks.size} 项任务",repo.gson.toJson(undo))))
    }

    suspend fun undoPlan(acceptOverBudget: Boolean=false) = repo.db.withTransaction {
        val s=repo.snapshot(); val v=s.versions.firstOrNull{it.undoJson.isNotEmpty()} ?: error("没有可撤销的计划")
        val undo=repo.gson.fromJson(v.undoJson,PlanUndo::class.java)
        require(s.tasks.filter { it.id in undo.importedIds }.all { canReplace(it,s,LocalDate.now()) }) { "导入的任务已有学习记录，不能撤销覆盖" }
        val legacy=undo.schema<2 || undo.identities==null
        if(legacy && undo.importedIds.any{id->undo.tasks.any{it.id==id}}) error("这份撤销记录没有保存任务来源。相同任务编号不能猜测恢复，请保留当前导入计划。")
        val base=s.copy(tasks=s.tasks.filterNot{it.id in undo.importedIds},assignments=s.assignments.filterNot{it.taskId in undo.importedIds})
        var checked=base
        undo.assignments.forEach{a->require(Planner.freeSlots(checked,LocalDate.parse(a.date)).any{a.startMinute>=it.start && a.endMinute<=it.end}){"原计划与当前课表或休息冲突，请先调整课表"};checked=checked.copy(assignments=checked.assignments+a,tasks=checked.tasks+undo.tasks.filter{it.id==a.taskId})}
        val restored=(s.tasks.filter{it.id !in undo.importedIds}+undo.tasks).distinctBy{it.id}
        if(!acceptOverBudget){
            val touched=(undo.tasks.map{it.date}+s.tasks.filter{it.id in undo.importedIds}.map{it.date}).distinct()
            touched.forEach{date->
                val before=s.tasks.dayTotalMinutes(date)
                val after=restored.dayTotalMinutes(date)
                if(after>before){
                    val budget=Planner.suggestedMinutes(s,LocalDate.parse(date))
                    if(after>budget) throw UndoBudgetException(date,after,budget)
                }
            }
        }
        undo.importedIds.forEach { repo.dao.deleteTask(it) }
        repo.dao.putTasks(undo.tasks); repo.dao.putAssignments(undo.assignments)
        val restoredIds=undo.tasks.map{it.id}.toSet(); val imported=undo.importedIds.toSet()
        undo.identities.orEmpty().forEach{repo.putRecord("task-identity:${it.taskId}",it.identity)}
        undo.importedIds.filter{it !in restoredIds}.forEach{repo.dao.deleteVersion("task-identity:$it")}
        undo.confirmed.orEmpty().forEach{before->
            val current=s.record<ConfirmedDay>("confirmed-day:${before.date}")
            val kept=current?.taskIds.orEmpty().filter{it !in imported && it !in restoredIds}
            val back=before.taskIds.filter{it in restoredIds}
            repo.putRecord("confirmed-day:${before.date}",ConfirmedDay(before.date,(back+kept).distinct()))
        }
        repo.dao.putVersions(listOf(v.copy(description="已撤销：${v.description}",undoJson="")))
    }

    /** C39：只读检查用户选定的备份。校验完成后立即释放临时预览，不恢复、不覆盖。 */
    suspend fun inspect(uri: Uri): BackupHealth {
        val resolver = repo.context.contentResolver
        var name = "所选备份"
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIndex = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = c.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (nameIndex >= 0 && !c.isNull(nameIndex)) name = c.getString(nameIndex)
                    if (sizeIndex >= 0 && !c.isNull(sizeIndex)) size = c.getLong(sizeIndex)
                }
            }
        }
        // 先确认系统仍能打开这个位置；不能只看文件名或 ZIP 大小。
        resolver.openInputStream(uri)?.use { it.read() } ?: error("这个位置现在打不开，不能确认备份可用")
        val preview = preview(uri)
        return try {
            val s = preview.bundle.data
            BackupHealth(
                name = name,
                bytes = size,
                exportedAt = java.time.Instant.ofEpochMilli(preview.bundle.exportedAt)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString().take(19),
                tasks = s.tasks.size,
                attempts = s.attempts.size,
                images = s.images.size,
                wrong = s.wrong.size,
                missingAttachments = preview.omittedAttachments,
                checksumVerified = true,
                accessible = true,
                scope = "已通过 checksums.json、data.json 和附件清单的只读校验；预览临时文件在检查后释放。没有恢复覆盖当前数据。",
                note = preview.safetyNote
            )
        } finally {
            preview.staging.deleteRecursively()
        }
    }
}

data class BackupHealth(
    val name: String,
    val bytes: Long,
    val exportedAt: String,
    val tasks: Int,
    val attempts: Int,
    val images: Int,
    val wrong: Int,
    val missingAttachments: List<String>,
    val checksumVerified: Boolean,
    val accessible: Boolean,
    val scope: String,
    val note: String = ""
)



