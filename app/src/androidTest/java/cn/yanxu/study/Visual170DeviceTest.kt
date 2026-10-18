package cn.yanxu.study

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.*
import org.junit.*
import java.io.File
import java.time.LocalDate

class Visual170DeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private fun capture(name:String){
        rule.waitForIdle()
        android.os.SystemClock.sleep(700)
        val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        File(app.getExternalFilesDir(null),"ui170-$name.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
    }
    @Test fun homeBookCompletionAndNativePdfAreUsableOnTheRelease(){
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        val task=runBlocking(Dispatchers.IO){
            app.database.clearAllTables();val repo=app.repository;repo.initialize()
            val s=repo.snapshot();repo.saveProfile(s.profile.copy(startDate=LocalDate.now().toString(),onboarded=true),s.goal)
            repo.dao.clearAvailability();repo.dao.putAvailability((1..7).map{StudyAvailability("visual-$it",it,0,1440)})
            val node=s.nodes.first{it.id=="cs-118"};val material=StudyMaterials.assignment(node,25,1)
            val t=LearningTask("visual170",node.id,LocalDate.now().toString(),material.title,25,"界面检查",customSource=material.text)
            repo.dao.putTasks(listOf(t));t
        }
        ActivityScenario.launch(MainActivity::class.java).use{
            rule.waitUntil(30000){rule.onAllNodesWithText("现在只做这一件").fetchSemanticsNodes().isNotEmpty()}
            capture("home")
            rule.onNodeWithText(task.title).performScrollTo().performClick()
            rule.waitUntil(10000){rule.onAllNodesWithText("学习任务").fetchSemanticsNodes().isNotEmpty()}
            rule.onNodeWithText("这25分钟只做这些").performScrollTo();capture("book")
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("全部独立完成"))
            rule.onNodeWithText("全部独立完成").performScrollTo().performClick()
            rule.onNodeWithText("提交本次学习").performScrollTo().performClick()
            rule.onNodeWithText("本次最后完成的题号（未做填0）").performTextReplacement("2")
            capture("completion")
            rule.onNodeWithText("继续学习").performClick()
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("打开你提供的讲解与例题"))
            rule.onNodeWithText("打开你提供的讲解与例题").performScrollTo().performClick()
            rule.onNodeWithText("打开本节原文",substring=true).performScrollTo().performClick()
            rule.waitUntil(15000){rule.onAllNodesWithContentDescription("原PDF第",substring=true).fetchSemanticsNodes().isNotEmpty()}
            capture("pdf")
            val description=rule.onNodeWithContentDescription("原PDF第",substring=true).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
            val initial=Regex("原PDF第(\\d+)页").find(description)!!.groupValues[1].toInt()
            rule.onNodeWithText("下一页").performClick()
            rule.waitUntil(10000){rule.onAllNodesWithContentDescription("原PDF第${initial+1}页",substring=true).fetchSemanticsNodes().isNotEmpty()}
        }
    }
}


