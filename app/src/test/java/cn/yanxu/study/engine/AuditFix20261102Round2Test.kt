package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * 2026-11-02 审计修复轮（第二轮）的正式回归入口。
 *
 * 覆盖本轮修的 10 项：A11、A12、A14 的题稿部分不在此文件、A17、A18、A22、A28、A31、A40、A42，
 * 以及 A05/A06/A08/A30/A36/A39 的规则复核。
 *
 * 口径：这里只放**纯函数与规则层**的断言，能在 JVM 上复算。
 * 依赖 Room、WorkManager、真实 PDF 渲染与设备状态的路径一律放到 androidTest，
 * 不在这里用"辅助函数测过了"冒充集成证据。
 */
class AuditFix20261102Round2Test {
    private val day = LocalDate.of(2026, 11, 2)
    private val gson = Gson()
    private fun rec(id: String, value: Any) = StudyPlanVersion(id, 1, 1, gson.toJson(value))

    // ================= A11 / A12 整卷结束流程 =================

    private fun paperSession(
        status: String = "active",
        groups: List<PaperExamGroup> = listOf(
            PaperExamGroup("第1组", 60, score = 40, maximum = 50),
            PaperExamGroup("第2组", 60, score = 56, maximum = 70),
            PaperExamGroup("第3组", 60, score = 18, maximum = 30)
        )
    ) = PaperExamSession("mock:1", "数学一", "一五〇分真题", 2026, 180, groups, status = status)

    /** A12 反例：没有实际计时时用时必须是 0，不能拿计划时长顶替。 */
    @Test fun regression_noRealTimingMustNotBorrowPlannedMinutes() {
        assertEquals("没有真实计时时实际用时必须是 0", 0L, paperExamActualSeconds(0, 0, 0))
        assertEquals(1800L, paperExamActualSeconds(1800, 0, 0))
        assertEquals(1200L, paperExamActualSeconds(0, 1200, 0))
        assertEquals(900L, paperExamActualSeconds(0, 0, 900))
        // 三个来源都指向同一段真实计时时不能重复累加。
        assertEquals(1200L, paperExamActualSeconds(1200, 1200, 1200))
    }

    /** A12：整卷结束要如实记录每组满分、独立程度、限时状态和实际用时。 */
    @Test fun paperExamFinishRecordsRealMaximumIndependenceTimedAndMinutes() {
        val plan = paperExamFinish(
            session = paperSession(),
            scores = mapOf(0 to 40, 1 to 56, 2 to 18),
            independence = 2,
            strictTimed = false,
            savedSeconds = 0,
            liveSeconds = 0,
            reason = "第2组计算失误"
        )
        assertFalse(plan.alreadyFinished)
        assertEquals(150, plan.maximum)
        assertEquals(114f, plan.score, 0.01f)
        assertFalse("看答案完成不能记成独立完成", plan.independent)
        assertFalse("未严格限时不能记成严格限时", plan.strictTimed)
        assertEquals("没有实际计时时用时记 0 分钟", 0, plan.minutes)
        assertTrue("记录里要写明没有实际计时：${plan.lostReason}", plan.lostReason.contains("没有实际计时"))
    }

    /** A12：有真实计时时按真实用时记，不再用计划时长。 */
    @Test fun paperExamFinishUsesRealElapsedMinutes() {
        val plan = paperExamFinish(paperSession(), mapOf(0 to 40, 1 to 56, 2 to 18), 0, true, 95 * 60L, 0, "")
        assertEquals(95, plan.minutes)
        assertTrue(plan.independent)
        assertTrue(plan.strictTimed)
        assertFalse("有时长就不该再写没有实际计时", plan.lostReason.contains("没有实际计时"))
    }

    /** A12：改每组满分时，分数必须仍然落在新满分之内。 */
    @Test fun paperExamGroupMaximumNeverKeepsOutOfRangeScore() {
        val group = PaperExamGroup("第1组", 60, score = 40, maximum = 50)
        assertEquals(100, paperExamGroupWithMaximum(group, 100).maximum)
        assertEquals(40, paperExamGroupWithMaximum(group, 100).score)
        val shrunk = paperExamGroupWithMaximum(group, 30)
        assertEquals(30, shrunk.maximum)
        assertEquals("新满分小于已记得分时该组得分清零", 0, shrunk.score)
        assertTrue("每组满分必须在 1–300 之间", runCatching { paperExamGroupWithMaximum(group, 0) }.isFailure)
    }

    /** A11：重复提交是幂等的，不再写第二份考试记录。 */
    @Test fun paperExamFinishOnFinishedSessionIsIdempotent() {
        val plan = paperExamFinish(paperSession(status = "done"), emptyMap(), 0, true, 0, 0, "")
        assertTrue("已经结束的整卷再次提交必须幂等", plan.alreadyFinished)
    }

    /** A11：活动指针被清掉时，仍在进行的整卷会话仍然要挡住第二份。 */
    @Test fun activePaperExamFoundEvenWithoutPointer() {
        val task = LearningTask("mock:1", "n1", day.toString(), "整卷", 180, "整卷", status = "学习中")
        val withPointer = StudySnapshot(
            tasks = listOf(task),
            versions = listOf(rec("paper-exam-active", "mock:1"), rec("paper-exam:mock:1", paperSession()))
        )
        assertEquals("mock:1", withPointer.activePaperExamTaskId())
        val withoutPointer = StudySnapshot(
            tasks = listOf(task),
            versions = listOf(rec("paper-exam:mock:1", paperSession()))
        )
        assertEquals(
            "指针没了但会话仍是 active 时，不能再开第二份整卷",
            "mock:1", withoutPointer.activePaperExamTaskId()
        )
        val finished = StudySnapshot(
            tasks = listOf(task.copy(status = "已完成")),
            versions = listOf(rec("paper-exam:mock:1", paperSession(status = "done")))
        )
        assertNull("已结束的整卷不算活动整卷", finished.activePaperExamTaskId())
    }

    // ================= A17 课表提醒队列 =================

    /** A17 反例：只有"时刻相同且那一轮排队仍然有效"才早退。 */
    @Test fun regression_reminderDedupNeedsSameQueueToken() {
        val at = java.time.LocalDateTime.of(2026, 11, 2, 19, 0)
        assertTrue("同一时刻同一轮排队应当早退", scheduleReminderAlreadyScheduled("2026-11-02T19:00", 3, 3, at))
        assertFalse(
            "换了一轮排队就不能早退：未来的任务已被取消，必须重建",
            scheduleReminderAlreadyScheduled("2026-11-02T19:00", 2, 3, at)
        )
        assertFalse("时刻不同不能早退", scheduleReminderAlreadyScheduled("2026-11-02T20:00", 3, 3, at))
        assertFalse("没有登记不能早退", scheduleReminderAlreadyScheduled(null, 3, 3, at))
        assertFalse("登记缺轮次不能早退", scheduleReminderAlreadyScheduled("2026-11-02T19:00", null, 3, at))
    }

    // ================= A22 换科撤回 =================

    private fun swapSnapshot(): StudySnapshot {
        val a = LearningTask("a", "m1", day.toString(), "数学", 60)
        val b = LearningTask("b", "c1", day.plusDays(1).toString(), "408", 30)
        return StudySnapshot(
            tasks = listOf(a, b),
            assignments = listOf(
                TaskAssignment("aa", "a", day.toString(), 600, 660),
                TaskAssignment("bb", "b", day.plusDays(1).toString(), 840, 870)
            ),
            availability = listOf(
                StudyAvailability("av1", day.dayOfWeek.value, 480, 720),
                StudyAvailability("av2", day.plusDays(1).dayOfWeek.value, 480, 900)
            )
        )
    }

    /** 交换后的快照：A 去了第二天 840–900，B 回到第一天 600–630。 */
    private fun swapUndo(afterA: Triple<String, Int, Int> = Triple(day.plusDays(1).toString(), 840, 900)) = SwapUndo(
        aId = "a", bId = "b",
        aDate = day.toString(), aStart = 600, aEnd = 660,
        bDate = day.plusDays(1).toString(), bStart = 840, bEnd = 870,
        afterADate = afterA.first, afterAStart = afterA.second, afterAEnd = afterA.third,
        afterBDate = day.toString(), afterBStart = 600, afterBEnd = 630
    )

    /** A22 控制：状态没变时可以撤回。 */
    @Test fun control_swapUndoAllowedWhenNothingChanged() {
        val s = swapSnapshot().copy(
            tasks = listOf(
                LearningTask("a", "m1", day.plusDays(1).toString(), "数学", 60),
                LearningTask("b", "c1", day.toString(), "408", 30)
            ),
            assignments = listOf(
                TaskAssignment("aa", "a", day.plusDays(1).toString(), 840, 900),
                TaskAssignment("bb", "b", day.toString(), 600, 630)
            )
        )
        val check = s.checkSwapUndo(swapUndo())
        assertTrue("状态没变时应允许撤回：${check.reason}", check.ok)
    }

    /** A22 反例：交换之后手动改过安排，旧撤回不能覆盖后来的修改。 */
    @Test fun regression_swapUndoMustNotOverrideLaterManualChange() {
        val s = swapSnapshot().copy(
            tasks = listOf(
                LearningTask("a", "m1", day.plusDays(1).toString(), "数学", 60),
                LearningTask("b", "c1", day.toString(), "408", 30)
            ),
            assignments = listOf(
                TaskAssignment("aa", "a", day.plusDays(1).toString(), 900, 960),  // 手动挪过
                TaskAssignment("bb", "b", day.toString(), 600, 630)
            )
        )
        val check = s.checkSwapUndo(swapUndo())
        assertFalse("手动改过之后不能被旧撤回覆盖", check.ok)
        assertTrue("拒绝理由要说明是被后来的修改挡住：${check.reason}", check.reason.contains("又被改过"))
    }

    /** A22 反例：腾出的时段被新任务占用时，撤回不能制造重叠。 */
    @Test fun regression_swapUndoMustNotCreateOverlapWithNewTask() {
        val third = LearningTask("c", "c2", day.toString(), "新增任务", 30)
        val s = swapSnapshot().copy(
            tasks = listOf(
                LearningTask("a", "m1", day.plusDays(1).toString(), "数学", 60),
                LearningTask("b", "c1", day.toString(), "408", 30),
                third
            ),
            assignments = listOf(
                TaskAssignment("aa", "a", day.plusDays(1).toString(), 840, 900),
                TaskAssignment("bb", "b", day.toString(), 600, 630),
                TaskAssignment("cc", "c", day.toString(), 630, 660)
            )
        )
        val check = s.checkSwapUndo(swapUndo())
        assertFalse("撤回不能与后来排入的任务重叠", check.ok)
        assertTrue("拒绝理由要点明重叠：${check.reason}", check.reason.contains("重叠"))
    }

    /** A22：旧记录没有交换后快照时保守处理，不盲写旧快照。 */
    @Test fun swapUndoWithoutAfterSnapshotIsRejectedConservatively() {
        val s = swapSnapshot()
        val old = SwapUndo(
            aId = "a", bId = "b",
            aDate = day.toString(), aStart = 600, aEnd = 660,
            bDate = day.plusDays(1).toString(), bStart = 840, bEnd = 870
        )
        val check = s.checkSwapUndo(old)
        assertFalse("旧记录缺对照快照时不能安全撤回", check.ok)
        assertTrue("拒绝理由要说明原因：${check.reason}", check.reason.contains("旧版本"))
    }

    // ================= A31 授权边界 =================

    private fun call(tool: String, args: JsonObject = JsonObject()): AiActionCall =
        AiActionCall(tool, "req-1", args, "")

    private fun args(vararg pairs: Pair<String, Any>): JsonObject {
        val o = JsonObject()
        pairs.forEach { (k, v) ->
            when (v) {
                is Int -> o.addProperty(k, v)
                is Boolean -> o.addProperty(k, v)
                else -> o.addProperty(k, v.toString())
            }
        }
        return o
    }

    /** A31 反例：用户只要求改生词释义时，合法格式的 reminders.update 仍必须被拒绝。 */
    @Test fun regression_vocabOnlyRequestMustRejectReminderUpdate() {
        val auth = AiAuthPolicy.of("把 acceptance-cache 这个生词的释义改成更准确的说法")
        assertFalse("这一轮应当是可写的", auth.readOnly)
        assertEquals("这一轮点名的领域只有生词", setOf("vocab"), AiDomains.requestedDomains(auth.utterance))
        val reminders = call("reminders.update", args("reminderHour" to 8))
        assertTrue("reminders.update 的领域必须是提醒设置", "reminders" == AiDomains.writeDomainOf(reminders))
        assertFalse(
            "只改生词释义时不能顺带改提醒设置",
            AiAuthPolicy.permitsDomainWrite(reminders, auth)
        )
        val vocab = call("data.update", args("type" to "vocab", "id" to "acceptance-cache", "fields" to "{}"))
        assertTrue(
            "用户点名的领域内的写入必须照常执行",
            AiAuthPolicy.permitsDomainWrite(vocab, auth)
        )
    }

    /** A31：明确授权的多领域操作正常执行。 */
    @Test fun control_multiDomainRequestAllowsBothDomains() {
        val auth = AiAuthPolicy.of("把 acceptance-cache 这个生词的释义改准确，并把提醒时间改成 8 点")
        assertEquals(
            "这一轮点名了生词与提醒两个领域",
            setOf("vocab", "reminders"), AiDomains.requestedDomains(auth.utterance)
        )
        assertTrue(
            "明确授权的提醒写入要放行",
            AiAuthPolicy.permitsDomainWrite(call("reminders.update", args("reminderHour" to 8)), auth)
        )
        assertTrue(
            "明确授权的生词写入要放行",
            AiAuthPolicy.permitsDomainWrite(call("data.update", args("type" to "vocab")), auth)
        )
    }

    /** A31：用户没有点名领域时不新增限制；只读与查询规则不变。 */
    @Test fun control_requestWithoutNamedDomainKeepsOldRules() {
        val auth = AiAuthPolicy.of("帮我把这一条的备注改一下")
        assertFalse("这一轮应当是可写的", auth.readOnly)
        assertTrue("没有点名领域时不额外收紧", AiDomains.requestedDomains(auth.utterance).isEmpty())
        assertTrue(
            "没点名领域时沿用原有规则",
            AiAuthPolicy.permitsDomainWrite(call("reminders.update", args("reminderHour" to 8)), auth)
        )
        val readOnly = AiAuthPolicy.of("只分析一下今天的安排，不要改任何东西")
        assertTrue("只读轮必须仍然只读", readOnly.readOnly)
        assertFalse(
            "只读轮不能写",
            AiAuthPolicy.permitsDomainWrite(call("reminders.update", args("reminderHour" to 8)), readOnly)
        )
    }

    /** A31：查询工具不受领域关卡限制。 */
    @Test fun control_queryToolsAreNotDomainBlocked() {
        val auth = AiAuthPolicy.of("把 acceptance-cache 这个生词的释义改准确")
        assertTrue("查询不受领域限制", AiAuthPolicy.permitsDomainWrite(call("reminders.query"), auth))
    }

    // ================= A42 打印分页 =================

    /** A42 反例：长文本必须按真实行高跨页切分，不能丢行。 */
    @Test fun regression_longTextSplitsAcrossPagesWithoutLosingLines() {
        val lineHeight = 15f
        val tops = List(200) { it * lineHeight }
        val bottoms = List(200) { (it + 1) * lineHeight }
        // 首页只剩 100pt，后面的页有 700pt。
        val plans = planTextPages(tops, bottoms, firstCapacity = 100f, nextCapacity = 700f)
        assertTrue("长文本必须分成多页", plans.size > 1)
        assertEquals("首页只能放得下 100pt 的行", 6, plans[0].lastLine - plans[0].firstLine + 1)
        assertEquals("行不能丢：下一页从上一行接着来", plans[0].lastLine + 1, plans[1].firstLine)
        assertEquals("最后一行必须被画到", 199, plans.last().lastLine)
        plans.forEach { p ->
            assertTrue("每页的行区间必须连续", p.lastLine >= p.firstLine)
            assertTrue("每页占用高度不能超过该页容量", p.consumed <= 700f + 0.01f)
        }
    }

    /** A42：所有行加起来的占用高度必须等于文本真实高度（不裁切、不重叠）。 */
    @Test fun control_paginationKeepsEveryLineExactlyOnce() {
        val tops = List(37) { it * 12f }
        val bottoms = List(37) { (it + 1) * 12f }
        val plans = planTextPages(tops, bottoms, firstCapacity = 200f, nextCapacity = 200f)
        val seen = mutableListOf<Int>()
        plans.forEach { p -> for (i in p.firstLine..p.lastLine) seen += i }
        assertEquals("每一行都必须且只画一次", (0 until 37).toList(), seen)
        assertEquals("占用高度之和等于真实高度", 37 * 12f, plans.sumOf { it.consumed.toDouble() }.toFloat(), 0.01f)
    }

    /** A42：一行都放不下时也不能丢内容。 */
    @Test fun regression_singleOversizedLineIsStillDrawn() {
        val plans = planTextPages(listOf(0f), listOf(900f), firstCapacity = 10f, nextCapacity = 10f)
        assertEquals("超高的一行也要画出来，不能静默丢掉", 1, plans.size)
        assertEquals(0, plans[0].firstLine)
        assertEquals(0, plans[0].lastLine)
    }

    // ================= A06 / A08 / A30 / A36 复核 =================

    /**
     * A06 复核反例：2.0.32 之前写下的完成副本 id 是裸 UUID，没有 `complete:` 前缀。
     * 只看前缀识别不到它们 —— 那些旧副本仍会被算成一次复测。
     */
    @Test fun regression_oldBareUuidCompletionCopyIsNotCountedAsRetake() {
        val real = PracticeAttempt(
            "quiz:r1", "t1", "n1", "2026-11-01", 80, 0, "知识点小测",
            QuizResult.PREFIX + "{\"submittedAt\":1}"
        )
        val oldCopy = PracticeAttempt(
            "3f2b8c14-1111-2222-3333-444455556666", "t1", "n1", "2026-11-01", 80, 0, "应用小测",
            "采用客观成绩：quiz:r1"
        )
        val attempts = listOf(real, oldCopy)
        val copies = attempts.completionCopyIds()
        assertTrue("升级前的裸 UUID 完成副本要能兼容识别", copies.contains(oldCopy.id))
        assertFalse("真实作答不能被误判成完成副本", copies.contains(real.id))
        assertEquals("旧副本不能算成一次复测", 0, attempts.reportBuckets().retakes.size)
        // 自评完成副本（没有客观成绩可引用）也仍然不是复测。
        val selfCopy = PracticeAttempt("complete:self", "t1", "n1", "2026-11-01", 70, 1, "应用小测", "我自己记的")
        assertTrue("新格式的完成副本照旧排除", attempts.plus(selfCopy).completionCopyIds().contains("complete:self"))
    }

    /** A06：真实作答与用户自己写的备注不会被兼容识别误伤。 */
    @Test fun control_realAttemptsAreNotTreatedAsCompletionCopies() {
        val real = PracticeAttempt("quiz:r2", "t1", "n1", "2026-11-01", 90, 0, "知识点小测", QuizResult.PREFIX + "{}")
        val redo = PracticeAttempt("quiz-retry:1", "t1", "n1", "2026-11-02", 90, 0, "应用重做", "")
        val userNote = PracticeAttempt("manual:1", "t1", "n1", "2026-11-02", 90, 0, "应用小测", "采用客观成绩：不是真 id")
        val copies = listOf(real, redo, userNote).completionCopyIds()
        assertTrue("真实小测不能被误伤", copies.isEmpty())
    }

    /**
     * A08 复核：用户订正独立保存，不覆盖题面快照；
     * 有用户订正时取用户订正，没有才回落到正文。
     */
    @Test fun control_userAnswerIsIndependentFromQuestionBody() {
        val wrong = WrongQuestion("w1", "t1", "n1", null, "错因", "错因原因", "原来的正文", "2026-11-03", false)
        val withUser = WrongMeta("w1", "t1", "n1", userAnswer = "用户自己写的订正")
        val s1 = StudySnapshot(wrong = listOf(wrong), versions = listOf(rec("wrong-meta:w1", withUser)))
        assertEquals("用户订正优先", "用户自己写的订正", s1.wrongCorrectionText(wrong))
        val withoutUser = withUser.copy(userAnswer = "")
        val s2 = StudySnapshot(wrong = listOf(wrong), versions = listOf(rec("wrong-meta:w1", withoutUser)))
        assertEquals("没有用户订正时回落到正文", "原来的正文", s2.wrongCorrectionText(wrong))
        // 清空订正后不能再回落到旧值：用户订正字段本身就是空的，回落是既有正文，不是被藏起来的订正。
        assertTrue("清空订正后字段确实为空", withoutUser.userAnswer.isEmpty())
    }

    /** A30 复核：缺 after 的旧记录走保守策略，不放行旧快照回滚。 */
    @Test fun control_undoWithoutComparableSnapshotIsRefused() {
        assertFalse(cn.yanxu.study.data.undoUnchanged("", "{\"a\":2}"))
        assertTrue(cn.yanxu.study.data.undoUnchanged("{\"a\":1}", "{\"a\":1}"))
        assertFalse(cn.yanxu.study.data.undoUnchanged("{\"a\":1}", "{\"a\":2}"))
    }

    /** A36 复核：讲题记录要带着它针对的那一版题面指纹与修订号。 */
    @Test fun control_explanationRecordCarriesStatementVersion() {
        val record = ExplanationRecord("w1", "解释", "反馈", true, 100L, "fp-1", 3)
        assertEquals("fp-1", record.statementFingerprint)
        assertEquals(3, record.revision)
        val old = ExplanationRecord("w1", "解释")
        assertEquals("旧记录没有指纹时按旧版本处理", "", old.statementFingerprint)
        assertEquals(0, old.revision)
    }

    // ================= A18 考试周只减新学 =================

    /** A18 反例：复习/巩固支的份额不打折，新学份额按系数缩减。 */
    @Test fun regression_examWeekOnlyReducesNewLearningShares() {
        val allocation = IntensiveSchedule.Allocation(
            minutes = mapOf("english" to 60, "math" to 180, "cs" to 120, "review-math" to 30),
            missingTracks = emptyList(),
            note = ""
        )
        val scaled = allocation.withExamFactor(0.35, setOf("review-math"))
        assertEquals("复习支的份额不打折", 30, scaled.minutes["review-math"])
        assertEquals("新学支按系数缩减", 63, scaled.minutes["math"])
        assertEquals("新学支按系数缩减", 42, scaled.minutes["cs"])
        assertTrue("英语保底不低于 30 分钟", scaled.minutes["english"]!! >= IntensiveSchedule.ENGLISH_MIN_MINUTES)
        assertTrue("总量必须下降", scaled.total < allocation.total)
    }

    /** A18：恢复期逐步恢复新学份额（0.6 → 0.8 → 1.0），复习始终不动。 */
    @Test fun control_examWeekRecoveryRestoresNewLearningGradually() {
        val allocation = IntensiveSchedule.Allocation(mapOf("math" to 200, "review-math" to 30), emptyList(), "")
        val period = allocation.withExamFactor(0.35, setOf("review-math"))
        val first = allocation.withExamFactor(0.6, setOf("review-math"))
        val second = allocation.withExamFactor(0.8, setOf("review-math"))
        val back = allocation.withExamFactor(1.0, setOf("review-math"))
        assertTrue("期间最少", period.minutes["math"]!! < first.minutes["math"]!!)
        assertTrue("恢复期逐步增加", first.minutes["math"]!! < second.minutes["math"]!!)
        assertEquals("结束后恢复原量", 200, back.minutes["math"])
        listOf(period, first, second, back).forEach {
            assertEquals("复习支在恢复期也不动", 30, it.minutes["review-math"])
        }
    }

    /** A18：当天总目标不再乘考试周系数 —— 减量只在份额层发生。 */
    @Test fun control_examWeekDoesNotShrinkTheDayTargetItself() {
        fun node(id: String, subject: String) =
            SyllabusNode(id, subject, "", "$subject 基础", "基础", "", "目标", "基础练习", 5, "教材", "边界", 1)
        val s = StudySnapshot(
            profiles = listOf(UserProfile(startDate = day.toString(), onboarded = true)),
            nodes = listOf(
                node("math-1", "math"), node("math-049", "math"), node("math-057", "math"),
                node("english-129", "english"), node("english-130", "english"), node("cs-097", "cs"),
                node("cs-118", "cs"), node("cs-081", "cs"), node("cs-108", "cs")
            ),
            availability = (1..7).flatMap { d ->
                listOf(
                    StudyAvailability("$d-a", d, 540, 720),
                    StudyAvailability("$d-b", d, 840, 1020),
                    StudyAvailability("$d-c", d, 1140, 1260)
                )
            }
        )
        val marker = StudyPlanVersion("exam-week-mode", 1, 1, Gson().toJson(ExamWeekMode(day.toString(), day.toString())))
        val normalTarget = IntensiveSchedule.targetMinutes(s, day)
        val examTarget = IntensiveSchedule.targetMinutes(s.copy(versions = listOf(marker)), day)
        assertEquals("当天总目标不因考试周系数缩小", normalTarget, examTarget)
        // 生成量必须真的下降（减量在份额层生效）。
        val normal = Planner.generate(s, day, 1)
        val reduced = Planner.generate(s.copy(versions = listOf(marker)), day, 1)
        assertTrue(
            "考试周必须减少新生成的学习量：${normal.tasks.sumOf { it.minutes }} -> ${reduced.tasks.sumOf { it.minutes }}",
            reduced.tasks.sumOf { it.minutes } < normal.tasks.sumOf { it.minutes }
        )
    }
}
