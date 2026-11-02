package cn.yanxu.study.ui

import android.app.*
import android.content.Intent
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.room.withTransaction
import cn.yanxu.study.*
import cn.yanxu.study.R
import cn.yanxu.study.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.*
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import cn.yanxu.study.engine.TimerIntake
import cn.yanxu.study.engine.TimerTaskCheck
import cn.yanxu.study.engine.sessionSlices
import cn.yanxu.study.engine.timerIntake

class StudyTimerService:Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var ticker:Job?=null
    private val control=Mutex()
    private var recovering=true
    private val prefs by lazy{getSharedPreferences("study-timer",0)}
    private val repo get()=(application as YanXuApp).repository
    private fun boot()=Settings.Global.getInt(contentResolver,Settings.Global.BOOT_COUNT,-1)

    /**
     * 2026-10-24：Compose 观察到的状态一律回主线程写。
     *
     * 之前秒数、当前任务、落盘失败标记都是在这个 IO 协程里直接写的。写线程上的快照通知
     * 会把「等下一帧」的那次重组也一起带过去，设备 Compose 用例里直接抛
     * CalledFromWrongThreadException：界面不再更新，表现为「提交测验后一直等不到复盘页」。
     * 生产环境的重组由主线程的帧时钟接手，不一定崩；但跨线程写 Compose 状态本身就是错的，
     * 这里统一回主线程再写。写入顺序不变（withContext 是挂起等待，不是投递后就不管）。
     */
    private suspend fun publishMain(write: () -> Unit) = withContext(Dispatchers.Main.immediate) { write() }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("study-timer","纸书学习计时",NotificationManager.IMPORTANCE_LOW))
        val stop=PendingIntent.getService(this,1,Intent(this,javaClass).setAction("stop"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open=PendingIntent.getActivity(this,3,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        startForeground(3,NotificationCompat.Builder(this,"study-timer").setSmallIcon(R.drawable.ic_yanxu).setContentTitle("研序 · 学习计时中").setContentText("看纸书、锁屏或切换资料时继续计时").setContentIntent(open).setOngoing(true).addAction(0,"暂停",stop).build())
        scope.launch {control.withLock {
            val requested=intent?.getStringExtra("task")
            val existing=prefs.getString("task",null)
            val actionStop=intent?.action=="stop"
            val requestedCheck=if(actionStop || requested==null) TimerTaskCheck.Unchecked else taskCheck(requested)
            val existingCheck=when {
                existing==null -> TimerTaskCheck.Ended
                actionStop -> TimerTaskCheck.Unchecked
                requested!=null && requested!=existing && requestedCheck==TimerTaskCheck.Runnable -> TimerTaskCheck.Unchecked
                else -> taskCheck(existing)
            }
            // 先判定再停旧 ticker。无效的新任务不能取消仍有效的旧会话。
            when(val intake=timerIntake(actionStop, requested, existing, requestedCheck, existingCheck)) {
                is TimerIntake.Keep -> {
                    publishMain { task.value=intake.taskId }
                    if(intake.notice!=null)publishMain { switchError.value=null;switchError.value=intake.notice }
                    if(ticker?.isActive!=true) launchTicker()
                }
                is TimerIntake.Halt -> {
                    ticker?.cancelAndJoin()
                    // 2026-11-02（A15）：落盘失败时不能清空会话。
                    // 未保存的时长要留下恢复依据（会话、锚点、saveFailedAt），
                    // 下一次启动或 tick 才能重试；否则这段时间就静默丢了。
                    val saved=if(intake.flushFirst)flush(true) else true
                    if(saved) {
                        prefs.edit().clear().commit()
                        publishMain { saveError.value=false;task.value=null;seconds.value=0;switchError.value=intake.notice }
                    } else {
                        publishMain { saveError.value=true;switchError.value="本次学习时长还没保存成功，会话已保留，恢复后会继续重试" }
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
                }
                is TimerIntake.Begin -> {
                    ticker?.cancelAndJoin()
                    // 2026-11-02（A15）：上一段没保存成功时不能直接换新会话，
                    // 否则未落盘的时长失去恢复依据。保留旧会话并提示。
                    val saved=flush(true)
                    if(!saved){
                        publishMain { saveError.value=true;switchError.value="上一段学习时长还没保存成功，仍保留原会话；请稍后再试" }
                        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
                        return@withLock
                    }
                    if(intake.freshSession) {
                        val nowElapsed=SystemClock.elapsedRealtime()
                        prefs.edit().putString("task",intake.taskId).putString("session",UUID.randomUUID().toString()).putLong("wall",System.currentTimeMillis()).putLong("elapsed",nowElapsed).putLong("lastBeat",nowElapsed).putInt("boot",boot()).putLong("carried",0).putLong("savedSlice",0).commit()
                    }
                    publishMain { task.value=intake.taskId;switchError.value=null }
                    launchTicker()
                }
            }
        }}
        return START_STICKY
    }
    private suspend fun taskCheck(id:String):TimerTaskCheck = try {
        repo.db.withTransaction {
            val current=repo.dao.tasks().find{it.id==id}
            if(current==null || current.finished() || current.status=="已延期") TimerTaskCheck.Ended
            else {
                if(current.status=="未开始")repo.dao.putTasks(listOf(current.copy(status="学习中")))
                TimerTaskCheck.Runnable
            }
        }
    } catch(e: Exception) {
        if(e is kotlinx.coroutines.CancellationException) throw e
        TimerTaskCheck.Unchecked
    }
    private fun launchTicker() {
        ticker=scope.launch {
            try { while(isActive){flush();delay(1000)} }
            catch(e: Exception) {
                if(e is kotlinx.coroutines.CancellationException) throw e
                prefs.edit().clear().commit()
                publishMain { task.value=null;seconds.value=0 }
                stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
            }
        }
    }
    /** 2026-11-02（A15）：返回本次落盘是否成功。false 表示有时长还没写进库，会话必须保留。 */
    private suspend fun flush(force:Boolean=false):Boolean {
        val id=prefs.getString("task",null) ?: return true
        val anchor=prefs.getLong("elapsed",0)
        val nowElapsed=SystemClock.elapsedRealtime()
        val decision=cn.yanxu.study.engine.timerResume(prefs.getInt("boot",-2),boot(),anchor,prefs.getLong("lastBeat",0),nowElapsed,recovering=recovering)
        recovering=false
        if(decision=="discard-reboot"){
            prefs.edit().clear().commit()
            publishMain { saveError.value=false;task.value=null;seconds.value=0 }
            stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return true
        }
        if(decision=="discard-gap"){
            val carried=prefs.getLong("carried",0)+prefs.getLong("savedSlice",0)
            prefs.edit().putString("session",UUID.randomUUID().toString()).putLong("wall",System.currentTimeMillis()).putLong("elapsed",nowElapsed).putLong("lastBeat",nowElapsed).putLong("carried",carried).putLong("savedSlice",0).commit()
            publishMain { seconds.value=carried }
            return true
        }
        val duration=((nowElapsed-anchor)/1000).coerceIn(0,86400)
        val carried=prefs.getLong("carried",0)
        publishMain { seconds.value=(carried+duration).coerceAtMost(86400) }
        if(!force && duration%5!=0L && task.value!=null){prefs.edit().putLong("lastBeat",nowElapsed).commit();return true}
        val session=prefs.getString("session",null) ?: return true
        val start=Instant.ofEpochMilli(prefs.getLong("wall",System.currentTimeMillis()))
        val entries=sessionSlices(session,id,start,duration,ZoneId.systemDefault(),System.currentTimeMillis())
        val ended=try {
            repo.db.withTransaction{
                val current=repo.dao.tasks().find{it.id==id}
                if(current!=null)repo.dao.putSessions(entries)
                current==null || current.finished() || current.status=="已延期"
            }
        } catch(e: Exception) {
            if(e is kotlinx.coroutines.CancellationException) throw e
            // 保存失败不清空会话：保留本机会话记录，下一次 tick 继续重试，避免静默丢失已学时长。
            publishMain { saveError.value=true }
            prefs.edit().putLong("lastBeat",nowElapsed).putLong("saveFailedAt",System.currentTimeMillis()).commit()
            return false
        }
        publishMain { saveError.value=false }
        prefs.edit().putLong("lastBeat",nowElapsed).putLong("savedSlice",duration).remove("saveFailedAt").commit()
        if(duration==86400L || ended){
            prefs.edit().clear().commit()
            publishMain { task.value=null;seconds.value=0 }
            stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
        }
        return true
    }
    override fun onDestroy(){scope.cancel();super.onDestroy()}
    companion object {
        val task=MutableStateFlow<String?>(null)
        val seconds=MutableStateFlow(0L)
        /** 最近一次落盘失败；会话仍保留在本机，恢复后自动重试。 */
        val saveError=MutableStateFlow(false)
        /** 切换失败时的说明。旧计时继续时不会把它写成已经暂停。 */
        val switchError=MutableStateFlow<String?>(null)
    }
}
