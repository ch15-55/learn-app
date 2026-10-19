package cn.yanxu.study.engine

import cn.yanxu.study.data.LearningSession
import java.time.*

fun timerAnchorValid(savedBoot:Int,currentBoot:Int,anchor:Long,elapsed:Long)=savedBoot>=0 && savedBoot==currentBoot && anchor in 0..elapsed

/** 超过这个间隔没有心跳，就不能把中间的空白算成有效学习。 */
const val TIMER_UNCERTAIN_MS = 60_000L

/** 心跳间隔仅用于进程恢复；同一服务锁屏休眠时仍按可信单调时钟计时。重启始终拒绝旧锚点。 */
fun timerResume(savedBoot:Int,currentBoot:Int,anchorElapsed:Long,lastBeatElapsed:Long,nowElapsed:Long,uncertainMs:Long=TIMER_UNCERTAIN_MS,recovering:Boolean=true):String {
    if(!timerAnchorValid(savedBoot,currentBoot,anchorElapsed,nowElapsed))return "discard-reboot"
    val beat=if(lastBeatElapsed>0)lastBeatElapsed else anchorElapsed
    if(recovering && nowElapsed-beat>uncertainMs)return "discard-gap"
    return "continue"
}

/** cancel 必须原样抛出。数据不合法停止重试。其余临时失败在次数用尽前重试。 */
fun workerOutcome(error:Throwable,attempt:Int):String {
    if(error is kotlinx.coroutines.CancellationException)return "cancel"
    val permanent=error is IllegalArgumentException || error is IllegalStateException
    return if(permanent || attempt>=5)"failure" else "retry"
}

/** 取消不是保存失败，也不是排程失败。调用方在记失败或写重试标记之前必须先抛回。 */
fun Throwable.rethrowIfCancelled() {
    if(this is kotlinx.coroutines.CancellationException) throw this
}

fun sessionSlices(sessionId:String,taskId:String,start:Instant,seconds:Long,zone:ZoneId,recordedAt:Long):List<LearningSession> {
    require(seconds in 0..86400)
    val end=start.plusSeconds(seconds);var cursor=start
    val records=mutableListOf<LearningSession>()
    while(cursor<end) {
        val day=cursor.atZone(zone).toLocalDate()
        val until=minOf(day.plusDays(1).atStartOfDay(zone).toInstant(),end)
        records+=LearningSession("$sessionId:$day",taskId,day.toString(),Duration.between(cursor,until).seconds,recordedAt)
        cursor=until
    }
    return records
}
