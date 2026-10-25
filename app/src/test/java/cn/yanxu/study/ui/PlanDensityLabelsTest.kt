package cn.yanxu.study.ui

import cn.yanxu.study.data.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PlanDensityLabelsTest {
    private val day=LocalDate.of(2026,10,25)
    private val task=LearningTask("t","math-001",day.toString(),"长标题",25)
    private val assignment=TaskAssignment("a","t",day.toString(),540,565)
    @Test fun elapsedSlotIsVisibleWithoutChangingTaskStatus(){
        assertTrue(planTaskStatusLabels(task,assignment,"answer",false,day,566).contains("已过计划时间"))
        assertFalse(planTaskStatusLabels(task,assignment,"answer",false,day,565).contains("已过计划时间"))
        assertFalse(planTaskStatusLabels(task,assignment.copy(date=day.plusDays(1).toString()),"answer",false,day,600).contains("已过计划时间"))
        assertEquals("未开始",task.status)
    }
    @Test fun completedAndDeferredTasksNeverReceiveAnOverdueLabel(){
        for(status in listOf("已完成","等待复习","已延期")){
            val labels=planTaskStatusLabels(task.copy(status=status),assignment,null,false,day,900)
            assertTrue(labels.contains(status));assertFalse(labels.contains("已过计划时间"))
            if(status=="等待复习")assertTrue(labels.contains("已完成"))
        }
    }
    @Test fun missingMaterialAndCarriedStateRemainExplicit(){
        val labels=planTaskStatusLabels(task,null,QuizMiss.NO_SCOPE,true,day,900)
        assertTrue(labels.containsAll(listOf("未开始","材料待定位","顺延待安排")))
        assertTrue(planTaskStatusLabels(task,assignment,QuizMiss.NO_PAPER,false,day,0).contains("本节暂无五题题稿"))
        assertTrue(planTaskStatusLabels(task,assignment,QuizMiss.VOCAB_WAITING,false,day,0).contains("词汇材料待补充"))
        assertEquals(listOf("未开始"),planTaskStatusLabels(task,assignment,"answer",false,day,0))
    }
}
