package com.jobeen.ime.ui.screen

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** M6 回归：runCleanupWithBusyReset 在成功/抛错/取消时都把 busy 置回 false。 */
class RimeCleanupBusyTest {

    @Test
    fun busyReset_onSuccess() = runBlocking {
        var busy = false
        val result = runCleanupWithBusyReset({ busy = it }) { 42 }
        assertEquals(42, result)
        assertEquals(false, busy)
    }

    @Test
    fun busySet_trueWhileRunning() = runBlocking {
        var busy = false
        runCleanupWithBusyReset({ busy = it }) {
            assertTrue(busy)
        }
        assertEquals(false, busy)
    }

    @Test
    fun busyReset_onThrow() = runBlocking {
        var busy = false
        var caught: Throwable? = null
        try {
            runCleanupWithBusyReset({ busy = it }) {
                throw IllegalStateException("boom")
            }
        } catch (e: IllegalStateException) {
            caught = e
        }
        assertTrue(caught is IllegalStateException)
        assertEquals(false, busy)
    }

    @Test
    fun busyReset_onCancel() = runBlocking {
        var busy = false
        var caught: Throwable? = null
        try {
            runCleanupWithBusyReset({ busy = it }) {
                throw CancellationException("cancelled")
            }
        } catch (e: CancellationException) {
            caught = e
        }
        assertTrue(caught is CancellationException)
        assertEquals(false, busy)
    }
}
