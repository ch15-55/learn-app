package cn.yanxu.study.data

import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.ExamFocusMode
import cn.yanxu.study.engine.courseActiveOn
import androidx.room.withTransaction
import com.google.gson.Gson
import java.time.LocalDate

/** Typed auxiliary records live in the existing, backed-up version table. */
data class TaskIdentity(val origin:String, val parentId:String="", val step:Int=1)
data class BookProgress(val nodeId:String,val book:String="",val edition:String="",val locator:String="",val nextExercise:String="1",val completedUnits:Int=0,val sectionFinished:Boolean=false,val vocabulary:String="",val passage:String="",val sectionIndex:Int=0,val locatorSection:Int=0,val sectionArchive:String?=null)
data class PendingWork(val taskId:String,val dueDate:String,val remainingMinutes:Int)
data class TaskNotice(val taskIds:List<String> = emptyList())
data class ConfirmedDay(val date:String,val taskIds:List<String>)
data class QuizDraft(val selections:List<Int> = List(5){0},val independence:Int=-1,val page:Int=0,val active:Boolean=false,val questions:List<cn.yanxu.study.engine.QuizQuestion> = emptyList(),val guessFlags:List<Boolean>?=null,/** 2.0.11：草稿因卷身份或选项顺序变了而作废时留下的原因。可空：旧记录缺这个字段读成 null。 */val invalidatedReason:String?=null,/** 2026-11-02（A05 复核）：这一次作答会话的身份。空串 = 旧记录没有会话身份。 */val sessionId:String="")

/** 一次完成写入前的掌握、复习和书签。撤销时按这份快照恢复，不改小测原卷。 */
data class CompletionUndo(
    val taskId:String,
    val nodeId:String,
    val attemptId:String,
    val completedOn:String,
    val previousStatus:String,
    val previousWaiver:String,
    val previousNote:String,
    val previousMastery:MasteryRecord?,
    val previousReview:ReviewSchedule?,
    val previousProgress:BookProgress?,
    val writtenProgress:BookProgress,
    val previousCursor:BookProgress?,
    val writtenCursor:BookProgress?,
    val previousVocabulary:List<String>?,
    val writtenVocabulary:List<String>?,
    val touchedCursor:Boolean,
    val touchedVocabulary:Boolean,
    /** 这次完成前已存在的同节点完成记录 id；同日先后仅以此区分，旧快照为空时保守处理，不伪造顺序。 */
    val priorAttemptIds:List<String> = emptyList()
)
data class CompletionAuditEntry(val taskId:String,val attemptId:String,val action:String,val reason:String,val at:String)

/** 同日或更晚的另一次完成不能被这次撤销盖掉。小测原卷不算完成记录。
 * priorAttemptIds 是本次完成前已存在的同节点记录：同一天里，属于它的记录是完成前的原态，
 * 只有不在其中的同日记录或更晚日期的记录才构成阻挡。 */
fun completionUndoBlocked(nodeId:String,taskId:String,attemptId:String,completedOn:String,attempts:List<PracticeAttempt>,finished:List<Pair<String,String>>,priorAttemptIds:Set<String> = emptySet()):Boolean {
    val quiz=setOf("知识点小测","应用小测")
    if(attempts.any{it.nodeId==nodeId && it.id!=attemptId && it.mode !in quiz &&
        (it.date > completedOn || (it.date == completedOn && it.id !in priorAttemptIds))})return true
    return finished.any{it.first!=taskId && it.second>completedOn}
}

/** 重排前的短差异。只比较任务身份、日期和时长，不写入。 */
fun replanDiffText(before:List<LearningTask>,after:List<LearningTask>):String {
    val old=before.associateBy{it.id}
    val afterIds=after.map{it.id}.toSet()
    val moved=after.count{old[it.id]?.let{saved->saved.date!=it.date || saved.minutes!=it.minutes}==true}
    val added=after.count{it.id !in old}
    val removed=before.count{it.id !in afterIds}
    val lines=after.filter{old[it.id]?.let{saved->saved.date!=it.date}==true}.take(3).map{"${old.getValue(it.id).date} → ${it.date} ${it.title}"}
    return "改期 $moved 项，新增 $added 项，移出 $removed 项。" + if(lines.isEmpty())"" else "\n"+lines.joinToString("\n")
}

inline fun <reified T> StudySnapshot.record(id:String):T? = versionIndex[id]?.let{runCatching{Gson().fromJson<T>(it.description,object:com.google.gson.reflect.TypeToken<T>(){}.type)}.getOrNull()}
suspend fun Repository.putRecord(id:String,value:Any) = db.withTransaction {
    val text=gson.toJson(value)
    val previous=dao.versionById(id)
    if(previous?.description!=text)dao.putVersions(listOf(
        previous?.copy(createdAt=System.currentTimeMillis(),ruleVersion=Planner.RULE_VERSION,description=text)
            ?: StudyPlanVersion(id,System.currentTimeMillis(),Planner.RULE_VERSION,text)
    ))
}
fun StudySnapshot.identity(t:LearningTask):TaskIdentity = record<TaskIdentity>("task-identity:${t.id}") ?: TaskIdentity("manual")

/** 已完成小节的定位与题号。未知编号留空，不把上一节的页码或题号写成下一节的确认进度。 */
fun BookProgress.archivedSections():List<Triple<Int,String,String>> = sectionArchive.orEmpty().lineSequence().mapNotNull { line ->
    if(line.isBlank())return@mapNotNull null
    val parts=line.split('\u001f')
    val index=parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
    Triple(index, parts.getOrNull(1).orEmpty(), parts.getOrNull(2).orEmpty())
}.toList()

private fun BookProgress.archiveCurrent():BookProgress {
    val line=listOf(sectionIndex.toString(), locator, nextExercise).joinToString("\u001f")
    val kept=archivedSections().filter{it.first!=sectionIndex}.map{listOf(it.first.toString(), it.second, it.third).joinToString("\u001f")}
    return copy(sectionArchive=(kept+line).joinToString("\n"))
}

/**
 * 确认“当前纸书小节完成”后的推进规则，完成入口与书签入口共用。
 * 已完成小节的位置进入归档。编号方式未核实时，下一节题号留空，不猜成第 1 题。
 * 最后一节完成时停在末节并保留当时的定位，同时 sectionFinished=true。
 */
fun BookProgress.afterSectionCompleted(sectionCount:Int):BookProgress {
    if(sectionIndex>=sectionCount)return copy(sectionFinished=true,locatorSection=sectionIndex)
    val next=sectionIndex+1
    val archived=archiveCurrent()
    val last=next>=sectionCount
    return archived.copy(
        sectionIndex=next,
        sectionFinished=last,
        locatorSection=next,
        locator=if(last)locator else "",
        nextExercise=if(last)nextExercise else ""
    )
}

/**
 * 完成确认只对「当时看到的那一节」生效。
 * 同一节重复保存、只改页码、或表单还留着上一节的勾选，都不再把下一节标完成，也不把旧定位写进新小节。
 */
/**
 * 空字符串表示下一题号尚未按本练习集合核准。
 * 正整数表示下次从该题开始。0、负数、小数和非数字都不是合法题号。
 */
fun nextExerciseError(raw:String):String? {
    val text=raw.trim()
    if(text.isEmpty())return null
    val number=text.toIntOrNull() ?: return "下一题请填写正整数；这一节还没开始做题可以留空"
    if(number !in 1..99_999)return "下一题请填写正整数；这一节还没开始做题可以留空"
    return null
}

fun BookProgress.commitSection(confirmedSection:Int,markComplete:Boolean,sectionCount:Int,book:String=this.book,edition:String=this.edition,locator:String=this.locator,nextExercise:String=this.nextExercise,vocabulary:String=this.vocabulary,passage:String=this.passage):BookProgress {
    val same=confirmedSection==sectionIndex
    val edited=if(same)copy(book=book,edition=edition,locator=locator,nextExercise=nextExercise,vocabulary=vocabulary,passage=passage)
        else copy(book=book,edition=edition,vocabulary=vocabulary,passage=passage)
    if(markComplete && same && sectionIndex<sectionCount)return edited.afterSectionCompleted(sectionCount)
    val keepFinished=when {
        !same -> sectionFinished
        sectionIndex>=sectionCount -> sectionFinished || markComplete
        else -> false
    }
    return edited.copy(sectionFinished=keepFinished,locatorSection=sectionIndex)
}

fun LearningTask.countsTowardDailyBudget()=status !in setOf("已延期","已完成","等待复习")
fun List<LearningTask>.occupiedMinutes(date:String)=filter{it.date==date && it.countsTowardDailyBudget()}.distinctBy{it.id}.sumOf{it.minutes}
/** 全天总量含已完成和等待复习，不含已延期。完成任务不会把这段时间退回额度。 */
fun List<LearningTask>.dayTotalMinutes(date:String)=filter{it.date==date && it.status!="已延期"}.distinctBy{it.id}.sumOf{it.minutes}
fun StudySnapshot.progress(nodeId:String):BookProgress =
    record<BookProgress>("book-progress:$nodeId") ?: BookProgress(nodeId)
fun StudySnapshot.pendingWork()=versions.filter{it.id.startsWith("pending-work:")}.mapNotNull{record<PendingWork>(it.id)}.filter{it.remainingMinutes>0 && tasks.any{t->t.id==it.taskId}}
fun StudySnapshot.hasAnyLearning()=sessions.any{it.seconds>0} || attempts.isNotEmpty() || images.isNotEmpty() || tasks.any{it.steps!=0} || wrong.isNotEmpty()
fun StudySnapshot.hasOpenContinuation(parentId:String,seen:Set<String> = emptySet()):Boolean {
    if(parentId in seen)return false
    return tasks.filter{identity(it).parentId==parentId}.any{child->
        !child.finished() && (child.status!="已延期" || record<PendingWork>("pending-work:${child.id}")?.remainingMinutes?.let{it>0}==true || hasOpenContinuation(child.id,seen+parentId))
    }
}
fun LearningTask.finished()=status in listOf("已完成","等待复习")
/** 调用方可能拿着旧对象；步骤、状态、日期和备注以快照里同一 id 的任务为准。 */
private fun StudySnapshot.stored(t:LearningTask)=tasks.find{it.id==t.id} ?: t

/** 已发生的学习活动：步骤、附件、计时、作答/草稿、手动错题、笔记草稿。缺少任何一项都可能被重排或删除静默清掉。 */
fun StudySnapshot.hasWork(t:LearningTask):Boolean {
    val row=stored(t)
    return row.steps!=0 ||
        images.any{it.taskId==row.id} ||
        sessions.any{it.taskId==row.id && it.seconds>0} ||
        attempts.any{it.taskId==row.id} ||
        wrong.any{it.taskId==row.id} ||
        record<QuizDraft>("quiz-draft:${row.id}")?.selections?.any{it!=0}==true ||
        versions.any{it.id=="task-note-draft:${row.id}"} ||
        versions.any{it.id.startsWith("local-work:${row.id}:")} ||
        versions.any{it.id.startsWith("local-draft:${row.id}:") && it.description.isNotBlank() && it.description!="\"\""}
}
fun StudySnapshot.replaceable(t:LearningTask,from:LocalDate):Boolean {
    val row=stored(t)
    return row.date>=from.toString() && row.status=="未开始" && row.note.isBlank() && !hasWork(row) && assignments.none{it.taskId==row.id && it.manuallyMoved}
}
fun StudySnapshot.replannable(t:LearningTask,from:LocalDate)=replaceable(t,from) && identity(stored(t)).origin in setOf("generated","horizon")

/** 数据可以留下，但当前一轮不展示截止日之后的预排。用户手动安排和已完成记录仍可见。 */
fun StudySnapshot.shownInCurrentPlan(t:LearningTask):Boolean {
    if(!t.finished() && assignments.none{it.taskId==t.id} && t.id in record<List<String>>("live-schedule-unplaced").orEmpty())return false
    if(t.date<=cn.yanxu.study.engine.FoundationHorizon.ROUND_ONE_END || t.finished())return true
    return identity(t).origin !in setOf("horizon","generated","continuation")
}
/** 第零节：课程冲突只在"避开上课时间"口径下才算冲突；忽略课程时课程不再把已排时段挡回来。
 * 个人挡期（临时挡期）两种口径下都继续挡。 */
fun StudySnapshot.courseConflict(course:CourseSchedule,semester:String=profile.semesterStart,today:LocalDate=LocalDate.now())=
    ExamFocusMode.occupies(this,course)&&assignments.any{a->
    val t=tasks.find{it.id==a.taskId}
    val forecast=t!=null && replaceable(t,today) && identity(t).origin in setOf("generated","horizon","continuation")
    t!=null && t.status!="已延期" && t.date>=today.toString() && !forecast &&
        courseActiveOn(course,LocalDate.parse(a.date)) && a.startMinute<course.endMinute+Planner.COURSE_BUFFER && a.endMinute>course.startMinute-Planner.COURSE_BUFFER
}
suspend fun Repository.confirmDay(date:LocalDate) {
    val s=snapshot();val key="confirmed-day:$date"
    val prior=s.record<ConfirmedDay>(key)?.taskIds.orEmpty().filter{id->s.tasks.none{it.id==id && s.identity(it).origin=="superseded"}}
    putRecord(key,ConfirmedDay(date.toString(),(prior+s.tasks.filter{it.date==date.toString() && s.identity(it).origin!="superseded" && s.shownInCurrentPlan(it)}.map{it.id}).distinct()))
}

suspend fun Repository.removeCommitments(tasks:List<LearningTask>) {
    val s=snapshot()
    tasks.groupBy{it.date}.forEach{(date,rows)->
        val day=s.record<ConfirmedDay>("confirmed-day:$date")
        if(day!=null)putRecord("confirmed-day:$date",day.copy(taskIds=day.taskIds-rows.map{it.id}.toSet()))
    }
}

/** 已有学习记录（含小测、草稿、手动错题、计时）的任务不能整体换成另一份材料。 */
fun StudySnapshot.canMove(t:LearningTask):Boolean {
    val row=stored(t)
    return !row.finished() && row.status!="已延期" && !hasWork(row)
}
