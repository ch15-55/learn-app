package cn.yanxu.study.engine

import cn.yanxu.study.data.LearningTask
import com.google.gson.Gson

/** 由已跟踪题稿生成的任务卷。不是通用题库，也不能靠 coversCurrent 单独冒充匹配。 */
data class HorizonQuizPaper(
    val taskId: String,
    val unitId: String,
    val nodeId: String,
    val assessmentId: String,
    val kind: String,
    val objective: String,
    val questions: List<QuizQuestion>
)

data class HorizonQuizCatalog(val format: String, val version: Int, val papers: List<HorizonQuizPaper>) {
    fun validate() {
        require(format == "yanxu-horizon-quizzes" && version == 1)
        require(papers.map { it.taskId }.distinct().size == papers.size) { "任务卷身份重复" }
        val ids = papers.flatMap { paper -> paper.questions.map { it.id } }
        require(ids.distinct().size == ids.size) { "不同任务卷出现了相同题号" }
        papers.forEach { paper ->
            require(paper.taskId.isNotBlank() && paper.unitId.isNotBlank() && paper.nodeId.isNotBlank() && paper.assessmentId.isNotBlank() && paper.objective.isNotBlank())
            require(paper.questions.size == 5)
            paper.questions.forEach { question ->
                question.validate()
                require(question.coversCurrent == true)
            }
        }
    }

    /** 单元、知识点和任务类型都要一致。续学不在这里领新卷。 */
    fun match(task: LearningTask): HorizonQuizPaper? {
        if (task.id.startsWith("carry:")) return null
        val unit = cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource, "单元").ifBlank { task.id.removePrefix("h6:") }
        val paper = papers.firstOrNull { it.unitId == unit || it.taskId == task.id } ?: return null
        if (paper.nodeId != task.nodeId) return null
        if (paper.kind.isNotBlank() && paper.kind != task.kind) return null
        val taskUnit = cn.yanxu.study.engine.FoundationHorizon.sourceField(task.customSource, "单元")
        if (taskUnit.isNotBlank() && taskUnit != paper.unitId) return null
        return paper
    }

    companion object {
        fun parse(json: String) = Gson().fromJson(json, HorizonQuizCatalog::class.java).also { it.validate() }
    }
}
