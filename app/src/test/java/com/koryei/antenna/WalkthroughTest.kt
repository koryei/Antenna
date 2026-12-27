package com.koryei.antenna

import android.content.ComponentName
import android.net.Uri
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import com.koryei.antenna.ui.AntennaTheme
import com.koryei.antenna.ui.Cue
import com.koryei.antenna.ui.WalkPage
import com.koryei.antenna.ui.WalkthroughScreen
import com.koryei.antenna.ui.walkthroughPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class WalkthroughTest {
    @get:Rule val rule = createEmptyComposeRule()

    private var left = 0
    private lateinit var activity: ComponentActivity

    private val pages = listOf("First", "Second", "Third").map {
        WalkPage(it, durationMs = 3_000, cues = listOf(Cue(0, caption = it)))
    }

    private fun show() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        // The pages move by the clock, so the test has to hold it.
        rule.mainClock.autoAdvance = false
        activity.setContent { AntennaTheme { WalkthroughScreen({ left++ }, pages = pages) } }
        pass(100)
    }

    private fun pass(ms: Long) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    private fun press(code: Int) {
        rule.runOnUiThread {
            activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        pass(100)
    }

    private fun showing(caption: String) = rule.onNodeWithText(caption).assertExists()

    @Test
    fun theRemoteMovesThroughThePages() {
        show()
        showing("First")
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        showing("First")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        showing("Second")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        showing("Third")
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        showing("Second")
        assertEquals(0, left)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("OK on the last page leaves", 1, left)
    }

    @Test
    fun itMovesOnByItselfAndThenLeaves() {
        show()
        pass(3_000)
        showing("Second")
        pass(3_000)
        showing("Third")
        assertEquals(0, left)
        pass(3_000)
        assertEquals(1, left)
    }

    @Test
    fun backLeavesFromEveryPage() {
        show()
        for (page in pages.indices) {
            rule.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
            assertEquals(page + 1, left)
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
        }
    }

    /** A player that cannot open its file fails quietly: no intro, or a walkthrough with no voice. */
    @Test
    fun thePlayerCanReadTheIntroAndEveryRecording() {
        val app = RuntimeEnvironment.getApplication()
        for (recording in listOf(R.raw.opening) + walkthroughPages.map { it.voice }.filter { it != 0 }) {
            val source = DefaultDataSource.Factory(app).createDataSource()
            val length = source.open(DataSpec(Uri.parse("android.resource://${app.packageName}/$recording")))
            assertTrue(app.resources.getResourceEntryName(recording), length > 1_000)
            source.close()
        }
    }

    @Test
    fun everyThingOnAPageHappensBeforeItEnds() {
        for (page in walkthroughPages) {
            val times = page.cues.map { it.atMs }
            assertEquals(page.name, times.sorted(), times)
            assertTrue(page.name, times.all { it < page.durationMs } && (page.logoAtMs ?: 0) < page.durationMs)
        }
    }
}
