package cn.yanxu.study.engine

import cn.yanxu.study.data.*

/**
 * C24：考前复习篮子。只从已有错题里选一小组，不生成新任务卷、不默认追加每日必做。
 * 自动选择永远排除已会；用户主动勾选已会题时单独标注“仅回看”，不计入连续答对。
 */
data class ExamBasket(
    val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val nodeIds: List<String> = emptyList(),
    val errorTypes: List<String> = emptyList(),
    val minutes: Int = 15,
    val wrongIds: List<String> = emptyList(),
    val includeArchived: Boolean = false
)

data class BasketPlan(
    val items: List<WrongPoolItem>,
    val poolSize: Int,
    val archivedIncluded: Int,
    val minutes: Int,
    val note: String
)

fun StudySnapshot.examBaskets(): List<ExamBasket> =
    record<List<ExamBasket>>("exam-baskets").orEmpty().sortedByDescending { it.createdAt }

/**
 * 2026-11-02（A10）：篮子必须继承错题本当前宣称的完整范围。
 * 旧实现只接节点和错因，科目、个人难度和状态全部丢失，
 * 篮子可能包含当前列表范围外的题。
 * [extra] 带的是当前筛选里其余维度；节点和错因仍以对话框里可调整的选择为准。
 */
fun StudySnapshot.buildBasket(
    nodeIds: Set<String>,
    errorTypes: Set<String>,
    minutes: Int,
    includeArchived: Boolean = false,
    extra: WrongFilter = WrongFilter()
): BasketPlan {
    val inheritedStatus = if (extra.status in setOf("due", "new", "all")) extra.status else "unresolved"
    val filter = extra.copy(
        nodeIds = nodeIds,
        errorTypes = errorTypes,
        status = inheritedStatus
    )
    val open = wrongPool(filter, includeArchived = false)
    val archived = if (includeArchived) wrongPool(filter.copy(status = "archived"), includeArchived = true) else emptyList()
    val pool = (open + archived).distinctBy { it.wrong.id }
        .sortedWith(compareByDescending<WrongPoolItem> { it.meta.personalDifficulty }.thenBy { it.wrong.dueDate })
    val count = (minutes / 5).coerceIn(1, 12)
    val picked = pool.take(count)
    val note = when {
        pool.isEmpty() -> "这个范围里没有可用的未会错题；不会用范围外或已会题补足。"
        picked.size < count -> "按 $minutes 分钟需要 $count 题，当前只有 ${pool.size} 题，就复习这些，不跨筛选补题。"
        else -> "从 ${pool.size} 题中选 ${picked.size} 题；已会题只在明确勾选时回看。"
    } + if (archived.isNotEmpty()) " 已会题 ${archived.size} 题仅回看，不计入连续答对。" else ""
    return BasketPlan(picked, pool.size, picked.count { it.meta.archived || it.wrong.resolved }, minutes, note)
}

/**
 * 用户手动调整后保存的篮子。已会题保留“仅回看”标记，不因保存而变回未会。
 */
fun StudySnapshot.basketItems(basket: ExamBasket): List<WrongPoolItem> =
    basket.wrongIds.mapNotNull { id -> wrong.find { it.id == id }?.let { wrongItem(it) } }

fun StudySnapshot.basketOnlyArchived(basket: ExamBasket): List<WrongPoolItem> =
    basketItems(basket).filter { it.meta.archived || it.wrong.resolved }
