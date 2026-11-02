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
import cn.yanxu.study.engine.scheduleReminderAlreadyScheduled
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

        /**
         * 2026-11-02（A17）：去重登记与排队轮次都存在这个偏好里。
         * "下一时刻"只是登记，**不代表队列里真的还排着**；轮次一变，登记就作废。
         */
        private const val PREFS = "schedule-reminder"
        private const val NEXT_AT = "nextAt"
        private const val NEXT_TOKEN = "nextToken"
        private const val QUEUE_TOKEN = "queueToken"

        fun schedule(context: Context, enabled: Boolean, hour: Int) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(NAME)
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
                return
            }
            // 先立即跑一次：由 worker 读取真实课表后再决定下一次时间。
            // 这里用 REPLACE —— 原来排好的未来任务会被取消，所以必须同时换一轮排队轮次、
            // 清掉去重登记；否则 worker 算出同一个时刻会因为"字符串相等"早退，
            // 未来任务被取消却没有重建，当天的课表提醒就静默丢了。
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val token = prefs.getInt(QUEUE_TOKEN, 0) + 1
            prefs.edit()
                .putInt(QUEUE_TOKEN, token)
                .remove(NEXT_AT)
                .remove(NEXT_TOKEN)
                .commit()
            val request = OneTimeWorkRequestBuilder<ScheduleAwareReminderWorker>().build()
            wm.enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun scheduleAt(context: Context, at: LocalDateTime) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val token = prefs.getInt(QUEUE_TOKEN, 0)
            val epochMinute = at.toString().take(16)
            // 只有"时刻相同且那一轮排队仍然有效"才早退。
            if (scheduleReminderAlreadyScheduled(prefs.getString(NEXT_AT, null), storedToken(prefs), token, at)) return
            val millis = Duration.between(LocalDateTime.now(), at).toMillis().coerceAtLeast(1000)
            val request = OneTimeWorkRequestBuilder<ScheduleAwareReminderWorker>()
                .setInitialDelay(millis, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
            // 登记写在排队之后：排队没成功就不能留下"已排"的假象。
            prefs.edit().putString(NEXT_AT, epochMinute).putInt(NEXT_TOKEN, token).commit()
        }

        /** 读取登记轮次；没有有效登记时返回 null，让去重判据拒绝早退。 */
        private fun storedToken(prefs: android.content.SharedPreferences): Int? =
            if (prefs.contains(NEXT_TOKEN)) prefs.getInt(NEXT_TOKEN, -1) else null
    }
}
