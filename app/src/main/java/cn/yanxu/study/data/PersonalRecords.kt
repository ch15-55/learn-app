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

/** C57：保存的是筛选规则，不是题目副本。
 * W05：扩展为多维筛选条件。
 *
 * **位置参数顺序保持不变**：原有调用 `SavedReviewFilter(id, name, subject, status, errorType)`
 * 必须继续编译，新字段一律追加在末尾。
 *
 * **注意**：Gson 反序列化不会执行 Kotlin 默认构造，缺失字段会是 null 而不是默认值
 * （与 2.0.8 的 AiActionRecord 迁移 NPE 同一类问题）。因此读取旧记录必须走
 * [SavedReviewFilterWire] 的可空 DTO 再补默认值，不能直接 Gson 到本类。 */
data class SavedReviewFilter(
    val id: String,
    val name: String,
    val subject: String = "all",
    val status: String = "due",
    val errorType: String = "all",
    val createdAt: Long = System.currentTimeMillis(),
    // W05 新增：多维筛选条件。空列表表示该维度不限制。
    val subjectIds: List<String> = emptyList(),
    val errorTypes: List<String> = emptyList(),
    val nodeIds: List<String> = emptyList(),
    val personalDifficulty: List<Int> = emptyList()
) {
    /** 把"全选/单值"旧字段归一化成实际生效的多维列表。 */
    fun normalized(): SavedReviewFilter {
        val subjects = subjectIds.ifEmpty {
            if (subject == "all" || subject.isBlank()) emptyList()
            else listOf(subject)
        }
        val errors = errorTypes.ifEmpty {
            if (errorType == "all" || errorType.isBlank()) emptyList()
            else listOf(errorType)
        }
        return copy(subjectIds = subjects, errorTypes = errors)
    }
}

/**
 * W05：旧/新筛选记录的解析 DTO，全部字段可空。
 * Gson 反射构造不会跑 Kotlin 默认值，缺字段就是 null；先解析成这个再补默认值，
 * 避免再次引入"旧记录 null 迁移故障"。
 */
data class SavedReviewFilterWire(
    val id: String? = null,
    val name: String? = null,
    val subject: String? = null,
    val status: String? = null,
    val errorType: String? = null,
    val createdAt: Long? = null,
    val subjectIds: List<String>? = null,
    val errorTypes: List<String>? = null,
    val nodeIds: List<String>? = null,
    val personalDifficulty: List<Int>? = null
) {
    fun toFilter(): SavedReviewFilter = SavedReviewFilter(
        id = id ?: "legacy-filter",
        name = name ?: "旧筛选",
        subject = subject ?: "all",
        status = status ?: "due",
        errorType = errorType ?: "all",
        createdAt = createdAt ?: 0L,
        subjectIds = subjectIds ?: emptyList(),
        errorTypes = errorTypes ?: emptyList(),
        nodeIds = nodeIds ?: emptyList(),
        personalDifficulty = personalDifficulty ?: emptyList()
    )
}

/** C47：首页只展示用户选中的少量动作。 */
data class HomeShortcutConfig(
    val ids: List<String> = listOf("quick15", "search", "books")
)

/** C60：学习主线位置。只记住任务和当时的书签，不另开计时，也不改完成游标。 */
data class MainlineBookmark(
    val taskId: String,
    val nodeId: String,
    val title: String,
    val locator: String = "",
    val book: String = "",
    val edition: String = "",
    val savedAt: Long = System.currentTimeMillis()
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

/**
 * W05：读取保存的筛选。
 * 旧记录缺 nodeIds / errorTypes / personalDifficulty 等字段，Gson 直接反序列化成
 * 本类会把它们置为 null（不跑 Kotlin 默认值），因此统一走可空 DTO 再补默认值。
 * 解析失败时返回空列表而不是抛错，保证旧数据不会让整个页面打不开。
 */
fun StudySnapshot.savedReviewFilters(): List<SavedReviewFilter> {
    val raw = versions.firstOrNull { it.id == "saved-review-filters" }?.description ?: return emptyList()
    val gson = com.google.gson.Gson()
    val listType = object : com.google.gson.reflect.TypeToken<List<SavedReviewFilterWire>>() {}.type
    val singleType = object : com.google.gson.reflect.TypeToken<SavedReviewFilterWire>() {}.type
    val parsed = runCatching { gson.fromJson<List<SavedReviewFilterWire>>(raw, listType) }
        .getOrNull()
        ?.map { it.toFilter() }
        ?: runCatching { listOf(gson.fromJson<SavedReviewFilterWire>(raw, singleType).toFilter()) }
            .getOrNull()
        ?: emptyList()
    return parsed.sortedBy { it.createdAt }
}

fun StudySnapshot.homeShortcuts(): HomeShortcutConfig =
    record<HomeShortcutConfig>("home-shortcuts") ?: HomeShortcutConfig()

fun StudySnapshot.mainline(): MainlineBookmark? = record("mainline-bookmark")

fun StudySnapshot.breakSettings(): BreakSettings =
    record<BreakSettings>("break-settings") ?: BreakSettings()

fun StudySnapshot.breakSnooze(taskId: String): BreakSnooze? =
    record<BreakSnooze>("break-snooze:$taskId")

fun StudySnapshot.motivationPreferences(): MotivationPreferences =
    record<MotivationPreferences>("motivation-preferences") ?: MotivationPreferences()

fun StudySnapshot.lastFault(): FaultEntry? = record("last-fault")

fun StudySnapshot.stuckHelp(taskId: String): StuckHelp? = record("stuck-help:$taskId")
