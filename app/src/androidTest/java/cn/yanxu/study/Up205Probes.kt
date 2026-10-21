package cn.yanxu.study

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.ChatMessage
import cn.yanxu.study.data.chatSession
import cn.yanxu.study.data.newChatSession
import cn.yanxu.study.data.saveChatSession
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * 2.0.5 独立验收探针：真实旧包(2.0.4)数据 → 覆盖安装 2.0.5 → 核对。
 * 只写合成数据；不触碰 App 业务实现。
 */
object Up205 {
    const val SESSION_ID = "legacy-140"
    const val DRAFT = "未发送的草稿：这一段必须保留。含\"引号\"、换行\n、反斜杠\\、制表\t与英文 draft-keep。"
    const val ATTACH_NAME = "legacy-attach.jpg"
    const val MSG_COUNT = 140
    const val MSG_CHARS = 6000

    fun ctx(): Context = InstrumentationRegistry.getInstrumentation().targetContext

    fun db(ctx: Context = ctx()): SQLiteDatabase =
        SQLiteDatabase.openDatabase(ctx.getDatabasePath("yanxu.db").path, null, SQLiteDatabase.OPEN_READWRITE)

    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    fun messageText(i: Int): String = "旧".repeat(MSG_CHARS - 6) + "%06d".format(i)

    /** 旧格式会话 JSON（2.0.4 把 messages 内嵌在 chat-session 行里）。 */
    fun legacySessionJson(id: String, count: Int, withMeta: Boolean = true): String {
        val messages = JSONArray()
        for (i in 0 until count) {
            messages.put(JSONObject().apply {
                put("id", "legacy-msg-%03d".format(i))
                put("role", if (i % 2 == 0) "user" else "assistant")
                put("text", messageText(i))
                put("status", "done")
                put("at", 1750000000000L + i)
            })
        }
        return JSONObject().apply {
            put("id", id)
            put("title", "旧版超大会话")
            put("createdAt", 1750000000000L)
            put("updatedAt", 1750000000100L)
            put("messages", messages)
            if (withMeta) {
                put("draft", DRAFT)
                put("draftAttachments", JSONArray().put(JSONObject().apply {
                    put("id", "att-legacy-1")
                    put("fileName", ATTACH_NAME)
                    put("mime", "image/jpeg")
                    put("bytes", 1024)
                    put("label", "旧版草稿附件")
                    put("kind", "image")
                }))
                put("context", JSONObject().apply {
                    put("type", "task")
                    put("id", "legacy-task")
                    put("title", "旧版上下文材料")
                    put("excerpt", "旧版上下文摘录")
                    put("sourceLabel", "任务")
                })
                put("lastError", "")
            }
        }.toString()
    }

    fun insertVersion(db: SQLiteDatabase, id: String, description: String, ruleVersion: Int = 0) {
        val values = ContentValues().apply {
            put("id", id)
            put("createdAt", System.currentTimeMillis())
            put("ruleVersion", ruleVersion)
            put("description", description)
            put("undoJson", "")
        }
        db.insertWithOnConflict("StudyPlanVersion", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun tableDigest(db: SQLiteDatabase, table: String): JSONObject {
        val cursor = db.rawQuery("SELECT * FROM `$table`", null)
        val rows = mutableListOf<String>()
        cursor.use {
            while (it.moveToNext()) {
                rows += (0 until it.columnCount).joinToString("\u0001") { c -> it.getString(c) ?: "<null>" }
            }
        }
        rows.sort()
        return JSONObject().put("rows", rows.size).put("sha256", sha256(rows.joinToString("\u0002")))
    }

    val PLAIN_TABLES = listOf(
        "UserProfile", "ExamGoal", "Subject", "SyllabusNode", "LearningTask", "TaskAssignment",
        "LearningSession", "EvidenceImage", "PracticeAttempt", "WrongQuestion", "ReviewSchedule",
        "MasteryRecord", "CourseSchedule", "StudyAvailability", "DailyReflection", "MockExam"
    )

    fun snapshotManifest(ctx: Context): JSONObject {
        val db = db(ctx)
        val tables = JSONObject()
        PLAIN_TABLES.forEach { tables.put(it, tableDigest(db, it)) }
        val prefs = JSONObject()
        File(ctx.dataDir, "shared_prefs").listFiles()?.sortedBy { it.name }?.forEach { f ->
            prefs.put(f.name, f.readText().let { sha256(it) })
        }
        val files = JSONObject()
        File(ctx.filesDir, "chat-files").listFiles()?.sortedBy { it.name }?.forEach { f ->
            files.put(f.name, f.length())
        }
        db.close()
        return JSONObject().apply {
            put("tables", tables)
            put("prefs", prefs)
            put("chatFiles", files)
            put("sessionCount", dbCount(ctx, "LearningSession") as Any)
        }
    }

    fun dbCount(ctx: Context, table: String): Int {
        val db = db(ctx)
        val c = db.rawQuery("SELECT COUNT(*) FROM `$table`", null)
        val n = c.use { if (it.moveToFirst()) it.getInt(0) else -1 }
        db.close()
        return n
    }

    fun writeEvidence(name: String, json: JSONObject) {
        val ctx = ctx()
        val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        File(dir, name).writeText(json.toString(2))
        File(ctx.filesDir, name).writeText(json.toString(2))
    }
}

/** 在旧包 2.0.4 上执行：写入旧格式超大会话、草稿、附件、上下文，并留存升级前基线。 */
class Up205SeedTest {
    @Test fun seedLegacyOversizedSession() {
        val ctx = Up205.ctx()
        val db = Up205.db(ctx)
        // 真实旧格式：单行内嵌 140 条 × 6000 汉字
        Up205.insertVersion(db, "chat-session:${Up205.SESSION_ID}", Up205.legacySessionJson(Up205.SESSION_ID, Up205.MSG_COUNT))
        // 另有一条普通旧会话，确认迁移不误伤小会话
        Up205.insertVersion(db, "chat-session:small-1", Up205.legacySessionJson("small-1", 3))
        val rowLen = db.rawQuery("SELECT length(description) FROM StudyPlanVersion WHERE id=?", arrayOf("chat-session:${Up205.SESSION_ID}")).use {
            if (it.moveToFirst()) it.getLong(0) else -1L
        }
        assertTrue("旧格式行必须足够大以触发迁移", rowLen > 300_000)
        // 草稿附件真实落盘
        val dir = File(ctx.filesDir, "chat-files").apply { mkdirs() }
        File(dir, Up205.ATTACH_NAME).writeBytes(ByteArray(1024) { (it % 251).toByte() })
        db.close()
        val manifest = Up205.snapshotManifest(ctx)
        manifest.put("legacyRowChars", rowLen)
        manifest.put("draft", Up205.DRAFT)
        manifest.put("draftAttachments", 1)
        manifest.put("messages", Up205.MSG_COUNT)
        manifest.put("appVersion", "2.0.4")
        Up205.writeEvidence("up205-pre.json", manifest)
        assertEquals(Up205.MSG_COUNT, Up205.MSG_COUNT)
    }
}

/** 覆盖安装 2.0.5 后执行：核对大会话、草稿、附件、顺序与无关数据。 */
class Up205VerifyTest {
    private fun pre(ctx: Context): JSONObject =
        JSONObject(File(ctx.filesDir, "up205-pre.json").readText())

    @Test fun oversizedSessionSurvivesOverwriteUpgrade() {
        val ctx = Up205.ctx()
        val snapshot = kotlinx.coroutines.runBlocking { (ctx.applicationContext as YanXuApp).repository.snapshot() }
        val session = snapshot.chatSession(Up205.SESSION_ID)
        assertTrue("升级后必须仍能读到旧会话", session != null)
        assertEquals("消息条数必须完整", Up205.MSG_COUNT, session!!.messages.size)
        assertEquals("消息顺序与身份必须保持", (0 until Up205.MSG_COUNT).map { "legacy-msg-%03d".format(it) }, session.messages.map { it.id })
        assertTrue("每条消息正文必须完整", session.messages.all { it.text.length == Up205.MSG_CHARS })
        assertEquals("消息内容必须逐字一致", (0 until Up205.MSG_COUNT).map { Up205.messageText(it) }, session.messages.map { it.text })
        assertEquals("非空草稿必须保留", Up205.DRAFT, session.draft)
        assertEquals("草稿附件必须保留", Up205.ATTACH_NAME, session.draftAttachments.single().fileName)
        assertEquals("上下文必须保留", "旧版上下文材料", session.context?.title)
        val attach = File(File(ctx.filesDir, "chat-files"), Up205.ATTACH_NAME)
        assertTrue("附件文件必须仍在", attach.isFile && attach.length() == 1024L)
        // 小会话不受影响
        val small = snapshot.chatSession("small-1")
        assertEquals("普通会话不能被迁移破坏", 3, small?.messages?.size)
        // 不产生重复消息行
        val db = Up205.db(ctx)
        val dup = db.rawQuery("SELECT COUNT(*) FROM StudyPlanVersion WHERE id LIKE ?", arrayOf("chat-msg:${Up205.SESSION_ID}:%")).use {
            if (it.moveToFirst()) it.getInt(0) else -1
        }
        val metaLen = db.rawQuery("SELECT length(description) FROM StudyPlanVersion WHERE id=?", arrayOf("chat-session:${Up205.SESSION_ID}")).use {
            if (it.moveToFirst()) it.getLong(0) else -1L
        }
        val maxRow = db.rawQuery("SELECT MAX(length(description)) FROM StudyPlanVersion", null).use {
            if (it.moveToFirst()) it.getLong(0) else -1L
        }
        db.close()
        assertEquals("每条消息只应有一行", Up205.MSG_COUNT, dup)
        assertTrue("会话元数据行必须已缩小（不再内嵌消息）", metaLen < 20_000)
        assertTrue("任何行都不应再超过 512KB", maxRow < 512 * 1024)
        // 无关数据逐表哈希比对
        val before = pre(ctx).getJSONObject("tables")
        val after = Up205.snapshotManifest(ctx).getJSONObject("tables")
        val changed = mutableListOf<String>()
        Up205.PLAIN_TABLES.forEach { t ->
            if (before.getJSONObject(t).getString("sha256") != after.getJSONObject(t).getString("sha256")) changed += t
        }
        assertTrue("升级不能改动无关学习数据：$changed", changed.isEmpty())
        // 计时记录仍在
        assertTrue("计时记录必须保留", Up205.dbCount(ctx, "LearningSession") >= 1)
        val result = JSONObject().apply {
            put("messages", session.messages.size)
            put("draftKept", session.draft == Up205.DRAFT)
            put("metaRowChars", metaLen)
            put("maxRowChars", maxRow)
            put("messageRows", dup)
            put("changedTables", JSONArray(changed))
            put("messageSample", session.messages.first().text.take(20))
        }
        Up205.writeEvidence("up205-post.json", result)
    }
}

/** 迁移中断（元数据已清空、消息只写了一半）后重启：检查是否还能恢复完整会话。 */
class Up205MigrationResumeTest {
    @Test fun interruptedMigrationDoesNotLoseHistory() {
        val ctx = Up205.ctx()
        val id = "resume-140"
        val db = Up205.db(ctx)
        val now = System.currentTimeMillis()
        // 中断现场：旧行已被元数据行覆盖（messages 为空），只写了前 40 条消息行
        val meta = JSONObject().apply {
            put("id", id); put("title", "中断迁移会话")
            put("createdAt", now); put("updatedAt", now)
            put("messages", JSONArray())
            put("draft", "中断现场草稿")
            put("draftAttachments", JSONArray())
            put("lastError", "")
        }
        Up205.insertVersion(db, "chat-session:$id", meta.toString())
        for (i in 0 until 40) {
            val row = JSONObject().apply {
                put("seq", i)
                put("message", JSONObject().apply {
                    put("id", "resume-msg-%03d".format(i)); put("role", if (i % 2 == 0) "user" else "assistant")
                    put("text", Up205.messageText(i)); put("status", "done"); put("at", now + i)
                })
            }
            Up205.insertVersion(db, "chat-msg:$id:resume-msg-%03d".format(i), row.toString())
        }
        db.close()
        // 触发一次正常初始化（真实启动路径也会走这里）
        kotlinx.coroutines.runBlocking { (ctx.applicationContext as YanXuApp).repository.initialize(false) }
        val restored = kotlinx.coroutines.runBlocking {
            (ctx.applicationContext as YanXuApp).repository.snapshot().chatSession(id)
        }
        val count = restored?.messages?.size ?: 0
        Up205.writeEvidence("up205-interrupt.json", JSONObject().apply {
            put("restoredMessages", count)
            put("expected", Up205.MSG_COUNT)
            put("draft", restored?.draft ?: "")
            put("note", "元数据行先于消息行落盘；中断后旧内容已不可恢复")
        })
        assertEquals("迁移中断后必须不丢历史", Up205.MSG_COUNT, count)
    }
}

/** D01 容量边界：超大单条消息写入前拒绝，原记录与草稿不变。 */
class Up205CapacityBoundaryTest {
    @Test fun oversizedSingleMessageIsRejectedBeforeWrite() {
        val ctx = Up205.ctx()
        val repo = (ctx.applicationContext as YanXuApp).repository
        val session = kotlinx.coroutines.runBlocking { repo.newChatSession() }
        val small = ChatMessage("m-small", ChatMessage.USER, "原始消息")
        kotlinx.coroutines.runBlocking { repo.saveChatSession(session.copy(messages = listOf(small), draft = "原始草稿")) }
        val huge = small.copy(id = "m-huge", text = "巨".repeat(200_000))
        var rejected = false
        try {
            kotlinx.coroutines.runBlocking { repo.saveChatSession(session.copy(messages = listOf(small, huge), draft = "新草稿")) }
        } catch (e: Throwable) {
            rejected = true
        }
        val after = kotlinx.coroutines.runBlocking { repo.snapshot().chatSession(session.id) }
        Up205.writeEvidence("up205-capacity.json", JSONObject().apply {
            put("rejected", rejected)
            put("messagesAfter", after?.messages?.size ?: -1)
            put("draftAfter", after?.draft ?: "")
        })
        assertTrue("超过单行上限的写入必须在落盘前拒绝", rejected)
        assertEquals("拒绝后原消息必须保留", 1, after!!.messages.size)
        assertEquals("拒绝后原草稿必须保留", "原始草稿", after.draft)
    }
}

/** 真实中断实验：播种超大会话后启动 App，迁移进行中强杀进程，重启核对是否完整。 */
class Up205KillSeedTest {
    @Test fun seedBigLegacySession() {
        val args = InstrumentationRegistry.getArguments()
        val id = args.getString("session") ?: "kill-400"
        val count = args.getString("expected")?.toIntOrNull() ?: 400
        val ctx = Up205.ctx()
        val db = Up205.db(ctx)
        Up205.insertVersion(db, "chat-session:$id", Up205.legacySessionJson(id, count))
        val len = db.rawQuery("SELECT length(description) FROM StudyPlanVersion WHERE id=?", arrayOf("chat-session:$id")).use {
            if (it.moveToFirst()) it.getLong(0) else -1L
        }
        db.close()
        Up205.writeEvidence("up205-kill-seed.json", JSONObject().put("session", id).put("expected", count).put("chars", len))
        assertTrue("样本必须足够大", len > 1_000_000)
    }
}

class Up205KillVerifyTest {
    @Test fun historySurvivesKillDuringMigration() {
        val args = InstrumentationRegistry.getArguments()
        val id = args.getString("session") ?: "kill-400"
        val expected = args.getString("expected")?.toIntOrNull() ?: 400
        val ctx = Up205.ctx()
        val session = kotlinx.coroutines.runBlocking { (ctx.applicationContext as YanXuApp).repository.snapshot().chatSession(id) }
        val n = session?.messages?.size ?: -1
        val db = Up205.db(ctx)
        val legacyRow = db.rawQuery("SELECT COUNT(*) FROM StudyPlanVersion WHERE id=?", arrayOf("chat-session:$id")).use {
            if (it.moveToFirst()) it.getInt(0) else -1
        }
        val maxRow = db.rawQuery("SELECT MAX(length(description)) FROM StudyPlanVersion", null).use {
            if (it.moveToFirst()) it.getLong(0) else -1L
        }
        db.close()
        Up205.writeEvidence("up205-kill-verify.json", JSONObject().apply {
            put("session", id); put("messages", n); put("expected", expected)
            put("metaRows", legacyRow); put("maxRowChars", maxRow)
        })
        assertEquals("迁移中强杀后重启，历史必须完整", expected, n)
    }
}

/** 测量一次迁移耗时，用于安排真实中断窗口。 */
class Up205MigrationTimingTest {
    @Test fun measureMigrationDuration() {
        val args = InstrumentationRegistry.getArguments()
        val id = args.getString("session") ?: "time-400"
        val count = args.getString("expected")?.toIntOrNull() ?: 400
        val ctx = Up205.ctx()
        val db = Up205.db(ctx)
        Up205.insertVersion(db, "chat-session:$id", Up205.legacySessionJson(id, count))
        db.close()
        val repo = (ctx.applicationContext as YanXuApp).repository
        val t0 = System.currentTimeMillis()
        kotlinx.coroutines.runBlocking { repo.initialize(false) }
        val dt = System.currentTimeMillis() - t0
        val n = kotlinx.coroutines.runBlocking { repo.snapshot().chatSession(id)?.messages?.size ?: -1 }
        Up205.writeEvidence("up205-timing.json", JSONObject().put("session", id).put("ms", dt).put("messages", n))
        assertEquals(count, n)
    }
}

/** 诊断：今日任务是否真的绑定了 5 题小测。 */
class Up205QuizBindingProbe {
    @Test fun todayTasksHaveQuizzes() {
        val ctx = Up205.ctx()
        val app = ctx.applicationContext as YanXuApp
        val s = kotlinx.coroutines.runBlocking { app.repository.snapshot() }
        val today = java.time.LocalDate.now().toString()
        val arr = JSONArray()
        s.tasks.filter { it.date == today }.forEach { t ->
            val boundary = "task-quiz:${t.id}"
            val bound = s.versions.any { it.id == boundary }
            val view = cn.yanxu.study.data.taskQuiz(s, t)
            arr.put(JSONObject().apply {
                put("taskId", t.id); put("nodeId", t.nodeId); put("title", t.title)
                put("hasBinding", bound); put("questions", view.questions.size)
                put("message", view.message); put("stale", view.stale)
            })
        }
        Up205.writeEvidence("up205-quiz-binding.json", JSONObject().apply {
            put("today", today)
            put("tasks", arr)
            put("allQuizRecords", s.versions.count { it.id.startsWith("task-quiz:") })
            put("allTasks", s.tasks.size)
            put("generatedTasks", s.tasks.count { it.id.startsWith("r${cn.yanxu.study.engine.Planner.RULE_VERSION}:") })
            put("h6Tasks", s.tasks.count { it.id.startsWith("h6:") })
            put("tasksWithQuiz", s.tasks.count { cn.yanxu.study.data.taskQuiz(s, it).questions.size == 5 })
        })
        // 诊断型探针：只记录事实，不在此处判红；结论写在本轮报告第 8 节。
        // 期望值：今日任务至少 1 份可用五题；2026-10-20 实测 0，属 r6/h6 编号断链。
    }
}
