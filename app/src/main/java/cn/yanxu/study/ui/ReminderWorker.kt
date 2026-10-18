package cn.yanxu.study.ui

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import cn.yanxu.study.*
import cn.yanxu.study.data.shownInCurrentPlan
import cn.yanxu.study.R
import java.time.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

class ReminderWorker(context: Context,params: WorkerParameters): CoroutineWorker(context,params) {
    override suspend fun doWork(): Result {
        if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(applicationContext,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return Result.success()
        val repo=(applicationContext as YanXuApp).repository
        // 已排队的工作在执行前再读一次开关：恢复备份关闭提醒后，旧队列不会继续通知。
        val enabled=applicationContext.settings.data.first()[androidx.datastore.preferences.core.booleanPreferencesKey("reminders")] ?: false
        if(!enabled)return Result.success()
        val s=repo.snapshot()
        if(!s.profile.onboarded)return Result.success()
        val today=LocalDate.now().toString()
        val tasks=s.tasks.count{it.date==today && it.status !in listOf("已完成","等待复习","已延期") && s.shownInCurrentPlan(it)}
        val due=s.reviews.count{it.dueDate<=today}
        if(tasks==0 && due==0)return Result.success()
        val manager=applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("study","学习与复习提醒",NotificationManager.IMPORTANCE_DEFAULT))
        val intent=PendingIntent.getActivity(applicationContext,0,Intent(applicationContext,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val content=if(LocalDate.now().dayOfWeek==DayOfWeek.SUNDAY)"本周学习辛苦了，有空做一次简短复盘。" else "今天有 $tasks 项学习安排、$due 个知识点待复习，按自己的节奏开始。"
        manager.notify(1,NotificationCompat.Builder(applicationContext,"study").setSmallIcon(R.drawable.ic_yanxu).setContentTitle("研序 · 留一点时间给进步").setContentText(content).setStyle(NotificationCompat.BigTextStyle().bigText(content)).setContentIntent(intent).setAutoCancel(true).build())
        return Result.success()
    }
    companion object {
        fun schedule(context: Context,enabled: Boolean,hour: Int) {
            val wm=WorkManager.getInstance(context)
            if(!enabled) { wm.cancelUniqueWork("study-reminder"); return }
            val now=ZonedDateTime.now(); var next=now.withHour(hour).withMinute(0).withSecond(0)
            if(!next.isAfter(now))next=next.plusDays(1)
            val request=PeriodicWorkRequestBuilder<ReminderWorker>(24,TimeUnit.HOURS).setInitialDelay(Duration.between(now,next)).build()
            wm.enqueueUniquePeriodicWork("study-reminder",ExistingPeriodicWorkPolicy.UPDATE,request)
        }
    }
}

