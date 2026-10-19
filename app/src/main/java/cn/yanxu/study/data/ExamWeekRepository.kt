package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.ExamWeekMode
import cn.yanxu.study.engine.validateExamWeek
import java.time.LocalDate

/** C04：开启/结束考试周模式。只调低新学目标，复习、错题和保留任务不动。 */
suspend fun Repository.startExamWeek(start: String, end: String, note: String) = db.withTransaction {
    validateExamWeek(start, end)?.let { error(it) }
    putRecord("exam-week-mode", ExamWeekMode(start, end, note.trim().take(60)))
    plan(LocalDate.now(), recalculate = true)
    appendOperation("exam-week", start, "开启考试/实习周 $start—$end ${note.take(40)}")
    Unit
}

suspend fun Repository.endExamWeek() = db.withTransaction {
    dao.deleteVersion("exam-week-mode")
    plan(LocalDate.now(), recalculate = true)
    appendOperation("exam-week-end", LocalDate.now().toString(), "结束考试/实习周模式，新学目标恢复")
    Unit
}
