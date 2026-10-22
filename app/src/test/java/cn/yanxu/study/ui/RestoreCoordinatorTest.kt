package cn.yanxu.study.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 恢复预览的所有权。顺序靠 CompletableDeferred，不靠 sleep。
 * 这里跑的是页面实际使用的 [RestoreCoordinator]。没有启动模拟器，也没有调用 BackupManager。
 */
class RestoreCoordinatorTest {
    private data class Stage(val name: String, val path: String)

    @Test fun lateLargePreviewCannotReplaceTheNewerSmallOne() = runBlocking {
        val discarded = mutableListOf<Stage>()
        val coordinator = RestoreCoordinator<Stage> { discarded += it }
        val gateA = CompletableDeferred<Unit>()
        val startedA = CompletableDeferred<Unit>()
        lateinit var large: Stage
        val first = launch {
            coordinator.select {
                startedA.complete(Unit)
                gateA.await()
                Stage("A-large", "restore-same").also { large = it }
            }
        }
        startedA.await()
        assertEquals(RestoreCoordinator.Phase.LOADING, coordinator.phase.value)
        val gateB = CompletableDeferred<Unit>()
        val startedB = CompletableDeferred<Unit>()
        lateinit var small: Stage
        val second = launch {
            coordinator.select {
                startedB.complete(Unit)
                gateB.await()
                Stage("B-small", "restore-same").also { small = it }
            }
        }
        startedB.await()
        gateB.complete(Unit)
        second.join()
        assertSame(small, coordinator.preview.value)
        assertEquals(RestoreCoordinator.Phase.READY, coordinator.phase.value)
        gateA.complete(Unit)
        first.join()
        assertSame(small, coordinator.preview.value)
        assertEquals("restore-same", large.path)
        assertEquals(large.path, small.path)
        assertTrue(large !== small)
        assertEquals(listOf(large), discarded)
        assertTrue(discarded.none { it === small })
    }

    @Test fun cancelledPreviewArrivesLateAndDoesNotReopen() = runBlocking {
        val discarded = mutableListOf<Stage>()
        val coordinator = RestoreCoordinator<Stage> { discarded += it }
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        lateinit var late: Stage
        val job = launch {
            coordinator.select {
                started.complete(Unit)
                gate.await()
                Stage("A", "restore-a").also { late = it }
            }
        }
        started.await()
        val decision = coordinator.cancel()
        assertTrue(decision is RestoreCoordinator.Cancel.Closed<*>)
        assertEquals(RestoreCoordinator.Phase.IDLE, coordinator.phase.value)
        gate.complete(Unit)
        job.join()
        assertNull(coordinator.preview.value)
        assertEquals(RestoreCoordinator.Phase.IDLE, coordinator.phase.value)
        assertEquals(listOf(late), discarded)
        coordinator.select { Stage("C", "restore-c") }
        assertEquals("C", coordinator.preview.value?.name)
        assertTrue(discarded.none { it.name == "C" })
    }

    @Test fun restoreInProgressRejectsCancelAndDropsOnlyTheOtherPreview() = runBlocking {
        val discarded = mutableListOf<String>()
        val coordinator = RestoreCoordinator<Stage> { discarded += it.name }
        val claimed = Stage("A", "restore-a")
        coordinator.select { claimed }
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var runs = 0
        val restoring = launch {
            val outcome = coordinator.confirm {
                runs += 1
                entered.complete(Unit)
                release.await()
            }
            assertTrue(outcome is RestoreCoordinator.Confirm.Done<*>)
        }
        entered.await()
        assertEquals(RestoreCoordinator.Phase.RESTORING, coordinator.phase.value)
        assertSame(claimed, coordinator.preview.value)
        val blocked = coordinator.cancel()
        assertTrue(blocked is RestoreCoordinator.Cancel.Blocked<*>)
        assertEquals("恢复还在进行，不能取消。完成后才能重新选择。", (blocked as RestoreCoordinator.Cancel.Blocked<*>).message)
        assertTrue(discarded.isEmpty())
        val startedB = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        val other = launch {
            coordinator.select {
                startedB.complete(Unit)
                gateB.await()
                Stage("B", "restore-a")
            }
        }
        startedB.await()
        gateB.complete(Unit)
        other.join()
        assertSame(claimed, coordinator.preview.value)
        assertEquals(listOf("B"), discarded)
        val again = coordinator.confirm { runs += 1 }
        assertTrue(again is RestoreCoordinator.Confirm.Ignored<*>)
        assertEquals(1, runs)
        release.complete(Unit)
        restoring.join()
        assertEquals(1, runs)
        assertEquals(listOf("B", "A"), discarded)
        assertNull(coordinator.preview.value)
        assertEquals(RestoreCoordinator.Phase.IDLE, coordinator.phase.value)
    }

    @Test fun secondConfirmDuringRestoreDoesNotStartAnotherRestore() = runBlocking {
        val discarded = mutableListOf<String>()
        val coordinator = RestoreCoordinator<Stage> { discarded += it.name }
        val claimed = Stage("A", "restore-a")
        coordinator.select { claimed }
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var runs = 0
        val first = launch {
            coordinator.confirm {
                runs += 1
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        coordinator.abandonUnclaimed()
        assertTrue(discarded.isEmpty())
        assertSame(claimed, coordinator.preview.value)
        val rotated = launch { coordinator.confirm { runs += 1 } }
        rotated.join()
        assertEquals(1, runs)
        assertEquals(RestoreCoordinator.Phase.RESTORING, coordinator.phase.value)
        release.complete(Unit)
        first.join()
        assertEquals(1, runs)
        assertEquals(listOf("A"), discarded)
        val after = coordinator.confirm { runs += 1 }
        assertTrue(after is RestoreCoordinator.Confirm.Ignored<*>)
        assertEquals(1, runs)
    }

    @Test fun failedRestoreReleasesTheClaimAndAllowsAnotherSelection() = runBlocking {
        val discarded = mutableListOf<String>()
        val coordinator = RestoreCoordinator<Stage> { discarded += it.name }
        coordinator.select { Stage("A", "restore-a") }
        var archive = "original"
        val failed = coordinator.confirm { throw java.io.IOException("disk") }
        assertTrue(failed is RestoreCoordinator.Confirm.Failed<*>)
        assertEquals("disk", (failed as RestoreCoordinator.Confirm.Failed<*>).error.message)
        assertEquals("original", archive)
        assertEquals(listOf("A"), discarded)
        assertEquals(RestoreCoordinator.Phase.IDLE, coordinator.phase.value)
        coordinator.select { Stage("C", "restore-c") }
        val ok = coordinator.confirm { archive = "from-c" }
        assertTrue(ok is RestoreCoordinator.Confirm.Done<*>)
        assertEquals("from-c", archive)
        assertEquals(listOf("A", "C"), discarded)
    }

    @Test fun cancellingTheReadDropsAnUnclaimedStageAndLeavesIdle() = runBlocking {
        val discarded = mutableListOf<Stage>()
        val coordinator = RestoreCoordinator<Stage> { discarded += it }
        val started = CompletableDeferred<Unit>()
        val stillAllocated = mutableListOf<Stage>()
        val job = launch {
            coordinator.select {
                val stage = Stage("temp", "restore-temp")
                stillAllocated += stage
                try {
                    started.complete(Unit)
                    awaitCancellation()
                    stage
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // BackupManager.preview 的 catch 会删掉自己的目录。这里只模拟那个清理，不调用 BackupManager。
                    stillAllocated.remove(stage)
                    throw e
                }
            }
        }
        started.await()
        assertEquals(RestoreCoordinator.Phase.LOADING, coordinator.phase.value)
        job.cancel()
        job.join()
        assertEquals(RestoreCoordinator.Phase.IDLE, coordinator.phase.value)
        assertNull(coordinator.preview.value)
        assertTrue(discarded.isEmpty())
        assertTrue(stillAllocated.isEmpty())
    }

    @Test fun dismissOfAReadyPreviewHandsTheStageToTheCallerOnce() = runBlocking {
        val callback = mutableListOf<String>()
        val coordinator = RestoreCoordinator<Stage> { callback += it.name }
        val ready = Stage("A", "restore-a")
        coordinator.select { ready }
        val decision = coordinator.cancel()
        assertTrue(decision is RestoreCoordinator.Cancel.Drop<*>)
        assertTrue(callback.isEmpty())
        assertNull(coordinator.preview.value)
        val handed = (decision as RestoreCoordinator.Cancel.Drop<Stage>).preview
        assertSame(ready, handed)
        callback += handed.name
        assertEquals(listOf("A"), callback)
    }
}
