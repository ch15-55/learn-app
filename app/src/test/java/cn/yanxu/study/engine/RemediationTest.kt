package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class RemediationTest {
    @Test fun midnightSplitsOneSessionWithoutRewritingThePreviousDay() {
        val start=LocalDateTime.of(2026,10,17,23,59).toInstant(ZoneOffset.ofHours(8))
        val before=sessionSlices("session","task",start,60,ZoneId.of("Asia/Shanghai"),1)
        val after=sessionSlices("session","task",start,180,ZoneId.of("Asia/Shanghai"),2)
        assertEquals(60,before.single().seconds)
        assertEquals(listOf("2026-10-17","2026-10-18"),after.map{it.date})
        assertEquals(listOf(60L,120L),after.map{it.seconds})
        assertEquals(before.single().id,after.first().id)
    }
    @Test fun newAppliedProblemsRemainValidAcrossManyRetakes() {
        listOf("math-008","cs-097","cs-118","cpp-067").forEach{id->repeat(500){seed->
            val questions=AppliedQuiz.questions(id,seed)
            assertEquals(3,questions.size);questions.forEach{it.validate()}
        }}
    }
    @Test fun editableChapterNamesDoNotChangeTrackOrBook() {
        val node=SyllabusNode("cs-118","cs","","网络体系结构","我改过的章节","","分层、时延","习题",5,"王道《计算机网络》","",118)
        val material=StudyMaterials.assignment(node,25,1)
        assertTrue(material.book.contains("计算机网络"));assertTrue(material.chapter.contains("第1章"))
        assertTrue(material.read.contains("分层"))
    }
    @Test fun aNewResourceAndRealBookmarkAppearInTheTask() {
        val node=SyllabusNode("math-008","math","","数列极限","高数","","极限","习题",5,"我的新版高数书","",8)
        val progress=BookProgress(node.id,edition="2027版",locator="p18第2段",nextExercise="7")
        val material=StudyMaterials.assignment(node,27,2,progress)
        assertEquals("我的新版高数书",material.book);assertTrue(material.read.contains("p18"));assertTrue(material.practice.contains("7题"))
    }
    @Test fun smallMinuteIncreasesAlsoChangeTheWorkInstructions() {
        val node=SyllabusNode("math-008","math","","极限","高数","","极限","习题",5,"高数书","",8)
        assertNotEquals(StudyMaterials.assignment(node,25,1).practice,StudyMaterials.assignment(node,27,1).practice)
    }
    @Test fun taskIdentityComesFromStoredMetadata() {
        val task=LearningTask("r3:fake","math-008","2026-10-17","随便改",25,note="[顺延自 2026-01-01]",customSource="书籍：随便改")
        val identity=TaskIdentity("import")
        val s=StudySnapshot(tasks=listOf(task),versions=listOf(StudyPlanVersion("task-identity:${task.id}",0,4,Gson().toJson(identity))))
        assertEquals(identity,s.identity(task));assertEquals("manual",StudySnapshot().identity(task).origin)
    }
}
