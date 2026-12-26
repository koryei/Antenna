package com.koryei.antenna.ui

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.portal.Category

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
        val grouped = catalogue.index.byGenre
        val known = catalogue.liveCategories.map { it.id }.toSet()
        val named = catalogue.liveCategories.mapNotNull { category -> grouped[category.id]?.let { category to it } }
        // In the portal's order, across however many categories it never named.
        val others = if (grouped.keys.all { it in known }) emptyList() else catalogue.channels.filter { it.genreId !in known }
        val all = if (others.isEmpty()) named else named + (Category("", "Other") to others)
        // The category chosen on Home comes first; the rest keep the portal's order.
        all.sortedBy { if (it.first.id == categoryId) 0 else 1 }
    }
    val spotlight = rememberSpotlight()
    val first = rows.firstOrNull()?.second?.firstOrNull()
    LaunchedEffect(first?.id) { if (spotlight.spot == null && first != null) viewModel.showGuide(first.id, 0) }

    CompositionLocalProvider(LocalSpotlight provides spotlight) {
        BrowsePage(spotlight.spot ?: first?.let { Spot.Live(it) }, state, catalogue.liveCategories) {
            items(rows, key = { it.first.id }) { (category, channels) ->
                val top = category.id == rows.first().first.id
                ChannelShelf(category.title, "live${category.id}", channels, viewModel, state, startsHere = top)
            }
        }
    }
}
