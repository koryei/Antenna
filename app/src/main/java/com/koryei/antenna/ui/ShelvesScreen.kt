package com.koryei.antenna.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Kind
import kotlinx.coroutines.delay

private const val LOAD_AHEAD = 5

/** Movies or shows: one row per category, each filled a page at a time as it is reached. */
@UnstableApi
@Composable
fun ShelvesScreen(viewModel: AppViewModel, state: AppState, kind: Kind) {
    val catalogue by viewModel.catalogue.collectAsStateWithLifecycle()
    val categories = if (kind == Kind.MOVIE) catalogue.movieCategories else catalogue.seriesCategories
    val noun = if (kind == Kind.MOVIE) "movies" else "shows"

    if (categories.isEmpty()) {
        Text(
            if (state.connection is Connection.Connecting) "Loading $noun…" else "Your portal lists no $noun.",
            Modifier.padding(horizontal = SideMargin, vertical = 40.dp), color = Muted, fontSize = 18.sp,
        )
        return
    }
    val rows = remember(categories) {
        listOf(Category("*", "Recently Added")) + categories.filter { it.id != "*" }
    }
    val spotlight = rememberSpotlight()
    val shelves by viewModel.shelves.collectAsStateWithLifecycle()
    val first = shelves[viewModel.shelfKey(kind, "*")]?.items?.firstOrNull()

    // "All" loaded and came back with nothing: say so rather than show a bare page.
    val all = shelves[viewModel.shelfKey(kind, "*")]
    val empty = all != null && !all.loading && !all.hasMore && all.error == null && all.items.isEmpty()
    // With nothing to feature, the last page's artwork should not stay behind this one.
    val scenery = LocalScenery.current
    val bare = spotlight.spot == null && first == null
    LaunchedEffect(kind, bare) { if (bare) scenery.art = Art(noun) }

    CompositionLocalProvider(LocalSpotlight provides spotlight) {
        Column(Modifier.fillMaxSize()) {
            Spotlight(spotlight.spot ?: first?.let { Spot.Video(it) }, state, catalogue.liveCategories)
            if (empty) {
                Text("Your portal has no $noun yet.", Modifier.padding(horizontal = SideMargin), color = Muted, fontSize = TitleText)
            } else RowScrolling {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 2.dp, bottom = 320.dp)) {
                    items(rows, key = { it.id }) { category -> CategoryShelf(viewModel, state, kind, category) }
                }
            }
        }
    }
}

@UnstableApi
@Composable
internal fun CategoryShelf(
    viewModel: AppViewModel,
    state: AppState,
    kind: Kind,
    category: Category,
    /** The home page shows a row under its own name, and focus starts above it. */
    heading: String? = null,
) {
    val shelves by viewModel.shelves.collectAsStateWithLifecycle()
    val shelf = shelves[viewModel.shelfKey(kind, category.id)] ?: Shelf()
    var focusedIndex by remember { mutableIntStateOf(0) }

    // A short pause, so rows that only scroll past are never requested.
    LaunchedEffect(category.id, state.connection) {
        if (shelf.items.isEmpty()) {
            delay(250)
            viewModel.loadShelf(kind, category.id)
        }
    }
    LaunchedEffect(focusedIndex, shelf.items.size) {
        if (shelf.items.isNotEmpty() && focusedIndex >= shelf.items.size - LOAD_AHEAD) {
            viewModel.loadShelf(kind, category.id)
        }
    }

    if (shelf.items.isEmpty() && !shelf.hasMore && shelf.error == null) return

    val name = heading ?: category.title
    // The details of a failure belong in the log, not across the screen.
    val title = if (shelf.error == null) name else "$name · couldn't load"
    val row = if (heading == null) "shelf${category.id}" else "home:${kind.api}"
    Shelf(title) { focusedAt ->
        if (shelf.error != null && shelf.items.isEmpty()) {
            item(key = "retry") {
                PillButton("Try again", { viewModel.retryShelf(kind, category.id) }, Modifier.restorable("$row:retry"))
            }
        } else if (shelf.items.isEmpty()) {
            items(7, key = { "placeholder$it" }) { PlaceholderTile(Modifier.height(PosterTileHeight)) }
        }
        itemsIndexed(shelf.items, key = { _, it -> it.id }) { index, item ->
            TitleTile(
                item,
                onClick = { viewModel.open(Route.Details(item)) },
                onLongClick = { viewModel.toggleSaved(item) },
                onFocused = {
                    focusedIndex = index
                    focusedAt(index)
                },
                modifier = Modifier.restorable(
                    "$row:${item.id}",
                    isDefault = heading == null && category.id == "*" && index == 0,
                ),
            )
        }
    }
}
