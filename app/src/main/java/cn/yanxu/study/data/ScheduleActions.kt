package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.FoundationHorizon
import cn.yanxu.study.engine.Planner
import java.time.LocalDate
import kotlin.math.min

suspend fun Repository.scheduleReview(nodeId:String,date:LocalDate=LocalDate.now())=db.withTransaction {
    require(dao.nodes().any{it.id==nodeId}){"知识点不存在"}
    dao.putReviews(listOf(ReviewSchedule(nodeId,date.toString(),dao.reviews().find{it.nodeId==nodeId}?.stage ?: 0)))
    if(snapshot().versions.any{it.id==FoundationHorizon.RECORD}){
        placeExplicitReview(nodeId,date)
        planFoundation(maxOf(LocalDate.now(),LocalDate.parse(snapshot().profile.startDate)))
    } else plan(date,recalculate=true)
    val s=snapshot()
    require(s.tasks.any{it.nodeId==nodeId && it.date==date.toString() && it.kind=="复习" && s.assignments.any{a->a.taskId==it.id}}){"当天额度或可用时间不足，复习未加入今日；请调整安排后重试"}
}

/** 用户点名的复习占一个真实时段，不走近程生成器，也不被当成可删的全程预排。 */
private suspend fun Repository.placeExplicitReview(nodeId:String,date:LocalDate){
    val s=snapshot()
    if(s.tasks.any{it.nodeId==nodeId && it.date==date.toString() && it.kind=="复习" && it.status!="已延期"})return
    val node=s.nodes.first{it.id==nodeId}
    val used=s.tasks.filter{it.date==date.toString() && it.status!="已延期"}.sumOf{it.minutes}
    val room=Planner.suggestedMinutes(s,date)-used
    val slot=Planner.freeSlots(s,date).firstOrNull{it.duration>=15}
    require(room>=15 && slot!=null){"当天额度或可用时间不足，复习未加入今日；请调整安排后重试"}
    val minutes=min(30,min(room,slot!!.duration))
    val id="review:$nodeId:$date"
    require(s.tasks.none{it.id==id}){"当天额度或可用时间不足，复习未加入今日；请调整安排后重试"}
    dao.putTasks(listOf(LearningTask(id,nodeId,date.toString(),"复习 · ${node.title}",minutes,"复习")))
    dao.putAssignments(listOf(TaskAssignment(id,id,date.toString(),slot.start,slot.start+minutes,true)))
    putRecord("task-identity:$id",TaskIdentity("manual",nodeId,1))
}

suspend fun Repository.saveAvailabilityAll(byDay:Map<Int,List<StudyAvailability>>,replan:Boolean=true)=db.withTransaction {
    require(byDay.isNotEmpty() && byDay.keys.all{it in 1..7}){"请选择要保存的星期"}
    byDay.forEach { (day,values)->
        require(values.isNotEmpty() && values.all{it.dayOfWeek==day && it.startMinute in 0..1439 && it.endMinute in 1..1440 && it.startMinute<it.endMinute}){"学习窗口格式不正确"}
    }
    val s=snapshot()
    val availability=s.availability.filterNot{it.dayOfWeek in byDay.keys}+byDay.values.flatten()
    val changed=s.copy(availability=availability)
    val protected=s.tasks.filter{it.status!="已延期" && it.date>=LocalDate.now().toString() && !s.replannable(it,LocalDate.now())}.map{it.id}.toSet()
    require(s.assignments.filter{it.taskId in protected && LocalDate.parse(it.date).dayOfWeek.value in byDay.keys}.all{a->
        Planner.freeSlots(changed.copy(assignments=emptyList()),LocalDate.parse(a.date)).any{a.startMinute>=it.start && a.endMinute<=it.end}
    }){"新窗口与已有学习记录或手动任务冲突，请先调整对应任务日期或时段"}
    byDay.forEach { (day,values)->
        s.availability.filter{it.dayOfWeek==day}.forEach{dao.deleteAvailability(it.id)}
        dao.putAvailability(values)
    }
    if(replan)plan(LocalDate.now(),recalculate=true)
}

suspend fun Repository.saveAvailability(day:Int,values:List<StudyAvailability>)=db.withTransaction {
    require(day in 1..7 && values.isNotEmpty() && values.all{it.dayOfWeek==day && it.startMinute in 0..1439 && it.endMinute in 1..1440 && it.startMinute<it.endMinute}){"学习窗口格式不正确"}
    val s=snapshot()
    val changed=s.copy(availability=s.availability.filterNot{it.dayOfWeek==day}+values)
    val protected=s.tasks.filter{it.status!="已延期" && it.date>=LocalDate.now().toString() && !s.replannable(it,LocalDate.now())}.map{it.id}.toSet()
    require(s.assignments.filter{it.taskId in protected && LocalDate.parse(it.date).dayOfWeek.value==day}.all{a->
        Planner.freeSlots(changed.copy(assignments=emptyList()),LocalDate.parse(a.date)).any{a.startMinute>=it.start && a.endMinute<=it.end}
    }){"新窗口与已有学习记录或手动任务冲突，请先调整对应任务日期或时段"}
    s.availability.filter{it.dayOfWeek==day}.forEach{dao.deleteAvailability(it.id)}
    dao.putAvailability(values)
    plan(LocalDate.now(),recalculate=true)
}
