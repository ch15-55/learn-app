package cn.yanxu.study.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.LocalDate

/**
 * 数据层纯规则的独立回归：任务时长边界、纸书小节推进、备份校验、有界读取与"是否有学习痕迹"。
 * 这些规则此前只被间接覆盖（或完全没有覆盖），却是"自己生成的长任务自己恢复不了"这类问题的防线。
 */
class DataRulesTest {
    private val day=LocalDate.of(2026,10,18)
    private val ds=day.toString()

    // —— 任务时长边界 ——
    @Test fun taskMinutesHaveASingleLegalRange() {
        assertFalse(TaskLimits.valid(4))
        assertTrue(TaskLimits.valid(5))
        assertTrue(TaskLimits.valid(120))
        assertFalse(TaskLimits.valid(121))
        assertTrue(TaskLimits.reason(3).contains("5–120"))
        assertTrue(TaskLimits.reason(3).contains("3"))
    }

    // —— 纸书小节推进 ——
    @Test fun sectionCompletionAdvancesUntilTheLastSectionThenStays() {
        var p=BookProgress("m1")
        p=p.afterSectionCompleted(3)
        assertEquals(1,p.sectionIndex);assertFalse(p.sectionFinished);assertEquals(1,p.locatorSection)
        p=p.afterSectionCompleted(3)
        assertEquals(2,p.sectionIndex);assertFalse(p.sectionFinished)
        p=p.afterSectionCompleted(3)
        assertEquals(3,p.sectionIndex);assertTrue(p.sectionFinished)
        // 越过后停在末节，仍标记整节完成。
        p=p.afterSectionCompleted(3)
        assertEquals(3,p.sectionIndex);assertTrue(p.sectionFinished)
    }

    @Test fun singleSectionBookCompletesOnFirstAdvance() {
        val p=BookProgress("x").afterSectionCompleted(1)
        assertEquals(1,p.sectionIndex);assertTrue(p.sectionFinished)
    }

    @Test fun progressDefaultsToAFreshCursor() {
        assertEquals(BookProgress("m1"),StudySnapshot().progress("m1"))
    }

    // —— 有界读取 ——
    @Test fun readBoundedNeverReadsMoreThanTheLimit() {
        val data=ByteArray(100_000){it.toByte()}
        val ten=ByteArrayInputStream(data).readBounded(10)
        assertEquals(10,ten.size)
        assertArrayEquals(data.copyOfRange(0,10),ten)
        assertEquals(0,ByteArrayInputStream(data).readBounded(0).size)
        // 上限大于可用数据时返回全部，不补齐。
        assertEquals(data.size,ByteArrayInputStream(data).readBounded(data.size+1).size)
    }

    // —— 备份校验 ——
    private fun node()=SyllabusNode("m1","math","","极限","第一章","","目标","练习",5,"资源","易错",1)
    private fun valid()=StudySnapshot(
        profiles=listOf(UserProfile(onboarded=true)),
        goals=listOf(ExamGoal()),
        subjects=listOf(Subject("math","数学",135)),
        nodes=listOf(node()),
        tasks=listOf(LearningTask("t1","m1",ds,"极限",30)),
        assignments=listOf(TaskAssignment("a1","t1",ds,540,570)))

    @Test fun validBackupPassesValidation() {
        BackupRules.validate(valid())
    }

    @Test fun backupRejectsBrokenProfileIdentityAndGraph() {
        assertTrue(runCatching{BackupRules.validate(valid().copy(profiles=emptyList()))}.isFailure)
        assertTrue(runCatching{BackupRules.validate(valid().copy(profiles=listOf(UserProfile(onboarded=true),UserProfile(id=2,onboarded=true))))}.isFailure)
        assertTrue(runCatching{BackupRules.validate(valid().copy(profiles=listOf(UserProfile(onboarded=false))))}.isFailure)
        assertTrue(runCatching{BackupRules.validate(valid().copy(goals=listOf(ExamGoal(),ExamGoal(id=2))))}.isFailure)
        // 前置指向不存在的知识点。
        assertTrue(runCatching{BackupRules.validate(valid().copy(nodes=listOf(node().copy(prerequisites="missing"))))}.isFailure)
    }

    @Test fun backupRejectsTasksOutsideDurationAndReferenceRules() {
        assertTrue(runCatching{BackupRules.validate(valid().copy(tasks=listOf(LearningTask("t1","m1",ds,"x",200))))}.isFailure)
        assertTrue(runCatching{BackupRules.validate(valid().copy(tasks=listOf(LearningTask("t1","m1",ds,"x",4))))}.isFailure)
        assertTrue(runCatching{BackupRules.validate(valid().copy(tasks=listOf(LearningTask("t1","missing",ds,"x",30))))}.isFailure)
        // 同一日期/知识点/类型只能有一条任务。
        val dup=listOf(LearningTask("t1","m1",ds,"a",30),LearningTask("t2","m1",ds,"b",30))
        assertTrue(runCatching{BackupRules.validate(valid().copy(tasks=dup))}.isFailure)
        // 知识点必须挂在已声明的科目上。
        assertTrue(runCatching{BackupRules.validate(valid().copy(subjects=emptyList()))}.isFailure)
        // 难度只能 1..3。
        assertTrue(runCatching{BackupRules.validate(valid().copy(tasks=listOf(LearningTask("t1","m1",ds,"x",30,difficulty=4))))}.isFailure)
    }

    @Test fun backupRejectsBrokenAssignments() {
        assertTrue(runCatching{BackupRules.validate(valid().copy(assignments=listOf(TaskAssignment("a1","t1",ds,570,570))))}.isFailure)
        assertTrue(runCatching{BackupRules.validate(valid().copy(assignments=listOf(TaskAssignment("a1","nope",ds,540,570))))}.isFailure)
        assertTrue(runCatching{BackupRules.validate(valid().copy(assignments=listOf(TaskAssignment("a1","t1",ds,540,1441))))}.isFailure)
    }

    @Test fun backupRejectsUnsafeAttachmentFileNames() {
        val unsafe=valid().copy(tasks=listOf(LearningTask("t1","m1",ds,"x",30)),
            images=listOf(EvidenceImage("i1","t1","../secret.jpg",0)))
        assertTrue(runCatching{BackupRules.validate(unsafe)}.isFailure)
        val safe=valid().copy(tasks=listOf(LearningTask("t1","m1",ds,"x",30)),
            images=listOf(EvidenceImage("i1","t1","abc-123_y.jpg",0)))
        BackupRules.validate(safe)
    }

    // —— 学习痕迹判定 ——
    private fun task()=LearningTask("t1","m1",ds,"极限",30)
    private fun base()=StudySnapshot(tasks=listOf(task()))

    @Test fun anyLearningArtifactCountsAsWorkOnATask() {
        val t=task();val s=base()
        assertFalse("全新任务没有学习痕迹",s.hasWork(t))
        assertTrue(s.copy(tasks=listOf(t.copy(steps=1))).hasWork(t))
        assertTrue(s.copy(images=listOf(EvidenceImage("i1","t1","a.jpg",0))).hasWork(t))
        assertTrue(s.copy(sessions=listOf(LearningSession("s1","t1",ds,60,0))).hasWork(t))
        assertTrue(s.copy(attempts=listOf(PracticeAttempt("a1","t1","m1",ds,80,0))).hasWork(t))
        assertTrue(s.copy(wrong=listOf(WrongQuestion("w1","t1","m1",null,"概念错","原因","思路",ds))).hasWork(t))
    }

    @Test fun quizAndNoteDraftsCountAsWork() {
        val t=task();val s=base()
        val draft=QuizDraft(selections=listOf(1,0,0,0,0),active=true)
        assertTrue(s.copy(versions=listOf(StudyPlanVersion("quiz-draft:t1",0,1,Gson().toJson(draft)))).hasWork(t))
        val untouchedDraft=QuizDraft(selections=List(5){0},active=true)
        assertFalse("没有实际作答的草稿不算痕迹",s.copy(versions=listOf(StudyPlanVersion("quiz-draft:t1",0,1,Gson().toJson(untouchedDraft)))).hasWork(t))
        assertTrue(s.copy(versions=listOf(StudyPlanVersion("task-note-draft:t1",0,1,Gson().toJson("写了一半")))).hasWork(t))
    }

    @Test fun hasAnyLearningLooksAtWholeProfile() {
        assertFalse(StudySnapshot().hasAnyLearning())
        assertTrue(StudySnapshot(sessions=listOf(LearningSession("s","t",ds,30,0))).hasAnyLearning())
        assertTrue(StudySnapshot(wrong=listOf(WrongQuestion("w","t","m1",null,"x","y","z",ds))).hasAnyLearning())
        assertFalse("零秒计时不算学习",StudySnapshot(sessions=listOf(LearningSession("s","t",ds,0,0))).hasAnyLearning())
    }

    @Test fun onlyUntouchedFutureGeneratedTasksAreReplaceableOrReplannable() {
        val t=task();val from=day
        assertTrue(base().replaceable(t,from))
        // 已经不是"未开始"就不能整体替换。
        assertFalse(base().copy(tasks=listOf(t.copy(status="学习中"))).replaceable(t,from))
        // 过去日期不可替换。
        assertFalse(base().replaceable(t,from.plusDays(1)))
        // 手动拖动过的时段受保护。
        assertFalse(base().copy(assignments=listOf(TaskAssignment("a1","t1",ds,540,570,manuallyMoved=true))).replaceable(t,from))
        // 有备注也不替换。
        assertFalse(base().copy(tasks=listOf(t.copy(note="补充说明"))).replaceable(t,from))
        // 默认手动来源不可自动重排，标记为生成的才可以。
        assertFalse(base().replannable(t,from))
        val generated=base().copy(versions=listOf(StudyPlanVersion("task-identity:t1",0,1,Gson().toJson(TaskIdentity("generated")))))
        assertTrue(generated.replannable(t,from))
        val horizon=base().copy(versions=listOf(StudyPlanVersion("task-identity:t1",0,1,Gson().toJson(TaskIdentity("horizon")))))
        assertTrue(horizon.replannable(t,from))
        assertFalse(horizon.copy(tasks=listOf(t.copy(note="已有笔记"))).replannable(t,from))
        val later=t.copy(date="2027-04-02")
        val outside=StudySnapshot(tasks=listOf(later),versions=listOf(StudyPlanVersion("task-identity:t1",0,1,Gson().toJson(TaskIdentity("horizon","m-1#0",0)))))
        assertFalse(outside.shownInCurrentPlan(later))
        assertTrue(outside.copy(tasks=listOf(later.copy(status="已完成"))).shownInCurrentPlan(later.copy(status="已完成")))
        assertTrue(StudySnapshot(tasks=listOf(later)).shownInCurrentPlan(later))
        assertEquals("自定义", planTaskKind(1, null, "轮次：基础\n这是旧计划"))
        assertEquals("基础", planTaskKind(2, "基础", "轮次：基础"))
        assertEquals("二轮巩固", planTaskKind(2, "二轮巩固", "轮次：二轮巩固"))
        try { planTaskKind(2, "自定义", "轮次：基础"); fail("类型和轮次不一致") } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("不一致")) }
        try { planTaskKind(2, "理解", "自选"); fail("不能识别的类型") } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("无法识别")) }
        assertEquals("自定义", planTaskKind(2, "自定义", "自选练习，没有轮次行"))
    }

    @Test fun moveAndFinishRulesFollowStatusAndWork() {
        val t=task()
        assertTrue(base().canMove(t))
        assertFalse(base().copy(tasks=listOf(t.copy(status="已完成"))).canMove(t))
        assertFalse(base().copy(tasks=listOf(t.copy(status="等待复习"))).canMove(t))
        assertFalse(base().copy(tasks=listOf(t.copy(status="已延期"))).canMove(t))
        assertFalse(base().copy(images=listOf(EvidenceImage("i1","t1","a.jpg",0))).canMove(t))
        assertFalse(t.finished())
        assertTrue(t.copy(status="已完成").finished())
        assertTrue(t.copy(status="等待复习").finished())
    }

    @Test fun continuationOriginIsDetected() {
        val other=LearningTask("child","m1",ds,"续学1",20)
        val s=StudySnapshot(tasks=listOf(other),
            versions=listOf(StudyPlanVersion("task-identity:child",0,1,Gson().toJson(TaskIdentity("continuation","t1")))))
        assertTrue(s.isCarried(other))
        assertFalse(StudySnapshot(tasks=listOf(other)).isCarried(other))
    }

    // —— 同日完成顺序：撤销/更正只阻挡真正的后续记录 ——
    @Test fun sameDayEarlierAttemptDoesNotBlockUndoLatest() {
        val day="2026-10-19"
        val earlier=PracticeAttempt("a1","t1","n1",day,80,0,"基础","")
        val latest=PracticeAttempt("a2","t2","n1",day,60,0,"基础","")
        // 完成顺序是先 a1 后 a2；撤销较晚的 a2 时，a1 是完成前的原态，不得阻挡
        assertFalse(completionUndoBlocked("n1","t2","a2",day,listOf(earlier,latest),emptyList(),setOf("a1")))
    }

    @Test fun sameDayLaterAttemptBlocksUndoEarlier() {
        val day="2026-10-19"
        val earlier=PracticeAttempt("a1","t1","n1",day,80,0,"基础","")
        val later=PracticeAttempt("a2","t2","n1",day,60,0,"基础","")
        // 撤销较早的 a1，同一天稍后的 a2 不属于 a1 的既有记录，必须保持阻挡
        assertTrue(completionUndoBlocked("n1","t1","a1",day,listOf(earlier,later),emptyList(),emptySet()))
    }

    @Test fun crossDayLaterAttemptBlocksEarlierDateDoesNot() {
        val earlier=PracticeAttempt("a1","t1","n1","2026-10-18",80,0,"基础","")
        val today=PracticeAttempt("a2","t2","n1","2026-10-19",60,0,"基础","")
        val tomorrow=PracticeAttempt("a3","t3","n1","2026-10-20",70,0,"基础","")
        assertFalse(completionUndoBlocked("n1","t2","a2","2026-10-19",listOf(earlier,today),emptyList(),setOf("a1")))
        assertTrue(completionUndoBlocked("n1","t2","a2","2026-10-19",listOf(earlier,today,tomorrow),emptyList(),setOf("a1","a2")))
    }

    @Test fun quizAttemptNeverCountsAsLaterCompletion() {
        val day="2026-10-19"
        val basic=PracticeAttempt("a1","t1","n1",day,80,0,"基础","")
        val quiz=PracticeAttempt("a2","t2","n1",day,90,1,"知识点小测","")
        // 撤销同一天的小测完成时，同日的基础完成若在它之前已存在，不属于后续记录
        assertFalse(completionUndoBlocked("n1","t2","a2",day,listOf(basic,quiz),emptyList(),setOf("a1")))
        // 撤销基础完成时，同日的小测不算完成记录，不阻挡
        assertFalse(completionUndoBlocked("n1","t1","a1",day,listOf(basic,quiz),emptyList(),setOf()))
    }

    @Test fun finishedTaskSameDayDoesNotBlockLaterDateDoes() {
        assertFalse(completionUndoBlocked("n1","t2","a2","2026-10-19",emptyList(),listOf("t1" to "2026-10-19")))
        assertTrue(completionUndoBlocked("n1","t2","a2","2026-10-19",emptyList(),listOf("t3" to "2026-10-20")))
    }

    @Test fun missingPriorAttemptIdsDefaultsToConservativeGuard() {
        val day="2026-10-19"
        val earlier=PracticeAttempt("a1","t1","n1",day,80,0,"基础","")
        val latest=PracticeAttempt("a2","t2","n1",day,60,0,"基础","")
        // 旧快照没有 priorAttemptIds：同日较早记录不能被伪造为原态，保守阻挡，不丢数据
        assertTrue(completionUndoBlocked("n1","t2","a2",day,listOf(earlier,latest),emptyList()))
    }

    @Test fun completionUndoKeepsPriorAttemptIdsThroughJson() {
        val entry=CompletionUndo("t2","n1","a2","2026-10-19","未开始","","",null,null,null,BookProgress("n1"),null,BookProgress("n1"),null,null,false,false,listOf("a1"))
        val entryJson=Gson().toJson(entry)
        val parsed=Gson().fromJson<CompletionUndo>(entryJson,object:TypeToken<CompletionUndo>(){}.type)
        assertEquals(listOf("a1"),parsed.priorAttemptIds)
        val legacyJson=Gson().toJson(CompletionUndo("t2","n1","a2","2026-10-19","未开始","","",null,null,null,BookProgress("n1"),null,BookProgress("n1"),null,null,false,false))
        val legacy=Gson().fromJson<CompletionUndo>(legacyJson,object:TypeToken<CompletionUndo>(){}.type)
        assertEquals(emptyList<String>(),legacy.priorAttemptIds)
    }

    @Test fun pendingWorkIgnoresZeroRemaindersAndDeadTasks() {
        val t=task()
        fun snap(id:String,minutes:Int)=StudySnapshot(tasks=listOf(t),
            versions=listOf(StudyPlanVersion(id,0,1,Gson().toJson(PendingWork(t.id,ds,minutes)))))
        assertEquals(0,snap("pending-work:t1",0).pendingWork().size)
        assertEquals(1,snap("pending-work:t1",20).pendingWork().size)
        val dead=StudySnapshot(tasks=emptyList(),
            versions=listOf(StudyPlanVersion("pending-work:gone",0,1,Gson().toJson(PendingWork("gone",ds,20)))))
        assertEquals(0,dead.pendingWork().size)
    }
}
