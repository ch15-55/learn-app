package cn.yanxu.study.engine

import cn.yanxu.study.data.MasteryRecord
import cn.yanxu.study.data.PracticeAttempt
import cn.yanxu.study.data.StudySnapshot
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * 掌握度展示规则回归：这正是"只看识别题也能刷到熟练"曾经发生的地方。
 * 这些函数驱动复盘页的"会用 x/150"，此前没有直接测试。
 */
class MasteryDisplayTest {
    private val today=LocalDate.of(2026,10,18)

    private fun applied(nodeId:String="m1",state:Int=3,last:String=today.toString(),acc:Int=85)=
        MasteryRecord(nodeId,state,acc,0,last,2,"记录",calculation=acc)

    @Test fun onlyAbilityClaimsBackedByApplicationEvidenceStayAtThreeOrFour() {
        // 自报"会用"但没有任何应用证据：展示必须降级为"基础掌握"（2），不能被识别题顶上去。
        val claim=MasteryRecord("m1",state=4,accuracy=95,independence=0,lastDate=today.toString())
        assertEquals(2,Planner.displayState(claim))
        assertEquals("基础掌握",Planner.stateLabel(StudySnapshot(),claim,today))

        // 有客观应用证据（计算/算法/综合）才保留 3、4。
        assertEquals(3,Planner.displayState(applied(state=3)))
        assertEquals(4,Planner.displayState(applied(state=4)))
    }

    @Test fun consolidationStateIsNeverDowngradedToBasicMastery() {
        // state 5 是最该补基础的时候，不能显示成"基础掌握"。
        val weak=MasteryRecord("m1",state=5,accuracy=40,independence=1,lastDate=today.toString())
        assertEquals(5,Planner.displayState(weak))
        assertEquals("需要重新巩固",Planner.stateLabel(StudySnapshot(),weak,today))
    }

    @Test fun objectiveApplicationCountsDistinctDatesOnly() {
        val s=StudySnapshot(attempts=listOf(
            PracticeAttempt("a1","t1","m1",today.toString(),90,0,"应用小测"),
            PracticeAttempt("a2","t1","m1",today.toString(),95,0,"应用重做"),
            // 非独立、低分、自报类型都不算客观应用证据。
            PracticeAttempt("a3","t1","m1",today.minusDays(1).toString(),90,1,"应用小测"),
            PracticeAttempt("a4","t1","m1",today.minusDays(1).toString(),50,0,"应用小测"),
            PracticeAttempt("a5","t1","m1",today.minusDays(2).toString(),85,0,"计算题"),
            // 不同节点不计入。
            PracticeAttempt("a6","t1","other",today.minusDays(3).toString(),90,0,"应用小测")))
        assertEquals(1,Planner.objectiveReviewCount(s,"m1"))
        assertEquals(0,Planner.objectiveReviewCount(s,"none"))
    }

    @Test fun abilityWithoutObjectiveAttemptIsLabelledAsSelfReported() {
        val s=StudySnapshot(attempts=listOf(PracticeAttempt("a1","t1","m1",today.toString(),85,0,"计算题")))
        assertEquals("可以独立解题（自评，无客观应用记录）",Planner.stateLabel(s,applied(),today))
        // 一旦有独立的客观应用记录（≥80），不再标注自评。
        val objective=s.copy(attempts=s.attempts+PracticeAttempt("a2","t2","m1",today.toString(),90,0,"应用小测"))
        assertEquals("可以独立解题",Planner.stateLabel(objective,applied(),today))
    }

    @Test fun abilityUntestedForOverThirtyDaysIsMarkedPendingVerification() {
        val stale=applied(last=today.minusDays(31).toString())
        assertTrue(Planner.needsVerification(StudySnapshot(),stale,today))
        assertTrue(Planner.stateLabel(StudySnapshot(),stale,today).contains("待验证"))
        // 30 天是边界：正好 30 天仍视为有效。
        assertFalse(Planner.needsVerification(StudySnapshot(),stale.copy(lastDate=today.minusDays(30).toString()),today))
        // 近期有一次应用作答即复位。
        val recent=StudySnapshot(attempts=listOf(PracticeAttempt("a1","t1","m1",today.minusDays(2).toString(),90,0,"应用小测")))
        assertFalse(Planner.needsVerification(recent,stale,today))
    }

    @Test fun missingRecordsNeverTriggerVerificationWarnings() {
        assertFalse(Planner.needsVerification(StudySnapshot(),null,today))
        assertFalse(Planner.needsVerification(StudySnapshot(),MasteryRecord("m1",state=2),today))
        assertFalse(Planner.needsVerification(StudySnapshot(),MasteryRecord("m1",state=5),today))
    }

    @Test fun applicationEvidenceRecognisesEveryApplicationSubjectField() {
        assertFalse(Planner.hasApplicationEvidence(null))
        assertTrue(Planner.hasApplicationEvidence(MasteryRecord("m1",calculation=80)))
        assertTrue(Planner.hasApplicationEvidence(MasteryRecord("m1",algorithm=80)))
        assertTrue(Planner.hasApplicationEvidence(MasteryRecord("m1",comprehensive=80)))
        assertFalse(Planner.hasApplicationEvidence(MasteryRecord("m1",accuracy=100,state=4)))
    }
}
