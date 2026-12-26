package com.koryei.antenna.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import com.koryei.antenna.data.storedTitle
import com.koryei.antenna.portal.Kind

@UnstableApi
@Composable
fun MyListScreen(viewModel: AppViewModel, state: AppState) {
    val catalogue by viewModel.catalogue.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val byId = remember(catalogue.channels) { catalogue.channels.associateBy { it.id } }
    val channels = saved.filter { it.kind == Kind.LIVE.api }.mapNotNull { byId[it.itemId] }
    val movies = saved.filter { it.kind == Kind.MOVIE.api }.mapNotNull { storedTitle(it.payload) }
    val shows = saved.filter { it.kind == Kind.SERIES.api }.mapNotNull { storedTitle(it.payload) }

    if (channels.isEmpty() && movies.isEmpty() && shows.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(top = 40.dp), contentAlignment = Alignment.TopCenter) {
            GlassBox(Modifier.width(560.dp), radius = 28.dp) {
                Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Nothing here yet", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Hold OK on a channel, movie or show to add it.",
                        Modifier.padding(top = 10.dp), color = Muted, fontSize = TitleText, textAlign = TextAlign.Center,
                    )
                }
            }
        }
        return
    }
    val spotlight = rememberSpotlight()
    val first = channels.firstOrNull()?.let { Spot.Live(it) }
        ?: (movies.firstOrNull() ?: shows.firstOrNull())?.let { Spot.Video(it) }
    CompositionLocalProvider(LocalSpotlight provides spotlight) {
    Column(Modifier.fillMaxSize()) {
    Spotlight(spotlight.spot ?: first, state, catalogue.liveCategories)
    RowScrolling {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 200.dp)) {
        if (channels.isNotEmpty()) item(key = "channels") {
            ChannelShelf("Channels", "list", channels, viewModel, state)
        }
        listOf("Movies" to movies, "Shows" to shows).forEach { (label, titles) ->
            if (titles.isNotEmpty()) item(key = label) {
                Shelf(label) { focusedAt ->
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
