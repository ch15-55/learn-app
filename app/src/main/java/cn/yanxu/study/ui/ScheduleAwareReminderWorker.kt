package cn.yanxu.study.ui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import cn.yanxu.study.MainActivity
import cn.yanxu.study.R
import cn.yanxu.study.YanXuApp
import cn.yanxu.study.engine.planReminder
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * C28：按真实课表与静默时段安排下一次提醒。只排一次，由 worker 自己续排；
 * 重复打开 App 不会重复延期，也不会把未排进当前计划的内容拿来提醒。
 */
class ScheduleAwareReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as YanXuApp).repository
        val prefs = applicationContext.settings.data.first()
        val enabled = prefs[androidx.datastore.preferences.core.booleanPreferencesKey(KEY)] ?: false
        if (!enabled) return Result.success()
        val hour = prefs[androidx.datastore.preferences.core.intPreferencesKey("reminderHour")] ?: 19
        val s = repo.snapshot()
        if (!s.profile.onboarded) return Result.success()
        val now = LocalDateTime.now()
        val plan = s.planReminder(now, hour)
        val delay = Duration.between(now, plan.at).toMillis()
        if (delay > 60_000) {
            scheduleAt(applicationContext, plan.at)
            return Result.success()
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            scheduleAt(applicationContext, s.planReminder(plan.at.plusMinutes(1), hour, strictlyFuture = true).at)
            return Result.success()
        }
        val text = plan.message()
        if (text.isNotBlank()) {
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("study-schedule", "按课表避开的上课提醒", NotificationManager.IMPORTANCE_DEFAULT))
            val intent = PendingIntent.getActivity(
                applicationContext, 2, Intent(applicationContext, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            manager.notify(
                2,
                NotificationCompat.Builder(applicationContext, "study-schedule")
                    .setSmallIcon(R.drawable.ic_yanxu)
                    .setContentTitle("研序 · 留一点时间给进步")
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text + "\n" + plan.reason))
                    .setContentIntent(intent).setAutoCancel(true).build()
            )
        }
        scheduleAt(applicationContext, s.planReminder(plan.at.plusMinutes(1), hour, strictlyFuture = true).at)
        return Result.success()
    }

    companion object {
        const val KEY = "scheduleAwareReminders"
        const val NAME = "schedule-aware-reminder"

        fun schedule(context: Context, enabled: Boolean, hour: Int) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(NAME)
                context.getSharedPreferences("schedule-reminder", Context.MODE_PRIVATE).edit().clear().commit()
                return
            }
            // 先立即跑一次：由 worker 读取真实课表后再决定下一次时间；KEEP 避免重复重置。
            val request = OneTimeWorkRequestBuilder<ScheduleAwareReminderWorker>().build()
            wm.enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun scheduleAt(context: Context, at: LocalDateTime) {
            val millis = Duration.between(LocalDateTime.now(), at).toMillis().coerceAtLeast(1000)
            val epochMinute = at.toString().take(16)
            val prefs = context.getSharedPreferences("schedule-reminder", Context.MODE_PRIVATE)
            if (prefs.getString("nextAt", "") == epochMinute) return
            prefs.edit().putString("nextAt", epochMinute).commit()
            val request = OneTimeWorkRequestBuilder<ScheduleAwareReminderWorker>()
                .setInitialDelay(millis, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
