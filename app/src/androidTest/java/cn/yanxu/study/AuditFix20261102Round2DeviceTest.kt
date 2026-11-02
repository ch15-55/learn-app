package cn.yanxu.study

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.SwapUndo
import cn.yanxu.study.ui.ScheduleAwareReminderWorker
import cn.yanxu.study.ui.StudyViewModel
import cn.yanxu.study.ui.settings
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey

/**
 * 2026-11-02 审计修复轮（第二轮）的设备层回归。
 *
 * 覆盖本轮修的项里**必须触达真实仓库与真实副作用**的部分：
 * A17（WorkManager 队列）、A22（换科撤回落库）、A28（聊天删除/恢复的内存与磁盘）、
 * A31（假模型下的执行层授权）、A40（PDF 删除的故障注入与重试）、A42（真实 PDF 渲染裁切检查）。
 *
 * 规则层已经由 app/src/test 的 AuditFix20261102Round2Test 覆盖，这里只补设备层证据，
 * 不用"JVM 绿了"冒充设备验证。
 */
@RunWith(AndroidJUnit4::class)
class AuditFix20261102Round2DeviceTest {
    private val today: String get() = LocalDate.now().toString()

    private fun main(block: () -> Unit) =
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private suspend fun waitFor(what: String, timeoutMs: Long = 20000, condition: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (runCatching { condition() }.getOrDefault(false)) return
            kotlinx.coroutines.delay(200)
        }
        assertTrue("等待超时：$what", runCatching { condition() }.getOrDefault(false))
    }

    // ================= A17 课表提醒队列 =================

    /**
     * A17：课表提醒队列的重建与去重（2026-11-02 第四轮修订）。
     *
     * 改前：worker 与它排下的"下一次提醒"共用同一个 unique work 身份，
     * 而 WorkManager 的官方语义是 `ExistingWorkPolicy.REPLACE` 会取消并删除同名未完成的工作
     * （正在执行的 worker 自己也不例外）；真正让用户丢提醒的是去重登记与真实队列脱节 ——
     * `enqueueUniqueWork` 是异步的，重建与交接交错时，旧 worker 会给一份"已经被重建取消掉"的
     * 任务写下"已排"登记，下一轮据此早退，**当天的课表提醒再也不会排上**
     * （API36 上实测：重建后队列里 0 个待执行任务）。
     *
     * 改后：两个槽位交替、轮次在入队时写进 inputData、交接前核对轮次。
     *
     * 用例只引用改前就存在的公开符号（KEY / NAME），第二个槽位与 tag 用字面量，
     * 这样**同一份测试包**既能跑改后的候选，也能装到改前的包上取"改前失败"证据。
     */
    @Test fun scheduleReminderQueueSurvivesRebuildAndDedup() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        val repo = app.repository
        // 先让仓库初始化（补齐科目与默认设置），再把档案标成"已引导"——
        // 课表提醒 worker 遇到未引导的档案会直接返回，不会排下一次。
        repo.initialize(includePersonalSchedule = false)
        repo.dao.put(repo.snapshot().profile.copy(onboarded = true))
        val hour = LocalDateTime.now().hour
        app.settings.edit {
            it[booleanPreferencesKey(ScheduleAwareReminderWorker.KEY)] = true
            it[intPreferencesKey("reminderHour")] = hour
        }
        val wm = WorkManager.getInstance(app)
        // 改前只有一个身份，改后是两个槽位；两边的队列都要一起看。
        val slots = listOf("schedule-aware-reminder", "schedule-aware-reminder-next")
        fun infos(): List<WorkInfo> = slots.flatMap { name ->
            runCatching { wm.getWorkInfosForUniqueWork(name).get() }.getOrDefault(emptyList())
        }
        fun pending(): Int = infos().count { it.state == WorkInfo.State.ENQUEUED }
        fun states(): String = infos().joinToString { "${it.state}:${it.id.toString().take(8)}" }
        fun queueToken(): Int =
            app.getSharedPreferences("schedule-reminder", android.content.Context.MODE_PRIVATE).getInt("queueToken", -1)
        fun nextToken(): Int? {
            val p = app.getSharedPreferences("schedule-reminder", android.content.Context.MODE_PRIVATE)
            return if (p.contains("nextToken")) p.getInt("nextToken", -1) else null
        }
        assertTrue("档案必须已引导，否则 worker 直接返回", repo.snapshot().profile.onboarded)

        // 1. 第一次重建：必须真的排上未来的一次。
        ScheduleAwareReminderWorker.schedule(app, true, hour)
        waitFor("课表提醒队列里要有排好的任务") { pending() >= 1 }
        println("REMINDER_AFTER_FIRST states=${states()} queueToken=${queueToken()} nextToken=${nextToken()}")

        // 2. 再次重建（模拟启动 / 改小时）：不能出现"取消后没重建"，也不能排成两份。
        ScheduleAwareReminderWorker.schedule(app, true, hour)
        waitFor("重建后必须仍然有排好的任务") { pending() == 1 }
        Thread.sleep(1500)
        println("REMINDER_AFTER_REBUILD states=${states()} queueToken=${queueToken()} nextToken=${nextToken()}")
        assertEquals("重建后只能有一个待执行的课表提醒任务", 1, pending())

        // 2b. 改前这里必失败：worker 交接时被自己的 REPLACE 取消（记录被删掉或报 cancelled），
        // 永远跑不出一次正常结束的 worker。
        assertTrue(
            "跑过的课表提醒 worker 必须正常结束，不能被自己的交接取消掉：${states()}",
            infos().any { it.state == WorkInfo.State.SUCCEEDED }
        )

        // 2c. 去重登记必须属于当前这一轮排队：旧轮次的登记不能让新一轮早退。
        waitFor("重建后必须留下属于当前轮次的登记") { nextToken() != null && nextToken() == queueToken() }
        assertEquals("去重登记的轮次必须等于当前排队轮次", queueToken(), nextToken())

        // 3. 同一时刻重复排程：去重键有效，不产生第二份。
        val at = LocalDateTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)
        ScheduleAwareReminderWorker.scheduleAt(app, at)
        waitFor("排到指定时刻") { pending() == 1 }
        ScheduleAwareReminderWorker.scheduleAt(app, at)
        Thread.sleep(1500)
        assertEquals("同一时刻重复排程不应产生第二个任务", 1, pending())

        // 4. 关掉提醒：队列必须被清掉，不能留着继续投递。
        ScheduleAwareReminderWorker.schedule(app, false, hour)
        waitFor("关闭后队列必须清空") { pending() == 0 }
    }

    // ================= A22 换科撤回 =================

    /**
     * A22：撤回换科要比对交换后的快照，并重新检查冲突。
     * 后来手动改过的安排要保留，不能被旧撤回覆盖。
     */
    @Test fun swapUndoRefusesToOverrideLaterManualChange() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val s = repo.snapshot()
        val day = today
        // 两项必须落在不同知识点上：任务表对 (date,nodeId,kind) 有唯一索引。
        val taskA = LearningTask("swap-a", s.nodes[0].id, day, "数学任务", 60)
        val taskB = LearningTask("swap-b", s.nodes[1].id, day, "408任务", 30)
        repo.dao.putTasks(listOf(taskA, taskB))
        // 交换后的样子：A 在 840–900，B 在 600–630。
        repo.dao.putAssignments(listOf(
            TaskAssignment("swap-a", "swap-a", day, 840, 900),
            TaskAssignment("swap-b", "swap-b", day, 600, 630)
        ))
        repo.putRecord(
            "swap-last", SwapUndo(
                aId = "swap-a", bId = "swap-b",
                aDate = day, aStart = 600, aEnd = 660,
                bDate = day, bStart = 840, bEnd = 870,
                afterADate = day, afterAStart = 840, afterAEnd = 900,
                afterBDate = day, afterBStart = 600, afterBEnd = 630
            )
        )
        // 后来手动把 A 挪到 900–960：旧撤回不能覆盖它。
        repo.dao.putAssignments(listOf(
            TaskAssignment("swap-a", "swap-a", day, 900, 960),
            TaskAssignment("swap-b", "swap-b", day, 600, 630)
        ))
        val refused = runCatching { repo.undoSwap() }.exceptionOrNull()
        assertNotNull("手动改过之后撤回必须被拒绝", refused)
        assertTrue("拒绝理由要说明原因：${refused?.message}", refused!!.message?.contains("又被改过") == true)
        val after = repo.snapshot()
        assertEquals("手动调整必须被保留", 900, after.assignments.first { it.taskId == "swap-a" }.startMinute)

        // 改回交换后的样子：这时才允许撤回。
        repo.dao.putAssignments(listOf(
            TaskAssignment("swap-a", "swap-a", day, 840, 900),
            TaskAssignment("swap-b", "swap-b", day, 600, 630)
        ))
        val text = repo.undoSwap()
        assertTrue("撤回要说明做了什么", text.contains("已撤回换科"))
        val restored = repo.snapshot()
        assertEquals("A 回到原时段", 600, restored.assignments.first { it.taskId == "swap-a" }.startMinute)
        assertEquals("B 回到原时段", 840, restored.assignments.first { it.taskId == "swap-b" }.startMinute)
    }

    // ================= A28 聊天恢复与删除 =================

    /**
     * A28：删除后的会话不能被迟到的刷新或草稿保存复活；
     * 恢复后恢复前的会话也不能留在内存列表里、更不能被写回磁盘。
     */
    @Test fun deletedChatIsNotResurrectedByRefreshOrDraft() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        lateinit var vm: StudyViewModel
        main { vm = StudyViewModel(app) }
        waitFor("ViewModel 状态") { vm.state.value != null }

        val session = repo.newChatSession()
        vm.refreshChats()
        waitFor("会话应进入列表") { vm.chatSessions.value.any { it.id == session.id } }

        vm.deleteChat(session.id)
        waitFor("删除后内存列表里不能还有它") { vm.chatSessions.value.none { it.id == session.id } }
        waitFor("删除后磁盘上也不能还有它") { repo.snapshot().chatSession(session.id) == null }

        // 迟到的刷新不能把它带回来。
        vm.refreshChats()
        Thread.sleep(1200)
        assertTrue("删除后的会话不能被刷新复活", vm.chatSessions.value.none { it.id == session.id })
        assertNull("删除后的会话不能被刷新写回磁盘", repo.snapshot().chatSession(session.id))

        // 迟到的草稿保存也不能把它写回去。
        vm.saveChatDraft(session.id, "恢复前的草稿")
        Thread.sleep(1200)
        assertNull("删除后的会话不能被草稿保存写回磁盘", repo.snapshot().chatSession(session.id))

        // 恢复：恢复前的草稿不能被写回，恢复后内存列表必须与磁盘一致（恢复后的库是唯一真源）。
        val kept = repo.newChatSession()
        vm.refreshChats()
        waitFor("新会话应进入列表") { vm.chatSessions.value.any { it.id == kept.id } }
        // 草稿落盘有 400ms 防抖：紧接着触发恢复作废，这一笔不能落盘。
        vm.saveChatDraft(kept.id, "恢复前的草稿")
        vm.resetChatCacheAfterRestore()
        Thread.sleep(1500)
        assertTrue(
            "恢复前的草稿不能被写回磁盘",
            (repo.snapshot().chatSession(kept.id)?.draft ?: "").isBlank()
        )
        waitFor("恢复后内存列表必须与磁盘一致") {
            vm.chatSessions.value.map { it.id }.toSet() == repo.snapshot().chatSessions().map { it.id }.toSet()
        }
    }

    // ================= A31 授权边界（假模型） =================

    /**
     * A31：用户只要求改生词释义时，模型发出的合法格式 reminders.update 必须被拒绝，
     * 并且真实提醒设置不能被改。明确授权的多领域操作要照常执行。
     */
    @Test fun vocabOnlyRequestRejectsReminderUpdateAtExecutionLayer() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository

        fun call(tool: String, argJson: String) = AiActionCall(
            tool, "req-${tool.hashCode()}",
            JsonParser.parseString(argJson).asJsonObject,
            """{"tool":"$tool","requestId":"r","args":$argJson}"""
        )

        val vocabOnly = AiAuthPolicy.of("把 acceptance-cache 这个生词的释义改成更准确的说法")
        assertFalse("这一轮应当是可写的", vocabOnly.readOnly)
        val blocked = repo.runAiAction(
            call("reminders.update", """{"reminderHour":8}"""), "s", "m", auth = vocabOnly
        )
        assertEquals("跨领域的提醒写入必须被拒绝", AiActionRecord.FAILED, blocked.status)
        assertEquals(
            "拒绝理由要指向授权层",
            AiActionRejection.NOT_AUTHORIZED, blocked.reason
        )
        assertTrue("拒绝理由要说明是跨领域：${blocked.detail}", blocked.detail.contains("不能顺带改"))

        // 明确授权提醒时，同一条调用不能被**领域关卡**拦住。
        // （执行层还有对象范围、确认等其它关卡，这里只断言领域关卡放行。）
        val both = AiAuthPolicy.of("把 acceptance-cache 这个生词的释义改准确，并把提醒时间改成 8 点")
        val reminderCall = call("reminders.update", """{"reminderHour":8}""")
        assertTrue("明确授权时领域关卡必须放行", AiAuthPolicy.permitsDomainWrite(reminderCall, both))
        val allowed = repo.runAiAction(reminderCall, "s2", "m", auth = both)
        assertTrue(
            "明确授权时不能被领域关卡拒绝：${allowed.detail}",
            allowed.detail?.contains("不能顺带改") != true
        )
    }

    // ================= A40 PDF 删除 =================

    /**
     * A40：删除 PDF 的文件操作不随数据库事务回滚。
     * 改后：先提交事务、再删文件；删不掉就留待重试。
     */
    @Test fun pdfDeleteKeepsFileWhenDeleteFailsAndRetriesLater() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val dir = File(app.filesDir, PdfLimits.DIRECTORY).apply { mkdirs() }
        val name = "audit-pending.pdf"
        // 用一个非空目录占住同名文件：File.delete() 对非空目录一定失败。
        val blocker = File(dir, name).apply { mkdirs(); File(this, "keep").writeText("x") }
        repo.putRecord("pdf-materials", listOf(PdfMaterial("pdf-audit", "待删副本", name, 3)))

        val text = repo.deletePdfMaterial("pdf-audit")
        assertTrue("记录应当已经从资料库移除", repo.snapshot().pdfMaterials().none { it.id == "pdf-audit" })
        assertTrue("文件没删掉时要说明会重试：$text", text.contains("重试"))
        assertTrue("删不掉的文件要留在待删清单里", repo.snapshot().pendingPdfDeletes().any { it.fileName == name })
        assertTrue("原件不能凭空消失", blocker.exists())

        // 重试仍然失败：清单保留，不会静默丢。
        repo.retryPendingPdfDeletes()
        assertTrue("重试失败后清单必须保留", repo.snapshot().pendingPdfDeletes().any { it.fileName == name })
        assertTrue("重试失败不能把原件删掉", blocker.exists())

        // 障碍移除后重试：文件删掉、清单清空。
        blocker.deleteRecursively()
        repo.retryPendingPdfDeletes()
        assertFalse("障碍移除后待删清单必须清空", repo.snapshot().pendingPdfDeletes().any { it.fileName == name })
        assertFalse("重试后文件应当被删掉", blocker.exists())
    }

    /**
     * A40：删除被取消时，仍被数据库引用的原件不能丢。
     */
    @Test fun pdfDeleteCancelledKeepsReferencedFile() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val dir = File(app.filesDir, PdfLimits.DIRECTORY).apply { mkdirs() }
        val name = "audit-cancel.pdf"
        val file = File(dir, name).apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        repo.putRecord("pdf-materials", listOf(PdfMaterial("pdf-cancel", "取消副本", name, 2)))

        val job = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            repo.deletePdfMaterial("pdf-cancel")
        }
        job.cancel()
        job.join()
        val s = repo.snapshot()
        val stillReferenced = s.pdfMaterials().any { it.id == "pdf-cancel" }
        if (stillReferenced) {
            // 事务整体回滚：记录与待删清单一起回滚，原件必须原封不动。
            assertTrue("记录还在就必须有原件：文件被删了而记录回来了", file.exists())
            assertFalse("回滚后不该留下待删清单", s.pendingPdfDeletes().any { it.fileName == name })
        } else {
            assertTrue(
                "记录已移除时，文件要么已删、要么在待删清单里等着重试",
                !file.exists() || s.pendingPdfDeletes().any { it.fileName == name }
            )
        }
    }

    // ================= A36 讲题反馈的版本保护 =================

    /**
     * A36 复核：讲题反馈必须绑定到**当前这一版**题干。
     * 在途改题干后迟到的反馈不能落库；对象被删后不留孤儿记录。
     */
    @Test fun lateExplainFeedbackIsRejectedAfterStatementChanged() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val node = repo.snapshot().nodes.first()
        val task = LearningTask("explain-task", node.id, today, "讲题任务", 30, status = "未开始")
        repo.dao.putTasks(listOf(task))
        val wrong = WrongQuestion(
            "explain-wrong", task.id, node.id, null, "待确认", "原始题干", "",
            LocalDate.now().plusDays(1).toString(), false
        )
        repo.dao.putWrong(listOf(wrong))
        repo.putRecord("wrong-meta:explain-wrong", WrongMeta(wrong.id, task.id, node.id, statement = "原始题干"))
        val meta = repo.snapshot().wrongMeta(wrong.id)!!
        val fingerprint = cn.yanxu.study.engine.statementFingerprint(
            meta.statement.ifBlank { wrong.reason },
            meta.roles(ImageRoles.ORIGINAL) + meta.roles(ImageRoles.CORRECTION),
            meta.aiRevision
        )
        // 提问之后题干被改了：迟到的反馈必须被拒绝。
        repo.updateWrongMeta(wrong.id) { it.copy(statement = "改过的题干") }
        val rejected = runCatching {
            repo.saveExplanation(wrong.id, "我的解释", "AI 反馈", true, fingerprint)
        }.exceptionOrNull()
        assertNotNull("题干改过之后迟到反馈必须被拒绝", rejected)
        assertTrue("被拒绝的反馈不能落库", repo.snapshot().explanations(wrong.id).isEmpty())

        // 指纹对上时可以正常写入。
        val meta2 = repo.snapshot().wrongMeta(wrong.id)!!
        val fingerprint2 = cn.yanxu.study.engine.statementFingerprint(
            meta2.statement.ifBlank { wrong.reason },
            meta2.roles(ImageRoles.ORIGINAL) + meta2.roles(ImageRoles.CORRECTION),
            meta2.aiRevision
        )
        repo.saveExplanation(wrong.id, "我的解释", "AI 反馈", true, fingerprint2)
        assertEquals(1, repo.snapshot().explanations(wrong.id).size)

        // 对象被删后不能再写孤儿记录。
        repo.dao.deleteWrong(wrong.id)
        val orphan = runCatching {
            repo.saveExplanation(wrong.id, "我的解释", "AI 反馈", true, fingerprint2)
        }.exceptionOrNull()
        assertNotNull("错题已删时不能再写孤儿记录", orphan)
    }

    // ================= A05 小测去重按作答会话 =================

    /**
     * A05 复核：去重按**一次作答会话的身份**判定。
     * - 同一次会话连点提交 → 不另写尝试（重复点击）。
     * - 换一个会话、同样的答案与独立程度 → 新的作答，必须独立保存（同日重做）。
     */
    @Test fun quizDedupUsesAnswerSessionIdentity() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val task = LearningTask("quiz-session-task", repo.snapshot().nodes.first().id, today, "小测任务", 30, status = "未开始")
        repo.dao.putTasks(listOf(task))
        val questions = (1..5).map { i ->
            cn.yanxu.study.engine.QuizQuestion(
                "q$i", "题目$i", listOf("一", "二", "三", "四"),
                if (i == 4) listOf(0, 2) else listOf(1), "判分依据", coversCurrent = true
            )
        }
        repo.bindTaskQuiz(task.id, questions, objective = "设备合成小测", assessmentId = "audit-session-paper")
        val answers = questions.mapIndexed { i, q -> if (i == 0) listOf(0) else q.answers }

        // 第一次提交：写入一条尝试。
        repo.saveQuiz(task.id, answers, 0, null, null, null, null, null, "session-A")
        assertEquals("第一次提交要写入一条尝试", 1, repo.snapshot().attempts.count { it.taskId == task.id })

        // 同一次会话连点：幂等，不另写。
        repo.saveQuiz(task.id, answers, 0, null, null, null, null, null, "session-A")
        assertEquals("同一次会话连点不能另写尝试", 1, repo.snapshot().attempts.count { it.taskId == task.id })

        // 换一个会话（同样答案、同样独立程度、同一天）：新的作答，必须独立保存。
        repo.saveQuiz(task.id, answers, 0, null, null, null, null, null, "session-B")
        val after = repo.snapshot().attempts.filter { it.taskId == task.id }
        assertEquals("同日重做必须是新的作答", 2, after.size)
        assertEquals(
            "两次作答属于不同会话",
            listOf("session-A", "session-B").sorted(),
            after.mapNotNull { repo.quizResult(it)?.sessionId }.sorted()
        )
    }

    // ================= A42 打印分页 =================

    /**
     * A42：长题干与长解析必须按真实行高跨页绘制。
     * 判据：每一页都有内容、页脚下沿留白（没有内容画到页外）、最后一页也有内容（尾部没有丢）。
     */
    @Test fun longStatementPrintsAcrossPagesWithoutClipping() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        app.database.clearAllTables()
        app.repository.initialize(includePersonalSchedule = false)
        val repo = app.repository
        val s = repo.snapshot()
        val node = s.nodes.first()
        val task = LearningTask("print-long", node.id, today, "长题打印", 30, status = "未开始")
        repo.dao.putTasks(listOf(task))
        // 长题干：远超一页。
        val longStatement = buildString {
            repeat(120) { index -> append("第${index + 1}行：这一步用到的定义与前提，以及随之而来的结论。\n") }
        }
        val longAnswer = buildString {
            repeat(80) { index -> append("订正第${index + 1}行：按定义逐步核对，再写出这一步的结论。\n") }
        }
        val wrong = WrongQuestion(
            "print-long-wrong", task.id, node.id, null, "待确认", longStatement,
            longAnswer, LocalDate.now().plusDays(1).toString(), false
        )
        repo.dao.putWrong(listOf(wrong))
        repo.putRecord("wrong-meta:print-long-wrong", WrongMeta(
            wrong.id, task.id, node.id, "识别", longStatement, sourceBook = "测试书", sourceLocator = "P1"
        ))

        val bytes = repo.buildWrongPrintPdf(listOf(wrong.id), includeImages = false, answerSpaceLines = 0)
        val file = File(app.cacheDir, "print-long.pdf")
        file.writeBytes(bytes)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                assertTrue("长题干必须跨页：只出了 ${renderer.pageCount} 页", renderer.pageCount >= 3)
                for (index in 0 until renderer.pageCount) {
                    val page = renderer.openPage(index)
                    val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    var ink = 0
                    var inkInBottomBand = 0
                    // A4：595×842pt，页脚下沿 40pt 是留白。页码画在页眉，不在下沿。
                    // PDF 页本身没有背景，渲染到 ARGB 位图上未绘制处是**透明**，不是白色 ——
                    // 必须看 alpha，否则整页空白都会被当成"有墨"。
                    val bandTop = (bitmap.height * (842 - 40) / 842f).toInt()
                    for (y in 0 until bitmap.height) for (x in 0 until bitmap.width step 4) {
                        val pixel = bitmap.getPixel(x, y)
                        val alpha = android.graphics.Color.alpha(pixel)
                        if (alpha <= 32) continue
                        val luma = android.graphics.Color.red(pixel) +
                            android.graphics.Color.green(pixel) + android.graphics.Color.blue(pixel)
                        if (luma < 600) {
                            ink++
                            if (y >= bandTop) inkInBottomBand++
                        }
                    }
                    page.close()
                    bitmap.recycle()
                    assertTrue("第${index + 1}页不应是空白页", ink > 20)
                    assertEquals("第${index + 1}页的下沿留白里出现了内容，说明有内容被画到页外", 0, inkInBottomBand)
                }
            }
        }
    }
}
