package cn.yanxu.study.engine

import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.SyllabusNode

data class GuideStep(val text:String,val minutes:Int)
data class TaskGuide(val output:String,val practice:String,val reason:String,val steps:List<GuideStep>) {
    companion object {
        fun forTask(task:LearningTask,node:SyllabusNode):TaskGuide {
            if(StudyMaterials.fields(task.customSource).containsKey("书籍")) {
                val f=StudyMaterials.fields(task.customSource)
                // 书籍任务按真实工作量分配：做题时间必须最长，五题小测固定 5–7 分钟，不随总时长膨胀。
                val quiz=minOf(7,maxOf(5,task.minutes/12)).coerceAtMost((task.minutes-4).coerceAtLeast(1))
                val rest=(task.minutes-quiz).coerceAtLeast(3)
                val open=2
                val reading=(rest*35/100).coerceAtLeast(1)
                val correct=(rest*15/100).coerceAtLeast(1)
                val practice=(rest-open-reading-correct).coerceAtLeast(1)
                val sizes=mutableListOf(open,reading,practice,correct,quiz)
                while(sizes.sum()>task.minutes){val i=(0..3).filter{sizes[it]>1}.maxByOrNull{sizes[it]} ?: break;sizes[i]--}
                while(sizes.sum()<task.minutes)sizes[2]++
                val labels=listOf("打开${f["书籍"]} → ${f["章节"]}",f["今天只读"].orEmpty(),f["今天只做"].orEmpty(),"核对答案，只记一个卡点，不扩成整章任务。","做本任务的5道小测，记录结果；这一步也计入本块时间。")
                return TaskGuide("${f["今天只读"]}\n${f["今天只做"]}",f["今天只做"].orEmpty(),"按本学期高数、线代、概率、408 四科（数据结构、操作系统、计组、计网）和英语词汇阅读推进；按当天真实空档排成一个完整内容块，做完这一块就算完成。",labels.mapIndexed{i,t->GuideStep(t,sizes[i])})
            }
            val recall=task.kind in listOf("复习","回顾")
            // 2026-10-22：基础有首块与续块两种任务类型，两者都是"学新内容"。
            val learning=task.kind in listOf("理解","补基础","巩固","基础") || task.kind==FoundationHorizon.FOUNDATION_CONTINUE_KIND
            val correcting=task.kind=="订正"
            val count=minOf(node.count.coerceAtLeast(1),((task.minutes-6)/6).coerceAtLeast(1))
            val output:String
            val practice:String
            val labels:List<String>
            val weights:List<Int>
            when {
                node.subjectId=="english" && node.title.contains("词") && !node.title.contains("句") -> {
                    output="用黄皮书文章复测10个词的语境义，留下遗忘词清单"
                    practice="只选所购黄皮书一篇文章中的10个不熟词，不额外刷整套题。复测时遮住释义。"
                    labels=listOf("${if(recall)"先回忆上次遗忘词" else "从黄皮书文章选10个不熟词"}","核对词性、语境义与搭配","遮住释义，把词放回原句回忆","复测10词，标记仍不会的词","记录正确率、独立程度和遗忘词")
                    weights=listOf(15,30,25,20,10)
                }
                node.subjectId=="english" -> {
                    output="用黄皮书一小段文章练习「${node.title}」，留下分析与错因"
                    practice="本块限一段文章或2个长难句；先独立分析，再核对黄皮书解析，未完成部分留到下一次。"
                    labels=listOf("回忆上次错词或错句","围绕本知识点独立分析一段或2句","核对解析，定位理解偏差","遮住解析，重新说明句意与依据","记录结果和仍不理解的部分")
                    weights=listOf(10,40,20,20,10)
                }
                node.subjectId=="cpp" -> {
                    output="独立${if(correcting)"修正" else "写出"}1个「${node.title}」小程序，记录至少2组测试"
                    practice="${if(learning)"只看本知识点对应小节，然后关掉示例。" else "先不看旧代码或AI答案。"}独立写1个程序，至少验证正常输入和一个边界；有余力再扩展。"
                    labels=listOf("回忆本次涉及的语法与输入输出",if(learning)"阅读对应小节，明确一个程序目标" else "不看答案，写出程序框架","独立编码并编译运行","用正常输入和边界测试，修复错误","保存代码或截图，记录不能独立完成处")
                    weights=if(learning)listOf(10,25,40,20,5) else listOf(10,15,45,25,5)
                }
                correcting -> {
                    output="独立重做${count}道错题，逐题写清错因与防错检查"
                    practice="只处理本知识点已做错或卡住的题；没有错题时，选同类型题做边界检查，不重复抄答案。"
                    labels=listOf("选出已做错或卡住的题","遮住答案重新完成","逐步对照，定位第一处错误","重做关键步骤，写防错检查","保存订正与仍需帮助的地方")
                    weights=listOf(10,45,20,15,10)
                }
                learning -> {
                    output="解释「${node.title}」的核心定义，独立复现1个例题"
                    practice="本块先理解对应小节，选1个例题遮住解答复现，再做1道基础检查；成组练习留给后面的练习块。"
                    labels=listOf("回忆前置概念，写一个待解决的问题","阅读教材对应小节，用自己的话解释定义","看1个例题后遮住解答，独立复现","做1道基础检查，标记卡住的步骤","记录结果，写下还没理解的概念")
                    weights=listOf(10,35,25,20,10)
                }
                else -> {
                    output="独立完成约${count}道「${node.title}」题，留下订正与正确率"
                    practice="本块约${count}道，按实际题目难度调整；${if(recall)"先闭卷回忆，再做旧错题或同类题。" else "先独立完成，再对答案；不会的题记原因，不靠抄解析凑完成。"}"
                    labels=listOf(if(recall)"闭卷回忆定义和上次错因" else "确认题型与需要使用的定义","独立完成约${count}道，卡住时标记原因","核对答案，写清第一处错误","遮住解析，重做关键步骤","记录正确率、独立程度和错题")
                    weights=listOf(10,55,15,10,10)
                }
            }
            val minutes=weights.map{maxOf(1,task.minutes*it/100)}.toMutableList()
            var index=0
            while(minutes.sum()<task.minutes){minutes[index%5]++;index++}
            while(minutes.sum()>task.minutes){val largest=minutes.indices.maxBy{minutes[it]};minutes[largest]--}
            if(task.minutes>=15)repeat((7-minutes[4]).coerceAtLeast(0)){
                val largest=(0..3).maxBy{minutes[it]}
                if(minutes[largest]>1){minutes[largest]--;minutes[4]++}
            }
            val reason=when {
                task.kind=="补基础"->"摸底或复习暴露了基础缺口，先补能独立学习的前置，不把不会的内容当作已经学过。"
                recall->"本知识点到期或需要巩固；本块计入本科目的每日预算，不额外挤掉其他科目。"
                learning->"按知识依赖推进新内容，本块侧重理解；后续练习另有时间，不要求一次做完整章。"
                else->"用独立作答检查理解，练习与订正各有产出，避免重复阅读代替练习。"
            }
            return TaskGuide(output,"$practice 任务末尾有5题知识点小测，计入本块时长；先作答，再看解析。",reason,labels.mapIndexed{i,label->GuideStep(if(i==4)"$label；完成5题小测" else label,minutes[i])})
        }
    }
}
