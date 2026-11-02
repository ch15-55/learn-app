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
import cn.yanxu.study.engine.REMINDER_SLOT_A
import cn.yanxu.study.engine.otherReminderSlot
import cn.yanxu.study.engine.planReminder
import cn.yanxu.study.engine.reminderHandoffAllowed
import cn.yanxu.study.engine.scheduleReminderAlreadyScheduled
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * C28：按真实课表与静默时段安排下一次提醒。只排一次，由 worker 自己续排；
 * 重复打开 App 不会重复延期，也不会把未排进当前计划的内容拿来提醒。
 *
 * 2026-11-02（第四轮 A17）：队列改成**两个槽位交替**。
 *
 * 改前 worker 与它排下的"下一次提醒"共用同一个 unique work 身份，而 WorkManager 的官方语义是
 * `ExistingWorkPolicy.REPLACE` 会取消并删除同名未完成的工作（正在执行的 worker 自己也不例外）：
 * 设备日志里能看到 worker 在交接时被自己的 enqueue 取消掉（`CancelWorkRunnable.forNameInline`
 * 从 `EnqueueRunnable` 里发起），worker 永远报不出 SUCCESS。
 *
 * 真正让用户丢提醒的是去重登记与真实队列脱节：`enqueueUniqueWork` 是异步的，重建与交接会交错，
 * 改前 worker 在交接时读的是**当时的**轮次，于是它给一份"已经被重建取消掉"的任务写下"已排"登记；
 * 下一轮看到这个登记就早退，**当天的课表提醒再也不会排上**（设备实测：队列里 0 个待执行任务）。
 *
 * 改后：
 * - 排队轮次在**入队时**写进 inputData；worker 交接前核对轮次，这一轮被重建作废就直接退出。
 * - 去重登记写的是 worker 自己那一轮的轮次，旧轮次的登记永远不可能让新一轮早退。
 * - 下一次提醒挂到**另一个槽位**，REPLACE 取消不到正在执行的 worker 自己。
 */
class ScheduleAwareReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as YanXuApp).repository
        val prefs = applicationContext.settings.data.first()
        val enabled = prefs[androidx.datastore.preferences.core.booleanPreferencesKey(KEY)] ?: false
        if (!enabled) return Result.success()
        // 这一轮排队的身份：入队时写进 inputData。重建之后轮次会变，
        // 旧 worker 这时就不该再交接（它排的那份已经被重建取消掉了）。
        val round = inputData.getInt(KEY_ROUND, -1).takeIf { it >= 0 }
            ?: currentRound(applicationContext)
        val hour = inputData.getInt(KEY_HOUR, -1).takeIf { it in 0..23 }
            ?: (prefs[androidx.datastore.preferences.core.intPreferencesKey("reminderHour")] ?: 19)
        val slot = inputData.getString(KEY_SLOT) ?: REMINDER_SLOT_A
        val s = repo.snapshot()
        if (!s.profile.onboarded) return Result.success()
        val now = LocalDateTime.now()
        val plan = s.planReminder(now, hour)
        val delay = Duration.between(now, plan.at).toMillis()
        if (delay > 60_000) {
            armNext(applicationContext, plan.at, otherReminderSlot(slot), round, hour)
            return Result.success()
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            armNext(
                applicationContext,
                s.planReminder(plan.at.plusMinutes(1), hour, strictlyFuture = true).at,
                otherReminderSlot(slot), round, hour
            )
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
        armNext(
            applicationContext,
            s.planReminder(plan.at.plusMinutes(1), hour, strictlyFuture = true).at,
            otherReminderSlot(slot), round, hour
        )
        return Result.success()
    }

    companion object {
        const val KEY = "scheduleAwareReminders"
        const val NAME = "schedule-aware-reminder"

        /**
         * 2026-11-02（第四轮 A17）：队列里所有工作都带同一个 tag，
         * 便于按"课表提醒"整体读回/核对真实队列状态。
         */
        const val TAG = "yanxu-schedule-reminder"

        /**
         * 2026-11-02（第四轮 A17）：第二个槽位。
         * worker 与它排下的"下一次提醒"分属两个 unique work 身份，
         * REPLACE 才不会在交接时把正在执行的 worker 一起取消掉。
         */
        const val NEXT_NAME = "schedule-aware-reminder-next"

        /**
         * 2026-11-02（A17）：去重登记与排队轮次都存在这个偏好里。
         * "下一时刻"只是登记，**不代表队列里真的还排着**；轮次一变，登记就作废。
         */
        private const val PREFS = "schedule-reminder"
        private const val NEXT_AT = "nextAt"
        private const val NEXT_TOKEN = "nextToken"
        private const val QUEUE_TOKEN = "queueToken"

        private const val KEY_ROUND = "round"
        private const val KEY_HOUR = "hour"
        private const val KEY_SLOT = "slot"

        /**
         * 2026-11-02（第四轮 A17）：队列的读改写必须串行。
         * 重建（启动 / 改小时 / 开关 / AI 设置 / 恢复备份）与 worker 的交接都可能同时发生，
         * 不串行就会出现"重建刚取消掉的那份任务又被旧 worker 写回登记"。
         */
        private val queueLock = Any()

        /**
         * 重建课表提醒队列（启动 / 改小时 / 开关 / AI 设置 / 恢复备份都走这里）。
         *
         * @param hour 这一轮使用的提醒小时；写进 inputData，worker 不再自己猜。
         */
        fun schedule(context: Context, enabled: Boolean, hour: Int) {
            val wm = WorkManager.getInstance(context)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!enabled) {
                synchronized(queueLock) {
                    wm.cancelUniqueWork(NAME)
                    wm.cancelUniqueWork(NEXT_NAME)
                    prefs.edit().clear().commit()
                }
                return
            }
            synchronized(queueLock) {
                // 换一轮排队：轮次 +1，并清掉去重登记。
                // 登记属于旧轮次时，下一轮不能因为"看起来已经排过"就不排。
                val token = prefs.getInt(QUEUE_TOKEN, 0) + 1
                prefs.edit()
                    .putInt(QUEUE_TOKEN, token)
                    .remove(NEXT_AT)
                    .remove(NEXT_TOKEN)
                    .commit()
                // 另一个槽位里可能还挂着上一次排好的"下一次提醒"：重建后必须一起清掉，
                // 否则会留下两份未来提醒。REPLACE 只作用在同名的那一个槽位上。
                wm.cancelUniqueWork(NEXT_NAME)
                // 先立即跑一次：由 worker 读取真实课表后再决定下一次时间。
                val request = OneTimeWorkRequestBuilder<ScheduleAwareReminderWorker>()
                    .addTag(TAG)
                    .setInputData(
                        workDataOf(
                            KEY_ROUND to token,
                            KEY_HOUR to hour,
                            KEY_SLOT to REMINDER_SLOT_A
                        )
                    )
                    .build()
                wm.enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
            }
        }

        /**
         * 把"下一次提醒"挂到指定时刻（替换当前排好的那一份）。
         *
         * 语义与重建一致：换一轮排队、清掉两个槽位里旧的那一份，再挂上新的。
         * 换轮次是为了让**正在交接的旧 worker** 不会在同时又排一份（多一份未来提醒）。
         */
        suspend fun scheduleAt(context: Context, at: LocalDateTime) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val hour = context.settings.data.first()[androidx.datastore.preferences.core.intPreferencesKey("reminderHour")] ?: 19
            synchronized(queueLock) {
                val token = prefs.getInt(QUEUE_TOKEN, 0) + 1
                prefs.edit()
                    .putInt(QUEUE_TOKEN, token)
                    .remove(NEXT_AT)
                    .remove(NEXT_TOKEN)
                    .commit()
                val wm = WorkManager.getInstance(context)
                wm.cancelUniqueWork(NAME)
                wm.cancelUniqueWork(NEXT_NAME)
                armNext(context, at, REMINDER_SLOT_A, token, hour)
            }
        }

        /**
         * 2026-11-02（第四轮 A17）：交接 —— 把"下一次提醒"挂到指定槽位。
         *
         * 三个要点：
         * 1. 这一轮被重建作废（轮次变了）就直接退出：由重建排的那一份负责排下一次，
         *    旧 worker 不再写登记，也不会多排一份未来提醒。
         * 2. 去重登记写的是 **worker 自己那一轮**的轮次；旧轮次的登记不可能让新一轮早退。
         * 3. 挂到另一个槽位，REPLACE 取消不到正在执行的 worker 自己。
         *
         * @param targetSlot 这一次提醒要挂到哪个槽位（必须不是 worker 自己所在的那个槽位）。
         */
        private fun armNext(
            context: Context,
            at: LocalDateTime,
            targetSlot: String,
            round: Int,
            hour: Int
        ) {
            synchronized(queueLock) {
                val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (!reminderHandoffAllowed(round, currentRound(context))) return
                val epochMinute = at.toString().take(16)
                // 只有"时刻相同且那一轮排队仍然有效"才早退。
                if (scheduleReminderAlreadyScheduled(prefs.getString(NEXT_AT, null), storedToken(prefs), round, at)) return
                val millis = Duration.between(LocalDateTime.now(), at).toMillis().coerceAtLeast(1000)
                val request = OneTimeWorkRequestBuilder<ScheduleAwareReminderWorker>()
                    .addTag(TAG)
                    .setInputData(
                        workDataOf(
                            KEY_ROUND to round,
                            KEY_HOUR to hour,
                            KEY_SLOT to targetSlot
                        )
                    )
                    .setInitialDelay(millis, TimeUnit.MILLISECONDS)
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(nameOfSlot(targetSlot), ExistingWorkPolicy.REPLACE, request)
                // 登记写在排队之后：排队没成功就不能留下"已排"的假象。
                prefs.edit().putString(NEXT_AT, epochMinute).putInt(NEXT_TOKEN, round).commit()
            }
        }

        /** 槽位对应的 unique work 身份。 */
        private fun nameOfSlot(slot: String): String =
            if (slot == REMINDER_SLOT_A) NAME else NEXT_NAME

        /** 当前排队轮次。 */
        private fun currentRound(context: Context): Int =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(QUEUE_TOKEN, 0)

        /** 读取登记轮次；没有有效登记时返回 null，让去重判据拒绝早退。 */
        private fun storedToken(prefs: android.content.SharedPreferences): Int? =
            if (prefs.contains(NEXT_TOKEN)) prefs.getInt(NEXT_TOKEN, -1) else null
    }
}
