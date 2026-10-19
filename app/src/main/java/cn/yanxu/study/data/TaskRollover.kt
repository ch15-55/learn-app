package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import cn.yanxu.study.ui.settings
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.first

data class CarriedTask(val taskId:String,val from:String)
data class RolloverRecord(val date:String,val moved:List<CarriedTask>,val quote:String,val notified:Boolean) {
    companion object {
        const val PREFIX="task-rollover:"
        fun all(s:StudySnapshot)=s.versions.filter{it.id.startsWith(PREFIX)}.mapNotNull{runCatching{com.google.gson.Gson().fromJson(it.description,RolloverRecord::class.java)}.getOrNull()}
    }
}
fun StudySnapshot.isCarried(task:LearningTask)=identity(task).origin=="continuation"

suspend fun Repository.enqueueContinuation(task:LearningTask,due:LocalDate) {
    val s=snapshot()
    require(!task.finished() && task.status!="已延期"){"该任务已结束"}
    val timed=(s.sessions.filter{it.taskId==task.id}.sumOf{it.seconds}/60).toInt()
    val node=s.nodes.first{it.id==task.nodeId}
    val checked=cn.yanxu.study.engine.TaskGuide.forTask(task,node).steps.mapIndexed{i,step->if(task.steps and (1 shl i)!=0)step.minutes else 0}.sum()
    val remaining=(task.minutes-maxOf(timed,checked)).coerceAtLeast(1)
    putRecord("pending-work:${task.id}",PendingWork(task.id,due.toString(),remaining))
    dao.putTasks(listOf(task.copy(status="已延期")))
    // Original assignment, date, duration and evidence remain historical facts.
}

suspend fun Repository.allocateContinuations(day:LocalDate,notBefore:Int=0,maxItems:Int?=null) {
    var s=snapshot()
    // 恢复节奏由用户选：默认不限，选了“今天先做 N 项”就只安排 N 项，其余留在待分配队列。
    val limit=maxItems ?: s.record<Int>("recovery-limit:$day") ?: Int.MAX_VALUE
    // 限制按“不同原任务”计数，并扣除当天已经接回的数量：后续规划、切后台回来都不会悄悄加量。
    var resumed=s.tasks.filter{it.date==day.toString() && s.identity(it).origin=="continuation"}
        .map{s.identity(it).parentId}.filter{it.isNotBlank()}.distinct().size
    var budget=(Planner.suggestedMinutes(s,day)-s.tasks.filter{it.date==day.toString() && it.status!="已延期"}.sumOf{it.minutes}).coerceAtLeast(0)
    val pending=s.pendingWork().filter{it.dueDate<=day.toString()}.sortedWith(compareBy<PendingWork>{it.dueDate}.thenBy{it.taskId})
    for(work in pending) {
        if(resumed>=limit)break
        val parent=s.tasks.find{it.id==work.taskId} ?: continue
        if(s.hasOpenContinuation(parent.id) || s.tasks.any{it.date==day.toString() && s.identity(it).parentId==parent.id})continue
        val node=s.nodes.find{it.id==parent.nodeId} ?: continue
        if(!Planner.prerequisitesMet(node,s.mastery))continue
        while(budget>=15) {
            val remaining=s.record<PendingWork>("pending-work:${work.taskId}")?.remainingMinutes ?: break
            if(remaining<=0)break
            val slot=Planner.freeSlots(s,day).map{MinuteSlot(maxOf(it.start,notBefore),it.end)}.firstOrNull{it.duration>=15} ?: break
            val hasCompletedPart=s.tasks.any{it.finished() && s.identity(it).parentId==parent.id}
            val draft=if(hasCompletedPart)null else s.record<QuizDraft>("quiz-draft:${parent.id}")
            val reviewMinutes=if(draft?.active==true)maxOf(1,7-draft.selections.count{it!=0}) else 7
            val minutes=minOf(60,budget,maxOf(15,remaining),slot.duration)
            val continued=minOf(remaining,minutes)
            val id="carry:${UUID.randomUUID()}"
            val suffix=generateSequence(1){it+1}.first{n->s.tasks.none{it.date==day.toString() && it.nodeId==parent.nodeId && it.kind=="续学$n"}}
            val material=if(hasCompletedPart && StudyMaterials.fields(parent.customSource).containsKey("书籍"))StudyMaterials.assignment(node,minutes,s.progress(node.id).completedUnits+1,s.progress(node.id)) else null
            val task=parent.copy(id=id,date=day.toString(),minutes=minutes,kind="续学$suffix",status="未开始",steps=if(hasCompletedPart)0 else parent.steps,note="",evidenceWaiver="",title=material?.title ?: parent.title,customSource=material?.text ?: parent.customSource)
            dao.putTasks(listOf(task));dao.putAssignments(listOf(TaskAssignment(id,id,task.date,slot.start,slot.start+minutes)))
            putRecord("task-identity:$id",TaskIdentity("continuation",parent.id,material?.step ?: s.identity(parent).step))
            val progress=s.progress(parent.nodeId)
            val parentBinding=s.record<TaskQuizBinding>("task-quiz:${parent.id}")
            val parentFp=quizScopeFingerprint(parent,progress)
            val childFp=quizScopeFingerprint(task,progress)
            val samePaper=parentBinding!=null && !hasCompletedPart && parentBinding.fingerprint==parentFp && parentBinding.fingerprint==childFp && parentBinding.questions.let{it.size==5 && it.map{q->q.id}.distinct().size==5 && it.all{q->runCatching{q.validate()}.isSuccess}}
            var note="本块承接上次未完成的${continued}分钟内容，预留至少${reviewMinutes}分钟小测/核对；已勾步骤保留，不重做。总时段${minutes}分钟，含收尾与机动，不增加积压量。"
            if(samePaper){
                putRecord("task-quiz:$id",parentBinding)
                if(draft?.active==true && draft.questions.map{it.id}==parentBinding.questions.map{it.id} && draft.questions.map{it.stableKey()}==parentBinding.questions.map{it.stableKey()})putRecord("quiz-draft:$id",draft)
            } else if(s.record<QuizDraft>("quiz-draft:${parent.id}")?.active==true){
                note+="原小测草稿留在上一份任务，没有迁成新卷。"
            }
            putRecord("continuation-work:$id",continued)
            putRecord("continuation-note:$id",note)
            putRecord("pending-work:${work.taskId}",work.copy(remainingMinutes=(remaining-continued).coerceAtLeast(0)))
            budget-=minutes;s=snapshot();resumed++
            break
        }
    }
}

/** 用户主动选择今天的恢复节奏：只安排 N 项续学，其余保留在可见的待分配队列。 */
suspend fun Repository.resumeToday(items:Int,day:LocalDate=LocalDate.now()) {
    require(items in 1..99){"恢复项数需在 1–99 之间"}
    putRecord("recovery-limit:$day",items)
    replanForward(day)
}

/** Notify before appending continuations; never rewrite the original day's workload. */
suspend fun Repository.rollOverdue(now:LocalDateTime=LocalDateTime.now(),reschedule:Boolean=true,notify:suspend (String,Int)->Boolean={_,_->false}):RolloverRecord?=db.withTransaction {
    val boundary=context.settings.data.first()[intPreferencesKey("rolloverMinute")] ?: 420
    if(now.hour*60+now.minute<boundary)return@withTransaction null
    val s=snapshot();val today=now.toLocalDate();val date=today.toString()
    if(!s.profile.onboarded)return@withTransaction null
    val receipt=if(reschedule)RolloverRecord.PREFIX+date else "task-notice:$date"
    val prior=s.record<RolloverRecord>(receipt)
    val running=context.getSharedPreferences("study-timer",0).getString("task",null)
    val past=s.tasks.filter{it.date<date && !it.finished() && it.status!="已延期" && it.id!=running}
    val legacyDay=if(s.versions.none{it.id.startsWith("confirmed-day:")})s.tasks.minOfOrNull{it.date} else null
    fun forecast(t:LearningTask)=s.identity(t).origin in setOf("generated","horizon") && s.replaceable(t,LocalDate.parse(t.date))
    val overdue=past.filter{t->
        if(!s.shownInCurrentPlan(t))return@filter false
        val confirmed=s.record<ConfirmedDay>("confirmed-day:${t.date}")
        s.hasWork(t) || !forecast(t) && s.identity(t).origin!="generated" || t.id in confirmed?.taskIds.orEmpty() || (confirmed==null && t.date==legacyDay)
    }
    // 未开始的近程和全程预测都不是欠账。已确认的当天任务、已有学习记录的任务仍要接上。
    val expired=past.filter{it !in overdue && forecast(it)}
    if(reschedule)expired.forEach{dao.deleteTask(it.id)}
    val notices=listOfNotNull(s.record<RolloverRecord>("task-notice:$date"),s.record<RolloverRecord>(RolloverRecord.PREFIX+date))
    val previouslyMoved=notices.flatMap{it.moved}.distinctBy{it.taskId}
    val notified=s.record<TaskNotice>("notified-tasks:$date")?.taskIds.orEmpty().toSet()+notices.filter{it.notified}.flatMap{it.moved}.map{it.taskId}
    val allDebt=(previouslyMoved+overdue.map{CarriedTask(it.id,it.date)}).distinctBy{it.taskId}
    if(allDebt.isEmpty()){
        if(reschedule && expired.any{s.identity(it).origin=="horizon"} && snapshot().versions.any{it.id==FoundationHorizon.RECORD})planFoundation(today,now)
        return@withTransaction null
    }
    val quote=prior?.quote ?: runCatching{motivation.next(Voice.ROAST)?.text}.getOrNull() ?: "今天把昨天留下的这一小步完成。"
    val newDebt=allDebt.filter{it.taskId !in notified}
    if(newDebt.isEmpty() && prior!=null && (!reschedule || overdue.isEmpty()))return@withTransaction null
    val posted=if(newDebt.isEmpty())true else notify(quote,newDebt.size)
    if(posted)putRecord("notified-tasks:$date",TaskNotice((notified+newDebt.map{it.taskId}).toList()))
    if(reschedule)overdue.forEach{enqueueContinuation(it,today)}
    val record=RolloverRecord(date,allDebt,quote,posted)
    putRecord(receipt,record)
    if(reschedule && (overdue.isNotEmpty() || expired.any{s.identity(it).origin=="horizon"})){
        if(snapshot().versions.any{it.id==FoundationHorizon.RECORD})planFoundation(today,now) else if(overdue.isNotEmpty())plan(today,recalculate=true,now=now)
    }
    record
}

