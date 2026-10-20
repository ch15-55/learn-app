package cn.yanxu.study.data

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

/**
 * W05：保存筛选的多维扩展与旧格式兼容。
 *
 * 关键风险：Gson 反序列化旧记录时新字段会缺失，若没有安全默认值就会再引入一次
 * "旧记录 null 迁移故障"（参见 2.0.8 的 AiActionRecord 迁移 NPE）。这里用真实
 * 旧格式 JSON 验证：能读、能用、不丢原数据。
 */
class SavedReviewFilterCompatTest {

    private val gson = Gson()

    /** 2.0.x 之前的旧格式：只有 subject / status / errorType 三个字段。 */
    private val legacyJson = """
        {"id":"f1","name":"计组概念不清","subject":"cs","status":"unresolved","errorType":"概念不清","createdAt":1700000000000}
    """.trimIndent()

    /** 旧格式里 subject="all" / errorType="all" 的"不限"记录。 */
    private val legacyAllJson = """
        {"id":"f2","name":"全部错题","subject":"all","status":"due","errorType":"all","createdAt":1700000000001}
    """.trimIndent()

    @Test fun `legacy record still loads and normalizes to usable dimensions`() {
        val row = gson.fromJson(legacyJson, SavedReviewFilterWire::class.java).toFilter()
        assertEquals("f1", row.id)
        assertEquals("计组概念不清", row.name)
        val n = row.normalized()
        assertEquals(listOf("cs"), n.subjectIds)
        assertEquals(listOf("概念不清"), n.errorTypes)
        // 旧记录没有的维度必须为空集合，而不是 null。
        assertEquals(emptyList<String>(), n.nodeIds)
        assertEquals(emptyList<Int>(), n.personalDifficulty)
    }

    @Test fun `legacy all record means no restriction`() {
        val row = gson.fromJson(legacyAllJson, SavedReviewFilterWire::class.java).toFilter()
        val n = row.normalized()
        assertEquals(emptyList<String>(), n.subjectIds)
        assertEquals(emptyList<String>(), n.errorTypes)
    }

    /**
     * 关键反例：Gson 直接反序列化到非空类型的 data class 时**不会**跑 Kotlin 默认构造，
     * 缺失字段是 null。直接访问会 NPE——这正是 2.0.8 修过的旧日志迁移故障那一类。
     * 因此旧记录必须先走可空 DTO。
     */
    @Test fun `gson does not apply kotlin defaults so raw legacy parse would be null`() {
        val raw = gson.fromJson(legacyJson, SavedReviewFilter::class.java)
        val nodeIds = runCatching { raw.nodeIds }.getOrNull()
        assertNull("直接反序列化会得到 null 列表，证明必须走可空 DTO", nodeIds)
        // 走 DTO 就没有 null
        val safe = gson.fromJson(legacyJson, SavedReviewFilterWire::class.java).toFilter()
        assertNotNull(safe.nodeIds)
        assertEquals(emptyList<String>(), safe.nodeIds)
    }

    @Test fun `snapshot reader survives legacy json and malformed json`() {
        val legacy = StudyPlanVersion(
            "saved-review-filters", 1L, 1, """[{"id":"f1","name":"旧","subject":"cs","status":"due","errorType":"all"}]"""
        )
        val s = StudySnapshot(versions = listOf(legacy))
        val rows = s.savedReviewFilters()
        assertEquals(1, rows.size)
        assertEquals(listOf("cs"), rows.first().normalized().subjectIds)
        assertEquals(emptyList<String>(), rows.first().nodeIds)
        // 坏数据不能让页面打不开
        val broken = StudySnapshot(versions = listOf(StudyPlanVersion("saved-review-filters", 1L, 1, "not-json")))
        assertTrue(broken.savedReviewFilters().isEmpty())
    }

    @Test fun `new record keeps every dimension through a json round trip`() {
        val row = SavedReviewFilter(
            id = "f3", name = "Cache 节点中等难度",
            subject = "cs", subjectIds = listOf("cs"),
            status = "unresolved", errorType = "计算失误", errorTypes = listOf("计算失误", "方法不熟"),
            nodeIds = listOf("cs-118", "cs-119"), personalDifficulty = listOf(3, 4)
        ).normalized()
        val back = gson.fromJson(gson.toJson(row), SavedReviewFilter::class.java).normalized()
        assertEquals(listOf("cs"), back.subjectIds)
        assertEquals(listOf("计算失误", "方法不熟"), back.errorTypes)
        assertEquals(listOf("cs-118", "cs-119"), back.nodeIds)
        assertEquals(listOf(3, 4), back.personalDifficulty)
        assertEquals("unresolved", back.status)
    }

    @Test fun `new dimensions win over legacy single-value fields`() {
        // 若两套都存在，以列表为准，避免旧字段覆盖用户新选的范围。
        val row = SavedReviewFilter(
            id = "f4", name = "双写", subject = "math", subjectIds = listOf("cs", "math"),
            status = "all", errorType = "概念不清", errorTypes = listOf("方法不熟"),
            nodeIds = listOf("math-001"), personalDifficulty = listOf(2)
        ).normalized()
        assertEquals(listOf("cs", "math"), row.subjectIds)
        assertEquals(listOf("方法不熟"), row.errorTypes)
    }

    @Test fun `normalizing twice is stable`() {
        val row = SavedReviewFilter(
            id = "f5", name = "稳定", subject = "cs", status = "due", errorType = "审题偏差"
        )
        val once = row.normalized()
        val twice = once.normalized()
        assertEquals(once.subjectIds, twice.subjectIds)
        assertEquals(once.errorTypes, twice.errorTypes)
        assertEquals(once.nodeIds, twice.nodeIds)
        assertEquals(once.personalDifficulty, twice.personalDifficulty)
    }
}
