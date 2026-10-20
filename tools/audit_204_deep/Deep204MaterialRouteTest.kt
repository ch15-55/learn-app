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

class Deep204MaterialRouteTest {
    @get:Rule val rule=createEmptyComposeRule()
    private lateinit var app:YanXuApp
    private val day=LocalDate.now()
    private lateinit var activity:ActivityScenario<MainActivity>

    @Before fun boot() {
        assertEquals("yanxu-independent203-review", InstrumentationRegistry.getArguments().getString("ownedAvd"))
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        app=ApplicationProvider.getApplicationContext<YanXuApp>()
        // 全新安装会弹系统通知授权，挡住 Compose 断言；测试环境先直接授权。
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        runBlocking(Dispatchers.IO) {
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
        assertEquals(25,snapshot.tasks.filter{it.date==day.toString()}.sumOf{it.minutes})
        val courseStart=LocalDate.parse(snapshot.profile.semesterStart)
        snapshot.assignments.forEach{a->assertTrue(snapshot.courses.none{c->cn.yanxu.study.engine.Planner.courseApplies(c,LocalDate.parse(a.date),courseStart) && a.startMinute<c.endMinute+15 && a.endMinute>c.startMinute-15})}
        capture("repair-home")
        rule.onNodeWithText("开始专注").performClick()
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("打开你提供的讲解与例题"))
        rule.waitForIdle();Thread.sleep(700)
        capture("deep204-material-before-click")
        File(app.getExternalFilesDir(null),"deep204-material-before-click.txt").writeText(rule.onAllNodes(isRoot()).fetchSemanticsNodes().indices.joinToString("\n"){rule.onAllNodes(isRoot())[it].printToString(Int.MAX_VALUE)})
        rule.onNodeWithText("打开你提供的讲解与例题").performClick()
        Thread.sleep(500)
        capture("deep204-material-after-click")
        File(app.getExternalFilesDir(null),"deep204-material-after-click.txt").writeText(rule.onAllNodes(isRoot()).fetchSemanticsNodes().indices.joinToString("\n"){rule.onAllNodes(isRoot())[it].printToString(Int.MAX_VALUE)})
        rule.waitUntil(10000){rule.onAllNodesWithContentDescription("关闭资料").fetchSemanticsNodes().isNotEmpty()}
        capture("deep204-network-before-scroll")
        File(app.getExternalFilesDir(null),"deep204-network-before-scroll.txt").writeText(rule.onAllNodes(isRoot()).fetchSemanticsNodes().indices.joinToString("\n"){rule.onAllNodes(isRoot())[it].printToString(Int.MAX_VALUE)})
        rule.onAllNodes(hasScrollToIndexAction() and hasAnyAncestor(isDialog())).onLast().performScrollToNode(hasText("今天先读这一小段"))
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
