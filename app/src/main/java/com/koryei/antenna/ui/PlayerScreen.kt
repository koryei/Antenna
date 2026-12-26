package com.koryei.antenna.ui

import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import com.koryei.antenna.R
import com.koryei.antenna.player.PlayerStatus
import kotlinx.coroutines.delay

@UnstableApi
@Composable
fun PlayerScreen(state: UiState, player: ExoPlayer, onRetry: () -> Unit) {
    val channel = state.playing ?: return
    val focus = remember { FocusRequester() }
    var infoRequests by remember { mutableStateOf(0) }
    var showInfo by remember { mutableStateOf(true) }
    val status = state.playerStatus
    val failed = status is PlayerStatus.Failed

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(channel.id, status, infoRequests) {
        showInfo = true
        if (status == PlayerStatus.Playing) {
            delay(4_000)
            showInfo = false
        }
    }

    val view = LocalView.current
    DisposableEffect(failed) {
        view.keepScreenOn = !failed
        onDispose { view.keepScreenOn = false }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onKeyEvent {
                val select = it.key == Key.DirectionCenter || it.key == Key.Enter || it.key == Key.NumPadEnter
                if (select && it.type == KeyEventType.KeyUp) {
                    if (failed) onRetry() else infoRequests++
                }
                select
            }
            .focusable(),
    ) {
        AndroidView(
            factory = { context ->
                (LayoutInflater.from(context).inflate(R.layout.player, null) as PlayerView)
                    .apply { this.player = player }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        if (status is PlayerStatus.Failed) {
            Column(Modifier.align(Alignment.Center).padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(status.message, fontSize = 22.sp)
                Text("Press OK to try again, or Back to leave", color = Muted, modifier = Modifier.padding(top = 12.dp))
            }
        }

        if (showInfo || state.audioWarning != null) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                    .padding(horizontal = 48.dp, vertical = 27.dp),
            ) {
                Text("${channel.number}  ${channel.name}", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                if (status == PlayerStatus.Loading) Text("Loading…", color = Muted)
                state.audioWarning?.let { Text(it, color = Accent) }
            }
        }
    }
}
