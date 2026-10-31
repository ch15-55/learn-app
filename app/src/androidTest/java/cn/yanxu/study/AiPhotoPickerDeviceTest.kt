package cn.yanxu.study

import android.content.ContentValues
import android.graphics.Bitmap
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.AiChatScreen
import cn.yanxu.study.ui.StudyViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** 真正打开系统 Photo Picker，选一张自有 MediaStore 合成图；不访问模型。 */
class AiPhotoPickerDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private fun nodes(node:AccessibilityNodeInfo?):List<AccessibilityNodeInfo> = if(node==null)emptyList() else listOf(node)+(0 until node.childCount).flatMap{nodes(node.getChild(it))}
    private fun systemClick(label:String,predicate:(AccessibilityNodeInfo)->Boolean) {
        val deadline=System.currentTimeMillis()+20000
        var seen=emptyList<AccessibilityNodeInfo>()
        while(System.currentTimeMillis()<deadline) {
            seen=nodes(instrumentation.uiAutomation.rootInActiveWindow)
            val match=seen.firstOrNull(predicate)
            if(match!=null) {
                var target:AccessibilityNodeInfo?=match
                while(target!=null && !target.isClickable)target=target.parent
                if(target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true)return
            }
            Thread.sleep(50)
        }
        error("System picker $label missing: "+seen.take(40).joinToString{"${it.viewIdResourceName}:${it.text}:${it.contentDescription}"})
    }

    @Test fun systemPickerSelectionStaysLocalUntilUploadConfirmation() {
        DeviceGuard.requireOwnedEmulator()
        val requests=AtomicInteger()
        val store=ViewModelStore()
        runBlocking(Dispatchers.IO){app.database.clearAllTables();app.repository.initialize(false);app.repository.dao.put(app.repository.snapshot().profile.copy(onboarded=true))}
        val image=app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,ContentValues().apply{put(MediaStore.Images.Media.DISPLAY_NAME,"yanxu-synthetic-picker.png");put(MediaStore.Images.Media.MIME_TYPE,"image/png")})!!
        val bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.CYAN)}
        app.contentResolver.openOutputStream(image)!!.use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        val session=runBlocking(Dispatchers.IO){app.repository.newChatSession().copy(draft="合成图片选择草稿").also{app.repository.saveChatSession(it)}}
        lateinit var vm:StudyViewModel
        instrumentation.runOnMainSync {
            vm=StudyViewModel(app);store.put("picker",vm)
            val delegate=StudyViewModel::class.java.getDeclaredField("aiService\$delegate").apply{isAccessible=true}
            delegate.set(vm,lazy{DeepSeekService(object:AiTransport{override suspend fun post(url:String,headers:Map<String,String>,body:ByteArray,timeoutMs:Int):AiHttpResponse{requests.incrementAndGet();return AiHttpResponse(200,"{}")}}, {"synthetic-picker-key"})})
            vm.chatSessions.value=listOf(session)
        }
        try {
            rule.waitUntil(30000){vm.state.value!=null}
            ActivityScenario.launch(MainActivity::class.java).use{scenario->
                scenario.onActivity{it.setContent{MaterialTheme{AiChatScreen(vm,initialSessionId=session.id,onBack={},onOpenSettings={})}}}
                rule.waitUntil(30000){rule.onAllNodesWithContentDescription("添加图片",substring=true).fetchSemanticsNodes().isNotEmpty()}
                rule.onNodeWithContentDescription("添加图片",substring=true).performClick()
                systemClick("photo thumbnail"){it.viewIdResourceName.orEmpty().let{id->id.endsWith("/icon_thumbnail") || id.endsWith("/thumbnail")}}
                systemClick("Add selected image"){it.text?.toString()?.let{t->t.startsWith("Add") || t.startsWith("添加")}==true}
                rule.waitUntil(30000){runBlocking(Dispatchers.IO){app.repository.snapshot().chatSession(session.id)?.draftAttachments?.size==1}}
                val saved=runBlocking(Dispatchers.IO){app.repository.snapshot().chatSession(session.id)!!}
                assertEquals(session.draft,saved.draft);assertEquals(1,saved.draftAttachments.size);assertTrue(saved.messages.isEmpty());assertEquals(0,requests.get())
                rule.onNodeWithContentDescription("发送").performClick();rule.onNodeWithText("发送图片前确认").assertExists()
                rule.onNodeWithText("取消").performClick();assertEquals(0,requests.get())
                val out=File(app.getExternalFilesDir(null),"reliability-20261031/picker-local.png").apply{parentFile!!.mkdirs()}
                instrumentation.uiAutomation.takeScreenshot().let{shot->out.outputStream().use{shot.compress(Bitmap.CompressFormat.PNG,100,it)};shot.recycle()}
                println("PHOTO_PICKER selected=1/1 persisted=1/1 draft=1/1 confirmationCancel=1/1 requests=0")
            }
        } finally {
            app.contentResolver.delete(image,null,null)
            instrumentation.runOnMainSync{store.clear()}
        }
    }
}
