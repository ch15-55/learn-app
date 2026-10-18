package cn.yanxu.study

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import java.time.LocalDate
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

class TaskQuizDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    @Test fun fiveQuestionsGradeSaveRestoreAndCanFillTheTaskSelfAssessment() {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        val app=ApplicationProvider.getApplicationContext<YanXuApp>()
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        runBlocking(Dispatchers.IO) {
            app.database.clearAllTables();app.repository.initialize(includePersonalSchedule=false)
            val s=app.repository.snapshot()
            app.repository.saveProfile(s.profile.copy(startDate=LocalDate.now().toString(),onboarded=true),s.goal)
            app.repository.dao.putAvailability((1..7).map{StudyAvailability("quiz-$it",it,0,1440)})
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(30000){rule.onAllNodesWithText("把今天，学扎实。").fetchSemanticsNodes().isNotEmpty()}
            val task=runBlocking(Dispatchers.IO){app.repository.snapshot().tasks.first{it.date==LocalDate.now().toString() && it.nodeId.startsWith("math")}}
            runBlocking(Dispatchers.IO){app.repository.bindSampleQuiz(task,"今天的数学知识点")}
            rule.waitUntil(10000){runBlocking(Dispatchers.IO){app.repository.questions(app.repository.snapshot(),task).size==5}}
            Thread.sleep(500);rule.waitForIdle()
            fun openQuiz(direct:Boolean=false) {
                rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(task.title))
                if(direct) {
                    rule.onNode(hasText("做5道题") and hasAnyAncestor(hasText(task.title))).performScrollTo().performClick()
                    return
                }
                rule.onNodeWithText(task.title).performClick()
                rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("知识点小测 · 5 题"))
            }
            openQuiz(direct=true)
            val questions=runBlocking(Dispatchers.IO){app.repository.questions(app.repository.snapshot(),task)}
            questions.forEachIndexed { index,q->
                rule.onNodeWithText("正确答案："+q.answers.joinToString("、"){('A'+it).toString()}).assertDoesNotExist()
                q.answers.forEach { answer->rule.onNodeWithText("${'A'+answer}. ${q.options[answer]}").performScrollTo().performClick() }
                if(index<4)rule.onNodeWithText("下一题").performClick()
            }
            rule.onNodeWithText("独立完成，未参考答案").performScrollTo().performClick()
            rule.onNodeWithText("提交测验").performClick()
            try {
                rule.waitUntil(30000){rule.onAllNodesWithText("答对 5 / 5 · 100%").fetchSemanticsNodes().isNotEmpty()}
            } catch(e:Throwable) {
                val roots=rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes()
                val dump=roots.joinToString("\n---\n"){it.config.toString()}
                throw AssertionError("测验结果未出现（roots=${roots.size}）：\n"+dump,e)
            }
            rule.onNodeWithContentDescription("关闭测验").performClick()
            rule.waitUntil(10000){rule.onAllNodesWithText("把今天，学扎实。").fetchSemanticsNodes().isNotEmpty()}
            openQuiz()
            rule.onNodeWithText("最近一次：5 / 5 · 100%").assertExists()
            rule.onNodeWithText("查看测验结果").performClick()
            rule.onNodeWithText("用于本次自评").performClick()
            rule.onNodeWithText("基础题正确率 100%").assertExists()
            val snapshot=runBlocking(Dispatchers.IO){app.repository.snapshot()}
            assertEquals(100,snapshot.attempts.single{it.taskId==task.id && it.mode in setOf("知识点小测","应用小测")}.accuracy)
            assertEquals("未开始",snapshot.tasks.first{it.id==task.id}.status)
        }
    }
}

