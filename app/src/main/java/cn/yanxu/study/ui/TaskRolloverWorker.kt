package cn.yanxu.study.ui

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.work.*
import cn.yanxu.study.*
import cn.yanxu.study.R
import cn.yanxu.study.data.rollOverdue
import kotlinx.coroutines.flow.first
import java.time.*
import java.util.concurrent.TimeUnit

/** 数据本身不合法就停止重试。临时读写失败才重试，连续多次仍失败则停止，避免无限循环。 */
fun workerResult(error: Throwable, attempt: Int): androidx.work.ListenableWorker.Result = when(cn.yanxu.study.engine.workerOutcome(error, attempt)) {
    "cancel" -> throw error
    "failure" -> androidx.work.ListenableWorker.Result.failure()
    else -> androidx.work.ListenableWorker.Result.retry()
}

class TaskRolloverWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        val repo=(applicationContext as YanXuApp).repository
        return try {
            if(reconcile(applicationContext,repo)==cn.yanxu.study.data.ScheduleRefreshResult.STALE) {
                if(runAttemptCount<3)Result.retry() else Result.failure()
            } else Result.success()
        }catch(e:Exception){workerResult(e,runAttemptCount)}
    }
    companion object {
        const val KEY="roast-rollover"
        suspend fun reconcile(context:Context,repo:cn.yanxu.study.data.Repository,includePlan:Boolean=false):cn.yanxu.study.data.ScheduleRefreshResult {
            val prefs=context.settings.data.first();val move=prefs[booleanPreferencesKey(KEY)] ?: true
            return repo.refreshSchedule(rollover=move || prefs[booleanPreferencesKey("roastNotifications")]!=false,includePlan=includePlan) {line,count->deliver(context,line,count)}
        }
        suspend fun enabled(context:Context)=context.settings.data.first()[booleanPreferencesKey(KEY)] ?: true
        suspend fun schedule(context:Context,enabled:Boolean) {
            val wm=WorkManager.getInstance(context)
            if(!enabled && context.settings.data.first()[booleanPreferencesKey("roastNotifications")]==false){wm.cancelUniqueWork(KEY);return}
            val boundary=(context.settings.data.first()[intPreferencesKey("rolloverMinute")] ?: 420).coerceIn(0,420)
            val now=ZonedDateTime.now();val candidate=now.toLocalDate().atStartOfDay(now.zone).plusMinutes(boundary.toLong());val next=if(candidate>now)candidate else candidate.plusDays(1)
            val request=PeriodicWorkRequestBuilder<TaskRolloverWorker>(24,TimeUnit.HOURS).setInitialDelay(Duration.between(now,next)).build()
            wm.enqueueUniquePeriodicWork(KEY,ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,request)
        }
        fun deliver(context:Context,line:String,count:Int):Boolean {
            if(kotlinx.coroutines.runBlocking{kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){context.settings.data.first()[booleanPreferencesKey("roastNotifications")]}}==false)return false
            if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false
            if(!NotificationManagerCompat.from(context).areNotificationsEnabled())return false
            val manager=context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(KEY,"欠任务狠话与顺延",NotificationManager.IMPORTANCE_DEFAULT))
            if(manager.getNotificationChannel(KEY).importance==NotificationManager.IMPORTANCE_NONE)return false
            val intent=PendingIntent.getActivity(context,2,Intent(context,MainActivity::class.java).putExtra("show-roast",true),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val moving=kotlinx.coroutines.runBlocking{enabled(context)}
            val body="$line\n"+if(moving)"$count 项任务将按今日额度分批续学，课表和休息照常生效。" else "$count 项任务尚未完成。自动顺延已关闭，可在原日期继续学习或手动调整。"
            manager.notify(2,NotificationCompat.Builder(context,KEY).setSmallIcon(R.drawable.ic_yanxu).setContentTitle("研序 · 昨天的任务，今天亲自签收")
                .setContentText(line).setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(intent).setAutoCancel(true).setSilent(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build())
            return true
        }
    }
}
