package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.SemesterSwitchBackup
import cn.yanxu.study.engine.validateSemesterSwitch
import java.time.LocalDate

/** C42：切换新学期。只更新学期起点并停用旧常规课程；进度、错题、计时不动。 */
suspend fun Repository.switchSemester(newStart: String, stopOldCourses: Boolean, note: String): String = db.withTransaction {
    val s = snapshot()
    val old = s.profile.semesterStart
    validateSemesterSwitch(old, newStart)?.let { error(it) }
    val backup = SemesterSwitchBackup(old, newStart, s.courses)
    putRecord("semester-switch-backup", backup)
    if (stopOldCourses) {
        s.courses.filter { it.exactDate.isBlank() }.forEach { dao.deleteCourse(it.id) }
    }
    dao.put(s.profile.copy(semesterStart = newStart))
    plan(LocalDate.now(), recalculate = true)
    appendOperation("semester-switch", newStart, "切换学期 $old → $newStart；停用旧常规课程=${stopOldCourses}；${note.take(40)}")
    "已切换到新学期 $newStart；旧常规课程${if (stopOldCourses) "已停用" else "保留"}，既有进度未重置。下一步可导入新学期课表。"
}

suspend fun Repository.undoSemesterSwitch(): String = db.withTransaction {
    val backup = snapshot().record<SemesterSwitchBackup>("semester-switch-backup") ?: error("没有可撤回的学期切换")
    backup.courses.forEach { dao.putCourses(listOf(it)) }
    dao.put(snapshot().profile.copy(semesterStart = backup.oldStart))
    dao.deleteVersion("semester-switch-backup")
    plan(LocalDate.now(), recalculate = true)
    appendOperation("semester-switch-undo", backup.oldStart, "撤回学期切换，恢复旧课程与学期起点")
    "已撤回学期切换；旧课程与学期起点恢复，之后的学习记录没有被覆盖。"
}
