package com.koryei.antenna.ui

import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/** A movie or show: its poster. */
@Composable
fun TitleTile(
    title: Title,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    caption: String = "",
    onFocused: () -> Unit = {},
) {
    val spotlight = LocalSpotlight.current
    ArtCard(
        width = PosterTileWidth,
        height = PosterTileHeight,
        onClick = onClick,
        onLongClick = onLongClick,
        onFocused = {
            spotlight?.spot = Spot.Video(title, caption, progress)
            onFocused()
        },
        modifier = modifier,
    ) {
        PosterArt(title.name, title.poster, Modifier.fillMaxSize())
        if (progress != null) {
            ProgressLine(progress, Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp))
        }
    }
}

@Composable
fun CategoryTile(name: String, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    ArtCard(width = 160.dp, height = 72.dp, onClick = onClick, onFocused = onFocused, modifier = modifier) {
        Box(Modifier.fillMaxSize().background(tintBrush(name)), contentAlignment = Alignment.Center) {
            Text(name, Modifier.padding(8.dp), fontSize = BodyText, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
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
