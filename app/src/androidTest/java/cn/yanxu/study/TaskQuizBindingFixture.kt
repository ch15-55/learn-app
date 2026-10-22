package cn.yanxu.study

import cn.yanxu.study.data.finished
import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.bindTaskQuiz
import cn.yanxu.study.data.shownInCurrentPlan
import cn.yanxu.study.engine.QuizQuestion
import java.time.LocalDate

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

/** 与首页焦点卡同一条：当天、仍在当前计划、未延期、未完成，按开始时间最早。 */
fun StudySnapshot.focusedTodayTask(date: String = LocalDate.now().toString()): LearningTask {
    val active = tasks.filter { it.date == date && shownInCurrentPlan(it) && it.status != "已延期" }
    return active.filter { !it.finished() }.minByOrNull { assignments.find { row -> row.taskId == it.id }?.startMinute ?: 1440 }
        ?: error("今天没有可进入的未完成任务")
}
