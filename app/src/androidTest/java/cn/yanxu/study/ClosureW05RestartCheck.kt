package cn.yanxu.study

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.SavedReviewFilter
import cn.yanxu.study.data.putRecord
import cn.yanxu.study.data.savedReviewFilters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * W05 的**进程重启**验证，分两个阶段跑，中间由外部真正 force-stop 并重新拉起。
 *
 * `ActivityScenario.recreate()` 只证明 Activity 重建，不等于进程重启；
 * 在同一次 instrumentation 里把自己杀掉再当通过也不作数。
 * 所以这里拆成两个用例，用 `-e phase=save` 与 `-e phase=verify` 分别执行，
 * 中间由外部真正重启进程。
 */
@RunWith(AndroidJUnit4::class)
class ClosureW05RestartCheck {
    private val app = ApplicationProvider.getApplicationContext<YanXuApp>()
    private val phase = InstrumentationRegistry.getArguments().getString("phase").orEmpty()

    @Test fun phaseOneSavesFilter() = runBlocking(Dispatchers.IO) {
        assumeTrue("只在 phase=save 阶段执行", phase == "save")
        val r = app.repository
        r.initialize(false)
        val filters = r.snapshot().savedReviewFilters().filter { it.id != "restart-1" } + SavedReviewFilter(
            id = "restart-1", name = "重启保留筛选", subject = "cs", status = "unresolved",
            errorType = "概念不清", createdAt = System.currentTimeMillis(),
            subjectIds = listOf("cs"), errorTypes = listOf("概念不清"),
            nodeIds = listOf("n7"), personalDifficulty = listOf(2)
        )
        r.putRecord("saved-review-filters", filters)
        val saved = r.snapshot().savedReviewFilters().first { it.id == "restart-1" }
        assertEquals("写入时节点条件应完整", listOf("n7"), saved.nodeIds)
        assertEquals("写入时难度条件应完整", listOf(2), saved.personalDifficulty)
    }

    @Test fun phaseTwoVerifiesAfterRealProcessRestart() = runBlocking(Dispatchers.IO) {
        assumeTrue("只在 phase=verify 阶段执行", phase == "verify")
        val r = app.repository
        val saved = r.snapshot().savedReviewFilters().firstOrNull { it.id == "restart-1" }
        assertNotNull("进程重启后筛选规则应仍在", saved)
        assertEquals("进程重启后节点条件仍在", listOf("n7"), saved!!.nodeIds)
        assertEquals("进程重启后难度条件仍在", listOf(2), saved.personalDifficulty)
        assertEquals("进程重启后科目条件仍在", listOf("cs"), saved.normalized().subjectIds)
        assertEquals("进程重启后错因条件仍在", listOf("概念不清"), saved.normalized().errorTypes)
    }
}
