package com.koryei.antenna.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import com.koryei.antenna.data.Rules
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.settings.Opening

private val PLAIN = setOf(Route.Settings, Route.Check, Route.Phone, Route.Search, Route.Credits)

@UnstableApi
@Composable
fun AntennaRoot(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Scroll positions and focus are kept per screen, so Back lands where you left.
    val screens = rememberSaveableStateHolder()
    val focus = remember { FocusMemory() }
    val scenery = remember { Scenery() }

    AntennaTheme {
        CompositionLocalProvider(LocalScenery provides scenery) {
        Box(
            Modifier.fillMaxSize().background(Backdrop).onPreviewKeyEvent {
                focus.buttonPressed()
                false
            },
        ) {
            Pages(viewModel, state, screens, focus, scenery)
            state.opening?.let { opening ->
                val sound by viewModel.sound.collectAsStateWithLifecycle()
                OpeningOverlay(opening, sound, viewModel::openingShown, viewModel::leaveOpening, viewModel::endOpening)
            }
        }
        }
    }
}

@UnstableApi
@Composable
private fun BoxScope.Pages(
    viewModel: AppViewModel,
    state: AppState,
    screens: SaveableStateHolder,
    focus: FocusMemory,
    scenery: Scenery,
) {
    val catalogue by viewModel.catalogue.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    if (!state.ready) {
        if (state.locked) {
            Text(
                "Unlocking your saved settings… If this stays, restart the TV.",
                Modifier.align(Alignment.Center).padding(SideMargin),
                color = Color.White,
            )
        }
        return
    }
    if (state.playing != null) {
        BackHandler { viewModel.stopPlayback() }
        val watching = (state.playing as? Playable.Live)?.channel?.id
        // Searching a long channel list again on every change of the player would be wasted work.
        val last = remember(watching, recents, catalogue.channels) {
            watching?.let { Rules.lastChannel(recents.map { row -> row.channelId }, it, catalogue.channels) }
        }
        PlayerScreen(
            state, catalogue.liveCategories, viewModel.stream.player,
            viewModel::retry, viewModel::zap, viewModel.stream::cycleCaptions,
            last?.name, viewModel::lastChannel,
            viewModel.stream::cycleAudio, viewModel::playNext, viewModel::viewerPresent,
            viewModel.series.collectAsStateWithLifecycle().value, viewModel::openEpisodes, viewModel::switchEpisode,
        )
    } else {
        SceneryLayer(scenery, Modifier.fillMaxSize())
        val route = state.route
        // These pages have no artwork of their own, and the last page's would sit behind their words.
        LaunchedEffect(route) { if (route in PLAIN) scenery.art = Art("Antenna") }
        BackHandler(enabled = state.stack.size > 1) { viewModel.back() }
        screens.SaveableStateProvider(route.key) {
            CompositionLocalProvider(LocalFocusMemory provides focus, LocalScreenKey provides route.key) {
                // Before the screen composes, so its elements know whether to claim focus.
                remember(route.key) { route.key.also(focus::enter) }
                LaunchedEffect(Unit) {
                    repeat(3) { withFrameNanos {} }
                    focus.settle(route.key)
                }
                Screen(viewModel, state, route)
            }
        }
        // Only between programmes, never over one.
        val update by viewModel.update.collectAsStateWithLifecycle()
        if (route == Route.Home && state.opening == null && state.settings.isComplete && state.connection !is Connection.Connecting) {
            LaunchedEffect(Unit) { viewModel.offerUpdateCheck() }
        }
        if (state.opening == null) UpdateDialog(update, viewModel)
    }
}

@UnstableApi
@Composable
private fun Screen(viewModel: AppViewModel, state: AppState, route: Route) {
    when (route) {
        Route.Settings -> SettingsScreen(
            state.settings, viewModel::saveSettings, viewModel::finishSettings, viewModel::reloadChannels,
            updates = viewModel.updateChecks.collectAsStateWithLifecycle().value,
            version = viewModel.version,
            onUpdates = viewModel::setUpdateChecks,
            onCheckUpdate = { viewModel.checkForUpdate(asked = true) },
            onCheck = { viewModel.open(Route.Check) },
            onPhone = { viewModel.open(Route.Phone) },
            sound = viewModel.sound.collectAsStateWithLifecycle().value,
            onSound = viewModel::setSound,
            onWalkthrough = { viewModel.open(Route.Walkthrough) },
            onCredits = { viewModel.open(Route.Credits) },
        )
        // Already there as the intro fades, which ends on the same logo; not before, or it would talk under it.
        Route.Walkthrough -> if (state.opening == null || state.opening == Opening.Leaving) {
            val sound by viewModel.sound.collectAsStateWithLifecycle()
            WalkthroughScreen(viewModel::leaveWalkthrough, sound)
        }
        Route.Credits -> CreditsScreen()
        Route.Phone -> {
            val phone by viewModel.phone.collectAsStateWithLifecycle()
            PhoneScreen(phone, viewModel::startPhoneSetup, viewModel::stopPhoneSetup, onType = { viewModel.back() })
        }
        Route.Check -> {
            val check by viewModel.check.collectAsStateWithLifecycle()
            CheckScreen(check, viewModel::runCheck)
        }
        is Route.Details -> DetailsScreen(viewModel, route.title)
        else -> Column(Modifier.fillMaxSize()) {
            TopBar(route, viewModel::open)
            when (route) {
                Route.Home -> HomeScreen(viewModel, state)
                is Route.Live -> LiveScreen(viewModel, state, route.categoryId)
                Route.Guide -> GuideScreen(viewModel, state)
                Route.Movies -> ShelvesScreen(viewModel, state, Kind.MOVIE)
                Route.Shows -> ShelvesScreen(viewModel, state, Kind.SERIES)
                Route.MyList -> MyListScreen(viewModel, state)
                Route.Search -> SearchScreen(viewModel, state)
                else -> Unit
            }
        }
    }
}
