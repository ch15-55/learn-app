package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.QuizResult
import cn.yanxu.study.engine.QuizQuestion
import java.time.LocalDate
import java.util.UUID

// 同义词（big/large 都是“大的”）是合法词表内容，只按英文词去重；干扰项在出题时另做去重。
fun BookProgress.wordPairs()=vocabulary.lineSequence().map{it.split('=',limit=2)}.filter{it.size==2 && it.all{v->v.isNotBlank()}}.map{it[0].trim() to it[1].trim()}.distinctBy{it.first.lowercase()}.toList()

private val vocabDistractors=listOf("ephemeral","pragmatic","coherent","subtle","obsolete","tentative","implicit","plausible","arbitrary","cohesive","redundant","concise","inherent","marginal","sparse","vividly")
private val meaningFillers=listOf("快速的","昂贵的","复杂的","稀少的","安静的","临时的","明显的","粗糙的")

/** 合法词表必须产出 5 道各含 4 个互异选项的题。干扰词不够时改考语境义，不用通用学习建议充数。 */
fun vocabularyQuestions(taskId:String,round:Int,progress:BookProgress,random:kotlin.random.Random):List<QuizQuestion> {
    val pairs=progress.wordPairs()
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
        } else if(i<3) meaning(pair) else {
            val real=(listOf(pair.first)+pairs.filter{it.first!=pair.first}.map{it.first}.shuffled(random)).distinct().take(2)
            val fake=vocabDistractors.filter{w->pairs.none{it.first.equals(w,true)}}.shuffled(random).take(2)
            val words=(real+fake).distinct()
            if(real.size==2 && words.size==4)QuizQuestion("${taskId}:$round:$i","多选：下列哪些词出现在你本次记录的词表里？",words.shuffled(random),emptyList(),"正确项来自你的词表；另外两个词本轮没有记录。").let{q->q.copy(answers=q.options.indices.filter{q.options[it] in real})}
            else meaning(pair)
        }
        require(built.options.size==4 && built.options.distinct().size==4 && built.answers.isNotEmpty()){"词表题无法组成4个选项"}
        built
    }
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

suspend fun Repository.saveQuiz(taskId:String,selections:List<List<Int>>,independence:Int):QuizResult = db.withTransaction {
    val task=dao.tasks().firstOrNull{it.id==taskId} ?: error("任务已调整，请重新打开")
    val snapshot=snapshot()
    val draft=snapshot.record<QuizDraft>("quiz-draft:$taskId")
    val bound=taskQuiz(snapshot,task)
    val questions=draft?.takeIf{it.active && it.questions.size==5}?.questions ?: bound.questions
    require(questions.size==5){bound.message.ifBlank{"这道任务还没有定制小测"}}
    val result=QuizResult(questions=questions,selections=selections,independence=independence,submittedAt=System.currentTimeMillis())
    result.validate()
    val today=LocalDate.now().toString()
    val due=LocalDate.now().plusDays(1).toString()
    // 应用题看题目上的显式标记；旧题库没有标记时才用历史上的题号。
    val mode=if(result.questions.any{it.isApplied()})"应用小测" else "知识点小测"
    dao.putAttempts(listOf(PracticeAttempt("quiz:${UUID.randomUUID()}",taskId,task.nodeId,today,result.accuracy,independence,mode,QuizResult.PREFIX+gson.toJson(result))))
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
        }
    }
    putRecord("quiz-draft:$taskId",QuizDraft())
    result
}

/** 保存原题、选项、答案与每次作答的快照，题库更新后仍能还原当时那道题。 */
data class QuizWrongAttempt(val date:String,val selected:List<Int>,val options:List<String>?=null)
data class QuizWrongSnapshot(val question:cn.yanxu.study.engine.QuizQuestion,
                             val attempts:List<QuizWrongAttempt>?=null,
                             val selected:List<Int>?=null) {
    val allAttempts:List<QuizWrongAttempt> get()=attempts.orEmpty()
}
const val WRONG_SNAPSHOT_PREFIX="yanxu-wrong-v1:"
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
    val fusionNodeIds:List<String> = emptyList()
)
data class TaskQuizView(val questions:List<QuizQuestion> = emptyList(), val message:String="", val stale:Boolean=false)

fun quizScopeFingerprint(task:LearningTask, progress:BookProgress):String {
    val raw=listOf(task.nodeId,task.customSource,progress.book,progress.edition,progress.sectionIndex.toString(),progress.locator,progress.vocabulary,progress.passage).joinToString("\u0001")
    val digest=java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.take(8).joinToString(""){"%02x".format(it)}
}

/** 只返回与当前材料指纹一致的五题。没有绑定或材料已变时不回退到章节题库。 */
fun taskQuiz(s:StudySnapshot, task:LearningTask):TaskQuizView {
    val binding=s.record<TaskQuizBinding>("task-quiz:${task.id}") ?: return TaskQuizView(message="这道任务还没有定制小测")
    if(binding.questions.isEmpty())return TaskQuizView(message="这道任务还没有定制小测")
    val fingerprint=quizScopeFingerprint(task,s.progress(task.nodeId))
    if(binding.fingerprint!=fingerprint)return TaskQuizView(message="材料或小节已变，需要重新配题",stale=true)
    if(binding.questions.size!=5)return TaskQuizView(message="这道任务的定制小测不是 5 题，需要重新配题",stale=true)
    return TaskQuizView(binding.questions)
}

suspend fun Repository.bindTaskQuiz(taskId:String, questions:List<QuizQuestion>, applied:List<Boolean> = emptyList(), objective:String, fusionNodeIds:List<String> = emptyList(), assessmentId:String = taskId) {
    val s=snapshot()
    val task=s.tasks.firstOrNull{it.id==taskId} ?: error("任务已调整，请重新打开")
    require(questions.size==5){"每个任务只绑定 5 题"}
    require(objective.isNotBlank()){"需要写明当前任务知识点"}
    val marked=questions.mapIndexed{i,q->q.copy(applied=if(i<applied.size)applied[i] else q.applied)}
    marked.forEach{q->
        q.validate()
        require(q.coversCurrent==true){"每题都要标明考查当前任务知识点"}
    }
    fusionNodeIds.forEach{id->
        val learned=s.mastery.any{it.nodeId==id && it.state in 2..4} || s.tasks.any{it.nodeId==id && it.date<task.date && it.finished()}
        require(learned){"融合的知识点 $id 还没有学过"}
    }
    val fingerprint=quizScopeFingerprint(task,s.progress(task.nodeId))
    putRecord("task-quiz:$taskId",TaskQuizBinding(assessmentId,fingerprint,objective,marked,marked.map{it.applied==true},fusionNodeIds))
}

