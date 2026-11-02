package cn.yanxu.study.engine

import cn.yanxu.study.data.PracticeAttempt
import java.time.LocalDate
import java.time.temporal.ChronoUnit

fun PracticeAttempt.isBasicFirst()=mode=="知识点小测"
fun PracticeAttempt.isAppliedFirst()=mode=="应用小测"
fun PracticeAttempt.isFirstObjective()=isBasicFirst() || isAppliedFirst()
fun PracticeAttempt.isRedoAttempt()=mode in setOf("应用重做","基础重做","错题重做")
fun PracticeAttempt.isSelfReport()=mode in setOf("基础","计算题","算法题","综合题")

/**
 * 2026-11-02（A06）：完成任务时"采用客观成绩"写下的那条副本。
 * 它不是另一次作答，不能算一次复测，也不能当客观应用记录；
 * id 前缀是它与真实小测提交的唯一区别。
 */
const val COMPLETION_COPY_PREFIX="complete:"
fun PracticeAttempt.isCompletionCopy()=id.startsWith(COMPLETION_COPY_PREFIX)

/**
 * 2026-11-02（A06）：完成副本的备注里记着它采用的那次客观成绩 id。
 * 没有它时返回 null（自评完成没有客观成绩可引用）。
 */
const val ADOPTED_ATTEMPT_MARKER="采用客观成绩："
fun PracticeAttempt.adoptedAttemptId():String? = comment.split("\n")
    .firstOrNull{it.trim().startsWith(ADOPTED_ATTEMPT_MARKER)}
    ?.trim()?.removePrefix(ADOPTED_ATTEMPT_MARKER)?.trim()?.takeIf{it.isNotBlank()}

/**
 * 2026-11-02（A06 复核）：完成副本的**兼容识别**。
 *
 * 2.0.32 之前写下的完成副本 id 是裸 UUID，没有 `complete:` 前缀 ——
 * 只看前缀识别不到那些旧副本：它们仍会被算成一次复测，并虚高客观复测数与掌握等级。
 *
 * 兼容判据用**可信的采用成绩标记**：副本备注里有"采用客观成绩：<attemptId>"，
 * 且被引用的那次确实是真实小测（它的备注是 QuizResult 快照）。
 * 真实作答的备注是快照或空，不会带这个标记，因此不会被误伤。
 */
fun List<PracticeAttempt>.completionCopyIds(): Set<String> {
    val realQuizIds = filter { it.comment.startsWith(QuizResult.PREFIX) }.map { it.id }.toSet()
    return filter { attempt ->
        attempt.isCompletionCopy() || attempt.adoptedAttemptId()?.let { it in realQuizIds } == true
    }.map { it.id }.toSet()
}

fun PracticeAttempt.objectiveSubmittedAt():Long {
    if(!comment.startsWith(cn.yanxu.study.engine.QuizResult.PREFIX))return 0L
    return runCatching{com.google.gson.JsonParser.parseString(comment.removePrefix(cn.yanxu.study.engine.QuizResult.PREFIX)).asJsonObject.get("submittedAt")?.asLong ?: 0L}.getOrDefault(0L)
}

/** 每个任务按提交时间、日期、编号只取第一次客观小测。窗口外的更早记录也算，避免把复测再标成首测。 */
fun List<PracticeAttempt>.firstObjectiveIds():Set<String> {
    val copies = completionCopyIds()
    return filter{it.isFirstObjective() && it.id !in copies}.groupBy{it.taskId}.mapNotNull { (_,rows)->
        rows.minWithOrNull(compareBy<PracticeAttempt>({it.objectiveSubmittedAt().let{stamp->if(stamp>0)stamp else Long.MAX_VALUE}},{it.date},{it.id}))?.id
    }.toSet()
}

/**
 * 2026-11-02（A06/A07）：报告分桶口径。
 * 完成副本（采用客观成绩写下的那条）不算复测，也不算首测；
 * 它只是同一次作答在完成任务时的留痕。
 */
data class ReportBuckets(
    val basicFirst:List<PracticeAttempt>,
    val appliedFirst:List<PracticeAttempt>,
    val retakes:List<PracticeAttempt>,
    val selfReport:List<PracticeAttempt>,
    val redo:List<PracticeAttempt>
) {
    /** 独立首测：报告建议和趋势只看这一组，不混重做、自评和完成副本。 */
    val independentFirst:List<PracticeAttempt> get()=(basicFirst+appliedFirst).filter{it.independence==0}
}

fun List<PracticeAttempt>.reportBuckets():ReportBuckets {
    val firstIds=firstObjectiveIds()
    val copies=completionCopyIds()
    val real=listOf("知识点小测","应用小测")
    return ReportBuckets(
        basicFirst=filter{it.id in firstIds && it.mode=="知识点小测"},
        appliedFirst=filter{it.id in firstIds && it.mode=="应用小测"},
        retakes=filter{it.mode in real && it.id !in firstIds && it.id !in copies},
        selfReport=filter{it.isSelfReport()},
        redo=filter{it.isRedoAttempt()}
    )
}

fun inclusiveDays(start:LocalDate,end:LocalDate)=ChronoUnit.DAYS.between(start,end)+1

fun dateRangeError(start:LocalDate?,end:LocalDate?,custom:Boolean):String? {
    if(!custom)return null
    if(start==null)return "开始日期格式无效，请用 YYYY-MM-DD"
    if(end==null)return "结束日期格式无效，请用 YYYY-MM-DD"
    if(start.isAfter(end))return "结束日期不能早于开始日期"
    if(inclusiveDays(start,end)>366)return "区间最多 366 天（含首尾）"
    return null
}

fun toggleAnswer(picked:Set<Int>,index:Int,multiple:Boolean)=if(multiple){if(index in picked)picked-index else picked+index}else setOf(index)

fun defaultExamMax(subject:String,type:String)=when(subject){"英语一","政治"->100;else->if(type=="专题测试"||type=="普通练习")100 else 150}
