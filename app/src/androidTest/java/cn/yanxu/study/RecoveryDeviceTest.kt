package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.StudyProgram
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.time.LocalDate

class RecoveryDeviceTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db:StudyDatabase
    private lateinit var repo:Repository
    private val today=LocalDate.now()

    @Before fun setup()=runBlocking{
        db=Room.inMemoryDatabaseBuilder(context,StudyDatabase::class.java).build()
        repo=Repository(context,db);repo.initialize(false)
        repo.saveProfile(UserProfile(startDate=today.minusDays(30).toString(),onboarded=true),ExamGoal())
        repo.dao.clearAvailability();repo.dao.putAvailability((1..7).map{StudyAvailability("r$it",it,0,1440)})
        repo.saveProgram(StudyProgram(startDate=today.minusDays(30).toString(),initialMinutes=180),false)
    }
    @After fun cleanup(){db.close()}

    @Test fun sevenDayDebtCanBeResumedOneOrTwoAtATimeWithoutLosingTheRest()=runBlocking{
        val node=repo.dao.nodes().first{it.id=="math-008"}
        val originals=(1..7).map{i->
            val t=LearningTask("debt$i",node.id,today.minusDays(8L-i).toString(),"欠账$i",25,kind="理解$i")
            repo.dao.putTasks(listOf(t));repo.enqueueContinuation(t,today.minusDays(1))
            t
        }
        assertEquals(7,repo.snapshot().pendingWork().size)

        repo.resumeToday(2)
        var s=repo.snapshot()
        val created=s.tasks.filter{it.date==today.toString() && s.identity(it).origin=="continuation"}
        assertEquals("只安排 2 项续学",2,created.size)
        assertEquals("其余 5 项仍在队列",5,s.pendingWork().size)
        assertTrue("原任务仍在，历史日期不变",originals.all{o->s.tasks.any{it.id==o.id && it.date==o.date}})
        assertTrue("原任务保留为已延期，不标完成",s.tasks.filter{it.id in originals.map{o->o.id}}.all{it.status=="已延期"})

        // F30：再次规划、切后台回来都不能把 1/2 项悄悄加回来。
        repo.plan(today)
        repo.plan(today)
        s=repo.snapshot()
        assertEquals("重复规划仍只保留 2 项续学",2,s.tasks.count{it.date==today.toString() && s.identity(it).origin=="continuation"})

        repo.resumeToday(99)
        s=repo.snapshot()
        assertTrue("全部安排后队列清空",s.pendingWork().isEmpty())
        assertEquals(7,s.tasks.count{it.date==today.toString() && s.identity(it).origin=="continuation"})
    }

    @Test fun deletingUnstartedContinuationReturnsItsWorkToTheQueue()=runBlocking{
        val node=repo.dao.nodes().first{it.id=="math-008"}
        val parent=LearningTask("parent",node.id,today.minusDays(1).toString(),"未完成数学",25,kind="理解")
        repo.dao.putTasks(listOf(parent));repo.enqueueContinuation(parent,today.minusDays(1))
        repo.resumeToday(1)
        val s1=repo.snapshot()
        val child=s1.tasks.first{it.date==today.toString() && s1.identity(it).origin=="continuation"}
        val carried=s1.record<Int>("continuation-work:${child.id}")!!
        assertTrue("续学块应记录承接量",carried>0)
        repo.deleteUnstarted(child)
        val s2=repo.snapshot()
        assertEquals("删除预排要归还承接内容",carried,s2.pendingWork().first{it.taskId=="parent"}.remainingMinutes)
        assertTrue("原任务历史仍在",s2.tasks.any{it.id=="parent" && it.date==parent.date})
        assertTrue("重复删除应被拒绝",runCatching{repo.deleteUnstarted(child)}.isFailure)
        assertEquals("不能重复归还",carried,repo.snapshot().pendingWork().first{it.taskId=="parent"}.remainingMinutes)
    }
}
