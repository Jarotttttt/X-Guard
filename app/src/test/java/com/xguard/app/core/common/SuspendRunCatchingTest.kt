package com.xguard.app.core.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuspendRunCatchingTest {

    @Test
    fun `rethrows CancellationException without wrapping`() = runTest {
        var rethrown = false
        try {
            suspendRunCatching { throw CancellationException("cancelled") }
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }

    @Test
    fun `wraps non-cancellation exceptions in Result failure`() = runTest {
        val result = suspendRunCatching<Int> { throw IllegalStateException("boom") }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `returns Result success when block completes normally`() = runTest {
        val result = suspendRunCatching { 42 }
        assertTrue(result.isSuccess)
        assertEquals(42, result.getOrNull())
    }
}
