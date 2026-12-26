package com.koryei.antenna.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.koryei.antenna.R
import com.koryei.antenna.data.Guide
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.Programme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ALL = "*"
// Not a category ID any portal would send, so the two cannot collide.
private const val MY_LIST = ":my-list"
private const val LONG_PRESS_MS = 600L
/** A held Up or Down moves a channel per repeat, then, after half a second of that, a screen at a time. */
private const val REPEATS_BEFORE_PAGING = 10
private const val REPEATS_PER_PAGE = 3
private val ROW = 42.dp
private val NAMES = 208.dp

private fun nowSeconds() = System.currentTimeMillis() / 1000

private fun day(epochSeconds: Long): String =
    SimpleDateFormat("EEE d", Locale.getDefault()).format(Date(epochSeconds * 1000))

/**
 * Channels down, time across. The grid is one focusable thing with its own cursor, so the arrows
 * behave the same however unevenly the programmes are cut.
 */
@UnstableApi
@Composable
fun GuideScreen(viewModel: AppViewModel, state: AppState) {
    val catalogue by viewModel.catalogue.collectAsStateWithLifecycle()
    if (catalogue.channels.isEmpty()) {
        ConnectionNotice(state.connection, viewModel::connect) { viewModel.open(Route.Settings) }
        return
    }
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    val listings by viewModel.listings.collectAsStateWithLifecycle()
    val favourites = remember(saved) { saved.filter { it.kind == Kind.LIVE.api }.map { it.itemId }.toSet() }

    var filter by rememberSaveable { mutableStateOf(ALL) }
    val channels = remember(catalogue, filter, favourites) {
        when (filter) {
            ALL -> catalogue.channels
            MY_LIST -> catalogue.channels.filter { it.id in favourites }
            else -> catalogue.index.byGenre[filter].orEmpty()
        }
    }
    var selected by rememberSaveable { mutableStateOf("") }
    // Remembered: a list can run to tens of thousands, and the screen redraws often.
    val index = remember(channels, selected, recents) {
        channels.indexOfFirst { it.id == selected }.takeIf { it >= 0 }
            // Start on the channel watched last.
            ?: channels.indexOfFirst { it.id == recents.firstOrNull()?.channelId }.coerceAtLeast(0)
    }
    val channel = channels.getOrNull(index)

    var now by remember { mutableLongStateOf(nowSeconds()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = nowSeconds()
        }
    }
    var cursor by rememberSaveable { mutableLongStateOf(0L) }
    var shownFrom by rememberSaveable { mutableLongStateOf(0L) }
    val at = maxOf(cursor, now)
    val from = Guide.window(shownFrom, at, now)
    SideEffect { shownFrom = from }

    val scenery = LocalScenery.current
    // The channel's colour only: a logo here would sit across the grid.
    LaunchedEffect(channel?.id) { if (channel != null) scenery.art = Art(channel.name, channel.logo, isLogo = true, shown = false) }

    Column(Modifier.fillMaxSize()) {
        ProgrammeHeader(channel, channel?.let { listings[it.id] }.orEmpty(), at)
        val filters = buildList {
            add(ALL to "All")
            if (favourites.isNotEmpty()) add(MY_LIST to "My List")
            catalogue.liveCategories.forEach { add(it.id to it.title) }
        }
        val filterRow = rememberLazyListState()
        val chosenFilter = remember { FocusRequester() }
        val scope = rememberCoroutineScope()
        var gridFocused by remember { mutableStateOf(false) }
        // Back from the grid goes up to the categories, however far down the list it is.
        // With no channels there is no grid, whatever it last said about focus.
        BackHandler(enabled = gridFocused && channel != null) {
            scope.launch {
                filterRow.scrollToItem(filters.indexOfFirst { it.first == filter }.coerceAtLeast(0))
                withFrameNanos {}
                runCatching { chosenFilter.requestFocus() }
            }
        }
        GlideGroup {
        LazyRow(
            state = filterRow,
            // The first filter's word lines up with the text above, not its pill.
            contentPadding = PaddingValues(start = SideMargin - 17.dp, end = SideMargin, top = 2.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(filters, key = { it.first }) { (id, label) ->
                PillButton(
                    label, { filter = id },
                    Modifier
                        .then(if (filter == id) Modifier.focusRequester(chosenFilter) else Modifier)
                        .restorable("guide:filter:$id"),
                    selected = filter == id, quiet = true,
                )
            }
        }
        }
        if (channel == null) {
            Text("No channels here.", Modifier.padding(horizontal = SideMargin, vertical = 20.dp), color = Muted)
            return@Column
        }

        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = SideMargin)) {
            // Keeps the last row clear of the edge a television may crop.
            val rows = ((maxHeight - 24.dp - TopMargin) / ROW).toInt().coerceAtLeast(1)
            val timeline = maxWidth - NAMES
            var top by rememberSaveable { mutableIntStateOf(0) }
            val first = top.coerceIn((index - rows + 1).coerceAtLeast(0), index)
            SideEffect { top = first }
            val visible = channels.subList(first, minOf(first + rows, channels.size))
            val visibleIds = visible.map { it.id }
            // Only what is on screen is asked for, and only once the selection rests.
            LaunchedEffect(visibleIds, from, state.connection) { viewModel.loadListings(visibleIds, from, from + Guide.SPAN) }

            var pressed by remember { mutableStateOf<Key?>(null) }
            fun move(by: Int) {
                selected = channels[(index + by).coerceIn(0, channels.lastIndex)].id
            }

            // Drawn beneath the cells, so it can travel from one to the next.
            val chosenSlot = Guide.slots(listings[channel.id].orEmpty(), from, from + Guide.SPAN)
                .firstOrNull { at >= it.start && at < it.stop }
            if (chosenSlot != null) {
                val motion = spring(dampingRatio = 0.8f, stiffness = 700f, visibilityThreshold = 0.5.dp)
                // Read while placing and measuring only, so the glide does not rebuild the grid each frame.
                val x = animateDpAsState(NAMES + timeline * ((chosenSlot.start - from).toFloat() / Guide.SPAN), motion, label = "x")
                val y = animateDpAsState(24.dp + ROW * (index - first), motion, label = "y")
                val w = animateDpAsState(timeline * ((chosenSlot.stop - chosenSlot.start).toFloat() / Guide.SPAN), motion, label = "width")
                Box(
                    Modifier
                        .offset { IntOffset(x.value.roundToPx(), y.value.roundToPx()) }
                        .layout { measurable, _ ->
                            val cell = Constraints.fixed(w.value.roundToPx().coerceAtLeast(0), ROW.roundToPx())
                            val placeable = measurable.measure(cell)
                            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                        }
                        .padding(1.5.dp)
                        .background(if (gridFocused) Color.White else Translucent, RoundedCornerShape(9.dp)),
                )
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .restorable("guide:grid", isDefault = true)
                    .onFocusChanged { gridFocused = it.isFocused }
                    .onKeyEvent { event ->
                        val down = event.type == KeyEventType.KeyDown
                        val listing = listings[channel.id].orEmpty()
                        // OK and ≡ act on release, and only if the press began here. Holding OK is ≡,
                        // for remotes without that button.
                        fun released(act: () -> Unit): Boolean {
                            if (down) {
                                pressed = event.key
                            } else if (pressed == event.key) {
                                pressed = null
                                act()
                            }
                            return true
                        }
                        val repeats = event.nativeKeyEvent.repeatCount
                        val stride = when {
                            repeats < REPEATS_BEFORE_PAGING -> 1
                            repeats % REPEATS_PER_PAGE == 0 -> rows
                            else -> 0
                        }
                        when (event.key) {
                            Key.DirectionUp -> when {
                                // On up to the categories, but only by a fresh press: a held one stops at the top.
                                index == 0 && repeats == 0 -> false
                                else -> {
                                    if (down) move(-stride)
                                    true
                                }
                            }
                            Key.DirectionDown -> {
                                if (down) move(stride)
                                true
                            }
                            Key.MediaRewind, Key.ChannelUp -> {
                                if (down) move(-rows)
                                true
                            }
                            Key.MediaFastForward, Key.ChannelDown -> {
                                if (down) move(rows)
                                true
                            }
                            Key.DirectionLeft -> {
                                if (down) cursor = Guide.earlier(listing, at, now)
                                true
                            }
                            Key.DirectionRight -> {
                                if (down) cursor = Guide.later(listing, at, now)
                                true
                            }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                val press = event.nativeKeyEvent
                                if (down && press.repeatCount > 0) {
                                    // Once: the repeats that follow, and the release, find nothing pressed.
                                    if (pressed == event.key) viewModel.toggleSaved(channel)
                                    pressed = null
                                    true
                                } else {
                                    released {
                                        // Some remotes send no repeats, so the length of the press counts too.
                                        if (press.eventTime - press.downTime >= LONG_PRESS_MS) viewModel.toggleSaved(channel)
                                        else viewModel.playChannel(channel, channels)
                                    }
                                }
                            }
                            Key.Menu -> released { viewModel.toggleSaved(channel) }
                            else -> false
                        }
                    }
                    .focusable(),
            ) {
                Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.CenterStart) {
                    Row {
                        Text(day(from), Modifier.width(NAMES), color = Muted, style = SmallType, fontWeight = FontWeight.SemiBold)
                        repeat((Guide.SPAN / 1800).toInt()) {
                            // Hidden where the present time is written over it.
                            val near = kotlin.math.abs(now - (from + it * 1800)) < 720
                            Text(if (near) "" else clockTime(from + it * 1800), Modifier.width(timeline / 6), color = Muted, style = SmallType)
                        }
                    }
                    if (now < from + Guide.SPAN) {
                        val x = timeline * ((now - from).toFloat() / Guide.SPAN)
                        Text(
                            clockTime(now),
                            Modifier.offset(x = NAMES + (x - 21.dp).coerceAtLeast(0.dp)).width(42.dp)
                                .background(Accent, RoundedCornerShape(6.dp)).padding(vertical = 1.dp),
                            color = Color(0xFF241600), style = SmallType, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                        )
                    }
                }
                visible.forEach { row ->
                    Row(Modifier.height(ROW), verticalAlignment = Alignment.CenterVertically) {
                        ChannelName(row, row.id == channel.id, row.id in favourites)
                        Box(Modifier.width(timeline).fillMaxHeight()) {
                            // The present moment, beneath the names so it never crosses one out.
                            val lit = gridFocused && row.id == channel.id && at == now
                            if (!lit && now >= from && now < from + Guide.SPAN) {
                                Box(
                                    Modifier
                                        .offset(x = timeline * ((now - from).toFloat() / Guide.SPAN))
                                        .width(2.dp).fillMaxHeight().background(Accent),
                                )
                            }
                            val slots = Guide.slots(listings[row.id].orEmpty(), from, from + Guide.SPAN)
                            slots.forEach { slot ->
                                val width = timeline * ((slot.stop - slot.start).toFloat() / Guide.SPAN)
                                val chosen = row.id == channel.id && at >= slot.start && at < slot.stop
                                Box(
                                    Modifier
                                        .offset(x = timeline * ((slot.start - from).toFloat() / Guide.SPAN))
                                        .width(width)
                                        .fillMaxHeight()
                                        .padding(1.5.dp)
                                        .background(
                                            when {
                                                chosen -> Color.Transparent
                                                slot.programme != null && now >= slot.start && now < slot.stop -> PanelFocused
                                                else -> Panel
                                            },
                                            RoundedCornerShape(9.dp),
                                        ),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (width > 36.dp) {
                                        Text(
                                            slot.programme?.title ?: "No information",
                                            Modifier.padding(horizontal = 10.dp),
                                            color = when {
                                                chosen && gridFocused -> Color.Black
                                                slot.programme == null -> Muted
                                                else -> Color.White
                                            },
                                            style = SmallType,
                                            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelName(channel: Channel, chosen: Boolean, saved: Boolean) {
    Row(Modifier.width(NAMES).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${channel.number}", Modifier.width(32.dp), color = Muted, style = SmallType, maxLines = 1)
        if (channel.logo.isNotEmpty()) {
            AsyncImage(channel.logo, null, Modifier.size(52.dp, 30.dp), contentScale = ContentScale.Fit)
        } else {
            Spacer(Modifier.width(52.dp))
        }
        Text(
            channel.name,
            Modifier.padding(start = 12.dp).weight(1f, fill = false),
            color = if (chosen) Color.White else Muted,
            style = SmallType,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (saved) {
            Image(
                painterResource(R.drawable.ic_star), "In My List", Modifier.padding(start = 5.dp).size(11.dp),
                colorFilter = ColorFilter.tint(Muted),
            )
        }
    }
}

/** What the cursor is on, and what the buttons do with it. */
@Composable
private fun ProgrammeHeader(channel: Channel?, listing: List<Programme>, at: Long) {
    Row(Modifier.padding(horizontal = SideMargin).fillMaxWidth().height(84.dp)) {
        if (channel == null) return@Row
        val programme = Guide.on(listing, at)
        Column(Modifier.weight(1f).padding(end = 32.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(programme?.title ?: channel.name, style = TitleType, maxLines = 1, overflow = TextOverflow.Ellipsis)
            MetaLine(listOf(channel.name, programme?.let { "${day(it.start)}, ${clockTime(it.start)}–${clockTime(it.stop)}" }.orEmpty()))
            Text(programme?.description.orEmpty(), style = BodyType, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            KeyHint("Watch", key = "OK")
            KeyHint("My List", key = "OK", held = true)
            KeyHint("Page", icon = R.drawable.ic_forward)
        }
    }
}
