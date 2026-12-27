package com.koryei.antenna.ui

import android.view.LayoutInflater
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.koryei.antenna.R
import com.koryei.antenna.settings.Opening
import kotlinx.coroutines.delay

/** The colour the intro begins and ends on. */
internal val Ink = Color(0xFF0A0A0B)

/** Where the big hit lands, a moment early: the short cut starts here. The video has a key frame on it. */
private const val HIT_MS = 4_400L

/** A television that has not drawn the first frame by now gets the app instead. */
private const val FIRST_FRAME_MS = 1_200L

private const val STILL_MS = 700L

/** The intro is mixed about as loud as a film trailer, far above most programmes. */
private const val VOLUME = 0.4f

private const val FADE_MS = 150

/**
 * The intro, over the whole app while the app loads underneath. [onShown] says the video is on the
 * screen, [onLeave] that it is over, and [onGone] that nothing of it is left. Keys are dealt with by
 * the activity, which sets [opening] to [Opening.Leaving] when one is pressed.
 */
@UnstableApi
@Composable
fun OpeningOverlay(opening: Opening, sound: Boolean, onShown: () -> Unit, onLeave: () -> Unit, onGone: () -> Unit) {
    val context = LocalContext.current
    val leave by rememberUpdatedState(onLeave)
    val shown by rememberUpdatedState(onShown)
    // Kept from the start: once leaving, what was showing still has to fade.
    val kind = remember { opening }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var onScreen by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    // Ink drawn over the video, then the whole of it going.
    val cover = remember { Animatable(0f) }
    val presence = remember { Animatable(1f) }

    if (kind == Opening.Full || kind == Opening.Short) {
        DisposableEffect(Unit) {
            val video = ExoPlayer.Builder(context).build()
            video.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    onScreen = true
                    shown()
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) {
                        ended = true
                        leave()
                    }
                }

                override fun onPlayerError(error: PlaybackException) = leave()
            })
            video.setMediaItem(MediaItem.fromUri("android.resource://${context.packageName}/${R.raw.opening}"))
            video.volume = if (sound) VOLUME else 0f
            if (kind == Opening.Short) video.seekTo(HIT_MS)
            video.prepare()
            video.play()
            player = video
            onDispose {
                video.release()
                player = null
            }
        }
        LaunchedEffect(Unit) {
            delay(FIRST_FRAME_MS)
            if (!onScreen) leave()
        }
    }
    if (kind == Opening.Still) {
        LaunchedEffect(Unit) {
            delay(STILL_MS)
            ended = true
            leave()
        }
    }

    if (opening == Opening.Leaving) {
        LaunchedEffect(Unit) {
            val loudness = player?.volume ?: 0f
            cover.animateTo(1f, tween(FADE_MS)) { player?.volume = loudness * (1 - value) }
            // Let the video decoder go before anything else asks for one.
            player?.release()
            player = null
            presence.animateTo(0f, tween(FADE_MS))
            onGone()
        }
    }

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = presence.value }.background(Ink)) {
        player?.let { video ->
            AndroidView(
                factory = {
                    (LayoutInflater.from(it).inflate(R.layout.player, null) as PlayerView).apply {
                        setShutterBackgroundColor(android.graphics.Color.rgb(0x0A, 0x0A, 0x0B))
                        this.player = video
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        // The intro ends on the still logo; this is the same logo in the same place, so the change is not seen.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (kind == Opening.Still) 1f else cover.value }.background(Ink)) {
            if (ended || kind == Opening.Still) {
                Image(painterResource(R.drawable.logo), "Antenna", Modifier.align(Alignment.Center).size(663.dp, 93.5.dp))
            }
        }
    }
}
