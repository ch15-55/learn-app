package cn.yanxu.study.data

import androidx.room.withTransaction

/** C46：连续拍题草稿。图片已经逐张保存在本机；退出后按 draft 恢复分组。 */
data class QueuedPhoto(
    val imageId: String,
    val role: String = ImageRoles.ORIGINAL,
    val group: Int = 1,
    val taskId: String = ""
)

/** C46：同一任务内的一组图归档为一道错题。 */
data class CaptureGroup(val task: LearningTask, val roles: List<ImageRole>)

data class CaptureQueueDraft(
    val taskId: String = "",
    val photos: List<QueuedPhoto> = emptyList(),
    val note: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

suspend fun Repository.saveCaptureQueueDraft(draft: CaptureQueueDraft) {
    putRecord("capture-queue-draft", draft.copy(updatedAt = System.currentTimeMillis()))
}

suspend fun Repository.clearCaptureQueueDraft() {
    dao.deleteVersion("capture-queue-draft")
}

/**
 * C46：一组图归档成一道错题。每组至少一张原题图；不传题干时不编造文字，
 * 同组题共用 sharedGroup，方便之后回看，但不擅自合并成一道题。
 */
suspend fun Repository.addWrongGroups(
    task: LearningTask,
    groups: List<List<ImageRole>>,
    sourceType: String = "连续拍题",
    sourceBook: String = "",
    sharedMaterial: String = ""
): List<String> = addWrongQueueGroups(groups.map { CaptureGroup(task, it) }, sourceType, sharedMaterial)

/** C46：一次归档可跨章节；每组仍只归属一个任务，不擅自合并不同章节。 */
suspend fun Repository.addWrongQueueGroups(
    groups: List<CaptureGroup>,
    sourceType: String = "连续拍题",
    sharedMaterial: String = ""
): List<String> = db.withTransaction {
    require(groups.size in 1..20) { "一次最多归档 20 道题" }
    require(groups.all { it.roles.any { role -> role.role == ImageRoles.ORIGINAL } }) { "每道题至少要有一张原题图" }
    val batch = "queue:${java.util.UUID.randomUUID().toString().take(8)}"
    val ids = mutableListOf<String>()
    groups.forEach { group ->
        val result = addWrongFromCapture(
            task = group.task, statement = "", originalRecognition = "",
            imageRoles = group.roles, sourceType = sourceType,
            sourceBook = group.task.let { s -> snapshot().nodes.find { it.id == s.nodeId }?.resource.orEmpty().substringBefore('：') },
            sharedGroup = batch, sharedMaterial = sharedMaterial
        )
        ids += result.wrongId
    }
    ids
}
