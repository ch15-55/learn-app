package cn.yanxu.study.engine

import cn.yanxu.study.data.SyllabusNode
import cn.yanxu.study.data.BookProgress

data class MaterialAssignment(val book:String,val chapter:String,val section:String,val read:String,val practice:String,val step:Int) {
    val title get()="${book.substringBefore('：').substringBefore('（').trim()} · $section · 小步$step"
    val text get()="书籍：$book\n小步序号：$step\n章节：$chapter → $section\n今天只读：$read\n今天只做：$practice\n收尾：完成对应5题小测；时间到了可以停，不追加整章任务。"
}

object StudyMaterials {
    fun assignment(n:SyllabusNode,minutes:Int,step:Int,progress:BookProgress=BookProgress(n.id)):MaterialAssignment {
        val number=n.id.substringAfterLast('-').toIntOrNull() ?: 0
        val count=(minutes/7).coerceIn(1,16)
        val topics=n.objective.split('、','；','，').filter{it.isNotBlank()}
        val topic=topics.getOrNull((step-1)%topics.size.coerceAtLeast(1)) ?: n.title
        val paragraphs=if(minutes<15)"1个定义段" else if(minutes<25)"2个讲解段" else "本小节讲解与例题"
        var book:String;val chapter:String;var read:String;var practice:String
        when {
            n.subjectId=="math"->{
                book=when(GentlePlanner.track(n)){"linear"->"张宇·线性代数分册";"probability"->"张宇·概率论与数理统计分册";else->"张宇·高等数学分册"}
                chapter=n.chapter.removePrefix("高等数学 · ")
                read="打开「$chapter」中「${n.title}」小节，只读「$topic」的$paragraphs。"
                practice="本小节基础例题/配套习题，从第一道未做题开始只做$count 道；先遮住解答，核对后结束。"
            }
            GentlePlanner.track(n)=="co"->{
                book="王道《计算机组成原理》"
                chapter=when(number){97->"第1章 计算机系统概述";98,99->"第2章 数据的表示和运算";100,101,102->"第3章 存储系统";103->"第4章 指令系统";104,105->"第5章 中央处理器";106->"第6章 总线";else->"第7章 输入/输出系统"}
                read="打开「$chapter」的「${n.title}」相关小节，只读「$topic」的$paragraphs，不要求读完整章。"
                practice="本章课后习题·选择题，找本小节对应题，从第一道未做题起只做$count 道；核对书后答案并圈一个错因。"
            }
            GentlePlanner.track(n)=="net"->{
                book="王道《计算机网络》"
                chapter=when(number){118->"第1章 计算机网络概述";119->"第2章 物理层";120,121->"第3章 数据链路层";122,123,124->"第4章 网络层";125,126->"第5章 传输层";127->"第6章 应用层";else->"第1–6章 跨层综合"}
                read="打开「$chapter」的「${n.title}」相关小节，只读「$topic」的$paragraphs；需要时打开下方已内置的课程讲解。"
                practice="本章课后习题·选择题，找本小节对应题，从第一道未做题起只做$count 道；不额外加整套题。"
            }
            n.subjectId=="cs"->{
                book=if(GentlePlanner.track(n)=="ds")"王道《数据结构》" else "王道《操作系统》"
                chapter="${n.chapter} → ${n.title}"
                read="打开「${n.title}」相关小节，只读「$topic」的$paragraphs。"
                practice="本小节基础例题或选择题，从第一道未做题起只做$count 道，核对后记录一个错因。"
            }
            n.subjectId=="english"->{
                book="黄皮书·英语一真题解析"
                chapter="阅读理解·从你所购真题册第一套的第1篇开始，之后沿书签继续"
                read=if(n.id=="english-129")"从当前精读文章找${minOf(15,3+minutes/5)}个未掌握的词，核对语境义；随后只读相邻的2句。" else "沿上次书签只精读${if(minutes<15)2 else 4}句：先找主干，再对照精读解析；读完一篇才换下一篇。"
                practice=if(n.id=="english-129")"遮住释义回忆刚选的词，只标记没记住的词，不另背一整单元。" else if(progress.nextExercise.isNotBlank())"本篇阅读题从第${progress.nextExercise}题继续，只做1道，回原文画出证据；本篇已做完就重看一道旧错题。" else "本篇阅读题从第一道未做题继续，只做1道，回原文画出证据；题号尚未按本篇练习集合核准。"
            }
            n.subjectId=="politics"->{
                book=n.resource;chapter=n.chapter;read="${n.title}：只读「$topic」1段";practice="从书签题号开始完成$count 道对应选择题"
            }
            else->{
                book="C++·内置独立编程练习"
                chapter="C++基础 → ${n.title}"
                read="只看「$topic」的一个最小示例，不新增其他语言任务。"
                practice=when(number){67->"写一个读入两个整数并输出和的小程序，只试1组输入。";68->"先预测5/2和5/2.0的结果，再写两行输出核对。";69->"写一个判断整数正负的if分支，只测0和1。";70->"用for累加1到5并输出，解释循环何时停止。";else->"围绕「${n.title}」独立写一个最小代码片段，验证1组正常输入后结束。"}
            }
        }
        if(progress.book.isNotBlank())book=progress.book
        else if(n.resource.isNotBlank() && !n.resource.contains("对应知识点章节") && !n.resource.contains("按自备版本") && !n.resource.startsWith("黄皮书英语一真题") && !n.resource.startsWith("黄皮书英语一：") && !n.resource.startsWith("张宇考研数学："))book=n.resource
        val defaultResource=n.resource.startsWith("王道考研") || n.resource.startsWith("张宇考研数学") || n.resource.startsWith("黄皮书英语一")
        if(progress.book.isBlank() && defaultResource)book=OwnedBooks.book(n.id).ifBlank{book}
        if(defaultResource && progress.book.isBlank())OwnedBooks.location(n.id,progress.sectionIndex+1)?.let{where->
            read="${OwnedBooks.EDITION} · $where。只完成下面指定的小段，不要求一次读完所列页码。$read"
            practice="$where 的配套练习：$practice"
        }
        // 书签只对"它所属的小节"有效：小节确认完成后，旧书签不再冒充当前位置。
        if(progress.locator.isNotBlank() && progress.locatorSection==progress.sectionIndex)read="从书签「${progress.edition} ${progress.locator}」继续。$read"
        if(progress.nextExercise.isNotBlank())practice=practice.replace("从第一道未做题起", "从第${progress.nextExercise}题起").replace("从第一道未做题", "从第${progress.nextExercise}题")
        practice+=" 最后用${1+(minutes-15).coerceAtLeast(0)%5}分钟逐项解释已选答案；每增加一分钟，多检查一个判断依据。"
        if(n.subjectId=="cpp")read+="\n最小示例：\n"+CppExamples.forNode(n.id)
        return MaterialAssignment(book,chapter,n.title,read,practice,step)
    }
    fun fields(text:String):Map<String,String> {
        val headers=setOf("书籍","小步序号","章节","今天只读","教学正文","今天只做","收尾","范围")
        val values=linkedMapOf<String,String>();var current=""
        text.lineSequence().forEach{line->
            val key=line.substringBefore('：')
            if(line.contains('：') && key in headers){current=key;values[key]=line.substringAfter('：')}
            else if(current.isNotBlank())values[current]=values[current]+"\n"+line
        }
        // lineSequence 在文本以换行结尾时会多给出一行空串，不能把它写进书名或收尾。
        return values.mapValues{(_,value)->value.trimEnd('\n')}
    }

    /** 首页焦点：当前小节做标题，书名用短名。完整书名留在展开里。 */
    fun focusHeading(customSource:String, fallbackTitle:String): Pair<String,String> {
        val section=cn.yanxu.study.engine.FoundationHorizon.sourceField(customSource,"小节").ifBlank {
            cn.yanxu.study.engine.FoundationHorizon.sourceField(customSource,"章节").substringAfterLast('→').trim()
        }.ifBlank { fallbackTitle.substringAfterLast('·').trim() }
        return section.ifBlank { fallbackTitle } to shortBookName(cn.yanxu.study.engine.FoundationHorizon.sourceField(customSource,"书籍"))
    }

    fun shortBookName(raw:String):String {
        val clean=raw.substringBefore('（').trim()
        if(clean.isBlank())return ""
        val inner=Regex("《([^》]+)》").find(clean)?.groupValues?.get(1).orEmpty()
        val who=clean.substringBefore('《').substringBefore('：').trim()
        val what=when {
            inner.contains("高等数学") -> "高等数学"
            inner.contains("线性代数") -> "线性代数"
            inner.contains("概率") -> "概率论"
            inner.contains("计算机网络") -> "计算机网络"
            inner.contains("组成原理") -> "计算机组成"
            inner.contains("操作系统") -> "操作系统"
            inner.contains("数据结构") -> "数据结构"
            inner.contains("英语") -> "英语一"
            inner.contains("通关讲义") -> "通关讲义"
            inner.isNotBlank() -> inner.substringAfterLast('·').take(8)
            else -> ""
        }
        return listOf(who,what).filter{it.isNotBlank()}.joinToString(" · ").ifBlank{clean.take(12)}
    }

    /** 展开材料时去掉「依赖：无」和内部绑定行，避免占掉首页。 */
    fun materialSummary(customSource:String):String = customSource.lineSequence().filter{line->
        if(!line.contains('：'))return@filter line.isNotBlank()
        val key=line.substringBefore('：').trim()
        val value=line.substringAfter('：').trim()
        if(key=="绑定")return@filter false
        if(key=="依赖" && (value.isBlank() || value=="无" || value.startsWith("无")))return@filter false
        true
    }.joinToString("\n")
}
