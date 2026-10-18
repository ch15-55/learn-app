package cn.yanxu.study.engine

import cn.yanxu.study.data.PracticeAttempt
import java.time.LocalDate
import java.time.temporal.ChronoUnit

fun PracticeAttempt.isBasicFirst()=mode=="知识点小测"
fun PracticeAttempt.isAppliedFirst()=mode=="应用小测"
fun PracticeAttempt.isFirstObjective()=isBasicFirst() || isAppliedFirst()
fun PracticeAttempt.isRedoAttempt()=mode in setOf("应用重做","基础重做","错题重做")
fun PracticeAttempt.isSelfReport()=mode in setOf("基础","计算题","算法题","综合题")

fun PracticeAttempt.objectiveSubmittedAt():Long {
    if(!comment.startsWith(cn.yanxu.study.engine.QuizResult.PREFIX))return 0L
    return runCatching{com.google.gson.JsonParser.parseString(comment.removePrefix(cn.yanxu.study.engine.QuizResult.PREFIX)).asJsonObject.get("submittedAt")?.asLong ?: 0L}.getOrDefault(0L)
}

/** 每个任务按提交时间、日期、编号只取第一次客观小测。窗口外的更早记录也算，避免把复测再标成首测。 */
fun List<PracticeAttempt>.firstObjectiveIds():Set<String> =
    filter{it.mode=="知识点小测" || it.mode=="应用小测"}.groupBy{it.taskId}.mapNotNull { (_,rows)->
        rows.minWithOrNull(compareBy<PracticeAttempt>({it.objectiveSubmittedAt().let{stamp->if(stamp>0)stamp else Long.MAX_VALUE}},{it.date},{it.id}))?.id
    }.toSet()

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
