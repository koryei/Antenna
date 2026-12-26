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
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    // Back from deep in the page returns to the top before it leaves the app.
    BackHandler(enabled = scrolled) {
        scope.launch {
            list.scrollToItem(0)
            withFrameNanos {}
            runCatching { heroFocus.requestFocus() }
        }
    }

    RowScrolling(pin = false) {
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 300.dp)) {
        item(key = "hero") {
            // Whenever the banner has focus it is shown whole.
            Box(Modifier.onFocusChanged { if (it.hasFocus) scope.launch { list.animateScrollToItem(0) } }) {
            val resume = progress.firstOrNull()
            val resumeTitle = resume?.let { storedTitle(it.payload) }
            if (resume != null && resumeTitle != null) {
                Hero(
                    name = resumeTitle.name,
                    kicker = "Continue watching",
                    meta = listOf(resume.episode) + resumeTitle.meta(),
                    body = resumeTitle.description,
                    art = { PosterArt(resumeTitle.name, resumeTitle.poster, it) },
                    artWidth = 196,
                    progress = resume.positionMs.toFloat() / resume.durationMs,
                    primary = heroFocus,
                ) {
                    PillButton("Resume", { viewModel.resume(resume) }, Modifier.focusRequester(heroFocus).restorable("hero:play", true), icon = R.drawable.ic_play)
                    PillButton("More info", { viewModel.open(Route.Details(resumeTitle)) }, Modifier.restorable("hero:info"), icon = R.drawable.ic_info)
                }
            } else {
                val channel = recentChannels.firstOrNull() ?: savedChannels.firstOrNull() ?: catalogue.channels.first()
                ChannelHero(viewModel, state, channel, catalogue, saved.any { it.key == savedKey(Kind.LIVE, channel.id) }, heroFocus)
            }
            }
        }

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
    var focusedId by remember { mutableStateOf("") }
    Shelf(title, startPadding = startPadding) { focusedAt ->
        itemsIndexed(channels, key = { _, it -> it.id }) { index, channel ->
            ChannelTile(
                channel,
                guide = if (focusedId == channel.id) state.nowNext else null to null,
                onClick = { viewModel.playChannel(channel, channels) },
                onLongClick = { viewModel.toggleSaved(channel) },
                onFocused = {
                    focusedId = channel.id
                    focusedAt(index)
                    viewModel.showGuide(channel.id)
                    onFocused(channel)
                },
                modifier = Modifier.restorable("$row:${channel.id}"),
            )
        }
    }
}

@UnstableApi
@Composable
private fun ChannelHero(
    viewModel: AppViewModel,
    state: AppState,
    channel: Channel,
    catalogue: Catalogue,
    isSaved: Boolean,
    focus: FocusRequester,
) {
    // The guide follows whatever has focus, so the hero keeps its own copy for its channel.
    var guide by remember(channel.id) { mutableStateOf(state.nowNext) }
    var heroHasGuide by remember(channel.id) { mutableStateOf(false) }
    LaunchedEffect(channel.id) { viewModel.showGuide(channel.id, 0) }
    LaunchedEffect(state.nowNext) {
        if (!heroHasGuide && state.nowNext.first != null) {
            guide = state.nowNext
            heroHasGuide = true
        }
    }
    val (now, next) = guide
    val category = catalogue.liveCategories.firstOrNull { it.id == channel.genreId }?.title.orEmpty()
    Hero(
        name = channel.name,
        kicker = "Live TV",
        meta = listOf("Channel ${channel.number}", category),
        body = listOfNotNull(
            now?.let { "Now  ${clockTime(it.start)}–${clockTime(it.stop)}  ${it.title}" },
            next?.let { "Next  ${clockTime(it.start)}  ${it.title}" },
        ).joinToString("\n"),
        art = { LogoArt(channel.name, channel.logo, it) },
        artWidth = 340,
        progress = now?.fraction(),
        primary = focus,
    ) {
        PillButton("Watch live", { viewModel.playChannel(channel, catalogue.channels) }, Modifier.focusRequester(focus).restorable("hero:play", true), icon = R.drawable.ic_play)
        PillButton(
            "My List",
            { viewModel.toggleSaved(channel) },
            Modifier.restorable("hero:save"),
            icon = if (isSaved) R.drawable.ic_check else R.drawable.ic_add,
        )
    }
}

/** The large banner: what to watch now, with its two actions. */
@Composable
private fun Hero(
    name: String,
    kicker: String,
    meta: List<String>,
    body: String,
    art: @Composable (Modifier) -> Unit,
    artWidth: Int,
    progress: Float?,
    primary: FocusRequester,
    actions: @Composable () -> Unit,
) {
    Box(
        Modifier
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
            .fillMaxWidth()
            .height(286.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(tint(name, 0.14f), tint(name, 0.28f)))),
    ) {
        art(Modifier.align(Alignment.CenterEnd).width(artWidth.dp).fillMaxHeight())
        // Fades the artwork into the panel so the text always sits on a calm background.
        Box(
            Modifier.align(Alignment.CenterEnd).width((artWidth + 2).dp).fillMaxHeight()
                .background(Brush.horizontalGradient(0f to tint(name, 0.23f), 0.45f to Color.Transparent)),
        )
        Column(
            Modifier.align(Alignment.BottomStart).padding(24.dp).width(440.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(kicker.uppercase(), fontSize = 11.sp, letterSpacing = 2.sp, color = Muted, fontWeight = FontWeight.Bold)
            Text(name, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
            MetaLine(meta)
            if (body.isNotEmpty()) Text(body, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (progress != null) ProgressLine(progress, Modifier.width(260.dp))
            // Coming from above or below lands on the main action.
            Row(
                Modifier.padding(top = 6.dp).focusRestorer(primary).focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) { actions() }
        }
    }
}

/** Shown in place of content before the first channel list has arrived. */
@Composable
fun ConnectionNotice(connection: Connection, onRetry: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.padding(horizontal = SideMargin, vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (connection is Connection.Failed) {
            Text("Can't reach your portal", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(connection.message, fontSize = 16.sp, modifier = Modifier.width(640.dp))
            Text("Check the details in Settings, or see adb logcat -s Antenna.", color = Muted, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Try again", onRetry, Modifier.restorable("notice:retry", true), icon = R.drawable.ic_replay)
                PillButton("Settings", onSettings, Modifier.restorable("notice:settings"))
            }
        } else if (connection is Connection.Connecting) {
            Text(connection.note, color = Muted, fontSize = 18.sp)
        } else {
            Text("The portal returned no channels.", color = Muted, fontSize = 18.sp)
            PillButton("Reload", onRetry, Modifier.restorable("notice:retry", true), icon = R.drawable.ic_replay)
        }
    }
}
