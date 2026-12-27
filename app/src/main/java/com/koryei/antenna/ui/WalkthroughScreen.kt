package com.koryei.antenna.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.tv.material3.Text
import com.koryei.antenna.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How long a pressed key stays lit. */
private const val PRESS_MS = 350L

/**
 * The first-run walkthrough: one page for each step of the approved film, moving on by itself at the
 * pace of the narration. OK and Right go on, Left goes back, Back leaves.
 */
@UnstableApi
@Composable
internal fun WalkthroughScreen(onLeave: () -> Unit, sound: Boolean = true, pages: List<WalkPage> = walkthroughPages) {
    var index by remember { mutableIntStateOf(0) }
    val page = pages[index]
    // Counts the cues of this page that have happened.
    var reached by remember(index) { mutableIntStateOf(0) }
    var logo by remember(index) { mutableStateOf(page.logoAtMs == 0) }
    var lit by remember(index) { mutableStateOf<RemoteKey?>(null) }
    val held = remember(index) { Animatable(0f) }
    var resumed by remember { mutableStateOf(false) }
    val leave by rememberUpdatedState(onLeave)
    val voice = rememberNarrator(sound)

    // Nothing plays or moves on while the app is in the background; the page starts again on return.
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(index, resumed) {
        voice.stop()
        if (!resumed) return@LaunchedEffect
        reached = 0
        logo = page.logoAtMs == 0
        held.snapTo(0f)
        voice.say(page.voice)

        var now = 0
        suspend fun until(ms: Int) {
            delay((ms - now).toLong())
            now = ms
        }
        page.cues.forEachIndexed { position, cue ->
            until(cue.atMs)
            reached = position + 1
            if (cue.key != null) {
                lit = cue.key
                launch {
                    if (cue.holdMs > 0) held.animateTo(1f, tween(cue.holdMs, easing = LinearEasing))
                    delay(PRESS_MS)
                    lit = null
                    held.snapTo(0f)
                }
            }
        }
        page.logoAtMs?.let {
            until(it)
            logo = true
        }
        until(page.durationMs)
        if (index < pages.lastIndex) index++ else leave()
    }

    val showing = page.showing(reached)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // A key acts when it is let go, and only if it went down here, so no half of a press reaches the next screen.
    var down by remember { mutableStateOf<Key?>(null) }
    BackHandler { leave() }

    Box(
        Modifier.fillMaxSize().background(Ink).focusRequester(focus).onKeyEvent {
            val step = when (it.key) {
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionRight -> 1
                Key.DirectionLeft -> -1
                // Up and Down do nothing here, and must not move focus somewhere unseen.
                Key.DirectionUp, Key.DirectionDown -> return@onKeyEvent true
                else -> return@onKeyEvent false
            }
            if (it.type == KeyEventType.KeyDown) {
                down = it.key
            } else if (down == it.key) {
                down = null
                if (index + step > pages.lastIndex) leave() else index = (index + step).coerceAtLeast(0)
            }
            true
        }.focusable(),
    ) {
        PageArt(if (logo) 0 else showing.picture.takeIf { it != 0 } ?: if (page.logoAtMs == null) R.drawable.walk_night else 0)
        RemoteLights(showing.hint, lit, held.value)
        Words(page, showing.caption, logo)
        if (page.chapter > 0) Progress(pages, index, resumed)
        Box(Modifier.align(Alignment.BottomEnd).padding(end = SideMargin, bottom = 22.dp)) {
            KeyHint("to skip", key = "Back")
        }
    }
}

/** The voice of the walkthrough: one short recording for each page. */
private class Narrator(private val context: Context, private val player: ExoPlayer) {
    fun say(recording: Int) {
        if (recording == 0) return
        player.setMediaItem(MediaItem.fromUri("android.resource://${context.packageName}/$recording"))
        player.prepare()
        player.play()
    }

    fun stop() = player.stop()
}

@UnstableApi
@Composable
private fun rememberNarrator(sound: Boolean): Narrator {
    val context = LocalContext.current
    val player = remember { ExoPlayer.Builder(context).build().apply { volume = if (sound) 1f else 0f } }
    DisposableEffect(player) { onDispose { player.release() } }
    return remember(player) { Narrator(context, player) }
}

/** The page's picture, changing by a cross-fade once the next one has been read. */
@Composable
private fun PageArt(picture: Int) {
    val resources = LocalResources.current
    // Keeps the last picture until the next is ready, so there is never a gap.
    val bitmap by produceState<ImageBitmap?>(null, picture) {
        value = if (picture == 0) null else withContext(Dispatchers.IO) { BitmapFactory.decodeResource(resources, picture).asImageBitmap() }
    }
    Crossfade(bitmap, Modifier.fillMaxSize(), tween(250), label = "page") { shown ->
        if (shown != null) Image(shown, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
    }
}

// Where the keys are on the photographed remote, in the photograph's own measure. It lies at an angle
// there; turned by [TURN] degrees and shrunk, it stands as it does in the pictures (1920 across).
private const val TURN = 72f
private const val SHRINK = 0.53f
private val Middle = Offset(813f, 571f)
private val Ring = Rect(Offset(572f, 376f), Size(486f, 408f))
private val Hub = Rect(Offset(657f, 441f), Size(311f, 256f))
private val BackKey = Rect(Offset(1027f, 774f), Size(134f, 124f))
private val Arrows = mapOf(RemoteKey.Up to -90f, RemoteKey.Right to 0f, RemoteKey.Down to 90f, RemoteKey.Left to 180f)

/** Lights the keys of the remote in the picture: brightly while pressed, faintly when to be looked for. */
@Composable
private fun RemoteLights(hint: Set<RemoteKey>, lit: RemoteKey?, held: Float) {
    fun light(key: RemoteKey) = when {
        key == lit -> 0.9f
        key in hint -> 0.26f
        else -> 0f
    }
    Canvas(Modifier.fillMaxSize()) {
        scale(size.width / 1920f, pivot = Offset.Zero) {
            withTransform({
                translate(330f, 330f)
                rotate(TURN, Offset.Zero)
                scale(SHRINK, SHRINK, Offset.Zero)
                translate(-Middle.x, -Middle.y)
            }) {
                val hub = Path().apply { addOval(Hub) }
                for ((key, turn) in Arrows) {
                    if (light(key) == 0f) continue
                    val wedge = Path().apply {
                        moveTo(Ring.center.x, Ring.center.y)
                        arcTo(Ring, turn - TURN - 43f, 86f, false)
                        close()
                    }
                    clipPath(hub, ClipOp.Difference) { drawPath(wedge, Color.White.copy(alpha = light(key))) }
                }
                for ((key, place) in listOf(RemoteKey.Ok to Hub, RemoteKey.Back to BackKey)) {
                    if (light(key) == 0f) continue
                    drawOval(Color.White.copy(alpha = light(key)), place.topLeft, place.size)
                    val rim = place.inflate(10f)
                    drawOval(Color.White.copy(alpha = light(key) * 0.8f), rim.topLeft, rim.size, style = Stroke(9f))
                }
            }
            if (held > 0f) {
                drawArc(
                    Color.White, -90f, 360f * held, false, Offset(242f, 242f), Size(176f, 176f),
                    style = Stroke(9f, cap = StrokeCap.Round),
                )
            }
        }
    }
    // The name on the middle key is lost under its own light.
    if (lit == RemoteKey.Ok) {
        Box(Modifier.offset(135.dp, 151.dp).size(60.dp, 28.dp), contentAlignment = Alignment.Center) {
            Text("OK", color = Backdrop, style = HeadingType)
        }
    }
}

private val CaptionType = TitleType.copy(fontSize = 34.sp, lineHeight = 40.sp, textAlign = TextAlign.Center)

@Composable
private fun BoxScope.Words(page: WalkPage, caption: String, logo: Boolean) {
    val middle = Modifier.align(Alignment.Center)
    when {
        // The first page: the logo, and its greeting under it.
        logo && !page.credit -> Greeting(page.title, middle)
        logo -> {
            Image(painterResource(R.drawable.logo), "Antenna", middle.size(663.dp, 93.5.dp))
            Text(
                "Tears of Steel, Sintel, Big Buck Bunny, Cosmos Laundromat, Spring, Charge, Elephants Dream and Coffee Run\n" +
                    "© Blender Foundation and Blender Studio  ·  blender.org  ·  CC BY 3.0 and 4.0  ·  cropped and resized",
                Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp),
                color = Muted, style = SmallType, textAlign = TextAlign.Center,
            )
        }
        page.title.isNotEmpty() -> Text(page.title, middle, style = CaptionType, fontSize = 56.sp, lineHeight = 64.sp)
        else -> Text(
            caption,
            Modifier.align(Alignment.BottomCenter).padding(start = SideMargin, end = SideMargin, bottom = 50.dp),
            style = CaptionType,
        )
    }
}

/**
 * The first page. The logo starts where the intro leaves it, large and in the middle, then draws back to
 * make room for the greeting.
 */
@Composable
private fun Greeting(title: String, modifier: Modifier) {
    val settled = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(400)
        settled.animateTo(1f, tween(750))
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(56.dp)) {
        Image(
            painterResource(R.drawable.logo), "Antenna",
            Modifier.size(370.dp, 52.dp).graphicsLayer {
                val grown = 1f + (663f / 370f - 1f) * (1f - settled.value)
                scaleX = grown
                scaleY = grown
                // Its place in the column is this far above the middle of the screen.
                translationY = 56.dp.toPx() * (1f - settled.value)
            },
        )
        Text(title, Modifier.graphicsLayer { alpha = settled.value }, style = CaptionType, fontSize = 48.sp, lineHeight = 56.sp)
    }
}

/** Four short lines, one for each part, filling as its pages go by. */
@Composable
private fun BoxScope.Progress(pages: List<WalkPage>, index: Int, moving: Boolean) {
    val page = pages[index]
    val part = pages.filter { it.chapter == page.chapter }
    val before = part.take(part.indexOfFirst { it.name == page.name }).sumOf { it.durationMs }
    val whole = part.sumOf { it.durationMs }.toFloat()
    var done by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(index, moving) {
        done = before / whole
        if (moving) {
            Animatable(done).animateTo((before + page.durationMs) / whole, tween(page.durationMs, easing = LinearEasing)) { done = value }
        }
    }
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (chapter in 1..4) {
            val filled = when {
                chapter < page.chapter -> 1f
                chapter > page.chapter -> 0f
                else -> done
            }
            Box(Modifier.size(36.dp, 3.dp).background(Color.White.copy(alpha = 0.2f), CircleShape)) {
                Box(Modifier.height(3.dp).width(36.dp * filled).background(Color.White.copy(alpha = 0.9f), CircleShape))
            }
        }
    }
}
