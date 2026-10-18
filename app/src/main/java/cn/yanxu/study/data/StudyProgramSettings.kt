package cn.yanxu.study.data

import androidx.room.withTransaction
import cn.yanxu.study.engine.*

suspend fun Repository.saveProgram(program:StudyProgram,replan:Boolean=true)=db.withTransaction {
    program.validate()
    dao.putVersions(listOf(StudyPlanVersion(StudyProgram.ID,System.currentTimeMillis(),Planner.RULE_VERSION,gson.toJson(program))))
    if(replan)replanForward(maxOf(java.time.LocalDate.now(),java.time.LocalDate.parse(snapshot().profile.startDate)))
}
