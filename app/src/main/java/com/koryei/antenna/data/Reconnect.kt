package com.koryei.antenna.data

import androidx.media3.common.PlaybackException
import com.koryei.antenna.portal.PortalException
import java.io.IOException
import kotlinx.coroutines.delay

/** Why something stopped working, which decides whether the app tries again by itself. */
sealed interface Fault {
    val message: String

    /** A connection problem: worth another try once the network is there. */
    data class Dropped(override val message: String) : Fault

    /** Trying again would not help, or the portal does not want it. */
    data class Final(override val message: String) : Fault
}

object Faults {
    /** 429 is the standard "too many requests"; IPTV stream servers use the others for connection limits. */
    private val TOO_MANY = setOf(429, 456, 458, 509)
    private val GONE = setOf(404, 408, 410)

    private val DROPPED_CODES = setOf(
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT,
    )

    private val PICTURE_AND_SOUND = 3..5

    /** A status code from the portal or the stream server. Anything unexpected counts as a refusal. */
    fun http(code: Int): Fault = when {
        code in TOO_MANY -> Fault.Final("Too many connections on this account (HTTP $code)")
        code in GONE -> Fault.Dropped("The link stopped working (HTTP $code)")
        code in 500..599 -> Fault.Dropped("The server had a problem (HTTP $code)")
        else -> Fault.Final("Access was refused (HTTP $code)")
    }

    fun portal(error: PortalException): Fault {
        val message = error.message.orEmpty()
        val code = error.http
        return when {
            code != null -> http(code)
            error.cause is IOException -> Fault.Dropped(message)
            error.reason.equals("limit", ignoreCase = true) ->
                Fault.Final("The portal says this account has too many connections")
            else -> Fault.Final(message)
        }
    }

    /** Why signing in did not work, and what the viewer can do about it. */
    fun signIn(error: PortalException): String = when {
        error.cause is IOException -> "Nothing answered. Check that this TV is online and that the portal address is right."
        error.http == 401 || error.http == 403 || REFUSALS.any { error.reason.contains(it, ignoreCase = true) } ->
            "The portal didn't accept this device. Check the MAC address, or ask your provider."
        error.http != null -> http(error.http).message
        NOT_A_PORTAL.any { error.reason.contains(it, ignoreCase = true) } ->
            "Something answered, but not like a portal. Check the portal address."
        else -> error.reason
    }

    private val REFUSALS = listOf("Authorization failed", "Access denied", "HTTP 401", "HTTP 403", "rejected a new token")
    private val NOT_A_PORTAL = listOf("did not return JSON", "Unexpected response", "portal address is not valid")

    fun player(errorCode: Int, httpStatus: Int?, errorName: String): Fault {
        if (httpStatus != null) return http(httpStatus)
        // Plain words for the viewer; the error's own name goes to the log.
        return when {
            errorCode in DROPPED_CODES -> Fault.Dropped("The stream stopped")
            // The hundreds are the player's groups: 3000 unreadable stream, 4000 decoding, 5000 sound output.
            errorCode / 1000 in PICTURE_AND_SOUND -> Fault.Final("This stick can't play this video")
            else -> Fault.Final("This video couldn't be played ($errorName)")
        }
    }
}

/**
 * The limit on trying again without the viewer pressing anything: a few tries in a row, and a ceiling
 * over time so a stream that keeps dropping cannot ask for links endlessly.
 */
class RetryBudget(private val clock: () -> Long) {
    class Attempt(val number: Int, val of: Int, val waitMs: Long)

    private var run = 0
    private val recent = ArrayDeque<Long>()

    /** The next try, or null when no more are allowed. */
    fun next(): Attempt? {
        val now = clock()
        while (recent.isNotEmpty() && now - recent.first() >= WINDOW_MS) recent.removeFirst()
        if (run >= WAITS_MS.size || recent.size >= WINDOW_MAX) return null
        recent.addLast(now)
        run++
        return Attempt(run, WAITS_MS.size, WAITS_MS[run - 1])
    }

    /** Playback has been steady, or the viewer chose something: a new run of tries may start. */
    fun clearRun() {
        run = 0
    }

    companion object {
        private val WAITS_MS = longArrayOf(2_000, 5_000, 15_000)
        const val WINDOW_MS = 10 * 60_000L
        const val WINDOW_MAX = 6

        /** How long playback must run before earlier tries stop counting against the run. */
        const val STEADY_MS = 60_000L
    }
}

/**
 * Waits until another try is allowed and sensible: for the network, then a short pause. Returns false
 * when [budget] is used up. [note] receives what to tell the viewer, and whether it is the network
 * that is being waited for.
 */
suspend fun awaitRetry(
    budget: RetryBudget,
    network: suspend () -> Unit,
    note: (message: String, offline: Boolean) -> Unit,
): Boolean {
    val attempt = budget.next() ?: return false
    note("Waiting for the network…", true)
    network()
    note("Connection lost. Reconnecting (${attempt.number} of ${attempt.of})…", false)
    delay(attempt.waitMs)
    network()
    return true
}
