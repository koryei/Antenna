package com.koryei.antenna

import androidx.media3.common.PlaybackException
import com.koryei.antenna.data.Fault
import com.koryei.antenna.data.Faults
import com.koryei.antenna.data.RetryBudget
import com.koryei.antenna.data.awaitRetry
import com.koryei.antenna.portal.PortalException
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReconnectTest {
    private var now = 0L
    private val budget = RetryBudget { now }

    @Test
    fun refusalsAndConnectionLimitsAreNotRetried() {
        for (code in listOf(400, 401, 402, 403, 429, 451, 456, 458, 509)) {
            assertTrue("HTTP $code", Faults.http(code) is Fault.Final)
        }
        for (code in listOf(404, 408, 410, 500, 502, 503)) {
            assertTrue("HTTP $code", Faults.http(code) is Fault.Dropped)
        }
    }

    @Test
    fun portalErrorsAreRetriedOnlyForConnectionTrouble() {
        fun fault(reason: String, cause: Throwable? = null, http: Int? = null) =
            Faults.portal(PortalException("create_link", reason, cause, http))

        assertTrue(fault("Network error", IOException()) is Fault.Dropped)
        assertTrue(fault("HTTP 503", http = 503) is Fault.Dropped)
        assertTrue(fault("HTTP 456", http = 456) is Fault.Final)
        assertTrue(fault("limit") is Fault.Final)
        assertTrue(fault("nothing_to_play") is Fault.Final)
        assertTrue(fault("The portal rejected a new token (HTTP 403)") is Fault.Final)
    }

    @Test
    fun playerErrorsAreRetriedOnlyWhenANewLinkCouldHelp() {
        fun fault(code: Int, http: Int? = null) = Faults.player(code, http, "NAME")

        assertTrue(fault(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED) is Fault.Dropped)
        assertTrue(fault(PlaybackException.ERROR_CODE_TIMEOUT) is Fault.Dropped)
        assertTrue(fault(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 404) is Fault.Dropped)
        assertTrue(fault(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 403) is Fault.Final)
        assertTrue(fault(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED) is Fault.Final)
        assertTrue(fault(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) is Fault.Final)
        assertTrue(fault(PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE) is Fault.Final)
    }

    @Test
    fun threeTriesInARowThenItStops() {
        assertEquals(listOf(2_000L, 5_000L, 15_000L), List(3) { budget.next()!!.waitMs })
        assertNull(budget.next())
        budget.clearRun()
        assertEquals(1, budget.next()!!.number)
    }

    @Test
    fun aStreamThatKeepsDroppingIsCappedOverTenMinutes() {
        repeat(RetryBudget.WINDOW_MAX) {
            now += RetryBudget.STEADY_MS
            budget.clearRun()
            assertTrue(budget.next() != null)
        }
        budget.clearRun()
        assertNull(budget.next())
        now += RetryBudget.WINDOW_MS
        assertTrue(budget.next() != null)
    }

    @Test
    fun nothingIsTriedUntilTheNetworkReturns() = runTest {
        val online = CompletableDeferred<Unit>()
        val notes = mutableListOf<String>()
        val retry = async { awaitRetry(budget, { online.await() }) { note, _ -> notes.add(note) } }

        advanceUntilIdle()
        assertFalse(retry.isCompleted)
        assertEquals(listOf("Waiting for the network…"), notes)

        online.complete(Unit)
        assertTrue(retry.await())
        assertEquals(2_000L, currentTime)
        assertEquals("Connection lost. Reconnecting (1 of 3)…", notes.last())
    }

    @Test
    fun aUsedUpBudgetDoesNotWaitForAnything() = runTest {
        repeat(3) { budget.next() }
        assertFalse(awaitRetry(budget, { error("must not wait") }) { _, _ -> })
    }
}

class SignInWordsTest {
    /** What the viewer reads must say what to check, whichever way the portal says no. */
    @Test
    fun eachKindOfTroubleSaysWhatToCheck() {
        fun words(reason: String, cause: Throwable? = null, http: Int? = null) =
            Faults.signIn(PortalException("handshake", reason, cause, http))
        assertTrue("MAC address" in words("Authorization failed."))
        assertTrue("MAC address" in words("HTTP 403"))
        assertTrue("online" in words("Network error: timeout", java.io.IOException("timeout")))
        assertTrue("portal address" in words("The portal did not return JSON"))
        // A message written by the provider is passed on as it is.
        assertEquals("Subscription expired", words("Subscription expired"))
    }
}
