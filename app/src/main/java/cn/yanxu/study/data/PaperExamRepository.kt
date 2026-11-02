package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.PaperExamGroup
import cn.yanxu.study.engine.PaperExamSession
import cn.yanxu.study.engine.activePaperExamTaskId
import cn.yanxu.study.engine.paperExam
import cn.yanxu.study.engine.paperExamFinish
import cn.yanxu.study.engine.paperExamGroupWithMaximum
import java.time.LocalDate
import java.util.UUID

/** C37：整卷任务与复盘记录。训练占真实每日预算，使用现有计时会话，不绑定小测。 */
suspend fun Repository.createPaperExamTask(
    subject: String,
    source: String,
    year: Int,
    totalMinutes: Int,
    groups: List<PaperExamGroup>
): LearningTask = db.withTransaction {
    val s = snapshot()
    // 2026-11-02（A11）：活动整卷既看指针也看会话本身，不能因为指针被清掉就再开第二份。
    require(s.activePaperExamTaskId() == null) { "已有一份整卷在进行，先结束或稍后再开" }
    val subjectRow = s.subjects.find { it.name == subject } ?: error("找不到这个科目")
    val node = s.nodes.firstOrNull { it.subjectId == subjectRow.id } ?: s.nodes.first()
    val task = LearningTask(
        id = "mock:${UUID.randomUUID().toString().take(8)}",
        nodeId = node.id, date = LocalDate.now().toString(),
        title = "整卷 · $source（$year）", minutes = totalMinutes,
        kind = "整卷", status = "未开始", customSource = "整卷：$subject"
    )
    val session = PaperExamSession(task.id, subject, source, year, totalMinutes, groups)
    session.validate()
    dao.putTasks(listOf(task))
    putRecord("paper-exam:${task.id}", session)
    putRecord("paper-exam-active", task.id)
    appendOperation("paper-exam", task.id, "开始整卷 $subject · $source")
    task
}

suspend fun Repository.updatePaperExamGroup(
    taskId: String,
    index: Int,
    score: Int? = null,
    maximum: Int? = null,
    elapsedSeconds: Long? = null,
    selfScored: Boolean? = null
) = db.withTransaction {
    val s = snapshot()
    val session = s.paperExam(taskId) ?: error("这份整卷记录已不在")
    require(session.status == "active") { "整卷已经结束" }
    val groups = session.groups.toMutableList()
    val old = groups.getOrNull(index) ?: error("题组不存在")
    // 2026-11-02（A12）：改满分时，分数必须仍然落在新满分之内。
    val target = if (maximum != null) paperExamGroupWithMaximum(old, maximum) else old
    val nextScore = score ?: target.score
    require(nextScore in 0..target.maximum) { "题组「${target.name}」的得分超出满分" }
    groups[index] = target.copy(
        score = nextScore,
        elapsedSeconds = elapsedSeconds ?: target.elapsedSeconds,
        selfScored = selfScored ?: target.selfScored
    )
    val updated = session.copy(groups = groups)
    updated.validate()
    putRecord("paper-exam:$taskId", updated)
    Unit
}

/**
 * 2026-11-02（A11/A12）：整卷的**唯一**结束入口。
 *
 * - 任务状态、会话状态与考试记录在同一个事务里提交，三者不会各写一半。
 * - 重复提交是幂等的：会话已经结束就返回原来那份考试记录，不再写第二份。
 * - 活动指针只在本份整卷就是当前活动整卷时才释放。
 * - 实际用时只认真实计时（已落库会话 + 尚未落盘的当前计时 + 逐组记录），
 *   没有实际计时就记 0 分钟，不用计划时长顶替。
 */
suspend fun Repository.finishPaperExam(
    taskId: String,
    scores: Map<Int, Int> = emptyMap(),
    maxima: Map<Int, Int> = emptyMap(),
    reason: String = "",
    independence: Int = 0,
    strictTimed: Boolean = true,
    liveSeconds: Long = 0
): MockExam = db.withTransaction {
    val s = snapshot()
    val session = s.paperExam(taskId) ?: error("这份整卷记录已不在")
    val examId = "paper:$taskId"
    val already = s.exams.find { it.id == examId }
    if (session.status != "active") {
        // 幂等：重复提交不再写第二份考试记录。
        already ?: error("这份整卷已经结束，但没有找到对应的考试记录")
    } else {
        val task = s.tasks.find { it.id == taskId } ?: error("整卷任务已不在")
        val prepared = session.copy(
            groups = session.groups.mapIndexed { index, group ->
                val maximum = maxima[index]
                if (maximum != null) paperExamGroupWithMaximum(group, maximum) else group
            }
        )
        val savedSeconds = s.sessions.filter { it.taskId == taskId }.sumOf { it.seconds }
        val plan = paperExamFinish(
            session = prepared,
            scores = scores,
            independence = independence,
            strictTimed = strictTimed,
            savedSeconds = savedSeconds,
            liveSeconds = liveSeconds,
            reason = reason
        )
        val exam = MockExam(
            id = examId, date = LocalDate.now().toString(), subject = session.subject,
            source = session.source, year = session.year, score = plan.score,
            maximum = plan.maximum, minutes = plan.minutes, category = "限时模考",
            independent = plan.independent, timed = plan.strictTimed,
            lostReason = plan.lostReason
        )
        val updated = prepared.copy(
            groups = plan.groups,
            status = "done",
            finishedAt = System.currentTimeMillis(),
            independence = plan.independence,
            strictTimed = plan.strictTimed,
            actualSeconds = plan.actualSeconds
        )
        updated.validate()
        dao.putExams(listOf(exam))
        dao.putTasks(listOf(task.copy(status = "已完成")))
        putRecord("paper-exam:$taskId", updated)
        if (s.record<String>("paper-exam-active") == taskId) dao.deleteVersion("paper-exam-active")
        appendOperation(
            "paper-exam-finish", taskId,
            "整卷 ${plan.score}/${plan.maximum} · ${plan.minutes} 分钟" + if (plan.actualSeconds <= 0L) "（无实际计时）" else ""
        )
        exam
    }
}
