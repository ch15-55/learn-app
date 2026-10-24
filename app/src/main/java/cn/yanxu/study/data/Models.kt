package cn.yanxu.study.data

import androidx.room.*

@Entity data class UserProfile(@PrimaryKey val id: Int = 1, val name: String = "同学", val startDate: String = "2026-10-17", val dailyMinutes: Int = 120, val willingToIncrease: Boolean = false, val onboarded: Boolean = false, val semesterStart: String = "2026-09-07", val politicsStart: String = "2027-07-01", val reviewIntervals: String = "1,3,7,14,30")
@Entity data class ExamGoal(@PrimaryKey val id: Int = 1, val school: String = "上海交通大学", val major: String = "电子信息 · 计算机与大数据技术", val examDate: String = "2027-12-25", val provisional: Boolean = true, val math: Int = 135, val cs: Int = 130, val english: Int = 75, val politics: Int = 70, val subjects: String = "101 / 201 / 301 / 408", val alternatives: String = "北京大学软件与微电子学院；中国科学技术大学计算机科学与技术学院；南京大学")
@Entity data class Subject(@PrimaryKey val id: String, val name: String, val target: Int)
@Entity(indices = [Index("subjectId"), Index("parentId")], foreignKeys = [ForeignKey(entity = Subject::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.RESTRICT)])
data class SyllabusNode(@PrimaryKey val id: String, val subjectId: String, val parentId: String, val title: String, val chapter: String, val prerequisites: String, val objective: String, val exercises: String, val count: Int, val resource: String, val pitfalls: String, val order: Int, val level: Int = 0, val syllabusYear: Int = 2026, val verified: Boolean = false)
@Entity(indices = [Index("nodeId"), Index("date"), Index(value = ["date", "nodeId", "kind"], unique = true)], foreignKeys = [ForeignKey(entity = SyllabusNode::class, parentColumns = ["id"], childColumns = ["nodeId"], onDelete = ForeignKey.RESTRICT)])
data class LearningTask(@PrimaryKey val id: String, val nodeId: String, val date: String, val title: String, val minutes: Int, val kind: String = "基础", val status: String = "未开始", val steps: Int = 0, val note: String = "", val evidenceWaiver: String = "", val difficulty: Int = 1, val customSource: String = "")
@Entity(indices = [Index(value = ["taskId"], unique = true), Index("date")], foreignKeys = [ForeignKey(entity = LearningTask::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE)])
data class TaskAssignment(@PrimaryKey val id: String, val taskId: String, val date: String, val startMinute: Int, val endMinute: Int, val manuallyMoved: Boolean = false)
@Entity(indices = [Index("taskId")], foreignKeys = [ForeignKey(entity = LearningTask::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE)])
data class LearningSession(@PrimaryKey val id: String, val taskId: String, val date: String, val seconds: Long, val recordedAt: Long)
@Entity(indices = [Index("taskId")], foreignKeys = [ForeignKey(entity = LearningTask::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE)])
data class EvidenceImage(@PrimaryKey val id: String, val taskId: String, val fileName: String, val createdAt: Long, val caption: String = "", val correction: Boolean = false, val hasError: Boolean = false, val mime: String = "image/jpeg")
@Entity(indices = [Index("taskId"), Index("nodeId")], foreignKeys = [ForeignKey(entity = LearningTask::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE), ForeignKey(entity = SyllabusNode::class, parentColumns = ["id"], childColumns = ["nodeId"], onDelete = ForeignKey.RESTRICT)])
data class PracticeAttempt(@PrimaryKey val id: String, val taskId: String, val nodeId: String, val date: String, val accuracy: Int, val independence: Int, val mode: String = "基础", val comment: String = "")
@Entity(indices = [Index("taskId"), Index("nodeId"), Index("evidenceId")], foreignKeys = [ForeignKey(entity = LearningTask::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE), ForeignKey(entity = EvidenceImage::class, parentColumns = ["id"], childColumns = ["evidenceId"], onDelete = ForeignKey.SET_NULL)])
data class WrongQuestion(@PrimaryKey val id: String, val taskId: String, val nodeId: String, val evidenceId: String?, val errorType: String, val reason: String, val solution: String, val dueDate: String, val resolved: Boolean = false)
@Entity(indices = [Index("dueDate")], foreignKeys = [ForeignKey(entity = SyllabusNode::class, parentColumns = ["id"], childColumns = ["nodeId"], onDelete = ForeignKey.CASCADE)])
data class ReviewSchedule(@PrimaryKey val nodeId: String, val dueDate: String, val stage: Int = 0)
@Entity(foreignKeys = [ForeignKey(entity = SyllabusNode::class, parentColumns = ["id"], childColumns = ["nodeId"], onDelete = ForeignKey.CASCADE)])
data class MasteryRecord(@PrimaryKey val nodeId: String, val state: Int = 0, val accuracy: Int = 0, val independence: Int = 3, val lastDate: String = "", val successfulReviews: Int = 0, val basis: String = "尚无练习记录", val calculation: Int = 0, val algorithm: Int = 0, val comprehensive: Int = 0)
@Entity(indices = [Index("dayOfWeek")])
data class CourseSchedule(@PrimaryKey val id: String, val name: String, val dayOfWeek: Int, val startMinute: Int, val endMinute: Int, val firstWeek: Int = 1, val lastWeek: Int = 20, val parity: Int = 0, val exactDate: String = "", val category: String = "大学课程", val attachment: String = "")
@Entity data class StudyAvailability(@PrimaryKey val id: String, val dayOfWeek: Int, val startMinute: Int, val endMinute: Int, val rest: Boolean = false)
@Entity data class DailyReflection(@PrimaryKey val date: String, val understanding: String, val difficulty: String, val adjustment: String, val energy: Int = 3)
@Entity data class MockExam(@PrimaryKey val id: String, val date: String, val subject: String, val source: String, val year: Int, val score: Float, val maximum: Int, val minutes: Int, val category: String, val independent: Boolean, val timed: Boolean, val lostReason: String)
@Entity data class StudyPlanVersion(@PrimaryKey val id: String, val createdAt: Long, val ruleVersion: Int, val description: String, val undoJson: String = "")

data class StudySnapshot(
    val profiles: List<UserProfile> = emptyList(), val goals: List<ExamGoal> = emptyList(),
    val subjects: List<Subject> = emptyList(), val nodes: List<SyllabusNode> = emptyList(),
    val tasks: List<LearningTask> = emptyList(), val assignments: List<TaskAssignment> = emptyList(),
    val sessions: List<LearningSession> = emptyList(), val images: List<EvidenceImage> = emptyList(),
    val attempts: List<PracticeAttempt> = emptyList(), val wrong: List<WrongQuestion> = emptyList(),
    val reviews: List<ReviewSchedule> = emptyList(), val mastery: List<MasteryRecord> = emptyList(),
    val courses: List<CourseSchedule> = emptyList(), val availability: List<StudyAvailability> = emptyList(),
    val reflections: List<DailyReflection> = emptyList(), val exams: List<MockExam> = emptyList(),
    val versions: List<StudyPlanVersion> = emptyList()
) {
    /** Index belongs only to this captured snapshot; copy() receives a fresh index. Preserve first-match semantics. */
    @delegate:Transient val versionIndex: Map<String,StudyPlanVersion> by lazy { versions.asReversed().associateBy { it.id } }
    val profile get() = profiles.firstOrNull() ?: UserProfile()
    val goal get() = goals.firstOrNull() ?: ExamGoal()
}

data class BackupBundle(val format: String = "yanxu-backup", val version: Int = 1, val exportedAt: Long, val data: StudySnapshot)
