package cn.yanxu.study

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.Planner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RecordLookupDeviceTest {
    @Test fun indexedLookupAndIdempotentWritesPreserveUndoAndBadJson() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val app=ApplicationProvider.getApplicationContext<YanXuApp>()
        val db=Room.inMemoryDatabaseBuilder(app, StudyDatabase::class.java).build()
        try {
            val repo=Repository(app, db)
            val value=mapOf("value" to 1)
            val original=StudyPlanVersion("record", 7, 3, repo.gson.toJson(value), "complete undo")
            repo.dao.putVersions(listOf(original, StudyPlanVersion("bad", 1, 1, "{broken")))
            assertNull(repo.dao.versionById("absent"))
            (1..20).map { async { repo.putRecord("record", value) } }.awaitAll()
            assertEquals(original, repo.dao.versionById("record"))
            repo.putRecord("record", mapOf("value" to 2))
            val changed=repo.dao.versionById("record")!!
            assertEquals("complete undo", changed.undoJson)
            assertEquals(Planner.RULE_VERSION, changed.ruleVersion)
            assertTrue(changed.createdAt>7)
            assertEquals(repo.gson.toJson(mapOf("value" to 2)), changed.description)
            val snapshot=StudySnapshot(versions=repo.dao.versions())
            assertNull(snapshot.record<Map<String, Int>>("bad"))
            assertNull(snapshot.record<Map<String, Int>>("absent"))
            repo.putRecord("new", listOf(1, 2))
            assertEquals("", repo.dao.versionById("new")!!.undoJson)
            val plan=db.openHelper.readableDatabase.query("EXPLAIN QUERY PLAN SELECT * FROM StudyPlanVersion WHERE id = 'record'").use { c -> c.moveToFirst(); c.getString(3) }
            assertTrue(plan, plan.contains("SEARCH") && plan.contains("INDEX"))
            println("RECORD_CONTRACT indexed/idempotent/concurrent/undo/metadata/malformed/missing plan=$plan")
        } finally { db.close() }
    }
}
