package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.*

/** Select work by subject first; place it in suitable windows second. Forecasts never write mastery. */
internal object DailyPlanner {
    private val caps=mapOf("math" to 30,"cpp" to 40,"cs" to 40,"english" to 30,"politics" to 30)
    private val anchors=mapOf("math" to listOf(540,840,1140),"cpp" to listOf(840,1140,540),
        "cs" to listOf(840,1140,540),"english" to listOf(1140,540,840),"politics" to listOf(1200,840,540))

    private fun quotas(total:Int,coding:String,politics:Boolean,urgent:Set<String>,day:Long):Map<String,Int> {
        val weights=linkedMapOf("math" to if(politics)50 else 60,coding to if(politics)30 else 40,"english" to 20)
        if(politics)weights["politics"]=20
        if(total<15)return emptyMap()
        val rotation=listOf("math",coding,"english")
        val rotated=rotation.drop(Math.floorMod(day,3).toInt())+rotation.take(Math.floorMod(day,3).toInt())
        val priority=(urgent.filter{it in weights}+if(total>=35)listOf("english")+rotated else rotated+listOf("politics")).distinct()
        val count=min(weights.size,total/15)
        val selected=if(count==weights.size)weights.keys.toList() else priority.take(count)
        val sum=selected.sumOf{weights.getValue(it)}
        val result=selected.associateWith{max(15,(total*weights.getValue(it)/sum/5)*5)}.toMutableMap()
        while(result.values.sum()>total) {
            val key=result.filterValues{it>15}.maxByOrNull{it.value.toDouble()/weights.getValue(it.key)}?.key ?: break
            result[key]=result.getValue(key)-5
        }
        while(result.values.sum()+5<=total) {
            val key=selected.minBy{result.getValue(it).toDouble()/weights.getValue(it)}
            result[key]=result.getValue(key)+5
        }
        return result
    }

    private fun chooseSlot(slots:List<MinuteSlot>,subject:String,length:Int):MinuteSlot? {
        val choices=anchors.getValue(subject).flatMapIndexed { rank,anchor->
            val band=when {anchor<720->MinuteSlot(0,720);anchor<1080->MinuteSlot(720,1080);else->MinuteSlot(1080,1440)}
            slots.mapNotNull { slot->
                val start=max(slot.start,band.start);val end=min(slot.end,band.end)
                if(end-start<15)null else {
                    val piece=min(length,end-start)
                    val at=max(start,min(anchor,end-piece))
                    Triple(MinuteSlot(at,end),rank,abs(at-anchor))
                }
            }
        }
        return choices.sortedWith(compareBy<Triple<MinuteSlot,Int,Int>>{it.second}
            .thenBy{if(it.first.duration>=length)0 else 1}.thenBy{it.third}.thenBy{it.first.start}).firstOrNull()?.first
    }

    fun generate(s:StudySnapshot,from:LocalDate,days:Int,notBeforeMinute:Int,asOfDate:LocalDate):GeneratedPlan {
        require(days in 1..84 && notBeforeMinute in 0..1440)
        val tasks=mutableListOf<LearningTask>();val assignments=mutableListOf<TaskAssignment>()
        val byId=s.nodes.associateBy{it.id}
        val actual=s.mastery.associateBy{it.nodeId}
        val projected=s.mastery.filter{it.state in 2..4}.map{it.nodeId}.toMutableSet()
        // Earlier dates can support a future forecast, never today's execution or missed past work.
        projected+=s.tasks.filter{it.date>=asOfDate.toString() && it.date<from.toString() && it.status!="已延期"}.map{it.nodeId}
        val keys=s.tasks.map{Triple(it.date,it.nodeId,it.kind)}.toMutableSet()
        val scheduled=s.tasks.filter{it.date>=from.toString() && it.status!="已延期"}.map{it.nodeId}.toMutableSet()
        val pending=s.tasks.filter{it.date<from.toString() && it.status !in listOf("已完成","等待复习","已延期")}.map{it.nodeId}.toSet()
        val reviewed=mutableSetOf<String>()
        val lastPlanned=s.tasks.filter{it.date<from.toString() && it.status!="已延期"}.groupBy{it.nodeId}.mapValues{(_,ts)->ts.maxOf{it.date}}.toMutableMap()
        fun foundation(id:String):SyllabusNode? {
            val n=byId[id] ?: return null
            val missing=n.prerequisites.split(',').firstOrNull{it.isNotBlank() && it !in projected}
            return if(missing==null)n else foundation(missing)
        }
        repeat(days) { offset->
            val date=from.plusDays(offset.toLong());val ds=date.toString()
            val existing=s.tasks.filter{it.date==ds && it.status!="已延期"}
            existing.forEach{lastPlanned[it.nodeId]=ds}
            var slots=Planner.freeSlots(s,date).map{MinuteSlot(max(it.start,if(offset==0)notBeforeMinute else 0),it.end)}.filter{it.duration>=15}
            val already=existing.sumOf{it.minutes}
            val target=(Planner.suggestedMinutes(s,date)-already).coerceAtLeast(0)
            val week=ChronoUnit.DAYS.between(LocalDate.parse(s.profile.startDate),date).coerceAtLeast(0)/7
            val coding=if(week<2 || s.nodes.any{it.subjectId=="cpp" && it.id !in projected} || Planner.phase(s,date)=="复试准备")"cpp" else "cs"
            val due=(s.wrong.filter{!it.resolved && it.dueDate<=ds}.sortedBy{it.dueDate}.map{it.nodeId}+
                s.reviews.filter{it.dueDate<=ds}.sortedBy{it.dueDate}.map{it.nodeId}+s.mastery.filter{it.state==5}.map{it.nodeId}).distinct()
            val urgent=due.filter{it !in reviewed}.mapNotNull{foundation(it)?.subjectId}.toSet()
            val politics=ds>=s.profile.politicsStart
            val day=ChronoUnit.DAYS.between(LocalDate.parse(s.profile.startDate),date)
            var work=(min(target,slots.sumOf{it.duration})/5)*5
            fun remainingQuotas(total:Int):Map<String,Int> {
                // Preserved learning and manual tasks count toward their own subject and the daily total.
                val full=quotas(total+already,coding,politics,urgent,day)
                val consumed=existing.groupBy{byId[it.nodeId]?.subjectId}.mapValues{it.value.sumOf{t->t.minutes}}
                val wanted=full.mapValues{(subject,minutes)->(minutes-(consumed[subject] ?: 0)).coerceAtLeast(0)}.filterValues{it>=15}
                if(wanted.values.sum()<=total)return wanted
                var left=total
                return wanted.entries.sortedBy{if(it.key in urgent)0 else if(it.key=="english")1 else 2}.associate{(subject,n)->
                    val value=if(left>=15)min(n,left) else 0;left-=value;subject to value
                }.filterValues{it>=15}
            }
            var shares=remainingQuotas(work)
            // Reserve real breaks before assigning a budget on a busy/short day.
            while(work>=15) {
                val count=shares.entries.sumOf{(subject,n)->ceil(n.toDouble()/caps.getValue(subject)).toInt()}
                if(shares.values.sum()+max(0,count-slots.size)*Planner.BREAK_MINUTES<=slots.sumOf{it.duration})break
                work-=5;shares=remainingQuotas(work)
            }
            val covered=existing.map{it.nodeId}.toMutableSet()
            fun add(node:SyllabusNode,wanted:Int,kind:String,share:Int):Int {
                if(Triple(ds,node.id,kind) in keys)return 0
                val slot=chooseSlot(slots,node.subjectId,wanted) ?: return 0
                var minutes=minOf(wanted,slot.duration,share,60)
                if(share-minutes in 1..14 && minutes-(15-(share-minutes))>=15)minutes-=15-(share-minutes)
                if(minutes<15)return 0
                val difficulty=if(kind in listOf("真题","模考"))3 else if(kind=="提高")2 else 1
                val id="r${Planner.RULE_VERSION}:$ds:${node.id}:$kind"
                tasks+=LearningTask(id,node.id,ds,"${node.title} · $kind",minutes,kind,difficulty=difficulty)
                assignments+=TaskAssignment(id,id,ds,slot.start,slot.start+minutes)
                slots=Planner.subtract(slots,MinuteSlot(slot.start-Planner.BREAK_MINUTES,slot.start+minutes+Planner.BREAK_MINUTES))
                keys+=Triple(ds,node.id,kind);covered+=node.id;scheduled+=node.id
                lastPlanned[node.id]=ds
                return minutes
            }
            // Reserve English even when only a short window survives, without forcing it into the morning.
            var smallRemainder=0
            for((subject,quota) in shares.entries.sortedBy{if(it.key in urgent)0 else if(it.key=="english")1 else 2}) {
                var share=quota+smallRemainder
                smallRemainder=0
                for(id in due.filter{it !in reviewed}) {
                    val n=foundation(id) ?: continue
                    if(n.subjectId!=subject || n.id in covered)continue
                    val kind=if(n.id!=id || (actual[n.id]?.state==5 && s.attempts.none{it.nodeId==n.id}))"补基础" else "复习"
                    val used=add(n,min(share,if(kind=="复习")20 else caps.getValue(subject)),kind,share)
                    if(used>0){share-=used;reviewed+=id}
                    if(share<15)break
                }
                val candidates=s.nodes.filter{n->n.subjectId==subject && n.id !in projected && n.id !in scheduled && n.id !in covered &&
                    n.prerequisites.split(',').filter{it.isNotBlank()}.all{it in projected}}
                    .sortedWith(compareBy<SyllabusNode>{if(it.id in pending)0 else 1}.thenBy{it.order})
                val practice=s.nodes.filter{n->n.subjectId==subject &&
                    (n.id in projected || n.id in covered) && n.prerequisites.split(',').filter{it.isNotBlank()}.all{it in projected}}
                    .sortedWith(compareBy<SyllabusNode>{n->lastPlanned[n.id] ?: actual[n.id]?.lastDate ?: ""}.thenBy{it.order})
                for(n in (candidates+practice).distinctBy{it.id}) {
                    if(share<15)break
                    val phase=Planner.phase(s,date)
                    val advanced=n.id in projected && Planner.prerequisitesMet(n,s.mastery) && phase in listOf("强化","真题训练","模考冲刺","复试准备")
                    val kind=if(advanced)when(phase){"真题训练"->"真题";"模考冲刺"->"模考";else->"提高"} else if(n in candidates)if(n.id in pending)"巩固" else "理解" else "巩固练习"
                    for(k in listOf(kind,"练习","订正","综合练习","回顾","例题","巩固练习").distinct()) {
                        if(share<15)break
                        var piece=min(share,caps.getValue(subject))
                        if(share-piece in 1..14 && share<=60)piece=share
                        val used=add(n,piece,k,share)
                        share-=used
                        if(used==0 && slots.none{it.duration>=15})break
                    }
                }
                // Add an unusable 5/10-minute remainder to a later block rather than inventing a tiny task.
                if(share in 1..14)smallRemainder=share
            }
            projected+=covered
        }
        return GeneratedPlan(tasks,assignments)
    }
}
