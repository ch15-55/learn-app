package cn.yanxu.study

import android.app.UiAutomation
import android.graphics.Rect
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.guard.*
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import java.io.File

class PhoneGuardDeviceTest {
    @Test fun physicalTouchesInterceptAndThreeTimedExitRounds() {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        // CLI uiautomator dump suppresses other accessibility services. Keep them bound here.
        val ui=InstrumentationRegistry.getInstrumentation().getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val app=ApplicationProvider.getApplicationContext<YanXuApp>()
        fun shell(command:String)=ui.executeShellCommand(command).use { ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().readText().trim() }
        fun waitFor(message:String,predicate:()->Boolean) {
            val started=SystemClock.elapsedRealtime()
            val until=started+15000
            while(SystemClock.elapsedRealtime()<until) { if(predicate())return;SystemClock.sleep(100) }
            val foreground=shell("dumpsys activity activities").lineSequence().filter{it.contains("topResumedActivity=")}.joinToString()
            fail("$message；等待 ${SystemClock.elapsedRealtime()-started}ms；前台=$foreground")
        }
        fun find(current:AccessibilityNodeInfo?,text:String):AccessibilityNodeInfo? {
            if(current==null)return null
            if(current.text?.toString()==text || current.contentDescription?.toString()==text)return current
            for(index in 0 until current.childCount) find(current.getChild(index),text)?.let{return it}
            return null
        }
        fun node(text:String)=find(ui.rootInActiveWindow,text)
        fun tap(text:String) {
            waitFor("Missing $text"){node(text)!=null}
            val bounds=Rect();node(text)!!.getBoundsInScreen(bounds)
            val down=SystemClock.uptimeMillis()
            val x=bounds.centerX().toFloat();val y=bounds.centerY().toFloat()
            val press=MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,x,y,0)
            press.source=InputDevice.SOURCE_TOUCHSCREEN
            assertTrue(ui.injectInputEvent(press,true));press.recycle()
            SystemClock.sleep(80)
            val release=MotionEvent.obtain(down,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,x,y,0)
            release.source=InputDevice.SOURCE_TOUCHSCREEN
            assertTrue(ui.injectInputEvent(release,true));release.recycle()
            SystemClock.sleep(200)
        }
        fun capture(name:String) {
            val bitmap=ui.takeScreenshot()!!
            File(app.getExternalFilesDir(null),"$name.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
        }
        // A deliberately intercepted launch may never finish am's -W wait for its first frame.
        fun chrome(){shell("am start -n com.android.chrome/com.google.android.apps.chrome.Main");SystemClock.sleep(500)}
        fun resumed()=shell("dumpsys activity activities").lineSequence().filter{it.contains("topResumedActivity=")}.joinToString()
        val old=shell("settings get secure enabled_accessibility_services")
        val oldEnabled=shell("settings get secure accessibility_enabled")
        fun restore(key:String,value:String){shell(if(value=="null")"settings delete secure $key" else "settings put secure $key $value")}
        var activity:ActivityScenario<FocusGuardActivity>?=null
        try {
            app.phoneGuard.stop()
            val service="cn.yanxu.study/.guard.FocusAccessibilityService"
            shell("settings put secure enabled_accessibility_services ${if(old in listOf("null",""))service else "$old:$service"}")
            shell("settings put secure accessibility_enabled 1")
            waitFor("Service was not enabled"){app.phoneGuard.enabled()}
            activity=ActivityScenario.launch(FocusGuardActivity::class.java)
            tap("开始一小时管控")
            waitFor("Hour did not start"){app.phoneGuard.remaining()>3_590_000}
            assertTrue(PhoneGuard(app).remaining()>3_590_000)
            capture("phone-guard-active")
            chrome();waitFor("Chrome not intercepted"){resumed().contains("FocusGuardActivity")}
            shell("input keyevent 3");waitFor("Desktop blocked"){!resumed().contains("FocusGuardActivity")}
            shell("am start -a android.settings.SETTINGS");waitFor("Settings blocked"){resumed().contains("com.android.settings")}
            chrome();waitFor("Second Chrome launch escaped"){resumed().contains("FocusGuardActivity")}
            if(shell("pm path com.tencent.mobileqq").isBlank()) {
                tap("打开QQ");waitFor("No missing-app explanation"){node("未找到该应用，请先安装官方QQ或微信")!=null}
            }
            tap("提前结束管控")
            waitFor("Exit confirmation did not open"){node("第 1 / 3 次退出确认")!=null && node("等待 3 秒")!=null}
            assertNotNull(node("第 1 / 3 次退出确认"));assertNotNull(node("等待 3 秒"))
            tap("等待 3 秒");assertNotNull(node("第 1 / 3 次退出确认"))
            capture("phone-guard-confirmation")
            for(round in 1..2) {
                waitFor("Confirmation stayed disabled"){node("仍要退出，下一次确认")!=null}
                tap("仍要退出，下一次确认")
                assertNotNull(node("第 ${round+1} / 3 次退出确认"));assertTrue(app.phoneGuard.remaining()>0)
            }
            tap("继续专注");tap("提前结束管控")
            waitFor("Cancellation must reset rounds"){node("第 1 / 3 次退出确认")!=null && node("等待 3 秒")!=null}
            for(round in 1..3) {
                val before=SystemClock.elapsedRealtime()
                val label=if(round==3)"确认结束管控" else "仍要退出，下一次确认"
                waitFor("Round $round stayed disabled"){node(label)!=null};tap(label)
                assertTrue("Round $round skipped wait",SystemClock.elapsedRealtime()-before>=2700)
                assertEquals(round<3,app.phoneGuard.remaining()>0)
            }
            waitFor("Guard did not end"){node("尚未开始")!=null};capture("phone-guard-ended")
            chrome();waitFor("Chrome blocked after exit"){resumed().contains("com.android.chrome")}
        } catch(error:Throwable) {
            capture("phone-guard-failure")
            shell("screencap -p /data/local/tmp/phone-guard-failure.png")
            throw error
        } finally {
            app.phoneGuard.stop();activity?.close()
            restore("enabled_accessibility_services",old);restore("accessibility_enabled",oldEnabled)
        }
    }
}
