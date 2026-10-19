package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.ParsedCourse
import cn.yanxu.study.engine.Planner
import cn.yanxu.study.engine.sha256
import cn.yanxu.study.engine.validateTimetable
import com.google.gson.Gson
import java.time.LocalDate
import java.util.UUID

data class TimetableUndoSnapshot(
    val courses: List<CourseSchedule> = emptyList(),
    val semesterStart: String = "",
    val previousDescription: String = ""
)

data class TimetableApplyResult(val applied: Int, val replaced: Int, val moved: Int) {
    fun message() = "已应用 $applied 条课程，替换 $replaced 条旧个人/导入课程；$moved 项未来未开始任务已按新空闲时段重排。已完成与进行中的记录未改动。" +
        "放不下的内容仍只在内部保留，不展示为欠账，也不伪造完成。"
}

/** 课表指纹：同一份学期+课程再次确认时用来拒绝过期预览。 */
fun StudySnapshot.timetableFingerprint(): String = sha256(
    profile.semesterStart + "|" + courses.sortedBy { it.id }.joinToString(";") {
        listOf(it.id, it.name, it.dayOfWeek, it.startMinute, it.endMinute, it.firstWeek, it.lastWeek, it.parity, it.exactDate).joinToString(",")
    }
)

suspend fun Repository.currentTimetable(): List<CourseSchedule> = snapshot().courses.sortedWith(compareBy({ it.dayOfWeek }, { it.startMinute }))

suspend fun Repository.applyTimetableImport(
    imported: List<ParsedCourse>,
    semesterStart: String,
    expectedFingerprint: String? = null
): TimetableApplyResult = db.withTransaction {
    val semester = runCatching { LocalDate.parse(semesterStart) }.getOrElse { error("学期第1周日期格式无效") }
    require(semester.dayOfWeek.value == 1) { "学期第1周必须从星期一开始" }
    val blocking = validateTimetable(imported, semester, null).filter { it.level == "blocking" }
    require(blocking.isEmpty()) { blocking.joinToString("\n") { it.message } }
    val before = snapshot()
    if (expectedFingerprint != null) {
        require(before.timetableFingerprint() == expectedFingerprint) {
            "这份预览生成后课表或学期又变过。请重新预览，不覆盖新的进度。"
        }
    }
    val old = before.courses.filter { it.id.startsWith("import:") || it.id.startsWith("personal:") }
    val undo = TimetableUndoSnapshot(old, before.profile.semesterStart, "课表导入前的课表")
    val batch = UUID.randomUUID().toString().take(8)
    old.forEach { dao.deleteCourse(it.id) }
    dao.putCourses(imported.mapIndexed { index, c ->
        CourseSchedule(
            id = "import:$batch:$index", name = c.name, dayOfWeek = c.dayOfWeek,
            startMinute = c.startMinute, endMinute = c.endMinute,
            firstWeek = c.firstWeek, lastWeek = c.lastWeek, parity = c.parity,
            exactDate = c.exactDate, category = listOf(c.category, c.location).filter { it.isNotBlank() }.joinToString(" · ")
        )
    })
    dao.put(before.profile.copy(semesterStart = semesterStart))
    val futureBefore = before.tasks.filter { it.date >= LocalDate.now().toString() && it.status == "未开始" && !it.finished() }
        .associate { it.id to it.date }
    dao.putVersions(listOf(StudyPlanVersion(
        "timetable-import:$batch", System.currentTimeMillis(), Planner.RULE_VERSION,
        "课表导入 ${imported.size} 条 · 从 $semesterStart 起", gson.toJson(undo)
    )))
    plan(LocalDate.now(), recalculate = true)
    val after = snapshot()
    val moved = futureBefore.count { (id, date) -> after.tasks.find { it.id == id }?.date?.let { it != date } ?: true }
    appendOperation("timetable-import", semesterStart, "应用 ${imported.size} 条课程，替换 ${old.size} 条")
    TimetableApplyResult(imported.size, old.size, moved)
}

suspend fun Repository.hasTimetableUndo(): Boolean = db.withTransaction {
    snapshot().versions.any { it.id.startsWith("timetable-import:") && it.undoJson.isNotBlank() }
}

suspend fun Repository.undoTimetableImport(): String = db.withTransaction {
    val s = snapshot()
    val version = s.versions.firstOrNull { it.id.startsWith("timetable-import:") && it.undoJson.isNotBlank() }
        ?: error("没有可撤回的课表导入")
    val undo = runCatching { Gson().fromJson(version.undoJson, TimetableUndoSnapshot::class.java) }.getOrNull()
        ?: error("撤回记录已损坏，未改动当前课表")
    val current = s.courses.filter { it.id.startsWith("import:") || it.id.startsWith("personal:") }
    current.forEach { dao.deleteCourse(it.id) }
    if (undo.courses.isNotEmpty()) dao.putCourses(undo.courses)
    if (undo.semesterStart.isNotBlank()) dao.put(s.profile.copy(semesterStart = undo.semesterStart))
    dao.putVersions(listOf(version.copy(description = "已撤回：${version.description}", undoJson = "")))
    plan(LocalDate.now(), recalculate = true)
    appendOperation("timetable-undo", undo.semesterStart, "恢复 ${undo.courses.size} 条旧课程；已完成学习记录未改")
    "已恢复导入前的课表与学期。只恢复课程与排程；之后产生的真实学习记录保留。"
}
