package cn.yanxu.study.engine

import cn.yanxu.study.data.LearningSession
import java.time.Instant
import java.time.ZoneId

enum class TimerSwitch { Keep, Switch, Stop }

const val TIMER_KEEP_NOTICE = "没能切换到这项任务，当前计时继续"
const val TIMER_STOP_NOTICE = "这项任务不能开始计时"

/** 任务能不能计时。读失败不是“已结束”，不能据此把旧会话清掉。 */
enum class TimerTaskCheck { Runnable, Ended, Unchecked }

/**
 * 新请求是否可以替换正在运行的计时。
 * 旧会话仍有效时，无效的新任务必须留下旧会话，不能把它停掉。
 */
fun timerSwitch(requested: String?, existing: String?, requestedValid: Boolean, existingValid: Boolean): TimerSwitch {
    val replacing = requested != null && requested != existing
    if (!replacing) return if (existingValid && existing != null) TimerSwitch.Keep else TimerSwitch.Stop
    if (!requestedValid) return if (existingValid && existing != null) TimerSwitch.Keep else TimerSwitch.Stop
    return TimerSwitch.Switch
}

sealed class TimerIntake {
    /** 旧会话继续。不取消 ticker，不改会话号。 */
    data class Keep(val taskId: String, val notice: String?) : TimerIntake()
    /**
     * 停掉服务。只有没有旧会话、旧任务已经结束，或用户自己暂停才走这里。
     * [flushFirst] 为真时先把已经走完的时长写入，再清运行身份；不能把停掉之后的空白补进去。
     */
    data class Halt(val notice: String?, val flushFirst: Boolean) : TimerIntake()
    /** 开始或继续。[freshSession] 为真才换新的会话号，并且只能换一次。 */
    data class Begin(val taskId: String, val freshSession: Boolean) : TimerIntake()
}

/**
 * 先判定，再决定要不要停旧计时。服务必须先调用这个函数，再取消 ticker。
 * [existingCheck] 为 [TimerTaskCheck.Unchecked] 时旧会话仍然留下：这次没能证明它已经结束。
 */
fun timerIntake(
    actionStop: Boolean,
    requested: String?,
    existing: String?,
    requestedCheck: TimerTaskCheck,
    existingCheck: TimerTaskCheck,
): TimerIntake {
    if (actionStop) return TimerIntake.Halt(notice = null, flushFirst = existing != null)
    val existingValid = existing != null && existingCheck != TimerTaskCheck.Ended
    return when (timerSwitch(requested, existing, requestedCheck == TimerTaskCheck.Runnable, existingValid)) {
        TimerSwitch.Keep -> TimerIntake.Keep(
            existing!!,
            notice = if (requested != null && requested != existing) TIMER_KEEP_NOTICE else null,
        )
        TimerSwitch.Stop -> TimerIntake.Halt(
            notice = if (requested != null || existing != null) TIMER_STOP_NOTICE else null,
            flushFirst = existing != null && existingCheck == TimerTaskCheck.Ended,
        )
        TimerSwitch.Switch -> TimerIntake.Begin(requested!!, freshSession = true)
    }
}

data class TimerBook(
    val taskId: String?,
    val sessionId: String?,
    val elapsedSeconds: Long,
    val running: Boolean,
    val rows: List<LearningSession>,
    val switches: Int,
    val notice: String?,
)

/** 用真实的 [sessionSlices] 记一拍。同一会话同一天覆盖原行，秒数只跟着已经过去的时间走。 */
fun timerBookFlush(book: TimerBook, elapsedSeconds: Long, start: Instant, zone: ZoneId, recordedAt: Long): TimerBook {
    if (!book.running || book.taskId == null || book.sessionId == null) return book
    val slices = sessionSlices(book.sessionId, book.taskId, start, elapsedSeconds, zone, recordedAt)
    val replaced = slices.map { it.id }.toSet()
    return book.copy(elapsedSeconds = elapsedSeconds, rows = book.rows.filter { it.id !in replaced } + slices)
}

/** 把 [timerIntake] 的决定应用到会话账本。服务侧的分支必须和这里同一含义。 */
fun applyTimerIntake(book: TimerBook, intake: TimerIntake, newSessionId: String): TimerBook = when (intake) {
    is TimerIntake.Keep -> book.copy(taskId = intake.taskId, running = true, notice = intake.notice)
    is TimerIntake.Halt -> book.copy(
        taskId = null,
        sessionId = null,
        elapsedSeconds = 0,
        running = false,
        notice = intake.notice,
    )
    is TimerIntake.Begin -> if (intake.freshSession) book.copy(
        taskId = intake.taskId,
        sessionId = newSessionId,
        elapsedSeconds = 0,
        running = true,
        switches = book.switches + 1,
        notice = null,
    ) else book.copy(taskId = intake.taskId, running = true, notice = null)
}

/**
 * 一次开始或切换。暂停是 [stop]：清掉运行身份，不补记停掉之后的时间，已写入的记录保留。
 */
fun timerBookCommand(
    book: TimerBook,
    requested: String?,
    requestedValid: Boolean,
    existingValid: Boolean,
    newSessionId: String,
    stop: Boolean = false,
): TimerBook {
    val requestedCheck = when {
        stop || requested == null -> TimerTaskCheck.Unchecked
        requestedValid -> TimerTaskCheck.Runnable
        else -> TimerTaskCheck.Ended
    }
    val existingCheck = when {
        book.taskId == null -> TimerTaskCheck.Ended
        existingValid && book.running -> TimerTaskCheck.Runnable
        else -> TimerTaskCheck.Ended
    }
    return applyTimerIntake(
        book,
        timerIntake(stop, requested, book.taskId, requestedCheck, existingCheck),
        newSessionId,
    )
}
