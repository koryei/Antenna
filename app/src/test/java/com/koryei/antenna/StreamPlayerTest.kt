package com.koryei.antenna

import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.data.Fault
import com.koryei.antenna.player.PlayerStatus
import com.koryei.antenna.player.StreamPlayer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** No stream is reachable: only what the player is told to do is looked at. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreamPlayerTest {
    private val stream = StreamPlayer(RuntimeEnvironment.getApplication(), OkHttpClient())

    @After
    fun tearDown() = stream.release()

    @Test
    fun aLiveStreamThatKeepsFallingBehindIsGivenUpInTheEnd() {
        val reported = mutableListOf<PlayerStatus>()
        stream.onStatus = { reported.add(it) }
        stream.play("http://127.0.0.1:1/live.m3u8", "test", "en")
        val behind = PlaybackException("behind", null, PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW)
        val handle = StreamPlayer::class.java.getDeclaredMethod("handle", PlaybackException::class.java)
        handle.isAccessible = true

        repeat(3) { handle.invoke(stream, behind) }
        assertTrue(reported.none { it is PlayerStatus.Failed })
        handle.invoke(stream, behind)
        assertTrue((reported.last() as PlayerStatus.Failed).fault is Fault.Dropped)
    }

    @Test
    fun anHlsStreamResumesWhereItWasLeftAndALiveOneDoesNotAskForAPosition() {
        stream.play("http://127.0.0.1:1/film.m3u8", "test", "en", fromMs = 90_000)
        assertEquals(90_000L, stream.player.currentPosition)
        assertEquals(1, stream.player.mediaItemCount)

        stream.releaseItem()
        // Retry relies on this: an emptied player does not report where the failed item was.
        assertEquals(0L, stream.player.currentPosition)
        stream.play("http://127.0.0.1:1/live.m3u8", "test", "en")
        assertEquals(0L, stream.player.currentPosition.coerceAtLeast(0))
        assertEquals("application/x-mpegURL", stream.player.currentMediaItem?.localConfiguration?.mimeType)
    }
}
