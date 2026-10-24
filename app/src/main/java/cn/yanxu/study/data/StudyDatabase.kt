package cn.yanxu.study.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyDao {
    @Query("SELECT * FROM LearningTask ORDER BY date, id") fun observeTasks(): Flow<List<LearningTask>>
    @Query("SELECT * FROM UserProfile") suspend fun profiles(): List<UserProfile>
    @Query("SELECT * FROM ExamGoal") suspend fun goals(): List<ExamGoal>
    @Query("SELECT * FROM Subject") suspend fun subjects(): List<Subject>
    @Query("SELECT * FROM SyllabusNode ORDER BY `order`") suspend fun nodes(): List<SyllabusNode>
    @Query("SELECT * FROM LearningTask ORDER BY date, id") suspend fun tasks(): List<LearningTask>
    @Query("SELECT * FROM TaskAssignment") suspend fun assignments(): List<TaskAssignment>
    @Query("SELECT * FROM LearningSession") suspend fun sessions(): List<LearningSession>
    @Query("SELECT * FROM EvidenceImage") suspend fun images(): List<EvidenceImage>
    @Query("SELECT * FROM PracticeAttempt") suspend fun attempts(): List<PracticeAttempt>
    @Query("SELECT * FROM WrongQuestion") suspend fun wrong(): List<WrongQuestion>
    @Query("SELECT * FROM ReviewSchedule") suspend fun reviews(): List<ReviewSchedule>
    @Query("SELECT * FROM MasteryRecord") suspend fun mastery(): List<MasteryRecord>
    @Query("SELECT * FROM CourseSchedule") suspend fun courses(): List<CourseSchedule>
    @Query("SELECT * FROM StudyAvailability") suspend fun availability(): List<StudyAvailability>
    @Query("SELECT * FROM DailyReflection") suspend fun reflections(): List<DailyReflection>
    @Query("SELECT * FROM MockExam") suspend fun exams(): List<MockExam>
    @Query("SELECT * FROM StudyPlanVersion ORDER BY createdAt DESC") suspend fun versions(): List<StudyPlanVersion>
    @Query("SELECT * FROM StudyPlanVersion WHERE id = :id") suspend fun versionById(id: String): StudyPlanVersion?

    @Upsert suspend fun put(value: UserProfile)
    @Upsert suspend fun put(value: ExamGoal)
    @Upsert suspend fun putSubjects(values: List<Subject>)
    @Upsert suspend fun putNodes(values: List<SyllabusNode>)
    @Upsert suspend fun putTasks(values: List<LearningTask>)
    @Upsert suspend fun putAssignments(values: List<TaskAssignment>)
    @Upsert suspend fun putSessions(values: List<LearningSession>)
    @Upsert suspend fun putImages(values: List<EvidenceImage>)
    @Upsert suspend fun putAttempts(values: List<PracticeAttempt>)
    @Upsert suspend fun putWrong(values: List<WrongQuestion>)
    @Upsert suspend fun putReviews(values: List<ReviewSchedule>)
    @Upsert suspend fun putMastery(values: List<MasteryRecord>)
    @Upsert suspend fun putCourses(values: List<CourseSchedule>)
    @Upsert suspend fun putAvailability(values: List<StudyAvailability>)
    @Upsert suspend fun putReflections(values: List<DailyReflection>)
    @Query("DELETE FROM DailyReflection WHERE date = :date") suspend fun deleteReflection(date: String)
    @Upsert suspend fun putExams(values: List<MockExam>)
    @Upsert suspend fun putVersions(values: List<StudyPlanVersion>)
    @Query("DELETE FROM EvidenceImage WHERE id = :id") suspend fun deleteImage(id: String)
    @Query("DELETE FROM CourseSchedule WHERE id = :id") suspend fun deleteCourse(id: String)
    @Query("DELETE FROM StudyAvailability WHERE id = :id") suspend fun deleteAvailability(id: String)
    @Query("DELETE FROM TaskAssignment WHERE taskId = :id") suspend fun deleteAssignment(id: String)
    @Query("DELETE FROM LearningTask WHERE id = :id") suspend fun deleteTask(id: String)
    @Query("DELETE FROM MockExam WHERE id = :id") suspend fun deleteExam(id:String)
    @Query("DELETE FROM WrongQuestion WHERE id = :id") suspend fun deleteWrong(id:String)
    @Query("DELETE FROM PracticeAttempt WHERE id = :id") suspend fun deleteAttempt(id:String)
    @Query("DELETE FROM MasteryRecord WHERE nodeId = :id") suspend fun deleteMastery(id:String)
    @Query("DELETE FROM ReviewSchedule WHERE nodeId = :id") suspend fun deleteReview(id:String)
    @Query("DELETE FROM StudyPlanVersion") suspend fun clearVersions()
    @Query("DELETE FROM StudyPlanVersion WHERE id = :id") suspend fun deleteVersion(id:String)
    @Query("SELECT description FROM StudyPlanVersion WHERE id = :id") suspend fun versionText(id:String): String?
    @Query("SELECT substr(description, :start, :count) FROM StudyPlanVersion WHERE id = :id") suspend fun versionSlice(id:String, start:Int, count:Int): String?
    @Query("SELECT id, length(description) AS len FROM StudyPlanVersion WHERE id LIKE :prefix") suspend fun versionSizes(prefix:String): List<ChatRowSize>
    @Query("SELECT id FROM StudyPlanVersion WHERE id LIKE 'chat-msg:' || :sessionId || ':%'") suspend fun chatMessageIds(sessionId:String): List<String>
    @Query("DELETE FROM StudyPlanVersion WHERE id LIKE 'chat-msg:' || :sessionId || ':%'") suspend fun deleteChatMessages(sessionId:String)
    @Query("DELETE FROM UserProfile") suspend fun clearProfiles()
    @Query("DELETE FROM ExamGoal") suspend fun clearGoals()
    @Query("DELETE FROM LearningTask") suspend fun clearTasks()
    @Query("DELETE FROM SyllabusNode") suspend fun clearNodes()
    @Query("DELETE FROM Subject") suspend fun clearSubjects()
    @Query("DELETE FROM CourseSchedule") suspend fun clearCourses()
    @Query("DELETE FROM StudyAvailability") suspend fun clearAvailability()
    @Query("DELETE FROM DailyReflection") suspend fun clearReflections()
    @Query("DELETE FROM MockExam") suspend fun clearExams()
}

/** 版本行长度的轻量投影；避免为了判断大小把整行内容读进 CursorWindow。 */
data class ChatRowSize(val id: String, val len: Long)

@Database(entities = [UserProfile::class, ExamGoal::class, Subject::class, SyllabusNode::class,
    LearningTask::class, TaskAssignment::class, LearningSession::class, EvidenceImage::class,
    PracticeAttempt::class, WrongQuestion::class, ReviewSchedule::class, MasteryRecord::class,
    CourseSchedule::class, StudyAvailability::class, DailyReflection::class, MockExam::class,
    StudyPlanVersion::class], version = 1, exportSchema = true)
abstract class StudyDatabase : RoomDatabase() { abstract fun dao(): StudyDao }
