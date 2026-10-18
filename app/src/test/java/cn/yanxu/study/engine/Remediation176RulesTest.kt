package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/** 1.7.6 整改里可以离线重放的规则。不代替按钮入口和设备测试。 */
class Remediation176RulesTest {
    @Test fun sameSectionConfirmationDoesNotSkipTheNextSection() {
        val start=BookProgress("cs-118",locator="第一小节末尾",sectionIndex=0,sectionFinished=false)
        val first=start.commitSection(0,true,2,locator="第一小节末尾")
        assertEquals(1,first.sectionIndex)
        assertFalse(first.sectionFinished)
        val repeated=first.commitSection(0,true,2,locator="第一小节末尾")
        assertEquals(1,repeated.sectionIndex)
        assertFalse(repeated.sectionFinished)
        val retap=start.commitSection(0,true,2)
        assertEquals(first.sectionIndex,retap.sectionIndex)
        val pageOnly=first.commitSection(1,false,2,locator="新页码")
        assertEquals(1,pageOnly.sectionIndex)
        assertEquals("新页码",pageOnly.locator)
        assertFalse(pageOnly.sectionFinished)
        val next=first.commitSection(1,true,2)
        assertEquals(2,next.sectionIndex)
        assertTrue(next.sectionFinished)
        val pageAfterDone=next.commitSection(2,false,2,locator="末页")
        assertEquals(2,pageAfterDone.sectionIndex)
        assertTrue(pageAfterDone.sectionFinished)
        assertEquals("末页",pageAfterDone.locator)
    }

    @Test fun ordinaryVocabularyStillBuildsFiveLegalQuestions() {
        val words="meticulous=一丝不苟的\nambiguous=含糊的\nreluctant=不情愿的\nvivid=生动的\nrobust=稳健的"
        val progress=BookProgress("english-129",edition="黄皮书",locator="2024 Text 1",vocabulary=words,passage="A meticulous and robust method.")
        val questions=vocabularyQuestions("task-1",0,progress,Random(7))
        assertEquals(5,questions.size)
        questions.forEach { it.validate() }
        assertTrue(questions.all{it.options.distinct().size==4 && it.answers.isNotEmpty()})
        val synonyms=BookProgress("english-129",vocabulary="big=大的\nlarge=大的\nhuge=巨大的\ntiny=微小的\nsmall=小的")
        assertEquals(5,synonyms.wordPairs().size)
    }

    @Test fun unassignedProtectedTaskStillOccupiesTheBudget() {
        val day="2026-10-18"
        val keep=LearningTask("keep","n",day,"保留",100)
        val incoming=LearningTask("in","n",day,"导入",60)
        assertEquals(160,listOf(keep,incoming).occupiedMinutes(day))
        assertEquals(100,listOf(keep,incoming.copy(status="已延期")).occupiedMinutes(day))
        assertEquals(100,listOf(keep,keep.copy(minutes=100)).occupiedMinutes(day))
    }

    @Test fun objectiveFirstTestIsNotAveragedWithRedo() {
        val first=PracticeAttempt("1","t","n","2026-10-18",20,0,"知识点小测")
        val redo=PracticeAttempt("2","t","n","2026-10-18",100,0,"错题重做")
        val self=PracticeAttempt("3","t","n","2026-10-18",100,0,"基础")
        assertTrue(first.isBasicFirst() && first.isFirstObjective())
        assertTrue(redo.isRedoAttempt() && !redo.isFirstObjective())
        assertTrue(self.isSelfReport() && !self.isFirstObjective())
        val objective=listOf(first,redo,self).filter{it.isFirstObjective()}
        assertEquals(20,objective.map{it.accuracy}.average().toInt())
    }

    @Test fun custom408TrackIsExplicitAndBuiltinNumbersStay() {
        val tagged=node("custom-1","custom:net","自编计网","其他","笔记")
        assertEquals("net",GentlePlanner.track(tagged))
        val keyword=node("custom-abc","custom","计网分层","网络","物理层")
        assertEquals("net",GentlePlanner.track(keyword))
        val recorded=node("custom-2","custom:unclassified","自编笔记","其他","笔记")
        assertEquals("unclassified-cs",GentlePlanner.track(recorded))
        assertEquals("net",GentlePlanner.track(node("cs-118","cs","网络概述","计网","王道")))
        assertEquals("co",GentlePlanner.track(node("cs-100","cs","存储器","计组","王道")))
    }

    @Test fun dateRangeCountsBothEndsAndSingleChoiceReplaces() {
        val start=LocalDate.of(2026,1,1)
        assertEquals(366,inclusiveDays(start,start.plusDays(365)))
        assertNull(dateRangeError(start,start.plusDays(365),true))
        assertEquals("区间最多 366 天（含首尾）",dateRangeError(start,start.plusDays(366),true))
        assertEquals(setOf(1),toggleAnswer(setOf(0),1,false))
        assertEquals(setOf(0,1),toggleAnswer(setOf(0),1,true))
        assertEquals(100,defaultExamMax("英语一","限时模考"))
        assertEquals(150,defaultExamMax("数学一","章节测试"))
        assertEquals(100,defaultExamMax("408","普通练习"))
    }

    @Test fun duplicateWrongRowsKeepEveryAttemptAndUnreadableRowsStay() {
        val question=QuizQuestion("q","同一题干",listOf("甲","乙","丙","丁"),listOf(1),"解析")
        val gson=Gson()
        fun row(id:String,selected:Int)=WrongQuestion(id,"t","node",null,"概念","原因",
            WRONG_SNAPSHOT_PREFIX+gson.toJson(QuizWrongSnapshot(question,listOf(QuizWrongAttempt("2026-10-0$selected",listOf(selected))))),
            "2026-10-18",false)
        val merged=mergeWrongRows(listOf(row("b",1),row("a",2)))
        assertEquals(listOf("b"),merged.deleteIds)
        assertEquals("a",merged.keep.single().id)
        assertEquals(2,parseWrongSnapshot(merged.keep.single().solution)!!.allAttempts.size)
        val broken=WrongQuestion("c","t","node",null,"概念","原因","不是快照","2026-10-18",false)
        assertTrue(mergeWrongRows(listOf(row("a",1),broken)).deleteIds.isEmpty())
    }

    @Test fun safetyMarkerIsAllowedAndLegacySameIdUndoIsRecognizable() {
        assertFalse(backupEntryAllowed("incomplete.json"))
        assertTrue(backupEntryAllowed("safety-incomplete.json"))
        assertTrue(backupEntryAllowed("checksums.json"))
        assertFalse(backupEntryAllowed("../evidence/a.jpg"))
        val legacy=Gson().fromJson("""{"importedIds":["same"],"tasks":[{"id":"same","nodeId":"n","date":"2026-10-18","title":"原任务","minutes":30}],"assignments":[]}""",PlanUndo::class.java)
        assertEquals(0,legacy.schema)
        assertNull(legacy.identities)
        assertTrue(legacy.schema<2 && legacy.identities==null && legacy.importedIds.any{id->legacy.tasks.any{it.id==id}})
        val message=UndoBudgetException("2026-10-18",100,60).message!!
        assertTrue(message.contains("100") && message.contains("60") && message.contains("当前每日额度"))
    }

    @Test fun taskScopedWorkDoesNotLockAnotherTaskOnTheSameNode() {
        val today=LearningTask("t1","node","2026-10-18","今天",30)
        val tomorrow=LearningTask("t2","node","2026-10-19","明天",30)
        val nodeAnswer=StudySnapshot(tasks=listOf(today,tomorrow),versions=listOf(StudyPlanVersion("local-answer:node:1.1:1",1,1,"\"作答\"")))
        assertFalse(nodeAnswer.hasWork(today))
        assertFalse(nodeAnswer.hasWork(tomorrow))
        val worked=nodeAnswer.copy(versions=nodeAnswer.versions+StudyPlanVersion("local-work:t1:1.1:1",1,1,"\"submitted\""))
        assertTrue(worked.hasWork(today))
        assertFalse(worked.hasWork(tomorrow))
        val cleared=StudySnapshot(tasks=listOf(today),versions=listOf(StudyPlanVersion("task-note-draft:t1",1,1,"\"\"")))
        assertTrue(cleared.hasWork(today))
    }

    @Test fun appliedPeriodsRoundTripAndIdenticalReapplyIsVisible() {
        val courses=(0..4).map{CourseSchedule("personal:c$it:0","课",1,480+it*30,500+it*30)}
        val preset=JsonParser.parseString("""{"courses":[{"id":"c0","from":1},{"id":"c1","from":3},{"id":"c2","from":5},{"id":"c3","from":7},{"id":"c4","from":9}]}""").asJsonObject
        val applied=appliedPeriodTimes(courses,preset)
        assertNotNull(applied)
        assertEquals(480,applied!![0].start)
        assertEquals(listOf("与当前已应用的课表相同。"),describeTimetableChanges("2026-09-14",applied,"2026-09-14",applied))
        assertTrue(describeTimetableChanges("2026-09-14",applied,"2026-09-21",applied).any{it.contains("2026-09-21")})
        assertNull(appliedPeriodTimes(emptyList(),preset))
    }

    private fun node(id:String,parent:String,title:String,chapter:String,resource:String)=SyllabusNode(
        id,"cs",parent,title,chapter,"","能说明这个知识点","练习 5 题",5,resource,"注意前置",1)
}
