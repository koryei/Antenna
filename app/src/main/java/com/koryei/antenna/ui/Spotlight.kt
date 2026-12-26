package com.koryei.antenna.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Title

/** The thing the spotlight is on. */
sealed interface Spot {
    data class Live(val channel: Channel) : Spot
    data class Video(val title: Title, val caption: String = "", val progress: Float? = null) : Spot
}

@Stable
class SpotlightState {
    /** Null until something has had focus; the screen then shows its own first choice. */
    var spot by mutableStateOf<Spot?>(null)
}

/** Tiles tell this what has focus. */
val LocalSpotlight = compositionLocalOf<SpotlightState?> { null }

/** The top of a browsing screen: large words and crisp art for whatever is focused below. */
@Composable
fun Spotlight(
    spot: Spot?,
    state: AppState,
    categories: List<Category>,
    modifier: Modifier = Modifier,
    height: Dp = 188.dp,
    hint: String = "",
    actions: (@Composable () -> Unit)? = null,
) {
    val scenery = LocalScenery.current
    LaunchedEffect(spot) {
        when (spot) {
            is Spot.Live -> scenery.art = Art(spot.channel.name, spot.channel.logo, isLogo = true)
            is Spot.Video -> scenery.art = Art(spot.title.name, spot.title.poster)
            null -> Unit
        }
    }
    Box(modifier.fillMaxWidth().height(height).padding(horizontal = SideMargin)) {
        // Narrow enough to leave the artwork clear.
        Column(Modifier.width(500.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (spot) {
                is Spot.Live -> {
                    val channel = spot.channel
                    val category = categories.firstOrNull { it.id == channel.genreId }?.title.orEmpty()
                    val (now, next) = state.nowNext
                    Name(channel.name)
                    MetaLine(listOf("Live", "Channel ${channel.number}", category))
                    if (now != null) {
                        Line("${clockTime(now.start)}–${clockTime(now.stop)}  ${now.title}")
                        ProgressLine(now.fraction(), Modifier.width(280.dp).padding(vertical = 2.dp))
                    }
                    if (next != null) Line("Next  ${clockTime(next.start)}  ${next.title}", quiet = true)
                }
                is Spot.Video -> {
                    Name(spot.title.name)
                    MetaLine(listOf(spot.caption) + spot.title.meta())
                    if (spot.progress != null) ProgressLine(spot.progress, Modifier.width(280.dp).padding(vertical = 2.dp))
                    Text(
                        spot.title.description,
                        Modifier.width(440.dp),
                        fontSize = BodyText,
                        lineHeight = 19.sp,
                        maxLines = if (actions == null) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                null -> Unit
            }
            if (hint.isNotEmpty() && spot != null) Line(hint, quiet = true)
            if (actions != null) {
                Row(Modifier.padding(top = 9.dp)) { actions() }
            }
        }
    }
}

@Composable
private fun Name(text: String) = Text(
    text,
    fontSize = DisplayText,
    lineHeight = 38.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = (-0.5).sp,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
)

@Composable
private fun Line(text: String, quiet: Boolean = false) = Text(
    text,
    color = if (quiet) Muted else androidx.compose.ui.graphics.Color.White,
    fontSize = if (quiet) SmallText else BodyText,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

/** A spotlight's state for as long as its screen is up. */
@Composable
fun rememberSpotlight(): SpotlightState = remember { SpotlightState() }
