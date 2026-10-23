package cn.yanxu.study

import android.content.Intent
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.StudyMaterials
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.time.LocalDate

/** 从真实“确认并完成”入口验证纸书小节推进，而不是手工构造 sectionIndex。 */
class BookEntryDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private val today=LocalDate.now()
    private lateinit var knowledgeTitle: String

    @Before fun seed() {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        runBlocking(Dispatchers.IO) {
            DeviceGuard.requireOwnedEmulator()  // A07：清库前必须先确认设备归属
            app.database.clearAllTables();val repo=app.repository;repo.initialize()
            val s=repo.snapshot();repo.saveProfile(s.profile.copy(startDate=today.toString(),onboarded=true),s.goal)
            repo.dao.clearAvailability();repo.dao.putAvailability((1..7).map{StudyAvailability("book-$it",it,0,1440)})
            val node=s.nodes.first{it.id=="cs-118"};val material=StudyMaterials.assignment(node,25,1)
            knowledgeTitle=node.title
            repo.dao.putTasks(listOf(LearningTask("book-entry",node.id,today.toString(),material.title,25,"理解",customSource=material.text)))
            // 真实用户先做完五题小测，再在完成对话框确认小节完成。
            repo.dao.putAttempts(listOf(PracticeAttempt("seed-quiz","book-entry",node.id,today.toString(),80,0,"知识点小测")))
        }
    }

    private fun openBookEntry(): ActivityScenario<MainActivity> {
        val intent=Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK, "book-entry")
        val scenario=ActivityScenario.launch<MainActivity>(intent)
        rule.waitUntil(30000){rule.onAllNodesWithText("学习任务").fetchSemanticsNodes().isNotEmpty()}
        rule.waitUntil(15000){rule.onAllNodesWithText(knowledgeTitle, substring=true).fetchSemanticsNodes().isNotEmpty()}
        rule.waitUntil(15000){app.getSharedPreferences("study-timer",0).getString("task","")=="book-entry"}
        val cursor=runBlocking{app.repository.snapshot().progress("cs-118").sectionIndex}
        assertEquals("提交前应停在「$knowledgeTitle」这一节",0,cursor)
        return scenario
    }

    @Test fun normalFinishDialogAdvancesBookSectionAndPlansNextOne() {
        openBookEntry().use {
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("全部独立完成"))
            rule.onNodeWithText("全部独立完成").performScrollTo().performClick()
            rule.onNodeWithText("提交本次学习").performScrollTo().performClick()
            rule.onNodeWithText("本次最后完成的题号（未做填0）").performTextReplacement("2")
            rule.onNodeWithText("下次接着读的章节 / 页码 / 段句").performTextReplacement("1.2 p22")
            rule.onNode(isToggleable() and hasAnyAncestor(isDialog())).performScrollTo().performClick()
            rule.onNodeWithText("确认并完成").performClick()
            val deadline=System.currentTimeMillis()+15000
            var progressed=runBlocking{app.repository.snapshot().progress("cs-118")}
            while(progressed.sectionIndex!=1 && System.currentTimeMillis()<deadline){
                Thread.sleep(200);progressed=runBlocking{app.repository.snapshot().progress("cs-118")}
            }
            assertEquals("保存后游标与完成标记：$progressed",1,progressed.sectionIndex)
        }
        val saved=runBlocking{app.repository.snapshot().progress("cs-118")}
        assertEquals("1.1 完成后游标应到下一节",1,saved.sectionIndex)
        assertFalse("还有 1.2 未完成，不能把整个节点标完成",saved.sectionFinished)
        val planned=runBlocking{
            val repo=app.repository
            // 2026-10-23 起周末是拓展日：考研主线不再排在周六周日，
            // 所以"下一次"按下一个**工作日**算，不能默认是明天。
            var next=today.plusDays(1)
            while(next.dayOfWeek.value>=6){next=next.plusDays(1)}
            repo.plan(next,now=next.atStartOfDay())
            repo.snapshot().tasks.filter{it.date>=next.toString() && it.nodeId=="cs-118"}
        }
        assertTrue("下一次应安排 1.2，而不是跳过该节点：${planned.map{it.date to it.customSource}}",planned.any{it.customSource.contains("1.2")})
    }

    @Test fun savingTheBookmarkAgainDoesNotSkipTheNextSection() {
        openBookEntry().use {
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("全部独立完成"))
            rule.onNodeWithText("全部独立完成").performScrollTo().performClick()
            rule.onNodeWithText("提交本次学习").performScrollTo().performClick()
            rule.onNodeWithText("本次最后完成的题号（未做填0）").performTextReplacement("2")
            rule.onNodeWithText("下次接着读的章节 / 页码 / 段句").performTextReplacement("1.2 p22")
            rule.onNode(isToggleable() and hasAnyAncestor(isDialog())).performScrollTo().performClick()
            rule.onNodeWithText("确认并完成").performClick()
            val deadline=System.currentTimeMillis()+15000
            var progressed=runBlocking{app.repository.snapshot().progress("cs-118")}
            while(progressed.sectionIndex!=1 && System.currentTimeMillis()<deadline){
                Thread.sleep(200);progressed=runBlocking{app.repository.snapshot().progress("cs-118")}
            }
            assertEquals(1,progressed.sectionIndex)
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("我的书签 · 接着读的位置"))
            rule.onNodeWithText("我的书签 · 接着读的位置").performClick()
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("接着读的位置：章节 / 页码 / 段句"))
            rule.onNodeWithText("接着读的位置：章节 / 页码 / 段句").performTextReplacement("1.2 p30")
            rule.waitForIdle()
            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("保存书签"))
            rule.onNodeWithText("保存书签").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick){it()}
            // 2.0.x 的书签提示改为区分配卷状态；只要求真实保存成功，再继续核对页码与下一节。
            try { rule.waitUntil(15000){rule.onAllNodesWithText("书签已保存", substring = true).fetchSemanticsNodes().isNotEmpty()} }
            catch(e:Throwable){ throw AssertionError(rule.onRoot().printToString(Int.MAX_VALUE),e) }
            val deadline2=System.currentTimeMillis()+15000
            var again=runBlocking{app.repository.snapshot().progress("cs-118")}
            while(again.locator!="1.2 p30" && System.currentTimeMillis()<deadline2){
                Thread.sleep(200);again=runBlocking{app.repository.snapshot().progress("cs-118")}
            }
            assertEquals("1.2 p30",again.locator)
            assertEquals("改页码再保存不能跳过 1.2",1,again.sectionIndex)
            assertFalse(again.sectionFinished)
        }
    }
}



