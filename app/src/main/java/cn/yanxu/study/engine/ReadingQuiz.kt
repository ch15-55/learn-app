package cn.yanxu.study.engine

/** Original short passages; explicitly not copied from the user's paper book. */
object ReadingQuiz {
    fun questions(nodeId:String,seed:Int):List<QuizQuestion> {
        val groups=listOf(
            listOf("A college library extended its opening hours during the exam week. Visits after nine doubled, but total daily visits barely changed. Interviews suggested that many students had moved their usual afternoon study sessions to the evening. The librarian therefore warned that late-night visits alone could not show whether more students were studying.",
                "Why did late-night visits increase?","Many students changed their study time.","The library admitted only new students.","Every student studied twice as long.","Afternoon opening hours were cancelled.",
                "Which inference is supported?","More evening visits need not mean more daily visitors.","The new hours had no value to anyone.","All students preferred late-night study.","Daily visits necessarily doubled.",
                "The librarian's attitude toward the late-night figure is best described as:","Cautious about what it proves.","Certain that study time doubled.","Hostile to all library users.","Uninterested in evidence.",
                "The library extended its opening hours.","Total daily visits barely changed.","Total daily visits doubled.","The librarian cancelled interviews.",
                "Compare daily totals with evening totals.","Check whether students moved existing sessions.","Count every visit as a different person.","Infer exam scores directly from visits.",
                "晚间翻倍、全天几乎不变，访谈指出时段转移；因此不能从局部数字推断参与人数或总学习量。"),
            listOf("Researchers gave two groups the same vocabulary list. One group read each word five times in a single session. The other recalled the words without looking, then returned to them on three later days. A week later, the second group remembered more. The researchers stressed that the small experiment did not prove that rereading was useless; it suggested a benefit from spaced retrieval under these conditions.",
                "What differed between the two groups?","How and when they practised.","The vocabulary list they received.","The language of the final test.","The number of weeks in the study.",
                "What can reasonably be concluded?","Spaced recall helped in this experiment.","Rereading never helps anyone.","All memory problems have been solved.","The second group had an easier word list.",
                "Why is the final sentence included?","To limit the scope of the conclusion.","To reject the reported result entirely.","To advertise a new dictionary.","To claim the experiment covered everyone.",
                "Both groups received the same list.","The second group returned on later days.","The first group recalled words over three later days.","No memory test was conducted.",
                "Ask whether the result applies to larger samples.","Distinguish retrieval from repeated exposure.","Treat one small study as a universal law.","Ignore the conditions of practice.",
                "同一词表排除材料差异；实验支持特定条件下的间隔提取，不支持‘重读永远无用’等绝对推断。")
        )
        val g=groups[Math.floorMod(seed+nodeId.hashCode(),groups.size)]
        if(nodeId=="english-135") {
            if(Math.floorMod(seed,2)==1) {
                val passage=groups[1][0]
                fun word(i:Int,prompt:String,options:List<String>,answers:List<Int>,why:String)=QuizQuestion("$nodeId:context:$seed:$i","自编语境阅读补测（非黄皮书原题）\n$passage\n\n$prompt",options,answers,why)
                return listOf(
                    word(1,"In the passage, recalled the words without looking means:",listOf("Tried to remember them without seeing them.","Read them aloud five times.","Copied them into a notebook.","Translated them into another language."),listOf(0),"recall是不看材料主动回忆，与re-read（重读）相对。"),
                    word(2,"The second group returned to the words on three later days means:",listOf("They practised again on separate days.","They studied for three hours at once.","They forgot the list after a week.","They changed the vocabulary list."),listOf(0),"later days说明练习分散在不同日期，即间隔。"),
                    word(3,"The researchers stressed that ... suggests:",listOf("They wanted to limit how far the result is generalised.","They were certain rereading is useless.","They had no data at all.","They wanted to advertise a dictionary."),listOf(0),"stressed引出对结论范围的限制，避免过度概括。"),
                    word(4,"Which TWO statements are supported by the passage?",listOf("Spaced recall helped in this experiment.","The experiment does not prove rereading is useless.","Rereading never helps anyone.","All learners improve equally."),listOf(0,1),"原文只支持特定条件下的收益，并明确否认‘重读永远无用’。"),
                    word(5,"Which TWO conditions matter when judging the conclusion?",listOf("Sample size and task type.","Whether practice was spaced or massed.","The researchers' university ranking.","The number of pages in a dictionary."),listOf(0,1),"判断结论要回到样本、任务与练习方式，而不是与研究无关的信息。"))
            }
            val passage=groups[0][0]
            fun word(i:Int,prompt:String,options:List<String>,answers:List<Int>,why:String)=QuizQuestion("$nodeId:context:$seed:$i","自编语境阅读补测（非黄皮书原题）\n$passage\n\n$prompt",options,answers,why)
            return listOf(
                word(1,"In the passage, extended its opening hours means:",listOf("Kept the library open longer.","Made the building taller.","Reduced the number of seats.","Cancelled the exam week."),listOf(0),"opening hours是开放时间，extended说明延长，而不是扩建图书馆。"),
                word(2,"Total daily visits barely changed means:",listOf("Daily visits changed very little.","Daily visits doubled.","Nobody visited.","Every visit lasted longer."),listOf(0),"barely意为几乎不，作用于changed，不能只看晚间数据。"),
                word(3,"Therefore introduces:",listOf("A conclusion based on the previous evidence.","An unrelated example.","A different person's name.","The opposite of all earlier facts."),listOf(0),"therefore引出基于全天数据及访谈的结论。"),
                word(4,"Which TWO paraphrases fit the context?",listOf("usual sessions: regular study periods","barely changed: remained nearly the same","interviews: final exam marks","doubled: decreased to half"),listOf(0,1),"usual表示平常的；barely changed表示几乎没变，不能理解为完全相同。"),
                word(5,"Which TWO clues help explain the higher evening count?",listOf("Students moved afternoon sessions.","The library stayed open longer.","Daily visits doubled.","All students stopped studying."),listOf(0,1),"词汇理解需联系文章证据；原文明确提到开放时间延长及学习时段转移。"))
        }
        fun single(i:Int,offset:Int)=QuizQuestion("$nodeId:reading:$seed:$i","自编阅读技能补测（非黄皮书原题）\n${g[0]}\n\n${g[offset]}",g.subList(offset+1,offset+5),listOf(0),g.last()+" 正确项：${g[offset+1]}。")
        fun multiple(i:Int,offset:Int,prompt:String)=QuizQuestion("$nodeId:reading:$seed:$i","自编阅读技能补测（非黄皮书原题）\n${g[0]}\n\n$prompt",g.subList(offset,offset+4),listOf(0,1),g.last()+" 正确依据：${g[offset]}；${g[offset+1]}。")
        return listOf(single(1,1),single(2,6),single(3,11),multiple(4,16,"Which TWO statements are directly supported by the passage?"),multiple(5,20,"Which TWO checks are reasonable when evaluating the conclusion?"))
    }
}
