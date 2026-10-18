package cn.yanxu.study.engine

import cn.yanxu.study.data.LearningSession
import java.time.*

fun timerAnchorValid(savedBoot:Int,currentBoot:Int,anchor:Long,elapsed:Long)=savedBoot>=0 && savedBoot==currentBoot && anchor in 0..elapsed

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
