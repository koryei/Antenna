package com.koryei.antenna.screens

import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.imageDecoderEnabled
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.koryei.antenna.AntennaApp
import com.koryei.antenna.MainActivity
import com.koryei.antenna.data.ProgressRow
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.PortalClient
import com.koryei.antenna.portal.PortalUrl
import com.koryei.antenna.settings.PortalSettings
import com.koryei.antenna.settings.WelcomePreference
import com.koryei.antenna.ui.AppViewModel
import com.koryei.antenna.update.UpdatePreference
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * Runs the real app against [InventedPortal] on this computer, presses the remote's buttons and takes
 * pictures. It shows layout, type and colour. It cannot show speed, video or how a television looks.
 */
@OptIn(ExperimentalRoborazziApi::class, DelicateCoilApi::class)
@UnstableApi
class Stage(private val rule: ComposeTestRule, welcomed: Boolean = true) : AutoCloseable {
    val app: AntennaApp = RuntimeEnvironment.getApplication() as AntennaApp
    val portal = InventedPortal()
    private var scenario: ActivityScenario<MainActivity>? = null
    private var activity: ComponentActivity? = null

    init {
        forgetLastApplication()
        PretendKeystore.install()
        // Most walks through the app start past the intro and the walkthrough.
        app.opened = welcomed
        WelcomePreference(app).walkthroughSeen = welcomed
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        // Pictures are drawn without a graphics chip here, so bitmaps must live in ordinary memory.
        // Robolectric's ImageDecoder crashes when two pictures are decoded at once, hence the older one, singly.
        SingletonImageLoader.setUnsafe(
            app.newImageLoader(app).newBuilder().allowHardware(false).imageDecoderEnabled(false)
                // Fades run on the real clock, and would be caught half way.
                .crossfade(false)
                .decoderCoroutineContext(Dispatchers.Default.limitedParallelism(1)).build(),
        )
    }

    /**
     * AndroidX keeps its view model factory for the life of the process, with the application it was
     * first given. Without this, a second test's screens would run on the first test's app and portal.
     */
    private fun forgetLastApplication() {
        val field = ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance")
        field.isAccessible = true
        field.set(null, null)
    }

    private fun settings() = PortalSettings(portalUrl = portal.url, mac = "00:1A:79:00:00:00", timezone = "Europe/London")

    /** A viewer who has used the app for a while. [lived] false leaves a fresh install, signed in. */
    fun signIn(lived: Boolean = true, askAboutUpdates: Boolean = false) = runBlocking {
        val settings = settings()
        app.settingsStore.updateData { settings }
        UpdatePreference(app).nextAsk = if (askAboutUpdates) 0 else Long.MAX_VALUE
        if (!lived) return@runBlocking
        val library = app.library
        library.adopt("${PortalUrl.normalize(settings.portalUrl)?.load} ${settings.mac}".hashCode().toString())
        val client = PortalClient(settings, app.http)
        val movies = client.titles(Kind.MOVIE, "*", 1).items
        val shows = client.titles(Kind.SERIES, "*", 1).items
        for (channel in client.channels().filter { it.number in listOf(3, 5, 7, 9, 13) }) {
            library.toggleSaved(Kind.LIVE, channel.id, channel.name, channel.logo)
        }
        for (id in listOf("8", "4", "5", "1", "2")) library.markWatched(id)
        for (title in listOf(movies[2], movies[4], shows[1], shows[3])) library.toggleSaved(title)
        for ((title, part) in listOf(movies[5] to 0.7, shows[0] to 0.35, movies[1] to 0.2, movies[0] to 0.55)) {
            val series = title.kind == Kind.SERIES
            val length = title.minutes * 60_000L
            library.saveProgress(
                ProgressRow(
                    key = if (series) "series:${title.id}:s1:e2" else "vod:${title.id}",
                    kind = title.kind.api, titleId = title.id, name = title.name,
                    episode = if (series) "Season 1 · 2. Last Tram" else "", image = title.poster,
                    payload = Json.encodeToString(com.koryei.antenna.portal.Title.serializer(), title),
                    cmd = "x", series = "", seasonId = if (series) "s1" else "",
                    positionMs = (length * part).toLong(), durationMs = length, updatedAt = 0,
                ),
            )
        }
    }

    /** The open app's own state, for what a picture cannot say. */
    val viewModel: AppViewModel get() = ViewModelProvider(checkNotNull(activity))[AppViewModel::class.java]

    /** Sent to the background and brought back. */
    fun leaveAndReturn() {
        checkNotNull(scenario).moveToState(Lifecycle.State.CREATED).moveToState(Lifecycle.State.RESUMED)
        settle()
    }

    fun open(settled: Boolean = true) {
        scenario = ActivityScenario.launch(MainActivity::class.java).onActivity { activity = it }
        if (settled) settle()
    }

    /** One composable alone, for screens that need a player nobody has here. */
    fun show(content: @Composable () -> Unit) {
        val packages = shadowOf(app.packageManager)
        packages.addActivityIfNotPresent(android.content.ComponentName(app, ComponentActivity::class.java))
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity = host
        host.setContent(content = content)
        settle(4)
        // An evening landscape stands in for the video.
        val video = find(host.window.decorView)
        if (video != null) {
            video.findViewById<View>(androidx.media3.ui.R.id.exo_shutter)?.visibility = View.GONE
            video.videoSurfaceView?.visibility = View.GONE
            video.background = BitmapDrawable(app.resources, BitmapFactory.decodeFile("src/test/resources/art/frame.jpg"))
        }
        settle(3)
    }

    private fun find(view: View): PlayerView? = when (view) {
        is PlayerView -> view
        is android.view.ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    /** Lets requests on other threads answer and animations finish. */
    fun settle(rounds: Int = 14) = repeat(rounds) {
        Thread.sleep(12)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(120))
        rule.mainClock.advanceTimeBy(120)
        rule.waitForIdle()
    }

    /** Presses the first control with this label, wherever focus is. The tabs come first. */
    fun choose(label: String) {
        rule.onAllNodes(hasText(label) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    /** Search has a picture instead of a word. */
    fun openSearch() {
        rule.onNode(hasContentDescription("Search")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    /** The remote. */
    fun press(vararg keys: Int) {
        for (key in keys) {
            rule.runOnUiThread {
                val window = checkNotNull(activity).window.decorView
                window.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                window.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            }
            settle(2)
        }
    }

    /** A button held down until it repeats. */
    fun hold(key: Int) {
        rule.runOnUiThread {
            val window = checkNotNull(activity).window.decorView
            val start = SystemClock.uptimeMillis()
            for (repeat in 0..2) window.dispatchKeyEvent(KeyEvent(start, start, KeyEvent.ACTION_DOWN, key, repeat))
            window.dispatchKeyEvent(KeyEvent(start, start, KeyEvent.ACTION_UP, key, 0))
        }
        settle()
    }

    /** A button held down for [repeats] repeats, far enough apart for the screen to follow. */
    fun holdDown(key: Int, repeats: Int) {
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, repeat: Int) = rule.runOnUiThread {
            checkNotNull(activity).window.decorView.dispatchKeyEvent(KeyEvent(start, start, action, key, repeat))
        }
        for (repeat in 0..repeats) {
            send(KeyEvent.ACTION_DOWN, repeat)
            settle(1)
        }
        send(KeyEvent.ACTION_UP, 0)
        settle()
    }

    /** [briefly] for things that hide themselves after a few seconds. */
    fun shoot(name: String, briefly: Boolean = false) {
        settle(if (briefly) 6 else 14)
        // Pictures and lists arrive in real time, so wait until nothing has been asked for a moment.
        var patience = 60
        while (!briefly && patience-- > 0 && System.nanoTime() - portal.lastAsked < 800_000_000L) {
            Thread.sleep(40)
            settle(1)
        }
        if (!briefly) settle(8)
        val folder = System.getProperty("antenna.screens") ?: error("run with -Pscreens")
        captureScreenRoboImage(File(folder, "$name.png").path, RoborazziOptions(taskType = RoborazziTaskType.Record))
    }

    /** Moves the screen's clock on in small steps, for what is timed. */
    fun pass(ms: Int) = repeat(ms / 100) {
        Thread.sleep(4)
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(100)
        rule.waitForIdle()
    }

    /** The screen as it is, without waiting for anything. */
    fun shootNow(name: String) {
        val folder = System.getProperty("antenna.screens") ?: error("run with -Pscreens")
        captureScreenRoboImage(File(folder, "$name.png").path, RoborazziOptions(taskType = RoborazziTaskType.Record))
    }

    override fun close() {
        scenario?.close()
        portal.close()
    }

    companion object {
        const val UP = KeyEvent.KEYCODE_DPAD_UP
        const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
        const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
        const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
        const val OK = KeyEvent.KEYCODE_DPAD_CENTER
        const val BACK = KeyEvent.KEYCODE_BACK
    }
}
