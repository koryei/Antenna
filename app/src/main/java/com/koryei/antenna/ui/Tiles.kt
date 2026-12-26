package com.koryei.antenna.ui

import androidx.compose.foundation.background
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

val ChannelTileHeight = 92.dp
val PosterTileHeight = 162.dp
private val PosterTileWidth = 108.dp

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

/** A channel: its logo, widening to show what is on. */
@Composable
fun ChannelTile(
    channel: Channel,
    guide: Pair<Programme?, Programme?>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ExpandingTile(
        width = 164.dp,
        expandedWidth = 340.dp,
        height = ChannelTileHeight,
        onClick = onClick,
        onLongClick = onLongClick,
        onFocused = onFocused,
        modifier = modifier,
    ) { focused ->
        Row(Modifier.fillMaxSize()) {
            LogoArt(channel.name, channel.logo, Modifier.width(if (focused) 140.dp else 164.dp).fillMaxHeight())
            if (focused) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(channel.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val (now, next) = guide
                    if (now != null) {
                        Text(now.title, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        ProgressLine(now.fraction(), Modifier.fillMaxWidth().padding(vertical = 3.dp))
                    }
                    if (next != null) {
                        Text("${clockTime(next.start)}  ${next.title}", color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (now == null && next == null) Text("Channel ${channel.number}", color = Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

/** A movie or show: its poster, widening to show what it is. */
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
    ExpandingTile(
        width = PosterTileWidth,
        expandedWidth = 372.dp,
        height = PosterTileHeight,
        onClick = onClick,
        onLongClick = onLongClick,
        onFocused = onFocused,
        modifier = modifier,
    ) { focused ->
        Row(Modifier.fillMaxSize()) {
            PosterArt(title.name, title.poster, Modifier.width(PosterTileWidth).fillMaxHeight())
            if (focused) {
                Column(Modifier.weight(1f).fillMaxHeight().padding(12.dp)) {
                    Text(title.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (caption.isNotEmpty()) Text(caption, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    MetaLine(title.meta(), Modifier.padding(top = 3.dp))
                    Text(
                        title.description,
                        Modifier.padding(top = 6.dp),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = if (caption.isEmpty()) 5 else 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (progress != null) {
            ProgressLine(progress, Modifier.align(Alignment.BottomStart).width(PosterTileWidth).padding(6.dp))
        }
    }
}

@Composable
fun CategoryTile(name: String, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    ExpandingTile(width = 150.dp, expandedWidth = 150.dp, height = 66.dp, onClick = onClick, onFocused = onFocused, modifier = modifier) {
        Box(Modifier.fillMaxSize().background(tintBrush(name)), contentAlignment = Alignment.Center) {
            Text(name, Modifier.padding(8.dp), fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Stands where a tile will be. It can take focus so the D-pad never skips a row that is loading. */
@Composable
fun PlaceholderTile(modifier: Modifier = Modifier) {
    FocusSurface(onClick = {}, container = Panel, modifier = modifier) {
        Box(Modifier.width(PosterTileWidth).fillMaxHeight().background(Color(0xFF1C1C20)))
    }
}
