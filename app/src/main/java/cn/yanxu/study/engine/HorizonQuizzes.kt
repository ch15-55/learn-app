package cn.yanxu.study.engine

import cn.yanxu.study.data.LearningTask
import cn.yanxu.study.data.StudySnapshot
import com.google.gson.Gson

/** 由已跟踪题稿生成的任务卷。不是通用题库，也不能靠 coversCurrent 单独冒充匹配。 */
data class HorizonQuizPaper(
    val taskId: String,
    val unitId: String,
    val nodeId: String,
    val assessmentId: String,
    val kind: String,
    val objective: String,
    val questions: List<QuizQuestion>,
    /** 原稿范围指纹，只作来源证据，不代替运行时绑卷规则。缺省表示这份资产还没写逐步范围。 */
    val sourceFingerprint: String? = null,
    val scopeVersion: String? = null,
    /** 题稿声明的今天只读/今天只做。两者都空时，范围一变就不能把原卷盖上新指纹。 */
    val readStep: String? = null,
    val workStep: String? = null,
    /** 接入状态。pending 只表示结构可绑定，不是学科验收通过。 */
    val reviewStatus: String? = null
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

    /**
     * 按解析出的学习单元匹配。单元、知识点、轮次都要一致；
     * 单元来自 [TaskScopes]，不再用任务号前缀或字符串替换猜。
     */
    fun match(scope: TaskScope, task: LearningTask): HorizonQuizPaper? {
        if (task.id.startsWith("carry:")) return null
        val paper = papers.firstOrNull { it.unitId == scope.unitId } ?: return null
        if (paper.nodeId != task.nodeId || paper.nodeId != scope.nodeId) return null
        if (paper.kind != scope.round) return null
        if (paper.taskId != "h6:${paper.unitId}") return null
        return paper
    }

    /** 兼容已申报单元的旧调用：只认材料里写明的单元，不为默认计划任务猜卷。 */
    fun match(task: LearningTask): HorizonQuizPaper? {
        val unit = TaskScopes.declaredUnit(task)
        if (unit.isBlank()) return null
        val scope = TaskScopes.of(StudySnapshot(tasks = listOf(task)), task) ?: return null
        return match(scope, task)
    }

    companion object {
        fun parse(json: String) = Gson().fromJson(json, HorizonQuizCatalog::class.java).also { it.validate() }
    }
}
