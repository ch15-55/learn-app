package cn.yanxu.study.data

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

/**
 * 2026-11-02 第三轮（A39）：文字/OCR 资料的**容量契约**。
 *
 * 这一组只做可复算的规则与实测数字：
 * - 资料正文全部进备份的 `data.json`，所以"允许保存多少资料"必须与
 *   `data.json` 的 32MiB 单项上限**自洽**；
 * - 单份资料一行，行必须能被 SQLite 整行读动（CursorWindow 2MiB）；
 * - 字符上限内的**任何**合法样本都必须放得下字节上限（不能靠挑样本规避）。
 *
 * 房间级证据（启动迁移、中断重试、同 id 优先级、导出预览恢复）在设备用例里，
 * 见 `A39MaterialCapacityDeviceTest`。
 */
class A39CapacityContractTest {
    private val gson = Gson()

    private fun bytes(value: Any): Int = gson.toJson(value).toByteArray(Charsets.UTF_8).size

    private fun material(text: String) = TextMaterial("id", "名称", text)

    /**
     * 2026-11-02 实测（Gson 默认 html-safe 转义）：把各类型正文的**真实字节数**钉住。
     *
     * 这张表是后面所有容量判据的基准：字节上限按最坏的一行取值，
     * 而不是照搬聊天的 512KB 护栏（资料的正文上限是 20 万字，聊天是 1.2 万字）。
     */
    @Test fun control_measuredBytesOfEveryTextShapeArePinned() {
        assertEquals("纯 ASCII 20 万字符", 200_105, bytes(material("a".repeat(200_000))))
        assertEquals("中文 20 万字符", 600_105, bytes(material("汉".repeat(200_000))))
        assertEquals("引号与反斜杠 20 万字符", 400_105, bytes(material("\"\\".repeat(100_000))))
        assertEquals("换行与制表 20 万字符", 400_105, bytes(material("\n\t".repeat(100_000))))
        assertEquals("emoji 10 万个（20 万 UTF-16 码元）", 400_105, bytes(material("\uD83D\uDE00".repeat(100_000))))
        // 最坏的一类：控制字符与 <>&=' 都被转义成 6 字节的 \u00XX。
        assertEquals("控制字符 20 万字符", 1_200_105, bytes(material("\u0001".repeat(200_000))))
        assertEquals("HTML 敏感字符 20 万字符", 1_200_105, bytes(material("<>&='".repeat(40_000))))
    }

    /** 字符上限内的任何合法样本都必须放得下单份字节上限。 */
    @Test fun regression_everyLegalCharSampleFitsTheRecordByteLimit() {
        val samples = mapOf(
            "ASCII" to "a".repeat(TextMaterialLimits.MAX_TEXT_CHARS),
            "中文" to "汉".repeat(TextMaterialLimits.MAX_TEXT_CHARS),
            "引号反斜杠" to "\"\\".repeat(TextMaterialLimits.MAX_TEXT_CHARS / 2),
            "换行制表" to "\n\t".repeat(TextMaterialLimits.MAX_TEXT_CHARS / 2),
            "控制字符" to "\u0001".repeat(TextMaterialLimits.MAX_TEXT_CHARS),
            "HTML敏感" to "<>&='".repeat(TextMaterialLimits.MAX_TEXT_CHARS / 5),
            "emoji" to "\uD83D\uDE00".repeat(TextMaterialLimits.MAX_TEXT_CHARS / 2)
        )
        samples.forEach { (label, text) ->
            assertTrue("$label 样本长度应在字符上限内", text.length <= TextMaterialLimits.MAX_TEXT_CHARS)
            val row = bytes(material(text))
            assertTrue(
                "$label 合法样本不应超出单份字节上限：$row > ${TextMaterialLimits.MAX_RECORD_BYTES}",
                row <= TextMaterialLimits.MAX_RECORD_BYTES
            )
        }
    }

    /**
     * 单份上限必须远小于 SQLite 的 CursorWindow（2MiB）：整行读得动，
     * 才轮得到"启动期迁移"这条路径（读不动时连迁移代码都跑不到）。
     */
    @Test fun control_recordLimitStaysBelowTheCursorWindow() {
        assertTrue(
            "单份上限必须小于 CursorWindow 的 2MiB",
            TextMaterialLimits.MAX_RECORD_BYTES < 2 * 1024 * 1024
        )
        assertTrue(
            "单份上限必须大于实测最坏样本",
            TextMaterialLimits.MAX_RECORD_BYTES > 1_200_105
        )
    }

    /**
     * **允许保存的资料总量必须与备份上限自洽**。
     *
     * 资料正文全部进 `data.json`，而 `data.json` 的单项上限是 32MiB；
     * 所以资料额度必须留得下其它元数据的空间。
     */
    @Test fun regression_allowedMaterialTotalFitsTheBackupMetadataLimit() {
        assertTrue(
            "资料总量上限必须小于 data.json 的上限，否则合法档案备份不出去",
            TextMaterialLimits.MAX_TOTAL_BYTES < BackupLimits.MAX_METADATA_BYTES
        )
        // 留一半给任务、聊天、错题、课表等其它元数据。
        assertTrue(
            "资料额度应当不超过 data.json 上限的一半",
            TextMaterialLimits.MAX_TOTAL_BYTES * 2 <= BackupLimits.MAX_METADATA_BYTES
        )
        // 改前的口径：只按"份数 × 单份上限"推算，最坏会超过 data.json 与备份总量上限。
        val worstByCountOnly = TextMaterialLimits.MAX_MATERIALS.toLong() * TextMaterialLimits.MAX_RECORD_BYTES
        assertTrue(
            "只按份数推算的最坏总量必须超过 data.json 上限 —— 这正是总量额度必须存在的原因",
            worstByCountOnly > BackupLimits.MAX_METADATA_BYTES
        )
        // 有了总量额度，合法档案的资料贡献恒定在 16MiB 以内。
        assertTrue(
            "合法档案的资料贡献必须在 16MiB 以内",
            TextMaterialLimits.MAX_TOTAL_BYTES <= 16L * 1024 * 1024
        )
    }

    /**
     * 合法档案整体（含最坏样本）必须放得进备份的**总量**上限：
     * 资料 16MiB + 元数据 32MiB + 附件，仍在 512MiB 合同之内。
     */
    @Test fun control_legalArchiveStaysInsideTheBackupTotalContract() {
        val legalWorst = TextMaterialLimits.MAX_TOTAL_BYTES + 4 * BackupLimits.MAX_METADATA_BYTES
        assertTrue(
            "合法档案必须放得进 512MiB 的备份总量合同：$legalWorst",
            legalWorst <= BackupLimits.MAX_TOTAL_BYTES
        )
    }

    /** 资料字节统计量的是**落库那一行的真实大小**，不是按字符数估。 */
    @Test fun control_textMaterialBytesCountsStoredRows() {
        val one = material("汉".repeat(1000))
        val two = material("a".repeat(1000))
        val s = StudySnapshot(
            versions = listOf(
                StudyPlanVersion("$TEXT_MATERIAL_PREFIX${one.id}", 0, 1, gson.toJson(one)),
                StudyPlanVersion("$TEXT_MATERIAL_PREFIX${two.id}", 0, 1, gson.toJson(two)),
                StudyPlanVersion("unrelated-record", 0, 1, "{}")
            )
        )
        val expected = bytes(one).toLong() + bytes(two).toLong()
        assertEquals("只统计资料行，不统计无关记录", expected, s.textMaterialBytes())
        // 旧聚合行也算进去：迁移前它与分行同时存在，data.json 里两份都要占地方。
        val legacy = StudySnapshot(
            versions = listOf(StudyPlanVersion(LEGACY_TEXT_MATERIALS, 0, 1, gson.toJson(listOf(one, two))))
        )
        assertEquals(
            "旧聚合行按落库大小计入",
            gson.toJson(listOf(one, two)).toByteArray(Charsets.UTF_8).size.toLong(),
            legacy.textMaterialBytes()
        )
        assertEquals("没有资料时是 0", 0L, StudySnapshot().textMaterialBytes())
    }

    /** 份数上限与字符上限保持不变 —— 这一轮只补字节口径，不改用户可见的额度。 */
    @Test fun control_userVisibleLimitsAreUnchanged() {
        assertEquals(500, TextMaterialLimits.MAX_MATERIALS)
        assertEquals(200_000, TextMaterialLimits.MAX_TEXT_CHARS)
    }
}
