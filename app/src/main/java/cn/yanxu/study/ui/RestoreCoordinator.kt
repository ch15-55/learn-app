package cn.yanxu.study.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 恢复预览的唯一所有权。
 *
 * 代次区分每一次选择。迟到结果只丢掉自己的暂存，不能盖过后来的选择，也不能重新打开已经取消的确认。
 * 确认时把当前预览领成「恢复中」。恢复期间取消、返回和另一次预览都不能删这块暂存。
 */
class RestoreCoordinator<T>(private val discard: (T) -> Unit) {
    enum class Phase { IDLE, LOADING, READY, RESTORING }

    val preview = MutableStateFlow<T?>(null)
    val phase = MutableStateFlow(Phase.IDLE)
    private val mutex = Mutex()
    private var generation = 0L
    private var held: T? = null

    suspend fun select(load: suspend () -> T) {
        val (ticket, replaced) = mutex.withLock {
            generation += 1
            val ticket = generation
            val replaced = if (phase.value != Phase.RESTORING) {
                val previous = held
                held = null
                preview.value = null
                phase.value = Phase.LOADING
                previous
            } else null
            ticket to replaced
        }
        if (replaced != null) discard(replaced)
        val loaded = try {
            load()
        } catch (e: CancellationException) {
            mutex.withLock {
                if (generation == ticket && phase.value == Phase.LOADING) phase.value = Phase.IDLE
            }
            throw e
        } catch (e: Exception) {
            mutex.withLock {
                if (generation == ticket && phase.value == Phase.LOADING) phase.value = Phase.IDLE
            }
            throw e
        }
        var published = false
        try {
            val stale = mutex.withLock {
                val current = generation == ticket && phase.value == Phase.LOADING
                if (current) {
                    held = loaded
                    preview.value = loaded
                    phase.value = Phase.READY
                    published = true
                }
                !current
            }
            if (stale) discard(loaded)
        } catch (e: CancellationException) {
            if (!published) discard(loaded)
            throw e
        }
    }

    sealed class Cancel<T> {
        class Drop<T>(val preview: T) : Cancel<T>()
        class Blocked<T>(val message: String) : Cancel<T>()
        class Closed<T> : Cancel<T>()
    }

    suspend fun cancel(): Cancel<T> = mutex.withLock {
        when (phase.value) {
            Phase.RESTORING -> Cancel.Blocked("恢复还在进行，不能取消。完成后才能重新选择。")
            Phase.READY -> {
                val current = held
                held = null
                preview.value = null
                phase.value = Phase.IDLE
                generation += 1
                if (current != null) Cancel.Drop(current) else Cancel.Closed()
            }
            Phase.LOADING -> {
                phase.value = Phase.IDLE
                generation += 1
                Cancel.Closed()
            }
            Phase.IDLE -> Cancel.Closed()
        }
    }

    sealed class Confirm<T> {
        class Done<T> : Confirm<T>()
        class Failed<T>(val error: Exception) : Confirm<T>()
        class Ignored<T> : Confirm<T>()
    }

    /** 只有就绪的那一份能被领走。恢复中再次调用不会启动第二次恢复。 */
    suspend fun confirm(run: suspend (T) -> Unit): Confirm<T> {
        val claimed = mutex.withLock {
            if (phase.value != Phase.READY || held == null) return@withLock null
            phase.value = Phase.RESTORING
            held
        } ?: return Confirm.Ignored()
        var outcome: Confirm<T> = Confirm.Done()
        try {
            try {
                run(claimed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                outcome = Confirm.Failed(e)
            }
        } finally {
            // 运行体返回之后才放开这份暂存。按钮取消走 cancel()，不会进到这里。
            val drop = mutex.withLock {
                if (phase.value == Phase.RESTORING && held === claimed) {
                    held = null
                    preview.value = null
                    phase.value = Phase.IDLE
                    generation += 1
                    claimed
                } else null
            }
            if (drop != null) discard(drop)
        }
        return outcome
    }

    /** 页面销毁时只释放还没开始恢复的预览。正在恢复的暂存由恢复过程自己释放。 */
    fun abandonUnclaimed() {
        val drop = if (!mutex.tryLock()) null else try {
            if (phase.value != Phase.READY) null else {
                val current = held
                held = null
                preview.value = null
                phase.value = Phase.IDLE
                generation += 1
                current
            }
        } finally {
            mutex.unlock()
        }
        if (drop != null) discard(drop)
    }
}
