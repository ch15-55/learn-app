package cn.yanxu.study.guard

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityEvent
import cn.yanxu.study.YanXuApp

/** Only package names are used. No window content, input text or event history is collected. */
class FocusAccessibilityService : AccessibilityService() {
    private val handler=Handler(Looper.getMainLooper())
    private var incomingPackage:String?=null
    private var incomingAt=0L
    private var redirectedAt=-1L
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        incomingPackage=event.packageName?.toString()
        incomingAt=SystemClock.uptimeMillis()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({checkForeground()},100)
        handler.postDelayed({checkForeground()},400)
    }
    private fun checkForeground() {
        if(redirectedAt==incomingAt)return
        val guard = (application as YanXuApp).phoneGuard
        if (guard.remaining() <= 0 || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        // Window events may arrive after another app has already gained focus. Only inspect the
        // current root's package identity; never read its text or traverse its children.
        val root=rootInActiveWindow ?: return
        val pkg=root.packageName?.toString()
        @Suppress("DEPRECATION")
        root.recycle()
        if(pkg==null)return
        val keyboard = Settings.Secure.getString(contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
        val dialer = getSystemService(TelecomManager::class.java).defaultDialerPackage
        val picker=guard.externalPickerOpen()
        if (FocusPolicy.allowed(pkg,packageName,dialer,keyboard,guard.messagingAllowed(),picker)) return
        // During a permitted app's first frame the accessibility root can still belong to
        // the previous app. Recheck after the transition rather than interrupting it.
        val incoming=incomingPackage
        val age=SystemClock.uptimeMillis()-incomingAt
        val permittedIncoming=incoming!=null && (FocusPolicy.allowed(incoming,packageName,dialer,keyboard,guard.messagingAllowed(),picker) || packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(incoming),0)!=null)
        if(incoming!=null && incoming!=pkg && age<1500 && permittedIncoming) {
            handler.postDelayed({checkForeground()},(1500-age).coerceAtLeast(1))
            return
        }
        // Leave the desktop available so the permitted messaging apps can still be opened.
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg)
        if (packageManager.resolveActivity(home,0) != null) return
        if(redirect())redirectedAt=incomingAt
    }
    override fun onDestroy(){handler.removeCallbacksAndMessages(null);super.onDestroy()}
    private fun redirect():Boolean {
        if ((application as YanXuApp).phoneGuard.remaining() <= 0 || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
        return try {
            startActivity(Intent(this,FocusGuardActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            true
        } catch (_: SecurityException) { false }
    }
    override fun onInterrupt() = Unit
}
