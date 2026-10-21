package cn.yanxu.study

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.engine.StudyMaterials
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

class ScheduleDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private lateinit var app:YanXuApp
    private val day=LocalDate.now()
    private lateinit var activity:ActivityScenario<MainActivity>

    @Before fun boot() {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        app=ApplicationProvider.getApplicationContext<YanXuApp>()
        // 夹具修正（2.0.5）：清掉前一轮 instrumentation 遗留的计时会话，首页标题才会是“现在只做这一件”。
        app.stopService(android.content.Intent(app,cn.yanxu.study.ui.StudyTimerService::class.java))
        Thread.sleep(250);cn.yanxu.study.ui.StudyTimerService.task.value=null;cn.yanxu.study.ui.StudyTimerService.seconds.value=0
        app.getSharedPreferences("study-timer",0).edit().clear().commit()
        // 全新安装会弹系统通知授权，挡住 Compose 断言；测试环境先直接授权。
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        runBlocking(Dispatchers.IO) {
            DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
            app.database.clearAllTables();app.repository.initialize()
            val s=app.repository.snapshot()
            app.repository.saveProfile(s.profile.copy(startDate=day.minusDays(3).toString(),onboarded=true),s.goal)
            app.repository.dao.clearAvailability();app.repository.dao.putAvailability((1..7).map{StudyAvailability("schedule-$it",it,0,1440)})
            app.repository.saveProgram(StudyProgram(startDate=day.minusDays(3).toString()),replan=false)
            app.repository.plan(day,now=day.atStartOfDay())
        }
        // 与 NavigationTest 相同，先启动再进入断言，避免 Compose 根尚未注册时误判。
        activity=ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(30000){runCatching{rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().isNotEmpty()}.getOrDefault(false)}
    }
    @After fun close(){if(::activity.isInitialized)activity.close()}

    private fun capture(name:String) {
        rule.waitForIdle()
        val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
        File(app.getExternalFilesDir(null),"$name.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
    }

    @Test fun bookBlockNetworkExercisesAndRealTimetableRemainUsable() {
        rule.waitUntil(30000){rule.onAllNodesWithText("现在只做这一件").fetchSemanticsNodes().isNotEmpty()}
        val snapshot=runBlocking{app.repository.snapshot()}
        val task=snapshot.tasks.first{it.date==day.toString() && it.nodeId=="cs-118"}
        // 2026-10-21 起当天额度按真实可排容量的 90% 给，不再是 25 分钟起步。
        val planned=snapshot.tasks.filter{it.date==day.toString()}.sumOf{it.minutes}
        assertTrue("排入不应超过当天容量目标",planned<=cn.yanxu.study.engine.Planner.suggestedMinutes(snapshot,day))
        val courseStart=LocalDate.parse(snapshot.profile.semesterStart)
        snapshot.assignments.forEach{a->assertTrue(snapshot.courses.none{c->cn.yanxu.study.engine.Planner.courseApplies(c,LocalDate.parse(a.date),courseStart) && a.startMinute<c.endMinute+15 && a.endMinute>c.startMinute-15})}
        capture("repair-home")
        rule.onNodeWithText("开始专注").performClick()
        val scrollable=rule.onNode(hasScrollToIndexAction())
        scrollable.performScrollToNode(hasText("打开本地资料", substring = true))
        rule.waitForIdle()
        // 同步修正（2.0.5）：语义坐标可能滞后于实际视口，边缘节点点击会落空；
        // 循环“小步上滚＋真实触摸点击”直到资料对话框出现，业务断言全部保留。
        rule.waitUntil(20000){
            if(rule.onAllNodesWithContentDescription("关闭资料").fetchSemanticsNodes().isEmpty()){
                runCatching{scrollable.performTouchInput{swipeUp(durationMillis=200,startY=centerY,endY=centerY-120)}}
                runCatching{rule.onNode(hasText("打开本地资料", substring = true)).performTouchInput{click(center)}}
            }
            rule.onAllNodesWithContentDescription("关闭资料").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("今天先读这一小段").assertExists();capture("repair-network-material")
        rule.onNode(hasScrollToIndexAction() and hasAnyAncestor(isDialog())).performScrollToNode(hasText("先写下你的答案 / 推导"))
        rule.onAllNodesWithText("先写下你的答案 / 推导").onFirst().performTextReplacement("我的独立作答")
        rule.onAllNodesWithText("记录作答并完成此例题").onFirst().performScrollTo().performClick()
        rule.waitUntil(10000){runBlocking{app.repository.snapshot().versions.any{it.id.startsWith("local-answer:cs-118:")}}}
        capture("repair-network-exercise")
        rule.onNodeWithContentDescription("关闭资料").performClick()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithText("计划").performClick()
        rule.onNodeWithText("课表与时间").performClick()
        rule.onNodeWithText("你提供的西电课表 · 已载入").assertExists();capture("repair-course")
        assertEquals(36,runBlocking{app.repository.snapshot().courses.size})
    }
}


