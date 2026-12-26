@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.koryei.antenna.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

/** A tint that is stable for a name, so artwork placeholders are recognisable. */
fun tint(name: String, lightness: Float = 0.30f): Color =
    // From blue to violet: enough to tell two apart, and all of one evening.
    Color.hsl(205f + name.hashCode().absoluteValue % 70, 0.42f, lightness)

fun tintBrush(name: String) = Brush.linearGradient(listOf(tint(name, 0.26f), tint(name, 0.12f)))

/** Behind every channel logo: one calm surface, light enough for a dark logo and dark enough for a white one. */
private val LogoSurface = Brush.verticalGradient(listOf(Color(0xFF33405C), Color(0xFF1E2840)))

/** The light a focused thing catches, falling from its top left. */
private val Sheen = Brush.linearGradient(0f to Color(0x40FFFFFF), 0.45f to Color(0x0AFFFFFF), 1f to Color(0x00FFFFFF))

/** The bright edge of a focused thing. */
private val Rim = Brush.linearGradient(listOf(Color.White, Color(0xB3FFFFFF), Color.White))

/** A streak of light that crosses a thing once as it is picked up. */
@Composable
private fun Modifier.glint(): Modifier {
    val travel = remember { Animatable(0f) }
    LaunchedEffect(Unit) { travel.animateTo(1f, tween(650, easing = LinearOutSlowInEasing)) }
    return drawWithCache {
        val band = size.width * 0.7f
        val streak = Brush.linearGradient(
            listOf(Color.Transparent, Color(0x4DFFFFFF), Color.Transparent),
            start = Offset.Zero, end = Offset(band, band * 0.35f),
        )
        onDrawBehind {
            if (travel.value < 1f) {
                translate(left = -band + travel.value * (size.width + band)) { drawRect(streak, size = Size(band, size.height)) }
            }
        }
    }
}

/**
 * The one focus treatment. Pictures lift off the page, grow and catch the light ([ring]); anything
 * made of words turns solid white instead, set by [focusedContainer] and [focusedContent].
 */
@Composable
fun FocusSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    radius: Dp = 14.dp,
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
    val size by animateFloatAsState(if (focused) scale else 1f, spring(dampingRatio = 0.72f, stiffness = 600f), label = "lift")
    val restingContainer = if (focused) focusedContainer else container
    val restingContent = if (focused) focusedContent else Color.White
    val focusRing = if (ring) Border(BorderStroke(2.dp, Rim), shape = shape) else Border.None
    val lifted = if (ring) Glow(Color.Black, 18.dp) else Glow.None
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        // The remote's menu key does the same as holding OK.
        modifier = modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = size
                scaleY = size
            }
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent {
                val menu = it.key == Key.Menu && onLongClick != null
                if (menu && it.type == KeyEventType.KeyUp) onLongClick?.invoke()
                menu
            },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(
            border = if (focused) focusRing else Border.None,
            focusedBorder = focusRing,
        ),
        glow = ClickableSurfaceDefaults.glow(glow = if (focused) lifted else Glow.None, focusedGlow = lifted),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = restingContainer,
            contentColor = restingContent,
            focusedContainerColor = focusedContainer,
            focusedContentColor = focusedContent,
            pressedContainerColor = focusedContainer,
            pressedContentColor = focusedContent,
        ),
    ) {
        content()
        if (focused && ring) Box(Modifier.matchParentSize().background(Sheen).glint())
    }
}

/**
 * A capsule button: glass at rest and solid white when focused. Inside a [GlideGroup] the white
 * is the group's, sliding over from the button before.
 */
@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    selected: Boolean = false,
    quiet: Boolean = false,
    overVideo: Boolean = false,
    /** What a screen reader calls a button that is only a picture. */
    name: String = label,
) {
    var focused by remember { mutableStateOf(false) }
    var centre by remember { mutableStateOf(Offset.Unspecified) }
    val gliding = LocalGlide.current != null
    val onGlass = LocalOnGlass.current
    val glassy = !quiet && !selected && !onGlass && !focused
    FocusSurface(
        onClick = {
            LastPress.record(centre)
            onClick()
        },
        modifier = modifier
            .onGloballyPositioned { centre = it.positionOnScreen() + Offset(it.size.width / 2f, it.size.height / 2f) }
            .onFocusChanged { focused = it.isFocused }
            .glideTarget()
            .then(if (label.isEmpty()) Modifier.semantics { contentDescription = name } else Modifier)
            .then(if (glassy) Modifier.glass(50.dp, overVideo) else Modifier),
        radius = 50.dp,
        container = when {
            selected -> Translucent
            quiet || glassy -> Color.Transparent
            else -> Panel
        },
        focusedContainer = if (gliding) Color.Transparent else Color.White,
        focusedContent = Color.Black,
        ring = false,
        scale = if (gliding) 1f else 1.07f,
    ) {
        Row(
            // One height for every pill: an icon-only pill that is a pixel taller counts as "below"
            // its neighbours, and Down would go sideways to it.
            Modifier.padding(horizontal = if (label.isEmpty()) 11.dp else 17.dp, vertical = 9.dp).height(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(
                    painterResource(icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(if (focused) Color.Black else Color.White),
                    modifier = Modifier.size(18.dp),
                )
                if (label.isNotEmpty()) Spacer(Modifier.width(8.dp))
            }
            if (label.isNotEmpty()) Text(label, style = BodyType, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, track: Color = Color.White) {
    Box(modifier.height(4.dp).background(track.copy(alpha = 0.3f), CircleShape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(Accent, CircleShape))
    }
}

/** Progress between two times. */
@Composable
fun TimedProgress(from: String, to: String, fraction: Float, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(from, style = SmallType)
        ProgressLine(fraction, Modifier.weight(1f))
        Text(to, color = Muted, style = SmallType)
    }
}

/** One key of the remote and what it does here. */
@Composable
fun KeyHint(label: String, @DrawableRes icon: Int? = null, key: String = "", held: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (held) Text("Hold", color = Muted, style = SmallType)
        Box(
            Modifier.height(22.dp).defaultMinSize(minWidth = 26.dp).background(Translucent, RoundedCornerShape(7.dp)).padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) Image(painterResource(icon), null, Modifier.size(14.dp))
            else Text(key, style = SmallType, fontWeight = FontWeight.SemiBold)
        }
        Text(label, color = Muted, style = SmallType, maxLines = 1)
    }
}

/** Marks what is on the air at this moment. */
@Composable
fun LiveBadge() = Text(
    "Live",
    Modifier.background(Accent, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 1.dp),
    color = Color(0xFF241600), style = SmallType, fontWeight = FontWeight.SemiBold,
)

/** Details separated by dots: "2021 · Drama · 1h 35m". */
@Composable
fun MetaLine(parts: List<String>, modifier: Modifier = Modifier) {
    val text = parts.filter { it.isNotBlank() }.joinToString("  ·  ")
    if (text.isNotEmpty()) {
        Text(text, modifier, color = Muted, style = SmallType, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A logo on its tint; the name stands in until, or unless, the logo arrives. */
@Composable
fun LogoArt(name: String, logo: String, modifier: Modifier = Modifier) {
    var loaded by remember(logo) { mutableStateOf(false) }
    Box(modifier.background(LogoSurface), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Text(
                name,
                modifier = Modifier.padding(10.dp),
                style = HeadingType,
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
                modifier = Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 16.dp),
            )
        }
    }
}

@Composable
fun PosterArt(name: String, poster: String, modifier: Modifier = Modifier, named: Boolean = true) {
    var loaded by remember(poster) { mutableStateOf(false) }
    Box(modifier.background(tintBrush(name)), contentAlignment = Alignment.BottomStart) {
        if (!loaded && named) {
            Text(
                name,
                modifier = Modifier.padding(12.dp),
                style = HeadingType,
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

/** A tile of artwork. It lifts where it is; the spotlight above the rows says what it is. */
@Composable
fun ArtCard(
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    FocusSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        container = Solid,
        focusedContainer = Solid,
        scale = 1.08f,
        modifier = modifier
            .width(width)
            .height(height)
            .onFocusChanged { if (it.isFocused) onFocused() },
        content = content,
    )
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
        with(density) { RowScroll(top = 38.dp.toPx(), bottom = 24.dp.toPx(), pin = pin) }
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
    Column(modifier.padding(bottom = 12.dp)) {
        Text(
            title,
            Modifier.padding(start = startPadding, bottom = 2.dp),
            style = HeadingType,
            maxLines = 1,
        )
        CompositionLocalProvider(LocalBringIntoViewSpec provides HoldStill) {
            LazyRow(
                state = state,
                modifier = Modifier.fillMaxWidth().focusRestorer().focusGroup(),
                // The long tail lets the last tile reach the left edge too.
                // Room above and below for the focused tile to grow into.
                contentPadding = PaddingValues(start = startPadding, end = 640.dp, top = 9.dp, bottom = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items { index -> scope.launch { state.animateScrollToItem(index) } }
            }
        }
    }
}
