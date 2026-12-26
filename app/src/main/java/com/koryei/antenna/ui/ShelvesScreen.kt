package com.koryei.antenna.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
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
    RowScrolling {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 320.dp)) {
            items(rows, key = { it.id }) { category -> CategoryShelf(viewModel, state, kind, category) }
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
    val title = shelf.error?.let { "$name · $it" } ?: name
    val row = if (heading == null) "shelf${category.id}" else "home:${kind.api}"
    Shelf(title) { focusedAt ->
        if (shelf.items.isEmpty()) {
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
