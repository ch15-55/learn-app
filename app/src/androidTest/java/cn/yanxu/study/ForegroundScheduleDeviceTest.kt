package cn.yanxu.study

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import cn.yanxu.study.ui.StudyViewModel
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class ForegroundScheduleDeviceTest {
    @Test fun realPollingAndForegroundStayIdleAndChangedWindowReplans()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val app=ApplicationProvider.getApplicationContext<YanXuApp>()
        val repo=app.repository
        val captures=AtomicInteger()
        repo.scheduleRefresher.afterCapture={captures.incrementAndGet();Unit}
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm:StudyViewModel
                scenario.onActivity {vm=ViewModelProvider(it)[StudyViewModel::class.java]}
                withTimeout(90000){while(captures.get()<1)delay(20);vm.scheduleUpdating.first { !it }}
                val baseline=repo.snapshot()
                val first=captures.get()
                val boundary=nextScheduleBoundary(baseline,java.time.LocalDateTime.now(),420)
                InstrumentationRegistryBridge.main {repeat(8){vm.reconcileSchedule()}}
                delay(31000)
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                delay(31000)
                val crossed=java.time.LocalDateTime.now()>=boundary
                assertEquals("only a real input/time boundary may project",first+if(crossed)1 else 0,captures.get())
                if(!crossed)assertEquals(baseline,repo.snapshot())
                else {
                    assertEquals(baseline.attempts,repo.dao.attempts())
                    assertEquals(baseline.sessions,repo.dao.sessions())
                }
                val unchanged=captures.get()
                InstrumentationRegistryBridge.main {repeat(8){vm.reconcileSchedule()}}
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                delay(250)
                assertEquals("foreground/burst inside the same boundary must reuse",unchanged,captures.get())
                val window=baseline.availability.first { !it.rest && it.endMinute<1440 }
                val changed=baseline.availability.filter { it.dayOfWeek==window.dayOfWeek }.map {if(it.id==window.id)it.copy(endMinute=it.endMinute+1) else it}
                val saved=CompletableDeferred<String?>()
                val beforeWindow=captures.get()
                InstrumentationRegistryBridge.main {
                    vm.actResult({repo.saveAvailabilityAll(mapOf(window.dayOfWeek to changed),replan=false)}) { error ->
                        saved.complete(error)
                        if(error==null)vm.refreshScheduleAfterSave(LocalDate.now())
                    }
                }
                withTimeout(3000){assertNull(saved.await())}
                withTimeout(90000){while(captures.get()<=beforeWindow)delay(20);vm.scheduleUpdating.first { !it }}
                assertNull(vm.scheduleError.value)
                assertEquals(window.endMinute+1,repo.dao.availability().single { it.id==window.id }.endMinute)
                println("FOREGROUND_STABILITY initialProjections=$first afterPolls=$unchanged boundaryCrossed=$crossed boundary=$boundary manualRequests=16 realPolls=2 foregrounds=2 afterWindow=${captures.get()}")
            }
        } finally {repo.scheduleRefresher.afterCapture=null}
    }
}

private object InstrumentationRegistryBridge {
    fun main(block:()->Unit)=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
}
