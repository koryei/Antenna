package com.koryei.antenna

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.player.StreamPlayer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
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
