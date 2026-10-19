package cn.yanxu.study.engine

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class AppReliability1716Test {
    @Test fun cancellationIsRethrownBeforeAFailureOrRetryMarker() {
        val cancellation=CancellationException("stop")
        try { cancellation.rethrowIfCancelled(); fail("cancellation must propagate") }
        catch(e:CancellationException){ assertSame(cancellation,e) }
        IOException("disk").rethrowIfCancelled()
        val planned=runCatching { throw cancellation }
        try { planned.exceptionOrNull()?.rethrowIfCancelled(); fail("wrapped cancellation must propagate before a retry marker") }
        catch(e:CancellationException){ assertSame(cancellation,e) }
        val failed=runCatching { error("plan broke") }
        failed.exceptionOrNull()?.rethrowIfCancelled()
        assertTrue(failed.isFailure)
    }
}
