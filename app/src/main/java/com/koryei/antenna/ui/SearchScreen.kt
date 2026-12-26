package com.koryei.antenna.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text

private val letters = ('a'..'z').toList() + ('1'..'9').toList() + '0'
private const val COLUMNS = 6

/** A D-pad keyboard on the left; results appear on the right with each letter. */
@UnstableApi
@Composable
fun SearchScreen(viewModel: AppViewModel, state: AppState) {
    val search by viewModel.search.collectAsStateWithLifecycle()

    // A phone or USB keyboard types straight into the query.
    Row(
        Modifier.fillMaxSize().onKeyEvent {
            val typed = it.utf16CodePoint.toChar()
            if (it.type == KeyEventType.KeyDown && typed.isLetterOrDigit()) {
                viewModel.setQuery(search.query + typed)
                true
            } else {
                false
            }
        },
    ) {
        // Down from the top bar starts typing at A.
        val firstKey = remember { FocusRequester() }
        GlassBox(Modifier.padding(start = SideMargin - 14.dp, bottom = 16.dp), radius = 24.dp) {
        GlideGroup {
        Column(
            Modifier.padding(14.dp).width(262.dp).focusRestorer(firstKey).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(Modifier.padding(start = 8.dp, top = 2.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (search.query.isNotEmpty()) {
                    Text(search.query, Modifier.weight(1f, fill = false), style = TitleType, fontSize = 24.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                }
                Box(Modifier.padding(horizontal = 3.dp).width(2.dp).height(26.dp).background(Accent))
                if (search.query.isEmpty()) Text("Search", color = Muted, style = TitleType, fontSize = 24.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                PillButton("Space", { viewModel.setQuery(search.query + " ") }, Modifier.restorable("key:space"), quiet = true)
                PillButton("Delete", { viewModel.setQuery(search.query.dropLast(1)) }, Modifier.restorable("key:delete"), quiet = true)
                PillButton("Clear", { viewModel.setQuery("") }, Modifier.restorable("key:clear"), quiet = true)
            }
            letters.chunked(COLUMNS).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    row.forEach { letter ->
                        FocusSurface(
                            onClick = { viewModel.setQuery(search.query + letter) },
                            modifier = Modifier.size(42.dp, 38.dp)
                                .then(if (letter == 'a') Modifier.focusRequester(firstKey) else Modifier)
                                .restorable("key:$letter", isDefault = letter == 'a')
                                .glideTarget(),
                            focusedContainer = Color.Transparent,
                            focusedContent = Color.Black,
                            radius = 50.dp,
                            ring = false,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(letter.uppercase(), style = HeadingType, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
        }
        }

        val spotlight = rememberSpotlight()
        val catalogue by viewModel.catalogue.collectAsStateWithLifecycle()
        val recents by viewModel.recents.collectAsStateWithLifecycle()
        val recent = remember(recents, catalogue) { recents.mapNotNull { catalogue.index.byId[it.channelId] } }
        val nothing = search.channels.isEmpty() && search.movies.isEmpty() && search.shows.isEmpty()
        val spot = spotlight.spot
        CompositionLocalProvider(LocalSpotlight provides spotlight) {
            Column(Modifier.fillMaxSize()) {
                // What has focus, since a tile is only its picture. Otherwise, what happened.
                val (heading, detail) = when {
                    nothing && search.query.isBlank() -> "Find something to watch" to "Channels appear as you type. Films and shows join them from the third letter."
                    nothing && search.searching -> "Searching…" to ""
                    // Below three letters only channels have been looked through.
                    nothing && search.query.trim().length < 3 ->
                        "No channel called “${search.query.trim()}”" to "Films and shows are searched from the third letter."
                    nothing -> "Nothing called “${search.query.trim()}”" to "Try fewer letters, or another word from the name."
                    spot is Spot.Live -> spot.channel.name to "Channel ${spot.channel.number}"
                    spot is Spot.Video -> spot.title.name to spot.title.meta().filter { it.isNotBlank() }.joinToString("  ·  ")
                    else -> "Results" to if (search.searching) "Still looking for films and shows…" else ""
                }
                Column(Modifier.padding(start = 32.dp, end = SideMargin).height(64.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(heading, style = TitleType, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(detail, color = Muted, style = BodyType, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 200.dp)) {
                    if (search.query.isBlank() && recent.isNotEmpty()) item(key = "recent") {
                        ChannelShelf("Recently watched", "again", recent, viewModel, state, startPadding = 32.dp)
                    }
                    if (search.channels.isNotEmpty()) item(key = "channels") {
                        ChannelShelf("Channels", "found", search.channels, viewModel, state, startPadding = 32.dp)
                    }
                    listOf("Movies" to search.movies, "Shows" to search.shows).forEach { (label, titles) ->
                        if (titles.isNotEmpty()) item(key = label) {
                            Shelf(label, startPadding = 32.dp) { focusedAt ->
                                itemsIndexed(titles, key = { _, it -> it.id }) { index, title ->
                                    TitleTile(
                                        title,
                                        onClick = { viewModel.open(Route.Details(title)) },
                                        onLongClick = { viewModel.toggleSaved(title) },
                                        onFocused = { focusedAt(index) },
                                        modifier = Modifier.restorable("$label:${title.id}"),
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
