package com.koryei.antenna.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Channel

/** Channels as one row per category, with the focused channel described above. */
@UnstableApi
@Composable
fun LiveScreen(viewModel: AppViewModel, state: AppState, categoryId: String) {
    val catalogue by viewModel.catalogue.collectAsStateWithLifecycle()
    if (catalogue.channels.isEmpty()) {
        ConnectionNotice(state.connection, viewModel::connect) { viewModel.open(Route.Settings) }
        return
    }
    val rows = remember(catalogue, categoryId) {
        val grouped = catalogue.channels.groupBy { it.genreId }
        val known = catalogue.liveCategories.map { it.id }.toSet()
        val named = catalogue.liveCategories.mapNotNull { category -> grouped[category.id]?.let { category to it } }
        val others = catalogue.channels.filter { it.genreId !in known }
        val all = if (others.isEmpty()) named else named + (Category("", "Other") to others)
        // The category chosen on Home comes first; the rest keep the portal's order.
        all.sortedBy { if (it.first.id == categoryId) 0 else 1 }
    }
    val spotlight = rememberSpotlight()
    val first = rows.firstOrNull()?.second?.firstOrNull()
    LaunchedEffect(first?.id) { if (spotlight.spot == null && first != null) viewModel.showGuide(first.id, 0) }

    CompositionLocalProvider(LocalSpotlight provides spotlight) {
        Column(Modifier.fillMaxSize()) {
            Spotlight(spotlight.spot ?: first?.let { Spot.Live(it) }, state, catalogue.liveCategories, hint = "Hold OK to add to My List")
            RowScrolling {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 2.dp, bottom = 300.dp)) {
                    items(rows, key = { it.first.id }) { (category, channels) ->
                        ChannelShelf(category.title, "live${category.id}", channels, viewModel, state)
                    }
                }
            }
        }
    }
}
