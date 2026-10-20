package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class StudyProgram(val enabled:Boolean=true,val startDate:String,val initialMinutes:Int=25,val dailyStep:Int=2,val ceilingMinutes:Int=180) {
    fun validate() { LocalDate.parse(startDate);require(initialMinutes in 25..360 && dailyStep in 1..10 && ceilingMinutes in initialMinutes..600){"起步25–360分钟，每次增加1–10分钟，上限不超过600分钟"} }
    fun minutes(s:StudySnapshot,date:LocalDate,asOf:LocalDate=LocalDate.now()):Int {
        val start=LocalDate.parse(startDate)
        val history=s.tasks.filter{it.date>=startDate && it.date<minOf(date,asOf).toString()}.groupBy{it.date}
        val earned=history.count{(day,all)->
            val confirmed=s.record<ConfirmedDay>("confirmed-day:$day")?.taskIds
            val current=if(confirmed==null)all.map{it.id} else confirmed.filter{id->
                val task=s.tasks.find{it.id==id}
                task==null || task.date==day
            }
            // Moving unfinished work out of a day must not earn a higher workload as if it was completed.
            val ids=(current+s.record<List<String>>("live-schedule-moved:$day").orEmpty()).distinct()
            val tasks=all.filter{it.id in ids}
            val quiz=s.attempts.filter{it.date==day && it.taskId in ids && it.mode in setOf("知识点小测","应用小测")}.groupBy{it.taskId}.values.map{attempts->attempts.minByOrNull{a->runCatching{Gson().fromJson(a.comment.removePrefix(QuizResult.PREFIX),QuizResult::class.java).submittedAt}.getOrDefault(Long.MAX_VALUE)}!!}
            ids.isNotEmpty() && tasks.count{it.finished()}.toDouble()/ids.size>=.8 && (quiz.isEmpty() || quiz.map{it.accuracy}.average()>=60)
        }
        val forecast=ChronoUnit.DAYS.between(maxOf(start,asOf),date).coerceAtLeast(0).coerceAtMost(1000).toInt()
        return minOf(ceilingMinutes,initialMinutes+dailyStep*(earned+forecast))
    }
    companion object {
        const val ID="study-program:semester-2026:v1"
        fun from(s:StudySnapshot):StudyProgram?=s.versions.firstOrNull{it.id==ID}?.let{v->runCatching{Gson().fromJson(v.description,StudyProgram::class.java).also{it.validate()}}.getOrNull()}
    }
}
