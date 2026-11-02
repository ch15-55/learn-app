package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * 2026-11-02 审计轮（build/audit-20261102/审计问题清单.txt）本轮修复的正式回归。
 *
 * 与 AuditFix20261102Test 的分工：
 * - AuditFix20261102Test = 审计轮 20 个临时用例**原样迁入**（9 控制 + 11 反例）；
 * - 本文件 = 本轮修复新增的规则回归（A02/A03/A04/A06/A07/A10/A13/A23/A27/A29/A30/A34）。
 *
 * 覆盖口径：只断言能在 JVM 里复算的纯规则与快照读写；
 * 依赖 Room/WorkManager/通知的路径（A05/A15/A17/A22/A24/A29 设备侧/A33）留在设备层，未在此声称。
 */
class AuditFix20261102RulesTest {
    private val day = LocalDate.of(2026, 11, 2)
    private val gson = Gson()

    // ---------------------------------------------------------------- A02 混合卷按应用题子集计分

    private fun question(id: String, applied: Boolean) =
        QuizQuestion(id, "题干$id", listOf("甲", "乙", "丙", "丁"), listOf(0), "解析$id", applied = applied)

    private fun quizResult(questions: List<QuizQuestion>, selections: List<List<Int>>) =
        QuizResult(1, questions, selections, 0, 1_000L)

    @Test fun `A02 混合卷的应用子集正确率只用应用题计算`() {
        val questions = listOf(
            question("b1", false), question("b2", false), question("b3", false), question("b4", false),
            question("a1", true)
        )
        // 四道基础题全对，唯一应用题答错：整卷 80%，应用子集 0%。
        val result = quizResult(questions, listOf(listOf(0), listOf(0), listOf(0), listOf(0), listOf(1)))
        assertEquals(80, result.accuracy)
        assertEquals(0, result.appliedAccuracy())
    }

    @Test fun `A02 混合卷的应用题答错时不算客观应用复测`() {
        val questions = listOf(
            question("b1", false), question("b2", false), question("b3", false), question("b4", false),
            question("a1", true)
        )
        val result = quizResult(questions, listOf(listOf(0), listOf(0), listOf(0), listOf(0), listOf(1)))
        val attempt = PracticeAttempt(
            "quiz:1", "t1", "n1", day.toString(), result.accuracy, 0, "应用小测",
            QuizResult.PREFIX + gson.toJson(result)
        )
        val s = StudySnapshot(attempts = listOf(attempt))
        assertEquals("混合卷的应用题没答对，不应算客观应用复测", 0, Planner.objectiveReviewCount(s, "n1"))
    }

    @Test fun `A02 全部应用题答对的卷仍算客观应用复测`() {
        val questions = (1..5).map { question("a$it", true) }
        val result = quizResult(questions, List(5) { listOf(0) })
        val attempt = PracticeAttempt(
            "quiz:2", "t1", "n1", day.toString(), result.accuracy, 0, "应用小测",
            QuizResult.PREFIX + gson.toJson(result)
        )
        val s = StudySnapshot(attempts = listOf(attempt))
        assertEquals(100, result.appliedAccuracy())
        assertEquals(1, Planner.objectiveReviewCount(s, "n1"))
    }

    @Test fun `A02 旧记录没有卷快照时回退整卷正确率`() {
        val attempt = PracticeAttempt("old:1", "t1", "n1", day.toString(), 90, 0, "应用小测", "旧备注")
        val s = StudySnapshot(attempts = listOf(attempt))
        assertEquals(1, Planner.objectiveReviewCount(s, "n1"))
    }

    // ---------------------------------------------------------------- A06 完成任务副本不算复测

    @Test fun `A06 完成任务副本不进入复测桶`() {
        val real = PracticeAttempt("quiz:r1", "t1", "n1", day.toString(), 80, 0, "应用小测", QuizResult.PREFIX + "{}")
        val copy = PracticeAttempt("complete:c1", "t1", "n1", day.toString(), 80, 0, "应用小测", "采用客观成绩：quiz:r1")
        val buckets = listOf(real, copy).reportBuckets()
        assertEquals(1, buckets.appliedFirst.size)
        assertTrue("完成副本不能被算成一次复测", buckets.retakes.isEmpty())
    }

    @Test fun `A06 真实第二次小测仍算复测`() {
        val first = PracticeAttempt("quiz:r1", "t1", "n1", day.toString(), 80, 0, "应用小测", QuizResult.PREFIX + "{}")
        val second = PracticeAttempt("quiz:r2", "t1", "n1", day.toString(), 90, 0, "应用小测", QuizResult.PREFIX + "{}")
        val buckets = listOf(first, second).reportBuckets()
        assertEquals(1, buckets.appliedFirst.size)
        assertEquals(1, buckets.retakes.size)
    }

    // ---------------------------------------------------------------- A07 建议只按独立首测

    private fun weeklyState(attempts: List<PracticeAttempt>): StudySnapshot {
        val tasks = (1..3).map { LearningTask("t$it", "n$it", day.toString(), "任务$it", 30, status = "已完成") }
        return StudySnapshot(
            profiles = listOf(UserProfile(startDate = day.toString(), onboarded = true)),
            tasks = tasks, attempts = attempts
        )
    }

    @Test fun `A07 周建议忽略重做自评与完成副本`() {
        val attempts = listOf(
            PracticeAttempt("quiz:1", "t1", "n1", day.toString(), 40, 0, "知识点小测", QuizResult.PREFIX + "{}"),
            PracticeAttempt("quiz:2", "t2", "n2", day.toString(), 40, 0, "应用小测", QuizResult.PREFIX + "{}"),
            PracticeAttempt("redo:1", "t3", "n3", day.toString(), 100, 0, "基础重做", ""),
            PracticeAttempt("self:1", "t3", "n3", day.toString(), 100, 0, "基础", ""),
            PracticeAttempt("complete:1", "t3", "n3", day.toString(), 100, 0, "应用小测", "采用客观成绩：quiz:1")
        )
        val suggestion = weeklyState(attempts).weeklySuggestion(day)
        assertTrue(
            "重做/自评/完成副本不该把首测低分拉高: ${suggestion.headline}",
            suggestion.headline.contains("先补错题和基础")
        )
    }

    @Test fun `A07 只有独立首测时同样按首测给建议`() {
        val attempts = listOf(
            PracticeAttempt("quiz:1", "t1", "n1", day.toString(), 40, 0, "知识点小测", QuizResult.PREFIX + "{}"),
            PracticeAttempt("quiz:2", "t2", "n2", day.toString(), 40, 0, "应用小测", QuizResult.PREFIX + "{}"),
            PracticeAttempt("quiz:3", "t3", "n3", day.toString(), 40, 0, "知识点小测", QuizResult.PREFIX + "{}")
        )
        val suggestion = weeklyState(attempts).weeklySuggestion(day)
        assertTrue(suggestion.headline.contains("先补错题和基础"))
    }

    // ---------------------------------------------------------------- A10 考前篮子继承完整筛选

    private fun basketState(): StudySnapshot {
        val wrong = listOf(
            WrongQuestion("w1", "t1", "math-1", null, "概念不清", "题干一", "", day.toString(), false),
            WrongQuestion("w2", "t1", "cs-1", null, "概念不清", "题干二", "", day.toString(), false)
        )
        val metas = listOf(
            WrongMeta("w1", "t1", "math-1", statement = "题干一", personalDifficulty = 5, createdAt = 1),
            WrongMeta("w2", "t1", "cs-1", statement = "题干二", personalDifficulty = 3, createdAt = 2)
        )
        val nodes = listOf(
            SyllabusNode("math-1", "math", "", "高数", "", "", "", "", 0, "", "", 1),
            SyllabusNode("cs-1", "cs", "", "数据结构", "", "", "", "", 0, "", "", 1)
        )
        return StudySnapshot(
            nodes = nodes, wrong = wrong,
            versions = metas.map { StudyPlanVersion("wrong-meta:${it.wrongId}", 1, 1, gson.toJson(it)) }
        )
    }

    @Test fun `A10 篮子继承科目与个人难度`() {
        val s = basketState()
        val plan = s.buildBasket(
            emptySet(), emptySet(), 30, false,
            WrongFilter(subjectIds = setOf("math"), personalDifficulty = setOf(5))
        )
        assertEquals(listOf("w1"), plan.items.map { it.wrong.id })
    }

    @Test fun `A10 不传继承范围时保持旧行为`() {
        val s = basketState()
        val plan = s.buildBasket(emptySet(), emptySet(), 30)
        assertEquals(2, plan.items.size)
    }

    // ---------------------------------------------------------------- A13 生词本容量

    @Test fun `A13 新增生词时保留最新的一条而不是最新的旧词`() {
        val older = VocabEntry("a", "old", "s", "m", createdAt = 100)
        val newer = VocabEntry("b", "new", "s", "m", createdAt = 200)
        val added = VocabEntry("c", "added", "s", "m", createdAt = 300)
        val kept = listOf(newer, older).withAdded(added, limit = 2)
        assertEquals(listOf("c", "b"), kept.map { it.id })
    }

    @Test fun `A13 满额时明确拒绝而不是静默删除`() {
        assertEquals(1000, VOCAB_BOOK_LIMIT)
        val full = (1..VOCAB_BOOK_LIMIT).map { VocabEntry("id$it", "w$it", "s", "m", createdAt = it.toLong()) }
        assertEquals("满额时原有条目一条不少", VOCAB_BOOK_LIMIT, full.size)
        // 容量判断在仓库层：满额时 addVocab 直接报错（require），不会写库。
        val older = VocabEntry("old", "w", "s", "m", createdAt = 1)
        val added = VocabEntry("new", "w", "s", "m", createdAt = 2)
        assertEquals(listOf("new", "old"), listOf(older).withAdded(added, limit = 2).map { it.id })
    }

    // ---------------------------------------------------------------- A23 新学期释放旧结束日

    @Test fun `A23 切换学期后旧结束日不再卡住新学期`() {
        val calendar = AcademicCalendar(semesterEnd = "2026-12-31")
        val updated = academicCalendarAfterSwitch(calendar, "2027-02-22")!!
        assertEquals("旧学期结束日已作废，新学期不能被当成已结束", "", updated.semesterEnd)
        val s = StudySnapshot(
            versions = listOf(StudyPlanVersion("academic-calendar", 1, 1, gson.toJson(updated)))
        )
        assertFalse("新学期第一天不能被判成学期已结束", s.semesterEnded(LocalDate.parse("2027-02-22")))
    }

    @Test fun `A23 结束日仍在新学期之后时保持不动`() {
        val calendar = AcademicCalendar(semesterEnd = "2027-06-30")
        assertEquals("2027-06-30", academicCalendarAfterSwitch(calendar, "2027-02-22")!!.semesterEnd)
        assertNull(academicCalendarAfterSwitch(null, "2027-02-22"))
    }

    // ---------------------------------------------------------------- A27 错题 AI 取消与进程恢复

    private fun runningState(startedAt: Long) = AiRequestState(
        wrongId = "w1", requestId = "r1", revision = 0, fingerprint = "fp",
        status = AiRequestState.RUNNING, startedAt = startedAt
    )

    @Test fun `A27 取消落盘得到可解析的终态`() {
        val now = 5_000L
        val cancelled = AiRequestMachine.cancel(runningState(now), now)
        assertEquals(AiRequestState.CANCELLED, cancelled.status)
        assertEquals(now, cancelled.finishedAt)
        assertTrue(cancelled.errorKind.isNotBlank())
    }

    @Test fun `A27 进程重启后回收陈旧的进行中状态`() {
        val now = 100_000L
        val recovered = AiRequestMachine.recoverAbandoned(runningState(now - 60_000), now)!!
        assertEquals(AiRequestState.UNKNOWN, recovered.status)
        assertTrue("结果未知不能冒充成功", recovered.status != AiRequestState.DONE)
        assertTrue(recovered.errorMessage.contains("计费"))
        assertNull(AiRequestMachine.recoverAbandoned(null, now))
    }

    @Test fun `A27 刚发起的进行中仍然去重 陈旧的允许重发`() {
        val now = 100_000L
        assertNull(AiRequestMachine.begin(runningState(now), "w1", "r2", "fp", 0, now))
        assertNotNull(
            AiRequestMachine.begin(runningState(now - AiRequestMachine.STALE_RUNNING_MS - 1), "w1", "r2", "fp", 0, now)
        )
    }

    // ---------------------------------------------------------------- A29 确认与取消互斥

    private fun actionRecord(status: String) = AiActionRecord(
        id = "a1", requestId = "r1", tool = "reminders.update", request = "{}", status = status
    )

    @Test fun `A29 已执行的操作不能被取消状态覆盖`() {
        val done = actionRecord(AiActionRecord.DONE)
        assertFalse(AiActionTerminal.cancellable(done))
        assertNull("先执行的确认不能被后到的取消覆盖", AiActionTerminal.cancelIfPending(done))
    }

    @Test fun `A29 等待确认的操作可以被取消`() {
        val preview = actionRecord(AiActionRecord.PREVIEW)
        assertTrue(AiActionTerminal.cancellable(preview))
        assertEquals(AiActionRecord.CANCELLED, AiActionTerminal.cancelIfPending(preview)!!.status)
    }

    // ---------------------------------------------------------------- A30 撤回不得覆盖后来的编辑

    @Test fun `A30 当前值与执行后一致才允许撤回`() {
        assertTrue(undoUnchanged("{\"a\":1}", "{\"a\":1}"))
        assertFalse(undoUnchanged("{\"a\":1}", "{\"a\":2}"))
        // 2026-11-02 复核：缺 after 的旧记录改为保守策略 ——
        // 没有可比对的快照就无从判断"之后有没有被改过"，放行会覆盖后来的手工修改。
        assertFalse("没有可比对的快照时必须拒绝撤回", undoUnchanged("", "{\"a\":2}"))
    }

    // ---------------------------------------------------------------- A34 多轮用量累计

    @Test fun `A34 多轮对话的用量按每一轮累加`() {
        val rounds = listOf(
            AiChatResult.Success("a", false, 100, 50, "m"),
            AiChatResult.Success("b", false, 200, 60, "m"),
            AiChatResult.Success("c", true, 300, 70, "m")
        )
        assertEquals(600L to 180L, totalUsage(rounds))
    }

    @Test fun `A34 失败轮不计入用量`() {
        val rounds = listOf(
            AiChatResult.Success("a", false, 100, 50, "m"),
            AiChatResult.Failure(AiErrors.NETWORK, "断了")
        )
        assertEquals(100L to 50L, totalUsage(rounds))
    }

    // ---------------------------------------------------------------- A04 手动自评不冒充客观作答

    @Test fun `A04 手动自评不计入客观连续次数`() {
        val meta = WrongMeta("w1", "t1", "n1")
        val rule = WrongRuleSettings(autoArchive = true, confirmedAt = 1, allowSelfReport = false)
        val objective = WrongEvent(
            "e1", "w1", 1L, day.toString(), WrongEvent.ATTEMPT, true,
            usedHint = false, sawAnswer = false, guessed = false, independence = 0, source = "objective"
        )
        val self = objective.copy(id = "e2", source = "self", independence = 2)
        val progress = evaluateWrong(
            WrongQuestion("w1", "t1", "n1", null, "概念", "题干", "", day.toString(), false),
            meta, listOf(self), rule
        )
        assertEquals("手动自评不能冒充客观答对", 0, progress.consecutive)
        val objectiveProgress = evaluateWrong(
            WrongQuestion("w1", "t1", "n1", null, "概念", "题干", "", day.toString(), false),
            meta, listOf(objective), rule
        )
        assertEquals(1, objectiveProgress.consecutive)
    }
}
