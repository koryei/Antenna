package com.koryei.antenna.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi

@UnstableApi
@Composable
fun AntennaRoot(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Held here so the channel list is where you left it after watching something.
    val genreList = rememberLazyListState()
    val channelList = rememberLazyListState()

    AntennaTheme {
        Box(Modifier.fillMaxSize().background(Backdrop)) {
            when (state.screen) {
                Screen.STARTING -> Unit
                Screen.SETTINGS -> {
                    BackHandler(enabled = state.settings.isComplete) { viewModel.openBrowse() }
                    SettingsScreen(state.settings, viewModel::saveSettings, viewModel::openBrowse)
                }
                Screen.BROWSE -> BrowseScreen(
                    state = state,
                    genreList = genreList,
                    channelList = channelList,
                    onGenre = viewModel::selectGenre,
                    onPlay = viewModel::play,
                    onReload = viewModel::reload,
                    onSettings = viewModel::openSettings,
                )
                Screen.PLAYER -> {
                    BackHandler { viewModel.stopPlayback() }
                    PlayerScreen(state, viewModel.livePlayer.player, viewModel::retryPlayback)
                }
            }
        }
    }
}
