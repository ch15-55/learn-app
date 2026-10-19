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
            // v3 分层题库：2 道中等多选（概念多选 + 应用多选）+ 1 道简单单选 + 2 道困难单选。
            // 小测只有 5 题，无法精确复刻题库的 20/50/30，这里保证简单与困难每次至少各占 1、2 题，
            // 且 3 单选 + 2 多选的结构约束不被破坏；应用多选（a4，applied:true）每卷必出，保留应用层证据。
            val multi=graded.filter{it.multiple}.shuffled(random).take(2)
            val easy=graded.filter{it.difficulty==1 && !it.multiple}.shuffled(random).take(1)
            val hard=graded.filter{it.difficulty==3}.shuffled(random).take(2)
            return (multi+easy+hard).shuffled(random)
        }
        val applications=all.filter{it.id.contains("-a")}.shuffled(random).take(1)
        return applications+all.filter{!it.multiple && it !in applications}.shuffled(random).take(3-applications.size)+all.filter{it.multiple}.shuffled(random).take(2)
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
data class QuizResult(val version:Int=1,val questions:List<QuizQuestion>,val selections:List<List<Int>>,val independence:Int,val submittedAt:Long,val guessFlags:List<Boolean>?=null,val toolAssisted:Boolean=false) {
    val correctCount get()=questions.indices.count{questions[it].correct(selections[it].toSet())}
    val accuracy get()=correctCount*100/questions.size
    val guessCount get()=guessFlags.orEmpty().count{it}
    fun validate() {
        require(version==1 && questions.size==5 && selections.size==5 && independence in 0..3 && submittedAt>=0 && questions.map{it.id}.distinct().size==5)
        require(guessFlags==null || guessFlags.size==5){"猜测标记必须对应5道题"}
        questions.forEachIndexed { i,q->q.validate();require(selections[i].isNotEmpty() && selections[i].distinct().size==selections[i].size && selections[i].all{it in q.options.indices} && (q.multiple || selections[i].size==1)) }
    }
    companion object { const val PREFIX="yanxu-quiz-v1:" }
}

/**
 * F05：蒙对/不确定不影响客观得分，但不再算“独立完成”的掌握证据。
 * 客观正确率保持原样；独立程度至少降为 1（借助了提示/资料）。
 */
fun effectiveQuizIndependence(independence:Int, guessFlags:List<Boolean>?, toolAssisted:Boolean=false):Int {
    if(toolAssisted)return maxOf(independence,1)
    if(guessFlags?.any{it}!=true)return independence
    return maxOf(independence,1)
}
