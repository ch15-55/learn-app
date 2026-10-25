package cn.yanxu.study.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*

internal fun NavGraphBuilder.entryLeafPages(vm:StudyViewModel,s:StudySnapshot,open:(String)->Unit,back:()->Unit,closeOwner:(String)->()->Unit) {
    fun task(id:String)=open(RouteIds.task(id))
    composable("plan/node/{id}"){owner->
        val id=RouteIds.decode(owner.arguments?.getString("id"));val node=s.nodes.find{it.id==id}
        EntryScope("plan/node/"+RouteIds.encode(id)){if(node==null)EntryPage("知识点",back){Text("知识点已移除。") } else KnowledgeNodePage(vm,s,node,closeOwner(owner.id),::task)}
    }
    composable("today/replan?date={date}&args={args}"){owner->
        val date=java.time.LocalDate.parse(owner.arguments?.getString("date") ?: java.time.LocalDate.now().toString())
        val text=readEntryArgs(owner.arguments?.getString("args"),String::class.java).orEmpty()
        EntryScope("today/replan?date="+date+"&args="+entryArgs(text)){TodayReplanPreview(vm,date,text,closeOwner(owner.id))}
    }
    composable("hub/milestone/{id}"){owner->
        val id=RouteIds.decode(owner.arguments?.getString("id"));val row=s.milestoneNodes().find{it.nodeId==id}
        EntryScope("hub/milestone/"+RouteIds.encode(id)){if(row==null)EntryPage("阶段里程碑",back){Text("还没有这项学习证据。") } else MilestoneDetail(row,closeOwner(owner.id),::task)}
    }
    composable("hub/material-search"){owner->EntryScope("hub/material-search"){MaterialSearchDialog(vm,s,closeOwner(owner.id),::task){type,id,page->open("ai/$type/"+RouteIds.encode(id)+"?page="+page)}}}
    composable("evidence/view?args={args}"){owner->
        val image=readEntryArgs(owner.arguments?.getString("args"),EvidenceImage::class.java)
        if(image==null)EntryPage("附件",back){Text("请返回重新选择附件。")}
        else EntryScope("evidence/view?args="+entryArgs(image)){EvidenceViewer(vm,image,closeOwner(owner.id))}
    }
    composable("task/{id}/finish?args={args}"){owner->
        val id=RouteIds.decode(owner.arguments?.getString("id"));val args=owner.arguments?.getString("args").orEmpty()
        EntryScope("task/"+RouteIds.encode(id)+"/finish?args="+args){TaskScreen(vm,s,id,page="finish",finishData=args,back=closeOwner(owner.id))}
    }
    composable("today/day-done/{date}"){owner->val date=owner.arguments?.getString("date") ?: java.time.LocalDate.now().toString();EntryScope("today/day-done/"+date){DayDoneDialog(vm,s,date,closeOwner(owner.id))}}
    composable("plan/node-edit?args={args}"){owner->
        val args=readEntryArgs(owner.arguments?.getString("args"),Array<String>::class.java)?.toList() ?: listOf("","")
        EntryScope("plan/node-edit?args="+entryArgs(args)){SyllabusEditor(vm,s,s.nodes.find{it.id==args[0]},args.getOrElse(1){""},closeOwner(owner.id))}
    }
    composable("plan/course-fix?args={args}"){owner->
        val args=readEntryArgs(owner.arguments?.getString("args"),CourseFixArgs::class.java)
        if(args==null)EntryPage("课程校正",back){Text("请返回重新选择课程。")}
        else EntryScope("plan/course-fix?args="+entryArgs(args)){
            val host=LocalEntryNavigation.current
            CourseFixDialog(args.course,closeOwner(owner.id),args.index){fixed->host?.finish?.invoke("course-fix",entryArgs(CourseFixArgs(args.index,fixed)))}
        }
    }
    composable("wrong/split?args={args}"){owner->
        val args=readEntryArgs(owner.arguments?.getString("args"),SplitEntryArgs::class.java);val t=s.tasks.find{it.id==args?.taskId}
        if(args==null || t==null)EntryPage("拆分收录",back){Text("请返回重新选择任务。")}
        else EntryScope("wrong/split?args="+entryArgs(args)){SplitCaptureDialog(vm,s,t,args.roles,args.base,args.personal,args.errors,args.method,args.correction,closeOwner(owner.id)){ids->ids.firstOrNull()?.let{open("wrong/bank-detail/"+RouteIds.encode(it))}}}
    }
    composable("review/paper-start"){owner->EntryScope("review/paper-start"){PaperExamStartDialog(vm,s,closeOwner(owner.id)){task(it)}}}
    composable("wrong/capture"){owner->EntryScope("wrong/capture"){WrongCaptureDialog(vm,s,closeOwner(owner.id)){open("wrong/bank-detail/"+RouteIds.encode(it))}}}
    composable("wrong/capture-queue"){owner->EntryScope("wrong/capture-queue"){CaptureQueueDialog(vm,s,closeOwner(owner.id)){ids->ids.firstOrNull()?.let{open("wrong/bank-detail/"+RouteIds.encode(it))}}}}
    composable("wrong/rules"){owner->EntryScope("wrong/rules"){WrongRuleDialog(vm,s.wrongRule(),closeOwner(owner.id))}}
    composable("wrong/nodes?args={args}"){owner->
        val args=readEntryArgs(owner.arguments?.getString("args"),NodePickerArgs::class.java) ?: NodePickerArgs(emptyList(),"wrong-node-filter")
        EntryScope("wrong/nodes?args="+entryArgs(args)){
            val host=LocalEntryNavigation.current
            NodePickerDialog(s,args.initial,{host?.finish?.invoke(args.replyKey,entryArgs(it))},closeOwner(owner.id),args.replyKey)
        }
    }
    composable("wrong/basket?args={args}"){owner->
        val filter=readEntryArgs(owner.arguments?.getString("args"),WrongFilter::class.java) ?: WrongFilter()
        EntryScope("wrong/basket?args="+entryArgs(filter)){ExamBasketDialog(vm,s,closeOwner(owner.id),{ids->open("wrong/review/"+RouteIds.encode(ids.joinToString(",")))},filter)}
    }
    composable("wrong/print?args={args}"){owner->
        val ids=readEntryArgs(owner.arguments?.getString("args"),Array<String>::class.java)?.toList().orEmpty()
        EntryScope("wrong/print?args="+entryArgs(ids)){PrintSheetDialog(vm,s,ids,closeOwner(owner.id))}
    }
    composable("wrong/save-filter?args={args}"){owner->
        val filter=readEntryArgs(owner.arguments?.getString("args"),WrongFilter::class.java) ?: WrongFilter()
        EntryScope("wrong/save-filter?args="+entryArgs(filter)){SaveWrongFilterDialog(vm,s,filter.subjectIds.toList(),filter.nodeIds.toList(),filter.errorTypes.toList(),filter.personalDifficulty.toList(),filter.status,closeOwner(owner.id))}
    }
    listOf("question-card","material","dispute").forEach{part->composable("wrong/$part/{id}"){owner->
        val id=RouteIds.decode(owner.arguments?.getString("id"));val w=s.wrong.find{it.id==id}
        EntryScope("wrong/$part/"+RouteIds.encode(id)){
            if(w==null)EntryPage("错题",back){Text("记录已移除。")}
            else when(part){
                "question-card"->QuestionCardDialog(vm,s,w,closeOwner(owner.id))
                "material"->MaterialLinkDialog(s,w,closeOwner(owner.id),::task)
                else->DisputeDialog(vm,w,s.wrongMeta(id) ?: s.synthesizedWrongMeta(w),closeOwner(owner.id))
            }
        }
    }}
    composable("node/evidence/{id}"){owner->val id=RouteIds.decode(owner.arguments?.getString("id"));val node=s.nodes.find{it.id==id}
        EntryScope("node/evidence/"+RouteIds.encode(id)){if(node==null)EntryPage("掌握度依据",back){Text("知识点已移除。")} else MasteryEvidenceDialog(s,node,closeOwner(owner.id),::task)}
    }
    listOf("edit","swap","formulas","help","wrong").forEach{part->
        val pattern="task/{id}/$part"+if(part=="wrong")"?image={image}" else ""
        composable(pattern){owner->
            val id=RouteIds.decode(owner.arguments?.getString("id"));val t=s.tasks.find{it.id==id};val imageId=owner.arguments?.getString("image").orEmpty()
            val target="task/"+RouteIds.encode(id)+"/$part"+if(part=="wrong")"?image="+imageId else ""
            EntryScope(target){
                val close=closeOwner(owner.id)
                if(t==null)EntryPage("学习任务",back){Text("任务已移除。")}
                else when(part){
                    "edit"->TaskEditor(vm,s,t,close)
                    "swap"->SwapTaskDialog(vm,s,t,close)
                    "formulas"->FormulaDialog(vm,id,close)
                    "help"->StuckDialog(vm,s,t,close,{open("task/"+RouteIds.encode(id)+"/formulas")},{open("task/"+RouteIds.encode(id)+"/bookmarks")},{open("review/vocabulary")},{open("hub/tools")})
                    else->WrongEditor(vm,t,s.images.find{it.id==imageId},close)
                }
            }
        }
    }
    listOf("card","card-edit").forEach{part->composable("hub/$part/{id}"){owner->
        val id=RouteIds.decode(owner.arguments?.getString("id"));val card=s.conceptCards().find{it.id==id}
        EntryScope("hub/$part/"+RouteIds.encode(id)){
            if(part=="card-edit")ConceptCardEditor(vm,s,card,closeOwner(owner.id))
            else if(card!=null)ConceptCardDetail(card,closeOwner(owner.id)) else EntryPage("概念卡",back){Text("卡片已移除。")}
        }
    }}
    composable("hub/book-toc?args={args}"){owner->
        val args=readEntryArgs(owner.arguments?.getString("args"),Array<String>::class.java)?.toList() ?: listOf("","")
        EntryScope("hub/book-toc?args="+entryArgs(args)){BookTocDialog(vm,s,args.getOrElse(0){""},args.getOrElse(1){""},closeOwner(owner.id))}
    }
}
