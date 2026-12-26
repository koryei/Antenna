package com.koryei.antenna.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Genre

@Composable
fun BrowseScreen(
    state: UiState,
    genreList: LazyListState,
    channelList: LazyListState,
    onGenre: (String) -> Unit,
    onPlay: (Channel) -> Unit,
    onReload: () -> Unit,
    onSettings: () -> Unit,
) {
    // 48 x 27 dp keeps everything inside the TV overscan area.
    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 27.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("ANTENNA", color = Accent, fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
            Spacer(Modifier.weight(1f))
            FocusRow(onReload) { Text("Reload") }
            Spacer(Modifier.width(8.dp))
            FocusRow(onSettings) { Text("Settings") }
        }

        when (val catalogue = state.catalogue) {
            Catalogue.Loading -> Message("Connecting to the portal…")
            is Catalogue.Failed -> Failure(catalogue.message, onReload)
            is Catalogue.Ready -> Lists(state, catalogue, genreList, channelList, onGenre, onPlay)
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(text, color = Muted, fontSize = 18.sp, modifier = Modifier.padding(top = 40.dp))
}

@Composable
private fun Failure(message: String, onRetry: () -> Unit) {
    val retry = remember { FocusRequester() }
    Column(Modifier.padding(top = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(message, fontSize = 20.sp, modifier = Modifier.widthIn(max = 640.dp))
        Text("Check the details under Settings, or see adb logcat -s Antenna.", color = Muted)
        FocusRow(onRetry, Modifier.focusRequester(retry), selected = true) { Text("Try again") }
    }
    LaunchedEffect(Unit) { retry.requestFocus() }
}

@Composable
private fun Lists(
    state: UiState,
    catalogue: Catalogue.Ready,
    genreList: LazyListState,
    channelList: LazyListState,
    onGenre: (String) -> Unit,
    onPlay: (Channel) -> Unit,
) {
    val genres = remember(catalogue) {
        listOf(Genre(ALL_GENRES, "All channels")) + catalogue.genres.filter { it.id != ALL_GENRES }
    }
    val channels = remember(catalogue, state.genreId) {
        if (state.genreId == ALL_GENRES) catalogue.channels
        else catalogue.channels.filter { it.genreId == state.genreId }
    }
    val selectedGenre = remember { FocusRequester() }
    val returnTo = remember { FocusRequester() }
    val returnId = remember { state.lastPlayedId }

    // Put focus back on the channel just watched, otherwise on the current category.
    LaunchedEffect(catalogue) {
        withFrameNanos {} // Rows must be laid out before they can take focus.
        val index = channels.indexOfFirst { it.id == returnId }
        if (index >= 0) {
            if (channelList.layoutInfo.visibleItemsInfo.none { it.index == index }) channelList.scrollToItem(index)
            withFrameNanos {}
            returnTo.requestFocus()
        } else {
            selectedGenre.requestFocus()
        }
    }

    Row(Modifier.fillMaxSize().padding(top = 20.dp)) {
        LazyColumn(
            state = genreList,
            modifier = Modifier.width(230.dp).fillMaxHeight().focusRestorer(selectedGenre).focusGroup(),
            contentPadding = PaddingValues(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(genres, key = { it.id }) { genre ->
                val selected = genre.id == state.genreId
                FocusRow(
                    onClick = { onGenre(genre.id) },
                    selected = selected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (selected) Modifier.focusRequester(selectedGenre) else Modifier)
                        .onFocusChanged {
                            if (it.isFocused && !selected) {
                                onGenre(genre.id)
                                channelList.requestScrollToItem(0)
                            }
                        },
                ) {
                    Text(genre.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(Modifier.width(20.dp))

        if (channels.isEmpty()) {
            Message("No channels in this category.")
        } else {
            LazyColumn(
                state = channelList,
                modifier = Modifier.weight(1f).fillMaxHeight().focusProperties { left = selectedGenre },
                contentPadding = PaddingValues(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(channels, key = { it.id }) { channel ->
                    FocusRow(
                        onClick = { onPlay(channel) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (channel.id == returnId) Modifier.focusRequester(returnTo) else Modifier),
                    ) {
                        Text(channel.number.toString(), color = Muted, modifier = Modifier.width(64.dp))
                        Text(channel.name, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
