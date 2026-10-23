package cn.yanxu.study

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class RepositoryIntegrationTest {
    @Test fun weekendPlanPersistsTaskParentsAndRepeatedInitializationPreservesNodes()=runBlocking {
        val saturday=LocalDate.of(2026,10,24)
        val at=java.time.LocalDateTime.of(saturday,java.time.LocalTime.of(8,0))
        repo.planFoundation(saturday,at)
        val saved=repo.snapshot()
        val weekend=saved.tasks.filter{it.nodeId.startsWith(cn.yanxu.study.engine.WeekendCourses.NODE_PREFIX)}
        assertTrue(weekend.isNotEmpty())
        assertTrue(weekend.all{task->saved.nodes.any{it.id==task.nodeId}})
        val original=saved.nodes.first{it.id=="weekend-mcu"}.copy(objective="用户保留的学习目标")
        repo.dao.putNodes(listOf(original))
        repo.initialize(includePersonalSchedule=false)
        assertEquals(original,repo.snapshot().nodes.first{it.id==original.id})
        assertEquals(6,repo.snapshot().nodes.count{it.id.startsWith("weekend-")})
    }

    private val context: Context=ApplicationProvider.getApplicationContext()
    private lateinit var db: StudyDatabase
    private lateinit var repo: Repository
    private val today=LocalDate.now()
    @Before fun setUp()=runBlocking {
        context.deleteDatabase("integration.db")
        db=Room.databaseBuilder(context,StudyDatabase::class.java,"integration.db").build()
        repo=Repository(context,db);repo.initialize(includePersonalSchedule=false)
        repo.saveProfile(UserProfile(startDate=today.toString(),onboarded=true),ExamGoal())
        repo.plan(today)
    }
    @After fun cleanup(){db.close();context.deleteDatabase("integration.db")}

    private fun fixture(): Uri {
        val file=File(context.cacheDir,"test-evidence.jpg")
        val bitmap=Bitmap.createBitmap(40,60,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)};bitmap.recycle()
        return Uri.fromFile(file)
    }

    @Test fun multiPhotoCompletionWrongReviewAndRestart()=runBlocking {
        val t=repo.snapshot().tasks.first{it.date==today.toString() && it.kind=="理解"}
        repo.attach(t.id,fixture(),"第一张",false);repo.attach(t.id,fixture(),"订正",true)
        assertEquals(2,repo.snapshot().images.size)
        repo.saveSession(t,"session",300)
        val current=repo.snapshot().tasks.first{it.id==t.id}
        repo.complete(current,60,1,"","基础","概念不清",repo.snapshot().progress(current.nodeId).copy(locator="P2", nextExercise="2"))
        val image=repo.snapshot().images.first()
        repo.addWrong(t,image,"概念不清","混淆定义","重新解释定义并练习")
        var s=repo.snapshot()
        assertEquals(5,s.mastery.first{it.nodeId==t.nodeId}.state)
        assertEquals(today.plusDays(1).toString(),s.reviews.first{it.nodeId==t.nodeId}.dueDate)
        assertEquals(1,s.wrong.size)
        db.close();db=Room.databaseBuilder(context,StudyDatabase::class.java,"integration.db").build();repo=Repository(context,db)
        s=repo.snapshot();assertEquals(2,s.images.size);assertEquals(300,s.sessions.single().seconds.toInt())
        s.images.forEach{assertTrue(File(repo.evidenceDir,it.fileName).length()>0)}
    }

    @Test fun replanKeepsEvidenceAndLearningHistory()=runBlocking {
        val t=repo.snapshot().tasks.first{it.date==today.toString()}
        repo.attach(t.id,fixture(),"学习记录",false)
        val before=repo.snapshot()
        repo.saveProfile(before.profile.copy(dailyMinutes=60),before.goal)
        repo.plan(today,recalculate=true)
        val after=repo.snapshot()
        assertTrue(after.tasks.any{it.id==t.id});assertEquals(before.images,after.images)
        repo.defer(after.tasks.first{it.id==t.id})
        assertEquals(1,repo.snapshot().images.size)
        assertTrue(repo.snapshot().assignments.any{it.taskId==t.id})
    }

    @Test fun zipRoundTripAndPreviewDoesNotMutate()=runBlocking {
        val t=repo.snapshot().tasks.first{it.date==today.toString()}
        repo.bindSampleQuiz(t)
        repo.saveQuiz(t.id,repo.questions(repo.snapshot(),t).map{it.answers},0)
        repo.attach(t.id,fixture(),"备份图片",false)
        val backup=BackupManager(repo)
        val uri=Uri.fromFile(File(context.cacheDir,"roundtrip.zip"))
        backup.export(uri)
        val before=repo.snapshot()
        val preview=backup.preview(uri)
        assertEquals(before,repo.snapshot())
        repo.dao.put(before.goal.copy(school="恢复测试"))
        backup.restore(preview)
        val after=repo.snapshot()
        assertEquals(before.goal,after.goal);assertEquals(before.tasks,after.tasks)
        assertEquals(before.attempts,after.attempts)
        assertEquals(100,repo.quizResult(after.attempts.first{it.taskId==t.id && it.mode in setOf("知识点小测","应用小测")})!!.accuracy)
        assertEquals(before.images.size,after.images.size)
        assertEquals(before.images.first().caption,after.images.first().caption)
        assertTrue(File(repo.evidenceDir,after.images.first().fileName).isFile)
    }

    @Test fun quizRetakePersistsAcrossRestartAndProtectsTheTaskDuringReplan()=runBlocking {
        val task=repo.snapshot().tasks.first{it.date==today.toString()}
        val questions=repo.bindSampleQuiz(task)
        repo.saveQuiz(task.id,questions.map{it.answers},0)
        assertEquals(100,repo.snapshot().attempts.single().accuracy)
        repo.saveQuiz(task.id,repo.questions(repo.snapshot(),task).map{q->listOf(q.options.indices.first{it !in q.answers})},1)
        assertEquals(setOf(0,100),repo.snapshot().attempts.map{it.accuracy}.toSet())
        assertTrue(repo.snapshot().mastery.isEmpty())
        repo.plan(today,recalculate=true)
        assertTrue(repo.snapshot().tasks.any{it.id==task.id})
        db.close();db=Room.databaseBuilder(context,StudyDatabase::class.java,"integration.db").build();repo=Repository(context,db)
        assertEquals(0,repo.quizResult(repo.snapshot().attempts.maxBy{repo.quizResult(it)?.submittedAt ?: 0})!!.accuracy)
    }

    @Test fun oldInstallationLoadsProvidedTimetableOnceAndKeepsUserChanges()=runBlocking {
        assertTrue(repo.snapshot().courses.isEmpty())
        repo.initialize()
        val loaded=repo.snapshot()
        assertEquals(36,loaded.courses.size)
        assertTrue(loaded.versions.any{it.id==PERSONAL_TIMETABLE_VERSION})
        val course=loaded.courses.first().copy(name="已校正的课程")
        repo.dao.putCourses(listOf(course));repo.initialize()
        assertEquals(course,repo.snapshot().courses.first{it.id==course.id})
        repo.dao.clearCourses();repo.initialize()
        assertTrue(repo.snapshot().courses.isEmpty())
    }

    @Test fun upgradeReplacesUntouchedOldForecastWithTinyBookTasksAndBacksThemUp()=runBlocking {
        repo.initialize()
        val original=repo.snapshot()
        val protected=original.tasks.first{it.date==today.toString()}
        repo.saveSession(protected,"keep-learning",120)
        repo.initialize()
        var current=repo.snapshot()
        assertTrue(current.tasks.any{it.id==protected.id})
        assertTrue(current.sessions.any{it.id=="keep-learning"})
        assertNotNull(cn.yanxu.study.engine.StudyProgram.from(current))
        assertEquals(36,current.courses.size)
        assertTrue(current.tasks.filter{it.date>today.toString()}.all{it.customSource.startsWith("书籍：")})
        val future=current.tasks.first{it.date>today.toString()}
        assertTrue(future.minutes in 5..60)
        val backup=BackupManager(repo);val uri=Uri.fromFile(File(context.cacheDir,"tiny-backup.zip"))
        backup.export(uri);val preview=backup.preview(uri)
        assertTrue(preview.bundle.data.tasks.any{it.id==future.id && it.customSource==future.customSource})
        backup.discard(preview)
        repo.plan(today,recalculate=true);current=repo.snapshot()
        assertTrue(current.tasks.any{it.id==protected.id})
        assertEquals(current.tasks.size,current.tasks.map{Triple(it.date,it.nodeId,it.kind)}.distinct().size)
        repo.plan(today.plusDays(1),now=today.plusDays(1).atTime(7,0))
        // 2026-10-21 起当天额度按真实可排容量的 90% 给，不再是 25 分钟起步。
        val tomorrow=repo.snapshot()
        val planned=tomorrow.tasks.filter{it.date==today.plusDays(1).toString()}.sumOf{it.minutes}
        assertTrue("排入不应超过当天容量目标",planned<=cn.yanxu.study.engine.Planner.suggestedMinutes(tomorrow,today.plusDays(1)))
    }

    @Test fun completionNeedsEvidenceOrExplicitReason()=runBlocking {
        val t=repo.snapshot().tasks.first{it.date==today.toString()}
        var rejected=false
        try{repo.complete(t,90,0,"","基础","")}catch(e:IllegalArgumentException){rejected=true}
        assertTrue(rejected);assertTrue(repo.snapshot().attempts.isEmpty())
        repo.complete(t,90,0,"纸质练习，已核对答案","基础","",repo.snapshot().progress(t.nodeId).copy(locator="P2", nextExercise="2"))
        assertEquals(1,repo.snapshot().attempts.size)
    }

    @Test fun rolloverNotifiesBeforeMovingAndPreservesEvidenceAndNeverRepeatsThatDay()=runBlocking {
        repo.dao.clearTasks()
        repo.saveProgram(cn.yanxu.study.engine.StudyProgram(startDate=today.minusDays(1).toString()),replan=false)
        val late=LearningTask("late","cs-118",today.minusDays(1).toString(),"王道计网续学",5,"理解",steps=3,note="我自己的笔记")
        repo.dao.putTasks(listOf(late));repo.attach(late.id,fixture(),"保留图片",false);repo.saveSession(late,"old-session",60)
        var calls=0
        val record=repo.rollOverdue(today.atTime(7,0)){_,count->
            calls++;assertEquals(1,count);assertEquals(late.date,repo.snapshot().tasks.single().date);true
        }!!
        val after=repo.snapshot();val moved=after.tasks.first{it.id==late.id}
        assertTrue(record.notified);assertEquals(late.date,moved.date);assertEquals(3,moved.steps)
        assertTrue(moved.note.contains("我自己的笔记"));assertEquals("已延期",moved.status)
        assertTrue(after.tasks.any{it.date==today.toString() && after.identity(it).parentId==late.id})
        assertEquals(late.id,after.images.single().taskId);assertEquals(60L,after.sessions.single().seconds)
        assertEquals(1,after.assignments.count{a->after.tasks.any{it.id==a.taskId && after.identity(it).parentId==late.id}})
        assertNull(repo.rollOverdue(today.atTime(8,0)){_,_->calls++;true});assertEquals(1,calls)
        repo.plan(today,now=today.atTime(0,5),recalculate=true)
        assertTrue(repo.snapshot().tasks.any{it.id==late.id})
    }

    @Test fun rolloverRespectsRestAndManualCollisionsAndKeepsPendingTasks()=runBlocking {
        repo.dao.clearTasks();repo.saveProgram(cn.yanxu.study.engine.StudyProgram(startDate=today.minusDays(1).toString()),replan=false)
        val old=LearningTask("old","cs-118",today.minusDays(1).toString(),"旧任务",5,"理解")
        val manual=LearningTask("manual","cs-118",today.toString(),"手动保留",5,"理解",note="保留")
        repo.dao.putTasks(listOf(old,manual));repo.dao.putAvailability(listOf(StudyAvailability("today-rest",today.dayOfWeek.value,0,1440,true)))
        repo.rollOverdue(today.atTime(7,0))
        val s=repo.snapshot();assertEquals(1,s.tasks.count{it.date==today.toString()});assertTrue(s.assignments.none{it.date==today.toString()})
        assertEquals("理解",s.tasks.first{it.id==manual.id}.kind)
        assertEquals(s.tasks.size,s.tasks.map{Triple(it.date,it.nodeId,it.kind)}.distinct().size)
        assertEquals(old.date,s.tasks.first{it.id==old.id}.date)
        assertEquals(5,s.record<PendingWork>("pending-work:${old.id}")!!.remainingMinutes)
        val backup=BackupManager(repo);val uri=Uri.fromFile(File(context.cacheDir,"rollover.zip"));backup.export(uri)
        val preview=backup.preview(uri);assertEquals(1,RolloverRecord.all(preview.bundle.data).size);backup.discard(preview)
    }

    @Test fun movingUnfinishedTasksCannotArtificiallyEarnAGrowthDay()=runBlocking {
        repo.dao.clearTasks();val yesterday=today.minusDays(1)
        repo.saveProgram(cn.yanxu.study.engine.StudyProgram(startDate=yesterday.toString()),replan=false)
        repo.dao.putTasks((1..5).map{LearningTask("past-$it","cs-118",yesterday.toString(),"旧任务$it",5,"类型$it",status=if(it==1)"等待复习" else "未开始")})
        repo.rollOverdue(today.atTime(0,5))
        val s=repo.snapshot()
        // 额度只由当天真实可排容量决定：手动延期与旧完成记录都不再改变它。
        val target=cn.yanxu.study.engine.Planner.suggestedMinutes(s,today)
        assertEquals(target,cn.yanxu.study.engine.StudyProgram.from(s)!!.minutes(s,today,today))
        assertEquals(yesterday.toString(),s.tasks.first{it.id=="past-1"}.date)
        assertTrue(s.assignments.filter{it.date==today.toString()}.sumOf{it.endMinute-it.startMinute}<=target)
    }

    @Test fun courseCollisionCannotBeManuallySaved()=runBlocking {
        val t=repo.snapshot().tasks.first{it.date==today.toString()}
        repo.dao.putCourses(listOf(CourseSchedule("course","实验",today.dayOfWeek.value,540,660,exactDate=today.toString())))
        var rejected=false
        try{repo.moveTask(t,today,550,30,t.title,"","")}catch(e:IllegalArgumentException){rejected=true}
        assertTrue(rejected)
        repo.plan(today,recalculate=true)
        assertTrue(repo.snapshot().assignments.filter{it.date==today.toString()}.all{it.startMinute>=660})
    }

    @Test fun invalidBackupCannotWriteOutsideStaging()=runBlocking {
        val file=File(context.cacheDir,"bad.zip")
        java.util.zip.ZipOutputStream(file.outputStream()).use{zip->zip.putNextEntry(java.util.zip.ZipEntry("../escape.txt"));zip.write("bad".toByteArray());zip.closeEntry()}
        val before=repo.snapshot();var rejected=false
        try{BackupManager(repo).preview(Uri.fromFile(file))}catch(e:IllegalArgumentException){rejected=true}
        assertTrue(rejected);assertEquals(before,repo.snapshot())
    }

    @Test fun planImportValidatesPreviewAndCanUndo()=runBlocking {
        val s=repo.snapshot();val node=s.nodes.first{it.prerequisites.isEmpty() && it.subjectId=="math"}
        val file=File(context.cacheDir,"plan.json")
        file.writeText("""{"format":"yanxu-plan","version":1,"tasks":[{"id":"custom-1","nodeId":"${node.id}","date":"$today","title":"重新理解基础","minutes":30,"startMinute":540,"difficulty":1,"source":"自选练习"}]}""")
        val backup=BackupManager(repo);val plan=backup.previewPlan(Uri.fromFile(file))
        assertEquals(s,repo.snapshot());backup.applyPlan(plan)
        assertTrue(repo.snapshot().tasks.any{it.id=="custom-1"})
        backup.undoPlan();assertEquals(s.tasks,repo.snapshot().tasks)
    }
    @Test fun queuedStepUpdatesAndSubmissionKeepAllProgress()=runBlocking {
        val stale=repo.snapshot().tasks.first{it.date==today.toString()}
        repo.toggleStep(stale.id,0);repo.toggleStep(stale.id,1)
        repo.complete(stale,90,0,"Paper practice","基础","",repo.snapshot().progress(stale.nodeId).copy(locator="P2", nextExercise="2"))
        val saved=repo.snapshot().tasks.first{it.id==stale.id}
        assertEquals(3,saved.steps)
        assertEquals("等待复习",saved.status)
        repo.toggleStep(stale.id,2)
        assertEquals("等待复习",repo.snapshot().tasks.first{it.id==stale.id}.status)
    }
    @Test fun personalTimetablePreservesWeekExceptionsAndAvoidsEveryClass()=runBlocking {
        repo.dao.clearTasks()
        val preset=repo.personalTimetable()
        val periods=preset.getAsJsonArray("periodPairs").map{val p=it.asJsonArray;PeriodTime(p[0].asInt,p[1].asInt)}
        repo.applyPersonalTimetable(periods,preset["semesterStart"].asString)
        var s=repo.snapshot()
        assertEquals(36,s.courses.size)
        val semester=LocalDate.of(2026,9,7)
        fun scheduled(prefix: String,date: String)=s.courses.any{it.id.startsWith(prefix) && cn.yanxu.study.engine.Planner.courseApplies(it,LocalDate.parse(date),semester)}
        assertTrue(scheduled("personal:sat-design","2026-11-07"))
        assertFalse(scheduled("personal:sat-design","2026-11-14"))
        assertTrue(scheduled("personal:sat-design","2026-12-26"))
        assertTrue(scheduled("personal:sun-practice","2026-10-18"))
        assertFalse(scheduled("personal:sun-practice","2026-10-25"))
        assertTrue(scheduled("personal:sun-practice","2026-12-20"))
        assertTrue(s.courses.filter{it.category.contains("第9–10节")}.all{it.startMinute==1140 && it.endMinute==1230})
        val preview=cn.yanxu.study.engine.Planner.generate(s.copy(tasks=emptyList(),assignments=emptyList()),semester,84)
        assertTrue(preview.tasks.isNotEmpty())
        preview.assignments.forEach{a->assertTrue(s.courses.none{c->cn.yanxu.study.engine.Planner.courseApplies(c,LocalDate.parse(a.date),semester) && a.startMinute<c.endMinute && a.endMinute>c.startMinute})}
        repo.applyPersonalTimetable(periods,preset["semesterStart"].asString)
        s=repo.snapshot();assertEquals(36,s.courses.size)
    }
    @Test fun upgradeRepairsLegacyForecastButKeepsEvidenceManualAndImportedTasks()=runBlocking {
        repo.dao.clearTasks()
        val date=today.plusDays(1).toString()
        val initial=repo.snapshot()
        val m=initial.nodes.first{it.subjectId=="math" && it.prerequisites.isEmpty()}
        val c=initial.nodes.first{it.subjectId=="cpp" && it.prerequisites.isEmpty()}
        val e=initial.nodes.first{it.subjectId=="english" && it.prerequisites.isEmpty()}
        val photo=LearningTask("r1:$date:${m.id}:理解",m.id,date,"已有照片",30,"理解")
        val manual=LearningTask("r1:$date:${m.id}:练习",m.id,date,"手动调整",20,"练习")
        val imported=LearningTask("imported",e.id,date,"导入的任务",20,customSource="我的黄皮书安排")
        val old=LearningTask("r1:$date:${c.id}:复习",c.id,date,"旧预排",20,"复习")
        val far=old.copy(id="r1:far",date=today.plusDays(9).toString())
        repo.dao.putTasks(listOf(photo,manual,imported,old,far))
        repo.dao.putAssignments(listOf(TaskAssignment(photo.id,photo.id,date,540,570),TaskAssignment(manual.id,manual.id,date,840,860,true),TaskAssignment(imported.id,imported.id,date,1140,1160),TaskAssignment(old.id,old.id,date,575,595)))
        repo.attach(photo.id,fixture(),"必须保留",false)
        listOf(photo,manual,old,far).forEach{repo.putRecord("task-identity:${it.id}",TaskIdentity("generated"))}
        repo.putRecord("task-identity:${imported.id}",TaskIdentity("import"))
        repo.plan(today.plusDays(1),now=today.atTime(16,49))
        val after=repo.snapshot()
        assertTrue(after.tasks.any{it.id==photo.id});assertTrue(after.tasks.any{it.id==manual.id});assertTrue(after.tasks.any{it.id==imported.id})
        assertFalse(after.tasks.any{it.id==old.id || it.id==far.id})
        assertTrue(after.images.any{it.taskId==photo.id})
        assertEquals(840,after.assignments.first{it.taskId==manual.id}.startMinute)
        assertTrue(after.tasks.any{it.date==far.date && it.id.startsWith("r${cn.yanxu.study.engine.Planner.RULE_VERSION}:")})
    }
    @Test fun replanAtAfternoonKeepsCompletedWorkAndNeverAddsPastAssignments()=runBlocking {
        repo.dao.clearTasks()
        repo.plan(today,now=today.atTime(8,0))
        val morning=repo.snapshot().tasks.first{it.date==today.toString() && it.kind=="理解" && it.nodeId.startsWith("math")}
        repo.complete(morning,90,0,"Paper work","基础","",repo.snapshot().progress(morning.nodeId).copy(locator="P2", nextExercise="2"))
        repo.plan(today,now=today.atTime(16,49))
        val after=repo.snapshot()
        assertEquals("等待复习",after.tasks.first{it.id==morning.id}.status)
        assertTrue(after.assignments.filter{a->a.date==today.toString() && a.taskId!=morning.id}.all{it.startMinute>=1010})
    }
}

