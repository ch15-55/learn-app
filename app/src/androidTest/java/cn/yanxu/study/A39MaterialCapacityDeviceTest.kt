package cn.yanxu.study

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * 2026-11-02 第三轮（A39）：资料容量契约的**房间级**证据。
 *
 * JVM 规则层（`A39CapacityContractTest`）只钉住字节数字与额度关系；
 * 这里补必须触达真实数据库与真实备份的部分：
 *
 * 1. **超大旧聚合行的启动期迁移**：旧行拆成每份一行，正文逐字节一致，旧行最后才删；
 * 2. **中断重试**：迁移中断留下的"新行已写、旧整段仍在"必须能重跑，
 *    而且**同 id 时分行优先**（不能拿旧内容盖掉新行）；
 * 3. **导出 / 预览 / 恢复**：资料随 data.json 完整往返，正文不被截断；
 * 4. **字节上限在真实保存路径上生效**：超过总额度时明确拒绝，不截断、不丢已有资料。
 */
@RunWith(AndroidJUnit4::class)
class A39MaterialCapacityDeviceTest {
    private lateinit var app: YanXuApp
    private lateinit var repo: Repository
    private lateinit var backups: BackupManager
    private lateinit var dir: File

    @Before fun setup() = runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        app = ApplicationProvider.getApplicationContext()
        repo = app.repository
        backups = BackupManager(repo)
        repo.initialize(false)
        dir = File(app.cacheDir, "a39-${UUID.randomUUID()}").apply { mkdirs() }
    }

    @After fun teardown() {
        if (::dir.isInitialized) dir.deleteRecursively()
    }

    /** 直接写一条旧聚合行（正文大到整行读不动）。 */
    private suspend fun writeLegacyAggregate(items: List<TextMaterial>) {
        repo.dao.putVersions(listOf(StudyPlanVersion(
            LEGACY_TEXT_MATERIALS, System.currentTimeMillis(), 1, repo.gson.toJson(items)
        )))
    }

    /** 清掉上一条用例留下的资料行：同一个数据库里各用例共用，残留会污染计数。 */
    private suspend fun clearMaterials() {
        repo.dao.versions().filter { it.id == LEGACY_TEXT_MATERIALS || it.id.startsWith(TEXT_MATERIAL_PREFIX) }
            .forEach { repo.dao.deleteVersion(it.id) }
    }

    @Test fun oversizedLegacyRowIsMigratedAtStartupWithoutLosingAnyBody() = runBlocking(Dispatchers.IO) {
        // 三份各 15 万汉字的正文：旧聚合行 45 万字符 > LEGACY_ROW_CHARS(30 万)。
        clearMaterials()
        val items = List(3) { i ->
            TextMaterial("legacy-$i", "旧资料 $i", "汉".repeat(150_000) + "-第${i}份结尾")
        }
        writeLegacyAggregate(items)
        assertTrue(
            "旧聚合行必须真的超过迁移阈值",
            repo.dao.versionById(LEGACY_TEXT_MATERIALS)!!.description.length > TextMaterialLimits.LEGACY_ROW_CHARS
        )
        // 启动期迁移就在 initialize 里。
        repo.initialize(false)
        val s = repo.snapshot()
        assertNull("迁移完成后旧聚合行必须删掉", s.versions.firstOrNull { it.id == LEGACY_TEXT_MATERIALS })
        items.forEach { item ->
            val row = s.versions.firstOrNull { it.id == "$TEXT_MATERIAL_PREFIX${item.id}" }
            assertNotNull("迁移后必须有一份一行：${item.id}", row)
            val back = s.record<TextMaterial>(row!!.id)!!
            assertEquals("正文必须逐字节一致：${item.id}", item.text, back.text)
            assertEquals("名称必须一致：${item.id}", item.name, back.name)
        }
        assertEquals("迁移后资料份数必须一件不少", 3, s.textMaterials().size)
        println("A39_DEVICE_MIGRATE items=${s.textMaterials().size} bytes=${s.textMaterialBytes()}")
    }

    @Test fun interruptedMigrationIsRetryableAndPerItemRowWinsOverTheLegacyRow() = runBlocking(Dispatchers.IO) {
        clearMaterials()
        val legacy = TextMaterial("same-id", "旧内容", "旧聚合行里的正文".repeat(40_000))
        val newer = TextMaterial("same-id", "新内容", "分行里更新的正文".repeat(40_000))
        // 模拟"迁移写到一半被打断"：新行已写，旧整段仍在。
        writeLegacyAggregate(listOf(legacy))
        repo.dao.putVersions(listOf(StudyPlanVersion(
            "$TEXT_MATERIAL_PREFIX${newer.id}", System.currentTimeMillis(), 1, repo.gson.toJson(newer)
        )))
        assertTrue(
            "旧聚合行必须仍然超过迁移阈值",
            repo.dao.versionById(LEGACY_TEXT_MATERIALS)!!.description.length > TextMaterialLimits.LEGACY_ROW_CHARS
        )
        repo.initialize(false)
        val s = repo.snapshot()
        assertNull("重跑后旧聚合行必须删掉", s.versions.firstOrNull { it.id == LEGACY_TEXT_MATERIALS })
        val back = s.textMaterials().single { it.id == "same-id" }
        assertEquals("同 id 时分行优先：不能拿旧聚合内容盖掉新行", newer.text, back.text)
        assertEquals("名称也取分行那份", newer.name, back.name)
        println("A39_DEVICE_RETRY items=${s.textMaterials().size}")
    }

    @Test fun materialsSurviveExportPreviewAndRestore() = runBlocking(Dispatchers.IO) {
        clearMaterials()
        val items = listOf(
            TextMaterial("rt-1", "中文资料", "第一份：极限与导数".repeat(5_000)),
            TextMaterial("rt-2", "转义资料", "带\"引号\"与\\反斜杠\n以及换行".repeat(5_000)),
            TextMaterial("rt-3", "长正文", "汉".repeat(100_000))
        )
        items.forEach { repo.dao.putVersions(listOf(StudyPlanVersion(
            "$TEXT_MATERIAL_PREFIX${it.id}", System.currentTimeMillis(), 1, repo.gson.toJson(it)
        ))) }
        val before = repo.snapshot().textMaterials().associateBy { it.id }
        assertEquals("三份资料都要在", 3, before.size)

        val archive = File(dir, "materials.zip")
        backups.export(Uri.fromFile(archive), false)
        val preview = backups.preview(Uri.fromFile(archive))
        assertNotNull("预览必须读出备份内容", preview.bundle.data)
        backups.restore(preview)

        val after = repo.snapshot().textMaterials().associateBy { it.id }
        assertEquals("恢复后资料份数必须一致", before.size, after.size)
        before.forEach { (id, material) ->
            val back = after[id]
            assertNotNull("恢复后资料必须还在：$id", back)
            assertEquals("正文不能被截断：$id", material.text, back!!.text)
            assertEquals("名称不能变：$id", material.name, back.name)
        }
        println("A39_DEVICE_ROUNDTRIP items=${after.size} bytes=${repo.snapshot().textMaterialBytes()}")
    }

    @Test fun totalByteBudgetIsEnforcedOnTheRealSavePath() = runBlocking(Dispatchers.IO) {
        clearMaterials()
        // 直接写满额度的行（每行都小于 CursorWindow，合计超过 16MiB）。
        val big = "汉".repeat(600_000)
        val rows = (0 until 10).map { i ->
            StudyPlanVersion("$TEXT_MATERIAL_PREFIX" + "bulk-$i", System.currentTimeMillis(), 1,
                repo.gson.toJson(TextMaterial("bulk-$i", "批量 $i", big)))
        }
        repo.dao.putVersions(rows)
        val bytes = repo.snapshot().textMaterialBytes()
        assertTrue("批量资料必须真的超过总额度：$bytes", bytes > TextMaterialLimits.MAX_TOTAL_BYTES)
        val failure = runCatching { repo.saveTextMaterial("再加一份", "再存一点点内容") }
        assertTrue("超过总额度时必须明确拒绝，不能静默保存", failure.isFailure)
        val message = failure.exceptionOrNull()?.message.orEmpty()
        assertTrue("拒绝原因要说明是总量上限：$message", message.contains("总量"))
        // 已有资料必须一件不少、一字不改。
        val after = repo.snapshot().textMaterials()
        assertEquals("被拒绝时已有资料不能少：${after.size}", 10, after.size)
        assertEquals("已有资料正文不能变", big, after.first { it.id == "bulk-0" }.text)
        println("A39_DEVICE_BUDGET bytes=$bytes limit=${TextMaterialLimits.MAX_TOTAL_BYTES}")
    }
}
