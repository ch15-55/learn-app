package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.PaperExamGroup
import cn.yanxu.study.engine.PaperExamSession
import cn.yanxu.study.engine.activePaperExamTaskId
import cn.yanxu.study.engine.paperExam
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
    groups[index] = old.copy(
        score = score ?: old.score,
        maximum = maximum ?: old.maximum,
        elapsedSeconds = elapsedSeconds ?: old.elapsedSeconds,
        selfScored = selfScored ?: old.selfScored
    )
    val updated = session.copy(groups = groups)
    updated.validate()
    putRecord("paper-exam:$taskId", updated)
    Unit
}

suspend fun Repository.finishPaperExam(taskId: String, reason: String = ""): MockExam = db.withTransaction {
    val s = snapshot()
    val session = s.paperExam(taskId) ?: error("这份整卷记录已不在")
    require(session.status == "active") { "整卷已经结束" }
    session.validate()
    val task = s.tasks.find { it.id == taskId } ?: error("整卷任务已不在")
    val actualMinutes = (s.sessions.filter { it.taskId == taskId }.sumOf { it.seconds } / 60).toInt()
        .takeIf { it > 0 } ?: session.totalMinutes
    val low = session.groups.filter { it.score < it.maximum }.joinToString("；") { "${it.name} ${it.score}/${it.maximum}" }
    val exam = MockExam(
        id = "paper:$taskId", date = LocalDate.now().toString(), subject = session.subject,
        source = session.source, year = session.year, score = session.totalScore.toFloat(),
        maximum = session.totalMaximum, minutes = actualMinutes, category = "限时模考",
        independent = true, timed = true,
        lostReason = reason.ifBlank { if (low.isBlank()) "本次题组均记满分" else "题组失分：$low" }
    )
    dao.putExams(listOf(exam))
    dao.putTasks(listOf(task.copy(status = "已完成")))
    putRecord("paper-exam:$taskId", session.copy(status = "done", finishedAt = System.currentTimeMillis()))
    dao.deleteVersion("paper-exam-active")
    appendOperation("paper-exam-finish", taskId, "整卷 ${session.totalScore}/${session.totalMaximum} · $actualMinutes 分钟")
    exam
}
