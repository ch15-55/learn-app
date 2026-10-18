package cn.yanxu.study

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.StudyProgram
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** 1.7.10 的仓库级回归：旧入口、休息日、零容量、计划类型和截止日后的保留项。 */
class Round1710RepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val day = LocalDate.now()

    @Before fun seed() = runBlocking {
        assumeTrue(Build.HARDWARE in listOf("ranchu", "goldfish"))
        context.deleteDatabase("round1710.db")
        db = Room.databaseBuilder(context, StudyDatabase::class.java, "round1710.db").build()
        repo = Repository(context, db)
        repo.initialize(includePersonalSchedule = false)
        val s = repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded = true, startDate = day.toString()), s.goal)
        repo.dao.clearTasks()
        repo.saveProgram(StudyProgram(startDate = day.toString(), initialMinutes = 25, ceilingMinutes = 180), false)
    }

    @After fun finish() {
        db.close()
        context.deleteDatabase("round1710.db")
    }

    @Test fun legacyRefreshDoesNotAppendOrCrossTheCutoff() = runBlocking {
        repo.planFoundation(day, day.atStartOfDay())
        val before = repo.snapshot()
        repo.plan(day.plusDays(150), now = day.plusDays(150).atStartOfDay())
        val afterRefresh = repo.snapshot()
        val added = afterRefresh.tasks.filter { row -> before.tasks.none { it.id == row.id } }
        assertTrue(added.none { afterRefresh.identity(it).origin == "generated" })
        val afterTarget = LocalDate.parse(FoundationHorizon.ROUND_ONE_END).plusDays(1)
        repo.plan(afterTarget, now = afterTarget.atStartOfDay())
        val later = repo.snapshot()
        val crossed = later.tasks.filter { row -> before.tasks.none { it.id == row.id } }
        assertTrue(crossed.none { it.date > FoundationHorizon.ROUND_ONE_END })
    }

    @Test fun restDayMovesFreshHorizonForecasts() = runBlocking {
        repo.planFoundation(day, day.atStartOfDay())
        val before = repo.snapshot()
        val target = before.tasks.map { LocalDate.parse(it.date).dayOfWeek.value }.first()
        repo.saveAvailability(target, listOf(StudyAvailability("new-rest", target, 0, 1440, true)))
        val after = repo.snapshot()
        assertTrue(after.tasks.none { !it.finished() && LocalDate.parse(it.date).dayOfWeek.value == target })
    }

    @Test fun zeroCapacityDropsForecastsAndKeepsNotedWork() = runBlocking {
        repo.planFoundation(day, day.atStartOfDay())
        val kept = repo.snapshot().tasks.first().copy(note = "已有笔记须保留")
        repo.dao.putTasks(listOf(kept))
        repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map { StudyAvailability("rest-$it", it, 0, 1440, true) })
        repo.planFoundation(day, day.atStartOfDay())
        val after = repo.snapshot()
        val stale = after.tasks.filter { after.identity(it).origin == FoundationHorizon.ORIGIN && !it.finished() && it.note.isBlank() }
        assertTrue(stale.isEmpty())
        val noted = after.tasks.single { it.id == kept.id }
        assertEquals("已有笔记须保留", noted.note)
        assertEquals(kept.date, noted.date)
        assertFalse(noted.finished())
    }

    @Test fun exportedPlanKeepsKindAndOldPlansStayCustom() = runBlocking {
        repo.planFoundation(day, day.atStartOfDay())
        val noted = LearningTask("h6:kept-note", "math-008", "2027-04-02", "保留", 25, "基础", note = "已有笔记须保留", customSource = "轮次：基础\n单元：math-008#0")
        repo.dao.putTasks(listOf(noted))
        repo.putRecord("task-identity:${noted.id}", TaskIdentity(FoundationHorizon.ORIGIN, "math-008#0", 0))
        val before = repo.snapshot()
        val file = File(context.cacheDir, "round1710-progress.json")
        val manager = BackupManager(repo)
        manager.exportProgress(Uri.fromFile(file))
        val root = JsonParser.parseString(file.readText()).asJsonObject
        assertTrue(root.getAsJsonObject("data").toString().contains(noted.id))
        val template = root.getAsJsonObject("planTemplate")
        assertEquals(2, template.get("version").asInt)
        val exportedIds = template.getAsJsonArray("tasks").map { it.asJsonObject.get("id").asString }
        assertFalse(noted.id in exportedIds)
        repo.dao.clearTasks()
        val node = before.nodes.first { it.prerequisites.isEmpty() }
        val legacy = File(context.cacheDir, "round1710-v1.json")
        legacy.writeText("""{"format":"yanxu-plan","version":1,"tasks":[{"id":"custom-old","nodeId":"${node.id}","date":"$day","title":"旧格式","minutes":25,"startMinute":540,"difficulty":1,"source":"轮次：基础"}]}""")
        assertEquals("自定义", manager.previewPlan(Uri.fromFile(legacy)).tasks.single().kind)
        val broken = File(context.cacheDir, "round1710-mismatch.json")
        broken.writeText("""{"format":"yanxu-plan","version":2,"tasks":[{"id":"bad-kind","nodeId":"${node.id}","date":"${day.plusDays(1)}","title":"类型冲突","minutes":25,"startMinute":540,"difficulty":1,"source":"轮次：基础","kind":"自定义"}]}""")
        val rejected = runCatching { manager.previewPlan(Uri.fromFile(broken)) }
        assertTrue(rejected.exceptionOrNull()?.message.orEmpty().contains("不一致"))
        val plan = File(context.cacheDir, "round1710-plan.json")
        plan.writeText(template.toString())
        val preview = manager.previewPlan(Uri.fromFile(plan))
        manager.applyPlan(preview)
        val after = repo.snapshot()
        val visible = before.tasks.filter { before.shownInCurrentPlan(it) && before.identity(it).origin == FoundationHorizon.ORIGIN }
        assertTrue(visible.isNotEmpty())
        assertTrue(visible.all { old -> after.tasks.first { it.id == old.id }.kind == old.kind })
        assertTrue(after.tasks.none { it.id == noted.id })
    }

    @Test fun notedTaskAfterCutoffStaysStoredAndHidden() = runBlocking {
        val noted = LearningTask("h6:math-008#0", "math-008", "2027-04-02", "截止后的笔记", 25, "基础", note = "已有笔记须保留", customSource = "轮次：基础\n单元：math-008#0\n学习线：math")
        repo.dao.putTasks(listOf(noted))
        repo.putRecord("task-identity:${noted.id}", TaskIdentity(FoundationHorizon.ORIGIN, "math-008#0", 0))
        repo.planFoundation(day, day.atStartOfDay())
        val after = repo.snapshot()
        val kept = after.tasks.single { it.id == noted.id }
        assertEquals("已有笔记须保留", kept.note)
        assertEquals("2027-04-02", kept.date)
        assertFalse(kept.finished())
        assertFalse(after.shownInCurrentPlan(kept))
        assertTrue(after.tasks.filter { after.shownInCurrentPlan(it) }.none { it.date > FoundationHorizon.ROUND_ONE_END && !it.finished() })
    }
}
