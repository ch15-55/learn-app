package cn.yanxu.study

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyViewModel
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
            DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
            app.database.clearAllTables();app.repository.initialize(includePersonalSchedule=false)
            val s=app.repository.snapshot()
            app.repository.saveProfile(s.profile.copy(startDate=LocalDate.now().toString(),onboarded=true),s.goal)
            app.repository.dao.putAvailability((1..7).map{StudyAvailability("quiz-$it",it,0,1440)})
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.waitUntil(30000){rule.onAllNodesWithText("把今天，学扎实。").fetchSemanticsNodes().isNotEmpty()}
            // 首页「做5道题」打开的是当天最早的未完成任务，不是数据库里第一条数学任务。
            val task=runBlocking(Dispatchers.IO){app.repository.snapshot().focusedTodayTask()}
            val heading=cn.yanxu.study.engine.StudyMaterials.focusHeading(task.customSource,task.title).first
            runBlocking(Dispatchers.IO){app.repository.bindSampleQuiz(task,"今天的数学知识点")}
            scenario.onActivity { ViewModelProvider(it)[StudyViewModel::class.java].refresh() }
            rule.waitUntil(15000){
                var ready=false
                scenario.onActivity { activity ->
                    val bound=ViewModelProvider(activity)[StudyViewModel::class.java].state.value?.record<TaskQuizBinding>("task-quiz:${task.id}")
                    ready=bound?.questions?.firstOrNull()?.id?.startsWith("bound:")==true
                }
                ready
            }
            rule.waitForIdle()
            fun openQuiz(direct:Boolean=false) {
                // 首页任务多时，"做5道题"/"查看测验结果"可能落在首屏之下：
                // 入口必须真实存在、能点开，只是不能假设它在首屏。
                val label=if(direct)"做5道题" else "查看测验结果"
                val lists=rule.onAllNodes(hasScrollToIndexAction())
                for(i in lists.fetchSemanticsNodes().indices.reversed()){
                    if(runCatching{lists[i].performScrollToNode(hasText(label))}.isSuccess)break
                }
                rule.onNodeWithText(label).performClick()
            }
            openQuiz(direct=true)
            val questions=runBlocking(Dispatchers.IO){app.repository.questions(app.repository.snapshot(),task)}
            questions.forEachIndexed { index,q->
                rule.onNodeWithText("正确答案："+q.answers.joinToString("、"){('A'+it).toString()}).assertDoesNotExist()
                q.answers.forEach { answer-> tapListed("${'A'+answer}. ${q.options[answer]}") }
                if(index<4)rule.onNodeWithText("下一题").performClick()
            }
            tapListed("独立完成，未参考答案")
            rule.waitForIdle()
            rule.onNodeWithText("提交测验").assertIsEnabled().performClick()
            try {
                rule.waitUntil(30000){rule.onAllNodesWithText("测验已保存", substring = true).fetchSemanticsNodes().isNotEmpty()}
            } catch(e:Throwable) {
                val roots=rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes()
                val dump=(0 until roots.size).joinToString("\n---\n"){i->rule.onAllNodes(androidx.compose.ui.test.isRoot())[i].printToString(Int.MAX_VALUE)}
                throw AssertionError("提交没有保存（roots=${roots.size}）：\n"+dump,e)
            }
            try {
                // 提交后直接进入可核对答案的复盘页；这是实际结果入口。
                // 同步修正（2.0.5）：按当前卷第5题的真实答案核对，不再硬编码“正确答案：A”。
                rule.waitUntil(30000){rule.onAllNodesWithText("用于本次自评").fetchSemanticsNodes().isNotEmpty()}
                rule.onNodeWithText("正确答案："+questions[4].answers.joinToString("、"){('A'+it).toString()}).assertExists()
            } catch(e:Throwable) {
                val roots=rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes()
                val dump=(0 until roots.size).joinToString("\n---\n"){i->rule.onAllNodes(androidx.compose.ui.test.isRoot())[i].printToString(Int.MAX_VALUE)}
                throw AssertionError("测验已保存但结果未出现（roots=${roots.size}）：\n"+dump,e)
            }
            rule.onNodeWithContentDescription("关闭测验").performClick()
            rule.waitUntil(10000){rule.onAllNodesWithText("把今天，学扎实。").fetchSemanticsNodes().isNotEmpty()}
            // 从首页主任务卡重新进入同一任务；任务页用稳定文案显示已提交结果。
            rule.onAllNodesWithText(heading).onFirst().performScrollTo().performClick()
            rule.waitUntil(10000){rule.onAllNodesWithText("知识点小测 · 5 题").fetchSemanticsNodes().isNotEmpty()}
            rule.onNodeWithText("最近一次：5 / 5 · 100%").assertExists()
            rule.onNodeWithText("查看测验结果").performScrollTo().performClick()
            rule.onNodeWithText("用于本次自评").performClick()
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("基础题正确率 100%"))
            rule.onNodeWithText("基础题正确率 100%").assertExists()
            val snapshot=runBlocking(Dispatchers.IO){app.repository.snapshot()}
            assertEquals(100,snapshot.attempts.single{it.taskId==task.id && it.mode in setOf("知识点小测","应用小测")}.accuracy)
            // 同步修正（2.0.5）：F09 统一入口后进入任务页即自动计时，状态为“学习中”而非“未开始”。
            assertEquals("学习中",snapshot.tasks.first{it.id==task.id}.status)
        }
    }

    /** 选项在测验对话框的懒列表里。先等到真实文案出现或被滚出来，再点这一行。 */
    private fun tapListed(label: String) {
        val matcher = hasText(label, substring = true)
        rule.waitUntil(15000) {
            val lists = rule.onAllNodes(hasScrollToIndexAction())
            val revealed = lists.fetchSemanticsNodes().indices.reversed().any { index ->
                runCatching { lists[index].performScrollToNode(matcher) }.isSuccess
            }
            revealed || rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
        val clickable = rule.onAllNodes(matcher and hasClickAction())
        if (clickable.fetchSemanticsNodes().isNotEmpty()) clickable.onFirst().performClick()
        else rule.onNode(matcher).performClick()
    }
}

