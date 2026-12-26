package com.koryei.antenna.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Title
import kotlin.math.roundToInt

/** The thing the spotlight is on. */
sealed interface Spot {
    data class Live(val channel: Channel) : Spot
    data class Video(val title: Title, val caption: String = "") : Spot
}

@Stable
class SpotlightState {
    /** Null until something has had focus; the screen then shows its own first choice. */
    var spot by mutableStateOf<Spot?>(null)
}

/** Tiles tell this what has focus. */
val LocalSpotlight = compositionLocalOf<SpotlightState?> { null }

/** Where the rows begin, below the bar, and how far they move down to make room for [actions]. */
private val ROWS_TOP = 184.dp
private val UNFOLDED = 126.dp
private val ACTIONS_HEIGHT = 50.dp

/**
 * A browsing page. The artwork of whatever is focused fills the screen, words about it sit low over
 * the picture, and rows wait beneath. With [actions] the page opens tall, with one row in view, and
 * folds as focus goes down into the rows. Only positions change, so nothing is measured again.
 */
@Composable
fun BrowsePage(
    spot: Spot?,
    state: AppState,
    categories: List<Category>,
    list: LazyListState = rememberLazyListState(),
    actions: (@Composable () -> Unit)? = null,
    rows: LazyListScope.() -> Unit,
) {
    val scenery = LocalScenery.current
    LaunchedEffect(spot) {
        when (spot) {
            is Spot.Live -> scenery.art = Art(spot.channel.name, spot.channel.logo, isLogo = true)
            is Spot.Video -> scenery.art = Art(spot.title.name, spot.title.poster)
            null -> Unit
        }
    }
    var inRows by remember { mutableStateOf(false) }
    val tall = actions != null && !inRows
    val open by animateFloatAsState(if (tall) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 320f), label = "fold")
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().height(ROWS_TOP - 8.dp).padding(horizontal = SideMargin)
                .offset { IntOffset(0, ((UNFOLDED - ACTIONS_HEIGHT).toPx() * open).roundToInt()) },
            contentAlignment = Alignment.BottomStart,
        ) {
            Box(Modifier.wrapContentHeight(Alignment.Bottom, unbounded = true)) {
            when (spot) {
                is Spot.Live -> LiveWords(spot.channel, state, categories, tall)
                is Spot.Video -> VideoWords(spot, tall)
                null -> Unit
            }
            }
        }
        if (actions != null) {
            Box(
                Modifier.padding(horizontal = SideMargin)
                    .offset { IntOffset(0, (ROWS_TOP - ACTIONS_HEIGHT + UNFOLDED * open).roundToPx()) }
                    .graphicsLayer { alpha = (open * 2 - 1).coerceIn(0f, 1f) },
            ) { actions() }
        }
        RowScrolling {
            LazyColumn(
                state = list,
                modifier = Modifier.padding(top = ROWS_TOP).fillMaxSize()
                    .offset { IntOffset(0, (UNFOLDED * open).roundToPx()) }
                    .onFocusChanged { inRows = it.hasFocus },
                contentPadding = PaddingValues(top = 2.dp, bottom = 320.dp),
                content = rows,
            )
        }
    }
}

@Composable
private fun LiveWords(channel: Channel, state: AppState, categories: List<Category>, tall: Boolean) {
    val category = categories.firstOrNull { it.id == channel.genreId }?.title.orEmpty()
    val (now, next) = state.nowNext
    Column(Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Name(channel.name, tall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            LiveBadge()
            MetaLine(listOf("Channel ${channel.number}", category))
        }
        // Room is kept for the guide, so the name does not hop when it arrives.
        Column(Modifier.height(62.dp).padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (now != null) {
                Text(now.title, style = HeadingType, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TimedProgress(clockTime(now.start), clockTime(now.stop), now.fraction(), Modifier.width(320.dp))
            }
            if (next != null) MetaLine(listOf("Next at ${clockTime(next.start)}", next.title))
        }
    }
}

@Composable
private fun VideoWords(spot: Spot.Video, tall: Boolean) {
    val title = spot.title
    Column(Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Name(title.name, tall)
        MetaLine(listOf(spot.caption) + title.meta())
        if (title.description.isNotEmpty()) {
            Text(title.description, Modifier.width(450.dp), style = BodyType, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Name(text: String, tall: Boolean) = Text(
    text,
    // Off the bar's line of sight it can be as large as the page allows; long names step down rather than wrap to three.
    style = if (tall && text.length <= 34) BillboardType else HeroType,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
)

/** A spotlight's state for as long as its screen is up. */
@Composable
fun rememberSpotlight(): SpotlightState = remember { SpotlightState() }
