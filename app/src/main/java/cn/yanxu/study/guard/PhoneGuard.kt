package cn.yanxu.study.guard

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

class PhoneGuard(private val context: Context) {
    private val prefs = context.getSharedPreferences("phone_guard", Context.MODE_PRIVATE)
    private fun boot() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    fun remaining(): Long {
        if (!prefs.contains("endWall")) return 0
        return FocusPolicy.remaining(GuardSession(prefs.getLong("endWall",0),prefs.getLong("endElapsed",0),prefs.getInt("boot",-2)),
            System.currentTimeMillis(),SystemClock.elapsedRealtime(),boot())
    }
    fun enabled(): Boolean {
        val expected = ComponentName(context, FocusAccessibilityService::class.java)
        val manager = context.getSystemService(AccessibilityManager::class.java)
        return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
            ComponentName(it.resolveInfo.serviceInfo.packageName,it.resolveInfo.serviceInfo.name) == expected
        }
    }
    fun messagingAllowed()=prefs.getBoolean("messaging",true)
    @Synchronized fun start(messaging:Boolean=true): Boolean {
        if (!enabled()) return false
        if (remaining() > 0) return true
        return prefs.edit().putLong("endWall",System.currentTimeMillis()+FocusPolicy.HOUR)
            .putLong("endElapsed",SystemClock.elapsedRealtime()+FocusPolicy.HOUR).putInt("boot",boot()).putBoolean("messaging",messaging).commit()
    }
    @Synchronized fun stop() { prefs.edit().clear().commit() }
}
