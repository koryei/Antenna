package com.koryei.antenna.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import com.koryei.antenna.R
import com.koryei.antenna.data.savedKey
import com.koryei.antenna.data.storedTitle
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Kind
import kotlinx.coroutines.launch

@UnstableApi
@Composable
fun HomeScreen(viewModel: AppViewModel, state: AppState) {
    val catalogue by viewModel.catalogue.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()

    if (catalogue.channels.isEmpty()) {
        ConnectionNotice(state.connection, viewModel::connect) { viewModel.open(Route.Settings) }
        return
    }

    val byId = remember(catalogue.channels) { catalogue.channels.associateBy { it.id } }
    val recentChannels = recents.mapNotNull { byId[it.channelId] }
    val savedChannels = saved.filter { it.kind == Kind.LIVE.api }.mapNotNull { byId[it.itemId] }
    val savedTitles = saved.filter { it.kind != Kind.LIVE.api }.mapNotNull { storedTitle(it.payload) }

    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val heroFocus = remember { FocusRequester() }
    val spotlight = rememberSpotlight()
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    // Back from deep in the page returns to the top before it leaves the app.
    BackHandler(enabled = scrolled) {
        scope.launch {
            list.scrollToItem(0)
            withFrameNanos {}
            runCatching { heroFocus.requestFocus() }
        }
    }

    // Until a tile has had focus: what was being watched, or the first channel.
    val resume = progress.firstOrNull()
    val resumeTitle = resume?.let { storedTitle(it.payload) }
    val firstChannel = recentChannels.firstOrNull() ?: savedChannels.firstOrNull() ?: catalogue.channels.first()
    val spot = spotlight.spot
        ?: if (resume != null && resumeTitle != null) {
            Spot.Video(resumeTitle, resume.episode, resume.positionMs.toFloat() / resume.durationMs)
        } else {
            Spot.Live(firstChannel)
        }
    LaunchedEffect(firstChannel.id) { if (spotlight.spot == null) viewModel.showGuide(firstChannel.id, 0) }

    CompositionLocalProvider(LocalSpotlight provides spotlight) {
    Column(Modifier.fillMaxSize()) {
    Spotlight(spot, state, catalogue.liveCategories, height = 206.dp, actions = {
        // Coming from above or below lands on the main action.
        GlideGroup {
            Row(Modifier.focusRestorer(heroFocus).focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val play = Modifier.focusRequester(heroFocus).restorable("hero:play", true)
                when (spot) {
                    is Spot.Live -> {
                        val channel = spot.channel
                        PillButton("Watch live", { viewModel.playChannel(channel, catalogue.channels) }, play, icon = R.drawable.ic_play)
                        val isSaved = saved.any { it.key == savedKey(Kind.LIVE, channel.id) }
                        PillButton(
                            "My List", { viewModel.toggleSaved(channel) }, Modifier.restorable("hero:save"),
                            icon = if (isSaved) R.drawable.ic_check else R.drawable.ic_add,
                        )
                    }
                    is Spot.Video -> {
                        val title = spot.title
                        val started = progress.firstOrNull { it.titleId == title.id }
                        PillButton(
                            if (started != null) "Resume" else "Play",
                            { if (started != null) viewModel.resume(started) else viewModel.open(Route.Details(title)) },
                            play,
                            icon = R.drawable.ic_play,
                        )
                        PillButton("More info", { viewModel.open(Route.Details(title)) }, Modifier.restorable("hero:info"), icon = R.drawable.ic_info)
                    }
                }
            }
        }
    })

    RowScrolling {
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 2.dp, bottom = 300.dp)) {
        if (progress.isNotEmpty()) item(key = "continue") {
            Shelf("Continue Watching") { focusedAt ->
                itemsIndexed(progress, key = { _, it -> it.key }) { index, row ->
                    val title = storedTitle(row.payload) ?: return@itemsIndexed
                    TitleTile(
                        title,
                        onClick = { viewModel.resume(row) },
                        onLongClick = { viewModel.open(Route.Details(title)) },
                        caption = row.episode,
                        progress = row.positionMs.toFloat() / row.durationMs,
                        onFocused = { focusedAt(index) },
                        modifier = Modifier.restorable("continue:${row.key}"),
                    )
                }
            }
        }

        if (recentChannels.isNotEmpty()) item(key = "recent") {
            ChannelShelf("Recently Watched", "recent", recentChannels, viewModel, state)
        }

        if (savedChannels.isNotEmpty()) item(key = "favourites") {
            ChannelShelf("Favourite Channels", "fav", savedChannels, viewModel, state)
        }

        if (savedTitles.isNotEmpty()) item(key = "mylist") {
            Shelf("My List") { focusedAt ->
                itemsIndexed(savedTitles, key = { _, it -> "${it.kind}:${it.id}" }) { index, title ->
                    TitleTile(
                        title,
                        onClick = { viewModel.open(Route.Details(title)) },
                        onLongClick = { viewModel.toggleSaved(title) },
                        onFocused = { focusedAt(index) },
                        modifier = Modifier.restorable("mylist:${title.kind.api}:${title.id}"),
                    )
                }
            }
        }

        // One page each, asked for only when the row is on screen, so there is artwork from the start.
        catalogue.movieCategories.firstOrNull()?.let { category ->
            item(key = "movies") { CategoryShelf(viewModel, state, Kind.MOVIE, category, heading = "Movies") }
        }
        catalogue.seriesCategories.firstOrNull()?.let { category ->
            item(key = "shows") { CategoryShelf(viewModel, state, Kind.SERIES, category, heading = "Shows") }
        }

        if (catalogue.liveCategories.isNotEmpty()) item(key = "categories") {
            Shelf("Live TV Categories") { focusedAt ->
                itemsIndexed(catalogue.liveCategories, key = { _, it -> it.id }) { index, category ->
                    CategoryTile(
                        category.title,
                        onClick = { viewModel.open(Route.Live(category.id)) },
                        onFocused = { focusedAt(index) },
                        modifier = Modifier.restorable("category:${category.id}"),
                    )
                }
            }
        }

        item(key = "all") {
            ChannelShelf("All Channels", "all", remember(catalogue.channels) { catalogue.channels.take(40) }, viewModel, state)
        }
    }
    }
    }
    }
}

@UnstableApi
@Composable
fun ChannelShelf(
    title: String,
    row: String,
    channels: List<Channel>,
    viewModel: AppViewModel,
    state: AppState,
    startPadding: androidx.compose.ui.unit.Dp = SideMargin,
    onFocused: (Channel) -> Unit = {},
) {
    Shelf(title, startPadding = startPadding) { focusedAt ->
        itemsIndexed(channels, key = { _, it -> it.id }) { index, channel ->
            ChannelTile(
                channel,
                onClick = { viewModel.playChannel(channel, channels) },
                onLongClick = { viewModel.toggleSaved(channel) },
                onFocused = {
                    focusedAt(index)
                    viewModel.showGuide(channel.id)
                    onFocused(channel)
                },
                modifier = Modifier.restorable("$row:${channel.id}"),
            )
        }
    }
}

/** Shown in place of content before the first channel list has arrived. */
@Composable
fun ConnectionNotice(connection: Connection, onRetry: () -> Unit, onSettings: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(horizontal = SideMargin, vertical = 40.dp), contentAlignment = Alignment.TopCenter) {
        GlassBox(Modifier.width(640.dp), radius = 28.dp) {
            Column(
                Modifier.padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (connection is Connection.Failed) {
                    Text("Can't reach your portal", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(connection.message, fontSize = TitleText, lineHeight = 25.sp, textAlign = TextAlign.Center)
                    if (connection.detail.isNotEmpty()) {
                        Text(connection.detail, color = Muted, fontSize = SmallText, textAlign = TextAlign.Center)
                    }
                    GlideGroup {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Try again", onRetry, Modifier.restorable("notice:retry", true), icon = R.drawable.ic_replay)
                            PillButton("Settings", onSettings, Modifier.restorable("notice:settings"))
                        }
                    }
                } else if (connection is Connection.Connecting) {
                    Text("Getting your channels", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(connection.note, color = Muted, fontSize = BodyText, textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(4) { PlaceholderTile(Modifier.width(116.dp).height(66.dp)) }
                    }
                } else {
                    Text("No channels yet", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("The portal returned an empty list.", color = Muted, fontSize = BodyText)
                    PillButton("Reload", onRetry, Modifier.restorable("notice:retry", true), icon = R.drawable.ic_replay)
                }
            }
        }
    }
}
