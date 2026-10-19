package cn.yanxu.study.data

/**
 * 低输入个人记录。全部写入现有 StudyPlanVersion 辅助记录表，随现有 ZIP 备份/恢复一起走。
 * 不新增数据库表，也不把私人内容塞进任务标题或题库。
 */

/** F06：一次任务难度自评。自评不修改正确率、掌握、复习或计划。 */
data class DifficultyFeedback(
    val taskId: String,
    val date: String,
    val level: String,
    val effectiveMinutes: Int = 0,
    val accuracy: Int? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

/** C17：个人概念卡，可关联现有知识点。 */
data class ConceptCard(
    val id: String,
    val title: String,
    val explanation: String = "",
    val example: String = "",
    val confusion: String = "",
    val nodeId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** C13：纸书练习的手填结果，整批保存，允许修改和撤回。全部是自评。 */
data class PaperResultEntry(
    val number: Int,
    val outcome: String,
    val selfReport: Boolean = true
)

data class PaperResultBatch(
    val id: String,
    val taskId: String,
    val nodeId: String,
    val date: String,
    val book: String = "",
    val section: String = "",
    val entries: List<PaperResultEntry> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

/** C57：保存的是筛选规则，不是题目副本。 */
data class SavedReviewFilter(
    val id: String,
    val name: String,
    val subject: String = "all",
    val status: String = "due",
    val errorType: String = "all",
    val createdAt: Long = System.currentTimeMillis()
)

/** C47：首页只展示用户选中的少量动作。 */
data class HomeShortcutConfig(
    val ids: List<String> = listOf("quick15", "search", "books")
)

/** C60：学习主线位置。保存资料身份和当时页码；不另开计时，也不改完成游标。 */
data class MainlineBookmark(
    val taskId: String,
    val nodeId: String,
    val title: String,
    val locator: String = "",
    val book: String = "",
    val edition: String = "",
    val pdfPage: Int = 0,
    val savedAt: Long = System.currentTimeMillis()
)

/** C60：一次“回到主线”的请求。消费后删除，避免 Activity 重建时反复弹资料。 */
data class MainlineReturn(
    val taskId: String,
    val pdfPage: Int = 0,
    val at: Long = System.currentTimeMillis()
)

/** C59：休息提醒只是轻提示，不自动暂停、扣时或解锁。 */
data class BreakSettings(
    val enabled: Boolean = true,
    val intervalMinutes: Int = 45
)

data class BreakSnooze(
    val taskId: String,
    val remindAtSeconds: Long,
    val at: Long = System.currentTimeMillis()
)

/** C09：开始、卡住、收尾三个场景可分别选择已有文案库。 */
data class MotivationPreferences(
    val start: String = "ENCOURAGEMENT",
    val stuck: String = "ENCOURAGEMENT",
    val finish: String = "ENCOURAGEMENT"
)

/** C53：只保存一条最近错误摘要，供用户预览后导出脱敏报告。 */
data class FaultEntry(
    val message: String,
    val source: String,
    val at: String
)

/** C03：记录这次用过“卡住了”提示，完成时由用户按实际独立程度填写。 */
data class StuckHelp(
    val kind: String,
    val at: Long = System.currentTimeMillis()
)

fun StudySnapshot.difficultyFeedback(taskId: String): DifficultyFeedback? =
    record("difficulty:$taskId")

fun StudySnapshot.conceptCards(): List<ConceptCard> =
    versions.filter { it.id.startsWith("concept-card:") }
        .mapNotNull { record<ConceptCard>(it.id) }
        .sortedByDescending { it.updatedAt }

fun StudySnapshot.paperBatches(taskId: String): List<PaperResultBatch> =
    record<List<PaperResultBatch>>("paper-results:$taskId").orEmpty()
        .sortedByDescending { it.createdAt }

fun StudySnapshot.savedReviewFilters(): List<SavedReviewFilter> =
    record<List<SavedReviewFilter>>("saved-review-filters").orEmpty()
        .sortedBy { it.createdAt }

fun StudySnapshot.homeShortcuts(): HomeShortcutConfig =
    record<HomeShortcutConfig>("home-shortcuts") ?: HomeShortcutConfig()

fun StudySnapshot.mainline(): MainlineBookmark? = record("mainline-bookmark")

fun StudySnapshot.mainlineReturn(): MainlineReturn? = record("mainline-return")

fun StudySnapshot.breakSettings(): BreakSettings =
    record<BreakSettings>("break-settings") ?: BreakSettings()

fun StudySnapshot.breakSnooze(taskId: String): BreakSnooze? =
    record<BreakSnooze>("break-snooze:$taskId")

fun StudySnapshot.motivationPreferences(): MotivationPreferences =
    record<MotivationPreferences>("motivation-preferences") ?: MotivationPreferences()

fun StudySnapshot.lastFault(): FaultEntry? = record("last-fault")

fun StudySnapshot.stuckHelp(taskId: String): StuckHelp? = record("stuck-help:$taskId")
