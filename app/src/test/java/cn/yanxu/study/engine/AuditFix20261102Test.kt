package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 2026-11-02 审计轮（build/audit-20261102/审计问题清单.txt）的正式回归入口。
 *
 * 迁移说明：
 * - 临时反例与控制用例来自审计轮 build/audit-20261102/testsrc/.../AuditRegressionTest.kt，
 *   审计时实跑 20/20：9 个控制通过、11 个反例失败、errors 0、skipped 0。
 * - 本文件是**迁入正式套件**后的版本，断言与临时版本一致；反例在修复前先保留失败证据，
 *   修复后必须全部通过。控制用例保留，用于证明修复没有把正确行为改坏。
 * - 每个方法名后标注对应审计编号（A01…A42 / V01…V08）与改前状态。
 */
class AuditFix20261102Test {
    private val day = LocalDate.of(2026, 11, 2)
    private fun task(steps: Int = 0) = LearningTask("t", "n", day.toString(), "任务", 60, steps = steps)
    private fun state(steps: Int = 0) = StudySnapshot(
        profiles = listOf(UserProfile(onboarded = true)),
        tasks = listOf(task(steps)),
        availability = listOf(StudyAvailability("a", 1, 420, 1350))
    )

    // ---------- A01 基础掌握门槛与界面不一致 ----------

    /** A01 控制：80% 独立答对仍然是基础掌握。 */
    @Test fun control_basic80IsMastered() {
        assertEquals(2, Planner.review(null, "n", day, 80, 0, listOf(1, 3, 7), "基础").mastery.state)
    }

    /** A01 反例：页面要求至少 80%，60% 不应记基础掌握。 */
    @Test fun regression_basic60MustNotMeetDisplayed80Threshold() {
        assertNotEquals("页面要求至少80%，60%不应记基础掌握", 2,
            Planner.review(null, "n", day, 60, 0, listOf(1, 3, 7), "基础").mastery.state)
    }

    // ---------- A16 课表提醒到点重算后跳到明天 ----------

    /** A16 控制：到点前一分钟仍应排当天 19:00。 */
    @Test fun control_reminderJustBeforeDueStaysToday() {
        val now = LocalDateTime.of(day, java.time.LocalTime.of(18, 59, 30))
        assertEquals(30L, Duration.between(now, state().planReminder(now, 19).at).seconds)
    }

    /** A16 反例：到点执行的 worker 不得跳到次日。 */
    @Test fun regression_workerAtDueMustNotRescheduleTomorrow() {
        val now = LocalDateTime.of(day, java.time.LocalTime.of(19, 0))
        val next = state().planReminder(now, 19).at
        assertTrue("到点Worker使用同一策略会跳过当天: $next", Duration.between(now, next).toMillis() <= 60_000)
    }

    // ---------- A19 考试周预览读取旧配置 ----------

    /** A19 控制：已保存的考试周模式因子是 0.35。 */
    @Test fun control_savedExamModeHas35PercentFactor() {
        val mode = ExamWeekMode(day.toString(), day.plusDays(1).toString())
        val s = StudySnapshot(versions = listOf(StudyPlanVersion("exam-week-mode", 1, 1, Gson().toJson(mode))))
        assertEquals(0.35, s.examFactor(day), 0.0001)
    }

    /** A19 反例：预览必须使用正在预览的 mode，而不是快照里已保存的 mode。 */
    @Test fun regression_previewMustUseModeBeingPreviewed() {
        val mode = ExamWeekMode(day.toString(), day.plusDays(1).toString())
        assertEquals(0.35, StudySnapshot().examPreview(mode).first().factor, 0.0001)
    }

    // ---------- A09 到期/今日新增筛选没有约束随机抽题 ----------

    private fun wrongState() = StudySnapshot(wrong = listOf(
        WrongQuestion("future", "t", "n", null, "概念不清", "题干", "", "2099-01-01", false)
    ))

    /** A09 控制：无筛选时随机池包含未来题。 */
    @Test fun control_unfilteredWrongPoolIncludesFutureQuestion() {
        assertEquals(listOf("future"), wrongState().pickWrong(WrongFilter(), 1, 7L).items.map { it.wrong.id })
    }

    /** A09 反例：到期筛选的随机池不得抽到 2099 年的题。 */
    @Test fun regression_dueRandomPoolMustExcludeFutureQuestion() {
        assertTrue("到期筛选随机抽题不应抽到2099年的题",
            wrongState().pickWrong(WrongFilter(status = "due"), 1, 7L).items.isEmpty())
    }

    // ---------- A25 续学卡把步骤位图当作完成数量 ----------

    /** A25 控制：零步骤时提示第一步。 */
    @Test fun control_noStepsResumeStartsFirstStep() {
        assertTrue(state().resumeCard(day.toString(), "t")!!.nextStep.contains("第一步"))
    }

    /** A25 反例：位图 0b00101（只完成第 1、3 步）不应提示收尾。 */
    @Test fun regression_stepBitmaskMustNotMeanAllStepsFinished() {
        val next = state(steps = 5).resumeCard(day.toString(), "t")!!.nextStep
        assertFalse("仅第1/3步完成(0b00101)，不应提示收尾: $next", next.contains("收尾"))
    }

    // ---------- A18 / A20 考试周与假期上限没有接入实际排程 ----------

    private fun scheduleSample(): StudySnapshot {
        fun node(id: String, subject: String) = SyllabusNode(id, subject, "", "$subject 基础", "基础", "", "目标", "基础练习", 5, "已有教材", "边界条件", 1)
        return StudySnapshot(
            profiles = listOf(UserProfile(startDate = day.toString(), onboarded = true)),
            nodes = listOf(node("math-1", "math"), node("math-049", "math"), node("math-057", "math"),
                node("english-129", "english"), node("english-130", "english"), node("cs-097", "cs"),
                node("cs-118", "cs"), node("cs-081", "cs"), node("cs-108", "cs")),
            availability = (1..7).flatMap { d -> listOf(StudyAvailability("$d-a", d, 540, 720),
                StudyAvailability("$d-b", d, 840, 1020), StudyAvailability("$d-c", d, 1140, 1260)) }
        )
    }

    /** A18/A20 控制：普通日排程非空且不超目标。 */
    @Test fun control_normalScheduleIsNonemptyAndWithinCapacity() {
        val s = scheduleSample()
        val plan = Planner.generate(s, day, 1)
        assertTrue(plan.tasks.isNotEmpty())
        assertTrue(plan.tasks.sumOf { it.minutes } <= Planner.suggestedMinutes(s, day))
    }

    /** A18 反例：考试周必须减少新生成的学习量。 */
    @Test fun regression_examWeekMustReduceGeneratedNewLearning() {
        val s = scheduleSample()
        val normal = Planner.generate(s, day, 1)
        val marker = StudyPlanVersion("exam-week-mode", 1, 1, Gson().toJson(ExamWeekMode(day.toString(), day.toString())))
        val reduced = Planner.generate(s.copy(versions = listOf(marker)), day, 1)
        assertTrue("考试周与普通日同量: ${normal.tasks.sumOf { it.minutes }} -> ${reduced.tasks.sumOf { it.minutes }}",
            reduced.tasks.sumOf { it.minutes } < normal.tasks.sumOf { it.minutes })
    }

    /** A20 反例：假期上限必须限制新生成的计划。 */
    @Test fun regression_holidayCapMustApplyToNewGeneration() {
        val cal = AcademicCalendar(holidayStart = day.toString(), holidayEnd = day.toString(), holidayMinutes = 30)
        val s = scheduleSample().copy(versions = listOf(StudyPlanVersion("academic-calendar", 1, 1, Gson().toJson(cal))))
        assertTrue(s.inHoliday(day))
        val plan = Planner.generate(s, day, 1)
        assertTrue("假期30分钟上限，实际生成 ${plan.tasks.sumOf { it.minutes }} 分钟", plan.tasks.sumOf { it.minutes } <= 30)
    }

    // ---------- A21 交换任务可越出可学习窗口 ----------

    /** A21 反例：换科不得越过 12:00 窗口。 */
    @Test fun regression_swapMustRemainInsideAvailability() {
        fun node(id: String, subject: String) = SyllabusNode(id, subject, "", id, "", "", "", "", 0, "", "", 1)
        val a = LearningTask("a", "m1", day.toString(), "a", 60)
        val b = LearningTask("b", "c1", day.toString(), "b", 30)
        val s = StudySnapshot(nodes = listOf(node("m1", "math"), node("c1", "cs")), tasks = listOf(a, b),
            availability = listOf(StudyAvailability("av", 1, 480, 720)),
            assignments = listOf(TaskAssignment("aa", "a", day.toString(), 600, 660), TaskAssignment("bb", "b", day.toString(), 690, 720)))
        assertTrue(s.assignments.all { it.endMinute <= 720 })
        assertFalse("换科不应越过12:00窗口", s.checkSwap(a, b, day).ok)
    }

    // ---------- A41 小测错题打印直接输出内部JSON ----------

    /** A41 控制：普通订正文本按文本打印。 */
    @Test fun control_plainWrongAnswerPrintsAsText() {
        val w = WrongQuestion("w", "t", "n", null, "概念", "题干", "标准订正", day.toString())
        assertEquals("标准订正", StudySnapshot(wrong = listOf(w)).printSheet(listOf("w")).answers.single())
    }

    /** A41 反例：打印答案页不得直接输出 yanxu-wrong-v1 内部快照。 */
    @Test fun regression_quizWrongPrintMustNotExposeSerializedSnapshot() {
        val q = QuizQuestion("q", "选择正确结论", listOf("选项一", "选项二", "选项三", "选项四"), listOf(0), "标准解析")
        val w = WrongQuestion("w", "t", "n", null, "小测错题", q.prompt,
            WRONG_SNAPSHOT_PREFIX + Gson().toJson(QuizWrongSnapshot(q)), day.toString())
        val sheet = StudySnapshot(wrong = listOf(w)).printSheet(listOf("w"))
        assertFalse("打印答案页直接使用内部JSON: ${sheet.answers.single()}", sheet.answers.single().startsWith(WRONG_SNAPSHOT_PREFIX))
    }

    // ---------- A32 聊天坏描述没有被完整备份规则拒绝 ----------

    private fun chatState(corrupt: Boolean): StudySnapshot {
        val message = ChatMessage("m", ChatMessage.USER, "附图", attachments = listOf(ChatAttachment("a", "photo.jpg", "image/jpeg", 10)))
        return StudySnapshot(profiles = listOf(UserProfile(onboarded = true)), goals = listOf(ExamGoal()), versions = listOf(
            StudyPlanVersion("chat-session:c", 1, 1, Gson().toJson(ChatSession("c"))),
            StudyPlanVersion("chat-msg:c:m", 2, 1, if (corrupt) "{broken" else Gson().toJson(ChatMessageRow(0, message)))
        ))
    }

    /** A32 控制：合法有附件的聊天应枚举到附件名。 */
    @Test fun control_validChatBackupEnumeratesAttachment() {
        val s = chatState(false)
        BackupRules.validate(s)
        assertEquals(listOf("photo.jpg"), s.chatAttachmentNames())
    }

    /** A32 反例：损坏的聊天描述必须让完整备份规则拒绝，不能静默漏掉附件。 */
    @Test fun regression_backupMustRejectCorruptChatDescription() {
        val s = chatState(true)
        var rejected = false
        try { BackupRules.validate(s) } catch (_: IllegalArgumentException) { rejected = true }
        assertTrue("备份接受损坏聊天且遗漏附件: ${s.chatAttachmentNames()}", rejected)
    }

    // ---------- A26 “只有15分钟”重复扣除已有任务预算 ----------

    private fun quickState(fillBudget: Boolean): StudySnapshot {
        val node = SyllabusNode("n", "math", "", "基础", "", "", "目标", "练习", 5, "教材", "条件", 1)
        val s = StudySnapshot(profiles = listOf(UserProfile(startDate = day.toString(), onboarded = true)), nodes = listOf(node),
            availability = listOf(StudyAvailability("av", 1, 540, 600)))
        val minutes = if (fillBudget) Planner.suggestedMinutes(s, day) else 15
        return s.copy(tasks = listOf(task().copy(minutes = minutes)), assignments = listOf(TaskAssignment("a", "t", day.toString(), 540, 540 + minutes)))
    }

    /** A26 控制：未排满时 15 分钟入口能推进现有任务。 */
    @Test fun control_quick15CanAdvanceExistingTask() {
        assertNotNull(quickState(false).quick15(day.atTime(9, 5)).task)
    }

    /** A26 反例：任务已经占有预算，推进现有任务不应再次扣额度。 */
    @Test fun regression_quick15MustNotChargeExistingTaskBudgetAgain() {
        val s = quickState(true)
        val step = s.quick15(day.atTime(9, 5))
        assertNotNull("任务已经占有预算，推进现有任务不应再次扣额度: ${step.reason}", step.task)
    }
}
