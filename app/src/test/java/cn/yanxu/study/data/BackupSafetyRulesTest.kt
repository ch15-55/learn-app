package cn.yanxu.study.data

import org.junit.Assert.assertThrows
import org.junit.Test

class BackupSafetyRulesTest {
    @Test fun pristineStateIsOnlyValidAsAnInternalSafetySnapshot() {
        BackupRules.validateSafety(StudySnapshot())
        assertThrows(IllegalArgumentException::class.java){BackupRules.validate(StudySnapshot())}
    }

    @Test fun unonboardedSafetyPreservesIdentityWithoutRelaxingReferences() {
        val s=StudySnapshot(profiles=listOf(UserProfile(onboarded=false)),goals=listOf(ExamGoal()))
        BackupRules.validateSafety(s)
        assertThrows(IllegalArgumentException::class.java){BackupRules.validate(s)}
        assertThrows(IllegalArgumentException::class.java){BackupRules.validateSafety(s.copy(tasks=listOf(LearningTask("bad","absent","2026-10-31","不合法引用",25))))}
        assertThrows(IllegalArgumentException::class.java){BackupRules.validateSafety(s.copy(goals=emptyList()))}
    }
}
