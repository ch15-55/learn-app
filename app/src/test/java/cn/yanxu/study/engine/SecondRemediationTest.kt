package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

class SecondRemediationTest {
    private val assets=File(requireNotNull(System.getProperty("yanxu.assets")))
    @Test fun timerNeverSubtractsAcrossBootsEvenWhenNewUptimeIsLarger(){
        assertFalse(timerAnchorValid(3,4,100,200))
        assertFalse(timerAnchorValid(-2,4,100,200))
        assertFalse(timerAnchorValid(4,4,300,200))
        assertTrue(timerAnchorValid(4,4,100,200))
    }
    @Test fun strictFocusBlocksMessagingButKeepsCallsAndSystemAvailable(){
        assertFalse(cn.yanxu.study.guard.FocusPolicy.allowed("com.tencent.mm","own",null,null,false))
        assertTrue(cn.yanxu.study.guard.FocusPolicy.allowed("com.tencent.mm","own",null,null,true))
        assertTrue(cn.yanxu.study.guard.FocusPolicy.allowed("com.android.phone","own",null,null,false))
    }
    @Test fun eachTopicHasAnApplicationAndRetakesAlwaysIncludeOne(){
        val bank=QuizBank.parse(File(assets,"task_quizzes.json").readText())
        bank.nodes.keys.forEach{id->repeat(20){seed->assertTrue(bank.questions(id,seed+1).any{it.id.contains("-a")})}}
    }
    @Test fun exportedCorrectionAnswersDoNotHaveOneFixedPosition(){
        val bank=QuizBank.parse(File(assets,"task_quizzes.json").readText())
        // 首题在两种题库结构里都存在（v3 用 q1，旧题库也用 q1）；旧结构另有 r1 校正题。
        val firstPositions=bank.nodes.values.mapNotNull{qs->qs.firstOrNull{it.id.endsWith("-q1")}?.answers?.singleOrNull()}
        assertEquals("每个知识点都应有首题",bank.nodes.size,firstPositions.size)
        assertTrue("首题答案位置应分散到至少3个位置，实际 ${firstPositions.distinct()}",firstPositions.distinct().size>=3)
        assertTrue(bank.nodes.values.flatten().none{it.explanation.startsWith("A：")})
    }
    @Test fun originalReadingTestsCoverEvidenceInferenceAndAttitude(){
        val english135=mutableSetOf<String>()
        listOf("english-134","english-135","english-136","english-137").forEach{id->repeat(20){seed->
            val q=ReadingQuiz.questions(id,seed);assertEquals(5,q.size);q.forEach{it.validate()}
            assertEquals(3,q.count{!it.multiple});assertEquals(2,q.count{it.multiple})
            assertTrue(q.all{it.prompt.contains("自编")})
            if(id=="english-135"){
                // 两个语篇都要出现；不再永久固定第一篇。
                if(q[0].prompt.contains("extended"))english135+="library" else english135+="memory"
                assertTrue(q[0].prompt.contains("extended") || q[0].prompt.contains("recalled"))
            }
            else assertTrue(q[2].prompt.contains("attitude") || q[2].prompt.contains("sentence"))
        }}
        assertEquals("english-135 应轮换两个语篇",setOf("library","memory"),english135)
    }
    @Test fun advancedCppExamplesActuallyDemonstrateEachConcept(){
        assertTrue(CppExamples.forNode("cpp-071").contains("twice"))
        assertTrue(CppExamples.forNode("cpp-074").contains("int* p"))
        assertTrue(CppExamples.forNode("cpp-075").contains("int&"))
        assertTrue(CppExamples.forNode("cpp-078").contains("sum(n-1)"))
        assertEquals(14,(67..80).map{CppExamples.forNode("cpp-$it")}.distinct().size)
    }
    @Test fun bookLocationsUseTheConfirmedEditionAndActualLectureNumbers(){
        assertTrue(OwnedBooks.book("math-008").contains("基础30讲"))
        assertEquals("第2讲",OwnedBooks.location("math-008",1))
        assertEquals("第1讲",OwnedBooks.location("math-009",1))
        assertTrue(OwnedBooks.location("cs-118",1)!!.contains("p1–8"))
        assertTrue(OwnedBooks.location("cs-126",1)!!.contains("p242–245"))
    }
    @Test fun everyNodeHasSpecificPitfallsAndPoliticalModulesHaveSubtopics(){
        val root=com.google.gson.JsonParser.parseString(File(assets,"curriculum.json").readText()).asJsonObject
        val nodes=root.getAsJsonArray("nodes").map{Gson().fromJson(it,SyllabusNode::class.java)}
        assertEquals(150,nodes.map{it.pitfalls}.distinct().size)
        assertTrue(nodes.filter{it.subjectId=="politics"}.all{it.objective.split('、').size>=6})
    }
    @Test fun largerStartingBudgetsAreAllowedWithoutRemovingGentleDefaults(){
        listOf(25,120,180,240,360).forEach{m->StudyProgram(startDate="2026-10-17",initialMinutes=m,ceilingMinutes=maxOf(180,m)).validate()}
        assertEquals(25,StudyProgram(startDate="2026-10-17").initialMinutes)
    }
}
