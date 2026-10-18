package cn.yanxu.study

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate

/** Audit probes assert observed defects, NOT desired behavior. Kept outside the app after this audit. */
class UsabilityAuditProbeTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private val today=LocalDate.now()
    companion object {private val observations=mutableListOf<Map<String,Any>>()}
    @Before fun setup()=runBlocking {
        Assume.assumeTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        db=Room.inMemoryDatabaseBuilder(context,StudyDatabase::class.java).build()
        repo=Repository(context,db);repo.initialize(includePersonalSchedule=false)
        repo.saveProfile(UserProfile(startDate=today.toString(),onboarded=true),ExamGoal())
        repo.dao.putAvailability((1..7).map{StudyAvailability("audit-$it",it,0,1440)})
    }
    @After fun finish() {
        File(context.getExternalFilesDir(null),"audit-probes.json").writeText(com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(observations))
        if(::db.isInitialized)db.close()
    }
    private fun record(id:String,vararg values:Pair<String,Any>) {observations+=mapOf("id" to id)+values}
    private suspend fun program()=repo.saveProgram(StudyProgram(startDate=today.minusDays(7).toString()),replan=false)
    private fun task(id:String="audit-task",date:LocalDate=today,node:String="cs-118",minutes:Int=5,kind:String="理解",source:String="")=LearningTask(id,node,date.toString(),"审计任务",minutes,kind,customSource=source)
    private fun planFile(id:String,date:LocalDate,node:String="cpp-067"):Uri {
        val f=File(context.cacheDir,"audit-import.json")
        f.writeText("""{"format":"yanxu-plan","version":1,"tasks":[{"id":"$id","nodeId":"$node","date":"$date","title":"审计导入","minutes":5,"startMinute":600,"difficulty":1,"source":"自备书章节"}]}""")
        return Uri.fromFile(f)
    }
    @Test fun submittedLowScoreIsRoastedAsUnfinished()=runBlocking {
        val t=task();repo.dao.putTasks(listOf(t));repo.complete(t,40,0,"纸质练习已完成","基础","")
        assertEquals("需要巩固",repo.snapshot().tasks.single().status)
        val r=repo.rollOverdue(today.plusDays(1).atTime(0,5))!!
        assertEquals(1,r.moved.size);record("A01","submittedAttempts" to 1,"roastedAsUnfinished" to true)
    }
    @Test fun manualDeferralDoesNotActuallyMoveToNextDay()=runBlocking {
        val t=task(date=today.minusDays(1));repo.dao.putTasks(listOf(t));repo.defer(t)
        assertNull(repo.rollOverdue(today.atTime(0,5)))
        assertEquals(t.date,repo.snapshot().tasks.single().date);record("A02","status" to "已延期","stillOnOldDate" to true)
    }
    @Test fun longCarriedTaskCannotFitAndBlocksAllNewTasksOnTwoDays()=runBlocking {
        program();val t=task(date=today.minusDays(1),minutes=60);repo.dao.putTasks(listOf(t))
        for(d in listOf(today,today.plusDays(1))) {
            repo.rollOverdue(d.atTime(0,5));val s=repo.snapshot()
            assertEquals(25,StudyProgram.from(s)!!.minutes(s,d,d))
            assertEquals(60,s.tasks.first{it.id==t.id}.minutes)
            assertTrue(s.assignments.none{it.date==d.toString()})
            assertEquals(1,s.tasks.count{it.date==d.toString()})
        }
        record("A03","budget" to 25,"pendingMinutes" to 60,"scheduledOnBothDays" to 0)
    }
    @Test fun sevenDaysOfForecastBecomeThirtyFiveDebtsWithoutLearning()=runBlocking {
        program();val s=repo.snapshot();val p=Planner.generate(s,today,7,asOfDate=today)
        assertEquals(35,p.tasks.size);repo.dao.putTasks(p.tasks);repo.dao.putAssignments(p.assignments)
        val r=repo.rollOverdue(today.plusDays(7).atTime(0,5))!!
        assertEquals(35,r.moved.size);record("A04","forecastTasks" to 35,"convertedToDebt" to r.moved.size)
    }
    @Test fun importedCustomTaskSurvivesReplacementAndOverlapsTheNewPlan()=runBlocking {
        val d=today.plusDays(1);val old=task("old-import",d,"cs-097",kind="自定义",source="我导入的教材章节")
        repo.dao.putTasks(listOf(old));repo.dao.putAssignments(listOf(TaskAssignment(old.id,old.id,d.toString(),600,605)))
        val p=BackupManager(repo).previewPlan(planFile("new-import",d));BackupManager(repo).applyPlan(p)
        val overlaps=repo.snapshot().assignments.count{it.date==d.toString() && it.startMinute==600}
        assertEquals(2,overlaps);record("A05","tasksAtSameTime" to overlaps,"oldTaskStillExists" to true)
    }
    @Test fun staleImportPreviewIgnoresANewCourseAddedAfterPreview()=runBlocking {
        val d=today.plusDays(1);val manager=BackupManager(repo);val p=manager.previewPlan(planFile("stale-plan",d))
        repo.saveCourse(CourseSchedule("new-course","临时课程",d.dayOfWeek.value,600,660,exactDate=d.toString()))
        manager.applyPlan(p)
        assertTrue(repo.snapshot().assignments.any{it.taskId=="stale-plan" && it.startMinute==600})
        record("A06","previewThenCourseThenApply" to "accepted overlapping plan")
    }
    @Test fun taskWithSavedQuizIsNotProtectedWhenAddingACourse()=runBlocking {
        val d=today.plusDays(1);val t=task("r3:quiz-protected",d,source="书籍：王道")
        repo.dao.putTasks(listOf(t));repo.dao.putAssignments(listOf(TaskAssignment(t.id,t.id,d.toString(),600,605)))
        repo.saveQuiz(t.id,repo.quizBank.questions(t.nodeId).map{it.answers},0)
        repo.saveCourse(CourseSchedule("c","新课程",d.dayOfWeek.value,600,660,exactDate=d.toString()))
        assertTrue(repo.snapshot().assignments.any{it.taskId==t.id && it.startMinute==600})
        record("A07","quizProtectedTaskOverlapsCourse" to true)
    }
    @Test fun courseSaveAllowsOnlyFiveMinutesInsteadOfFifteenMinuteBuffer()=runBlocking {
        val d=today.plusDays(1);val t=task(date=d);repo.dao.putTasks(listOf(t))
        repo.dao.putAssignments(listOf(TaskAssignment(t.id,t.id,d.toString(),590,595,true)))
        repo.saveCourse(CourseSchedule("c","新课程",d.dayOfWeek.value,600,660,exactDate=d.toString()))
        assertEquals(595,repo.snapshot().assignments.first{it.taskId==t.id}.endMinute)
        record("A08","actualCourseBufferMinutes" to 5,"claimedBufferMinutes" to 15)
    }
    @Test fun deferringFourTasksMakesTwentyPercentCompletionLookStable()=runBlocking {
        program();val yesterday=today.minusDays(1)
        val tasks=(1..5).map{task("growth-$it",yesterday,kind="类型$it").copy(status=if(it==1)"等待复习" else "已延期")}
        repo.dao.putTasks(tasks);val s=repo.snapshot()
        assertEquals(27,StudyProgram.from(s)!!.minutes(s,today,today))
        record("A09","finishedOutOfFive" to 1,"newBudgetMinutes" to 27)
    }
    @Test fun englishNeverAdvancesToItsEligibleReadingAndVocabularyNodes()=runBlocking {
        program();var s=repo.snapshot()
        s=s.copy(mastery=s.nodes.filter{it.subjectId=="english"}.map{MasteryRecord(it.id,state=2)})
        val english=Planner.generate(s,today,84,asOfDate=today).tasks.filter{it.nodeId.startsWith("english")}.map{it.nodeId}.toSet()
        assertEquals(setOf("english-129","english-134"),english)
        record("A10","englishNodeIdsAfter84Days" to english.toList())
    }
    @Test fun dueReviewsAreIgnoredInDefaultMode()=runBlocking {
        program();var s=repo.snapshot()
        s=s.copy(mastery=s.nodes.map{MasteryRecord(it.id,state=2)},reviews=listOf(ReviewSchedule("cs-126",today.toString())))
        val p=Planner.generate(s,today,1)
        assertTrue(p.tasks.none{it.kind=="复习"});assertTrue(p.tasks.none{it.nodeId=="cs-126"})
        record("A11","dueNode" to "cs-126","reviewTasksGenerated" to 0)
    }
    @Test fun fiveQuestionQuizIsAllocatedExactlyOneMinute()=runBlocking {
        program();val s=repo.snapshot();val t=Planner.generate(s,today,1).tasks.first()
        val step=TaskGuide.forTask(t,s.nodes.first{it.id==t.nodeId}).steps.last()
        assertEquals(1,step.minutes);assertTrue(step.text.contains("5道"));record("A12","quizQuestions" to 5,"minutesAllocated" to 1)
    }
    @Test fun futureTaskQuizCanBeSavedTodayWithoutCompletingTheTask()=runBlocking {
        program();val t=task(date=today.plusDays(10));val done=task("finished-today").copy(status="等待复习")
        repo.dao.putTasks(listOf(t,done));val before=repo.snapshot()
        assertEquals(27,StudyProgram.from(before)!!.minutes(before,today.plusDays(1),today.plusDays(1)))
        repo.saveQuiz(t.id,repo.quizBank.questions(t.nodeId).map{listOf((it.answers.first()+1)%4)},0)
        val s=repo.snapshot();assertEquals(today.toString(),s.attempts.single().date);assertEquals("未开始",s.tasks.single{it.id==t.id}.status)
        assertEquals(25,StudyProgram.from(s)!!.minutes(s,today.plusDays(1),today.plusDays(1)))
        record("A13","futureTaskOffsetDays" to 10,"quizSavedWithTodayDate" to true,"budgetWithoutFutureQuiz" to 27,"budgetWithFutureQuiz" to 25)
    }
    @Test fun networkMicroStepAndLocalMaterialOpenDifferentTopics()=runBlocking {
        val n=repo.snapshot().nodes.first{it.id=="cs-118"};val material=StudyMaterials.assignment(n,5,1)
        assertTrue(material.read.contains("分层"));val point=repo.localStudyLibrary.forNode(n.id).first()
        assertEquals("1.1",point.code);record("A14","bookTopic" to "分层","localMaterialTopic" to point.title)
    }
    @Test fun changingEditableChapterNameSilentlyRemovesTheTrack()=runBlocking {
        program();val s=repo.snapshot();val nodes=s.nodes.map{if(it.chapter=="计算机网络")it.copy(chapter="计网笔记") else it}
        val p=Planner.generate(s.copy(nodes=nodes),today,1)
        assertTrue(p.tasks.none{t->nodes.first{it.id==t.nodeId}.chapter=="计网笔记"})
        record("A15","renamedChapter" to "计网笔记","networkTasksGenerated" to 0)
    }
    @Test fun evenACompletedTaskCanBeDeferredWithoutConfirmationOrUndo()=runBlocking {
        val t=task();repo.dao.putTasks(listOf(t));repo.complete(t,100,0,"已做完纸质练习","基础","")
        val done=repo.snapshot().tasks.single();assertEquals("等待复习",done.status)
        repo.defer(done);val s=repo.snapshot()
        assertEquals("已延期",s.tasks.single().status);assertEquals(2,s.mastery.single().state)
        record("A16","completedStatusAfterDefer" to "已延期","masteryStillPassed" to true)
    }
    @Test fun retakingAQuizErasesYesterdaysLowScoreAndChangesGrowthHistory()=runBlocking {
        program();val t=task(date=today.minusDays(1)).copy(status="等待复习");repo.dao.putTasks(listOf(t))
        repo.dao.putAttempts(listOf(PracticeAttempt("quiz:${t.id}",t.id,t.nodeId,t.date,40,0,"知识点小测")))
        var s=repo.snapshot();assertEquals(25,StudyProgram.from(s)!!.minutes(s,today,today))
        repo.saveQuiz(t.id,repo.quizBank.questions(t.nodeId).map{it.answers},0)
        s=repo.snapshot();assertEquals(27,StudyProgram.from(s)!!.minutes(s,today,today))
        assertTrue(s.attempts.none{it.date==t.date});record("A17","budgetBeforeRetake" to 25,"budgetAfterRetake" to 27,"oldScoreGone" to true)
    }
    @Test fun exportedCollaborationProgressOmitsTheActiveProgram()=runBlocking {
        program();val f=File(context.cacheDir,"audit-progress.json");BackupManager(repo).exportProgress(Uri.fromFile(f))
        val root=com.google.gson.JsonParser.parseString(f.readText()).asJsonObject
        assertTrue(repo.snapshot().versions.any{it.id==StudyProgram.ID})
        assertEquals(0,root.getAsJsonObject("data").getAsJsonArray("versions").size())
        record("A18","programExistsInApp" to true,"versionsExported" to 0)
    }
    @Test fun semesterStartLabelSaysMondayButTuesdayIsAccepted()=runBlocking {
        val tuesday=today.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.TUESDAY))
        val s=repo.snapshot();repo.saveProfile(s.profile.copy(semesterStart=tuesday.toString()),s.goal)
        assertEquals(tuesday.toString(),repo.snapshot().profile.semesterStart)
        record("A19","semesterStartWeekdayAccepted" to "TUESDAY")
    }
    @Test fun twoPackagedNetworkTopicsCannotBeReachedFromAnyNetworkTask() {
        val library=repo.localStudyLibrary
        val reachable=(118..128).flatMap{library.forNode("cs-$it")}.map{it.code}.toSet()
        val missing=library.points.filter{it.code !in reachable}.map{it.code}
        assertEquals(setOf("1.2","1.5"),missing.toSet())
        record("A20","packagedTopics" to library.points.size,"reachableTopics" to reachable.size,"unreachableCodes" to missing)
    }
}
