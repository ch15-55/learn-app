package cn.yanxu.study

import android.content.Intent
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.StudyProgram
import cn.yanxu.study.ui.StudyTimerService
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.time.LocalDate

class StudyFlowDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    @Before fun setup()=runBlocking {
        DeviceGuard.requireOwnedEmulator()
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        app.getSharedPreferences("study-timer",0).edit().clear().commit()
        if(Build.VERSION.SDK_INT>=33)InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("pm grant cn.yanxu.study android.permission.POST_NOTIFICATIONS").close()
        withContext(Dispatchers.IO){
            app.database.clearAllTables();app.repository.initialize(false)
            val s=app.repository.snapshot();app.repository.saveProfile(s.profile.copy(startDate=LocalDate.now().toString(),onboarded=true),s.goal)
            app.repository.dao.clearAvailability();app.repository.dao.putAvailability((1..7).map{StudyAvailability("flow-$it",it,0,1440)})
            app.repository.saveProgram(StudyProgram(startDate=LocalDate.now().toString()))
        }
    }
    @Test fun quizDraftSurvivesLeavingTheTaskAndRecreatingTheActivity() {
        lateinit var task:LearningTask
        // 2.0.5：进入任务页会自动开始计时（F09），首页标题因此可能是“正在计时的就是这一件”。
        fun waitHomeHeader(){rule.waitUntil(30000){rule.onAllNodesWithText("现在只做这一件").fetchSemanticsNodes().isNotEmpty() || rule.onAllNodesWithText("正在计时的就是这一件").fetchSemanticsNodes().isNotEmpty()}}
        ActivityScenario.launch(MainActivity::class.java).use {
            waitHomeHeader()
            task=runBlocking{app.repository.snapshot().focusedTodayTask()}
            runBlocking{app.repository.bindSampleQuiz(task,"今天的学习知识点")}
            rule.waitUntil(10000){runBlocking{app.repository.questions(app.repository.snapshot(),task).size==5}}
            rule.waitUntil(10000){rule.onAllNodesWithText("做5道题").fetchSemanticsNodes().isNotEmpty()}
            val questions=runBlocking{app.repository.questions(app.repository.snapshot(),task)}
            rule.onNodeWithText("做5道题").performScrollTo().performClick()
            val q=questions.first();val index=q.answers.first()
            rule.onNodeWithText("${'A'+index}. ${q.options[index]}").performScrollTo().performClick()
            rule.onNodeWithText("下一题").performClick()
            rule.onNodeWithContentDescription("关闭测验").performClick()
            waitHomeHeader()
            rule.waitUntil(10000){runBlocking{app.repository.snapshot().record<QuizDraft>("quiz-draft:${task.id}")?.page==1}}
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitHomeHeader()
            rule.waitUntil(10000){rule.onAllNodesWithText("做5道题").fetchSemanticsNodes().isNotEmpty()}
            rule.onNodeWithText("做5道题").performScrollTo().performClick()
            rule.onNodeWithText("${runBlocking{app.repository.snapshot().nodes.first{it.id==task.nodeId}.title}} · 2 / 5").assertExists()
            val saved=runBlocking{app.repository.snapshot().record<QuizDraft>("quiz-draft:${task.id}")!!}
            assertTrue(saved.selections.first()!=0);assertEquals(5,saved.questions.size)
        }
    }
    @Test fun paperTimerContinuesWhenTheActivityStops() {
        ActivityScenario.launch(MainActivity::class.java).use {scenario->
            // 测试间隔离：上一个用例可能留下计时会话，先停服务并清偏好，保证从已知状态开始。
            app.stopService(Intent(app,StudyTimerService::class.java));Thread.sleep(250)
            StudyTimerService.task.value=null;StudyTimerService.seconds.value=0
            app.getSharedPreferences("study-timer",0).edit().clear().commit()
            scenario.onActivity{androidx.core.content.ContextCompat.startForegroundService(it,Intent(it,StudyTimerService::class.java).putExtra("task",runBlocking{app.repository.snapshot()}.tasks.first{it.date==java.time.LocalDate.now().toString()}.id))}
            rule.waitUntil(10000){StudyTimerService.task.value!=null}
            val task=runBlocking{app.repository.snapshot().tasks.first{it.date==LocalDate.now().toString()}}
            rule.waitUntil(10000){StudyTimerService.task.value==task.id}
            scenario.moveToState(Lifecycle.State.CREATED)
            Thread.sleep(11000)
            assertTrue(StudyTimerService.seconds.value>=10)
            app.startService(Intent(app,StudyTimerService::class.java).setAction("stop"))
            rule.waitUntil(10000){StudyTimerService.task.value==null}
            val s=runBlocking{app.repository.snapshot()}
            assertTrue(s.sessions.filter{it.taskId==task.id}.sumOf{it.seconds}>=10)
        }
    }
}
