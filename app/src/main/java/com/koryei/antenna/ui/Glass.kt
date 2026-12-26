package com.koryei.antenna.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toIntSize
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.createBitmap
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * The look of floating glass over artwork, made cheap enough for a streaming stick. Nothing is
 * blurred while it is on screen: the artwork is shown sharp, and painted once more into two very
 * small pictures, a colour wash for around it and a frosted copy that glass draws where it lies.
 */

/** What the background is made from. [isLogo] artwork washes the screen with its colours. */
data class Art(
    val name: String,
    val url: String = "",
    val isLogo: Boolean = false,
    /** Off where the page is full of words: the colour stays, the logo does not. */
    val shown: Boolean = true,
)

@Stable
class Scenery {
    var art by mutableStateOf(Art("Antenna"))

    /** What glass sees, and where the background sits on the screen. */
    var frost by mutableStateOf<ImageBitmap?>(null)
    var bounds by mutableStateOf(Rect.Zero)
}

val LocalScenery = staticCompositionLocalOf { Scenery() }

/** True inside a glass surface, where nothing else may be glass. */
val LocalOnGlass = compositionLocalOf { false }

private const val PICTURE_WIDTH = 240
private const val PICTURE_HEIGHT = 135

/** Blurs opaque pixels in place; three passes of a box look like a Gaussian. */
internal fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int) {
    val spare = IntArray(pixels.size)
    repeat(3) {
        blurLines(pixels, spare, length = width, lines = height, step = 1, stride = width, radius = radius)
        blurLines(spare, pixels, length = height, lines = width, step = width, stride = 1, radius = radius)
    }
}

private fun blurLines(from: IntArray, to: IntArray, length: Int, lines: Int, step: Int, stride: Int, radius: Int) {
    val span = radius * 2 + 1
    for (line in 0 until lines) {
        val start = line * stride
        var red = 0
        var green = 0
        var blue = 0
        for (i in -radius..radius) {
            val pixel = from[start + i.coerceIn(0, length - 1) * step]
            red += pixel shr 16 and 255
            green += pixel shr 8 and 255
            blue += pixel and 255
        }
        for (i in 0 until length) {
            to[start + i * step] = (0xFF shl 24) or (red / span shl 16) or (green / span shl 8) or (blue / span)
            val enters = from[start + min(i + radius + 1, length - 1) * step]
            val leaves = from[start + max(i - radius, 0) * step]
            red += (enters shr 16 and 255) - (leaves shr 16 and 255)
            green += (enters shr 8 and 255) - (leaves shr 8 and 255)
            blue += (enters and 255) - (leaves and 255)
        }
    }
}

private fun blurred(source: Bitmap, radius: Int): ImageBitmap {
    val pixels = IntArray(source.width * source.height)
    source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
    boxBlur(pixels, source.width, source.height, radius)
    return Bitmap.createBitmap(pixels, source.width, source.height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Where artwork sits: a poster fills the right from top to bottom, a wide picture the whole screen. */
private const val POSTER_WIDTH = 0.6f

/** The hue a logo is mostly made of, so a channel is lit in its own colour. Null for a black or white one. */
private fun leadingHue(logo: Bitmap): Float? {
    val pixels = IntArray(logo.width * logo.height)
    logo.getPixels(pixels, 0, logo.width, 0, 0, logo.width, logo.height)
    val weight = FloatArray(24)
    val hsv = FloatArray(3)
    var opaque = 0
    for (index in pixels.indices step 5) {
        val pixel = pixels[index]
        if (pixel ushr 24 < 128) continue
        opaque++
        android.graphics.Color.colorToHSV(pixel, hsv)
        if (hsv[1] > 0.25f && hsv[2] > 0.25f) weight[(hsv[0] / 15f).toInt().coerceIn(0, 23)] += hsv[1] * hsv[2]
    }
    val best = weight.indices.maxByOrNull { weight[it] } ?: return null
    return if (weight[best] > opaque * 0.06f) best * 15f + 7.5f else null
}

private class Painted(val art: Art, val poster: Boolean, val wash: ImageBitmap, val frost: ImageBitmap)

private fun paint(art: Art, image: Bitmap?): Painted {
    val width = PICTURE_WIDTH.toFloat()
    val height = PICTURE_HEIGHT.toFloat()
    val usable = image != null && image.width > 0 && image.height > 0
    val poster = usable && !art.isLogo && image!!.width < image.height * 1.2f
    val base = createBitmap(PICTURE_WIDTH, PICTURE_HEIGHT)
    val canvas = android.graphics.Canvas(base)
    val hue = if (usable && art.isLogo) leadingHue(image!!) else null
    val (bright, dark) = if (hue != null) {
        Color.hsl(hue, 0.55f, 0.30f) to Color.hsl(hue, 0.45f, 0.05f)
    } else {
        tint(art.name, 0.26f) to tint(art.name, 0.05f)
    }
    val wash = Paint().apply {
        shader = LinearGradient(width, 0f, width * 0.2f, height, bright.toArgb(), dark.toArgb(), Shader.TileMode.CLAMP)
    }
    canvas.drawRect(0f, 0f, width, height, wash)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    fun cover(into: android.graphics.Canvas, left: Float, wide: Float, tall: Float) {
        val picture = image!!
        val scale = max(wide / picture.width, tall / picture.height)
        val place = Matrix().apply {
            setScale(scale, scale)
            postTranslate(left + (wide - picture.width * scale) / 2, (tall - picture.height * scale) / 2)
        }
        into.save()
        into.clipRect(left, 0f, left + wide, tall)
        into.drawBitmap(picture, place, paint)
        into.restore()
    }
    // A logo stays sharp and out of the wash: blurred lettering only looks like a smudge.
    if (usable && !art.isLogo) cover(canvas, 0f, width, height)
    val soft = blurred(base, 16)
    if (usable && !art.isLogo) {
        if (poster) {
            cover(canvas, width * (1 - POSTER_WIDTH), width * POSTER_WIDTH, height)
        } else {
            cover(canvas, 0f, width, height)
        }
    }
    return Painted(art, poster, soft, blurred(base, 9))
}

private suspend fun loadSmall(context: Context, url: String): Bitmap? {
    val request = ImageRequest.Builder(context).data(url).size(PICTURE_WIDTH).allowHardware(false).build()
    return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
}

/** Lets the edges of a picture melt into what is behind it. */
private fun Modifier.dissolve(left: Float, bottom: Float) =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, left to Color.Black), blendMode = BlendMode.DstIn)
        drawRect(Brush.verticalGradient(1f - bottom to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

@Composable
private fun BoxScope.Artwork(painted: Painted) {
    val art = painted.art
    if (art.url.isEmpty() || !art.shown) return
    val place = when {
        art.isLogo -> Modifier.align(Alignment.TopEnd).padding(top = 122.dp, end = 84.dp).size(320.dp, 160.dp)
        // The middle of a poster: a title printed at its head or foot would only repeat ours.
        painted.poster -> Modifier.align(Alignment.TopEnd).fillMaxWidth(POSTER_WIDTH).fillMaxHeight()
            .dissolve(left = 0.6f, bottom = 0.42f)
        else -> Modifier.fillMaxSize().dissolve(left = 0.5f, bottom = 0.55f)
    }
    AsyncImage(
        art.url, null, place,
        contentScale = if (art.isLogo) ContentScale.Fit else ContentScale.Crop,
    )
}

@Composable
fun SceneryLayer(scenery: Scenery, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var painted by remember { mutableStateOf<Painted?>(null) }
    LaunchedEffect(scenery.art) {
        // Tiles passing under a held button are not worth painting.
        if (painted != null) delay(220)
        val art = scenery.art
        val image = if (art.url.isEmpty()) null else loadSmall(context, art.url)
        val next = withContext(Dispatchers.Default) { paint(art, image) }
        painted = next
        scenery.frost = next.frost
    }
    Box(modifier.onGloballyPositioned { scenery.bounds = Rect(it.positionOnScreen(), it.size.toSize()) }) {
        Crossfade(painted, animationSpec = tween(450), label = "scenery") { now ->
            if (now != null) {
                Box(Modifier.fillMaxSize()) {
                    Image(now.wash, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    Artwork(now)
                }
            }
        }
        // Calm where the words are, and down where the rows are.
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xB3050810), 0.35f to Color(0x80050810), 0.72f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xF2080C15))))
    }
}

/** Bands in from the edge (from, to) and how far past itself each one sees: the bend of the rim. */
private val BENDS = listOf(
    Triple(0.dp, 3.dp, 18.dp),
    Triple(3.dp, 7.dp, 10.dp),
    Triple(7.dp, 13.dp, 4.dp),
)

private fun roundPath(size: Size, inset: Float, radius: Float) = Path().apply {
    val rect = size.toRect().deflate(inset)
    addRoundRect(RoundRect(rect, CornerRadius((radius - inset).coerceAtLeast(0f))))
}

private fun DrawScope.drawScenery(picture: ImageBitmap, bounds: Rect, origin: Offset) = drawImage(
    picture,
    dstOffset = (bounds.topLeft - origin).round(),
    dstSize = bounds.size.toIntSize(),
)

/**
 * A floating pane: frosted picture, bent at the rim, a little shade so words stay readable, and a
 * thin bright edge. Over video there is nothing it can look through without slowing playback, so
 * it is smoked glass with the same edge.
 */
@Composable
fun Modifier.glass(radius: Dp, overVideo: Boolean = false): Modifier {
    val scenery = LocalScenery.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin = it.positionOnScreen() }.drawWithCache {
        val corner = radius.toPx().coerceAtMost(size.minDimension / 2)
        val whole = roundPath(size, 0f, corner)
        val rings = if (overVideo) {
            emptyList()
        } else {
            BENDS.map { (from, to, reach) ->
                val ring = Path.combine(
                    PathOperation.Difference,
                    roundPath(size, from.toPx(), corner),
                    roundPath(size, to.toPx(), corner),
                )
                ring to reach.toPx()
            }
        }
        val sheen = Brush.verticalGradient(0f to Color(0x2EFFFFFF), 0.45f to Color(0x08FFFFFF), 1f to Color(0x14FFFFFF))
        val rim = Brush.linearGradient(
            0f to Color(0xB3FFFFFF), 0.3f to Color(0x24FFFFFF), 0.7f to Color(0x17FFFFFF), 1f to Color(0x80FFFFFF),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        val line = 1.2.dp.toPx()
        val step = 2.5.dp.toPx()
        onDrawBehind {
            // A soft shadow made of three thin layers: it lifts the pane without blurring anything.
            for (layer in 3 downTo 1) {
                val out = layer * step
                drawRoundRect(
                    Color(0x14000000),
                    topLeft = Offset(-out, step - out),
                    size = Size(size.width + out * 2, size.height + out * 2 + step),
                    cornerRadius = CornerRadius(corner + out),
                )
            }
            val picture = scenery.frost.takeUnless { overVideo }
            clipPath(whole) {
                if (picture != null) {
                    drawScenery(picture, scenery.bounds, origin)
                    for ((ring, reach) in rings) {
                        clipPath(ring) {
                            scale(
                                scaleX = (1 - 2 * reach / size.width).coerceAtLeast(0.5f),
                                scaleY = (1 - 2 * reach / size.height).coerceAtLeast(0.5f),
                            ) { drawScenery(picture, scenery.bounds, origin) }
                        }
                    }
                }
                drawRect(if (overVideo) Color(0xC4101015) else Color(0x610B0B11))
                drawRect(sheen)
            }
            drawRoundRect(
                rim,
                topLeft = Offset(line / 2, line / 2),
                size = Size(size.width - line, size.height - line),
                cornerRadius = CornerRadius(corner),
                style = Stroke(line),
            )
        }
    }
}

/** A glass pane holding controls; whatever is inside knows not to be glass itself. */
@Composable
fun GlassBox(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    overVideo: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(modifier.glass(radius, overVideo), propagateMinConstraints = true) {
        CompositionLocalProvider(LocalOnGlass provides true, content = content)
    }
}

/** Where the focus highlight of a group of controls is, and whose it is. */
class Glide {
    var target by mutableStateOf(Rect.Zero)
    var owner by mutableStateOf<Any?>(null)
    var container: LayoutCoordinates? = null
}

val LocalGlide = compositionLocalOf<Glide?> { null }

/** One bright pill that slides between the controls inside, instead of each lighting up. */
@Composable
fun GlideGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val glide = remember { Glide() }
    val place = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    val here = glide.owner != null
    val shown by animateFloatAsState(if (here) 1f else 0f, tween(120), label = "glide")
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(glide.target, here) {
        when {
            !here -> placed = false
            // Arriving from outside, it appears where it is needed.
            !placed -> {
                place.snapTo(glide.target)
                placed = true
            }
            else -> place.animateTo(glide.target, spring(dampingRatio = 0.78f, stiffness = 700f))
        }
    }
    Box(
        modifier
            .onGloballyPositioned { glide.container = it }
            .drawBehind {
                val rect = place.value
                if (shown > 0f && !rect.isEmpty) {
                    drawRoundRect(
                        Color.White.copy(alpha = 0.95f * shown),
                        topLeft = rect.topLeft,
                        size = rect.size,
                        cornerRadius = CornerRadius(rect.height / 2),
                    )
                }
            },
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalGlide provides glide, content = content)
    }
}

/** Marks a control the highlight of the surrounding [GlideGroup] may travel to. */
@Composable
fun Modifier.glideTarget(): Modifier {
    val glide = LocalGlide.current ?: return this
    val id = remember { Any() }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var focused by remember { mutableStateOf(false) }
    fun report() {
        val box = glide.container?.takeIf { it.isAttached } ?: return
        val me = coordinates?.takeIf { it.isAttached } ?: return
        if (focused) glide.target = box.localBoundingBoxOf(me, clipBounds = false)
    }
    DisposableEffect(Unit) { onDispose { if (glide.owner === id) glide.owner = null } }
    return onGloballyPositioned {
        coordinates = it
        report()
    }.onFocusChanged {
        focused = it.isFocused
        if (it.isFocused) {
            glide.owner = id
            report()
        } else if (glide.owner === id) {
            glide.owner = null
        }
    }
}

/** Where the last button was pressed, so what it opens can grow out of it. */
object LastPress {
    private var at = Offset.Unspecified
    private var time = 0L

    fun record(centre: Offset) {
        at = centre
        time = SystemClock.uptimeMillis()
    }

    /** Unspecified unless the press was a moment ago, so an old one does not claim what appears now. */
    fun recent(): Offset = if (SystemClock.uptimeMillis() - time < 1500) at else Offset.Unspecified
}
