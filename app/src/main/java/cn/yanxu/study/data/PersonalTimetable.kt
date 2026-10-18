package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.Planner
import com.google.gson.JsonObject
import java.time.LocalDate

data class PeriodTime(val start: Int,val end: Int)
const val PERSONAL_TIMETABLE_VERSION="personal-timetable:v1"
const val PERSONAL_PERIOD_RECORD="personal-period-times"

fun Repository.personalTimetable(): JsonObject = context.assets.open("personal_timetable.json").reader().use {
    com.google.gson.JsonParser.parseReader(it).asJsonObject
}

/** 从单组课程还原 5 组课时。跨组课程（例如周日第 1–8 节）不参与，避免用整段结束时间盖住第 1 组。同组时间不一致时不以后写为准。 */
fun reconstructPeriodTimes(courses: List<CourseSchedule>, preset: JsonObject): List<PeriodTime>? {
    val personal=courses.filter{it.id.startsWith("personal:")}
    if(personal.isEmpty() || !preset.has("courses"))return null
    val found=mutableMapOf<Int,PeriodTime>()
    val conflict=mutableSetOf<Int>()
    preset.getAsJsonArray("courses").forEach { entry->
        val c=entry.asJsonObject
        if(!c.has("from") || !c.has("id"))return@forEach
        val from=c["from"].asInt
        val to=if(c.has("to") && !c["to"].isJsonNull)c["to"].asInt else from
        val startGroup=(from-1)/2
        val endGroup=(to-1)/2
        if(startGroup!=endGroup || startGroup !in 0..4)return@forEach
        if(startGroup in conflict)return@forEach
        val sample=personal.find{it.id.startsWith("personal:${c["id"].asString}:")} ?: return@forEach
        val time=PeriodTime(sample.startMinute,sample.endMinute)
        val previous=found[startGroup]
        if(previous==null)found[startGroup]=time
        else if(previous.start!=time.start || previous.end!=time.end){found.remove(startGroup);conflict+=startGroup}
    }
    if(conflict.isNotEmpty())return null
    return if((0..4).all{it in found})(0..4).map{found.getValue(it)} else null
}

fun appliedPeriodTimes(courses: List<CourseSchedule>, preset: JsonObject, stored: List<PeriodTime>? = null): List<PeriodTime>? {
    reconstructPeriodTimes(courses,preset)?.let{return it}
    return stored?.takeIf{it.size==5 && it.all{p->p.start>=0 && p.end<=1440 && p.start<p.end}}
}

suspend fun Repository.applyPersonalTimetable(periods: List<PeriodTime>,semester: String) = db.withTransaction {
    require(periods.size==5 && periods.all{it.start>=0 && it.end<=1440 && it.start<it.end} && periods.zipWithNext().all{it.first.end<=it.second.start}) { "请填写5组课程的有效上下课时间" }
    require(LocalDate.parse(semester).dayOfWeek.value==1) { "学期第1周应从星期一开始" }
    val s=snapshot()
    val courses=personalCourses(periods)
    require(!personalTimetableConflicts(s,courses,semester)) { "与已有学习或手动安排冲突，请先调整对应任务" }
    dao.put(s.profile.copy(semesterStart=semester));dao.putCourses(courses)
    putRecord(PERSONAL_PERIOD_RECORD,periods)
    dao.putVersions(listOf(StudyPlanVersion(PERSONAL_TIMETABLE_VERSION,System.currentTimeMillis(),Planner.RULE_VERSION,"已载入你提供的西电课表 · 20组课程、36条周次规则")))
    if(s.profile.onboarded)plan(maxOf(LocalDate.now(),LocalDate.parse(s.profile.startDate)),recalculate=true)
}

fun personalCourseRows(preset: JsonObject, periods: List<PeriodTime>): List<CourseSchedule> =
    preset.getAsJsonArray("courses").flatMap { entry->
        val c=entry.asJsonObject
        val from=c["from"].asInt
        val to=if(c.has("to") && !c["to"].isJsonNull)c["to"].asInt else from
        c.getAsJsonArray("ranges").mapIndexed { index,element->
            val r=element.asJsonArray
            CourseSchedule("personal:${c["id"].asString}:$index",c["name"].asString,c["day"].asInt,
                periods[(from-1)/2].start,periods[(to-1)/2].end,r[0].asInt,r[1].asInt,r[2].asInt,
                category="大学课程 · ${c["room"].asString} · 第${from}–${to}节")
        }
    }

fun Repository.personalCourses(periods:List<PeriodTime>):List<CourseSchedule> = personalCourseRows(personalTimetable(),periods)

fun personalTimetableConflicts(s:StudySnapshot,courses:List<CourseSchedule>,semester:String):Boolean {
    return courses.any{s.courseConflict(it,semester)}
}

private fun minuteLabel(minute:Int)="%02d:%02d".format(minute/60,minute%60)

/** 再次应用前给用户看的差异。没有差异时只有一句“相同”，调用方不应悄悄重写。单条课程与模板不一致时必须写出来。 */
fun describeTimetableChanges(appliedSemester:String?,applied:List<PeriodTime>?,semester:String,proposed:List<PeriodTime>,courses:List<CourseSchedule> = emptyList(),preset:JsonObject? = null):List<String> {
    if(applied==null)return listOf("当前没有已应用的个人课表。确认后写入第1周周一 $semester，以及这5组课时。")
    val lines=mutableListOf<String>()
    if(appliedSemester!=semester)lines+="第1周周一：${appliedSemester ?: "未记录"} → $semester"
    proposed.forEachIndexed { i,p->
        val old=applied.getOrNull(i)
        if(old==null || old.start!=p.start || old.end!=p.end)lines+="第${i*2+1}–${i*2+2}节：${if(old==null)"缺失" else minuteLabel(old.start)+"–"+minuteLabel(old.end)} → ${minuteLabel(p.start)}–${minuteLabel(p.end)}"
    }
    if(preset!=null){
        val expected=personalCourseRows(preset,proposed).associateBy{it.id}
        courses.filter{it.id.startsWith("personal:")}.forEach { have->
            val want=expected[have.id] ?: return@forEach
            if(have.name!=want.name || have.dayOfWeek!=want.dayOfWeek || have.startMinute!=want.startMinute || have.endMinute!=want.endMinute || have.firstWeek!=want.firstWeek || have.lastWeek!=want.lastWeek || have.parity!=want.parity){
                lines+="「${have.name}」与模板不一致（周${have.dayOfWeek} ${minuteLabel(have.startMinute)}–${minuteLabel(have.endMinute)}）。确认后才会按模板重写这一条。"
            }
        }
    }
    return lines.ifEmpty{listOf("与当前已应用的课表相同。")}
}
