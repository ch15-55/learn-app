package cn.yanxu.study.data

/**
 * F01：错题本的扩展记录。
 *
 * 身份仍以现有 WrongQuestion 行为准（稳定 id、taskId/nodeId、resolved），这里只补充
 * 角色图片、识别/校正/AI建议分开保存、多维标签、复习事件和争议状态。
 * 全部写入现有 StudyPlanVersion 辅助记录，随现有 ZIP 备份/恢复一起走，不新建数据库表。
 */

/** 原题图、自己的作答图、参考答案/订正图分开保存，一个 id 只承担一个角色。 */
object ImageRoles {
    const val ORIGINAL = "original"
    const val ANSWER = "answer"
    const val CORRECTION = "correction"
    val all = setOf(ORIGINAL, ANSWER, CORRECTION)
    fun label(role: String) = when (role) {
        ORIGINAL -> "原题"
        ANSWER -> "参考答案"
        CORRECTION -> "订正"
        else -> "附件"
    }
}

data class ImageRole(val imageId: String, val role: String)

/** 题目争议：可暂停随机抽取与掌握判断，但不删除记录、不算已会。 */
data class WrongDispute(
    val target: String,
    val reason: String,
    val at: Long = System.currentTimeMillis(),
    val open: Boolean = true,
    val resolution: String = "",
    val resolvedAt: Long = 0
)

/**
 * 一条错题的扩展事实。
 *
 * statement 是用户校正后的题干；originalRecognition 保留第一次识别/输入，两者都不覆盖。
 * aiIssue/aiBasis 是 AI 指出的问题与依据；aiHint/aiSteps/aiAnswer 是用户主动展开后才显示的层次。
 * baseDifficulty 是题目本身难度，personalDifficulty 是本人这次做起来的难度，两者不能混。
 */
data class WrongMeta(
    val wrongId: String,
    val taskId: String,
    val nodeId: String,
    val originalRecognition: String = "",
    val statement: String = "",
    val tags: List<ImageRole> = emptyList(),
    val baseDifficulty: Int = 0,
    val personalDifficulty: Int = 0,
    val errorTypes: List<String> = emptyList(),
    val method: String = "",
    val sourceType: String = "",
    val sourceBook: String = "",
    val sourceEdition: String = "",
    val sourceLocator: String = "",
    val aiIssue: String = "",
    val aiBasis: String = "",
    val aiNeeds: List<String> = emptyList(),
    val aiHint: String = "",
    val aiSteps: String = "",
    val aiAnswer: String = "",
    /**
     * 2026-11-02（A08 复核）：**用户自己写的订正**，与 AI 的答案、与题面快照三者分开保存。
     * 小测错题的 `WrongQuestion.solution` 存的是 yanxu-wrong-v1 快照（题干、选项、正确答案、
     * 解析、历次作答），直接覆盖会把它销毁 —— 打印不再展开选项、重做退化成自评。
     */
    val userAnswer: String = "",
    val aiUnclear: List<String> = emptyList(),
    /** R05：AI 的多维分类建议全部保留，和用户确认后的实际标签分开存放。 */
    val aiSuggestedErrorTypes: List<String> = emptyList(),
    val aiSuggestedBaseDifficulty: Int = 0,
    val aiSuggestedPersonalDifficulty: Int = 0,
    val aiSuggestedMethod: String = "",
    val aiSuggestedKnowledgeIds: List<String> = emptyList(),
    val aiConfidence: Double = 0.0,
    val aiSuggestedAt: Long = 0,
    val aiSuggestionState: String = "",
    val aiRevision: Int = 0,
    val duplicateOf: String = "",
    /** C21：这道题在原图里的归一化裁剪区域，空表示整张图。 */
    val crop: String = "",
    /** F04：由 C13 纸书结果转入时的批次与题号，用于幂等和回访。 */
    val paperBatchId: String = "",
    val paperNumber: Int = 0,
    /** C21：同一页/同一组材料的多道题共用组号；空表示独立题。 */
    val sharedGroup: String = "",
    /** C21：这组题共用的材料、跨页说明或题号范围；只作人工记录。 */
    val sharedMaterial: String = "",
    val disputed: WrongDispute? = null,
    val disputeHistory: List<WrongDispute> = emptyList(),
    val archived: Boolean = false,
    val archivedAt: Long = 0,
    val archiveSource: String = "",
    /** 用户撤回自动归档后，之前的连续记录不再用于再次自动归档；历史仍保留。 */
    val ruleResetAt: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun roles(role: String) = tags.filter { it.role == role }.map { it.imageId }
    val pausedForDispute get() = disputed?.open == true
    val dueForReview get() = !archived && !pausedForDispute
}

/**
 * 一次复习/作答事件。effective 由规则计算，不由写入方随手填。
 * attemptKey 用于去重：同一次小测/同一轮复习重复提交不能刷连续次数。
 */
data class WrongEvent(
    val id: String,
    val wrongId: String,
    val at: Long,
    val date: String,
    val kind: String,
    val correct: Boolean,
    val usedHint: Boolean = false,
    val sawAnswer: Boolean = false,
    val guessed: Boolean = false,
    val independence: Int = 2,
    val source: String = "objective",
    val attemptKey: String = "",
    val note: String = ""
) {
    companion object {
        const val ATTEMPT = "attempt"
        const val SELF_ATTEMPT = "self_attempt"
        const val HINT = "hint"
        const val SHOW_ANSWER = "show_answer"
        const val GUESS = "guess"
        const val ARCHIVE = "archive"
        const val RESTORE = "restore"
        const val DISPUTE = "dispute"
    }
}

/**
 * 自动归档规则。默认关闭，参数只是建议值；只有用户明确确认后才生效，
 * 不把清单里的“3 次、不同日期”当成已经批准的算法静默采用。
 */
data class WrongRuleSettings(
    val autoArchive: Boolean = false,
    val consecutive: Int = 3,
    val distinctDays: Boolean = true,
    val allowSelfReport: Boolean = false,
    val resetOnHint: Boolean = true,
    val confirmedAt: Long = 0
) {
    val active get() = autoArchive && confirmedAt > 0
    val summary get() =
        "连续 $consecutive 次有效答对" + (if (distinctDays) "、且来自不同日期" else "") +
            (if (allowSelfReport) "；纸书自评可计入" else "；纸书自评不计入")
}

/** AI 分析请求的本地状态。请求和题目版本绑定，旧响应不能覆盖新内容。 */
data class AiRequestState(
    val wrongId: String,
    val requestId: String = "",
    val revision: Int = 0,
    val fingerprint: String = "",
    val status: String = "idle",
    val errorKind: String = "",
    val errorMessage: String = "",
    val usageIn: Long = 0,
    val usageOut: Long = 0,
    val model: String = "",
    val startedAt: Long = 0,
    val finishedAt: Long = 0
) {
    companion object {
        const val IDLE = "idle"
        const val RUNNING = "running"
        const val DONE = "done"
        const val FAILED = "failed"
        const val UNKNOWN = "unknown"
        const val CANCELLED = "cancelled"
    }
}

/** C44：个人识别纠错词典。只替换明确的整词/整句，不碰数字和公式符号。 */
data class CorrectionEntry(
    val id: String,
    val wrong: String,
    val right: String,
    val kind: String = "term",
    val count: Int = 1,
    val createdAt: Long = System.currentTimeMillis()
)

/** C38：拍摄质量检查结果。只提示明显风险，不承诺全检出，也不强制重拍。 */
data class PhotoQuality(
    val width: Int,
    val height: Int,
    val sharpness: Double,
    val brightness: Double,
    val contrast: Double,
    val edgeRisk: Boolean,
    val issues: List<String>,
    val level: String
)

fun StudySnapshot.wrongMeta(wrongId: String): WrongMeta? = record("wrong-meta:$wrongId")

fun StudySnapshot.wrongMetaList(): List<WrongMeta> =
    wrong.mapNotNull { wrongMeta(it.id) }

fun StudySnapshot.wrongEvents(wrongId: String): List<WrongEvent> =
    record<List<WrongEvent>>("wrong-events:$wrongId").orEmpty().sortedBy { it.at }

fun StudySnapshot.wrongRule(): WrongRuleSettings =
    record<WrongRuleSettings>("wrong-rule") ?: WrongRuleSettings()

fun StudySnapshot.aiRequest(wrongId: String): AiRequestState? = record("wrong-ai:$wrongId")

fun StudySnapshot.corrections(): List<CorrectionEntry> =
    record<List<CorrectionEntry>>("correction-dictionary").orEmpty()

fun StudySnapshot.archivedWrongIds(): Set<String> =
    wrong.filter { it.resolved }.map { it.id }.toSet() +
        wrongMetaList().filter { it.archived }.map { it.wrongId }.toSet()
