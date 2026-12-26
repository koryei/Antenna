@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.koryei.antenna.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

/** A tint that is stable for a name, so artwork placeholders are recognisable. */
fun tint(name: String, lightness: Float = 0.30f): Color =
    Color.hsl((name.hashCode().absoluteValue % 360).toFloat(), 0.45f, lightness)

fun tintBrush(name: String) = Brush.linearGradient(listOf(tint(name, 0.32f), tint(name, 0.12f)))

/** The one focus treatment: a white ring. */
@Composable
fun FocusSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    radius: Dp = 8.dp,
    container: Color = Color.Transparent,
    focusedContainer: Color = PanelFocused,
    focusedContent: Color = Color.White,
    ring: Boolean = true,
    scale: Float = 1f,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    // Surface learns of focus through its interaction source, and misses focus that arrives as it
    // is first composed. The real focus state drives the colours and ring, so focus is never invisible.
    var focused by remember { mutableStateOf(false) }
    val restingContainer = if (focused) focusedContainer else container
    val restingContent = if (focused) focusedContent else Color.White
    val focusRing = if (ring) Border(BorderStroke(3.dp, Color.White), shape = shape) else Border.None
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        // The remote's menu key does the same as holding OK.
        modifier = modifier.onFocusChanged { focused = it.isFocused }.onKeyEvent {
            val menu = it.key == Key.Menu && onLongClick != null
            if (menu && it.type == KeyEventType.KeyUp) onLongClick?.invoke()
            menu
        },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = scale),
        border = ClickableSurfaceDefaults.border(
            border = if (focused) focusRing else Border.None,
            focusedBorder = focusRing,
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = restingContainer,
            contentColor = restingContent,
            focusedContainerColor = focusedContainer,
            focusedContentColor = focusedContent,
            pressedContainerColor = focusedContainer,
            pressedContentColor = focusedContent,
        ),
        content = content,
    )
}

/** Pill button: white when focused, translucent otherwise. */
@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    selected: Boolean = false,
    quiet: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    FocusSurface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        radius = 50.dp,
        container = when {
            selected -> Translucent
            quiet -> Color.Transparent
            else -> Color(0x40808088)
        },
        focusedContainer = Color.White,
        focusedContent = Color.Black,
        ring = false,
        scale = 1.06f,
    ) {
        Row(
            // One height for every pill: an icon-only pill that is a pixel taller counts as "below"
            // its neighbours, and Down would go sideways to it.
            Modifier.padding(horizontal = if (label.isEmpty()) 10.dp else 16.dp, vertical = 8.dp).height(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(
                    painterResource(icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(if (focused) Color.Black else Color.White),
                    modifier = Modifier.size(16.dp),
                )
                if (label.isNotEmpty()) Spacer(Modifier.width(8.dp))
            }
            if (label.isNotEmpty()) Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.height(3.dp).background(Color(0x55FFFFFF), CircleShape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(Accent, CircleShape))
    }
}

/** Details separated by dots: "2021 • Drama • 1h 35m". */
@Composable
fun MetaLine(parts: List<String>, modifier: Modifier = Modifier) {
    val text = parts.filter { it.isNotBlank() }.joinToString("  •  ")
    if (text.isNotEmpty()) {
        Text(text, modifier, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A logo on its tint; the name stands in until, or unless, the logo arrives. */
@Composable
fun LogoArt(name: String, logo: String, modifier: Modifier = Modifier) {
    var loaded by remember(logo) { mutableStateOf(false) }
    Box(modifier.background(tintBrush(name)), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Text(
                name,
                modifier = Modifier.padding(10.dp),
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (logo.isNotEmpty()) {
            AsyncImage(
                model = logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onSuccess = { loaded = true },
                modifier = Modifier.fillMaxSize().padding(14.dp),
            )
        }
    }
}

@Composable
fun PosterArt(name: String, poster: String, modifier: Modifier = Modifier) {
    var loaded by remember(poster) { mutableStateOf(false) }
    Box(modifier.background(tintBrush(name)), contentAlignment = Alignment.BottomStart) {
        if (!loaded) {
            Text(
                name,
                modifier = Modifier.padding(8.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (poster.isNotEmpty()) {
            AsyncImage(
                model = poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** A tile that widens to show its details while it has focus. */
@Composable
fun ExpandingTile(
    width: Dp,
    expandedWidth: Dp,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val current by animateDpAsState(if (focused) expandedWidth else width, tween(160), label = "tile")
    FocusSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        container = Panel,
        modifier = modifier
            .width(current)
            .height(height)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            },
    ) { content(focused) }
}

/** The row does its own scrolling, so the default "just bring it into view" is switched off. */
private object HoldStill : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

/**
 * How a page of rows scrolls. [pin] keeps the focused row at the top; otherwise the page moves only
 * once the focused item would fall outside the margins.
 */
private class RowScroll(private val top: Float, private val bottom: Float, private val pin: Boolean) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (!pin && offset >= top && offset + size <= containerSize - bottom) 0f else offset - top
}

@Composable
fun RowScrolling(pin: Boolean = true, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val spec = remember(density, pin) {
        with(density) { RowScroll(top = 36.dp.toPx(), bottom = 24.dp.toPx(), pin = pin) }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/**
 * A titled row whose focused tile stays at the left edge while the row moves beneath it.
 * [items] receives a callback each tile calls with its index when it gains focus.
 */
@Composable
fun Shelf(
    title: String,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    startPadding: Dp = SideMargin,
    items: LazyListScope.(focusedAt: (Int) -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    Column(modifier.padding(bottom = 14.dp)) {
        Text(
            title,
            Modifier.padding(start = startPadding, bottom = 6.dp),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        CompositionLocalProvider(LocalBringIntoViewSpec provides HoldStill) {
            LazyRow(
                state = state,
                modifier = Modifier.fillMaxWidth().focusRestorer().focusGroup(),
                // The long tail lets the last tile reach the left edge too.
                contentPadding = PaddingValues(start = startPadding, end = 640.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items { index -> scope.launch { state.animateScrollToItem(index) } }
            }
        }
    }
}
