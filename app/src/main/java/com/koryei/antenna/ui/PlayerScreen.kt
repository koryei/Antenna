package com.koryei.antenna.ui

import android.view.LayoutInflater
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import com.koryei.antenna.R
import com.koryei.antenna.player.PlayerStatus
import com.koryei.antenna.portal.Category
import kotlinx.coroutines.delay

private const val SEEK_MS = 10_000L
private const val LONG_PRESS_MS = 600L

/** How far the information panel floats above the bottom edge. */
private val PANEL_LIFT = 22.dp

private fun timestamp(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val minutes = "%02d:%02d".format(total / 60 % 60, total % 60)
    return if (total >= 3600) "${total / 3600}:$minutes" else minutes
}

@UnstableApi
@Composable
fun PlayerScreen(
    state: AppState,
    categories: List<Category>,
    player: ExoPlayer,
    onRetry: () -> Unit,
    onZap: (Int) -> Unit,
    onCaptions: () -> Unit,
    /** Where Left goes, if anywhere. */
    lastChannelName: String?,
    onLastChannel: () -> Unit,
    onAudio: () -> Unit,
    onPlayNext: () -> Unit,
    onViewerPresent: () -> Unit,
) {
    val playing = state.playing ?: return
    val live = playing as? Playable.Live
    val focus = remember { FocusRequester() }
    var touches by remember { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(true) }
    var paused by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(0L) }
    var length by remember { mutableStateOf(0L) }
    var noticePresses by remember { mutableIntStateOf(0) }
    var noticeShown by remember { mutableStateOf(false) }
    var audioNotice by remember { mutableStateOf(false) }
    var menuHeld by remember { mutableStateOf(false) }
    var panelHeight by remember { mutableIntStateOf(0) }
    val status = state.status
    val failed = status is PlayerStatus.Failed
    val offline = (status as? PlayerStatus.Reconnecting)?.offline == true
    val busy = status == PlayerStatus.Loading || status is PlayerStatus.Reconnecting
    val upNext = status as? PlayerStatus.UpNext
    val asking = upNext != null && upNext.seconds == null

    LaunchedEffect(Unit) { focus.requestFocus() }
    // A pause belongs to the episode that ended, not to the one after it.
    LaunchedEffect(upNext != null) { if (upNext != null) paused = false }
    LaunchedEffect(playing, status, touches, paused) {
        showInfo = true
        if (status == PlayerStatus.Playing && !paused) {
            delay(5_000)
            showInfo = false
        }
    }
    // A small note at the top answers the captions and audio buttons, leaving the captions in view.
    LaunchedEffect(noticePresses) {
        if (noticePresses > 0) {
            noticeShown = true
            delay(2_500)
            noticeShown = false
        }
    }
    if (live == null && showInfo) {
        LaunchedEffect(playing, touches) {
            while (true) {
                position = player.currentPosition
                length = player.duration.coerceAtLeast(0)
                delay(500)
            }
        }
    }

    val view = LocalView.current
    DisposableEffect(failed, paused, offline, asking) {
        view.keepScreenOn = !failed && !paused && !offline && !asking
        onDispose { view.keepScreenOn = false }
    }

    fun changeAudio() {
        onAudio()
        audioNotice = true
        noticePresses++
    }

    fun togglePause() {
        paused = !paused
        player.playWhenReady = !paused
    }

    fun seek(delta: Long) {
        val end = player.duration
        val target = (player.currentPosition + delta).coerceAtLeast(0)
        player.seekTo(if (end > 0) target.coerceAtMost(end) else target)
        position = player.currentPosition
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onKeyEvent { event ->
                val down = event.type == KeyEventType.KeyDown
                val select = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                val zap = when (event.key) {
                    Key.DirectionUp, Key.ChannelUp -> 1
                    Key.DirectionDown, Key.ChannelDown -> -1
                    else -> 0
                }
                val step = when (event.key) {
                    Key.DirectionLeft, Key.MediaRewind -> -SEEK_MS
                    Key.DirectionRight, Key.MediaFastForward -> SEEK_MS
                    else -> 0L
                }
                if (down) onViewerPresent()
                when {
                    // A press changes captions; holding it changes the audio language.
                    event.key == Key.Menu || event.key == Key.Captions -> {
                        val press = event.nativeKeyEvent
                        if (down && press.repeatCount > 0 && !menuHeld) {
                            menuHeld = true
                            changeAudio()
                        } else if (event.type == KeyEventType.KeyUp) {
                            // Acted on at release otherwise, so a held button does not race through choices.
                            if (!menuHeld && press.eventTime - press.downTime >= LONG_PRESS_MS) {
                                changeAudio()
                            } else if (!menuHeld) {
                                onCaptions()
                                audioNotice = false
                                noticePresses++
                            }
                            menuHeld = false
                        }
                        true
                    }
                    event.key == Key.MediaAudioTrack -> {
                        if (event.type == KeyEventType.KeyUp) changeAudio()
                        true
                    }
                    select -> {
                        if (event.type == KeyEventType.KeyUp) {
                            if (upNext != null) {
                                onPlayNext()
                            } else if (failed) {
                                paused = false
                                onRetry()
                            } else if (live == null) {
                                togglePause()
                            }
                            touches++
                        }
                        true
                    }
                    live != null && event.key == Key.DirectionLeft -> {
                        // On release, so holding the button does not flick between the two.
                        if (event.type == KeyEventType.KeyUp) onLastChannel()
                        true
                    }
                    live != null && zap != 0 -> {
                        if (down) onZap(zap)
                        true
                    }
                    // Nothing is loaded during the countdown: Play means "now", and there is nothing to seek.
                    upNext != null && event.key == Key.MediaPlayPause -> {
                        if (down) onPlayNext()
                        true
                    }
                    upNext != null && step != 0L -> true
                    live == null && step != 0L -> {
                        if (down) {
                            seek(step)
                            touches++
                        }
                        true
                    }
                    live == null && event.key == Key.MediaPlayPause -> {
                        if (down) togglePause()
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
    ) {
        AndroidView(
            factory = { context ->
                (LayoutInflater.from(context).inflate(R.layout.player, null) as PlayerView)
                    .apply {
                        this.player = player
                        // Size and colours follow the television's caption settings.
                        subtitleView?.setUserDefaultStyle()
                        subtitleView?.setUserDefaultTextSize()
                    }
            },
            update = {
                // Captions move up out of the way while the panel covers the bottom of the picture.
                val lift = PANEL_LIFT.value * it.resources.displayMetrics.density
                val covered = if (showInfo || state.audioWarning != null) panelHeight + lift else 0f
                it.subtitleView?.translationY = -covered
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        if (noticeShown) {
            Text(
                if (audioNotice) state.audio.label else state.captions.label,
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 27.dp)
                    .glass(50.dp, overVideo = true)
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        val lastHint = lastChannelName?.let { "     ◀  $it" }.orEmpty()
        val captionHint = (if (state.captions.available) "     ≡  ${state.captions.label}" else "") +
            (if (state.audio.available) "     Hold ≡  ${state.audio.label}" else "")

        if (upNext != null) {
            Card {
                Text(if (asking) "Still watching?" else "Next episode in ${upNext.seconds}", color = Muted, fontSize = TitleText)
                Text(upNext.name, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 10.dp))
                Text(if (asking) "Press OK to play it, or Back to stop" else "OK to play now, Back to stop", color = Muted)
            }
        }
        if (status is PlayerStatus.Reconnecting) {
            Card { Text(status.message, fontSize = 22.sp, textAlign = TextAlign.Center) }
        }
        if (status is PlayerStatus.Failed) {
            Card {
                Text(status.message, fontSize = 22.sp, textAlign = TextAlign.Center)
                Text("Press OK to try again, or Back to leave", color = Muted, modifier = Modifier.padding(top = 12.dp))
            }
        }

        AnimatedVisibility(
            visible = (showInfo || state.audioWarning != null) && upNext == null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 3 },
        ) {
            Column(
                Modifier
                    .padding(start = 32.dp, end = 32.dp, bottom = PANEL_LIFT)
                    .fillMaxWidth()
                    .onSizeChanged { panelHeight = it.height }
                    .glass(24.dp, overVideo = true)
                    .padding(horizontal = 26.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (live != null) {
                    val channel = live.channel
                    val category = categories.firstOrNull { it.id == channel.genreId }?.title.orEmpty()
                    val (now, next) = state.nowNext
                    MetaLine(listOf("${channel.number}", category, "LIVE"))
                    Text(channel.name, fontSize = 30.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (now != null) {
                        Text("${clockTime(now.start)}–${clockTime(now.stop)}  ${now.title}", fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        ProgressLine(now.fraction(), Modifier.width(420.dp).padding(vertical = 2.dp))
                    }
                    if (next != null) Text("Next  ${clockTime(next.start)}  ${next.title}", color = Muted, fontSize = 13.sp, maxLines = 1)
                    Text(if (busy) "Loading…" else "▲ ▼  Change channel$lastHint$captionHint", color = Muted, fontSize = 12.sp)
                } else if (playing is Playable.Video) {
                    Text(playing.title.name, fontSize = 30.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (playing.episodeName.isNotEmpty()) Text(playing.episodeName, color = Muted, fontSize = 14.sp)
                    ProgressLine(if (length > 0) position.toFloat() / length else 0f, Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (busy) "Loading…" else "${timestamp(position)} / ${timestamp(length)}",
                            fontSize = 14.sp,
                        )
                        Spacer(Modifier.weight(1f))
                        Text("◀ ▶  10 seconds     OK  ${if (paused) "Play" else "Pause"}$captionHint", color = Muted, fontSize = 12.sp)
                    }
                }
                state.audioWarning?.let { Text(it, color = Accent) }
            }
        }
    }
}

/** Something the viewer needs to read, on a pane in the middle of the picture. */
@Composable
private fun BoxScope.Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.align(Alignment.Center).padding(48.dp).glass(28.dp, overVideo = true).padding(horizontal = 36.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}
