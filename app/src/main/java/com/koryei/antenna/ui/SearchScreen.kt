package com.koryei.antenna.ui

import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.remember
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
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
        Column(
            Modifier.padding(start = SideMargin, top = 4.dp).width(244.dp).focusRestorer(firstKey).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                search.query.ifEmpty { "Search" },
                Modifier.padding(bottom = 10.dp),
                color = if (search.query.isEmpty()) Muted else androidx.compose.ui.graphics.Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
                            modifier = Modifier.size(34.dp)
                                .then(if (letter == 'a') Modifier.focusRequester(firstKey) else Modifier)
                                .restorable("key:$letter", isDefault = letter == 'a'),
                            focusedContainer = androidx.compose.ui.graphics.Color.White,
                            focusedContent = androidx.compose.ui.graphics.Color.Black,
                            radius = 6.dp,
                            ring = false,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(letter.uppercase(), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }

        val nothing = search.channels.isEmpty() && search.movies.isEmpty() && search.shows.isEmpty()
        if (nothing) {
            Text(
                when {
                    search.query.isBlank() -> "Find channels, movies and shows."
                    search.searching -> "Searching…"
                    else -> "No matches."
                },
                Modifier.padding(start = 40.dp, top = 8.dp), color = Muted, fontSize = 16.sp,
            )
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 200.dp)) {
                if (search.channels.isNotEmpty()) item(key = "channels") {
                    ChannelShelf("Channels", "found", search.channels, viewModel, state, startPadding = 24.dp)
                }
                listOf("Movies" to search.movies, "Shows" to search.shows).forEach { (label, titles) ->
                    if (titles.isNotEmpty()) item(key = label) {
                        Shelf(label, startPadding = 24.dp) { focusedAt ->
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
