package com.koryei.antenna.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Programme
import com.koryei.antenna.portal.Title
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val ChannelTileWidth = 184.dp
val ChannelTileHeight = 104.dp
val PosterTileHeight = 174.dp
private val PosterTileWidth = 116.dp

/** Epoch seconds as a clock time in the device's timezone. */
fun clockTime(epochSeconds: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochSeconds * 1000))

fun Programme.fraction(nowSeconds: Long = System.currentTimeMillis() / 1000): Float =
    ((nowSeconds - start).toFloat() / (stop - start)).coerceIn(0f, 1f)

fun duration(minutes: Int): String = when {
    minutes <= 0 -> ""
    minutes < 60 -> "${minutes}m"
    else -> "${minutes / 60}h ${minutes % 60}m"
}

fun Title.meta(): List<String> =
    listOf(year, genres, duration(minutes), if (rating.isEmpty()) "" else "★ $rating")

/** A channel: its logo. */
@Composable
fun ChannelTile(
    channel: Channel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spotlight = LocalSpotlight.current
    ArtCard(
        width = ChannelTileWidth,
        height = ChannelTileHeight,
        onClick = onClick,
        onLongClick = onLongClick,
        onFocused = {
            spotlight?.spot = Spot.Live(channel)
            onFocused()
        },
        modifier = modifier,
    ) { LogoArt(channel.name, channel.logo, Modifier.fillMaxSize()) }
}

private val ResumeTileWidth = 224.dp
private val ResumeTileHeight = 126.dp

/** Something part-watched: a wide still, so it never looks like one more poster on the shelf. */
@Composable
fun ResumeTile(
    title: Title,
    episode: String,
    positionMs: Long,
    durationMs: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spotlight = LocalSpotlight.current
    val left = ((durationMs - positionMs) / 60_000).toInt().coerceAtLeast(1)
    ArtCard(
        width = ResumeTileWidth,
        height = ResumeTileHeight,
        onClick = onClick,
        onLongClick = onLongClick,
        onFocused = {
            spotlight?.spot = Spot.Video(title, episode)
            onFocused()
        },
        modifier = modifier,
    ) {
        PosterArt(title.name, title.poster, Modifier.fillMaxSize(), named = false)
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color(0xE6080C15)))
                .padding(12.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Text(title.name, style = BodyType, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(episode.substringAfter(" · "), "${duration(left)} left").filter { it.isNotEmpty() }.joinToString("  ·  "),
                color = Muted, style = SmallType, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            ProgressLine(positionMs.toFloat() / durationMs, Modifier.padding(top = 7.dp).fillMaxWidth())
        }
    }
}

/** A movie or show: its poster. */
@Composable
fun TitleTile(title: Title, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    val spotlight = LocalSpotlight.current
    ArtCard(
        width = PosterTileWidth,
        height = PosterTileHeight,
        onClick = onClick,
        onLongClick = onLongClick,
        onFocused = {
            spotlight?.spot = Spot.Video(title)
            onFocused()
        },
        modifier = modifier,
    ) { PosterArt(title.name, title.poster, Modifier.fillMaxSize()) }
}

/** Words, so it turns white like a button rather than lifting like a picture. */
@Composable
fun CategoryTile(name: String, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    FocusSurface(
        onClick = onClick,
        modifier = modifier.width(196.dp).height(76.dp).onFocusChanged { if (it.isFocused) onFocused() },
        container = Solid, focusedContainer = Color.White, focusedContent = Color.Black, ring = false, scale = 1.05f,
    ) {
        Text(name, Modifier.align(Alignment.BottomStart).padding(14.dp), style = HeadingType, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Stands where a tile will be, breathing while it waits. It takes focus so the D-pad never skips a loading row. */
@Composable
fun PlaceholderTile(modifier: Modifier = Modifier) {
    val pulse by rememberInfiniteTransition(label = "waiting").animateFloat(
        initialValue = 0.04f,
        targetValue = 0.14f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "pulse",
    )
    FocusSurface(onClick = {}, container = Color.Transparent, modifier = modifier) {
        Box(Modifier.width(PosterTileWidth).fillMaxHeight().drawBehind { drawRect(Color.White, alpha = pulse) })
    }
}
