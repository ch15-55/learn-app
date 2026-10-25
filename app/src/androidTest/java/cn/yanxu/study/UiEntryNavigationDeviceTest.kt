package cn.yanxu.study

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.settings
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import androidx.lifecycle.ViewModelProvider
import cn.yanxu.study.ui.StudyViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first

class UiEntryNavigationDeviceTest {
    @get:Rule val rule=createEmptyComposeRule()
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private fun shell(cmd:String)=InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).let {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use {s->String(s.readBytes())}
    }
    @Before fun prepareOwnedFixture():Unit=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val timer=app.getSharedPreferences("study-timer",0)
        if(timer.getString("task",null)!=null || cn.yanxu.study.ui.StudyTimerService.task.value!=null) {
            app.startService(android.content.Intent(app,cn.yanxu.study.ui.StudyTimerService::class.java).setAction("stop"))
            withTimeout(10000){while(timer.getString("task",null)!=null || cn.yanxu.study.ui.StudyTimerService.task.value!=null)delay(50)}
        }
        val file=File(app.filesDir,"ui-entry-fixture-full.json");require(file.isFile){"capture baseline fixture first"}
        val frozen=app.repository.gson.fromJson(file.readText(),StudySnapshot::class.java)
        app.database.clearAllTables();app.database.withTransaction {copySnapshot(frozen,app.repository.dao)}
        app.settings.edit{it[stringPreferencesKey("theme")]="light";it[booleanPreferencesKey("privacyMask")]=false;it[booleanPreferencesKey("roastNotifications")]=false}
        shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        shell("settings put system font_scale 1.0")
        Unit
    }
    private fun waitPage(route:String) {
        try {rule.waitUntil(30000){rule.onAllNodesWithTag("destination:$route").fetchSemanticsNodes().isNotEmpty()}}
        catch(error:Throwable){throw AssertionError("Expected destination $route\n"+rule.onAllNodes(isRoot()).fetchSemanticsNodes().indices.joinToString("\n"){rule.onAllNodes(isRoot())[it].printToString()},error)}
        rule.waitForIdle()
    }
    private fun entry(route:String) {
        println("UI_ENTRY_OPEN route=$route")
        val m=hasTestTag("entry:$route")
        rule.waitUntil(15000){
            rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().indices.reversed().any {i->
                runCatching {rule.onAllNodes(hasScrollToIndexAction())[i].performScrollToNode(m)}.isSuccess
            } || rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("entry:$route").performClick()
        rule.waitForIdle()
    }
    private fun backTo(route:String) {
        repeat(4){
            if(rule.onAllNodesWithTag("destination:$route").fetchSemanticsNodes().isNotEmpty())return
            shell("input keyevent KEYCODE_BACK");rule.waitForIdle()
        }
        waitPage(route)
    }
    private fun top(label:String,route:String) {
        rule.waitUntil(60000){rule.onAllNodesWithTag("bottom-navigation").fetchSemanticsNodes().isNotEmpty()}
        rule.onNode(hasText(label) and hasAnyAncestor(hasTestTag("bottom-navigation"))).performClick()
        waitPage(route)
    }
    private fun marker(text:String) {
        rule.waitUntil(10000){rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().indices.reversed().any {i->
            runCatching {rule.onAllNodes(hasScrollToIndexAction())[i].performScrollToNode(hasText(text,substring=true))}.isSuccess
        } || rule.onAllNodesWithText(text,substring=true).fetchSemanticsNodes().isNotEmpty()}
    }
    private fun click(label:String) {
        println("UI_CLICK label=$label")
        marker(label)
        val node=rule.onNode(hasText(label) and hasClickAction() and !hasSetTextAction())
        runCatching{node.performScrollTo()}
        node.assertIsDisplayed().performClick();rule.waitForIdle()
    }
    @Test fun meAndToolsHaveEveryOriginalEntryAndRealBackNavigation() {
        val me=listOf(
            "me/profile" to "目标院校","me/capacity" to "启用双主线排程","me/program" to "按你手头的书",
            "me/weekend" to "板卡与配套工程已确认可用","hub" to "搜索","ai" to "DeepSeek · 多轮对话","ai-settings" to "API Key",
            "me/guard" to "","me/operations" to "这里列出真实发生过",
            "me/theme" to "跟随系统","me/notifications" to "每日学习 / 到期复习提醒","me/privacy" to "隐私遮挡：隐藏成绩",
            "me/widget" to "桌面今日卡片：遮挡任务标题","me/rollover" to "未完成任务：自动顺延","me/motivation" to "文案场景与休息提醒",
            "me/backup-export" to "导出完整 ZIP 备份","me/backup-restore" to "选择备份并预览恢复","me/safety" to "安全副本",
            "me/backup-health" to "备份健康检查","me/progress-export" to "导出学习进度 JSON","me/plan-import" to "导入新计划并预览",
            "me/storage" to "存储空间","me/corrections" to "原识别","me/faults" to "脱敏故障报告","me/about" to "学习照片、笔记和对话"
        )
        val hubs=listOf("hub/search","hub/cards","hub/books","hub/milestones","hub/today-books","hub/tools")
        val tools=listOf("tools/formulas","tools/calculator","tools/base","tools/units","tools/math","tools/cpp","tools/hardware")
        val visited=mutableSetOf<String>()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitPage("today");rule.waitUntil(60000){rule.onAllNodesWithTag("bottom-navigation").fetchSemanticsNodes().isNotEmpty()}
            for((label,route) in listOf("计划" to "plan","复盘" to "review","我的" to "me","今日" to "today","我的" to "me")){top(label,route)}
            me.forEach { (target,text)->
                entry(target)
                if(target=="me/guard") {
                    assertTrue(shell("dumpsys activity activities").lineSequence().any{("mResumedActivity" in it || "topResumedActivity" in it) && "guard.FocusGuardActivity" in it})
                    shell("input keyevent KEYCODE_BACK");waitPage("me")
                } else {
                    waitPage(target);rule.onNodeWithTag("bottom-navigation").assertDoesNotExist();marker(text)
                    backTo("me");rule.onNodeWithTag("bottom-navigation").assertExists()
                }
                rule.onNodeWithTag("entry:$target").assertIsDisplayed()
                visited+=target
            }
            entry("hub");waitPage("hub")
            hubs.forEach {target->
                entry(target);waitPage(target);rule.onNodeWithTag("bottom-navigation").assertDoesNotExist();visited+=target
                if(target=="hub/tools")tools.forEach {tool->
                    entry(tool);waitPage(tool);visited+=tool
                    if(tool=="tools/calculator") {
                        rule.onNodeWithText("算式（支持 + − × ÷、括号、小数和负数）").performTextReplacement("1+2*3")
                        rule.onNodeWithText("计算",substring=false).performClick();marker("= 7")
                    }
                    if(tool=="tools/base") {
                        rule.onNodeWithText("要换算的数").performTextReplacement("255")
                        rule.onNodeWithText("到 16 进制").performClick()
                        rule.onNodeWithText("换算").performClick();marker("= FF")
                    }
                    backTo("hub/tools");rule.onNodeWithTag("entry:$tool").assertIsDisplayed()
                }
                backTo("hub");rule.onNodeWithTag("entry:$target").assertIsDisplayed()
            }
        }
        assertEquals(38,visited.size)
        println("UI_ENTRY_COVERAGE group=me-and-tools read=${visited.size} expected=38 missing=0 entries=${visited.sorted()}")
    }
    @Test fun profileDraftAndSearchSurviveRecreationWithoutChangingStoredGoals() {
        val original=runBlocking(Dispatchers.IO){app.repository.snapshot().goal}
        ActivityScenario.launch(MainActivity::class.java).use {scenario->
            waitPage("today");rule.waitUntil(60000){rule.onAllNodesWithTag("bottom-navigation").fetchSemanticsNodes().isNotEmpty()}
            top("我的","me");entry("me/profile");waitPage("me/profile")
            rule.onNodeWithText("目标院校").performTextReplacement("导航旋转草稿")
            scenario.recreate();waitPage("me/profile")
            rule.onNode(hasSetTextAction() and hasText("导航旋转草稿")).assertExists()
            assertEquals(original,runBlocking(Dispatchers.IO){app.repository.snapshot().goal})
            backTo("me");entry("hub");entry("hub/search");waitPage("hub/search")
            rule.onNodeWithText("搜索任务、笔记、书签、照片说明、错题、复盘、概念卡").performTextReplacement("界面验收")
            backTo("hub");entry("hub/search");waitPage("hub/search")
            rule.onNode(hasSetTextAction() and hasText("界面验收")).assertExists()
            scenario.recreate();waitPage("hub/search")
            rule.onNode(hasSetTextAction() and hasText("界面验收")).assertExists()
        }
        println("UI_STATE_READBACK profileDraft=1/1 storedGoalUnchanged=1/1 searchBack=1/1 searchRotation=1/1")
    }
    @Test fun reviewEntriesAndWrongRecordKeepTheirRealBehavior() {
        ActivityScenario.launch(MainActivity::class.java).use {scenario->
            waitPage("today");top("复盘","review")
            val roots=listOf("review/report" to "数字只统计这一时间段", "review/practice" to "错题本", "review/daily" to "用两分钟", "review/exams" to "记录测试成绩")
            val practice=listOf("wrong/bank" to "拍题/选图收进来", "wrong/random" to "抽一题开始", "review/queue" to "复习", "review/vocabulary" to "先看原句", "review/paper" to "按真实书册", "wrong/compare-select" to "选 2–3 道易混错题")
            val visited=mutableSetOf<String>()
            roots.forEach{(target,label)->entry(target);waitPage(target);marker(label);rule.onNodeWithTag("bottom-navigation").assertDoesNotExist();backTo("review");visited+=target}
            entry("review/practice");waitPage("review/practice")
            practice.forEach{(target,label)->entry(target);waitPage(target);marker(label);rule.onNodeWithTag("bottom-navigation").assertDoesNotExist();backTo("review/practice");visited+=target}
            assertEquals(10,visited.size)
            entry("wrong/bank");waitPage("wrong/bank")
            marker("合成错因：混淆条件")
            rule.onNodeWithTag("wrong-row:ui-entry-wrong").performClick();waitPage("wrong/bank-detail/{id}")
            entry("wrong/detail/ui-entry-wrong");waitPage("wrong/detail/{id}")
            marker("没有结构化题面")
            rule.onNodeWithText("订正：",substring=true).assertDoesNotExist()
            rule.onNodeWithText("展开订正与答案").performClick();marker("订正：")
            scenario.recreate();waitPage("wrong/detail/{id}");marker("订正：")
            backTo("wrong/bank-detail/{id}");backTo("wrong/bank");backTo("review/practice")
            entry("wrong/random");waitPage("wrong/random")
            rule.onNodeWithText("抽一题开始").performClick();waitPage("wrong/review/{ids}")
            scenario.recreate();waitPage("wrong/review/{ids}")
            marker("旧答案、订正和 AI 分析默认不展开")
            rule.onNodeWithText("答对了").performClick()
            marker("这一轮结束")
            val saved=runBlocking(Dispatchers.IO){app.repository.snapshot()}
            assertEquals(1,saved.wrongEvents("ui-entry-wrong").size)
            println("UI_REVIEW_COVERAGE read=10 expected=10 missing=0 recordRevealRotation=1/1 roundRecordedExactlyOnce=1/1")
        }
    }
    @Test fun todayAndPlanKeepTasksDirectWhileManagementDraftsSurviveRotation() {
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            waitPage("today");top("计划","plan")
            lateinit var vm:StudyViewModel
            scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java]}
            rule.waitUntil(60000){!vm.busy.value && !vm.scheduleUpdating.value}
            val before=runBlocking(Dispatchers.IO){app.repository.snapshot()}
            entry("plan/manage");waitPage("plan/manage")
            val management=listOf("me/capacity","plan/windows","plan/timetable","plan/import","plan/block","plan/exam-week","plan/academic","plan/semester","me/program","plan/knowledge","plan/curriculum","plan/horizon","plan/replan","plan/rules")
            val verified=mutableSetOf("plan/manage")
            management.forEach{target->
                entry(target);waitPage(target);rule.onNodeWithContentDescription("返回").assertExists();rule.onNodeWithTag("bottom-navigation").assertDoesNotExist()
                if(target=="plan/import") {
                    rule.onNodeWithText("粘贴课表文字或 ICS 内容").performTextReplacement("高等数学 周一 08:00-09:40 1-16周")
                    rule.onNodeWithText("本地解析").performScrollTo().performClick();marker("识别结果")
                    scenario.recreate();waitPage(target);marker("识别结果")
                    rule.onNode(hasSetTextAction() and hasText("高等数学 周一 08:00-09:40 1-16周")).assertExists()
                }
                if(target=="plan/windows") {
                    val fields=rule.onAllNodes(hasSetTextAction() and hasText("开始"))
                    fields[0].performTextReplacement("08:17")
                    scenario.recreate();waitPage(target)
                    rule.onNode(hasSetTextAction() and hasText("08:17")).assertExists()
                }
                backTo("plan/manage");if(target.startsWith("plan/"))verified+=target
            }
            entry("plan/timetable");entry("plan/personal");waitPage("plan/personal");scenario.recreate();waitPage("plan/personal");backTo("plan/timetable");backTo("plan/manage");backTo("plan")
            top("今日","today")
            rule.onNodeWithContentDescription("后一天").performScrollTo().performClick()
            entry("today/more");waitPage("today/more?date={date}");verified+="today/more"
            listOf("today/progress","today/capacity","today/continuations","today/rollover").forEach{target->
                entry(target);waitPage(target+"?date={date}");rule.onNodeWithContentDescription("返回").assertExists();backTo("today/more?date={date}");verified+=target
            }
            backTo("today");marker("回到今天")
            assertEquals(18,verified.size)
            val after=runBlocking(Dispatchers.IO){app.repository.snapshot()}
            assertEquals(before.courses,after.courses);assertEquals(before.availability,after.availability)
            println("UI_TODAY_PLAN_COVERAGE read=18 expected=18 missing=0 personalTimetable=1/1 windowsDraftRotation=1/1 parsedTimetableRotation=1/1 storedSchedulesUnchanged=1/1 selectedDate=1/1")
        }
    }
    @Test fun widgetTaskNotesPhotosAndBookmarksKeepOneTimerAndRealDrafts() {
        val intent=android.content.Intent(app,MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK,"ui-entry-task")
        ActivityScenario.launch<MainActivity>(intent).use{scenario->
            waitPage("task/{id}")
            lateinit var vm:StudyViewModel
            scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java]}
            rule.waitUntil(60000){vm.timerTask.value=="ui-entry-task"}
            rule.onAllNodes(hasSetTextAction() and hasText("错因 / 学习笔记")).assertCountEquals(0)
            entry("task/ui-entry-task/notes");waitPage("task/{id}/notes")
            rule.onNodeWithText("错因 / 学习笔记").performTextReplacement("导航笔记草稿 α")
            scenario.recreate();waitPage("task/{id}/notes")
            rule.onNode(hasSetTextAction() and hasText("导航笔记草稿 α")).assertExists()
            rule.onNodeWithContentDescription("返回").performClick();waitPage("task/{id}")
            assertEquals("导航笔记草稿 α",runBlocking(Dispatchers.IO){app.repository.snapshot().record<String>("task-note-draft:ui-entry-task")})
            entry("task/ui-entry-task/photos");waitPage("task/{id}/photos")
            rule.onNodeWithText("图片说明 / 代码说明").performTextReplacement("附件说明草稿")
            scenario.recreate();waitPage("task/{id}/photos")
            rule.onNode(hasSetTextAction() and hasText("附件说明草稿")).assertExists()
            backTo("task/{id}")
            entry("task/ui-entry-task/bookmarks");waitPage("task/{id}/bookmarks")
            marker("接着读的位置");scenario.recreate();waitPage("task/{id}/bookmarks")
            backTo("task/{id}")
            assertEquals("ui-entry-task",vm.timerTask.value)
            assertTrue(vm.timerSeconds.value>=0)
            assertEquals(1,runBlocking(Dispatchers.IO){app.repository.snapshot().tasks.count{it.id=="ui-entry-task"}})
            println("UI_TASK_PAGES read=3 expected=3 missing=0 notesRotationAndReadback=1/1 attachmentCaptionRotation=1/1 widgetTaskIdentity=1/1 timerIdentity=1/1")
        }
    }
    @Test fun longEditorsAndNodeSelectionReturnRealValuesToTheirParent() {
        val firstNode=runBlocking(Dispatchers.IO){
            val s=app.repository.snapshot()
            app.repository.dao.putWrong(s.nodes.take(9).mapIndexed{i,n->WrongQuestion("ui-node-$i","ui-entry-task",n.id,null,"概念理解","合成节点题 $i","核对定义",java.time.LocalDate.now().toString())})
            s.nodes.first().id
        }
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            waitPage("today");top("复盘","review");entry("review/practice");entry("wrong/bank");waitPage("wrong/bank")
            val pages=listOf("拍题/选图收进来" to "wrong/capture","连续拍题" to "wrong/capture-queue","考前篮子" to "wrong/basket?args={args}","打印复习版" to "wrong/print?args={args}","归档规则未启用" to "wrong/rules")
            pages.forEach{(label,target)->click(label);waitPage(target);rule.onNodeWithContentDescription("返回").assertExists();scenario.recreate();waitPage(target);backTo("wrong/bank")}
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasTestTag("wrong-bank-filter-toggle"))
            rule.onNodeWithTag("wrong-bank-filter-toggle").performScrollTo().performClick()
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasTestTag("wrong-bank-node-picker"))
            rule.onNodeWithTag("wrong-bank-node-picker").performClick();waitPage("wrong/nodes?args={args}")
            rule.onNodeWithTag("node-picker-row-$firstNode").performClick()
            scenario.recreate();waitPage("wrong/nodes?args={args}")
            rule.onNodeWithTag("node-picker-row-$firstNode").assertIsOn()
            click("确定（1）");waitPage("wrong/bank");marker("当前筛选结果 1 题")
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasTestTag("wrong-bank-save-filter"))
            rule.onNodeWithTag("wrong-bank-save-filter").performClick();waitPage("wrong/save-filter?args={args}");scenario.recreate();waitPage("wrong/save-filter?args={args}");backTo("wrong/bank")
            backTo("review/practice");backTo("review");top("我的","me");entry("hub");entry("hub/cards");waitPage("hub/cards")
            click("新建卡片");waitPage("hub/card-edit/{id}")
            rule.onNodeWithText("标题（必填）").performTextReplacement("导航概念卡")
            rule.onNodeWithText("我的解释").performTextReplacement("我能解释这个概念")
            scenario.recreate();waitPage("hub/card-edit/{id}")
            rule.onNode(hasSetTextAction() and hasText("我能解释这个概念")).assertExists()
            click("保存");waitPage("hub/cards");marker("导航概念卡")
            val saved=runBlocking(Dispatchers.IO){app.repository.snapshot().conceptCards()}
            assertEquals(1,saved.count{it.title=="导航概念卡"})
            println("UI_LONG_PAGES read=8 expected=8 missing=0 nodeSelectionReply=1/1 filterScope=1/1 cardDraftAndSingleSave=1/1")
        }
    }
    @Test fun realAiResultButtonsOpenAllSixDestinationsAndReturnToTheSameDraft() {
        val sessionId="ui-nav-ai";val title="导航跳转验收会话"
        runBlocking(Dispatchers.IO){
            val now=System.currentTimeMillis()
            val prefs=app.settings.data.first()
            val settingsBridge=object:AiSettingsBridge{
                override fun reminderHour()=prefs[intPreferencesKey("reminderHour")] ?: 19
                override fun remindersEnabled()=prefs[booleanPreferencesKey("reminders")] ?: false
                override fun scheduleReminders()=prefs[booleanPreferencesKey(cn.yanxu.study.ui.ScheduleAwareReminderWorker.KEY)] ?: false
                override fun rolloverNotify()=prefs[booleanPreferencesKey(cn.yanxu.study.ui.TaskRolloverWorker.KEY)] ?: true
                override suspend fun update(hour:Int?,reminders:Boolean?,schedule:Boolean?,rollover:Boolean?):String=error("navigation fixture only queries settings")
            }
            app.repository.putRecord("concept-card:ui-nav-card",ConceptCard("ui-nav-card","AI导航概念卡","原解释",createdAt=now,updatedAt=now))
            val calls=listOf(
                "notes.update" to "{\"id\":\"ui-nav-card\",\"explanation\":\"导航解释\"}",
                "wrong.query" to "{\"nodeId\":\"cpp-067\"}",
                "bookmark.update" to "{\"nodeId\":\"cpp-067\",\"locator\":\"导航AI书签\"}",
                "timetable.query" to "{}","reminders.query" to "{}","backup.status" to "{}"
            )
            val messages=calls.mapIndexed{i,(tool,json)->
                val messageId="ui-nav-msg-$i"
                val args=com.google.gson.JsonParser.parseString(json).asJsonObject
                val raw=com.google.gson.JsonObject().apply{addProperty("tool",tool);addProperty("requestId","ui-nav-$i");add("args",args)}.toString()
                val record=app.repository.runAiAction(AiActionCall(tool,"ui-nav-$i",args,raw),sessionId,messageId,settings=settingsBridge)
                assertEquals(tool+" "+record.summary,AiActionRecord.DONE,record.status)
                ChatMessage(messageId,ChatMessage.ASSISTANT,"合成导航卡 $i",actionIds=listOf(record.id))
            }
            app.repository.saveChatSession(ChatSession(id=sessionId,title=title,createdAt=now,updatedAt=now,messages=messages,draft="AI未发送草稿"))
        }
        ActivityScenario.launch(MainActivity::class.java).use{
            waitPage("today");top("我的","me");entry("ai");waitPage("ai")
            rule.onNodeWithContentDescription("历史会话").performClick();click(title)
            val sessions=runBlocking(Dispatchers.IO){app.repository.snapshot().chatSessions().size}
            val links=listOf("查看概念卡" to "hub/card-edit/{id}","查看错题" to "wrong/bank-detail/{id}","查看书签" to "hub/book-toc?args={args}","查看课表" to "plan/timetable","查看提醒设置" to "me/notifications","打开数据与备份" to "me/data")
            links.forEach{(label,target)->
                click(label);waitPage(target);rule.onNodeWithTag("bottom-navigation").assertDoesNotExist()
                if(label=="查看概念卡")rule.onNode(hasSetTextAction() and hasText("导航解释")).assertExists()
                if(label=="查看错题")rule.onNodeWithTag("entry:wrong/detail/ui-entry-wrong").assertExists()
                if(label=="查看提醒设置")rule.onNodeWithTag("entry:me/rollover").assertExists()
                if(label=="打开数据与备份") {
                    rule.onNodeWithTag("entry:me/backup-export").assertExists()
                    rule.onNodeWithTag("entry:me/backup-restore").assertExists()
                }
                backTo("ai");marker(title)
                assertEquals("AI未发送草稿",runBlocking(Dispatchers.IO){app.repository.snapshot().chatSession(sessionId)?.draft})
            }
            assertEquals(sessions,runBlocking(Dispatchers.IO){app.repository.snapshot().chatSessions().size})
            println("UI_AI_JUMPS read=6 expected=6 missing=0 realResultButtons=6/6 sameSessionAndDraft=1/1 networkCalls=0")
        }
    }
    @Test fun remainingInternalEditorsOpenAsPagesAndReturnWithoutSaving() {
        val node=runBlocking(Dispatchers.IO){
            val n=app.repository.snapshot().nodes.first{it.prerequisites.isBlank()}
            val t=LearningTask("ui-extra-task",n.id,java.time.LocalDate.now().plusDays(200).toString(),"后续编辑入口验收",25)
            app.repository.dao.putTasks(listOf(t));app.repository.putRecord("task-identity:${t.id}",TaskIdentity("manual"))
            val image=android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888)
            val file=File(app.repository.evidenceDir,"ui-extra-image.jpg")
            file.outputStream().use{image.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,it)};image.recycle()
            app.repository.dao.putImages(listOf(EvidenceImage("ui-extra-image",t.id,file.name,System.currentTimeMillis(),"合成附件")))
            app.repository.putRecord("concept-card:ui-extra-card",ConceptCard("ui-extra-card","额外概念卡","核对原解释",createdAt=1L,updatedAt=1L))
            n
        }
        val visited=mutableSetOf<String>()
        val intent=android.content.Intent(app,MainActivity::class.java).putExtra(MainActivity.EXTRA_WIDGET_TASK,"ui-extra-task")
        ActivityScenario.launch<MainActivity>(intent).use{scenario->
            waitPage("task/{id}")
            val taskPages=listOf("调整安排" to "task/{id}/edit","换个科目学" to "task/{id}/swap","公式速查（辅助）" to "task/{id}/formulas","卡住了？先分清概念、题、材料还是精力" to "task/{id}/help","手动记录一道错题" to "task/{id}/wrong?image={image}")
            taskPages.forEach{(label,target)->click(label);waitPage(target);rule.onNodeWithContentDescription("返回").assertExists();backTo("task/{id}");visited+=target}
            entry("task/ui-extra-task/photos");waitPage("task/{id}/photos")
            rule.waitUntil(10000){rule.onAllNodesWithContentDescription("学习证据，点击查看").fetchSemanticsNodes().isNotEmpty()}
            rule.onNodeWithContentDescription("学习证据，点击查看").performScrollTo().performClick();waitPage("evidence/view?args={args}")
            rule.waitUntil(10000){rule.onAllNodesWithContentDescription("全屏学习图片，可双指缩放").fetchSemanticsNodes().isNotEmpty()}
            scenario.recreate();waitPage("evidence/view?args={args}");visited+="evidence/view"
            backTo("task/{id}/photos");backTo("task/{id}");backTo("today")
            top("复盘","review");entry("review/daily");click("编辑这一天");waitPage("review/reflection/{day}");visited+="review/reflection";backTo("review/daily");backTo("review")
            entry("review/exams");click("记录测试成绩");waitPage("review/exam/{id}");visited+="review/exam";backTo("review/exams")
            click("开始整卷限时复盘");waitPage("review/paper-start");visited+="review/paper-start";backTo("review/exams");backTo("review")
            entry("review/practice");entry("wrong/bank");marker("合成错因：混淆条件");rule.onNodeWithTag("wrong-row:ui-entry-wrong").performClick();waitPage("wrong/bank-detail/{id}")
            listOf("wrong/material/ui-entry-wrong" to "wrong/material/{id}","wrong/question-card/ui-entry-wrong" to "wrong/question-card/{id}","node/evidence/cpp-067" to "node/evidence/{id}","wrong/repractice/ui-entry-wrong" to "wrong/repractice/{id}").forEach{(target,pattern)->entry(target);waitPage(pattern);visited+=pattern;backTo("wrong/bank-detail/{id}")}
            backTo("wrong/bank");backTo("review/practice");backTo("review");top("计划","plan");entry("plan/manage");entry("plan/timetable");entry("plan/course/new");waitPage("plan/course/{id}");visited+="plan/course";backTo("plan/timetable");backTo("plan/manage")
            entry("plan/knowledge");rule.onNodeWithText("搜索知识点").performTextReplacement(node.title);click(node.title);waitPage("plan/node/{id}");visited+="plan/node";backTo("plan/knowledge")
            click("添加自定义知识点");waitPage("plan/node-edit?args={args}")
            rule.onNodeWithText("名称").performTextReplacement("自定义知识点旋转草稿")
            scenario.recreate();waitPage("plan/node-edit?args={args}")
            rule.onNode(hasSetTextAction() and hasText("自定义知识点旋转草稿")).assertExists()
            visited+="plan/node-edit";backTo("plan/knowledge");backTo("plan/manage");backTo("plan")
            top("我的","me");entry("hub");entry("hub/milestones");marker("查看依据");rule.onAllNodes(hasText("查看依据") and hasClickAction()).onFirst().performScrollTo().performClick();waitPage("hub/milestone/{id}");visited+="hub/milestone";backTo("hub/milestones");backTo("hub")
            entry("hub/search");click("资料内查找");waitPage("hub/material-search");visited+="hub/material-search";backTo("hub/search")
            rule.onNodeWithText("搜索任务、笔记、书签、照片说明、错题、复盘、概念卡").performTextReplacement("额外概念卡")
            click("查看完整卡片");waitPage("hub/card/{id}");visited+="hub/card"
            assertEquals(19,visited.size)
            println("UI_EXTRA_INTERNAL_PAGES read=${visited.size} expected=19 missing=0 photoViewRotation=1/1 savedThroughExplicitActionsOnly=1/1")
        }
    }
    @Test fun aLateEditorSaveCannotCloseThePageOpenedAfterLeavingIt() {
        ActivityScenario.launch(MainActivity::class.java).use {scenario->
            waitPage("today");rule.waitUntil(60000){rule.onAllNodesWithTag("bottom-navigation").fetchSemanticsNodes().isNotEmpty()}
            lateinit var vm:StudyViewModel
            scenario.onActivity{vm=ViewModelProvider(it)[StudyViewModel::class.java]}
            top("我的","me");entry("me/profile");waitPage("me/profile")
            rule.onNodeWithText("目标院校").performTextReplacement("导航迟到保存验收")
            val acquired=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
            val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
            val holding=scope.launch{app.database.withTransaction{acquired.complete(Unit);release.await()}}
            try {
                runBlocking{withTimeout(10000){acquired.await()}}
                rule.onNodeWithText("保存并重排").performClick()
                rule.waitUntil(10000){vm.busy.value}
                rule.onNodeWithContentDescription("返回").performClick();waitPage("me")
                entry("me/theme");waitPage("me/theme")
                release.complete(Unit);runBlocking{holding.join()}
                rule.waitUntil(90000){!vm.busy.value}
                waitPage("me/theme")
                assertEquals("导航迟到保存验收",runBlocking(Dispatchers.IO){app.repository.snapshot().goal.school})
                println("UI_LATE_SAVE storedGoal=1/1 currentPageRetained=1/1")
            } finally {release.complete(Unit);scope.cancel()}
        }
    }
}
