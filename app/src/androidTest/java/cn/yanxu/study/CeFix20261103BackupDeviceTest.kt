package cn.yanxu.study

import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.stream.JsonWriter
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import java.util.zip.GZIPOutputStream

/** Destructive synthetic fixture: only the explicitly owned ce-fix emulator is accepted.
 * No ignored snapshot fields. Allowed differences are attachment basenames (resolved to
 * actual byte SHA-256), JSON object order, top-level database row order, ZIP timestamps,
 * BackupBundle.exportedAt, and private before-restore safety-copy names/sequence.
 * Safety copies/WorkManager internals are outside the exported StudySnapshot/preferences.
 * 25ms memory polling is a sampled maximum; it is not an exact process peak.
 */
@RunWith(AndroidJUnit4::class)
class CeFix20261103BackupDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val repo get() = app.repository
    private val args get() = InstrumentationRegistry.getArguments()
    private val runId get() = args.getString("runId").orEmpty().also {
        require(Regex("[A-Za-z0-9_-]{1,80}").matches(it)) { "Supply a unique safe runId" }
    }
    private val out get() = File(app.filesDir, "ce-fix-20261103/$runId").apply { mkdirs() }
    private val fixedTime = 1_790_000_000_000L
    private val date = "2026-11-03"

    private fun fileSha(file: File): String = file.inputStream().use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        digest.digest().joinToString("") { "%02x".format(it) }
    }
    private fun write(name: String, value: JSONObject) = File(out, name).writeText(value.toString(2), Charsets.UTF_8)
    private fun identity(): JSONObject {
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode
            else @Suppress("DEPRECATION") info.versionCode.toLong()
        return JSONObject().put("runId", runId).put("sdk", Build.VERSION.SDK_INT)
            .put("model", Build.MODEL).put("fingerprint", Build.FINGERPRINT)
            .put("avd", DeviceGuard.avdName()).put("serial", DeviceGuard.serialNumber())
            .put("package", app.packageName).put("versionName", info.versionName.orEmpty())
            .put("versionCode", code)
            .put("maxJavaHeapBytes", Runtime.getRuntime().maxMemory())
            .put("javaTimezone", java.time.ZoneId.systemDefault().id)
            .put("javaDateTime", java.time.ZonedDateTime.now().toString())
            .put("debuggable", app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
    }

    /** One row at a time into the digest; no complete canonical snapshot/string retained. */
    private fun canonicalDigest(value: JsonElement, names: Map<String, String> = emptyMap()): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val sink = object : OutputStream() { override fun write(b: Int) = Unit; override fun write(b: ByteArray, off: Int, len: Int) = Unit }
        fun emit(writer: JsonWriter, element: JsonElement, field: String = "") {
            when {
                element.isJsonNull -> writer.nullValue()
                element.isJsonObject -> {
                    writer.beginObject()
                    element.asJsonObject.entrySet().sortedBy { it.key }.forEach { writer.name(it.key); emit(writer, it.value, it.key) }
                    writer.endObject()
                }
                element.isJsonArray -> { writer.beginArray(); element.asJsonArray.forEach { emit(writer, it) }; writer.endArray() }
                element.asJsonPrimitive.isString -> writer.value(if (field in setOf("fileName", "attachment")) names[element.asString] ?: element.asString else element.asString)
                else -> writer.jsonValue(element.toString())
            }
        }
        JsonWriter(OutputStreamWriter(DigestOutputStream(sink, digest), Charsets.UTF_8)).use { writer ->
            writer.setHtmlSafe(true)
            emit(writer, value)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun differences(expected: JSONObject, actual: JSONObject): List<String> {
        val keys = (expected.keys().asSequence().toSet() + actual.keys().asSequence().toSet()).sorted()
        return keys.filter { key -> expected.optString(key, "<missing>") != actual.optString(key, "<missing>") }
    }

    private fun checkerSelfTest() {
        val positive = JSONObject().put("tasks:x", "abc").put("attachments:a", "def")
        val wrong = JSONObject(positive.toString()).put("attachments:a", "changed")
        val missing = JSONObject(positive.toString()).apply { remove("tasks:x") }
        val outcomes = listOf(differences(positive, JSONObject(positive.toString())).isEmpty(),
            differences(positive, wrong) == listOf("attachments:a"), differences(positive, missing) == listOf("tasks:x"))
        write("checker-selftest.json", JSONObject().put("expected", 3).put("read", outcomes.size)
            .put("passed", outcomes.count { it }).put("omitted", 0))
        check(outcomes.all { it }) { "Manifest checker positive/negative/missing self-test failed" }
    }

    private fun png(file: File, color: Int) {
        file.parentFile!!.mkdirs()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try { bitmap.eraseColor(color); file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
        finally { bitmap.recycle() }
    }

    private suspend fun seed() {
        app.database.clearAllTables()
        repo.initialize(includePersonalSchedule = false)
        repo.initialize(includePersonalSchedule = false)
        val base = repo.snapshot()
        repo.dao.put(base.profile.copy(name = "CE synthetic backup", onboarded = true, startDate = "2026-10-12", semesterStart = "2026-09-07"))
        repo.dao.put(base.goal.copy(examDate = "2027-12-25", provisional = true))
        repo.putRecord(PERSONAL_TIMETABLE_VERSION, "ce-fixed-no-personal-schedule")
        val node = base.nodes.first()
        val task = LearningTask("ce-b-task", node.id, date, "合成备份任务", 45, "备份验收", "学习中", steps = 5, note = "稳定笔记")
        repo.dao.putTasks(listOf(task))
        repo.dao.putAssignments(listOf(TaskAssignment("ce-b-assignment", task.id, date, 540, 585, true)))
        repo.dao.putSessions(listOf(LearningSession("ce-b-session", task.id, date, 1812, fixedTime)))
        repo.dao.putAttempts(listOf(PracticeAttempt("ce-b-attempt", task.id, node.id, date, 80, 0, "知识点小测", "合成独立作答原文")))
        repo.dao.putExams(listOf(MockExam("ce-b-exam", date, "数学", "合成", 2026, 118f, 150, 152, "专题", true, true, "计算")))
        repo.dao.putReviews(listOf(ReviewSchedule(node.id, "2026-11-05", 1)))
        repo.dao.putMastery(listOf(MasteryRecord(node.id, 2, 80, 0, date, 1, "独立合成证据")))
        val evidence = File(repo.evidenceDir, "ce-backup.png")
        png(evidence, Color.BLUE)
        repo.dao.putImages(listOf(EvidenceImage("ce-b-image", task.id, evidence.name, fixedTime, "合成证据", mime = "image/png")))
        repo.dao.putCourses(listOf(CourseSchedule("ce-b-course", "合成课程", 2, 840, 900, attachment = evidence.name)))
        repo.dao.putReflections(listOf(DailyReflection(date, "合成理解", "合成难点", "次日独立复测", 3)))
        repo.dao.putWrong(listOf(WrongQuestion("ce-b-wrong", task.id, node.id, "ce-b-image", "计算", "合成错因", "合成题面与原解", "2026-11-05")))
        repo.putRecord("wrong-meta:ce-b-wrong", WrongMeta("ce-b-wrong", task.id, node.id, statement = "合成题面", userAnswer = "用户独立订正", aiAnswer = "未作真实调用"))
        repo.putRecord("task-note-draft:${task.id}", "合成笔记草稿\n必须逐字段保持")
        repo.putRecord("ce-b-config", mapOf("enabled" to true, "target" to "2027-03-31", "items" to listOf(1, 2, 3)))
        val questions = (0..4).map { i -> cn.yanxu.study.engine.QuizQuestion("ce-b-q-$i", "合成备份题：$i+1=?", (1..4).map { (i + it).toString() }, listOf(0), "仅供合成数据恢复身份核对", applied = false, coversCurrent = true, difficulty = 2) }
        repo.putRecord("task-quiz:${task.id}", TaskQuizBinding(assessmentId = "ce-b-assessment", fingerprint = "ce-b-fingerprint", objective = "合成小测快照", questions = questions, unitId = "${node.id}#0"))
        val quizResult = cn.yanxu.study.engine.QuizResult(questions = questions, selections = (0..4).map { if (it == 4) listOf(1) else listOf(0) }, independence = 0, submittedAt = fixedTime, sessionId = "ce-b-quiz-session")
        quizResult.validate()
        repo.dao.putAttempts(listOf(PracticeAttempt("ce-b-attempt", task.id, node.id, date, quizResult.accuracy, 0, "知识点小测", cn.yanxu.study.engine.QuizResult.PREFIX + repo.gson.toJson(quizResult))))
        repo.dao.putWrong(listOf(WrongQuestion("ce-b-wrong", task.id, node.id, "ce-b-image", "计算", "合成错因", WRONG_SNAPSHOT_PREFIX + repo.gson.toJson(QuizWrongSnapshot(questions.last(), listOf(QuizWrongAttempt(date, listOf(1), questions.last().options)))), "2026-11-05")))
        repo.putRecord("paper-exam:${task.id}", cn.yanxu.study.engine.PaperExamSession(task.id, "数学", "合成", 2026, 180, listOf(cn.yanxu.study.engine.PaperExamGroup("合成题组", 180, 118, 150, true, 1812)), fixedTime))
        val pdf = File(File(app.filesDir, PdfLimits.DIRECTORY).apply { mkdirs() }, "ce-backup.pdf")
        val document = PdfDocument()
        try { val page = document.startPage(PdfDocument.PageInfo.Builder(300, 400, 1).create()); page.canvas.drawColor(Color.WHITE); page.canvas.drawText("CE SYNTHETIC PDF", 20f, 50f, android.graphics.Paint()); document.finishPage(page); pdf.outputStream().use { document.writeTo(it) } }
        finally { document.close() }
        repo.putRecord("pdf-materials", listOf(PdfMaterial("ce-b-pdf", "合成PDF", pdf.name, 1, fixedTime)))
        val chat = File(File(app.filesDir, "chat-files").apply { mkdirs() }, "ce-chat.png")
        png(chat, Color.RED)
        repo.saveChatSession(ChatSession("ce-b-chat", "合成对话", fixedTime, fixedTime,
            messages = listOf(ChatMessage("ce-b-message", ChatMessage.USER, "合成消息，不发送服务", at = fixedTime,
                attachments = listOf(ChatAttachment("ce-b-chat-file", chat.name, "image/png", chat.length(), "合成红图")))), draft = "合成未发送草稿"))
        repo.restorePreferences("""{"settings":{"theme":"dark","reminders":false,"scheduleAwareReminders":false,"roast-rollover":false,"reminderHour":19},"motivation":{"notification-asked":false,"ce-b-note":"合成偏好"}}""")
        repeat(13) { i ->
            val marker = "CE-B-MATERIAL-$i"
            repo.saveTextMaterial("合法近上限 $i", "<".repeat(TextMaterialLimits.MAX_TEXT_CHARS - marker.length) + marker, id = "ce-b-material-$i")
        }
        val saved = repo.snapshot()
        check(saved.textMaterials().size == 13)
        saved.textMaterials().forEach { material ->
            check(material.text.length <= TextMaterialLimits.MAX_TEXT_CHARS)
            check(repo.gson.toJson(material).toByteArray(Charsets.UTF_8).size <= TextMaterialLimits.MAX_RECORD_BYTES)
        }
        check(saved.textMaterialBytes() <= TextMaterialLimits.MAX_TOTAL_BYTES)
        BackupRules.validate(saved)
        File(out, "fixture-input.json").writer(Charsets.UTF_8).use { repo.gson.toJson(saved, it) }
        File(out, "fixture-preferences.json").writeText(repo.exportPreferences(), Charsets.UTF_8)
        val fixtures = File(out, "fixture-attachments").apply { mkdirs() }
        evidence.copyTo(File(fixtures, "evidence.png"), overwrite = false)
        pdf.copyTo(File(fixtures, "material.pdf"), overwrite = false)
        chat.copyTo(File(fixtures, "chat.png"), overwrite = false)
    }

    /** SHA each complete entity, not a count or marker. No database columns are stripped. */
    private suspend fun manifest(capture: String? = null): JSONObject {
        val s = repo.snapshot()
        if (capture != null) File(out, "$capture-snapshot.json.gz").outputStream().use { stream ->
            OutputStreamWriter(GZIPOutputStream(stream), Charsets.UTF_8).use { writer -> repo.gson.toJson(s, writer) }
        }
        val files = linkedMapOf<String, File>()
        s.images.forEach { files["image:${it.id}"] = File(repo.evidenceDir, it.fileName) }
        s.courses.filter { it.attachment.isNotBlank() }.forEach { files["course:${it.id}"] = File(repo.evidenceDir, it.attachment) }
        s.pdfBackupMaterials().forEach { files["pdf:${it.id}"] = File(File(app.filesDir, PdfLimits.DIRECTORY), it.fileName) }
        s.chatSessions().forEach { session ->
            (session.messages.flatMap { it.attachments } + session.draftAttachments).forEach { attachment ->
                files["chat:${session.id}:${attachment.id}"] = File(File(app.filesDir, "chat-files"), attachment.fileName)
            }
        }
        val names = linkedMapOf<String, String>()
        val result = JSONObject()
        val attachmentIndex = JSONArray()
        files.entries.forEachIndexed { index, (id, file) ->
            check(file.isFile) { "Missing attachment $id ${file.name}" }
            val digest = fileSha(file)
            names[file.name] = "ATTACHMENT_SHA256:$digest"
            result.put("attachment:$id", "$digest:${file.length()}")
            if (capture != null) {
                val artifact = "$capture-attachments/$index.bin"
                val dest = File(out, artifact).apply { parentFile!!.mkdirs() }
                file.copyTo(dest, overwrite = false)
                attachmentIndex.put(JSONObject().put("identity", id).put("fileName", file.name).put("bytes", file.length()).put("sha256", digest).put("artifact", artifact))
            }
        }
        if (capture != null) write("$capture-attachment-index.json", JSONObject().put("files", attachmentIndex))
        fun rows(table: String, values: List<Any>) {
            values.forEach { value ->
                val tree = repo.gson.toJsonTree(value).asJsonObject
                val id = tree.get("id")?.asString ?: tree.get("nodeId")?.asString ?: tree.get("date")?.asString ?: error("No row identity $table")
                if (table == "versions") {
                    val description = tree.get("description").asString
                    val parsed = runCatching { JsonParser.parseString(description) }.getOrNull()
                    if (parsed != null) tree.add("description", parsed)
                }
                val key = "$table:$id"
                check(!result.has(key)) { "Duplicate identity $key" }
                val mayRename = table in setOf("images", "courses") || (table == "versions" && (id == "pdf-materials" || id.startsWith("chat-session:") || id.startsWith("chat-msg:")))
                result.put(key, canonicalDigest(tree, if (mayRename) names else emptyMap()))
            }
        }
        rows("profiles", s.profiles); rows("goals", s.goals); rows("subjects", s.subjects); rows("nodes", s.nodes)
        rows("tasks", s.tasks); rows("assignments", s.assignments); rows("sessions", s.sessions); rows("images", s.images)
        rows("attempts", s.attempts); rows("wrong", s.wrong); rows("reviews", s.reviews); rows("mastery", s.mastery)
        rows("courses", s.courses); rows("availability", s.availability); rows("reflections", s.reflections); rows("exams", s.exams); rows("versions", s.versions)
        val preferences = repo.exportPreferences()
        if (capture != null) File(out, "$capture-preferences.json").writeText(preferences, Charsets.UTF_8)
        result.put("preferences:all", canonicalDigest(JsonParser.parseString(preferences)))
        return result
    }

    private fun inspectZip(file: File): JSONObject = ZipFile(file).use { zip ->
        val checksums = zip.getInputStream(zip.getEntry("checksums.json") ?: error("missing checksums"))
            .bufferedReader().use { JSONObject(it.readText()) }
        val entries = zip.entries().asSequence().toList()
        check(entries.map { it.name }.distinct().size == entries.size)
        check(entries.map { it.name }.toSet() - "checksums.json" == checksums.keys().asSequence().toSet())
        val inventory = JSONArray()
        entries.forEach { entry ->
            val digest = MessageDigest.getInstance("SHA-256")
            var bytes = 0L
            zip.getInputStream(entry).use { input -> val buffer = ByteArray(64 * 1024)
                while (true) { val n = input.read(buffer); if (n < 0) break; bytes += n; digest.update(buffer, 0, n) } }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (entry.name != "checksums.json") check(checksums.getString(entry.name) == hash) { "ZIP hash mismatch ${entry.name}" }
            BackupLimits.checkEntry(entry.name, bytes)
            inventory.put(JSONObject().put("name", entry.name).put("bytes", bytes).put("sha256", hash))
        }
        JSONObject().put("archiveBytes", file.length()).put("archiveSha256", fileSha(file)).put("entries", inventory)
    }

    private fun mutateZip(source: File, target: File, missing: Boolean) {
        ZipFile(source).use { zip -> ZipOutputStream(target.outputStream()).use { outZip ->
            val victim = if (missing) "preferences.json" else zip.entries().asSequence().first { it.name.startsWith("chat-files/") }.name
            zip.entries().asSequence().forEach { entry ->
                if (missing && entry.name == victim) return@forEach
                outZip.putNextEntry(ZipEntry(entry.name))
                zip.getInputStream(entry).use { input ->
                    if (!missing && entry.name == victim) { val first = input.read(); check(first >= 0); outZip.write(first xor 1) }
                    input.copyTo(outZip)
                }
                outZip.closeEntry()
            }
        } }
    }

    @Test fun completeIdentityRestoreSeries() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        check(args.getString("ownedAvd").orEmpty().startsWith("yanxu-ce-fix-20261103-")) { "Use this batch's owned emulator" }
        val warmup = args.getString("warmup")?.toInt() ?: 3
        val formal = args.getString("formal")?.toInt() ?: 30
        require(warmup in 0..3 && formal in 1..30)
        check(!File(out, "samples.json").exists() && !File(out, "fixture-input.json").exists()) { "runId output exists; preserve prior evidence" }
        write("identity.json", identity().put("warmupPlanned", warmup).put("formalPlanned", formal))
        checkerSelfTest()
        seed()
        val expected = manifest("expected")
        write("expected-manifest.json", expected)
        val allowed = JSONArray(listOf("StudySnapshot.images[].fileName -> SHA256(actual evidence bytes)", "StudySnapshot.courses[].attachment -> SHA256(actual evidence bytes)", "StudyPlanVersion[pdf-materials].description[].fileName -> SHA256(actual PDF bytes)", "StudyPlanVersion[chat-session:*].description draftAttachments/messages attachments[].fileName -> SHA256(actual chat bytes)", "StudyPlanVersion[chat-msg:*].description.message.attachments[].fileName -> SHA256(actual chat bytes)", "JSON object order", "top-level DB row order", "ZIP timestamps", "BackupBundle.exportedAt", "private safety-copy name/sequence outside exported data"))
        val samples = JSONArray()
        val manager = BackupManager(repo)
        var lastBackup: File? = null
        fun persist() = write("samples.json", identity().put("scenario", "full-stable-identity-export-zip-preview-restore-readback")
            .put("warmup", warmup).put("expected", formal).put("allowedMetadataChanges", allowed)
            .put("identityExpectedCount", expected.length()).put("samples", samples))
        repeat(warmup + formal) { index ->
            val backup = File(out, "backup-$index.zip")
            val row = JSONObject().put("sample", index).put("warmup", index < warmup).put("ok", false).put("backupFile", backup.name)
            val stages = JSONArray(); row.put("stages", stages)
            val active = AtomicBoolean(true)
            val memory = JSONArray()
            val sampler = launch(Dispatchers.Default) {
                val am = app.getSystemService(ActivityManager::class.java)
                while (active.get()) {
                    val rt = Runtime.getRuntime()
                    val point = JSONObject().put("elapsedMs", SystemClock.elapsedRealtime())
                        .put("javaUsedBytes", rt.totalMemory() - rt.freeMemory()).put("nativeAllocatedBytes", Debug.getNativeHeapAllocatedSize())
                    runCatching { am.getProcessMemoryInfo(intArrayOf(android.os.Process.myPid())).first().totalPss }
                        .onSuccess { point.put("pssKb", it) }.onFailure { point.put("pssError", it.stackTraceToString()) }
                    synchronized(memory) { memory.put(point) }
                    delay(25)
                }
            }
            var preview: RestorePreview? = null
            var failure: Throwable? = null
            suspend fun <T> stage(name: String, block: suspend () -> T): T {
                val start = SystemClock.elapsedRealtimeNanos()
                val item = JSONObject().put("name", name).put("startedElapsedNanos", start).put("toolFingerprintStage", name.contains("identity"))
                return try { block().also { item.put("ok", true) } }
                catch (t: Throwable) { item.put("ok", false).put("exceptionType", t.javaClass.name).put("exception", t.stackTraceToString()); throw t }
                finally { item.put("elapsedMs", (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000); stages.put(item) }
            }
            val started = SystemClock.elapsedRealtimeNanos()
            try {
                stage("precondition-full-identity") { val now = manifest(); val diffs = differences(expected, now); row.put("preconditionDifferences", JSONArray(diffs)); check(diffs.isEmpty()) }
                stage("export") { manager.export(Uri.fromFile(backup), recordExport = false) }
                stage("zip-independent-checksums") { val inventory = inspectZip(backup); write("zip-$index.json", inventory); row.put("zipInventory", "zip-$index.json"); lastBackup = backup }
                preview = stage("preview") { manager.preview(Uri.fromFile(backup)) }
                stage("restore") { manager.restore(requireNotNull(preview)); preview = null }
                stage("readback-full-identity") {
                    val actual = manifest("readback-$index"); write("actual-$index.json", actual)
                    val diffs = differences(expected, actual)
                    row.put("identityRead", actual.length()).put("identityExpected", expected.length()).put("identityDifferences", JSONArray(diffs))
                    check(diffs.isEmpty()) { "Full identity differs: $diffs" }
                }
                row.put("ok", true)
            } catch (t: Throwable) { failure = t; row.put("exceptionType", t.javaClass.name).put("exception", t.stackTraceToString()) }
            finally {
                preview?.let { runCatching { manager.discard(it) } }
                active.set(false); sampler.join()
                row.put("totalMs", (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000)
                write("memory-$index.json", JSONObject().put("requestedIntervalMs", 25).put("samples", memory))
                row.put("memoryFile", "memory-$index.json").put("memorySamples", memory.length())
                samples.put(row); persist()
            }
            if (failure != null) println("CE_BACKUP_FAILED sample=$index ${failure.javaClass.name}: ${failure.message}")
        }
        val negatives = JSONArray()
        val negativeSource = lastBackup
        if (negativeSource != null && negativeSource.isFile) {
            for (kind in listOf("bad-zip", "missing-preferences", "same-length-tampered-attachment")) {
                val file = File(out, "$kind.zip")
                if (kind == "bad-zip") file.writeText("not a zip: CE synthetic") else mutateZip(negativeSource, file, kind == "missing-preferences")
                val before = manifest("negative-$kind-before")
                var accepted: RestorePreview? = null
                val error = runCatching { accepted = manager.preview(Uri.fromFile(file)) }.exceptionOrNull()
                accepted?.let { manager.discard(it) }
                val after = manifest("negative-$kind-after")
                val diffs = differences(before, after)
                negatives.put(JSONObject().put("kind", kind).put("bytes", file.length()).put("sha256", fileSha(file))
                    .put("rejected", error != null).put("exceptionType", error?.javaClass?.name.orEmpty()).put("exception", error?.stackTraceToString().orEmpty())
                    .put("identityRead", after.length()).put("identityExpected", before.length()).put("differences", JSONArray(diffs)).put("ok", error != null && diffs.isEmpty()))
                write("negative-results.json", identity().put("expected", 3).put("read", negatives.length()).put("omitted", 3 - negatives.length()).put("results", negatives))
            }
        }
        val formalRows = (0 until samples.length()).map { samples.getJSONObject(it) }.filter { !it.getBoolean("warmup") }
        write("result.json", identity().put("read", formalRows.size).put("expected", formal).put("omitted", formal - formalRows.size)
            .put("passed", formalRows.count { it.getBoolean("ok") }).put("failed", formalRows.count { !it.getBoolean("ok") })
            .put("warmupRead", samples.length() - formalRows.size).put("negativeRead", negatives.length()))
        assertEquals("Read every formal attempt", formal, formalRows.size)
        assertEquals("All failures retained before final assertion", 0, formalRows.count { !it.getBoolean("ok") })
        assertEquals("Read all corrupt-archive negative cases", 3, negatives.length())
        assertTrue("Corrupt archives rejected without modifying data", (0 until negatives.length()).all { negatives.getJSONObject(it).getBoolean("ok") })
    }
}
