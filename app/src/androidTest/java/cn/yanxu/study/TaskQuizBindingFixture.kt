package cn.yanxu.study

import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.bindTaskQuiz
import cn.yanxu.study.engine.QuizQuestion

suspend fun Repository.bindSampleQuiz(task: LearningTask, objective: String = "当前任务知识点"): List<QuizQuestion> {
    val questions=(0..4).map { i->
        QuizQuestion(
            "bound:${task.id}:$i",
            "考查$objective 的第${i+1}题",
            listOf("甲$i","乙$i","丙$i","丁$i"),
            if(i<3)listOf(0) else listOf(0,1),
            "这题考查$objective",
            applied=i==4,
            coversCurrent=true
        )
    }
    bindTaskQuiz(task.id,questions,questions.map{it.applied==true},objective)
    return questions
}
