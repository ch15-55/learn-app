package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.QuizResult
import cn.yanxu.study.engine.QuizQuestion
import cn.yanxu.study.engine.QuizRetryLoop
import cn.yanxu.study.engine.QuizRetrySession
import java.time.LocalDate
import java.util.UUID

// 同义词（big/large 都是“大的”）是合法词表内容，只按英文词去重；干扰项在出题时另做去重。
fun BookProgress.wordPairs()=vocabulary.lineSequence().map{it.split('=',limit=2)}.filter{it.size==2 && it.all{v->v.isNotBlank()}}.map{it[0].trim() to it[1].trim()}.distinctBy{it.first.lowercase()}.toList()

private val vocabDistractors=listOf("ephemeral","pragmatic","coherent","subtle","obsolete","tentative","implicit","plausible","arbitrary","cohesive","redundant","concise","inherent","marginal","sparse","vividly")
private val meaningFillers=listOf("快速的","昂贵的","复杂的","稀少的","安静的","临时的","明显的","粗糙的")

/** 合法词表必须产出 5 道各含 4 个互异选项的题。干扰词不够时改考语境义，不用通用学习建议充数。 */
fun vocabularyQuestions(taskId:String,round:Int,progress:BookProgress,random:kotlin.random.Random):List<QuizQuestion> {
    val pairs=progress.wordPairs()
    if(pairs.isEmpty())return emptyList()
    if(pairs.size<5)return shortVocabulary(taskId,round,progress,pairs,random)
    fun meaning(pair:Pair<String,String>):QuizQuestion {
        val meanings=(listOf(pair.second)+pairs.filter{it.first!=pair.first}.shuffled(random).map{it.second}).distinct().toMutableList()
        meaningFillers.shuffled(random).forEach{if(meanings.size<4 && it !in meanings)meanings+=it}
        return QuizQuestion("${taskId}:$round:m:${pair.first}","${progress.edition} ${progress.locator}\n${progress.passage.take(400)}\n「${pair.first}」在本次所读材料中记录的语境义是？",meanings.take(4),listOf(0),"你的材料记录：${pair.first} = ${pair.second}。请回到该句核对。")
    }
    return pairs.shuffled(random).take(5).mapIndexed{i,pair->
        val built=if(i==2 && progress.passage.isNotBlank() && pairs.any{Regex("\\b"+Regex.escape(it.first)+"\\b",RegexOption.IGNORE_CASE).containsMatchIn(progress.passage)}) {
            val target=pairs.first{Regex("\\b"+Regex.escape(it.first)+"\\b",RegexOption.IGNORE_CASE).containsMatchIn(progress.passage)}
            val blank=Regex("\\b"+Regex.escape(target.first)+"\\b",RegexOption.IGNORE_CASE).replaceFirst(progress.passage,"____")
            val options=(listOf(target.first)+pairs.filter{it.first!=target.first}.map{it.first}.shuffled(random)).distinct().take(4)
            if(options.size==4)QuizQuestion("${taskId}:$round:$i","${progress.edition} ${progress.locator}\n按今天精读的原句填空：\n$blank",options,listOf(0),"书签原句：${progress.passage}。填入${target.first}，回忆它在句中的作用与语境义。") else meaning(pair)
        } else if(i<3) meaning(pair) else if(i==3) {
            val extras=vocabDistractors.filter{w->pairs.none{it.first.equals(w,true)}}.shuffled(random)
            val options=(listOf(pair.first)+pairs.filter{it.first!=pair.first}.map{it.first}.shuffled(random)+extras).distinct().take(4)
            if(options.size==4 && pair.first in options)QuizQuestion("${taskId}:$round:$i","${progress.edition} ${progress.locator}\n已经记下的语境义「${pair.second}」对应本次记录的哪一个词？",options,listOf(options.indexOf(pair.first)),"你的材料记录：${pair.first} = ${pair.second}。没有原句就不另编句子。")
            else meaning(pair)
        } else meaning(pair)
        require(built.options.size==4 && built.options.distinct().size==4 && built.answers.isNotEmpty()){"词表题无法组成4个选项"}
        built.withShuffledOptions(random)
    }
}

/** 已记录的词不足 5 个时，仍只考这些词，用不同问法凑满五题。不把未记录的词算成已学。 */
private fun shortVocabulary(taskId:String,round:Int,progress:BookProgress,pairs:List<Pair<String,String>>,random:kotlin.random.Random):List<QuizQuestion> {
    val meanings=meaningFillers.filter{filler->pairs.none{it.second==filler}}
    val words=vocabDistractors.filter{word->pairs.none{it.first.equals(word,true)}}
    fun choose(correct:List<String>,pool:List<String>):Pair<List<String>,List<Int>> {
        val base=(correct+pool.filter{it !in correct}.distinct().shuffled(random)).distinct().take(4)
        require(base.size==4 && correct.all{it in base}){"词表题无法组成4个选项"}
        val options=base.shuffled(random)
        val answers=options.indices.filter{options[it] in correct}
        require(answers.isNotEmpty())
        return options to answers
    }
    return (0..4).map { slot ->
        val pair=pairs[slot % pairs.size]
        val (prompt,correct,pool)=when(slot) {
            0 -> Triple("已记录的词「${pair.first}」在本次材料里的语境义是哪一项？",listOf(pair.second),pairs.map{it.second}+meanings)
            3 -> Triple("下面哪一项是「${pair.first}」已经记下的释义？未记录的词不算已经背过。",listOf(pair.second),pairs.map{it.second}+meanings)
            1 -> Triple("语境义「${pair.second}」对应哪一个已经记录的词？",listOf(pair.first),pairs.map{it.first}+words)
            4 -> Triple("「${pair.second}」是哪一个已记录英文词的语境义？",listOf(pair.first),pairs.map{it.first}+words)
            else -> Triple("「${pair.first}」已经记下的语境义是哪一项？没有原句就不另编句子。",listOf(pair.second),pairs.map{it.second}+meanings)
        }
        val (options,answers)=choose(correct,pool)
        QuizQuestion(
            "$taskId:$round:recorded:$slot",
            "${progress.edition} ${progress.locator}\n$prompt".trim(),
            options,
            answers,
            "只使用已经记录的词：${pairs.joinToString("、"){"${it.first}=${it.second}"}}。未记录的词不是本题的正确项，也不记成已经背完。"
        ).withShuffledOptions(random)
    }
}

/** 绑卷或第一次组卷时打乱一次。续答和历史沿用当时保存的选项顺序，不再重排。 */
private fun QuizQuestion.withShuffledOptions(random:kotlin.random.Random):QuizQuestion {
    if(options.size<2)return this
    val order=options.indices.toList().shuffled(random)
    val answers=this.answers.map{order.indexOf(it)}.sorted()
    require(answers.all{it>=0} && answers.distinct().size==answers.size){"选项打乱后答案下标丢失"}
    return copy(options=order.map{options[it]},answers=answers)
}

data class WrongMerge(val keep: List<WrongQuestion>, val deleteIds: List<String>)

fun QuizWrongAttempt.sameOptionMeaning(other: QuizWrongAttempt): Boolean {
    if(date!=other.date || selected!=other.selected)return false
    val left=options; val right=other.options
    if(left==null || right==null)return false
    return left==right
}

/** 同一天的最新记录里只要还有未解决，合并后就保持未解决。没有作答日期时，必须每一行都已解决才标成已解决。 */
fun mergedWrongResolved(group: List<WrongQuestion>): Boolean {
    val dated=group.map { row->row to parseWrongSnapshot(row.solution)?.allAttempts?.map{it.date}?.maxOrNull() }
    val known=dated.filter{it.second!=null}
    if(known.isEmpty())return group.all{it.resolved}
    val latest=known.maxOf{it.second!!}
    return known.filter{it.second==latest}.all{it.first.resolved}
}

/** 同一题的重复错题行合并为一行。只合并日期、下标和选项文字都相同的作答；选项缺失的旧记录保留，不猜测。 */
fun mergeWrongRows(rows: List<WrongQuestion>): WrongMerge {
    val groups=rows.groupBy{w->parseWrongSnapshot(w.solution)?.question?.stableKey()?.let{w.nodeId+":"+it} ?: w.id}
    val keep=mutableListOf<WrongQuestion>(); val delete=mutableListOf<String>()
    groups.values.forEach { group->
        if(group.size<2)return@forEach
        val snaps=group.mapNotNull{row->parseWrongSnapshot(row.solution)?.let{row to it}}
        if(snaps.size<2)return@forEach
        val primary=snaps.minBy{it.first.id}
        val attempts=mutableListOf<QuizWrongAttempt>()
        snaps.flatMap{it.second.allAttempts}.forEach { attempt->
            if(attempts.none{it.sameOptionMeaning(attempt)})attempts+=attempt
        }
        val merged=primary.second.copy(attempts=attempts)
        keep+=primary.first.copy(resolved=mergedWrongResolved(group),solution=WRONG_SNAPSHOT_PREFIX+gson().toJson(merged))
        snaps.filter{it.first.id!=primary.first.id}.forEach{delete+=it.first.id}
    }
    return WrongMerge(keep,delete)
}

fun wrongRowFor(rows: List<WrongQuestion>, nodeId: String, stable: String): WrongQuestion? =
    rows.filter{it.nodeId==nodeId && (it.id=="quiz-wrong:$stable" || parseWrongSnapshot(it.solution)?.question?.stableKey()==stable)}.minByOrNull{it.id}

fun Repository.questions(s:StudySnapshot,task:LearningTask):List<QuizQuestion> = taskQuiz(s,task).questions

suspend fun Repository.saveQuiz(taskId:String,selections:List<List<Int>>,independence:Int,questionIds:List<String>?=null,fingerprint:String?=null,assessmentId:String?=null,paperSeal:String?=null,guessFlags:List<Boolean>?=null,sessionId:String=""):QuizResult = db.withTransaction {
    val task=dao.tasks().firstOrNull{it.id==taskId} ?: error("任务已调整，请重新打开")
    val snapshot=snapshot()
    val draft=snapshot.record<QuizDraft>("quiz-draft:$taskId")
    val binding=snapshot.record<TaskQuizBinding>("task-quiz:$taskId") ?: error("这道任务还没有定制小测")
    val bound=taskQuiz(snapshot,task)
    require(!bound.stale && bound.questions.size==5){bound.message.ifBlank{"这道任务还没有定制小测"}}
    val draftMatches=draft?.active==true && sameOrderedPaper(draft.questions,bound.questions)
    if(draft?.active==true && !draftMatches)error("这份草稿和当前小测不一致")
    val questions=if(draftMatches)draft!!.questions else bound.questions
    val claimsIdentity=questionIds!=null || fingerprint!=null || assessmentId!=null || paperSeal!=null
    if(claimsIdentity){
        // 带了题号或范围却没有卷身份和内容印章的旧请求直接拒绝，不能按当前卷给旧下标记分。
        require(questionIds!=null && fingerprint!=null && !assessmentId.isNullOrBlank() && !paperSeal.isNullOrBlank()){"提交缺少题目内容身份"}
        require(fingerprint==quizScopeFingerprint(task,snapshot.progress(task.nodeId))){"这份小测的范围已经变了，请重新打开后再提交"}
        require(assessmentId==binding.assessmentId && questionIds==questions.map{it.id} && paperSeal==quizPaperSeal(binding.assessmentId,questions)){"这份小测已经换成另一版，旧的选择不能记到新卷上"}
    }
    // 没带身份声明的进程内调用，只给这次事务里已经绑定的卷记分。这不是跳过印章校验。
    require(sameOrderedPaper(questions,bound.questions)){"这份草稿和当前小测不一致"}
    require(guessFlags==null || guessFlags.size==5){"猜测标记必须对应5道题"}
    // D07：先校验原始独立程度枚举，再应用辅助降级。非法值（如 -1 或超过 3）直接拒绝，
    // 不插入尝试、不清草稿、不改掌握度；不能被 maxOf 静默转成合法结果。
    require(independence in 0..3){"请先选择这次是怎样完成的（独立程度）"}
    val assisted=snapshot.record<QuizAssistance>("quiz-assistance:$taskId")?.paperSeal==quizPaperSeal(binding.assessmentId,questions)
    val recordedIndependence=cn.yanxu.study.engine.effectiveQuizIndependence(if(assisted)maxOf(independence,1) else independence,guessFlags)
    val result=QuizResult(questions=questions,selections=selections,independence=recordedIndependence,submittedAt=System.currentTimeMillis(),guessFlags=guessFlags,sessionId=sessionId)
    result.validate()
    val today=LocalDate.now().toString()
    val due=LocalDate.now().plusDays(1).toString()
    // 应用题看题目上的显式标记；旧题库没有标记时才用历史上的题号。
    val mode=if(result.questions.any{it.isApplied()})"应用小测" else "知识点小测"
    // 2026-11-02（A05 复核）：去重按**一次作答会话的身份**判定，不再按"同一天同卷同答案"。
    // - 带会话身份：同一次会话里连点提交 → 返回已有成绩，不另写尝试、不另记错题；
    //   同会话之外的重做（同日重做、跨日重做）都是新的作答，必须独立保存并清草稿/清会话。
    // - 没有会话身份的旧记录：退回旧口径（同一天 + 同内容），保持兼容。
    val priorSame=if(sessionId.isNotBlank()){
        dao.attempts().filter{it.taskId==taskId && it.mode in setOf("知识点小测","应用小测")}
            .mapNotNull{row->quizResult(row)?.let{parsed->row to parsed}}
            .firstOrNull{(_,parsed)->parsed.sessionId==sessionId}
    }else{
        dao.attempts().filter{it.taskId==taskId && it.date==today && it.mode in setOf("知识点小测","应用小测")}
            .mapNotNull{row->quizResult(row)?.let{parsed->row to parsed}}
            .firstOrNull{(_,parsed)->
                parsed.questions.map{it.id}==questions.map{it.id} && parsed.selections==selections && parsed.independence==recordedIndependence
            }
    }
    if(priorSame!=null)return@withTransaction priorSame.second
    val attemptId="quiz:${UUID.randomUUID()}"
    dao.putAttempts(listOf(PracticeAttempt(attemptId,taskId,task.nodeId,today,result.accuracy,recordedIndependence,mode,QuizResult.PREFIX+gson.toJson(result))))
    // 同一题追加到已有错题行，并记下这一次的选项顺序。旧编号也按题目身份找到，不再另长一行。
    result.questions.forEachIndexed { i,q->
        if(!q.correct(result.selections[i].toSet())) {
            val stable=q.stableKey()
            val existing=wrongRowFor(snapshot.wrong,task.nodeId,stable)
            val id=existing?.id ?: "quiz-wrong:$stable"
            val attempt=QuizWrongAttempt(today,result.selections[i],q.options)
            val old=existing?.let{parseWrongSnapshot(it.solution)}
            val merged=old?.copy(attempts=(old.attempts.orEmpty()+attempt),selected=result.selections[i])
                ?:QuizWrongSnapshot(q,listOf(attempt),result.selections[i])
            dao.putWrong(listOf(WrongQuestion(id,taskId,task.nodeId,null,"小测错题",q.prompt.ifBlank{"小测错题"},WRONG_SNAPSHOT_PREFIX+gson.toJson(merged),due,false)))
            if(snapshot.record<WrongMeta>("wrong-meta:$id")==null){
                putRecord("wrong-meta:$id", WrongMeta(
                    wrongId=id, taskId=taskId, nodeId=task.nodeId,
                    originalRecognition=q.prompt, statement=q.prompt,
                    baseDifficulty=(q.difficulty ?: 0).coerceIn(0,5),
                    sourceType=mode, errorTypes=emptyList(),
                    createdAt=result.submittedAt, updatedAt=result.submittedAt
                ))
            }
            val guessed=result.guessFlags?.getOrNull(i)==true
            recordWrongEvent(
                id, correct=false,
                usedHint=recordedIndependence>=1 || guessed,
                sawAnswer=false, guessed=guessed,
                independence=if(recordedIndependence<=1 && !guessed) 0 else 2,
                source="objective",
                attemptKey="quiz-first:$attemptId:$stable",
                note=if(result.selections[i].isEmpty())"未答" else "首次作答",
                at=result.submittedAt, date=today
            )
        }
    }
    putRecord("quiz-draft:$taskId",QuizDraft())
    dao.deleteVersion("quiz-assistance:$taskId")
    // 会话身份随提交结束；重做同一份卷时重新登记，不继承上一轮的辅助标记。
    dao.deleteVersion("quiz-session:$taskId")
    result
}

/**
 * 重做单独记一次作答，不改第一次成绩。
 * 同轮重做即使做对也不算已会证据：事件独立程度按题库刻度留下，归档只认之后不同日期的独立复习。
 * 连点时这一题已经有结果，就返回已保存的会话，不写第二次。
 */
suspend fun Repository.saveQuizRetry(
    taskId:String,
    questionId:String,
    selection:List<Int>,
    revealedBefore:Boolean,
    at:Long=System.currentTimeMillis(),
    date:String=LocalDate.now().toString()
):QuizRetrySession = db.withTransaction {
    val task=dao.tasks().firstOrNull{it.id==taskId} ?: error("任务已调整，请重新打开")
    val s=snapshot()
    val attempt=s.attempts.filter{it.taskId==taskId && it.mode in setOf("知识点小测","应用小测")}
        .maxByOrNull{quizResult(it)?.submittedAt ?: 0L} ?: error("还没有第一次成绩")
    val first=quizResult(attempt) ?: error("还没有第一次成绩")
    val firstAccuracy=attempt.accuracy
    val question=first.questions.firstOrNull{it.id==questionId} ?: error("这一题不在第一次的卷里")
    val key="quiz-retry:$taskId"
    val report=QuizRetryLoop.grade(taskId,attempt.id,first.questions,first.selections,"",first.independence,first.guessFlags)
    val started=s.record<QuizRetrySession>(key)?.takeIf{it.firstAttemptId==attempt.id}
        ?: QuizRetryLoop.startRetry(report) ?: error("这次没有需要重做的题")
    val base=if(revealedBefore) QuizRetryLoop.revealEarly(started,questionId) else started
    if(questionId in base.outcomes.map{it.questionId}) return@withTransaction base
    val next=QuizRetryLoop.submitRetry(base,questionId,question,selection,at)
    val outcome=next.outcomeOf(questionId) ?: return@withTransaction next
    putRecord(key,next)
    dao.putAttempts(listOf(PracticeAttempt(
        "quiz-retry:${UUID.randomUUID()}", taskId, task.nodeId, date,
        if(outcome.correct) 100 else 0, outcome.independence, "错题重做",
        "yanxu-retry-v1:"+gson.toJson(mapOf("questionId" to questionId, "selection" to selection, "correct" to outcome.correct, "revealedBefore" to outcome.revealedBeforeRetry, "at" to at))
    )))
    val stable=question.stableKey()
    val wrongId=wrongRowFor(s.wrong, task.nodeId, stable)?.id ?: "quiz-wrong:$stable"
    recordWrongEvent(
        wrongId, correct=outcome.correct,
        usedHint=false, sawAnswer=outcome.revealedBeforeRetry, guessed=false,
        independence=outcome.independence, source="objective",
        attemptKey=QuizRetryLoop.attemptKey("retry", questionId, attempt.id+":"+at),
        note=if(outcome.revealedBeforeRetry)"同轮重做·提前看过答案" else "同轮重做",
        at=at, date=date
    )
    val firstRow=dao.attempts().first{it.id==attempt.id}
    require(firstRow.accuracy==firstAccuracy){"重做不能改写第一次成绩"}
    next
}

/** 保存原题、选项、答案与每次作答的快照，题库更新后仍能还原当时那道题。 */
data class QuizWrongAttempt(val date:String,val selected:List<Int>,val options:List<String>?=null)
data class QuizWrongSnapshot(val question:cn.yanxu.study.engine.QuizQuestion,
                             val attempts:List<QuizWrongAttempt>?=null,
                             val selected:List<Int>?=null) {
    val allAttempts:List<QuizWrongAttempt> get()=attempts.orEmpty()
}
const val WRONG_SNAPSHOT_PREFIX="yanxu-wrong-v1:"

/** 今天新记的错题，即使还没到复习日，也要能被找到。 */
fun wrongNotedOn(row:WrongQuestion,day:String,notedRecord:String?=null):Boolean {
    if(notedRecord==day)return true
    val snap=parseWrongSnapshot(row.solution) ?: return false
    return snap.allAttempts.any{it.date==day}
}
fun parseWrongSnapshot(text:String):QuizWrongSnapshot? = text.takeIf{it.startsWith(WRONG_SNAPSHOT_PREFIX)}
    ?.let{runCatching{gson().fromJson(it.removePrefix(WRONG_SNAPSHOT_PREFIX),QuizWrongSnapshot::class.java)}.getOrNull()}
private fun gson()=com.google.gson.Gson()

fun Repository.quizResult(attempt:PracticeAttempt?):QuizResult? = attempt?.takeIf{it.mode in setOf("知识点小测","应用小测") && it.comment.startsWith(QuizResult.PREFIX)}?.let {
    runCatching{gson.fromJson(it.comment.removePrefix(QuizResult.PREFIX),QuizResult::class.java).also{r->r.validate()}}.getOrNull()
}

data class TaskQuizBinding(
    val assessmentId:String="",
    val fingerprint:String="",
    val objective:String="",
    val questions:List<QuizQuestion> = emptyList(),
    val applied:List<Boolean> = emptyList(),
    val fusionNodeIds:List<String> = emptyList(),
    /** R01：绑定时解析出的学习单元。空串表示 2.0.5 及更早的旧绑定，按指纹兼容读取。 */
    val unitId:String="",
    /**
     * 2.0.9：绑定时的**范围身份**，只看学习内容，不看工作量数字。
     * 题量、讲解段数、解释分钟数都由计划时长推导，改期或改时长会让它们变，
     * 但学习的小节、目标、单元没变，旧卷仍然合法。旧绑定没有这个字段，按空串处理。
     */
    val scopeIdentity:String?=null
)

/**
 * 缺卷原因。只在真实尝试配卷后写入，供界面区分「没有匹配范围」「题稿没覆盖」
 * 「绑定失败」「词汇批次还没有记录」；没有生成任务时不写，也不显示永久“准备中”。
 */
data class QuizMiss(
    val reason:String="no_paper",
    val unitId:String="",
    val label:String="",
    val detail:String="",
    val at:Long=System.currentTimeMillis()
) {
    companion object {
        const val NO_SCOPE="no_scope"
        const val NO_PAPER="no_paper"
        const val VOCAB_WAITING="vocab_waiting"
        const val BIND_FAILED="bind_failed"
        const val INCOMPLETE="incomplete"
    }
}

data class TaskQuizView(val questions:List<QuizQuestion> = emptyList(), val message:String="", val stale:Boolean=false, val reason:String="", val scopeLabel:String="")

private val quizScopeKeys=setOf("书籍","小步序号","章节","今天只读","今天只做","收尾","轮次","单元","学习线","小节","范围","依赖","页码","目标","绑定")
private val quizScopeKeep=setOf("书籍","小步序号","章节","今天只读","今天只做","轮次","单元","学习线","小节","范围","依赖","页码","目标")

/** 学习范围不含实时书签页码和题号。今天读什么、做什么属于范围；句子里的页码和题号变化不算换内容。 */
fun stableQuizScope(customSource:String):String = scopeText(customSource, stripWorkload = false)

/**
 * 2.0.9：**范围身份**。在学习范围之上再抹掉“工作量数字”。
 *
 * 题量（只做 N 道）、讲解段数（2 个讲解段 / 本小节讲解与例题）、逐项解释分钟数、
 * 选词个数、精读句数都由计划时长推导（`engine/StudyMaterials.kt:14,17,47,71`）。
 * 改期或改时长会让这些数字变，但学习的小节、目标、单元没变——同一份合法卷不该因此失效。
 * 这里只抹数字，书名、章节、小节、范围、目标、依赖、单元一律原样保留。
 */
fun stableQuizIdentityScope(customSource:String):String = scopeText(customSource, stripWorkload = true)

private fun scopeText(customSource:String, stripWorkload:Boolean):String {
    val kept=mutableListOf<String>()
    var current:String?=null
    customSource.lineSequence().forEach { raw ->
        val line=raw.trimEnd()
        val key=line.substringBefore('：').trim()
        if(line.contains('：') && key in quizScopeKeys)current=key
        if(current!=null && current in quizScopeKeep && line.isNotBlank())kept+=normalizeScopeLine(current,line,stripWorkload)
    }
    return kept.joinToString("\n")
}

/** 工作量数字：只出现在“今天只读/今天只做”里，由计划时长推导，不是学习内容。 */
private val workloadNumbers=listOf(
    Regex("只做\\s*\\d+\\s*道") to "只做N道",
    Regex("的\\d+个(?:定义段|讲解段)") to "的N段",
    Regex("的本小节讲解与例题") to "的N段",
    Regex("最后用\\d+分钟") to "最后用N分钟",
    Regex("找\\d+个未掌握的词") to "找N个未掌握的词",
    Regex("只精读\\d+句") to "只精读N句"
)

private fun normalizeScopeLine(key:String,line:String,stripWorkload:Boolean=false):String {
    if(key!="今天只读" && key!="今天只做")return line
    var out=line.replace(Regex("第\\d+页"),"第页").replace(Regex("第\\d+题"),"第题")
    if(stripWorkload)workloadNumbers.forEach{(pattern,token)->out=pattern.replace(out,token)}
    return out
}

/** 1.7.10 把整段材料和当时的定位算进指纹。只在这份旧指纹仍与当前材料吻合时才能迁到新指纹。 */
fun legacyQuizFingerprint(task:LearningTask, progress:BookProgress):String {
    val raw=listOf(task.nodeId,task.customSource,progress.book,progress.edition,progress.sectionIndex.toString(),progress.locator,progress.vocabulary,progress.passage).joinToString("\u0001")
    val digest=java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.take(8).joinToString(""){"%02x".format(it)}
}

/** 同一单元不能套到另一本书或另一个学习目标上。书名、目标都空时仍按单元匹配。 */
fun quizMaterialMatches(task:LearningTask, node:SyllabusNode?):Boolean {
    val book=cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"书籍")
    val owned=cn.yanxu.study.engine.OwnedBooks.book(task.nodeId)
    if(book.isNotBlank() && owned.isNotBlank() && book!=owned)return false
    val goal=cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"目标")
    val expected=node?.objective.orEmpty()
    if(goal.isNotBlank() && expected.isNotBlank() && goal!=expected)return false
    return true
}

fun quizScopeFingerprint(task:LearningTask, progress:BookProgress, includeConceptVocabulary:Boolean=false):String {
    val content=if(!includeConceptVocabulary && fixedRootVocabularyConcept(task))progress.copy(vocabulary="",passage="") else progress
    val raw=listOf(task.nodeId,stableQuizScope(task.customSource),content.book,content.edition,content.sectionIndex.toString(),content.vocabulary,content.passage).joinToString("\u0001")
    val digest=java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.take(8).joinToString(""){"%02x".format(it)}
}

/**
 * 2.0.9：范围身份指纹。和工作量数字无关。
 *
 * 指纹变了不一定换了内容——改了时长就会变。范围身份只在小节、目标、单元、
 * 书签定位这些**学习内容**上变化，所以“日期变了但学习内容没变”不会因此丢卷。
 */
fun quizScopeIdentity(task:LearningTask, progress:BookProgress, includeConceptVocabulary:Boolean=false):String {
    val content=if(!includeConceptVocabulary && fixedRootVocabularyConcept(task))progress.copy(vocabulary="",passage="") else progress
    val raw=listOf(task.nodeId,stableQuizIdentityScope(task.customSource),content.book,content.edition,content.sectionIndex.toString(),content.vocabulary,content.passage).joinToString("\u0001")
    val digest=java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.take(8).joinToString(""){"%02x".format(it)}
}

/** 旧绑定没有范围身份字段；空串表示“只有指纹可比”，按老规矩处理。 */
fun TaskQuizBinding.identityOrEmpty():String = scopeIdentity.orEmpty()

fun List<QuizQuestion>.legalPaper():Boolean = size==5 && map{it.id}.distinct().size==5 && all { q ->
    runCatching{q.validate();require(q.coversCurrent==true)}.isSuccess
}

fun sameOrderedPaper(left:List<QuizQuestion>, right:List<QuizQuestion>):Boolean =
    left.size==right.size && left.map{it.orderedSeal()}==right.map{it.orderedSeal()}

/** 题干和选项顺序都没变时，只换答案键仍是同一张卷上的选择。 */
fun samePromptAndOptions(left:List<QuizQuestion>, right:List<QuizQuestion>):Boolean =
    left.size==right.size && left.zip(right).all { (a,b)-> a.id==b.id && a.prompt==b.prompt && a.options==b.options }

/**
 * 未提交草稿：题干或选项变了就作废并留下原因；只改答案时保留选择。
 * 不读、不写已提交的成绩或错题快照。
 */
fun refreshedDraft(old:QuizDraft, marked:List<QuizQuestion>):QuizDraft {
    if(!old.active)return old
    if(sameOrderedPaper(old.questions, marked))return old
    if(samePromptAndOptions(old.questions, marked))return old.copy(questions=marked, invalidatedReason=null)
    return old.copy(active=false, selections=List(5){0},
        invalidatedReason="这份卷换了题或换了选项顺序，之前的答题草稿没有带过来。")
}

/** 卷身份加每题的选项顺序。只带题号和范围指纹时不能代替这份印章。 */
fun quizPaperSeal(assessmentId:String, questions:List<QuizQuestion>):String {
    val raw=assessmentId+"\u0001"+questions.joinToString("\u0001"){it.orderedSeal()}
    val digest=java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.take(8).joinToString(""){"%02x".format(it)}
}

/**
 * 2026-11-04（deepseek-fix，EV-07）：静态目录卷在**绑定时**生成一次稳定选项排列。
 *
 * 只在新建/换绑 binding 时调用；已有 binding 不重排，历史 QuizResult 自带题面快照不重写。
 * 排列由 taskId + assessmentId 决定，绑定后返回、切页、进程恢复都读同一份 binding，顺序不会乱变。
 * 对依赖「以上/上述/前者/后者」或选项自带 A./B. 前缀的题保持原序，避免破坏指代。
 */
fun optionOrderSensitive(q: QuizQuestion): Boolean {
    val text = q.prompt + "\u0001" + q.options.joinToString("\u0001")
    if (listOf("以上", "上述", "前者", "后者", "选项顺序").any { text.contains(it) }) return true
    if (q.options.any { it.trim().matches(Regex("^[A-Da-d][.、．].*")) }) return true
    return false
}

fun stableOptionPermutation(seed: String, questionId: String): List<Int> {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest("$seed\u0001$questionId".toByteArray(Charsets.UTF_8))
    var value = 0L
    digest.take(8).forEach { b -> value = (value shl 8) or (b.toLong() and 0xffL) }
    val random = java.util.Random(value)
    val order = MutableList(4) { it }
    for (i in 3 downTo 1) {
        val j = random.nextInt(i + 1)
        val tmp = order[i]; order[i] = order[j]; order[j] = tmp
    }
    // 不保留恒等排列：每个可重排题都至少换一次位置，答案位置才真正分散。
    if (order.indices.all { order[it] == it }) order.add(order.removeAt(0))
    return order
}

fun shuffleOptionsForBinding(questions: List<QuizQuestion>, seed: String): List<QuizQuestion> =
    questions.map { q ->
        if (q.options.size != 4 || q.answers.isEmpty() || optionOrderSensitive(q)) q
        else {
            val order = stableOptionPermutation(seed, q.id)
            val options = order.map { q.options[it] }
            val answers = q.answers.map { old -> order.indexOf(old) }.distinct().sorted()
            if (answers.size != q.answers.size || answers.any { it < 0 }) q
            else q.copy(options = options, answers = answers)
        }
    }

/**
 * 2026-11-02（A02）：采用客观成绩时同时带上**应用题子集**正确率。
 * 混合卷里应用题的表现才是应用证据；整卷总分不能代替它。
 */
data class AdoptedQuiz(val attemptId:String, val accuracy:Int, val independence:Int, val appliedAccuracy:Int?=null)

/** 只有当前卷上的那一次应用结果，且本次填写的分数就是它的库内分数，才采用客观证据。手填的另一分数仍是自评。 */
fun adoptObjectiveEvidence(formMode:String, formAccuracy:Int, formIndependence:Int, bindingCurrent:Boolean, bindingQuestions:List<QuizQuestion>, results:List<Pair<String,QuizResult>>):AdoptedQuiz? {
    if(formMode!="基础" || !bindingCurrent || !bindingQuestions.legalPaper())return null
    val latest=results.filter{(_,result)->sameOrderedPaper(result.questions,bindingQuestions)}.maxByOrNull{it.second.submittedAt} ?: return null
    if(!latest.second.questions.any{it.isApplied()})return null
    if(latest.second.accuracy!=formAccuracy || latest.second.independence!=formIndependence)return null
    return AdoptedQuiz(latest.first,latest.second.accuracy,latest.second.independence,latest.second.appliedAccuracy())
}

/** 范围指纹变了，不能把没有声明匹配步骤的原卷再盖一次。声明了步骤并且对得上时才允许换绑。 */
fun mayRestampCatalog(existing:TaskQuizBinding?, currentFingerprint:String, stepMatches:Boolean):Boolean {
    if(existing==null || !existing.questions.legalPaper())return true
    if(existing.fingerprint==currentFingerprint)return true
    return stepMatches
}

fun authoredStepMatches(task:LearningTask, paper:cn.yanxu.study.engine.HorizonQuizPaper):Boolean {
    val read=paper.readStep?.trim().orEmpty()
    val work=paper.workStep?.trim().orEmpty()
    if(read.isEmpty() && work.isEmpty())return false
    // 2.0.9：题量、讲解段数这些工作量数字由计划时长推导，题稿声明的步骤和任务现在的步骤
    // 只要学习内容一致就算对得上；否则改一次时长就会让原卷再也换不回来。
    fun norm(key:String,value:String)=normalizeScopeLine(key,"$key：$value",stripWorkload=true)
    val taskRead=norm("今天只读",cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"今天只读"))
    val taskWork=norm("今天只做",cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"今天只做"))
    if(read.isNotEmpty() && norm("今天只读",read)!=taskRead)return false
    if(work.isNotEmpty() && norm("今天只做",work)!=taskWork)return false
    return true
}

/** 只返回与当前学习范围一致、结构合法的五题。没有绑定或范围已变时不回退到章节题库。 */
fun taskQuiz(s:StudySnapshot, task:LearningTask):TaskQuizView {
    val scope=cn.yanxu.study.engine.TaskScopes.of(s,task)
    val scopeLabel=scope?.label.orEmpty()
    val binding=s.record<TaskQuizBinding>("task-quiz:${task.id}") ?: run{
        val miss=s.record<QuizMiss>("quiz-miss:${task.id}")
        val reason=miss?.reason ?: if(scope==null) QuizMiss.NO_SCOPE else QuizMiss.NO_PAPER
        return TaskQuizView(message=quizMissText(reason,miss?.label ?: scopeLabel),reason=reason,scopeLabel=miss?.label ?: scopeLabel)
    }
    if(binding.questions.isEmpty())return TaskQuizView(message="这道任务还没有定制小测",reason=QuizMiss.BIND_FAILED,scopeLabel=scopeLabel)
    // 单元变了就是换了学习范围：旧卷不能因为指纹碰巧相同继续作答。
    if(scope!=null && binding.unitId.isNotBlank() && binding.unitId!=scope.unitId)
        return TaskQuizView(message="这道任务的范围已经变成${scope.label}，旧卷不再适用",stale=true,reason=QuizMiss.NO_PAPER,scopeLabel=scopeLabel)
    val progress=s.progress(task.nodeId)
    val fingerprint=quizScopeFingerprint(task,progress)
    // 2.0.9：指纹变了不一定换了学习内容。题量、讲解段数这些工作量数字由计划时长推导，
    // 改期或改时长就会变；范围身份不变就说明还是同一节、同一目标，旧卷继续合法。
    if(binding.fingerprint!=fingerprint && !sameScopeIdentity(binding,task,progress))
        return TaskQuizView(message="材料或小节已变，需要重新配题",stale=true,reason=QuizMiss.NO_PAPER,scopeLabel=scopeLabel)
    if(!binding.questions.legalPaper())return TaskQuizView(message="这份小测不完整，需要重新配题",stale=true,reason=QuizMiss.INCOMPLETE,scopeLabel=scopeLabel)
    return TaskQuizView(binding.questions,scopeLabel=scopeLabel)
}

/**
 * 2.0.9：绑定里的范围身份是否仍与当前材料一致。
 * 旧绑定没有范围身份字段，只有指纹可比，按老规矩返回 false（走重配卷流程）。
 */
fun sameScopeIdentity(binding:TaskQuizBinding,task:LearningTask,progress:BookProgress):Boolean {
    val stored=binding.identityOrEmpty()
    if(stored.isNotBlank() && stored==quizScopeIdentity(task,progress))return true
    // 只兼容能用当前完整范围核实的旧概念卷；无法从旧哈希推断已丢失的词表/书目。
    if(!fixedRootVocabularyConcept(task) || !binding.questions.legalPaper() || binding.unitId.isBlank() ||
        binding.unitId!=cn.yanxu.study.engine.TaskScopes.declaredUnit(task))return false
    return binding.fingerprint==quizScopeFingerprint(task,progress,includeConceptVocabulary=true) ||
        stored.isNotBlank() && stored==quizScopeIdentity(task,progress,includeConceptVocabulary=true)
}

/** 缺卷文案说清真实原因和现有操作，不用“准备中”占位。 */
fun quizMissText(reason:String,label:String=""):String = when(reason) {
    QuizMiss.NO_SCOPE -> "无法定位这项任务在书里的范围；请补齐本书章节后重开"
    QuizMiss.VOCAB_WAITING -> "词汇练习按实际记录出题；书签里还没有记录词表"
    QuizMiss.BIND_FAILED -> "这道任务的小测没有配上；可重新打开任务再试"
    QuizMiss.INCOMPLETE -> "这份小测不完整，需要重新配题"
    else -> if(label.isBlank()) "本节还没有对上的五题题稿" else "${label}还没有对上的五题题稿"
}

/** answer：可以作答；review：已提交且没有进行中的草稿，或卷已不在但仍有历史；其余是真实缺卷原因。 */
fun StudySnapshot.quizEntry(task:LearningTask):String {
    val view=taskQuiz(this,task)
    val history=attempts.any{it.taskId==task.id && it.mode in setOf("知识点小测","应用小测") && it.comment.startsWith(QuizResult.PREFIX)}
    val draftActive=record<QuizDraft>("quiz-draft:${task.id}")?.active==true
    // 卷还在时，已提交且没有半成品草稿：首页应打开已保存的结果，而不是看起来要重做五题。
    if(history && !draftActive)return "review"
    if(view.questions.size==5)return "answer"
    if(history)return "review"
    val miss=record<QuizMiss>("quiz-miss:${task.id}")
    return miss?.reason ?: view.reason.ifBlank{QuizMiss.NO_PAPER}
}

suspend fun Repository.bindTaskQuiz(taskId:String, questions:List<QuizQuestion>, applied:List<Boolean> = emptyList(), objective:String, fusionNodeIds:List<String> = emptyList(), assessmentId:String = taskId) {
    val s=snapshot()
    val task=s.tasks.firstOrNull{it.id==taskId} ?: error("任务已调整，请重新打开")
    require(questions.size==5){"每个任务只绑定 5 题"}
    require(questions.map{it.id}.distinct().size==5){"五题的题号必须互不相同"}
    require(objective.isNotBlank()){"需要写明当前任务知识点"}
    val marked=questions.mapIndexed{i,q->q.copy(applied=if(i<applied.size)applied[i] else q.applied)}
    marked.forEach{q->
        q.validate()
        require(q.coversCurrent==true){"每题都要标明考查当前任务知识点"}
    }
    require(marked.legalPaper()){"五题不完整，不能覆盖已有小测"}
    fusionNodeIds.forEach{id->
        val learned=s.mastery.any{it.nodeId==id && it.state in 2..4} || s.tasks.any{it.nodeId==id && it.date<task.date && it.finished()}
        require(learned){"融合的知识点 $id 还没有学过"}
    }
    val fingerprint=quizScopeFingerprint(task,s.progress(task.nodeId))
    putRecord("task-quiz:$taskId",TaskQuizBinding(assessmentId,fingerprint,objective,marked,marked.map{it.applied==true},fusionNodeIds,
        cn.yanxu.study.engine.TaskScopes.of(s,task)?.unitId.orEmpty()))
    dao.deleteVersion("quiz-miss:$taskId")
}

/** 记录真实缺卷原因；不作为“已配好”，也不覆盖已有合法旧卷。 */
private suspend fun Repository.noteQuizMiss(snapshot:StudySnapshot, task:LearningTask, reason:String, scope:cn.yanxu.study.engine.TaskScope?, detail:String="") {
    val previous=snapshot.record<QuizMiss>("quiz-miss:${task.id}")
    val next=QuizMiss(reason,scope?.unitId.orEmpty(),scope?.label.orEmpty(),detail)
    if(previous!=null && next.copy(at=previous.at)==previous)return
    putRecord("quiz-miss:${task.id}",next)
}

/**
 * R01：按真实学习单元给预排任务配卷。
 * 默认计划（r6）由 [cn.yanxu.study.engine.TaskScopes] 解析出本题的小节与步骤，
 * 全程计划（h6）沿用材料里申报的单元；两者共用同一套匹配和范围拒绝规则。
 * 对不上就写缺卷原因，不拿别的单元或通用题凑数，也不覆盖已提交的卷。
 */
suspend fun Repository.bindScheduledQuizzes(tasks:List<LearningTask>) {
    if(tasks.isEmpty())return
    val catalog=horizonQuizzes
    val s=snapshot()
    tasks.forEach { task ->
        val progress=s.progress(task.nodeId)
        val fingerprint=quizScopeFingerprint(task,progress)
        val identity=quizScopeIdentity(task,progress)
        val existing=s.record<TaskQuizBinding>("task-quiz:${task.id}")
        val scope=cn.yanxu.study.engine.TaskScopes.of(s,task)
        if(existing!=null && existing.questions.legalPaper() &&
            (existing.unitId.isBlank() || scope==null || existing.unitId==scope.unitId)){
            // 指纹一致：这份卷和当前材料对得上，直接沿用。
            if(existing.fingerprint==fingerprint)return@forEach
            // 2.0.9：指纹变了但范围身份没变——只是计划时长改了，题量之类的数字跟着变，
            // 学习的小节、目标、单元都没变。旧卷继续合法，不无故收回，也不动它的草稿和作答。
            if(sameScopeIdentity(existing,task,progress)){
                putRecord("task-quiz:${task.id}",existing.copy(fingerprint=fingerprint,scopeIdentity=identity))
                dao.deleteVersion("quiz-miss:${task.id}")
                return@forEach
            }
        }
        // 已有合法旧卷但单元已经变了：保留旧卷和它的作答历史，不静默换一份新卷冒充同一份。
        if(existing!=null && existing.questions.legalPaper() && scope!=null &&
            existing.unitId.isNotBlank() && existing.unitId!=scope.unitId){
            noteQuizMiss(s,task,QuizMiss.BIND_FAILED,scope,"任务范围已变，旧卷保留")
            return@forEach
        }
        val vocab=if(isRecordedVocabularyTask(task))recordedVocabularyPaper(task,progress) else null
        // 以后的词汇批次和空词表保持明确状态，不用别的单元卷冒充。词根知识课不在这里。
        if(holdsVocabularySlot(task) && vocab==null){noteQuizMiss(s,task,QuizMiss.VOCAB_WAITING,scope);return@forEach}
        if(scope==null){noteQuizMiss(s,task,QuizMiss.NO_SCOPE,null);return@forEach}
        val node=s.nodes.firstOrNull{it.id==task.nodeId}
        val paper=if(vocab==null)catalog.match(scope,task)?.takeIf{quizMaterialMatches(task,node)} else null
        if(vocab==null && paper==null){noteQuizMiss(s,task,QuizMiss.NO_PAPER,scope);return@forEach}
        if(vocab==null && paper!=null && !mayRestampCatalog(existing,fingerprint,authoredStepMatches(task,paper))){
            noteQuizMiss(s,task,QuizMiss.BIND_FAILED,scope,"范围变过，旧卷保留不换")
            return@forEach
        }
        val marked=when {
            vocab!=null -> vocab
            paper!=null -> shuffleOptionsForBinding(paper.questions,"${task.id}\u0001${paper.assessmentId}")
                .map{it.copy(coversCurrent=it.coversCurrent==true,applied=it.applied)}
            else -> return@forEach
        }
        if(!marked.legalPaper()){noteQuizMiss(s,task,QuizMiss.INCOMPLETE,scope);return@forEach}
        val objective=if(vocab!=null)"只考查已经记录的词，不把未记录的词算成已学" else paper?.objective.orEmpty()
        val assessment=if(vocab!=null)"vocab:${task.id}" else paper?.assessmentId.orEmpty()
        if(objective.isBlank() || assessment.isBlank()){noteQuizMiss(s,task,QuizMiss.BIND_FAILED,scope,"题卷身份为空");return@forEach}
        val oldDraft=s.record<QuizDraft>("quiz-draft:${task.id}")
        if(oldDraft?.active==true){
            val refreshed=refreshedDraft(oldDraft,marked)
            if(refreshed!=oldDraft)putRecord("quiz-draft:${task.id}",refreshed)
        }
        putRecord("task-quiz:${task.id}",TaskQuizBinding(assessment,fingerprint,objective,marked,marked.map{it.applied==true},emptyList(),scope.unitId,identity))
        dao.deleteVersion("quiz-miss:${task.id}")
    }
}

/** 旧指纹仍然对得上当前材料时，只改指纹，不换题、不改草稿。对不上就留着原记录。 */
suspend fun Repository.migrateLegacyQuizBindings(tasks:List<LearningTask>) {
    val s=snapshot()
    tasks.forEach { task ->
        val existing=s.record<TaskQuizBinding>("task-quiz:${task.id}") ?: return@forEach
        if(!existing.questions.legalPaper())return@forEach
        val progress=s.progress(task.nodeId)
        val current=quizScopeFingerprint(task,progress)
        if(existing.fingerprint==current)return@forEach
        if(existing.fingerprint!=legacyQuizFingerprint(task,progress))return@forEach
        putRecord("task-quiz:${task.id}",existing.copy(fingerprint=current))
    }
}

/** 只将明确的后续词义回忆步骤归入词表练习，首步词根定义仍用其固定概念卷。 */
private fun vocabularyPracticeContinuation(task:LearningTask):Boolean {
    if(task.nodeId!="english-129" || task.kind!="基础" ||
        cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"学习线")!="english-vocabulary")return false
    val unit=cn.yanxu.study.engine.TaskScopes.parseUnit(cn.yanxu.study.engine.TaskScopes.declaredUnit(task)) ?: return false
    return unit.nodeId==task.nodeId && unit.sectionIndex>=0 && unit.stepIndex>0 &&
        cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"今天只做").contains("遮住释义回忆刚选的词")
}

private fun fixedRootVocabularyConcept(task:LearningTask):Boolean {
    val unit=cn.yanxu.study.engine.TaskScopes.parseUnit(cn.yanxu.study.engine.TaskScopes.declaredUnit(task)) ?: return false
    return isRootVocabularyLesson(task) && unit.nodeId==task.nodeId && unit.sectionIndex>=0 && unit.stepIndex==0 &&
        cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"今天只做").contains("这一步只核对讲解里的定义")
}

/** 标准复习、明确的词义后续步或旧词表任务；词根定义课不混入词表。 */
fun holdsVocabularySlot(task:LearningTask):Boolean {
    val line=cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"学习线")
    if(line=="english-vocabulary" && task.kind=="复习")return true
    if(vocabularyPracticeContinuation(task))return true
    return isLegacyWordListTask(task)
}

fun isRecordedVocabularyTask(task:LearningTask):Boolean = holdsVocabularySlot(task) &&
    if(vocabularyPracticeContinuation(task))task.date==java.time.LocalDate.now().toString()
    else task.date<=java.time.LocalDate.now().toString()

fun isLegacyWordListTask(task:LearningTask):Boolean {
    if(task.nodeId!="english-129")return false
    val line=cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"学习线")
    if(line=="english-vocabulary")return false
    if(task.kind=="二轮" || task.kind=="二轮巩固")return false
    val goal=cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"目标")
    val section=cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"小节")
    if(goal.contains("词根") || section.contains("词根"))return false
    return goal.contains("词汇") || goal.contains("词表") || goal.contains("选出") || section.contains("词汇练习")
}

fun isRootVocabularyLesson(task:LearningTask):Boolean {
    if(task.nodeId!="english-129" || task.kind!="基础")return false
    if(vocabularyPracticeContinuation(task))return false
    val section=cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"小节")
    val goal=cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource,"目标")
    return section.contains("词根") || goal.contains("词根") || goal=="主动回忆、词性和语境义"
}

/** 保存成功和配卷成功分开说。没有配上的任务不写成已经配好。 */
fun bookmarkNotice(nodeId:String, subjectId:String, savedWords:Int, tasks:List<LearningTask>, readyCount:(LearningTask)->Int):String {
    if(subjectId!="english")return "书签已保存。"
    val ready=tasks.filter{readyCount(it)==5}
    val waiting=tasks.filter{readyCount(it)==0}
    if(nodeId=="english-129" && savedWords==0)return "书签已保存。词表还是空的，没有配词汇题。"
    if(ready.isNotEmpty() && waiting.isEmpty())return "书签已保存。今天${ready.size}项已配上五题。以后的新词任务不会拿同一批词冒充新学习。"
    if(ready.isNotEmpty())return "书签已保存。今天${ready.size}项已配上五题。还有${waiting.size}项没有对上卷，没有把它们记成已经配好。"
    if(tasks.any{isRootVocabularyLesson(it)})return "词表已保存。词汇摸底与词根这一项还没有对上的题稿，没有把词表复习卷套上去。"
    if(nodeId=="english-129")return "词表已保存。今天的词汇任务还没有配上五题。"
    return "书签已保存。今天这些任务还没有对上五题。"
}

/** 词汇任务只在确有已记录的词、并且就是今天要做的那一项时配五题。以后的批次不拿同一批词冒充新学习。 */
private fun recordedVocabularyPaper(task:LearningTask,progress:BookProgress):List<QuizQuestion>? {
    if(!isRecordedVocabularyTask(task))return null
    if(progress.wordPairs().isEmpty())return null
    val built=runCatching{vocabularyQuestions(task.id,0,progress,kotlin.random.Random(task.id.hashCode()))}.getOrNull() ?: return null
    return built.map{it.copy(coversCurrent=true,applied=false)}.takeIf{it.legalPaper()}
}

