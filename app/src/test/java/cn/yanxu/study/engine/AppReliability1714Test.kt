package cn.yanxu.study.engine

import cn.yanxu.study.data.backupDestinationBytes
import cn.yanxu.study.data.backupPublishAction
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

class AppReliability1714Test {
    @Test fun unknownOrUnreadableDestinationNeverPermitsTruncation() {
        assertEquals("new-version",backupPublishAction(false,-1,false))
        assertEquals(-1L,backupDestinationBytes{null})
        assertEquals(-1L,backupDestinationBytes{throw IOException("provider unavailable")})
        assertEquals(-1L,backupDestinationBytes{object:InputStream(){override fun read():Int=throw IOException("read failed")}})
    }

    @Test fun actualContentIncludingZeroByteIsPreservedWithoutTrustingMetadata() {
        val size=backupDestinationBytes{ByteArrayInputStream(byteArrayOf(0))}
        assertEquals(1L,size)
        assertEquals("new-version",backupPublishAction(false,size,false))
        val empty=backupDestinationBytes{ByteArrayInputStream(byteArrayOf())}
        assertEquals(0L,empty)
        assertEquals("write-verified",backupPublishAction(false,empty,false))
    }

    @Test fun destinationProbeClosesItsStreamAndOnlyReadsOneByte() {
        var reads=0;var closed=false
        val size=backupDestinationBytes{object:InputStream(){
            override fun read():Int {reads++;return 42}
            override fun close(){closed=true}
        }}
        assertEquals(1L,size);assertEquals(1,reads);assertTrue(closed)
    }

    @Test fun cancelledBackupProbeRemainsCancelled() {
        val cancellation=CancellationException("cancelled")
        try {backupDestinationBytes{throw cancellation};fail("cancellation must propagate")}
        catch(e:CancellationException){assertSame(cancellation,e)}
    }

    @Test fun liveServiceSleepGapStillCountsWhileProcessRecoveryDoesNot() {
        assertEquals("continue",timerResume(2,2,1_000,5_000,305_000,recovering=false))
        assertEquals("discard-gap",timerResume(2,2,1_000,5_000,305_000))
    }

    @Test fun rebootOrInvalidAnchorIsRejectedEvenForLiveService() {
        assertEquals("discard-reboot",timerResume(2,3,1_000,5_000,305_000,recovering=false))
        assertEquals("discard-reboot",timerResume(2,2,400_000,5_000,305_000,recovering=false))
    }
}
