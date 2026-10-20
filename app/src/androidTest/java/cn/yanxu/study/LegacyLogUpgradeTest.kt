package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2.0.6 → 新版的一次真实升级回归：旧行没有 undoable / previewFingerprint /
 * truncated / round。以前这些字段被 Gson 反射成 null，迁移里的 copy() 直接 NPE，
 * 整个 initialize 事务回滚，用户升级后看到“输入内容无效”，日志永远迁不出来。
 */
@RunWith(AndroidJUnit4::class)
class LegacyLogUpgradeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository

    private val legacyJson = """
    [
      {"id":"act-old-1","requestId":"req-old-1","tool":"task.move","request":"{}","status":"done",
       "summary":"移动任务","detail":"旧记录","before":"{\"date\":\"2026-10-20\"}",
       "after":"{\"date\":\"2026-10-21\"}","entityIds":["t-old"],"sessionId":"s-old","messageId":"m-old",
       "createdAt":1792400000000,"confirmedAt":1792400001000,"undoneAt":0,"reason":""},
      {"id":"act-old-2","requestId":"req-old-2","tool":"notes.update","request":"{}","status":"done",
       "summary":"改标题","detail":"","before":"{\"title\":\"旧\"}","after":"{\"title\":\"新\"}",
       "entityIds":["card-old"],"sessionId":"s-old","messageId":"m-old",
       "createdAt":1792400002000,"confirmedAt":1792400003000,"undoneAt":0,"reason":""},
      {"id":"act-old-3","requestId":"req-old-3","tool":"tasks.remove","request":"{}","status":"preview",
       "summary":"待确认删除","detail":"","before":"","after":"","entityIds":[],"sessionId":"s-old",
       "messageId":"m-old","createdAt":1792400004000,"confirmedAt":0,"undoneAt":0,"reason":""}
    ]
    """.trimIndent()

    @Before fun setUp() = runBlocking {
        DeviceGuard.requireOwnedEmulator()
        context.deleteDatabase("legacy-upgrade.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "legacy-upgrade.db").build()
        repo = Repository(context, db)
        repo.dao.putVersions(listOf(
            StudyPlanVersion("ai-actions", System.currentTimeMillis(), 6, legacyJson)
        ))
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
        context.deleteDatabase("legacy-upgrade.db")
    }

    @Test fun legacyRowMigratesWithoutCrashing() = runBlocking {
        // 这一行以前会抛 NPE，让整个启动失败。
        repo.initialize(false)
        val s = repo.snapshot()
        assertNull("旧单行必须被删除", s.versions.firstOrNull { it.id == "ai-actions" })
        val records = listOf("act-old-1", "act-old-2", "act-old-3").map { s.aiAction(it) }
        assertTrue("三条旧记录都要迁出来", records.all { it != null })
        assertEquals("done", records[0]!!.status)
        assertEquals("preview", records[2]!!.status)
        // 幂等键按 requestId 建好，重开 App 不会重复执行。
        assertEquals("act-old-1", s.aiActionByRequest("req-old-1")?.id)
        // 2.0.6 没有 undoable 字段：带 before 的成功记录仍应可撤回，未确认的不行。
        assertTrue("旧的成功记录升级后必须还能撤回", records[0]!!.undoable)
        assertTrue(records[1]!!.undoable)
        assertFalse("待确认记录不能直接撤回", records[2]!!.undoable)
        // 旧字段缺失时不能把 null 带进界面。
        records.forEach {
            assertNotNull(it!!.previewFingerprint)
            assertEquals(0, it.round)
        }
        assertEquals(3, s.aiActionIndex().size)
    }

    @Test fun migratingTwiceDoesNotDuplicate() = runBlocking {
        repo.initialize(false)
        val once = repo.snapshot().aiActionIndex().size
        repo.initialize(false)
        val twice = repo.snapshot()
        assertEquals("重复启动不能重复迁移", once, twice.aiActionIndex().size)
        assertEquals(3, listOf("act-old-1", "act-old-2", "act-old-3").count { twice.aiAction(it) != null })
    }
}
