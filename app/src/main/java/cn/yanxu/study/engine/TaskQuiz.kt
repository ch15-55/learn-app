package cn.yanxu.study.engine

import com.google.gson.Gson

data class QuizQuestion(val id:String,val prompt:String,val options:List<String>,val answers:List<Int>,val explanation:String,val applied:Boolean?=null,val coversCurrent:Boolean?=null,val difficulty:Int?=null) {
    val multiple get()=answers.size>1
    /** 新卷用显式 applied。旧题库没有该字段时，才退回历史上的题号标记，不能用题号片段给新卷分类。 */
    fun isApplied()=applied ?: (id.contains(":applied:")||id.endsWith("-a1"))
    fun correct(selection:Set<Int>)=selection==answers.toSet()
    fun validate() { require(id.isNotBlank() && prompt.isNotBlank() && options.size==4 && options.distinct().size==4 && explanation.isNotBlank() && answers.isNotEmpty() && answers.distinct().size==answers.size && answers.all{it in options.indices}) }

    /** 题目内容身份：题干+选项内容集合+正确选项内容；选项顺序变化仍视为同题，参数变化仍是不同变式。 */
    fun stableKey():String {
        val optionTexts=options.sorted()
        val correctTexts=answers.map{options[it]}.sorted()
        val raw=prompt+"\u0001"+optionTexts.joinToString("\u0001")+"\u0001"+correctTexts.joinToString("\u0001")
        val digest=java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString(""){"%02x".format(it)}
    }

    /** 含选项排列的提交身份。题干、答案或顺序变了，旧下标就不能记到新卷上。 */
    fun orderedSeal():String {
        val appliedFlag=if(applied==true)"1" else "0"
        val raw=listOf(id,prompt,options.joinToString("\u0002"),answers.joinToString(","),explanation,appliedFlag).joinToString("\u0001")
        val digest=java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString(""){"%02x".format(it)}
    }
}
data class QuizBank(val format:String,val version:Int,val nodes:Map<String,List<QuizQuestion>>) {
    fun questions(nodeId:String,seed:Int=0):List<QuizQuestion> {
        val all=nodes[nodeId].orEmpty()
        if(seed==0)return all.take(5)
        val random=kotlin.random.Random(seed)
        val graded=all.filter{it.difficulty!=null}
        if(graded.size>=5){
            // 全量中等以上题库：简单题已废止，题库只有中等(2)与较难(3)。
            // 旧逻辑依赖「2 多选 + 1 简单 + 2 困难」，删掉简单题后会只剩 4 题，
            // 且多选集合与困难集合可能取到同一题。这里改为：
            //   1) 多选池取 2 道，应用多选优先，保证应用层证据不丢；
            //   2) 单选池取 3 道，较难单选优先，凑满 3 单选 + 2 多选；
            //   3) 全部按题号去重，保证恰好 5 个不同题目；
            //   4) 只有确实不够 5 题时才用剩余题兜底，避免把多选数凑成 3。
            val multiPool=graded.filter{it.multiple}.shuffled(random)
            val singlePool=graded.filter{!it.multiple}.shuffled(random)
            val chosenMulti=LinkedHashSet<QuizQuestion>()
            multiPool.filter{it.applied==true}.forEach{ if(chosenMulti.size<2)chosenMulti.add(it) }
            multiPool.forEach{ if(chosenMulti.size<2)chosenMulti.add(it) }
            val chosenSingle=LinkedHashSet<QuizQuestion>()
            singlePool.filter{it.difficulty==3}.forEach{ if(chosenSingle.size<3)chosenSingle.add(it) }
            singlePool.forEach{ if(chosenSingle.size<3)chosenSingle.add(it) }
            val picked=LinkedHashSet<QuizQuestion>()
            (chosenMulti+chosenSingle).forEach{picked.add(it)}
            if(picked.size<5){
                graded.filter{!picked.contains(it)}.shuffled(random).forEach{ if(picked.size<5)picked.add(it) }
            }
            if(picked.size>=5)return picked.toList().shuffled(random)
        }
        // 旧题库兜底（无 difficulty 字段的存量题）：同样保证 3 单选 + 2 多选且题号不重复。
        val picked=LinkedHashSet<QuizQuestion>()
        all.filter{it.id.contains("-a")}.shuffled(random).take(1).forEach{picked.add(it)}
        all.filter{!it.multiple && it !in picked}.shuffled(random).forEach{ if(picked.count{q->!q.multiple}<3)picked.add(it) }
        all.filter{it.multiple && it !in picked}.shuffled(random).forEach{ if(picked.count{q->q.multiple}<2)picked.add(it) }
        all.filter{it !in picked}.shuffled(random).forEach{ if(picked.size<5)picked.add(it) }
        return picked.toList()
    }
    fun validate() {
        require(format=="yanxu-quiz-bank" && version in 1..2)
        require(nodes.values.flatten().map{it.id}.distinct().size==nodes.values.sumOf{it.size})
        nodes.values.forEach { questions->
            require(questions.size>=5 && questions.count{it.multiple}>=2 && questions.count{!it.multiple}>=3)
            questions.forEach{it.validate()}
        }
    }
    companion object {
        fun parse(json:String)=Gson().fromJson(json,QuizBank::class.java).also{it.validate()}
    }
}
/**
 * 2026-11-02（A05 复核）：[sessionId] 是"这一次作答会话"的身份。
 * 去重按会话身份判定：同一次会话连点提交算重复，同会话之外的重做（同日或跨日）都是新的作答。
 * 旧记录没有这个字段，按空串处理。
 */
data class QuizResult(val version:Int=1,val questions:List<QuizQuestion>,val selections:List<List<Int>>,val independence:Int,val submittedAt:Long,val guessFlags:List<Boolean>?=null,val sessionId:String="") {
    val correctCount get()=questions.indices.count{questions[it].correct(selections[it].toSet())}
    val accuracy get()=correctCount*100/questions.size
    val guessCount get()=guessFlags.orEmpty().count{it}
    /**
     * 2026-11-02（A02）：混合卷的应用证据按**应用题子集**算。
     * 整卷没有应用题时返回 null；调用方据此回退到整卷正确率，不假装存在应用证据。
     */
    fun appliedAccuracy():Int? {
        val applied=questions.indices.filter{questions[it].isApplied()}
        if(applied.isEmpty())return null
        return applied.count{questions[it].correct(selections[it].toSet())}*100/applied.size
    }
    fun validate() {
        require(version==1 && questions.size==5 && selections.size==5 && independence in 0..3 && submittedAt>=0 && questions.map{it.id}.distinct().size==5)
        require(guessFlags==null || guessFlags.size==5){"猜测标记必须对应5道题"}
        questions.forEachIndexed { i,q->
            q.validate()
            val picked=selections[i]
            if(picked.isEmpty())return@forEachIndexed
            require(picked.distinct().size==picked.size && picked.all{it in q.options.indices} && (q.multiple || picked.size==1))
        }
    }
    companion object { const val PREFIX="yanxu-quiz-v1:" }
}

/**
 * F05：蒙对/不确定不影响客观得分，但不再算“独立完成”的掌握证据。
 * 客观正确率保持原样；独立程度至少降为 1（借助了提示/资料）。
 */
fun effectiveQuizIndependence(independence:Int, guessFlags:List<Boolean>?):Int {
    if(guessFlags?.any{it}!=true)return independence
    return maxOf(independence,1)
}

/**
 * 2026-11-02（A02）：从作答备注还原这次小测的结果。
 * 只有真实小测提交才带这个前缀；完成副本、自评和重做都返回 null，
 * 因此不能被当成一次客观小测成绩。
 */
fun parseQuizResult(comment:String):QuizResult? = comment.takeIf{it.startsWith(QuizResult.PREFIX)}
    ?.let{runCatching{Gson().fromJson(it.removePrefix(QuizResult.PREFIX),QuizResult::class.java)}.getOrNull()}
