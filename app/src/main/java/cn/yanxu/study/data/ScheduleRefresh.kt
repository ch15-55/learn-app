package cn.yanxu.study.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room.Room
import androidx.room.withTransaction
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.courseActiveOn
import cn.yanxu.study.ui.settings
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class ScheduleRefreshResult { UNCHANGED, APPLIED, STALE }

/** Existing planner runs against an isolated in-memory snapshot. Only its checked diff reaches disk. */
internal class ScheduleRefresher(private val repo: Repository) {
    private class StaleApply:RuntimeException()
    private val gate=Mutex()
    private data class Policy(val move:Boolean, val boundary:Int, val notifications:Boolean)
    private data class Request(val rollover:Boolean, val plan:Boolean, val from:LocalDate, val recalculate:Boolean, val policy:Policy)
    private data class Input(val data:StudySnapshot, val running:String?)
    private data class Cached(val request:Request, val input:Input, val at:LocalDateTime, val until:LocalDateTime)
    private var cached:Cached?=null
    /** Deterministic cancellation/stale-result tests; production has no hook. */
    @Volatile internal var beforeApply:(suspend () -> Unit)?=null
    @Volatile internal var afterCapture:(suspend () -> Unit)?=null
    @Volatile internal var beforeCommit:(suspend () -> Unit)?=null

    private suspend fun policy():Policy {
        val p=repo.context.settings.data.first()
        return Policy(p[booleanPreferencesKey("roast-rollover")] ?: true,
            p[intPreferencesKey("rolloverMinute")] ?: 420, p[booleanPreferencesKey("roastNotifications")] != false)
    }
    private fun running()=repo.context.getSharedPreferences("study-timer",0).getString("task",null)

    private fun input(s:StudySnapshot, running:String?):Input {
        // A live task is protected by status and identity. Its ticking seconds are never planner output.
        // Other sessions remain exact inputs (including zero -> positive and pause/switch/new session).
        val protected=running?.takeIf { id -> s.tasks.any { it.id==id && it.status=="学习中" } }
        return Input(s.copy(sessions=s.sessions.map {
            if(it.taskId==protected && it.seconds>0)it.copy(seconds=1,recordedAt=0) else it
        }),running)
    }

    suspend fun refresh(now:LocalDateTime, rollover:Boolean, includePlan:Boolean, from:LocalDate?, recalculate:Boolean,
                        clock:()->LocalDateTime, notify:(String,Int)->Boolean):ScheduleRefreshResult = gate.withLock {
        val started=android.os.SystemClock.elapsedRealtime()
        val source=repo.writeActions.withLock {repo.scheduleWriteEpoch.get() to repo.snapshot()}
        val epoch=source.first
        val before=source.second
        if(!before.profile.onboarded)return@withLock ScheduleRefreshResult.UNCHANGED
        val capturedPolicy=policy()
        val request=Request(rollover,includePlan,from ?: maxOf(now.toLocalDate(),LocalDate.parse(before.profile.startDate)),recalculate,capturedPolicy)
        val active=running()
        val captured=input(before,active)
        val prior=cached
        if(prior!=null && prior.request==request && prior.input==captured && now>=prior.at && now<prior.until) {
            val settled=repo.writeActions.withLock {repo.db.withTransaction {
                if(input(repo.snapshot(),running())!=captured || policy()!=capturedPolicy)return@withTransaction null
                deliverPending(now,notify)
                repo.snapshot()
            }} ?: return@withLock ScheduleRefreshResult.STALE
            cached=prior.copy(input=input(settled,active))
            android.util.Log.i("YanXuSchedule","result=UNCHANGED endAtMs=${android.os.SystemClock.elapsedRealtime()} workMs=${android.os.SystemClock.elapsedRealtime()-started}")
            return@withLock ScheduleRefreshResult.UNCHANGED
        }
        val validUntil=nextScheduleBoundary(before,now,capturedPolicy.boundary)
        if(clock()>=validUntil || repo.scheduleWriteEpoch.get()!=epoch)return@withLock ScheduleRefreshResult.STALE
        afterCapture?.invoke()
        val after=withContext(Dispatchers.Default) {
            val stage=Room.inMemoryDatabaseBuilder(repo.context,StudyDatabase::class.java).build()
            try {
                stage.withTransaction { copySnapshot(before,stage.dao()) }
                val planner=Repository(repo.context,stage)
                if(rollover && (capturedPolicy.move || capturedPolicy.notifications))planner.rollOverdue(now,capturedPolicy.move) { _,_->false }
                if(includePlan)planner.plan(request.from,recalculate=recalculate,now=now)
                if(recalculate)planner.dao.deleteVersion("schedule-retry")
                planner.snapshot()
            } finally { stage.close() }
        }
        beforeApply?.invoke()
        val applying=android.os.SystemClock.elapsedRealtime()
        val committed=try {repo.writeActions.withLock {repo.db.withTransaction {
            val current=repo.snapshot()
            val at=clock()
            if(repo.scheduleWriteEpoch.get()!=epoch || input(current,running())!=captured || policy()!=capturedPolicy || at<now || at>=validUntil)
                return@withTransaction null
            applyDiff(before,after,active)
            beforeCommit?.invoke()
            if(repo.scheduleWriteEpoch.get()!=epoch)throw StaleApply()
            deliverPending(now,notify)
            repo.snapshot().also {if(repo.scheduleWriteEpoch.get()!=epoch)throw StaleApply()}
        }}}catch(_:StaleApply){null}
        val finished=android.os.SystemClock.elapsedRealtime()
        android.util.Log.i("YanXuSchedule","result=${if(committed==null)"STALE" else "APPLIED"} endAtMs=$finished workMs=${finished-started} applyMs=${finished-applying}")
        if(committed==null)return@withLock ScheduleRefreshResult.STALE
        // Never cache a failed/cancelled transaction or a stale calculation.
        cached=Cached(request,input(committed,active),now,nextScheduleBoundary(committed,now,capturedPolicy.boundary))
        ScheduleRefreshResult.APPLIED
    }

    private suspend fun deliverPending(now:LocalDateTime, notify:(String,Int)->Boolean) = repo.db.withTransaction {
        val date=now.toLocalDate().toString()
        val ids=listOf("task-rollover:$date","task-notice:$date")
        val records=ids.mapNotNull { id -> repo.dao.versionById(id)?.let { row ->
            runCatching { repo.gson.fromJson(row.description,RolloverRecord::class.java) }.getOrNull()?.let { id to it }
        } }
        val receipt=repo.dao.versionById("notified-tasks:$date")?.let {
            runCatching { repo.gson.fromJson(it.description,TaskNotice::class.java) }.getOrNull()
        }?.taskIds.orEmpty()
        val known=receipt.toSet()+records.filter { it.second.notified }.flatMap { it.second.moved }.map { it.taskId }
        val pending=records.flatMap { it.second.moved }.distinctBy { it.taskId }.filter { it.taskId !in known }
        if(pending.isNotEmpty() && notify(records.first().second.quote,pending.size)) {
            repo.putRecord("notified-tasks:$date",TaskNotice((known+pending.map { it.taskId }).toList()))
            records.filter { !it.second.notified }.forEach { (id,record) -> repo.putRecord(id,record.copy(notified=true)) }
        }
    }

    private suspend fun applyDiff(before:StudySnapshot, after:StudySnapshot, running:String?) {
        val oldTasks=before.tasks.associateBy { it.id }
        val newTasks=after.tasks.associateBy { it.id }
        val removed=oldTasks.keys-newTasks.keys
        check(running !in removed) { "正在计时的任务不能被排程移除" }
        val changed=after.tasks.filter { oldTasks[it.id]!=it }
        // Park only unique keys inside this transaction; never delete a moved task and cascade its history.
        changed.filter { t -> oldTasks[t.id]?.let { Triple(it.date,it.nodeId,it.kind)!=Triple(t.date,t.nodeId,t.kind) }==true }
            .forEach { repo.db.openHelper.writableDatabase.execSQL("UPDATE LearningTask SET date = ? WHERE id = ?",arrayOf("schedule-apply:${it.id}",it.id)) }
        removed.forEach { repo.dao.deleteTask(it) }
        repo.dao.putTasks(changed)
        val oldSlots=before.assignments.associateBy { it.id }
        val newSlots=after.assignments.associateBy { it.id }
        before.assignments.filter { it.id !in newSlots }.forEach { repo.dao.deleteAssignment(it.taskId) }
        repo.dao.putAssignments(after.assignments.filter { oldSlots[it.id]!=it })
        val oldVersions=before.versions.associateBy { it.id }
        val newVersions=after.versions.associateBy { it.id }
        (oldVersions.keys-newVersions.keys).forEach { repo.dao.deleteVersion(it) }
        repo.dao.putVersions(after.versions.filter { oldVersions[it.id]!=it })
    }
}

/** Exact archive import into an ephemeral Room DB, never into another checkout or a disk copy. */
internal suspend fun copySnapshot(s:StudySnapshot, dao:StudyDao) {
    s.profiles.forEach { dao.put(it) }; s.goals.forEach { dao.put(it) }
    dao.putSubjects(s.subjects); dao.putNodes(s.nodes); dao.putTasks(s.tasks); dao.putAssignments(s.assignments)
    dao.putSessions(s.sessions); dao.putImages(s.images); dao.putAttempts(s.attempts); dao.putWrong(s.wrong)
    dao.putReviews(s.reviews); dao.putMastery(s.mastery); dao.putCourses(s.courses); dao.putAvailability(s.availability)
    dao.putReflections(s.reflections); dao.putExams(s.exams); dao.putVersions(s.versions)
}

/** The next real time boundary, not a once-per-day marker or a polling timestamp. */
internal fun nextScheduleBoundary(s:StudySnapshot, now:LocalDateTime, rolloverMinute:Int):LocalDateTime {
    val day=now.toLocalDate()
    val date=day.toString()
    val minute=now.hour*60+now.minute
    val boundaries=mutableListOf(1440,rolloverMinute)
    s.assignments.filter { it.date==date }.forEach { boundaries+=it.startMinute+1; boundaries+=it.endMinute }
    s.availability.filter { it.dayOfWeek==day.dayOfWeek.value }.forEach { boundaries+=it.startMinute; boundaries+=it.endMinute }
    s.courses.filter { s.courseActiveOn(it,day) }.forEach { boundaries+=it.startMinute-Planner.COURSE_BUFFER; boundaries+=it.endMinute+Planner.COURSE_BUFFER }
    return day.atStartOfDay().plusMinutes(boundaries.filter { it>minute && it<=1440 }.minOrNull()?.toLong() ?: 1440)
}
