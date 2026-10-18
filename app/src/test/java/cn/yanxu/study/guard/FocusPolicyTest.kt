package cn.yanxu.study.guard

import org.junit.Assert.*
import org.junit.Test

class FocusPolicyTest {
    @Test fun allowsMessagingAndNecessaryInterfacesOnly() {
        listOf("com.tencent.mobileqq","com.tencent.mm","cn.yanxu.study","my.dialer","my.keyboard","com.android.settings","com.android.systemui").forEach {
            assertTrue(it,FocusPolicy.allowed(it,"cn.yanxu.study","my.dialer","my.keyboard"))
        }
        listOf("com.android.chrome","com.tencent.qqlive","com.tencent.mobileqq.fake","com.ss.android.ugc.aweme","").forEach {
            assertFalse(it,FocusPolicy.allowed(it,"cn.yanxu.study",null,null))
        }
    }
    @Test fun hourUsesMonotonicClockAndExpires() {
        val s=GuardSession(10_000_000,FocusPolicy.HOUR+100,5)
        assertEquals(FocusPolicy.HOUR,FocusPolicy.remaining(s,0,100,5))
        assertEquals(1000L,FocusPolicy.remaining(s,Long.MIN_VALUE,s.endElapsed-1000,5))
        assertEquals(0L,FocusPolicy.remaining(s,0,s.endElapsed,5))
        assertEquals(0L,FocusPolicy.remaining(null,0,0,0))
    }
    @Test fun rebootUsesSavedExpiryWithOneHourCap() {
        val s=GuardSession(10_000_000,FocusPolicy.HOUR,5)
        assertEquals(1000L,FocusPolicy.remaining(s,9_999_000,0,6))
        assertEquals(0L,FocusPolicy.remaining(s,10_000_001,0,6))
        assertEquals(FocusPolicy.HOUR,FocusPolicy.remaining(s,0,0,6))
    }
    @Test fun exitRequiresThreeSeparateFullWaits() {
        val gate=ExitGate(100)
        assertFalse(gate.confirm(3099));assertEquals(1,gate.round)
        assertFalse(gate.confirm(3100));assertEquals(2,gate.round)
        assertFalse(gate.confirm(3100));assertEquals(2,gate.round)
        assertFalse(gate.confirm(6100));assertEquals(3,gate.round)
        assertFalse(gate.confirm(9099))
        assertTrue(gate.confirm(9100));assertFalse(gate.confirm(12100))
    }
    @Test fun cancelledExitStartsAgainAtFirstRound() {
        val first=ExitGate(0);first.confirm(3000);first.confirm(6000)
        val restarted=ExitGate(9000)
        assertEquals(1,restarted.round);assertFalse(restarted.confirm(9000));assertEquals(3000L,restarted.waitMillis(9000))
    }
}
