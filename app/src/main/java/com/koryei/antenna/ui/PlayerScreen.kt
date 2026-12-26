package com.koryei.antenna.ui

import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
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
import com.koryei.antenna.data.Episodes
import com.koryei.antenna.player.PlayerStatus
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Episode
import com.koryei.antenna.portal.hasEpisodes
import kotlin.math.abs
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
    series: SeriesState = SeriesState(),
    onOpenEpisodes: () -> Unit = {},
    onEpisode: (Episode) -> Unit = {},
    /** For looking at the list by itself. */
    episodesOpen: Boolean = false,
) {
    val playing = state.playing ?: return
    val live = playing as? Playable.Live
    val show = (playing as? Playable.Video)?.takeIf { it.title.hasEpisodes }
    var choosing by remember { mutableStateOf(episodesOpen) }
    val episodes = series.episodes.orEmpty().takeIf { show != null && series.seriesId == show.title.id }.orEmpty()
    val current = episodes.indexOfFirst { show != null && Episodes.matches(it, show.episodeId, show.series) }
    // Back to the episode that is on when the countdown moves to another.
    var chosen by remember(episodes, current) { mutableIntStateOf(current.coerceAtLeast(0)) }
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
    // Captions and audio, for the many remotes that have no Menu button.
    var options by remember { mutableStateOf(false) }
    var option by remember { mutableIntStateOf(0) }
    var selectHeld by remember { mutableStateOf(false) }
    var panelHeight by remember { mutableIntStateOf(0) }
    val status = state.status
    val failed = status is PlayerStatus.Failed
    val offline = (status as? PlayerStatus.Reconnecting)?.offline == true
    val busy = status == PlayerStatus.Loading || status is PlayerStatus.Reconnecting
    val upNext = status as? PlayerStatus.UpNext
    val asking = upNext != null && upNext.seconds == null
    // The countdown and the failure card have their own use for OK.
    val canChoose = upNext == null && !failed

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(show?.key, upNext != null) { if (upNext != null) choosing = false }
    BackHandler(enabled = choosing) {
        choosing = false
        touches++
    }
    BackHandler(enabled = options) {
        options = false
        touches++
    }
    LaunchedEffect(canChoose) { if (!canChoose) options = false }
    // A pause belongs to the episode that ended, not to the one after it.
    LaunchedEffect(upNext != null) { if (upNext != null) paused = false }
    LaunchedEffect(playing, status, touches, paused, choosing, options) {
        showInfo = true
        if (status == PlayerStatus.Playing && !paused && !choosing && !options) {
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
                if (select) {
                    // Holding OK opens captions and audio. That press does nothing else, and nor does its release.
                    val press = event.nativeKeyEvent
                    val long = if (down) press.repeatCount > 0 else press.eventTime - press.downTime >= LONG_PRESS_MS
                    if (selectHeld) {
                        if (!down) selectHeld = false
                        return@onKeyEvent true
                    }
                    if (long && canChoose && !options) {
                        options = true
                        option = 0
                        choosing = false
                        selectHeld = down
                        return@onKeyEvent true
                    }
                }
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
                    // While the card is open the arrows belong to it, not to channels or seeking.
                    options && (select || zap != 0 || step != 0L) -> {
                        if (down && zap != 0) option = if (zap > 0) 0 else 1
                        if (!down && select) {
                            if (option == 0) onCaptions() else onAudio()
                        }
                        true
                    }
                    // Up or Down brings the episodes in, and then moves through them.
                    show != null && upNext == null && !failed && zap != 0 -> {
                        if (down && !choosing) {
                            choosing = true
                            onOpenEpisodes()
                        } else if (down && episodes.isNotEmpty()) {
                            chosen = (chosen - zap).coerceIn(0, episodes.lastIndex)
                        }
                        true
                    }
                    choosing && select -> {
                        if (event.type == KeyEventType.KeyUp) {
                            choosing = false
                            if (chosen != current) episodes.getOrNull(chosen)?.let { paused = false; onEpisode(it) }
                        }
                        true
                    }
                    choosing && step != 0L -> {
                        if (down) choosing = false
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
                style = HeadingType,
            )
        }

        if (upNext != null) {
            // Low and to the side, so the last of the picture stays in view.
            Column(
                Modifier.align(Alignment.BottomEnd).padding(end = SideMargin, bottom = 36.dp).width(330.dp)
                    .glass(26.dp, overVideo = true).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(if (asking) "Still watching?" else "Next episode", color = Muted)
                Text(upNext.name, style = TitleType, fontSize = 23.sp, lineHeight = 28.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        Modifier.background(Color.White, RoundedCornerShape(50)).padding(horizontal = 18.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(painterResource(R.drawable.ic_play), null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(Color.Black))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (asking) "Keep watching" else "Plays in ${upNext.seconds}",
                            color = Color.Black, style = BodyType.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Medium,
                        )
                    }
                    KeyHint("Stop", key = "Back")
                }
            }
        }
        if (options && canChoose) {
            Card {
                listOf(state.captions.label, state.audio.label).forEachIndexed { index, label ->
                    val chosen = index == option
                    Text(
                        label,
                        Modifier
                            .padding(vertical = 3.dp)
                            .background(if (chosen) Color.White else Color.Transparent, RoundedCornerShape(50))
                            .padding(horizontal = 22.dp, vertical = 9.dp),
                        color = if (chosen) Color.Black else Color.White,
                        style = HeadingType,
                    )
                }
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    KeyHint("Change", key = "OK")
                    KeyHint("Close", key = "Back")
                }
            }
        }
        if (status is PlayerStatus.Reconnecting) {
            Card { Text(status.message, style = HeadingType, textAlign = TextAlign.Center) }
        }
        if (status is PlayerStatus.Failed) {
            Card {
                Text(status.message, style = HeadingType, textAlign = TextAlign.Center)
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    KeyHint("Try again", key = "OK")
                    KeyHint("Leave", key = "Back")
                }
            }
        }

        AnimatedVisibility(
            visible = (showInfo || state.audioWarning != null) && upNext == null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically(spring(dampingRatio = 0.9f, stiffness = 500f)) { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) {
            // The picture darkens towards its foot instead of being covered by a box.
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color(0x99050810), 1f to Color(0xF0050810)))
                    .padding(start = SideMargin, end = SideMargin, top = 96.dp, bottom = PANEL_LIFT + 8.dp)
                    .onSizeChanged { panelHeight = it.height },
            ) {
                if (live != null) {
                    LivePanel(live.channel, categories, state, busy)
                } else if (playing is Playable.Video) {
                    Text(playing.title.name, style = HeroType, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (playing.episodeName.isNotEmpty()) {
                        Text(playing.episodeName, Modifier.padding(top = 2.dp), color = Muted, style = HeadingType, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TimedProgress(
                        if (busy) "Loading…" else timestamp(position),
                        if (length > 0) "−" + timestamp(length - position) else "",
                        if (length > 0) position.toFloat() / length else 0f,
                        Modifier.fillMaxWidth().padding(top = 14.dp),
                    )
                }
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    if (live != null) {
                        KeyHint("Change channel", icon = R.drawable.ic_updown)
                        if (lastChannelName != null) KeyHint(lastChannelName, icon = R.drawable.ic_left)
                    } else if (choosing) {
                        KeyHint("Play this one", key = "OK")
                        KeyHint("Close", key = "Back")
                    } else {
                        KeyHint(if (paused) "Play" else "Pause", key = "OK")
                        KeyHint("10 seconds", icon = R.drawable.ic_leftright)
                        if (show != null) KeyHint("Episodes", icon = R.drawable.ic_updown)
                    }
                    if (state.captions.available || state.audio.available) {
                        KeyHint("Captions and audio", key = "OK", held = true)
                    }
                }
                state.audioWarning?.let { Text(it, Modifier.padding(top = 10.dp), color = Trouble) }
            }
        }

        val controls = live == null && showInfo && !busy && !failed && !choosing && !options && upNext == null
        AnimatedVisibility(controls, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) { Transport(paused) }

        AnimatedVisibility(
            choosing && upNext == null,
            Modifier.align(Alignment.CenterEnd).padding(end = SideMargin),
            enter = fadeIn() + slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = 420f)) { it / 3 },
            exit = fadeOut() + slideOutHorizontally { it / 4 },
        ) { EpisodeStack(episodes, chosen, current, failed = series.error != null) }
    }
}

/** What OK, Left and Right do, where the eye already is. A picture of the buttons, not buttons to move between. */
@Composable
private fun Transport(paused: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(38.dp)) {
        Skip(back = true)
        Box(Modifier.size(84.dp).glass(50.dp, overVideo = true), contentAlignment = Alignment.Center) {
            Image(painterResource(if (paused) R.drawable.ic_play else R.drawable.ic_pause), if (paused) "Paused" else "Playing", Modifier.size(38.dp))
        }
        Skip(back = false)
    }
}

@Composable
private fun Skip(back: Boolean) {
    Box(Modifier.size(54.dp).glass(50.dp, overVideo = true), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_replay), null, Modifier.size(34.dp).graphicsLayer { scaleX = if (back) 1f else -1f })
        Text("10", style = SmallType, fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The episodes as a stack of cards: the chosen one forward, its neighbours behind it. */
@Composable
private fun EpisodeStack(episodes: List<Episode>, chosen: Int, current: Int, failed: Boolean) {
    if (episodes.isEmpty()) {
        Text(
            if (failed) "Couldn't load the episodes" else "Loading episodes…",
            Modifier.glass(20.dp, overVideo = true).padding(horizontal = 22.dp, vertical = 16.dp),
        )
        return
    }
    val at by animateFloatAsState(chosen.toFloat(), spring(dampingRatio = 0.85f, stiffness = 420f), label = "stack")
    Box(Modifier.width(286.dp).height(330.dp), contentAlignment = Alignment.Center) {
        // Furthest first, so the chosen card is painted last and lies on top.
        (chosen - 3..chosen + 3).filter { it in episodes.indices }.sortedByDescending { abs(it - chosen) }.forEach { index ->
            key(index) {
                val front = index == chosen
                Column(
                    Modifier
                        .graphicsLayer {
                            val away = index - at
                            val depth = abs(away)
                            translationY = (away * 74 - away * depth * 7).dp.toPx()
                            scaleX = 1f - depth * 0.09f
                            scaleY = scaleX
                            alpha = (1.25f - depth * 0.38f).coerceIn(0f, 1f)
                        }
                        .fillMaxWidth().height(86.dp)
                        .background(if (front) Color.White else Color(0xF018223A), RoundedCornerShape(18.dp))
                        .padding(horizontal = 18.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    val ink = if (front) Color.Black else Color.White
                    Text(episodes[index].name, color = ink, style = HeadingType, fontSize = 16.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (index == current) Text("Playing now", Modifier.padding(top = 3.dp), color = ink.copy(alpha = 0.7f), style = SmallType)
                }
            }
        }
    }
}

/** The channel, what is on it and what follows. */
@Composable
private fun LivePanel(channel: Channel, categories: List<Category>, state: AppState, busy: Boolean) {
    val category = categories.firstOrNull { it.id == channel.genreId }?.title.orEmpty()
    val (now, next) = state.nowNext
    Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
        LogoArt(channel.name, channel.logo, Modifier.size(148.dp, 84.dp).clip(RoundedCornerShape(14.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                LiveBadge()
                MetaLine(listOf("${channel.number}  ${channel.name}", category))
            }
            // With no guide, the channel's own name is the best thing to say.
            Text(if (busy) "Loading…" else now?.title ?: channel.name, style = TitleType, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (now != null) TimedProgress(clockTime(now.start), clockTime(now.stop), now.fraction(), Modifier.width(440.dp))
            if (next != null) MetaLine(listOf("Next at ${clockTime(next.start)}", next.title))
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
