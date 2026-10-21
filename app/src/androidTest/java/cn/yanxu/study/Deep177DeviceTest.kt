package cn.yanxu.study

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 用独立审计的受控数据重放 D01、D02、D03、D05、D08、D10、D11 和小测绑定。不写审计回执，不改原失败证据。 */
class Deep177DeviceTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private lateinit var oldPrefs:String
    private lateinit var node:String
    private val today=LocalDate.now()
    private val started=System.currentTimeMillis()

    @Before fun seed()=runBlocking {
        context.deleteDatabase("deep177.db")
        db=Room.databaseBuilder(context,StudyDatabase::class.java,"deep177.db").build()
        repo=Repository(context,db)
        repo.initialize(false)
        oldPrefs=repo.exportPreferences()
        repo.restorePreferences("""{"settings":{"reminders":false,"roastNotifications":false,"roast-rollover":false},"motivation":{"notification-asked":true}}""")
        val s=repo.snapshot()
        repo.saveProfile(s.profile.copy(onboarded=true,startDate=today.toString()),s.goal)
        repo.dao.clearTasks();repo.dao.clearCourses();repo.dao.clearAvailability()
        repo.dao.putAvailability((1..7).map{StudyAvailability("deep177-$it",it,540,1260)})
        repo.saveProgram(StudyProgram(startDate=today.toString(),initialMinutes=120,ceilingMinutes=120),false)
        node=repo.dao.nodes().first{it.prerequisites.isBlank()}.id
    }

    @After fun finish()=runBlocking {
        if(::repo.isInitialized && ::oldPrefs.isInitialized)runCatching{repo.restorePreferences(oldPrefs)}
        if(::repo.isInitialized)File(repo.evidenceDir,"deep-lost.jpg").delete()
        if(::db.isInitialized)runCatching{db.close()}
        context.deleteDatabase("deep177.db")
        context.filesDir.listFiles()?.filter{it.name.startsWith("before-restore-") && (it.lastModified()>=started-1000 || it.name.contains("1700000000000"))}?.forEach{it.delete()}
        Unit
    }

    private fun latestSafety()=context.filesDir.listFiles()!!.filter{it.name.startsWith("before-restore-") && it.extension=="zip"}.maxBy{it.lastModified()}

    @Test fun incompleteSafetyKeepsWrongTextAndClearsMissingEvidence()=runBlocking {
        val manager=BackupManager(repo)
        val clean=File(context.cacheDir,"deep177-clean.zip")
        manager.export(Uri.fromFile(clean))
        val cleanPreview=manager.preview(Uri.fromFile(clean))
        val task=LearningTask("deep-evidence-task",node,today.toString(),"丢照片仍保留错题",30)
        repo.dao.putTasks(listOf(task))
        val image=EvidenceImage("deep-lost-image",task.id,"deep-lost.jpg",System.currentTimeMillis())
        File(repo.evidenceDir,image.fileName).writeBytes(byteArrayOf(1,2,3))
        repo.dao.putImages(listOf(image))
        repo.addWrong(task,image,"概念不清","有价值的原始错因","有价值的订正内容")
        File(repo.evidenceDir,image.fileName).delete()
        manager.restore(cleanPreview)
        val safety=latestSafety()
        val preview=manager.preview(Uri.fromFile(safety))
        // 缺损清单用的是备份里的归档身份（evidence/<文件名>），和缺损说明、恢复时的过滤条件是同一个身份；
        // 这里按文件名核对，并要求缺损说明点名同一份附件，两处说法必须一致。
        assertTrue("缺失附件必须被列出来",preview.omittedAttachments.any{it.substringAfterLast('/')=="deep-lost.jpg"})
        assertTrue("缺损说明必须点名同一份缺失附件",preview.safetyNote.contains("deep-lost.jpg"))
        assertTrue(preview.safetyNote.contains("解除图片关联"))
        manager.restore(preview)
        val wrong=repo.dao.wrong().single()
        assertNull(wrong.evidenceId)
        assertEquals("有价值的原始错因",wrong.reason)
        assertEquals("有价值的订正内容",wrong.solution)
        assertTrue(safety.isFile)
    }

    @Test fun legacyInternalSafetyCanBePreviewedAndExternalIncompleteZipCannot()=runBlocking {
        val internal=File(context.filesDir,"before-restore-1700000000000.zip")
        val archived=repo.gson.toJson(BackupBundle(exportedAt=System.currentTimeMillis(),data=repo.snapshot()))
        val preferences=repo.exportPreferences()
        fun write(file:File){
            ZipOutputStream(file.outputStream()).use{zip->
                fun put(name:String,text:String){zip.putNextEntry(ZipEntry(name));zip.write(text.toByteArray());zip.closeEntry()}
                put("data.json",archived)
                put("preferences.json",preferences)
                put("incomplete.json","""{"complete":true,"missing":[]}""")
            }
        }
        write(internal)
        val preview=BackupManager(repo).preview(Uri.fromFile(internal))
        assertTrue(preview.safetyNote.contains("升级前"))
        BackupManager(repo).discard(preview)
        assertTrue(internal.isFile)
        val external=File(context.cacheDir,"before-restore-1700000000000.zip")
        write(external)
        val rejected=runCatching{BackupManager(repo).preview(Uri.fromFile(external))}
        assertTrue(rejected.isFailure)
        assertTrue(rejected.exceptionOrNull()!!.message!!.contains("无法恢复"))
        external.delete()
        Unit
    }

    @Test fun timetableReopenKeepsFivePeriodsAndNamesAHandEdit()=runBlocking {
        val current=repo.snapshot()
        repo.saveProfile(current.profile.copy(onboarded=false),current.goal)
        val preset=repo.personalTimetable()
        val periods=preset.getAsJsonArray("periodPairs").map{PeriodTime(it.asJsonArray[0].asInt,it.asJsonArray[1].asInt)}
        repo.applyPersonalTimetable(periods,"2026-09-07")
        db.close()
        db=Room.databaseBuilder(context,StudyDatabase::class.java,"deep177.db").build()
        repo=Repository(context,db)
        val courses=repo.dao.courses()
        val stored=repo.snapshot().record<List<PeriodTime>>(PERSONAL_PERIOD_RECORD)
        val read=appliedPeriodTimes(courses,preset,stored)
        assertEquals(periods,read)
        assertEquals(605,read!![0].end)
        val sample=courses.first{!it.id.startsWith("personal:sun-practice:")}
        repo.dao.putCourses(listOf(sample.copy(name=sample.name+"校正")))
        val lines=describeTimetableChanges("2026-09-07",periods,"2026-09-07",periods,repo.dao.courses(),preset)
        assertTrue(lines.any{it.contains("校正") && it.contains("按模板重写")})
        repo.applyPersonalTimetable(read,"2026-09-14")
        val again=appliedPeriodTimes(repo.dao.courses(),preset,repo.snapshot().record<List<PeriodTime>>(PERSONAL_PERIOD_RECORD))
        assertEquals(periods,again)
    }

    @Test fun shuffledOptionsKeepTheSelectedWords()=runBlocking {
        val task=LearningTask("deep-quiz-task",node,today.toString(),"重复错题身份",30)
        repo.dao.putTasks(listOf(task))
        val original=(0..4).map{i->QuizQuestion("deep-q-$i","独立题干$i",listOf("正确答案","错误甲","错误乙","错误丙"),listOf(0),"说明",coversCurrent=true)}
        repo.bindTaskQuiz(task.id,original,objective="错题选项顺序")
        repo.putRecord("quiz-draft:${task.id}",QuizDraft(active=true,questions=original))
        repo.saveQuiz(task.id,listOf(listOf(1))+List(4){listOf(0)},0)
        // 换卷路径：App 重新配卷时可能给出同内容、不同选项顺序的新卷。新卷必须重新绑定，
        // 草稿跟着新卷走；选择按“选了哪个词”保存，不按旧下标。
        val shuffled=original.map{it.copy(options=it.options.reversed(),answers=listOf(3))}
        repo.bindTaskQuiz(task.id,shuffled,objective="错题选项顺序")
        repo.putRecord("quiz-draft:${task.id}",QuizDraft(active=true,questions=shuffled))
        repo.saveQuiz(task.id,listOf(listOf(0))+List(4){listOf(3)},0)
        val saved=parseWrongSnapshot(repo.dao.wrong().single().solution)!!
        // 同题只换了选项顺序，必须合并成一行错题，两次作答各自保留当时的选项顺序和选择。
        assertEquals(2,saved.allAttempts.size)
        val first=saved.allAttempts.first()
        assertEquals(listOf("错误甲"),first.selected.map{first.options!![it]})
        val last=saved.allAttempts.last()
        assertEquals(listOf("错误丙"),last.selected.map{last.options!![it]})
        // 负例：上一轮的草稿和当前卷不是同一份时必须拒收，不能把旧下标记到新卷上。
        repo.putRecord("quiz-draft:${task.id}",QuizDraft(active=true,questions=original))
        val stale=runCatching{repo.saveQuiz(task.id,listOf(listOf(0))+List(4){listOf(3)},0)}
        assertTrue("旧草稿不能记到新卷上",stale.isFailure)
        assertTrue(stale.exceptionOrNull()!!.message!!.contains("不一致"))
    }

    @Test fun legacyWrongMergeKeepsOneRowWhenTheSameQuestionIsMissedAgain()=runBlocking {
        val task=LearningTask("deep-migration-task",node,today.toString(),"迁移后再做题",30)
        repo.dao.putTasks(listOf(task))
        val questions=(0..4).map{i->QuizQuestion("deep-migration-$i","迁移题干$i",listOf("正确","错误甲","错误乙","错误丙"),listOf(0),"解析",coversCurrent=true)}
        fun row(id:String,selected:Int,resolved:Boolean)=WrongQuestion(id,task.id,node,null,"小测错题",questions[0].prompt,
            WRONG_SNAPSHOT_PREFIX+repo.gson.toJson(QuizWrongSnapshot(questions[0],listOf(QuizWrongAttempt(today.toString(),listOf(selected),questions[0].options)),listOf(selected))),
            today.plusDays(1).toString(),resolved)
        repo.dao.putWrong(listOf(row("legacy-a",1,true),row("legacy-b",2,false)))
        repo.dao.deleteVersion("repair:wrong-merge-1.7.6")
        repo.initialize(false)
        val migrated=repo.dao.wrong().single()
        assertEquals("legacy-a",migrated.id)
        assertFalse(migrated.resolved)
        assertEquals(2,parseWrongSnapshot(migrated.solution)!!.allAttempts.size)
        repo.bindTaskQuiz(task.id,questions,objective="迁移后的当前题")
        repo.putRecord("quiz-draft:${task.id}",QuizDraft(active=true,questions=questions))
        repo.saveQuiz(task.id,listOf(listOf(1))+List(4){listOf(0)},0)
        val after=repo.dao.wrong()
        assertEquals(1,after.size)
        assertEquals("legacy-a",after.single().id)
        assertEquals(listOf("错误甲"),parseWrongSnapshot(after.single().solution)!!.allAttempts.last().selected.map{questions[0].options[it]})
    }

    @Test fun completedMinutesBlockASilentImport()=runBlocking {
        // 2026-10-21 起当天额度按真实可排容量的 90% 给（这个夹具里是 645 分钟），
        // 所以要让"已完成"真的把当天额度用满，才谈得上"不会静默加量"。
        val task=LearningTask("deep-finished",node,today.toString(),"今日已完成650分钟",650,status="已完成")
        repo.dao.putTasks(listOf(task))
        repo.dao.putAssignments(listOf(TaskAssignment(task.id,task.id,task.date,540,1190)))
        repo.dao.putSessions(listOf(LearningSession("deep-session",task.id,task.date,6000,System.currentTimeMillis())))
        val file=File(context.cacheDir,"deep177-plan.json")
        file.writeText("""{"format":"yanxu-plan","version":1,"tasks":[{"id":"deep-new","nodeId":"$node","date":"$today","title":"导入新任务","minutes":30,"startMinute":1200,"difficulty":1,"source":"指定纸书小节"}]}""")
        val result=runCatching{BackupManager(repo).previewPlan(Uri.fromFile(file))}
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("全天已有"))
        assertTrue(result.exceptionOrNull()!!.message!!.contains("不会静默加量"))
        assertFalse(repo.dao.tasks().any{it.id=="deep-new"})
        assertEquals(650,repo.dao.tasks().filter{it.date==today.toString()}.sumOf{it.minutes})
    }

    @Test fun undoIgnoresAnUnrelatedLaterDay()=runBlocking {
        val day=today.plusDays(1)
        val original=LearningTask("deep-original",node,day.toString(),"待撤销原任务",30)
        repo.dao.putTasks(listOf(original))
        repo.putRecord("task-identity:${original.id}",TaskIdentity("generated"))
        repo.dao.putAssignments(listOf(TaskAssignment(original.id,original.id,original.date,600,630)))
        val file=File(context.cacheDir,"deep177-undo-plan.json")
        file.writeText("""{"format":"yanxu-plan","version":1,"tasks":[{"id":"deep-new","nodeId":"$node","date":"$day","title":"导入新任务","minutes":30,"startMinute":800,"difficulty":1,"source":"指定纸书小节"}]}""")
        val manager=BackupManager(repo)
        manager.applyPlan(manager.previewPlan(Uri.fromFile(file)))
        val other=LearningTask("deep-other",node,today.plusDays(3).toString(),"别天主动保留的超额任务",100,note="保留学习记录")
        repo.dao.putTasks(listOf(other))
        repo.saveProgram(StudyProgram(startDate=today.toString(),initialMinutes=60,ceilingMinutes=60),false)
        manager.undoPlan()
        val tasks=repo.dao.tasks()
        assertTrue(tasks.any{it.id=="deep-original"})
        assertTrue(tasks.any{it.id=="deep-other" && it.minutes==100})
        assertFalse(tasks.any{it.id=="deep-new"})
    }

    @Test fun oneTaskKeepsTheSameFiveQuestionsAcrossARetake()=runBlocking {
        val nodes=repo.dao.nodes()
        val current=nodes.first{it.id==node}
        val earlierNode=nodes.first{it.id!=node}.id
        val earlier=LearningTask("deep-earlier",earlierNode,today.minusDays(3).toString(),"已经学过",25,status="已完成")
        val task=LearningTask("deep-bound",current.id,today.toString(),"今天的五题",30,customSource="书籍：当前小节")
        repo.dao.putTasks(listOf(earlier,task))
        // 没绑卷时必须给出真实原因：这道题的范围能定位（scope 非空），缺的是这一单元的题稿，
        // 所以 reason 是 no_paper，说明里点名当前小节，且不许用“准备中”占位。
        val missing=taskQuiz(repo.snapshot(),task)
        assertTrue("没绑卷时不能给题",missing.questions.isEmpty())
        assertEquals("缺卷必须给出真实原因",QuizMiss.NO_PAPER,missing.reason)
        assertTrue("缺卷说明要指出当前范围",missing.scopeLabel.isNotBlank() && missing.message.contains(missing.scopeLabel))
        assertFalse("缺卷不能用“准备中”占位",missing.message.contains("准备中"))
        repo.bindSampleQuiz(task,"当前任务知识点")
        val unlearned=runCatching{repo.bindTaskQuiz(task.id,repo.questions(repo.snapshot(),task),objective="当前任务知识点",fusionNodeIds=listOf("not-learned-yet"))}
        assertTrue(unlearned.isFailure)
        repo.bindTaskQuiz(task.id,repo.questions(repo.snapshot(),task),objective="当前任务知识点",fusionNodeIds=listOf(earlierNode))
        val firstPaper=repo.questions(repo.snapshot(),task)
        assertEquals(5,firstPaper.size)
        assertTrue(firstPaper.all{it.coversCurrent==true})
        assertTrue(firstPaper.last().isApplied())
        assertFalse(firstPaper.first().isApplied())
        repo.saveQuiz(task.id,firstPaper.map{it.answers},0)
        repo.saveQuiz(task.id,firstPaper.map{q->listOf(q.options.indices.first{index->index !in q.answers})},1)
        // 重测同一任务：还是同一份卷（题号、题干、选项顺序都不变），不混别的卷的结果。
        val again=repo.questions(repo.snapshot(),task)
        assertEquals(firstPaper.map{it.id},again.map{it.id})
        assertEquals(firstPaper.map{it.orderedSeal()},again.map{it.orderedSeal()})
        val attempts=repo.snapshot().attempts.filter{it.taskId==task.id}
        assertEquals(2,attempts.size)
        assertEquals(1,attempts.firstObjectiveIds().size)
        val moved=task.copy(date=today.plusDays(4).toString())
        repo.dao.putTasks(listOf(moved))
        assertEquals(firstPaper.map{it.id},taskQuiz(repo.snapshot(),moved).questions.map{it.id})
        // 负例：换了学习小节，原卷必须失效并要求重新配题，不能拿旧卷冒充同一份。
        val changed=moved.copy(customSource="书籍：另一小节")
        repo.dao.putTasks(listOf(changed))
        val stale=taskQuiz(repo.snapshot(),changed)
        assertTrue(stale.questions.isEmpty() && stale.stale && stale.message.contains("重新配题"))
        assertEquals("失效原因也要是真实原因",QuizMiss.NO_PAPER,stale.reason)
    }
}
