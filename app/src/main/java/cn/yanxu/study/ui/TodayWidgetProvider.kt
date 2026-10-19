package cn.yanxu.study.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.datastore.preferences.core.booleanPreferencesKey
import cn.yanxu.study.MainActivity
import cn.yanxu.study.R
import cn.yanxu.study.YanXuApp
import cn.yanxu.study.engine.widgetToday
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * C29：桌面今日卡片。只展示当前计划里的真实任务，点击进入同一任务和唯一计时会话；
 * 重复点击/重建不会创建第二个任务或计时。可隐藏标题与材料。
 */
class TodayWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                appWidgetIds.forEach { id -> updateOne(context, appWidgetManager, id) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                ids.forEach { id -> runCatching { updateOne(context, manager, id) } }
            }
        }

        private suspend fun updateOne(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val repo = (context.applicationContext as YanXuApp).repository
            val s = repo.snapshot()
            val privacy = (context.settings.data.first()[booleanPreferencesKey("widgetPrivacy")] ?: false) ||
                (context.settings.data.first()[booleanPreferencesKey("privacyMask")] ?: false)
            val today = LocalDate.now().toString()
            val widget = s.widgetToday(today, StudyTimerService.task.value, privacy)
            val views = RemoteViews(context.packageName, R.layout.today_widget)
            views.setTextViewText(R.id.widget_title, widget.title)
            views.setTextViewText(R.id.widget_detail, widget.detail)
            views.setTextViewText(R.id.widget_action, widget.action)
            val intent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_WIDGET_TASK, widget.taskId.orEmpty())
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val pending = PendingIntent.getActivity(
                context, widgetId, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(widgetId, views)
        }
    }
}
