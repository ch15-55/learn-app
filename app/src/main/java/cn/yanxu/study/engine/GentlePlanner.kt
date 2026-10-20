package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

internal object GentlePlanner {
    fun generate(s:StudySnapshot,program:StudyProgram,from:LocalDate,days:Int,notBefore:Int,asOf:LocalDate):GeneratedPlan {
        require(days in 1..84 && notBefore in 0..1440)
        val tasks=mutableListOf<LearningTask>();val assignments=mutableListOf<TaskAssignment>();val notes=mutableListOf<String>();val unplaced=mutableListOf<String>()
        // 只有书里所有小节都做完，才算整个知识点完成；否则继续安排下一个小节。
        val completed=s.nodes.filter{n->
            val p=s.progress(n.id)
            p.sectionFinished && p.sectionIndex>=OwnedBooks.sectionCount(n.id)-1
        }.map{it.id}.toSet()
        val mastered=s.mastery.filter{it.state in 2..4}.map{it.nodeId}.toSet()
        val subjectOf=s.nodes.associate{it.id to it.subjectId}
        repeat(days){offset->
            val day=from.plusDays(offset.toLong());val ds=day.toString()
            if(ds<program.startDate)return@repeat
            val existing=s.tasks.filter{it.date==ds && it.status!="已延期"}
            var left=(program.minutes(s,day,asOf)-existing.sumOf{it.minutes}).coerceAtLeast(0)
            var current=s.copy(assignments=s.assignments+assignments)
            val serial=ChronoUnit.DAYS.between(LocalDate.parse(program.startDate),day).toInt().coerceAtLeast(0)
            val semesterEnd=LocalDate.parse(s.profile.semesterStart).plusWeeks(20)
            val priorities=if(day<semesterEnd)listOf("math","co","math","net","english-reading","cpp","english-vocabulary") else listOf("math","co","linear","net","english-reading","ds","probability","os","cpp","english-vocabulary")
            val rotated=(0 until priorities.size).map{priorities[(serial+it)%priorities.size]}.distinct()
            val mathFirst=left>=BlockPolicy.MIN_MAIN*2
            val order=(if(mathFirst)listOf("math")+rotated.filter{it!="math"} else rotated).toMutableList()
            if(ds>=s.profile.politicsStart)order.add(0,"politics")
            val used=existing.map{it.nodeId}.toMutableSet()
            // 同科块数要把当天已有的手动、自动、续学任务都算进去，不能只数本次生成的。
            val perSubject=mutableMapOf<String,Int>()
            existing.forEach{t->subjectOf[t.nodeId]?.let{sub->perSubject[sub]=(perSubject[sub]?:0)+1}}
            val dueNodes=(s.reviews.filter{it.dueDate<=ds}.sortedBy{it.dueDate}.map{it.nodeId}+
                s.wrong.filter{!it.resolved && it.dueDate<=ds}.sortedBy{it.dueDate}.map{it.nodeId}).distinct()
            fun available(n:SyllabusNode)=s.record<String>("pause-node:${n.id}")?.let{it<=ds} ?: true
            fun prerequisite(n:SyllabusNode,seen:Set<String> = emptySet()):SyllabusNode? {
                if(n.id in seen)return null
                return n.prerequisites.split(',').filter{it.isNotBlank() && it !in mastered}.mapNotNull{id->s.nodes.find{it.id==id}}.firstNotNullOfOrNull{p->if(Planner.prerequisitesMet(p,s.mastery) && available(p))p else prerequisite(p,seen+n.id)}
            }
            val dueCandidates=dueNodes.mapNotNull{id->s.nodes.find{it.id==id}}.filter{available(it)}.mapNotNull{n->if(Planner.prerequisitesMet(n,s.mastery))n to "复习" else prerequisite(n)?.let{it to "补基础"}}
            val freshCandidates=order.mapNotNull{track->
                val nodes=s.nodes.filter{when(track){"english-vocabulary"->it.id=="english-129";"english-reading"->it.subjectId=="english" && (day>=semesterEnd && it.id!="english-129" || it.id in setOf("english-134","english-135","english-136","english-137"));else->track(it)==track}}.sortedBy{it.order}
                val eligible=nodes.filter{available(it) && it.prerequisites.split(',').filter{p->p.isNotBlank()}.all{p->p in mastered}}
                val target=eligible.firstOrNull{it.id !in completed} ?: eligible.firstOrNull()
                target?.let{it to "理解"}
            }
            val earliest=if(day==asOf)notBefore else 0
            fun anchorOf(subject:String)=when(subject){"math"->540;"english"->1140;else->840}
            /**
             * 先找能放下目标块的时段，再退而求其次。
             * 旧实现取"锚点之后第一个 ≥15 分钟的空档"，上午 20 分钟会把 90 分钟数学切碎，即使下午空着。
             */
            fun chooseSlot(target:Int,anchor:Int):MinuteSlot? {
                val raw=Planner.freeSlots(current,day)
                    .map{MinuteSlot(maxOf(it.start,earliest),it.end)}
                    .filter{it.duration>=BlockPolicy.MIN_ANY}
                if(raw.isEmpty())return null
                // 先在全部合法时段里找能放下完整块的；锚点只作为偏好，不排除锚点前的完整时段。
                val fitting=raw.filter{it.duration>=target}.map{s->
                    // 在能容纳整块的时段里，尽量从锚点开始；锚点超出时段就从时段起点开始。
                    MinuteSlot(minOf(maxOf(anchor,s.start),s.end-target),s.end)
                }
                if(fitting.isNotEmpty())return fitting.minByOrNull{abs(it.start-anchor)}
                return raw.maxWithOrNull(compareBy<MinuteSlot>({it.duration}).thenBy{-abs(it.start-anchor)})
            }
            fun add(node:SyllabusNode,kind:String,target:Int):Int {
                if(left<BlockPolicy.MIN_ANY)return 0
                val count=perSubject[node.subjectId] ?: 0
                if(count>=BlockPolicy.MAX_BLOCKS_PER_SUBJECT)return 0
                if(count>=1 && left<BlockPolicy.MIN_MAIN)return 0
                val anchor=anchorOf(node.subjectId)
                val slot=chooseSlot(minOf(target,left),anchor) ?: return 0
                val hasOtherSubject=(dueCandidates+freshCandidates).any{it.first.subjectId!=node.subjectId && it.first.id !in used}
                val reserve=when {
                    perSubject.isNotEmpty() -> 0
                    !hasOtherSubject -> 0                                           // 只有这一科时不预留，整块给它
                    left>=BlockPolicy.MIN_MAIN*2 -> BlockPolicy.MIN_MAIN            // 给后续科目留一个主科块
                    left>=BlockPolicy.MIN_ANY*2 && left<60 -> BlockPolicy.MIN_ANY   // 30–59 分钟：至少再排一块
                    else -> 0
                }
                val minutes=minOf(target,(left-reserve).coerceAtLeast(BlockPolicy.MIN_ANY),slot.duration)
                if(minutes<BlockPolicy.MIN_ANY)return 0
                val step=s.progress(node.id).sectionIndex+1
                val material=StudyMaterials.assignment(node,minutes,step,s.progress(node.id))
                val id="r${Planner.RULE_VERSION}:$ds:${node.id}:$kind"
                val task=LearningTask(id,node.id,ds,material.title,minutes,kind,customSource=material.text)
                val assignment=TaskAssignment(id,id,ds,slot.start,slot.start+minutes)
                tasks+=task;assignments+=assignment;used+=node.id;left-=minutes
                perSubject[node.subjectId]=count+1
                current=current.copy(assignments=current.assignments+assignment,tasks=current.tasks+task)
                return minutes
            }
            fun note(node:SyllabusNode)=when {
                left<BlockPolicy.MIN_ANY -> "当天预算不足"
                (perSubject[node.subjectId] ?: 0)>=BlockPolicy.MAX_BLOCKS_PER_SUBJECT -> "同科目已达两块"
                else -> "当天没有足够空档"
            }
            // 1) 到期复习（含错题）先拿预算，不再让新学插队。
            // 放不下的内容只进内部记录（unplaced），不在计划页、提醒或缺口清单里展示（PLAN06）。
            for((node,kind) in dueCandidates) {
                if(node.id in used)continue
                if(left<BlockPolicy.MIN_ANY){unplaced+="$ds 待安排：${node.title}（当天预算不足）";continue}
                val placed=add(node,kind,BlockPolicy.target(node.subjectId,kind))
                if(placed==0)unplaced+="$ds 待安排：${node.title}（${note(node)}）"
            }
            if(offset==0)s.nodes.filter{it.id.startsWith("custom-") && track(it)=="unclassified-cs"}.forEach{notes+="${it.title} 还没有归入计组、计网、数据结构或操作系统，本学期计划不会静默跳过提示。请在知识树里选择归属。"}
            // 2) 剩余预算排新学；预算 ≥90 时数学优先，否则按天轮换。
            for((node,kind) in freshCandidates) {
                if(left<BlockPolicy.MIN_ANY)break
                if(node.id in used)continue
                add(node,kind,BlockPolicy.target(node.subjectId,kind))
            }
        }
        return GeneratedPlan(tasks,assignments,notes,unplaced)
    }
    fun track(n:SyllabusNode):String {
        val tagged=n.parentId.removePrefix("custom:").takeIf{n.parentId.startsWith("custom:")}
        if(tagged=="unclassified")return "unclassified-cs"
        if(tagged in setOf("co","net","os","ds","math","linear","probability","preparation"))return tagged!!
        val number=n.id.substringAfterLast('-').toIntOrNull() ?: return if(n.subjectId=="cs")inferCsTrack(n) else n.subjectId
        return when(n.subjectId){
            "math"->when(number){in 8..48->"math";in 49..56->"linear";in 1..7->"preparation";else->"probability"}
            "cs"->when(number){in 97..107->"co";in 118..128->"net";in 108..117->"os";else->"ds"}
            else->n.subjectId
        }
    }
    fun inferCsTrack(n:SyllabusNode):String {
        val text="${n.title} ${n.chapter} ${n.resource}"
        return when {
            listOf("计网","网络","物理层","链路层","传输层","应用层").any{it in text}->"net"
            listOf("计组","组成原理","存储器","指令系统","中央处理器","总线").any{it in text}->"co"
            listOf("操作系统","进程","线程","死锁","文件系统","虚拟内存").any{it in text}->"os"
            listOf("数据结构","线性表","二叉树","排序","查找").any{it in text}->"ds"
            else->"unclassified-cs"
        }
    }
}
